"""
Efficient offline LightGCN training for large datasets (MovieLens 32M).

Khác với train_lightgcn.py (dành cho online events):
- 1 forward pass duy nhất mỗi epoch → không recompute graph cho từng batch
- Sampled BPR pairs per epoch (budget cố định)
- Early stopping theo Val NDCG@10
- Evaluation dùng 1000-user sample để nhanh

Usage:
    cd recommendation_backend
    python scripts/train_offline.py
    python scripts/train_offline.py --epochs 200 --pairs-per-epoch 1048576 --patience 10
"""

import argparse
import json
import random
import sys
from datetime import UTC, datetime
from pathlib import Path

import numpy as np
import pandas as pd
import torch

# Add project root to path
sys.path.insert(0, str(Path(__file__).parent.parent))

from app.core.config import get_settings
from app.model_serving_service.lightgcn_model import LightGCN, bpr_loss


def build_normalized_adjacency(
    interactions: pd.DataFrame, num_users: int, num_movies: int
) -> torch.Tensor:
    user_idx = interactions["user_index"].astype(int).to_numpy()
    movie_idx = interactions["movie_index"].astype(int).to_numpy() + num_users

    rows = np.concatenate([user_idx, movie_idx])
    cols = np.concatenate([movie_idx, user_idx])
    values = np.ones(len(rows), dtype=np.float32)
    n = num_users + num_movies

    degree = np.zeros(n, dtype=np.float32)
    np.add.at(degree, rows, values)
    norm_vals = values / np.sqrt(np.maximum(degree[rows], 1) * np.maximum(degree[cols], 1))

    indices = torch.tensor(np.vstack([rows, cols]), dtype=torch.long)
    tensor_vals = torch.tensor(norm_vals, dtype=torch.float32)
    return torch.sparse_coo_tensor(indices, tensor_vals, (n, n)).coalesce()


def sample_negative(user: int, pos_items: set[int], all_items: set[int]) -> int:
    candidates = list(all_items - pos_items)
    return random.choice(candidates) if candidates else random.choice(list(all_items))


def evaluate_ndcg10_sample(
    model: LightGCN,
    adjacency: torch.Tensor,
    val_df: pd.DataFrame,
    user_mapping: dict[str, int],
    index_to_movie: dict[int, str],
    train_seen: dict[int, set[int]],
    sample_size: int = 1000,
) -> float:
    model.eval()
    with torch.no_grad():
        u_emb, m_emb = model(adjacency)
    u_np = u_emb.numpy()
    m_np = m_emb.numpy()

    # Lấy users có trong val và biết user_index
    val_known = val_df[val_df["is_known_user"].fillna(False) & val_df["is_known_movie"].fillna(False)]
    # Build: user_id → set of relevant movie_index
    relevant_by_idx: dict[int, set[int]] = {}
    for _, row in val_known.iterrows():
        uid = str(row["user_id"])
        u_idx = user_mapping.get(uid)
        m_idx = row["movie_index"]
        if u_idx is not None and pd.notna(m_idx):
            relevant_by_idx.setdefault(u_idx, set()).add(int(m_idx))

    eval_users = list(relevant_by_idx.keys())
    if not eval_users:
        return 0.0

    random.shuffle(eval_users)
    eval_users = eval_users[:sample_size]

    hits = 0.0
    ndcg = 0.0
    for u_idx in eval_users:
        scores = m_np @ u_np[u_idx]
        # Mask train items
        for seen_m in train_seen.get(u_idx, set()):
            if seen_m < len(scores):
                scores[seen_m] = -np.inf
        top10 = set(np.argsort(scores)[::-1][:10])
        rel = relevant_by_idx[u_idx]
        hit = bool(top10 & rel)
        hits += float(hit)
        if hit:
            for rank, m in enumerate(np.argsort(scores)[::-1][:10], start=1):
                if m in rel:
                    ndcg += 1.0 / np.log2(rank + 1)
                    break

    n = len(eval_users)
    print(f"      [eval sample={n}] HR@10={hits/n:.4f} | NDCG@10={ndcg/n:.4f}")
    return ndcg / n


