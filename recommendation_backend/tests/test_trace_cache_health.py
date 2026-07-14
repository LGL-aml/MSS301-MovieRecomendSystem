from types import SimpleNamespace

from fastapi.testclient import TestClient

import app.main as main_module
from app.main import app
from app.model_serving_service.model_registry import model_registry
from app.recommendation_service.cache import RecommendationCache, recommendation_cache_key
from app.recommendation_service.service import (
    rerank,
    similar_recommendations,
    trending_recommendations,
)
from app.recommendation_service.trace import create_trace
from app.shared.schemas import MovieMetadata, RecommendationItem


def test_recommendation_trace_created() -> None:
    trace = create_trace(user_id="u1", request_id="req-1")
    data = trace.finish()

    assert data["request_id"] == "req-1"
    assert data["user_id"] == "u1"
    assert "latency_ms" in data


def test_trace_contains_model_version(monkeypatch) -> None:
    monkeypatch.setattr(
        model_registry,
        "_model",
        SimpleNamespace(model_version="model_v1", dataset_version="dataset_v1"),
    )

    trace = create_trace(user_id="u1")

    assert trace.model_version == "model_v1"
    assert trace.dataset_version == "dataset_v1"


def test_trace_marks_fallback_used() -> None:
    trace = create_trace(user_id="u1")
    trace.fallback_used = True

    assert trace.finish()["fallback_used"] is True


def test_cache_hit_returns_cached_recommendations() -> None:
    cache = RecommendationCache()
    cache.set_sync("k", {"items": [1]}, ttl_seconds=60)

    assert cache.get_sync("k") == {"items": [1]}


def test_cache_miss_computes_recommendations() -> None:
    cache = RecommendationCache()

    assert cache.get_sync("missing") is None


def test_cache_key_includes_model_version() -> None:
    key = recommendation_cache_key("u1", "model_v1", "kg_v1", 0, 10)

    assert "model_v1" in key
    assert "kg_v1" in key


def test_livez_ok() -> None:
    response = TestClient(app).get("/livez")

    assert response.status_code == 200
    assert response.json() == {"status": "ok"}


def test_trending_trace_created(monkeypatch) -> None:
    monkeypatch.setattr(
        "app.recommendation_service.service.trending_candidates",
        lambda db, limit, **kwargs: [MovieMetadata(movie_id="m1", slug="m1", title="M1")],
    )

    response = trending_recommendations(db=None, limit=5, request_id="req-trending")

    assert response.trace["request_id"] == "req-trending"
    assert response.trace["route_type"] == "trending"
    assert response.trace["candidate_sources"] == ["event_stats"]


def test_similar_trace_created(monkeypatch) -> None:
    class FakeClient:
        def movie_detail(self, movie_id: str):
            return MovieMetadata(movie_id="m0", slug="m0", title="M0", genres=["action"])

        def movies_by_category(self, genre: str, limit: int):
            return [MovieMetadata(movie_id="m1", slug="m1", title="M1")]

        def movies_by_country(self, country: str, limit: int):
            return []

    monkeypatch.setattr("app.recommendation_service.service.PhimApiClient", FakeClient)

    response = similar_recommendations("m0", limit=5, request_id="req-similar")

    assert response.trace["request_id"] == "req-similar"
    assert response.trace["route_type"] == "similar"


def test_rerank_trace_created(monkeypatch) -> None:
    monkeypatch.setattr(
        "app.recommendation_service.service.score_candidates",
        lambda user_id, movie_ids: [
            RecommendationItem(movie_id="m1", score=1, reason="model", source="lightgcn")
        ],
    )

    class FakeClient:
        def movie_details(self, movie_ids):
            return {"m1": MovieMetadata(movie_id="m1", slug="m1", title="M1")}

    monkeypatch.setattr("app.recommendation_service.service.PhimApiClient", FakeClient)

    response = rerank("u1", ["m1"], limit=5, request_id="req-rerank")

    assert response.trace["request_id"] == "req-rerank"
    assert response.trace["route_type"] == "rerank"
    assert response.trace["user_id"] == "u1"


def test_graph_latency_measured_when_graph_enabled(monkeypatch) -> None:
    from app.core.config import get_settings
    from app.recommendation_service.service import _apply_graph_if_enabled

    settings = get_settings()
    monkeypatch.setattr(settings, "graph_rag_enabled", True)

    class FakeClient:
        def movie_details(self, movie_ids):
            return {}

    monkeypatch.setattr("app.recommendation_service.service.PhimApiClient", FakeClient)
    items = [RecommendationItem(movie_id="m1", score=1, reason="x", source="test")]
    trace = create_trace("u1", "req-graph")

    _apply_graph_if_enabled(items, [], trace)

    assert "graph" in trace.latency_ms
    assert trace.latency_ms["graph"] >= 0.0


def test_readyz_model_fallback_is_degraded(monkeypatch) -> None:
    monkeypatch.setattr(main_module, "_db_check", lambda: "ok")
    monkeypatch.setattr(model_registry, "_model", None)
    settings = main_module.get_settings()
    monkeypatch.setattr(settings, "recommender_cache_enabled", False)
    monkeypatch.setattr(settings, "graph_rag_enabled", False)
    monkeypatch.setattr(settings, "app_env", "development")
    monkeypatch.setattr(settings, "recommender_auth_enabled", False)
    monkeypatch.setattr(settings, "recommender_api_token", "secret")

    response = TestClient(app).get("/readyz")

    assert response.status_code == 200
    assert response.json()["status"] == "degraded"


def test_readyz_cache_enabled_checks_cache(monkeypatch) -> None:
    monkeypatch.setattr(main_module, "_db_check", lambda: "ok")
    monkeypatch.setattr(
        model_registry,
        "_model",
        SimpleNamespace(model_version="m1", dataset_version="d1"),
    )
    settings = main_module.get_settings()
    monkeypatch.setattr(settings, "recommender_cache_enabled", True)
    monkeypatch.setattr(settings, "graph_rag_enabled", False)
    monkeypatch.setattr(settings, "app_env", "development")
    monkeypatch.setattr(main_module.recommendation_cache, "health_check", lambda: False)

    response = TestClient(app).get("/readyz")

    assert response.status_code == 503
    assert response.json()["checks"]["cache"] == "error"


def test_readyz_graph_enabled_checks_graph(monkeypatch) -> None:
    monkeypatch.setattr(main_module, "_db_check", lambda: "ok")
    monkeypatch.setattr(
        model_registry,
        "_model",
        SimpleNamespace(model_version="m1", dataset_version="d1"),
    )
    settings = main_module.get_settings()
    monkeypatch.setattr(settings, "recommender_cache_enabled", False)
    monkeypatch.setattr(settings, "graph_rag_enabled", True)
    monkeypatch.setattr(settings, "app_env", "development")

    class BrokenGraphStore:
        def health_check(self) -> bool:
            return False

    monkeypatch.setattr(main_module, "InMemoryGraphStore", BrokenGraphStore)

    response = TestClient(app).get("/readyz")

    assert response.status_code == 503
    assert response.json()["checks"]["graph"] == "error"


def test_readyz_db_fail_returns_503(monkeypatch) -> None:
    monkeypatch.setattr(main_module, "_db_check", lambda: "error")

    response = TestClient(app).get("/readyz")

    assert response.status_code == 503
    assert response.json()["status"] == "not_ready"
