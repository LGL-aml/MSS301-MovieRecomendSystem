import random
from datetime import UTC, datetime
from pathlib import Path

import numpy as np
import pandas as pd
import torch

from app.core.config import get_settings
from app.model_serving_service.lightgcn_model import LightGCN, bpr_loss
from app.training_pipeline.io import ensure_dir, read_json, write_json
from app.training_pipeline.metrics import ndcg_at_k

TRAIN_SPLIT_REQUIRED_MESSAGE = (
    "Missing artifacts/datasets/train.parquet. Run the temporal dataset build step first "
    "so LightGCN trains only on the train split; full interactions.parquet is not valid "
    "for staging metrics."
)

DATASET_QUALITY_GATE_MESSAGE = "Dataset quality gate failed"


def validate_dataset_quality(
    interactions: pd.DataFrame,
    user_mapping: dict,
    movie_mapping: dict,
) -> None:
    """Refuse to train on degenerate data (empty exports, broken event
    ingestion) instead of silently producing a useless model."""
    settings = get_settings()
    problems: list[str] = []
    if len(interactions) < settings.dataset_min_interactions:
        problems.append(
            f"interactions {len(interactions)} < min {settings.dataset_min_interactions}"
        )
    if len(user_mapping) < settings.dataset_min_users:
        problems.append(f"users {len(user_mapping)} < min {settings.dataset_min_users}")
    if len(movie_mapping) < settings.dataset_min_movies:
        problems.append(f"movies {len(movie_mapping)} < min {settings.dataset_min_movies}")
    if problems:
        raise RuntimeError(f"{DATASET_QUALITY_GATE_MESSAGE}: {'; '.join(problems)}")


