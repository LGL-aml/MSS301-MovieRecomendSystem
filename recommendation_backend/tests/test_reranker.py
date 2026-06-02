from app.recommendation_service.reranker import diversity_rerank, remove_seen, sort_and_limit
from app.shared.schemas import MovieMetadata, RecommendationItem


def test_sort_limit_and_remove_seen() -> None:
    items = [
        RecommendationItem(movie_id="m1", score=0.2, reason="x", source="test"),
        RecommendationItem(movie_id="m2", score=0.9, reason="x", source="test"),
        RecommendationItem(movie_id="m3", score=0.5, reason="x", source="test"),
    ]

    unseen = remove_seen(items, {"m2"})
    ranked = sort_and_limit(unseen, 1)

    assert [item.movie_id for item in ranked] == ["m3"]


def test_diversity_rerank_penalizes_repeated_metadata() -> None:
    items = [
        RecommendationItem(
            movie_id="m1",
            score=1.0,
            reason="x",
            source="test",
            movie=MovieMetadata(movie_id="m1", slug="m1", title="M1", genres=["action"]),
        ),
        RecommendationItem(
            movie_id="m2",
            score=0.99,
            reason="x",
            source="test",
            movie=MovieMetadata(movie_id="m2", slug="m2", title="M2", genres=["action"]),
        ),
        RecommendationItem(
            movie_id="m3",
            score=0.98,
            reason="x",
            source="test",
            movie=MovieMetadata(movie_id="m3", slug="m3", title="M3", genres=["drama"]),
        ),
    ]

    ranked = diversity_rerank(items, 3)

    assert [item.movie_id for item in ranked][:2] == ["m1", "m3"]

