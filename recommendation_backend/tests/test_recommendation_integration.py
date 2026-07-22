from collections.abc import Iterator

from fastapi.testclient import TestClient

from app.core.config import get_settings
from app.core.database import get_db
from app.main import app
from app.recommendation_service.cache import recommendation_cache
from app.shared.schemas import MovieMetadata


class FakeDb:
    pass


def _valid_movie(movie_id: str) -> MovieMetadata:
    return MovieMetadata(movie_id=movie_id, slug=movie_id, title=movie_id.title())


def _override_db() -> Iterator[FakeDb]:
    yield FakeDb()


def _configure_auth(monkeypatch, cache_enabled: bool = False) -> None:
    settings = get_settings()
    monkeypatch.setattr(settings, "app_env", "development")
    monkeypatch.setattr(settings, "recommender_auth_enabled", True)
    monkeypatch.setattr(settings, "recommender_api_token", "secret")
    monkeypatch.setattr(settings, "recommender_rate_limit_enabled", False)
    monkeypatch.setattr(settings, "recommender_cache_enabled", cache_enabled)
    monkeypatch.setattr(settings, "graph_rag_enabled", False)
    recommendation_cache._items.clear()
    app.dependency_overrides[get_db] = _override_db


def _cleanup_overrides() -> None:
    app.dependency_overrides.clear()
    recommendation_cache._items.clear()


def _patch_home_dependencies(
    monkeypatch,
    history: list | None = None,
    seen: set[str] | None = None,
    positive_count: int = 0,
) -> None:
    monkeypatch.setattr(
        "app.recommendation_service.service.get_user_history",
        lambda db, user_id, limit: history or [],
    )
    monkeypatch.setattr(
        "app.recommendation_service.service.get_seen_movie_ids",
        lambda db, user_id: seen or set(),
    )
    monkeypatch.setattr(
        "app.recommendation_service.service.get_blocked_movie_ids",
        lambda db, user_id: set(),
    )
    monkeypatch.setattr(
        "app.recommendation_service.service.count_positive_events",
        lambda db, user_id: positive_count,
    )


def test_home_recommendations_full_flow_with_auth(monkeypatch) -> None:
    _configure_auth(monkeypatch)
    _patch_home_dependencies(monkeypatch)
    monkeypatch.setattr(
        "app.recommendation_service.service.trending_candidates",
        lambda db, limit: [_valid_movie("m1")],
    )

    try:
        response = TestClient(app).get(
            "/recommendations/home?user_id=u1&limit=5",
            headers={"Authorization": "Bearer secret"},
        )
    finally:
        _cleanup_overrides()

    assert response.status_code == 200
    body = response.json()
    assert body["user_id"] == "u1"
    assert body["items"][0]["movie_id"] == "m1"
    assert body["trace"]["route_type"] == "home"


def test_home_uses_gateway_authenticated_user_over_query_parameter(monkeypatch) -> None:
    _configure_auth(monkeypatch)
    _patch_home_dependencies(monkeypatch)
    monkeypatch.setattr(
        "app.recommendation_service.service.trending_candidates",
        lambda db, limit: [_valid_movie("m1")],
    )

    try:
        response = TestClient(app).get(
            "/recommendations/home?user_id=spoofed-user&limit=5",
            headers={
                "Authorization": "Bearer secret",
                "X-Authenticated-User-Id": "jwt-user",
            },
        )
    finally:
        _cleanup_overrides()

    assert response.status_code == 200
    assert response.json()["user_id"] == "jwt-user"


def test_home_recommendations_filters_watched_and_missing_metadata(monkeypatch) -> None:
    _configure_auth(monkeypatch)
    _patch_home_dependencies(monkeypatch, seen={"watched"})
    monkeypatch.setattr(
        "app.recommendation_service.service.trending_candidates",
        lambda db, limit: [
            _valid_movie("watched"),
            MovieMetadata(movie_id="missing", slug="", title=""),
            _valid_movie("keep"),
        ],
    )

    try:
        response = TestClient(app).get(
            "/recommendations/home?user_id=u1&limit=5",
            headers={"Authorization": "Bearer secret"},
        )
    finally:
        _cleanup_overrides()

    assert response.status_code == 200
    assert [item["movie_id"] for item in response.json()["items"]] == ["keep"]


def test_home_recommendations_uses_cache_on_second_call(monkeypatch) -> None:
    _configure_auth(monkeypatch, cache_enabled=True)
    calls = {"trending": 0}
    _patch_home_dependencies(monkeypatch)

    def fake_trending(db, limit):
        calls["trending"] += 1
        return [_valid_movie("m1")]

    monkeypatch.setattr("app.recommendation_service.service.trending_candidates", fake_trending)
    client = TestClient(app)

    try:
        first = client.get(
            "/recommendations/home?user_id=u1&limit=5",
            headers={"Authorization": "Bearer secret"},
        )
        second = client.get(
            "/recommendations/home?user_id=u1&limit=5",
            headers={"Authorization": "Bearer secret"},
        )
    finally:
        _cleanup_overrides()

    assert first.status_code == 200
    assert second.status_code == 200
    assert calls["trending"] == 1
    assert second.json()["trace"]["cache_hit"] is True


def test_home_recommendations_graph_failure_fallback(monkeypatch) -> None:
    _configure_auth(monkeypatch)
    settings = get_settings()
    monkeypatch.setattr(settings, "graph_rag_enabled", True)
    _patch_home_dependencies(monkeypatch)
    monkeypatch.setattr(
        "app.recommendation_service.service.trending_candidates",
        lambda db, limit: [_valid_movie("m1")],
    )
    monkeypatch.setattr(
        "app.recommendation_service.service.apply_graph_rag_rerank",
        lambda items, history: (_ for _ in ()).throw(RuntimeError("graph down")),
    )

    try:
        response = TestClient(app).get(
            "/recommendations/home?user_id=u1&limit=5",
            headers={"Authorization": "Bearer secret"},
        )
    finally:
        _cleanup_overrides()

    assert response.status_code == 200
    body = response.json()
    assert body["items"][0]["movie_id"] == "m1"
    assert body["trace"]["fallback_used"] is True
    assert "graph" in body["trace"]["latency_ms"]


def test_home_recommendations_response_backward_compatible(monkeypatch) -> None:
    _configure_auth(monkeypatch)
    _patch_home_dependencies(monkeypatch)
    monkeypatch.setattr(
        "app.recommendation_service.service.trending_candidates",
        lambda db, limit: [_valid_movie("m1")],
    )

    try:
        response = TestClient(app).get(
            "/recommendations/home?user_id=u1&limit=5",
            headers={"Authorization": "Bearer secret"},
        )
    finally:
        _cleanup_overrides()

    item = response.json()["items"][0]
    assert {"movie_id", "score", "reason", "source"}.issubset(item)
    assert item["evidence"] == []
