import json
from collections.abc import Iterator
from pathlib import Path

import yaml
from fastapi.testclient import TestClient
from sqlalchemy import create_engine
from sqlalchemy.orm import sessionmaker

from app.core.config import get_settings
from app.core.database import get_db
from app.main import app
from app.recommendation_service.cache import recommendation_cache
from app.recommendation_service.online_models import RecommendationFeedbackEvent
from app.recommendation_service.online_repository import log_feedback_event
from app.recommendation_service.online_schemas import FeedbackCreate
from app.shared.schemas import MovieMetadata


class FakeDb:
    pass


def _override_db() -> Iterator[FakeDb]:
    yield FakeDb()


def _configure_recommendation_request(monkeypatch, cache_enabled: bool = False) -> None:
    settings = get_settings()
    monkeypatch.setattr(settings, "app_env", "development")
    monkeypatch.setattr(settings, "recommender_auth_enabled", True)
    monkeypatch.setattr(settings, "recommender_api_token", "secret")
    monkeypatch.setattr(settings, "recommender_rate_limit_enabled", False)
    monkeypatch.setattr(settings, "recommender_cache_enabled", cache_enabled)
    monkeypatch.setattr(settings, "recommender_cache_backend", "memory")
    monkeypatch.setattr(settings, "graph_rag_enabled", False)
    recommendation_cache._items.clear()
    app.dependency_overrides[get_db] = _override_db
    monkeypatch.setattr(
        "app.recommendation_service.service.get_user_history",
        lambda db, user_id, limit: [],
    )
    monkeypatch.setattr(
        "app.recommendation_service.service.get_seen_movie_ids",
        lambda db, user_id: set(),
    )
    monkeypatch.setattr(
        "app.recommendation_service.service.get_blocked_movie_ids",
        lambda db, user_id: set(),
    )
    monkeypatch.setattr(
        "app.recommendation_service.service.count_positive_events",
        lambda db, user_id: 0,
    )
    monkeypatch.setattr(
        "app.recommendation_service.service.trending_candidates",
        lambda db, limit: [MovieMetadata(movie_id="m1", slug="m1", title="M1")],
    )


def _cleanup() -> None:
    app.dependency_overrides.clear()
    recommendation_cache._items.clear()


def test_metrics_endpoint_exists() -> None:
    response = TestClient(app).get("/metrics")

    assert response.status_code == 200
    assert "recommendation_request_total" in response.text


def test_recommendation_request_metric_increments(monkeypatch) -> None:
    _configure_recommendation_request(monkeypatch)
    try:
        client = TestClient(app)
        client.get(
            "/recommendations/home?user_id=u1&limit=5",
            headers={"Authorization": "Bearer secret"},
        )
        metrics = client.get("/metrics").text
    finally:
        _cleanup()

    assert 'recommendation_request_total{route="recommendations",status="200"}' in metrics


def test_cache_hit_metric_increments(monkeypatch) -> None:
    _configure_recommendation_request(monkeypatch, cache_enabled=True)
    try:
        client = TestClient(app)
        for _ in range(2):
            client.get(
                "/recommendations/home?user_id=u1&limit=5",
                headers={"Authorization": "Bearer secret"},
            )
        metrics = client.get("/metrics").text
    finally:
        _cleanup()

    assert 'recommendation_cache_hit_total{route="home"}' in metrics


def test_fallback_metric_increments(monkeypatch) -> None:
    _configure_recommendation_request(monkeypatch)
    try:
        client = TestClient(app)
        client.get(
            "/recommendations/home?user_id=u1&limit=5",
            headers={"Authorization": "Bearer secret"},
        )
        metrics = client.get("/metrics").text
    finally:
        _cleanup()

    assert 'recommendation_fallback_total{reason="cold_start",route="home"}' in metrics


def test_feedback_metric_increments() -> None:
    engine = create_engine("sqlite+pysqlite:///:memory:")
    RecommendationFeedbackEvent.__table__.create(engine)
    Session = sessionmaker(bind=engine)
    with Session() as db:
        log_feedback_event(
            db,
            FeedbackCreate(
                event_id="evt-metric",
                request_id="req-metric",
                user_id="u1",
                movie_id="m1",
                event_type="click",
            ),
        )

    metrics = TestClient(app).get("/metrics").text

    assert 'recommendation_feedback_event_total{event_type="click"}' in metrics


def test_grafana_dashboard_json_valid() -> None:
    path = Path(__file__).parents[1] / "observability" / "grafana-dashboard.json"
    data = json.loads(path.read_text(encoding="utf-8"))

    assert data["title"] == "Recommendation Backend"
    assert len(data["panels"]) >= 10


def test_alert_rules_file_exists() -> None:
    path = Path(__file__).parents[1] / "observability" / "alert-rules.yml"
    contents = path.read_text(encoding="utf-8")

    assert path.exists()
    assert "RecommendationP95LatencyHigh" in contents
    assert "RecommendationModelNotReady" in contents
    assert "RecommendationExposureDeliveryLow" in contents
    assert "RecommendationTelemetryDrops" in contents


def test_prometheus_config_valid_yaml() -> None:
    path = Path(__file__).parents[2] / "infra" / "prometheus" / "prometheus.yml"
    data = yaml.safe_load(path.read_text(encoding="utf-8"))
    recommendation_job = next(
        job for job in data["scrape_configs"] if job["job_name"] == "recommendation-service"
    )

    assert recommendation_job["metrics_path"] == "/metrics"
