from datetime import UTC, datetime
from pathlib import Path

import pandas as pd
from sqlalchemy import select

from app.core.config import get_settings
from app.core.database import SessionLocal
from app.event_service.models import RecommendationEvent
from app.training_pipeline.io import ensure_dir, write_json
from app.training_pipeline.split import add_known_mapping_columns, temporal_split_interactions


def apply_time_decay(
    events: pd.DataFrame,
    now: datetime,
    half_life_days: float,
) -> pd.DataFrame:
    """Exponentially decay event weights by age so recent taste dominates
    training. half_life_days=0 disables decay (legacy behaviour)."""
    if half_life_days <= 0 or events.empty:
        return events
    timestamps = pd.to_datetime(events["timestamp"], utc=True)
    age_days = ((now - timestamps).dt.total_seconds() / 86_400).clip(lower=0.0)
    decayed = events.copy()
    decayed["event_weight"] = events["event_weight"] * (0.5 ** (age_days / half_life_days))
    return decayed


def build_dataset() -> Path:
    settings = get_settings()
    dataset_dir = ensure_dir(settings.artifacts_dir / "datasets")
    dataset_version = datetime.now(UTC).strftime("dataset_%Y%m%d_%H%M%S")

    with SessionLocal() as db:
        rows = db.execute(
            select(
                RecommendationEvent.user_id,
                RecommendationEvent.movie_id,
                RecommendationEvent.event_weight,
                RecommendationEvent.timestamp,
                RecommendationEvent.event_type,
                RecommendationEvent.rating,
                RecommendationEvent.session_id,
            ).where(
                (RecommendationEvent.event_weight != 0)
                | (RecommendationEvent.event_type == "rating_removed")
            )
        ).all()

    raw = pd.DataFrame(
        rows,
        columns=[
            "user_id", "movie_id", "event_weight", "timestamp", "event_type", "rating",
            "session_id",
        ],
    )
    bootstrap_event_count = (
        int(raw["session_id"].fillna("").str.startswith("bootstrap-real:").sum())
        if not raw.empty else 0
    )
    if raw.empty:
        clean = pd.DataFrame(
            columns=["user_id", "movie_id", "score", "last_timestamp"]
        )
        user_mapping: dict[str, int] = {}
        movie_mapping: dict[str, int] = {}
    else:
        rating_rows = (
            raw[raw["event_type"].isin(["rating", "rating_removed"])]
            .sort_values("timestamp")
            .drop_duplicates(["user_id", "movie_id"], keep="last")
        )
        rating_rows = rating_rows[rating_rows["event_type"] == "rating"]
        other_rows = raw[~raw["event_type"].isin(["rating", "rating_removed"])]
        raw = pd.concat([other_rows, rating_rows], ignore_index=True)
        raw = apply_time_decay(raw, datetime.now(UTC), settings.dataset_half_life_days)
        clean = (
            raw.groupby(["user_id", "movie_id"])
            .agg(score=("event_weight", "sum"), last_timestamp=("timestamp", "max"))
            .reset_index()
        )
        clean = clean[clean["score"] > 0].copy()

    split = temporal_split_interactions(clean)
    train = split.train.copy()
    user_ids = sorted(train["user_id"].astype(str).unique().tolist()) if not train.empty else []
    movie_ids = sorted(train["movie_id"].astype(str).unique().tolist()) if not train.empty else []
    user_mapping = {user_id: index for index, user_id in enumerate(user_ids)}
    movie_mapping = {movie_id: index for index, movie_id in enumerate(movie_ids)}

    train = add_known_mapping_columns(train, user_mapping, movie_mapping)
    val = add_known_mapping_columns(split.val, user_mapping, movie_mapping)
    test = add_known_mapping_columns(split.test, user_mapping, movie_mapping)
    for frame in (train, val, test):
        if "user_index" in frame:
            frame["user_index"] = frame["user_index"].astype("Int64")
            frame["movie_index"] = frame["movie_index"].astype("Int64")

    train_path = dataset_dir / "train.parquet"
    val_path = dataset_dir / "val.parquet"
    test_path = dataset_dir / "test.parquet"
    interactions_path = dataset_dir / "interactions.parquet"
    clean.to_parquet(interactions_path, index=False)
    train.to_parquet(train_path, index=False)
    val.to_parquet(val_path, index=False)
    test.to_parquet(test_path, index=False)
    write_json(dataset_dir / "user_mapping.json", user_mapping)
    write_json(dataset_dir / "movie_mapping.json", movie_mapping)
    write_json(
        dataset_dir / "manifest.json",
        {
            "dataset_version": dataset_version,
            "created_at": datetime.now(UTC).isoformat(),
            "num_users": len(user_mapping),
            "num_movies": len(movie_mapping),
            "num_interactions": int(len(clean)),
            "split_sizes": {
                "train": int(len(train)),
                "val": int(len(val)),
                "test": int(len(test)),
            },
            "half_life_days": settings.dataset_half_life_days,
            "split_strategy": "temporal",
            "event_weights_version": "v2_time_decay",
            "data_quality": {
                "bootstrap_event_count": bootstrap_event_count,
                "contains_bootstrap_events": bootstrap_event_count > 0,
            },
            "user_mapping_file": str(dataset_dir / "user_mapping.json"),
            "movie_mapping_file": str(dataset_dir / "movie_mapping.json"),
            "interactions_file": str(interactions_path),
            "train_file": str(train_path),
            "val_file": str(val_path),
            "test_file": str(test_path),
        },
    )
    return train_path


def main() -> None:
    path = build_dataset()
    print(f"Dataset written to {path}")


if __name__ == "__main__":
    main()
