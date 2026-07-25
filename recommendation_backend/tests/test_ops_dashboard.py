"""Ops dashboard: path-mix, overview, debug wrappers."""

from collections.abc import Iterator
from datetime import UTC, datetime

import pytest
from fastapi.testclient import TestClient
from sqlalchemy import create_engine
from sqlalchemy.orm import Session, sessionmaker
from sqlalchemy.pool import StaticPool

from app.core.config import get_settings
from app.core.database import get_db
from app.event_service.models import RecommendationEvent
from app.main import app
from app.recommendation_service.online_models import (
    RecommendationFeedbackEvent,
    RecommendationImpression,
)
from app.recommendation_service.online_repository import ops_overview, path_mix
from app.recommendation_service.ops_analytics import (
    experiment_analysis,
    signal_summary,
    telemetry_health,
)
from app.shared.schemas import MovieMetadata, RecommendationItem, RecommendationResponse


@pytest.fixture()
def ops_session() -> Iterator[Session]:
    engine = create_engine(
        "sqlite+pysqlite:///:memory:",
        connect_args={"check_same_thread": False},
        poolclass=StaticPool,
    )
    RecommendationEvent.__table__.create(engine)
    RecommendationImpression.__table__.create(engine)
    RecommendationFeedbackEvent.__table__.create(engine)
    SessionLocal = sessionmaker(bind=engine)
    session = SessionLocal()
    try:
        yield session
    finally:
        session.close()
        engine.dispose()


def _add_impression(db: Session, *, movie_id: str, reason: str, source: str) -> None:
    db.add(
        RecommendationImpression(
            request_id="req-1",
            user_id="u1",
            movie_id=movie_id,
            rank=1,
            score=1.0,
            candidate_source=source,
            reason_code=reason,
        )
    )
    db.commit()


def test_path_mix_aggregates_reason_source_ladder(ops_session: Session) -> None:
    _add_impression(ops_session, movie_id="a", reason="trending_fallback", source="event_stats")
    _add_impression(ops_session, movie_id="b", reason="trending_fallback", source="event_stats")
    _add_impression(ops_session, movie_id="c", reason="content_based_history", source="phimapi")
    _add_impression(ops_session, movie_id="d", reason="model_ranked", source="lightgcn")

    mix = path_mix(ops_session, window_days=7)

    assert mix["total_impressions"] == 4
    assert mix["by_reason"]["trending_fallback"]["count"] == 2
    assert mix["by_reason"]["trending_fallback"]["share"] == 0.5
    assert mix["by_source"]["event_stats"]["count"] == 2
    assert mix["by_ladder"]["cold_start"]["count"] == 2
    assert mix["by_ladder"]["low_history"]["count"] == 1
    assert mix["by_ladder"]["model"]["count"] == 1


def test_ops_overview_includes_model_config_kpi_path_mix(ops_session: Session) -> None:
    _add_impression(ops_session, movie_id="a", reason="trending_fallback", source="event_stats")
    ops_session.add(
        RecommendationEvent(
            user_id="u1",
            movie_id="a",
            event_type="view_detail",
            event_weight=1.0,
            timestamp=datetime.now(UTC),
        )
    )
    ops_session.commit()
    overview = ops_overview(ops_session, window_days=7)

    assert "model" in overview
    assert "config" in overview
    assert "experiment" in overview
    assert "telemetry_health" in overview
    assert overview["config"]["recommendation_min_model_events"] == 5
    assert overview["kpi"]["impressions"] == 1
    assert overview["path_mix"]["total_impressions"] == 1
    assert overview["catalog_engagement"]["detail_views"] == 1
    assert overview["catalog_engagement"]["total"] == 1
    assert overview["ready_status"] in {"ready", "degraded"}


def test_signal_summary_filters_scope_and_exposes_weight_rules(ops_session: Session) -> None:
    for user_id, movie_id, event_type, weight in (
        ("u1", "movie-a", "like", 4.0),
        ("u1", "movie-b", "dislike", -3.0),
        ("u2", "movie-a", "favorite", 6.0),
    ):
        ops_session.add(RecommendationEvent(
            user_id=user_id,
            movie_id=movie_id,
            event_type=event_type,
            event_weight=weight,
            timestamp=datetime.now(UTC),
        ))
    ops_session.commit()

    platform = signal_summary(ops_session, window_days=7)
    movie = signal_summary(
        ops_session, window_days=7, scope="movie", entity_id="movie-a"
    )
    user = signal_summary(
        ops_session, window_days=7, scope="user", entity_id="u1"
    )

    assert platform["total_events"] == 3
    assert platform["net_weight"] == 7.0
    assert movie["total_events"] == 2
    assert movie["unique_users"] == 2
    assert user["total_events"] == 2
    assert user["negative_events"] == 1
    like = next(item for item in platform["signals"] if item["event_type"] == "like")
    assert like["count"] == 1
    assert like["weight_rule"] == "+4"


