from app.recommendation_service.filters import (
    apply_production_filters,
    filter_duplicate_movies,
    filter_inactive_movies,
    filter_missing_metadata,
    filter_watched_movies,
)
from app.recommendation_service.service import (
    rerank,
    similar_recommendations,
    trending_recommendations,
)
from app.shared.schemas import MovieMetadata, RecommendationItem


def _item(movie_id: str, movie: MovieMetadata | None = None) -> RecommendationItem:
    return RecommendationItem(movie_id=movie_id, score=1, reason="x", source="test", movie=movie)


def test_filter_watched_movies() -> None:
    assert filter_watched_movies([_item("m1"), _item("m2")], {"m1"}) == [_item("m2")]


def test_filter_inactive_movies() -> None:
    inactive = _item(
        "m1", MovieMetadata(movie_id="m1", slug="m1", title="M1", is_active=False)
    )
    active = _item("m2", MovieMetadata(movie_id="m2", slug="m2", title="M2", is_active=True))

    assert filter_inactive_movies([inactive, active]) == [active]


def test_filter_missing_metadata() -> None:
    missing = _item("m1", MovieMetadata(movie_id="m1", slug="", title=""))
    valid = _item("m2", MovieMetadata(movie_id="m2", slug="m2", title="M2"))

    assert filter_missing_metadata([missing, valid]) == [valid]


def test_filter_missing_metadata_removes_none_movie() -> None:
    valid = _item("m2", MovieMetadata(movie_id="m2", slug="m2", title="M2"))

    assert filter_missing_metadata([_item("m1"), valid]) == [valid]


def test_filter_duplicate_movies() -> None:
    assert [item.movie_id for item in filter_duplicate_movies([_item("m1"), _item("m1")])] == [
        "m1"
    ]


def test_recommendation_never_returns_watched_movie() -> None:
    items = [
        _item("watched", MovieMetadata(movie_id="watched", slug="watched", title="Watched")),
        _item("new", MovieMetadata(movie_id="new", slug="new", title="New")),
    ]

    filtered = apply_production_filters(items, {"watched"})

    assert [item.movie_id for item in filtered] == ["new"]


def test_trending_uses_production_filters(monkeypatch) -> None:
    valid = MovieMetadata(movie_id="valid", slug="valid", title="Valid")
    monkeypatch.setattr(
        "app.recommendation_service.service.trending_candidates",
        lambda db, limit, **kwargs: [MovieMetadata(movie_id="bad", slug="", title=""), valid],
    )

    response = trending_recommendations(db=None, limit=5)

    assert [item.movie_id for item in response.items] == ["valid"]


def test_similar_uses_production_filters(monkeypatch) -> None:
    movie = MovieMetadata(movie_id="source", slug="source", title="Source", genres=["action"])
    valid = MovieMetadata(movie_id="valid", slug="valid", title="Valid")

    class FakeClient:
        def movie_detail(self, movie_id: str):
            return movie if movie_id == "source" else None

        def movies_by_category(self, genre: str, limit: int):
            return [MovieMetadata(movie_id="bad", slug="", title=""), valid]

        def movies_by_country(self, country: str, limit: int):
            return []

    monkeypatch.setattr("app.recommendation_service.service.PhimApiClient", FakeClient)

    response = similar_recommendations("source", limit=5)

    assert [item.movie_id for item in response.items] == ["valid"]


def test_rerank_uses_production_filters(monkeypatch) -> None:
    monkeypatch.setattr(
        "app.recommendation_service.service.score_candidates",
        lambda user_id, movie_ids: [
            RecommendationItem(movie_id="bad", score=2, reason="x", source="model"),
            RecommendationItem(movie_id="valid", score=1, reason="x", source="model"),
        ],
    )

    class FakeClient:
        def movie_details(self, movie_ids):
            return {
                "bad": MovieMetadata(movie_id="bad", slug="", title=""),
                "valid": MovieMetadata(movie_id="valid", slug="valid", title="Valid"),
            }

    monkeypatch.setattr("app.recommendation_service.service.PhimApiClient", FakeClient)

    response = rerank("u1", ["bad", "valid"], limit=5)

    assert [item.movie_id for item in response.items] == ["valid"]


def test_empty_after_filters_uses_safe_fallback(monkeypatch) -> None:
    safe = MovieMetadata(movie_id="safe", slug="safe", title="Safe")
    monkeypatch.setattr(
        "app.recommendation_service.service.trending_candidates",
        lambda db, limit, **kwargs: [MovieMetadata(movie_id="bad", slug="", title="")],
    )
    monkeypatch.setattr(
        "app.recommendation_service.service.latest_candidates",
        lambda limit: [safe],
    )

    response = trending_recommendations(db=None, limit=5)

    assert [item.movie_id for item in response.items] == ["safe"]
    assert response.trace["fallback_used"] is True