def save_model(
    model: LightGCN,
    adjacency: torch.Tensor,
    args: argparse.Namespace,
    user_mapping: dict[str, int],
    movie_mapping: dict[str, int],
    dataset_version: str,
    dataset_num_interactions: int,
    dataset_quality: dict,
    best_epoch: int,
    best_ndcg: float,
    artifacts_dir: Path,
) -> Path:
    model.eval()
    with torch.no_grad():
        u_emb, m_emb = model(adjacency)

    version = f"lightgcn_{datetime.now(UTC).strftime('%Y%m%d_%H%M%S')}"
    artifact_dir = artifacts_dir / "models" / "lightgcn" / version
    artifact_dir.mkdir(parents=True, exist_ok=True)

    torch.save(model.state_dict(), artifact_dir / "model.pt")
    np.save(artifact_dir / "user_embeddings.npy", u_emb.numpy())
    np.save(artifact_dir / "movie_embeddings.npy", m_emb.numpy())
    (artifact_dir / "user_mapping.json").write_text(json.dumps(user_mapping))
    (artifact_dir / "movie_mapping.json").write_text(json.dumps(movie_mapping))
    contains_synthetic_users = any(
        str(user_id).lower().startswith(
            ("seed-user-", "synthetic-", "test-user-", "demo-user-")
        )
        for user_id in user_mapping
    )
    contains_bootstrap_events = bool(dataset_quality.get("contains_bootstrap_events", False))

    manifest = {
        "model_name": "lightgcn",
        "model_version": version,
        "dataset_version": dataset_version,
        "trained_at": datetime.now(UTC).isoformat(),
        "created_at": datetime.now(UTC).isoformat(),
        "num_users": len(user_mapping),
        "num_movies": len(movie_mapping),
        "num_interactions": dataset_num_interactions,
        "data_quality": {
            "num_interactions": dataset_num_interactions,
            "contains_synthetic_users": contains_synthetic_users,
            "contains_bootstrap_events": contains_bootstrap_events,
            "bootstrap_event_count": int(dataset_quality.get("bootstrap_event_count", 0)),
        },
        "best_epoch": best_epoch,
        "best_val_ndcg10": round(best_ndcg, 6),
        "hyperparams": {
            "embedding_dim": args.embedding_dim,
            "num_layers": args.num_layers,
            "lr": args.lr,
            "l2": args.l2,
            "pairs_per_epoch": args.pairs_per_epoch,
            "epochs": args.epochs,
            "patience": args.patience,
        },
        "metrics": {"hr@10": 0.0, "ndcg@10": 0.0},
        "artifact_paths": {
            "model": str(artifact_dir / "model.pt"),
            "user_embeddings": str(artifact_dir / "user_embeddings.npy"),
            "movie_embeddings": str(artifact_dir / "movie_embeddings.npy"),
            "user_mapping": str(artifact_dir / "user_mapping.json"),
            "movie_mapping": str(artifact_dir / "movie_mapping.json"),
        },
        "status": "candidate",
    }
    (artifact_dir / "manifest.json").write_text(json.dumps(manifest, indent=2))

    # Copy to latest
    latest_dir = artifacts_dir / "models" / "lightgcn" / "latest"
    latest_dir.mkdir(parents=True, exist_ok=True)
    for f in artifact_dir.iterdir():
        (latest_dir / f.name).write_bytes(f.read_bytes())

    return artifact_dir


