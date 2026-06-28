"""
Import MovieLens 32M ratings into the training dataset format.
Implements temporal leave-two-out split per user (matching paper methodology).

Usage:
    python scripts/import_movielens.py --ml-dir ~/Downloads/ml-32m
"""

import argparse
import json
import sys
import zipfile
from datetime import UTC, datetime
from pathlib import Path

import pandas as pd

RATING_THRESHOLD = 4.0
MIN_INTERACTIONS = 3  # user cần >= 3 positive interactions để có train + val + test


def load_ratings(ml_dir: Path) -> pd.DataFrame:
    ratings_path = ml_dir / "ratings.csv"
    print(f"[1/5] Loading {ratings_path} ...")
    df = pd.read_csv(
        ratings_path,
        dtype={"userId": str, "movieId": str, "rating": float, "timestamp": int},
    )
    print(f"      {len(df):,} total ratings loaded")
    return df


def filter_positive(df: pd.DataFrame) -> pd.DataFrame:
    pos = df[df["rating"] >= RATING_THRESHOLD].copy()
    print(f"[2/5] Filter rating >= {RATING_THRESHOLD}: {len(pos):,} positive interactions")
    return pos


def per_user_leave_two_out(
    df: pd.DataFrame,
) -> tuple[pd.DataFrame, pd.DataFrame, pd.DataFrame]:
    """
    Temporal leave-two-out split (đúng như paper):
    - Sort theo timestamp trong mỗi user
    - Latest interaction  → test
    - 2nd latest         → val
    - Phần còn lại       → train
    - User có < 3 interactions → tất cả vào train, bỏ qua val/test
    """
    print("[3/5] Per-user temporal leave-two-out split ...")
    df = df.sort_values(["userId", "timestamp"]).reset_index(drop=True)

    user_counts = df.groupby("userId").size()
    eligible = set(user_counts[user_counts >= MIN_INTERACTIONS].index)
    print(f"      Eligible users (>= {MIN_INTERACTIONS} interactions): {len(eligible):,}")

    df["_rank"] = df.groupby("userId").cumcount(ascending=True) + 1
    df["_total"] = df.groupby("userId")["userId"].transform("count")

    is_test = (df["userId"].isin(eligible)) & (df["_rank"] == df["_total"])
    is_val = (df["userId"].isin(eligible)) & (df["_rank"] == df["_total"] - 1)

    test = df[is_test].copy()
    val = df[is_val].copy()
    train = df[~is_test & ~is_val].copy()

    for frame in (train, val, test):
        frame.drop(columns=["_rank", "_total"], inplace=True)

    print(f"      Train: {len(train):,} | Val: {len(val):,} ({val['userId'].nunique():,} users) | Test: {len(test):,} ({test['userId'].nunique():,} users)")
    return train, val, test


def build_mappings(train: pd.DataFrame) -> tuple[dict[str, int], dict[str, int]]:
    user_ids = sorted(train["userId"].unique().tolist())
    movie_ids = sorted(train["movieId"].unique().tolist())
    return (
        {uid: idx for idx, uid in enumerate(user_ids)},
        {mid: idx for idx, mid in enumerate(movie_ids)},
    )


def add_indices(
    df: pd.DataFrame,
    user_mapping: dict[str, int],
    movie_mapping: dict[str, int],
) -> pd.DataFrame:
    out = df.copy().rename(
        columns={"userId": "user_id", "movieId": "movie_id", "timestamp": "last_timestamp"}
    )
    out["score"] = 1.0
    out["user_index"] = out["user_id"].map(user_mapping)
    out["movie_index"] = out["movie_id"].map(movie_mapping)
    out["is_known_user"] = out["user_index"].notna()
    out["is_known_movie"] = out["movie_index"].notna()
    out["user_index"] = out["user_index"].astype("Int64")
    out["movie_index"] = out["movie_index"].astype("Int64")
    return out