def train_lightgcn() -> Path:
    settings = get_settings()
    dataset_dir = settings.artifacts_dir / "datasets"
    interactions_path = dataset_dir / "train.parquet"
    if not interactions_path.exists():
        raise FileNotFoundError(TRAIN_SPLIT_REQUIRED_MESSAGE)
    interactions = pd.read_parquet(interactions_path)
    if "is_known_user" in interactions and "is_known_movie" in interactions:
        interactions = interactions[
            interactions["is_known_user"].fillna(True)
            & interactions["is_known_movie"].fillna(True)
        ].copy()
    interactions["user_index"] = interactions["user_index"].astype(int)
    interactions["movie_index"] = interactions["movie_index"].astype(int)
    user_mapping = read_json(dataset_dir / "user_mapping.json")
    movie_mapping = read_json(dataset_dir / "movie_mapping.json")
    dataset_manifest_path = dataset_dir / "manifest.json"
    dataset_manifest = read_json(dataset_manifest_path) if dataset_manifest_path.exists() else {}
    dataset_version = str(dataset_manifest.get("dataset_version", "dataset_unknown"))

    if interactions.empty or not user_mapping or not movie_mapping:
        raise RuntimeError("No positive interactions available for LightGCN training")
    validate_dataset_quality(interactions, user_mapping, movie_mapping)

    num_users = len(user_mapping)
    num_movies = len(movie_mapping)
    model = LightGCN(
        num_users=num_users,
        num_items=num_movies,
        embedding_dim=settings.lightgcn_embedding_dim,
        num_layers=settings.lightgcn_num_layers,
    )
    adjacency = _build_normalized_adjacency(interactions, num_users, num_movies)
    optimizer = torch.optim.Adam(model.parameters(), lr=settings.lightgcn_learning_rate)

    user_positive_items = _positive_items_by_user(interactions)
    all_movie_indices = set(range(num_movies))
    positive_pairs = list(
        zip(
            interactions["user_index"].astype(int),
            interactions["movie_index"].astype(int),
            strict=False,
        )
    )

    val_relevant = _val_relevant_by_user_index(dataset_dir / "val.parquet")
    early_stop_enabled = (
        settings.lightgcn_early_stop_patience > 0
        and settings.lightgcn_eval_every > 0
        and bool(val_relevant)
    )
    best_val_ndcg = -1.0
    best_embeddings: tuple[torch.Tensor, torch.Tensor] | None = None
    best_epoch: int | None = None
    evals_without_improvement = 0
    epochs_run = 0

    random.seed(0)
    torch.manual_seed(0)
    for epoch in range(settings.lightgcn_epochs):
        epochs_run = epoch + 1
        random.shuffle(positive_pairs)
        for start in range(0, len(positive_pairs), settings.lightgcn_batch_size):
            batch = positive_pairs[start : start + settings.lightgcn_batch_size]
            users = torch.tensor([pair[0] for pair in batch], dtype=torch.long)
            positives = torch.tensor([pair[1] for pair in batch], dtype=torch.long)
            negatives = torch.tensor(
                [
                    _sample_negative(user, user_positive_items, all_movie_indices)
                    for user in users.tolist()
                ],
                dtype=torch.long,
            )

            user_embeddings, movie_embeddings = model(adjacency)
            loss = bpr_loss(
                user_embeddings[users],
                movie_embeddings[positives],
                movie_embeddings[negatives],
            )
            optimizer.zero_grad()
            loss.backward()
            optimizer.step()

        if early_stop_enabled and (epoch + 1) % settings.lightgcn_eval_every == 0:
            with torch.no_grad():
                eval_user_embeddings, eval_movie_embeddings = model(adjacency)
            val_ndcg = validation_ndcg_at_10(
                eval_user_embeddings.numpy(),
                eval_movie_embeddings.numpy(),
                val_relevant,
                user_positive_items,
            )
            if val_ndcg > best_val_ndcg:
                best_val_ndcg = val_ndcg
                best_embeddings = (
                    eval_user_embeddings.detach().clone(),
                    eval_movie_embeddings.detach().clone(),
                )
                best_epoch = epoch + 1
                evals_without_improvement = 0
            else:
                evals_without_improvement += 1
                if evals_without_improvement >= settings.lightgcn_early_stop_patience:
                    break

    if best_embeddings is not None:
        user_embeddings, movie_embeddings = best_embeddings
    else:
        with torch.no_grad():
            user_embeddings, movie_embeddings = model(adjacency)
    version = datetime.now(UTC).strftime("lightgcn_%Y%m%d_%H%M%S")
    artifact_dir = ensure_dir(settings.artifacts_dir / "models" / "lightgcn" / version)

    torch.save(model.state_dict(), artifact_dir / "model.pt")
    np.save(artifact_dir / "user_embeddings.npy", user_embeddings.detach().numpy())
    np.save(artifact_dir / "movie_embeddings.npy", movie_embeddings.detach().numpy())
    write_json(artifact_dir / "user_mapping.json", user_mapping)
    write_json(artifact_dir / "movie_mapping.json", movie_mapping)
    contains_synthetic_users = any(
        str(user_id).lower().startswith(("seed-user-", "synthetic-", "test-user-", "demo-user-"))
        for user_id in user_mapping
    )
    manifest = {
        "model_name": "lightgcn",
        "model_version": version,
        "dataset_version": dataset_version,
        "trained_at": datetime.now(UTC).isoformat(),
        "created_at": datetime.now(UTC).isoformat(),
        "num_users": num_users,
        "num_movies": num_movies,
        "num_interactions": int(dataset_manifest.get("num_interactions", len(interactions))),
        "data_quality": {
            "num_interactions": int(
                dataset_manifest.get("num_interactions", len(interactions))
            ),
            "contains_synthetic_users": contains_synthetic_users,
        },
        "metrics": {"hr@10": 0.0, "ndcg@10": 0.0},
        "training": {
            "epochs_configured": settings.lightgcn_epochs,
            "epochs_run": epochs_run,
            "early_stopping_enabled": early_stop_enabled,
            "best_epoch": best_epoch,
            "best_val_ndcg@10": round(best_val_ndcg, 6) if best_val_ndcg >= 0 else None,
        },
        "artifact_paths": {
            "model": str(artifact_dir / "model.pt"),
            "user_embeddings": str(artifact_dir / "user_embeddings.npy"),
            "movie_embeddings": str(artifact_dir / "movie_embeddings.npy"),
            "user_mapping": str(artifact_dir / "user_mapping.json"),
            "movie_mapping": str(artifact_dir / "movie_mapping.json"),
        },
        "status": "candidate",
    }
    write_json(artifact_dir / "manifest.json", manifest)
    _copy_latest(artifact_dir, settings.artifacts_dir / "models" / "lightgcn" / "latest")
    return artifact_dir