def main() -> None:
    parser = argparse.ArgumentParser(description="Offline LightGCN training for MovieLens 32M")
    parser.add_argument("--epochs", type=int, default=200, help="Max epochs (default: 200)")
    parser.add_argument("--pairs-per-epoch", type=int, default=524288, help="BPR pairs sampled per epoch (default: 524288 ≈ 512K)")
    parser.add_argument("--patience", type=int, default=10, help="Early stopping patience (default: 10)")
    parser.add_argument("--eval-every", type=int, default=5, help="Evaluate every N epochs (default: 5)")
    parser.add_argument("--eval-sample", type=int, default=1000, help="Val users sample for eval (default: 1000)")
    parser.add_argument("--embedding-dim", type=int, default=64, help="Embedding dimension (default: 64)")
    parser.add_argument("--num-layers", type=int, default=2, help="LightGCN layers (default: 2)")
    parser.add_argument("--lr", type=float, default=0.001, help="Learning rate (default: 0.001)")
    parser.add_argument("--l2", type=float, default=1e-4, help="L2 regularization (default: 1e-4)")
    parser.add_argument("--artifacts-dir", default="artifacts", help="Artifacts directory")
    parser.add_argument("--seed", type=int, default=0)
    args = parser.parse_args()

    artifacts_dir = Path(args.artifacts_dir)
    dataset_dir = artifacts_dir / "datasets"
    train_path = dataset_dir / "train.parquet"

    if not train_path.exists():
        print("ERROR: artifacts/datasets/train.parquet không tồn tại.")
        print("       Chạy trước: python scripts/import_movielens.py")
        sys.exit(1)

    print("=" * 60)
    print("LightGCN Offline Training — MovieLens 32M")
    print("=" * 60)

    # Load data
    print("[1/4] Loading dataset ...")
    train = pd.read_parquet(train_path)
    val = pd.read_parquet(dataset_dir / "val.parquet")
    user_mapping: dict[str, int] = json.loads((dataset_dir / "user_mapping.json").read_text())
    movie_mapping: dict[str, int] = json.loads((dataset_dir / "movie_mapping.json").read_text())
    dataset_manifest: dict = json.loads((dataset_dir / "manifest.json").read_text())
    dataset_version = dataset_manifest.get("dataset_version", "unknown")
    dataset_num_interactions = int(
        dataset_manifest.get(
            "num_interactions",
            dataset_manifest.get("num_train_interactions", len(train)),
        )
    )

    train = train[
        train["is_known_user"].fillna(True) & train["is_known_movie"].fillna(True)
    ].copy()
    train["user_index"] = train["user_index"].astype(int)
    train["movie_index"] = train["movie_index"].astype(int)

    num_users = len(user_mapping)
    num_movies = len(movie_mapping)
    print(f"      Users: {num_users:,} | Movies: {num_movies:,} | Train interactions: {len(train):,}")
    print(f"      Config: embed_dim={args.embedding_dim} layers={args.num_layers} lr={args.lr} pairs/epoch={args.pairs_per_epoch:,}")

    # Build adjacency
    print("[2/4] Building normalized adjacency matrix ...")
    adjacency = build_normalized_adjacency(train, num_users, num_movies)
    print(
        f"      Adjacency: {num_users + num_movies:,} nodes, "
        f"{adjacency._nnz():,} non-zeros"
    )

    # Positive pairs & lookup structures
    pos_pairs = list(zip(train["user_index"].tolist(), train["movie_index"].tolist()))
    user_pos_items: dict[int, set[int]] = {}
    for u, m in pos_pairs:
        user_pos_items.setdefault(u, set()).add(m)
    all_movies = set(range(num_movies))
    train_seen: dict[int, set[int]] = user_pos_items  # alias for eval

    index_to_movie = {v: k for k, v in movie_mapping.items()}

    # Model
    random.seed(args.seed)
    torch.manual_seed(args.seed)
    model = LightGCN(
        num_users=num_users,
        num_items=num_movies,
        embedding_dim=args.embedding_dim,
        num_layers=args.num_layers,
    )
    optimizer = torch.optim.Adam(model.parameters(), lr=args.lr)
    n_sample = min(args.pairs_per_epoch, len(pos_pairs))

    print(f"[3/4] Training ({args.epochs} max epochs, early stopping patience={args.patience}) ...")
    best_ndcg = -1.0
    best_epoch = 0
    patience_count = 0
    best_state: dict | None = None

    for epoch in range(1, args.epochs + 1):
        model.train()

        # ONE full forward pass per epoch (efficient!)
        user_emb, movie_emb = model(adjacency)

        # Sample BPR triples
        sampled = random.sample(pos_pairs, n_sample)
        users_t = torch.tensor([p[0] for p in sampled], dtype=torch.long)
        pos_t = torch.tensor([p[1] for p in sampled], dtype=torch.long)
        neg_t = torch.tensor(
            [sample_negative(p[0], user_pos_items.get(p[0], set()), all_movies) for p in sampled],
            dtype=torch.long,
        )

        loss = bpr_loss(user_emb[users_t], movie_emb[pos_t], movie_emb[neg_t], args.l2)
        optimizer.zero_grad()
        loss.backward()
        optimizer.step()

        print(f"Epoch {epoch:>3}/{args.epochs} | BPR Loss: {loss.item():.4f}", end="")

        # Evaluate
        if epoch % args.eval_every == 0 or epoch == args.epochs:
            print()
            ndcg = evaluate_ndcg10_sample(
                model, adjacency, val, user_mapping, index_to_movie,
                train_seen, sample_size=args.eval_sample,
            )
            if ndcg > best_ndcg:
                best_ndcg = ndcg
                best_epoch = epoch
                patience_count = 0
                best_state = {k: v.clone() for k, v in model.state_dict().items()}
                print(f"      *** New best! Epoch {epoch}, NDCG@10={best_ndcg:.4f} ***")
            else:
                patience_count += 1
                if patience_count >= args.patience:
                    print(f"\nEarly stopping at epoch {epoch}. Best: epoch {best_epoch}, NDCG@10={best_ndcg:.4f}")
                    break
        else:
            print()

    # Save best model
    print(f"\n[4/4] Saving best model (epoch {best_epoch}, Val NDCG@10={best_ndcg:.4f}) ...")
    if best_state:
        model.load_state_dict(best_state)

    artifact_dir = save_model(
        model, adjacency, args, user_mapping, movie_mapping,
        dataset_version, dataset_num_interactions,
        dataset_manifest.get("data_quality", {}),
        best_epoch, best_ndcg, artifacts_dir,
    )

    print(f"\nModel saved: {artifact_dir}")
    print(f"Best epoch:  {best_epoch}")
    print(f"Val NDCG@10: {best_ndcg:.4f}")
    print("\nNext step: python -m app.training_pipeline.evaluate")


if __name__ == "__main__":
    main()
