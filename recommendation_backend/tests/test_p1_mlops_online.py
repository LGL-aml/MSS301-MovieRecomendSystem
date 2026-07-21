import json
import subprocess
import sys
from pathlib import Path

import numpy as np
import pytest
from pydantic import ValidationError
from sqlalchemy import create_engine, func, select
from sqlalchemy.orm import sessionmaker

from app.core.config import get_settings
from app.model_serving_service.model_registry import ModelRegistry
from app.model_serving_service.models import ModelOperationAudit, ModelVersion
from app.model_serving_service.registry_cli import promote_model, rollback_model
from app.recommendation_service.cache import recommendation_cache
from app.recommendation_service.online_models import (
    RecommendationFeedbackEvent,
    RecommendationImpression,
)
from app.recommendation_service.online_repository import (
    log_feedback_event,
    log_impressions_for_response,
)
from app.recommendation_service.online_schemas import FeedbackCreate
from app.recommendation_service.trace import create_trace
from app.shared.schemas import RecommendationItem, RecommendationResponse


@pytest.fixture
def p1_session():
    from app.event_service.models import RecommendationEvent

    engine = create_engine("sqlite+pysqlite:///:memory:")
    for table in [
        ModelVersion.__table__,
        ModelOperationAudit.__table__,
        RecommendationImpression.__table__,
        RecommendationFeedbackEvent.__table__,
        RecommendationEvent.__table__,
    ]:
        table.create(engine)
    Session = sessionmaker(bind=engine)
    with Session() as db:
        yield db


def _write_artifact(root: Path, version: str, metrics: dict | None = None) -> Path:
    artifact_dir = root / "models" / "lightgcn" / version
    artifact_dir.mkdir(parents=True)
    manifest = {
        "model_name": "lightgcn",
        "model_version": version,
        "dataset_version": "dataset1",
        "graph_version": "kg1",
        "metrics": metrics
        or {"test": {"hr@10": 0.2, "ndcg@10": 0.1, "popularity_bias": 0.2}},
        "artifact_paths": {},
    }
    (artifact_dir / "manifest.json").write_text(json.dumps(manifest), encoding="utf-8")
    (artifact_dir / "user_mapping.json").write_text(json.dumps({"u1": 0}), encoding="utf-8")
    (artifact_dir / "movie_mapping.json").write_text(json.dumps({"m1": 0}), encoding="utf-8")
    np.save(artifact_dir / "user_embeddings.npy", np.array([[1.0]], dtype=np.float32))
    np.save(artifact_dir / "movie_embeddings.npy", np.array([[1.0]], dtype=np.float32))
    return artifact_dir


def test_promote_candidate_to_active(tmp_path, monkeypatch, p1_session) -> None:
    settings = get_settings()
    monkeypatch.setattr(settings, "artifacts_dir", tmp_path)
    _write_artifact(tmp_path, "model1")

    result = promote_model("model1", db=p1_session)

    assert result["promoted"] == "model1"
    assert (tmp_path / "models" / "lightgcn" / "active" / "manifest.json").exists()
    audit = p1_session.scalar(select(ModelOperationAudit))
    assert audit.action == "promote"
    assert audit.to_model_version == "model1"


def test_promote_rejects_missing_artifact(tmp_path, monkeypatch, p1_session) -> None:
    settings = get_settings()
    monkeypatch.setattr(settings, "artifacts_dir", tmp_path)

    with pytest.raises(FileNotFoundError):
        promote_model("missing", db=p1_session)


def test_promote_rejects_bad_metrics(tmp_path, monkeypatch, p1_session) -> None:
    settings = get_settings()
    monkeypatch.setattr(settings, "artifacts_dir", tmp_path)
    _write_artifact(
        tmp_path,
        "bad",
        metrics={"test": {"hr@10": 0.0, "ndcg@10": 0.0, "popularity_bias": 0.1}},
    )

    with pytest.raises(ValueError, match="hr@10"):
        promote_model("bad", db=p1_session)


def test_force_promote_cannot_bypass_production_artifact_safety(
    tmp_path, monkeypatch, p1_session
) -> None:
    settings = get_settings()
    monkeypatch.setattr(settings, "artifacts_dir", tmp_path)
    monkeypatch.setattr(settings, "app_env", "production")
    _write_artifact(tmp_path, "toy")

    with pytest.raises(ValueError, match="Production artifact safety gate failed"):
        promote_model("toy", db=p1_session, skip_metric_gate=True)


