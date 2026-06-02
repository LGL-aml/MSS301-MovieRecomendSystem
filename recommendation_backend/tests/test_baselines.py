import pandas as pd

from app.training_pipeline.baselines import popular_movies_baseline


def test_popular_baseline_returns_top_movies() -> None:
    train = pd.DataFrame(
        [
            {"movie_id": "m1", "score": 1},
            {"movie_id": "m2", "score": 5},
            {"movie_id": "m1", "score": 3},
        ]
    )

    assert popular_movies_baseline(train, 2) == ["m2", "m1"]