def test_experiment_analysis_applies_ctr_guardrail(ops_session: Session, monkeypatch) -> None:
    settings = get_settings()
    monkeypatch.setattr(settings, "reco_experiment_min_exposures_per_variant", 1)
    for variant, request_id, movie_id in (
        ("control", "req-control", "m1"),
        ("explore", "req-explore", "m2"),
    ):
        ops_session.add(
            RecommendationImpression(
                event_id=f"exposed:{request_id}:{movie_id}:1",
                event_type="exposed",
                request_id=request_id,
                slate_id=request_id,
                user_id="u1",
                movie_id=movie_id,
                rank=1,
                score=1.0,
                experiment_id=settings.reco_experiment_name,
                experiment_variant=variant,
                candidate_source="lightgcn",
                reason_code="model_ranked",
            )
        )
    ops_session.add(
        RecommendationFeedbackEvent(
            event_id="click-control",
            request_id="req-control",
            user_id="u1",
            movie_id="m1",
            event_type="click",
        )
    )
    ops_session.commit()

    analysis = experiment_analysis(ops_session, window_days=7)

    assert analysis["variants"]["control"]["ctr"] == 1.0
    assert analysis["comparisons"]["explore"]["decision"] == "guardrail_failed"
    assert analysis["decision"] == "guardrail_failed"


def test_telemetry_health_detects_orphan_feedback(ops_session: Session) -> None:
    _add_impression(
        ops_session,
        movie_id="exposed",
        reason="model_ranked",
        source="lightgcn",
    )
    ops_session.add(
        RecommendationFeedbackEvent(
            event_id="orphan-click",
            request_id="missing-request",
            user_id="u1",
            movie_id="missing-movie",
            event_type="click",
        )
    )
    ops_session.commit()

    health = telemetry_health(ops_session, window_days=7)

    assert health["checks"]["orphan_feedback"]["status"] == "warning"
    assert health["checks"]["orphan_feedback"]["orphan_events"] == 1


def test_ops_endpoints_via_http(ops_session: Session, monkeypatch) -> None:
    _add_impression(ops_session, movie_id="a", reason="content_based_fallback", source="phimapi")

    def _override_db() -> Iterator[Session]:
        yield ops_session

    app.dependency_overrides[get_db] = _override_db
    monkeypatch.setattr(
        "app.recommendation_service.online_router.home_recommendations",
        lambda db, user_id, limit, request_id=None: RecommendationResponse(
            user_id=user_id,
            items=[
                RecommendationItem(
                    movie_id="m1",
                    score=1.0,
                    reason="trending_fallback",
                    source="event_stats",
                    movie=MovieMetadata(movie_id="m1", slug="m1", title="M1"),
                )
            ],
            trace={"request_id": "r1", "fallback_used": True},
        ),
    )
    monkeypatch.setattr(
        "app.recommendation_service.online_router.similar_recommendations",
        lambda movie_id, limit, request_id=None: RecommendationResponse(
            items=[
                RecommendationItem(
                    movie_id="m2",
                    score=0.9,
                    reason="similar_movie_metadata",
                    source="phimapi",
                    movie=MovieMetadata(movie_id="m2", slug="m2", title="M2"),
                )
            ],
            trace={"request_id": "r2"},
        ),
    )
    monkeypatch.setattr(
        "app.recommendation_service.online_router.get_user_history",
        lambda db, user_id, limit=100: [],
    )

    try:
        client = TestClient(app)
        path_mix_res = client.get("/recommendations/ops/path-mix?window_days=7")
        assert path_mix_res.status_code == 200
        assert path_mix_res.json()["by_ladder"]["model_unavailable"]["count"] == 1

        overview_res = client.get("/recommendations/ops/overview?window_days=7")
        assert overview_res.status_code == 200
        assert "path_mix" in overview_res.json()

        signals_res = client.get(
            "/recommendations/ops/signals?window_days=7&scope=movie&entity_id=a"
        )
        assert signals_res.status_code == 200
        assert signals_res.json()["scope"] == "movie"

        invalid_signals_res = client.get(
            "/recommendations/ops/signals?window_days=7&scope=user"
        )
        assert invalid_signals_res.status_code == 422

        home_res = client.get("/recommendations/ops/debug/home?user_id=u-new&limit=5")
        assert home_res.status_code == 200
        body = home_res.json()
        assert body["profile"]["user_id"] == "u-new"
        assert body["profile"]["positive_event_count"] == 0
        assert body["recommendation"]["items"][0]["reason"] == "trending_fallback"

        similar_res = client.get("/recommendations/ops/debug/similar?movie_id=m1&limit=5")
        assert similar_res.status_code == 200
        assert (
            similar_res.json()["recommendation"]["items"][0]["reason"]
            == "similar_movie_metadata"
        )
    finally:
        app.dependency_overrides.clear()