def test_production_artifact_safety_rejects_seed_users(monkeypatch) -> None:
    from app.model_serving_service.artifact_safety import validate_artifact_safety

    settings = get_settings()
    monkeypatch.setattr(settings, "app_env", "production")
    monkeypatch.setattr(settings, "promotion_min_interactions", 1)
    monkeypatch.setattr(settings, "promotion_min_users", 1)
    monkeypatch.setattr(settings, "promotion_min_movies", 1)

    with pytest.raises(ValueError, match="synthetic"):
        validate_artifact_safety(
            {"num_interactions": 1},
            {"seed-user-1": 0},
            {"m1": 0},
            settings,
        )


def test_rollback_restores_previous_active_model(tmp_path, monkeypatch, p1_session) -> None:
    settings = get_settings()
    monkeypatch.setattr(settings, "artifacts_dir", tmp_path)
    _write_artifact(tmp_path, "model1")
    _write_artifact(tmp_path, "model2")
    promote_model("model1", db=p1_session)
    promote_model("model2", db=p1_session)

    result = rollback_model(db=p1_session)

    assert result["rolled_back_to"] == "model1"
    audits = p1_session.scalars(
        select(ModelOperationAudit).order_by(ModelOperationAudit.created_at)
    ).all()
    assert [audit.action for audit in audits] == ["promote", "promote", "rollback"]


def test_serving_uses_active_model_version(tmp_path) -> None:
    artifact_dir = _write_artifact(tmp_path, "active")
    registry = ModelRegistry()

    model = registry.reload(artifact_dir)

    assert model.model_version == "active"


def test_trace_uses_active_model_version(monkeypatch) -> None:
    from app.model_serving_service.model_registry import model_registry

    monkeypatch.setattr(
        model_registry,
        "_model",
        type("Loaded", (), {"model_version": "active", "dataset_version": "dataset1"})(),
    )

    trace = create_trace("u1")

    assert trace.model_version == "active"


def test_impression_logged_for_recommendation_response(p1_session) -> None:
    response = RecommendationResponse(
        user_id="u1",
        items=[RecommendationItem(movie_id="m1", score=1, reason="model", source="lightgcn")],
        trace={
            "request_id": "req1",
            "model_version": "model1",
            "dataset_version": "dataset1",
            "graph_version": "kg1",
        },
    )

    stored = log_impressions_for_response(p1_session, response)

    assert stored == 1
    assert log_impressions_for_response(p1_session, response) == 0
    assert p1_session.scalar(select(func.count()).select_from(RecommendationImpression)) == 1
    row = p1_session.scalar(select(RecommendationImpression))
    assert row.event_type == "served"
    assert row.event_id == "served:req1:m1:1"


def test_feedback_event_deduplicates_by_event_id(p1_session) -> None:
    payload = FeedbackCreate(
        event_id="evt1",
        request_id="req1",
        user_id="u1",
        movie_id="m1",
        event_type="click",
    )

    assert log_feedback_event(p1_session, payload) == (1, False)
    assert log_feedback_event(p1_session, payload) == (0, True)


def test_feedback_event_links_to_request_id(p1_session) -> None:
    payload = FeedbackCreate(
        event_id="evt2",
        request_id="req2",
        user_id="u1",
        movie_id="m1",
        event_type="play",
    )

    log_feedback_event(p1_session, payload)
    row = p1_session.scalar(select(RecommendationFeedbackEvent))

    assert row.request_id == "req2"


def test_online_event_contains_model_dataset_graph_version(p1_session) -> None:
    payload = FeedbackCreate(
        event_id="evt3",
        request_id="req3",
        user_id="u1",
        movie_id="m1",
        event_type="watch_complete",
        model_version="model1",
        dataset_version="dataset1",
        graph_version="kg1",
    )

    log_feedback_event(p1_session, payload)
    row = p1_session.scalar(select(RecommendationFeedbackEvent))

    assert row.model_version == "model1"
    assert row.dataset_version == "dataset1"
    assert row.graph_version == "kg1"


def test_feedback_rejects_unknown_event_type() -> None:
    with pytest.raises(ValidationError):
        FeedbackCreate(
            event_id="evt4",
            request_id="req4",
            user_id="u1",
            movie_id="m1",
            event_type="unknown",
        )


def test_feedback_updates_user_event_version_for_cache_invalidation(
    monkeypatch, p1_session
) -> None:
    settings = get_settings()
    monkeypatch.setattr(settings, "recommender_cache_backend", "memory")
    recommendation_cache.memory_backend._user_event_versions.clear()
    payload = FeedbackCreate(
        event_id="evt5",
        request_id="req5",
        user_id="u1",
        movie_id="m1",
        event_type="click",
    )

    log_feedback_event(p1_session, payload)

    # Online feedback + offline mirror both bump the version (cache invalidation).
    assert recommendation_cache.get_user_event_version_sync("u1") >= 1