def main() -> None:
    parser = argparse.ArgumentParser(description="Import MovieLens 32M into training artifacts")
    parser.add_argument(
        "--ml-dir",
        default=str(Path.home() / "Downloads/ml-32m"),
        help="Path to unzipped ml-32m directory (default: ~/Downloads/ml-32m)",
    )
    parser.add_argument(
        "--ml-zip",
        default=str(Path.home() / "Downloads/ml-32m.zip"),
        help="Path to ml-32m.zip (auto-extract nếu --ml-dir chưa tồn tại)",
    )
    parser.add_argument(
        "--artifacts-dir",
        default="artifacts",
        help="Output artifacts directory (default: artifacts/)",
    )
    args = parser.parse_args()

    ml_dir = Path(args.ml_dir)
    artifacts_dir = Path(args.artifacts_dir)
    dataset_dir = artifacts_dir / "datasets"

    # Auto-extract zip nếu cần
    if not ml_dir.exists():
        zip_path = Path(args.ml_zip)
        if not zip_path.exists():
            print(f"ERROR: không tìm thấy {ml_dir} hoặc {zip_path}")
            sys.exit(1)
        print(f"Extracting {zip_path} ...")
        with zipfile.ZipFile(zip_path, "r") as zf:
            zf.extractall(ml_dir.parent)
        print(f"      Extracted to {ml_dir.parent}")

    dataset_dir.mkdir(parents=True, exist_ok=True)

    # Load & filter
    ratings = load_ratings(ml_dir)
    positive = filter_positive(ratings)

    # Split
    train, val, test = per_user_leave_two_out(positive)

    # Build mappings từ train set
    print("[4/5] Building user/movie mappings ...")
    user_mapping, movie_mapping = build_mappings(train)
    print(f"      {len(user_mapping):,} users | {len(movie_mapping):,} movies")

    # Add indices & save
    print("[5/5] Saving artifacts ...")
    train_out = add_indices(train, user_mapping, movie_mapping)
    val_out = add_indices(val, user_mapping, movie_mapping)
    test_out = add_indices(test, user_mapping, movie_mapping)

    train_out.to_parquet(dataset_dir / "train.parquet", index=False)
    val_out.to_parquet(dataset_dir / "val.parquet", index=False)
    test_out.to_parquet(dataset_dir / "test.parquet", index=False)

    all_out = pd.concat([train_out, val_out, test_out], ignore_index=True)
    all_out.to_parquet(dataset_dir / "interactions.parquet", index=False)

    (dataset_dir / "user_mapping.json").write_text(json.dumps(user_mapping))
    (dataset_dir / "movie_mapping.json").write_text(json.dumps(movie_mapping))

    dataset_version = f"movielens32m_{datetime.now(UTC).strftime('%Y%m%d_%H%M%S')}"
    manifest = {
        "dataset_version": dataset_version,
        "created_at": datetime.now(UTC).isoformat(),
        "source": "movielens-32m",
        "split_strategy": "temporal_leave_two_out_per_user",
        "rating_threshold": RATING_THRESHOLD,
        "num_users": len(user_mapping),
        "num_movies": len(movie_mapping),
        "num_train_interactions": len(train_out),
        "num_val_users": int(val_out["is_known_user"].sum()),
        "num_test_users": int(test_out["is_known_user"].sum()),
        "user_mapping_file": str(dataset_dir / "user_mapping.json"),
        "movie_mapping_file": str(dataset_dir / "movie_mapping.json"),
        "train_file": str(dataset_dir / "train.parquet"),
        "val_file": str(dataset_dir / "val.parquet"),
        "test_file": str(dataset_dir / "test.parquet"),
    }
    (dataset_dir / "manifest.json").write_text(json.dumps(manifest, indent=2))

    print(f"\nDone! Artifacts saved to {dataset_dir}/")
    print(json.dumps(manifest, indent=2))


if __name__ == "__main__":
    main()
