from dataclasses import dataclass

import pandas as pd


@dataclass(frozen=True)
class TemporalSplit:
    train: pd.DataFrame
    val: pd.DataFrame
    test: pd.DataFrame


def temporal_split_interactions(
    interactions: pd.DataFrame,
    train_ratio: float = 0.8,
    val_ratio: float = 0.1,
) -> TemporalSplit:
    if interactions.empty:
        return TemporalSplit(
            train=interactions.copy(),
            val=interactions.copy(),
            test=interactions.copy(),
        )
    if train_ratio <= 0 or val_ratio < 0 or train_ratio + val_ratio >= 1:
        raise ValueError("Expected 0 < train_ratio and train_ratio + val_ratio < 1")

    sorted_interactions = interactions.sort_values("last_timestamp", ascending=True).reset_index(
        drop=True
    )
    total = len(sorted_interactions)
    train_end = max(1, int(total * train_ratio))
    val_end = min(total, max(train_end, int(total * (train_ratio + val_ratio))))
    if total >= 3 and val_end == train_end:
        val_end += 1
    if val_end > total:
        val_end = total

    return TemporalSplit(
        train=sorted_interactions.iloc[:train_end].copy(),
        val=sorted_interactions.iloc[train_end:val_end].copy(),
        test=sorted_interactions.iloc[val_end:].copy(),
    )


def add_known_mapping_columns(
    split: pd.DataFrame,
    user_mapping: dict[str, int],
    movie_mapping: dict[str, int],
) -> pd.DataFrame:
    mapped = split.copy()
    mapped["user_index"] = mapped["user_id"].astype(str).map(user_mapping)
    mapped["movie_index"] = mapped["movie_id"].astype(str).map(movie_mapping)
    mapped["is_known_user"] = mapped["user_index"].notna()
    mapped["is_known_movie"] = mapped["movie_index"].notna()
    return mapped