def test_load_test_script_imports() -> None:
    path = Path(__file__).parents[1] / "load_tests" / "locustfile.py"
    command = [
        sys.executable,
        "-c",
        (
            "import importlib.util; "
            f"spec=importlib.util.spec_from_file_location('locustfile', {str(path)!r}); "
            "module=importlib.util.module_from_spec(spec); "
            "spec.loader.exec_module(module); "
            "assert hasattr(module, 'RecommendationUser')"
        ),
    ]

    subprocess.run(command, check=True)


def test_promote_force_skips_metric_gate(tmp_path, monkeypatch, p1_session) -> None:
    settings = get_settings()
    monkeypatch.setattr(settings, "artifacts_dir", tmp_path)
    _write_artifact(
        tmp_path,
        "weak",
        metrics={"test": {"hr@10": 0.0, "ndcg@10": 0.0, "popularity_bias": 0.1}},
    )

    result = promote_model("weak", db=p1_session, skip_metric_gate=True)

    assert result["promoted"] == "weak"
    assert (tmp_path / "models" / "lightgcn" / "active" / "manifest.json").exists()


def test_try_reload_loads_active_artifact(tmp_path, monkeypatch) -> None:
    settings = get_settings()
    monkeypatch.setattr(settings, "artifacts_dir", tmp_path)
    _write_artifact(tmp_path, "active")
    registry = ModelRegistry()

    loaded = registry.try_reload()

    assert loaded is not None
    assert loaded.model_version == "active"


def test_home_logs_impressions_side_effect(monkeypatch, p1_session) -> None:
    from app.recommendation_service import service as recommendation_service
    from app.shared.schemas import MovieMetadata

    monkeypatch.setattr(
        recommendation_service,
        "get_user_history",
        lambda db, user_id, limit: [],
    )
    monkeypatch.setattr(
        recommendation_service,
        "get_seen_movie_ids",
        lambda db, user_id: set(),
    )
    monkeypatch.setattr(
        recommendation_service,
        "count_positive_events",
        lambda db, user_id: 0,
    )
    monkeypatch.setattr(
        recommendation_service,
        "trending_candidates",
        lambda db, limit: [MovieMetadata(movie_id="m1", slug="m1", title="Movie 1")],
    )
    monkeypatch.setattr(
        "app.recommendation_service.filters.apply_production_filters",
        lambda items, watched: items,
    )
    settings = get_settings()
    monkeypatch.setattr(settings, "recommender_cache_enabled", False)
    monkeypatch.setattr(settings, "graph_rag_enabled", False)

    response = recommendation_service.home_recommendations(
        p1_session, "u1", limit=5, request_id="req-impressions"
    )

    assert response.items
    assert p1_session.scalar(select(func.count()).select_from(RecommendationImpression)) >= 1


def test_similar_uses_movie_embeddings_when_loaded(monkeypatch) -> None:
    from app.model_serving_service.model_registry import model_registry
    from app.recommendation_service import service as recommendation_service
    from app.shared.schemas import MovieMetadata

    embeddings = np.array(
        [[1.0, 0.0], [0.9, 0.1], [0.0, 1.0]],
        dtype=np.float32,
    )
    monkeypatch.setattr(
        model_registry,
        "_model",
        type(
            "Loaded",
            (),
            {
                "model_name": "lightgcn",
                "model_version": "active",
                "dataset_version": "d1",
                "user_mapping": {"u1": 0},
                "movie_mapping": {"seed": 0, "near": 1, "far": 2},
                "user_embeddings": embeddings[:1],
                "movie_embeddings": embeddings,
            },
        )(),
    )
    monkeypatch.setattr(
        "app.recommendation_service.filters.apply_production_filters",
        lambda items, watched: items,
    )
    monkeypatch.setattr(
        "app.recommendation_service.service.PhimApiClient.movie_details",
        lambda self, slugs: {
            slug: MovieMetadata(movie_id=slug, slug=slug, title=slug) for slug in slugs
        },
    )

    response = recommendation_service.similar_recommendations("seed", limit=2)

    assert response.items
    assert response.items[0].movie_id == "near"
    assert response.items[0].reason == "embedding_similar"
    assert "movie_embeddings" in (response.trace or {}).get("candidate_sources", [])