def _build_normalized_adjacency(
    interactions: pd.DataFrame, num_users: int, num_movies: int
) -> torch.Tensor:
    user_indices = interactions["user_index"].astype(int).to_numpy()
    movie_indices = interactions["movie_index"].astype(int).to_numpy() + num_users

    rows = np.concatenate([user_indices, movie_indices])
    cols = np.concatenate([movie_indices, user_indices])
    values = np.ones(len(rows), dtype=np.float32)
    node_count = num_users + num_movies

    degree = np.zeros(node_count, dtype=np.float32)
    np.add.at(degree, rows, values)
    norm_values = values / np.sqrt(np.maximum(degree[rows], 1) * np.maximum(degree[cols], 1))

    indices = torch.tensor(np.vstack([rows, cols]), dtype=torch.long)
    tensor_values = torch.tensor(norm_values, dtype=torch.float32)
    return torch.sparse_coo_tensor(indices, tensor_values, (node_count, node_count)).coalesce()


def _val_relevant_by_user_index(val_path: Path) -> dict[int, set[int]]:
    """Validation positives keyed by train-time indices; only users/movies
    already in the training mappings can be scored."""
    if not val_path.exists():
        return {}
    val = pd.read_parquet(val_path)
    if val.empty or "is_known_user" not in val or "is_known_movie" not in val:
        return {}
    known = val[val["is_known_user"].fillna(False) & val["is_known_movie"].fillna(False)]
    relevant: dict[int, set[int]] = {}
    for row in known.itertuples(index=False):
        relevant.setdefault(int(row.user_index), set()).add(int(row.movie_index))
    return relevant


def validation_ndcg_at_10(
    user_embeddings: np.ndarray,
    movie_embeddings: np.ndarray,
    val_relevant: dict[int, set[int]],
    train_seen: dict[int, set[int]],
    k: int = 10,
) -> float:
    """Mean NDCG@k over validation users, excluding train-seen movies."""
    if not val_relevant:
        return 0.0
    ndcgs: list[float] = []
    for user_index, relevant in val_relevant.items():
        if user_index >= len(user_embeddings):
            continue
        scores = movie_embeddings @ user_embeddings[user_index]
        for seen_index in train_seen.get(user_index, set()):
            if seen_index < len(scores):
                scores[seen_index] = -np.inf
        top_indices = np.argsort(scores)[::-1][:k]
        recommended = [str(int(index)) for index in top_indices]
        ndcgs.append(ndcg_at_k(recommended, {str(index) for index in relevant}, k))
    return float(sum(ndcgs) / len(ndcgs)) if ndcgs else 0.0


def _positive_items_by_user(interactions: pd.DataFrame) -> dict[int, set[int]]:
    result: dict[int, set[int]] = {}
    for row in interactions.itertuples(index=False):
        result.setdefault(int(row.user_index), set()).add(int(row.movie_index))
    return result


def _sample_negative(user_index: int, positives: dict[int, set[int]], all_items: set[int]) -> int:
    candidates = list(all_items - positives.get(user_index, set()))
    if not candidates:
        return random.choice(list(all_items))
    return random.choice(candidates)


def _copy_latest(source: Path, destination: Path) -> None:
    ensure_dir(destination)
    for path in source.iterdir():
        target = destination / path.name
        target.write_bytes(path.read_bytes())


def main() -> None:
    artifact_dir = train_lightgcn()
    print(f"Model artifact written to {artifact_dir}")


if __name__ == "__main__":
    main()
