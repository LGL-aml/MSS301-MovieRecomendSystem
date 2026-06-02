import pandas as pd

from app.training_pipeline.split import add_known_mapping_columns, temporal_split_interactions


def _interactions() -> pd.DataFrame:
    return pd.DataFrame(
        [
            {"user_id": "u1", "movie_id": "m1", "score": 1, "last_timestamp": "2026-01-01"},
            {"user_id": "u1", "movie_id": "m2", "score": 1, "last_timestamp": "2026-01-02"},
            {"user_id": "u2", "movie_id": "m2", "score": 1, "last_timestamp": "2026-01-03"},
            {"user_id": "u2", "movie_id": "m3", "score": 1, "last_timestamp": "2026-01-04"},
            {"user_id": "u3", "movie_id": "m4", "score": 1, "last_timestamp": "2026-01-05"},
        ]
    )


def test_temporal_split_order() -> None:
    split = temporal_split_interactions(_interactions(), train_ratio=0.6, val_ratio=0.2)

    assert split.train["last_timestamp"].max() < split.val["last_timestamp"].min()
    assert split.val["last_timestamp"].max() < split.test["last_timestamp"].min()


def test_temporal_split_no_leakage() -> None:
    split = temporal_split_interactions(_interactions(), train_ratio=0.6, val_ratio=0.2)
    train_pairs = set(zip(split.train.user_id, split.train.movie_id, strict=False))
    future_pairs = set(zip(split.val.user_id, split.val.movie_id, strict=False)) | set(
        zip(split.test.user_id, split.test.movie_id, strict=False)
    )

    assert train_pairs.isdisjoint(future_pairs)


def test_temporal_mapping_marks_cold_start_without_crashing() -> None:
    split = temporal_split_interactions(_interactions(), train_ratio=0.6, val_ratio=0.2)
    user_mapping = {"u1": 0, "u2": 1}
    movie_mapping = {"m1": 0, "m2": 1}

    mapped_test = add_known_mapping_columns(split.test, user_mapping, movie_mapping)

    assert mapped_test["is_known_user"].tolist() == [False]
    assert mapped_test["is_known_movie"].tolist() == [False]