def test_covisitation_ranks_cooccurring_movies(p1_session, monkeypatch) -> None:
    from datetime import UTC, datetime, timedelta

    from app.event_service.models import RecommendationEvent
    from app.recommendation_service.candidate_generators import covisitation_candidates
    from app.shared.schemas import MovieMetadata

    RecommendationEvent.__table__.create(p1_session.get_bind(), checkfirst=True)
    now = datetime.now(UTC)
    rows = [
        RecommendationEvent(
            user_id="u1",
            movie_id="seed",
            event_type="play",
            event_weight=1.0,
            timestamp=now,
        ),
        RecommendationEvent(
            user_id="u1",
            movie_id="co1",
            event_type="play",
            event_weight=1.0,
            timestamp=now - timedelta(hours=1),
        ),
        RecommendationEvent(
            user_id="u2",
            movie_id="seed",
            event_type="play",
            event_weight=1.0,
            timestamp=now,
        ),
        RecommendationEvent(
            user_id="u2",
            movie_id="co1",
            event_type="play",
            event_weight=1.0,
            timestamp=now - timedelta(hours=2),
        ),
    ]
    for row in rows:
        p1_session.add(row)
    p1_session.commit()

    history = [
        type("Event", (), {"movie_id": "seed", "event_weight": 1.0})(),
    ]

    class FakeClient:
        def movie_detail(self, movie_id: str):
            return MovieMetadata(movie_id=movie_id, slug=movie_id, title=movie_id)

    monkeypatch.setattr(
        "app.recommendation_service.candidate_generators.PhimApiClient",
        FakeClient,
    )
    movies = covisitation_candidates(p1_session, history, limit=5)

    assert [movie.movie_id for movie in movies] == ["co1"]


def test_startup_autoload_calls_try_reload(monkeypatch) -> None:
    from app.main import create_app

    calls: list[bool] = []

    monkeypatch.setattr("app.main.create_all_tables", lambda: None)
    monkeypatch.setattr(
        "app.main.model_registry.try_reload",
        lambda: calls.append(True) or None,
    )
    settings = get_settings()
    monkeypatch.setattr(settings, "reco_autoload_model", True)

    app = create_app()
    for handler in app.router.on_startup:
        handler()

    assert calls == [True]


def test_feedback_click_mirrors_to_offline_events(monkeypatch, p1_session) -> None:
    from app.event_service.models import RecommendationEvent
    from app.recommendation_service.online_schemas import FeedbackCreate, FeedbackEventType

    RecommendationEvent.__table__.create(p1_session.get_bind(), checkfirst=True)
    calls: list[tuple[str, str]] = []

    def fake_create_event(db, payload):
        calls.append((payload.event_type.value, payload.movie_id))
        return None

    monkeypatch.setattr(
        "app.recommendation_service.online_repository.create_event",
        fake_create_event,
    )

    log_feedback_event(
        p1_session,
        FeedbackCreate(
            event_id="click-mirror-1",
            request_id="req-m1",
            user_id="u1",
            movie_id="m9",
            event_type=FeedbackEventType.CLICK,
        ),
    )

    assert calls == [("search_click", "m9")]


def test_blocked_movie_ids_include_dislike(p1_session) -> None:
    from datetime import UTC, datetime

    from app.event_service.models import RecommendationEvent
    from app.event_service.repository import get_blocked_movie_ids

    RecommendationEvent.__table__.create(p1_session.get_bind(), checkfirst=True)
    p1_session.add(
        RecommendationEvent(
            user_id="u1",
            movie_id="bad",
            event_type="dislike",
            event_weight=-3.0,
            timestamp=datetime.now(UTC),
        )
    )
    p1_session.commit()

    assert get_blocked_movie_ids(p1_session, "u1") == {"bad"}


def test_business_kpi_counts_funnel(p1_session) -> None:
    from app.recommendation_service.online_repository import business_kpi, log_impressions
    from app.recommendation_service.online_schemas import (
        FeedbackCreate,
        FeedbackEventType,
        ImpressionCreate,
        ImpressionEventType,
    )

    log_impressions_for_response(
        p1_session,
        RecommendationResponse(
            user_id="u1",
            items=[RecommendationItem(movie_id="m1", score=1, reason="model", source="lightgcn")],
            trace={
                "request_id": "req-kpi",
                "model_version": "m",
                "dataset_version": "d",
                "graph_version": "g",
            },
        ),
    )
    log_impressions(
        p1_session,
        [
            ImpressionCreate(
                event_id="exposed:req-kpi:m1:1",
                event_type=ImpressionEventType.EXPOSED,
                request_id="req-kpi",
                user_id="u1",
                movie_id="m1",
                rank=1,
                score=1,
                candidate_source="lightgcn",
                reason_code="model",
            )
        ],
    )
    log_feedback_event(
        p1_session,
        FeedbackCreate(
            event_id="kpi-click",
            request_id="req-kpi",
            user_id="u1",
            movie_id="m1",
            event_type=FeedbackEventType.CLICK,
        ),
    )

    kpi = business_kpi(p1_session, window_days=7)
    assert kpi["served"] >= 1
    assert kpi["exposed"] >= 1
    assert kpi["impressions"] >= 1
    assert kpi["clicks"] >= 1
    assert kpi["ctr"] > 0
