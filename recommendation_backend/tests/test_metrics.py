from app.training_pipeline.metrics import (
    hit_rate_at_k,
    ndcg_at_k,
    precision_at_k,
    recall_at_k,
)


def test_hit_rate_at_k() -> None:
    assert hit_rate_at_k(["m1", "m2"], {"m2"}, 2) == 1.0
    assert hit_rate_at_k(["m1"], {"m2"}, 1) == 0.0


def test_ndcg_at_k() -> None:
    assert ndcg_at_k(["m2"], {"m2"}, 1) == 1.0
    assert ndcg_at_k(["m1", "m2"], {"m2"}, 2) < 1.0


def test_recall_precision_at_k() -> None:
    recommended = ["m1", "m2", "m3"]
    relevant = {"m2", "m4"}

    assert recall_at_k(recommended, relevant, 3) == 0.5
    assert precision_at_k(recommended, relevant, 3) == 1 / 3

