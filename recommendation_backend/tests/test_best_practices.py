"""Tests for the best-practice upgrades: A/B experimentation, exploration,
impression fatigue, time-decayed training data, dataset quality gate,
early stopping, KPI segmentation, and the /similar cache."""

from datetime import UTC, datetime, timedelta

import numpy as np
import pandas as pd
import pytest
from sqlalchemy import create_engine, select
from sqlalchemy.orm import sessionmaker

from app.core.config import get_settings
from app.event_service.models import RecommendationEvent
from app.model_serving_service.models import ModelVersion
from app.recommendation_service.experiments import (
    assign_variant,
    exploration_allowed,
    parse_variants,
)
from app.recommendation_service.online_models import (
    RecommendationFeedbackEvent,
    RecommendationImpression,
)
from app.recommendation_service.online_repository import (
    business_kpi,
    get_fatigued_movie_ids,
    log_feedback_event,
    log_impressions,
    log_impressions_for_response,
)
from app.recommendation_service.online_schemas import (
    FeedbackCreate,
    FeedbackEventType,
    ImpressionCreate,
)
from app.recommendation_service.reranker import apply_exploration
from app.shared.schemas import MovieMetadata, RecommendationItem, RecommendationResponse
from app.training_pipeline.build_dataset import apply_time_decay
from app.training_pipeline.train_lightgcn import (
    DATASET_QUALITY_GATE_MESSAGE,
    validate_dataset_quality,
    validation_ndcg_at_10,
)


@pytest.fixture
def db_session():
    engine = create_engine("sqlite+pysqlite:///:memory:")
    for table in [
        ModelVersion.__table__,
        RecommendationImpression.__table__,
        RecommendationFeedbackEvent.__table__,
        RecommendationEvent.__table__,
    ]:
        table.create(engine)
    Session = sessionmaker(bind=engine)
    with Session() as db:
        yield db


def _item(movie_id: str, score: float = 1.0, reason: str = "model_ranked") -> RecommendationItem:
    return RecommendationItem(
        movie_id=movie_id,
        score=score,
        reason=reason,
        source="test",
        movie=MovieMetadata(movie_id=movie_id, slug=movie_id, title=movie_id),
    )


# --- Experiments -----------------------------------------------------------


def test_parse_variants_valid() -> None:
    assert parse_variants("control:50,explore:50") == [("control", 50), ("explore", 50)]


def test_parse_variants_invalid_falls_back_to_control() -> None:
    assert parse_variants("control:50,explore:40") == [("control", 100)]
    assert parse_variants("garbage") == [("control", 100)]


def test_assign_variant_deterministic(monkeypatch) -> None:
    settings = get_settings()
    monkeypatch.setattr(settings, "reco_experiment_enabled", True)
    monkeypatch.setattr(settings, "reco_experiment_variants", "control:50,explore:50")

    first = assign_variant("user-42")
    assert first in {"control", "explore"}
    assert all(assign_variant("user-42") == first for _ in range(10))


def test_assign_variant_full_split_forces_variant(monkeypatch) -> None:
    settings = get_settings()
    monkeypatch.setattr(settings, "reco_experiment_enabled", True)
    monkeypatch.setattr(settings, "reco_experiment_variants", "explore:100")

    assert assign_variant("any-user") == "explore"


def test_assign_variant_disabled_returns_none(monkeypatch) -> None:
    settings = get_settings()
    monkeypatch.setattr(settings, "reco_experiment_enabled", False)

    assert assign_variant("user-42") is None


def test_exploration_allowed_gating(monkeypatch) -> None:
    settings = get_settings()
    monkeypatch.setattr(settings, "reco_exploration_epsilon", 0.1)
    monkeypatch.setattr(settings, "reco_experiment_enabled", True)

    assert exploration_allowed("explore") is True
    assert exploration_allowed("control") is False

    monkeypatch.setattr(settings, "reco_experiment_enabled", False)
    assert exploration_allowed(None) is True

    monkeypatch.setattr(settings, "reco_exploration_epsilon", 0.0)
    assert exploration_allowed("explore") is False


# --- Exploration reranker --------------------------------------------------


def test_apply_exploration_swaps_tail_with_pool() -> None:
    selected = [_item(f"top{i}", score=10 - i) for i in range(10)]
    pool = selected + [_item(f"fresh{i}", score=0.1) for i in range(5)]

    result = apply_exploration(selected, pool, epsilon=0.2, seed="req-1")

    assert len(result) == 10
    explored = [item for item in result if item.reason == "exploration"]
    assert len(explored) == 2
    assert all(item.movie_id.startswith("fresh") for item in explored)
    # Head of the list is untouched.
    assert [item.movie_id for item in result[:8]] == [f"top{i}" for i in range(8)]


def test_apply_exploration_deterministic_per_seed() -> None:
    selected = [_item(f"top{i}") for i in range(10)]
    pool = selected + [_item(f"fresh{i}") for i in range(20)]

    first = apply_exploration(selected, pool, epsilon=0.2, seed="req-x")
    second = apply_exploration(selected, pool, epsilon=0.2, seed="req-x")

    assert [item.movie_id for item in first] == [item.movie_id for item in second]


def test_apply_exploration_noop_when_no_slots_or_pool() -> None:
    selected = [_item(f"top{i}") for i in range(5)]

    assert apply_exploration(selected, selected, epsilon=0.1, seed="s") == selected
    assert apply_exploration(selected, [], epsilon=0.9, seed="s") == selected


# --- Impression fatigue ----------------------------------------------------


def test_fatigued_movie_ids_hides_ignored_items(db_session) -> None:
    for i in range(3):
        log_impressions(
            db_session,
            [
                ImpressionCreate(
                    request_id=f"req-{i}",
                    user_id="u1",
                    movie_id="ignored",
                    rank=1,
                    score=1.0,
                    candidate_source="test",
                    reason_code="model_ranked",
                ),
                ImpressionCreate(
                    request_id=f"req-{i}",
                    user_id="u1",
                    movie_id="clicked",
                    rank=2,
                    score=0.9,
                    candidate_source="test",
                    reason_code="model_ranked",
                ),
            ],
        )
    log_feedback_event(
        db_session,
        FeedbackCreate(
            event_id="e1",
            request_id="req-0",
            user_id="u1",
            movie_id="clicked",
            event_type=FeedbackEventType.CLICK,
        ),
    )

    fatigued = get_fatigued_movie_ids(db_session, "u1", threshold=3, window_days=14)

    assert fatigued == {"ignored"}


def test_fatigued_movie_ids_disabled_with_zero_threshold(db_session) -> None:
    assert get_fatigued_movie_ids(db_session, "u1", threshold=0, window_days=14) == set()


def test_fatigued_movie_ids_safe_on_broken_db() -> None:
    class BrokenDb:
        def scalars(self, *args, **kwargs):
            raise RuntimeError("no table")

        def rollback(self):
            pass

    assert (
        get_fatigued_movie_ids(BrokenDb(), "u1", threshold=3, window_days=14) == set()
    )


# --- Time decay ------------------------------------------------------------


def test_apply_time_decay_halves_weight_at_half_life() -> None:
    now = datetime.now(UTC)
    events = pd.DataFrame(
        {
            "user_id": ["u1", "u1"],
            "movie_id": ["old", "new"],
            "event_weight": [4.0, 4.0],
            "timestamp": [now - timedelta(days=90), now],
        }
    )

    decayed = apply_time_decay(events, now, half_life_days=90.0)

    old_weight = decayed.loc[decayed["movie_id"] == "old", "event_weight"].iloc[0]
    new_weight = decayed.loc[decayed["movie_id"] == "new", "event_weight"].iloc[0]
    assert old_weight == pytest.approx(2.0, rel=1e-3)
    assert new_weight == pytest.approx(4.0, rel=1e-3)


def test_apply_time_decay_disabled_with_zero_half_life() -> None:
    now = datetime.now(UTC)
    events = pd.DataFrame(
        {
            "user_id": ["u1"],
            "movie_id": ["m1"],
            "event_weight": [4.0],
            "timestamp": [now - timedelta(days=400)],
        }
    )

    result = apply_time_decay(events, now, half_life_days=0.0)

    assert result["event_weight"].iloc[0] == 4.0


# --- Dataset quality gate ---------------------------------------------------


def test_dataset_quality_gate_rejects_tiny_dataset(monkeypatch) -> None:
    settings = get_settings()
    monkeypatch.setattr(settings, "dataset_min_interactions", 10)
    monkeypatch.setattr(settings, "dataset_min_users", 2)
    monkeypatch.setattr(settings, "dataset_min_movies", 2)
    interactions = pd.DataFrame({"user_id": ["u1"], "movie_id": ["m1"]})

    with pytest.raises(RuntimeError, match=DATASET_QUALITY_GATE_MESSAGE):
        validate_dataset_quality(interactions, {"u1": 0}, {"m1": 0})


def test_dataset_quality_gate_passes_healthy_dataset(monkeypatch) -> None:
    settings = get_settings()
    monkeypatch.setattr(settings, "dataset_min_interactions", 2)
    monkeypatch.setattr(settings, "dataset_min_users", 2)
    monkeypatch.setattr(settings, "dataset_min_movies", 2)
    interactions = pd.DataFrame(
        {"user_id": ["u1", "u2"], "movie_id": ["m1", "m2"]}
    )

    validate_dataset_quality(interactions, {"u1": 0, "u2": 1}, {"m1": 0, "m2": 1})


# --- Early stopping metric --------------------------------------------------


def test_validation_ndcg_perfect_ranking_scores_one() -> None:
    user_embeddings = np.array([[1.0, 0.0]], dtype=np.float32)
    movie_embeddings = np.array(
        [[1.0, 0.0], [0.9, 0.0], [0.0, 1.0]], dtype=np.float32
    )

    ndcg = validation_ndcg_at_10(
        user_embeddings,
        movie_embeddings,
        val_relevant={0: {1}},
        train_seen={0: {0}},
    )

    assert ndcg == pytest.approx(1.0)


def test_validation_ndcg_empty_val_returns_zero() -> None:
    ndcg = validation_ndcg_at_10(
        np.zeros((1, 2), dtype=np.float32),
        np.zeros((2, 2), dtype=np.float32),
        val_relevant={},
        train_seen={},
    )

    assert ndcg == 0.0


# --- KPI segmentation -------------------------------------------------------


def test_kpi_segmented_by_variant_model_version_and_position(db_session) -> None:
    log_impressions(
        db_session,
        [
            ImpressionCreate(
                request_id="req-a",
                user_id="u1",
                movie_id="m1",
                rank=1,
                score=1.0,
                model_version="model_v1",
                experiment_variant="explore",
                candidate_source="lightgcn",
                reason_code="model_ranked",
            ),
            ImpressionCreate(
                request_id="req-a",
                user_id="u1",
                movie_id="m2",
                rank=2,
                score=0.9,
                model_version="model_v1",
                experiment_variant="explore",
                candidate_source="lightgcn",
                reason_code="exploration",
            ),
            ImpressionCreate(
                request_id="req-b",
                user_id="u2",
                movie_id="m1",
                rank=1,
                score=1.0,
                model_version="model_v1",
                experiment_variant="control",
                candidate_source="lightgcn",
                reason_code="model_ranked",
            ),
        ],
    )
    log_feedback_event(
        db_session,
        FeedbackCreate(
            event_id="kpi-click-1",
            request_id="req-a",
            user_id="u1",
            movie_id="m1",
            event_type=FeedbackEventType.CLICK,
        ),
    )

    kpi = business_kpi(db_session, window_days=7)

    assert kpi["by_variant"]["explore"]["impressions"] == 2
    assert kpi["by_variant"]["explore"]["clicks"] == 1
    assert kpi["by_variant"]["control"]["impressions"] == 1
    assert kpi["by_variant"]["control"]["clicks"] == 0
    assert kpi["by_model_version"]["model_v1"]["impressions"] == 3
    assert kpi["ctr_by_position"]["1"]["impressions"] == 2
    assert kpi["ctr_by_position"]["1"]["clicks"] == 1
    assert kpi["unique_movies_shown"] == 2


def test_impressions_record_experiment_variant_from_trace(db_session) -> None:
    response = RecommendationResponse(
        user_id="u1",
        items=[_item("m1")],
        trace={
            "request_id": "req-variant",
            "model_version": "model_v1",
            "experiment_variant": "explore",
        },
    )

    log_impressions_for_response(db_session, response)
    row = db_session.scalar(select(RecommendationImpression))

    assert row.experiment_variant == "explore"


# --- Home path integration --------------------------------------------------


def test_home_applies_exploration_and_records_variant(monkeypatch, db_session) -> None:
    from app.recommendation_service import service as recommendation_service

    settings = get_settings()
    monkeypatch.setattr(settings, "recommender_cache_enabled", False)
    monkeypatch.setattr(settings, "graph_rag_enabled", False)
    monkeypatch.setattr(settings, "reco_experiment_enabled", True)
    monkeypatch.setattr(settings, "reco_experiment_variants", "explore:100")
    monkeypatch.setattr(settings, "reco_exploration_epsilon", 0.1)
    monkeypatch.setattr(settings, "reco_fatigue_impressions_threshold", 0)

    movies = [
        MovieMetadata(movie_id=f"m{i}", slug=f"m{i}", title=f"Movie {i}") for i in range(30)
    ]
    monkeypatch.setattr(
        recommendation_service, "get_user_history", lambda db, user_id, limit: []
    )
    monkeypatch.setattr(
        recommendation_service, "get_seen_movie_ids", lambda db, user_id: set()
    )
    monkeypatch.setattr(
        recommendation_service, "get_blocked_movie_ids", lambda db, user_id: set()
    )
    monkeypatch.setattr(
        recommendation_service, "count_positive_events", lambda db, user_id: 0
    )
    monkeypatch.setattr(
        recommendation_service, "trending_candidates", lambda db, limit: movies
    )

    response = recommendation_service.home_recommendations(
        db_session, "u1", limit=20, request_id="req-explore"
    )

    assert response.trace["experiment_variant"] == "explore"
    exploration_items = [item for item in response.items if item.reason == "exploration"]
    assert len(exploration_items) == 2
    assert "exploration" in response.trace["candidate_sources"]


def test_home_filters_fatigued_movies(monkeypatch, db_session) -> None:
    from app.recommendation_service import service as recommendation_service

    settings = get_settings()
    monkeypatch.setattr(settings, "recommender_cache_enabled", False)
    monkeypatch.setattr(settings, "graph_rag_enabled", False)
    monkeypatch.setattr(settings, "reco_experiment_enabled", False)
    monkeypatch.setattr(settings, "reco_exploration_epsilon", 0.0)
    monkeypatch.setattr(settings, "reco_fatigue_impressions_threshold", 2)
    monkeypatch.setattr(settings, "reco_fatigue_window_days", 14)

    for i in range(2):
        log_impressions(
            db_session,
            [
                ImpressionCreate(
                    request_id=f"req-f{i}",
                    user_id="u1",
                    movie_id="tired",
                    rank=1,
                    score=1.0,
                    candidate_source="test",
                    reason_code="model_ranked",
                )
            ],
        )

    movies = [
        MovieMetadata(movie_id="tired", slug="tired", title="Tired"),
        MovieMetadata(movie_id="fresh", slug="fresh", title="Fresh"),
    ]
    monkeypatch.setattr(
        recommendation_service, "get_user_history", lambda db, user_id, limit: []
    )
    monkeypatch.setattr(
        recommendation_service, "get_seen_movie_ids", lambda db, user_id: set()
    )
    monkeypatch.setattr(
        recommendation_service, "get_blocked_movie_ids", lambda db, user_id: set()
    )
    monkeypatch.setattr(
        recommendation_service, "count_positive_events", lambda db, user_id: 0
    )
    monkeypatch.setattr(
        recommendation_service, "trending_candidates", lambda db, limit: movies
    )

    response = recommendation_service.home_recommendations(
        db_session, "u1", limit=5, request_id="req-fatigue"
    )

    movie_ids = [item.movie_id for item in response.items]
    assert "tired" not in movie_ids
    assert "fresh" in movie_ids
    assert "fatigue" in response.trace["filters_applied"]


# --- Similar route cache -----------------------------------------------------


def test_similar_cached_on_second_call(monkeypatch) -> None:
    from app.model_serving_service.model_registry import model_registry
    from app.recommendation_service import service as recommendation_service
    from app.recommendation_service.cache import recommendation_cache

    settings = get_settings()
    monkeypatch.setattr(settings, "recommender_cache_enabled", True)
    monkeypatch.setattr(settings, "recommender_cache_backend", "memory")
    recommendation_cache.memory_backend._items.clear()

    embeddings = np.array([[1.0, 0.0], [0.9, 0.1], [0.0, 1.0]], dtype=np.float32)
    monkeypatch.setattr(
        model_registry,
        "_model",
        type(
            "Loaded",
            (),
            {
                "model_name": "lightgcn",
                "model_version": "cache_test",
                "dataset_version": "d1",
                "user_mapping": {"u1": 0},
                "movie_mapping": {"cache-seed": 0, "near": 1, "far": 2},
                "user_embeddings": embeddings[:1],
                "movie_embeddings": embeddings,
            },
        )(),
    )
    calls = {"details": 0}

    def fake_details(self, slugs):
        calls["details"] += 1
        return {
            slug: MovieMetadata(movie_id=slug, slug=slug, title=slug) for slug in slugs
        }

    monkeypatch.setattr(
        "app.recommendation_service.service.PhimApiClient.movie_details", fake_details
    )
    monkeypatch.setattr(
        "app.recommendation_service.filters.apply_production_filters",
        lambda items, watched: items,
    )

    first = recommendation_service.similar_recommendations("cache-seed", limit=2)
    second = recommendation_service.similar_recommendations("cache-seed", limit=2)

    assert first.items
    assert second.trace.get("cache_hit") is True
    assert second.trace["candidate_sources"] == first.trace["candidate_sources"]
    assert second.trace["request_id"] != first.trace["request_id"]
    assert calls["details"] == 1
    recommendation_cache.memory_backend._items.clear()


# --- Model registry trained_at ----------------------------------------------


def test_registry_status_includes_trained_at(tmp_path) -> None:
    import json

    from app.model_serving_service.model_registry import ModelRegistry

    artifact_dir = tmp_path / "models" / "lightgcn" / "active"
    artifact_dir.mkdir(parents=True)
    trained_at = "2026-07-18T00:00:00+00:00"
    (artifact_dir / "manifest.json").write_text(
        json.dumps(
            {
                "model_name": "lightgcn",
                "model_version": "v_ts",
                "dataset_version": "d_ts",
                "trained_at": trained_at,
            }
        ),
        encoding="utf-8",
    )
    (artifact_dir / "user_mapping.json").write_text(json.dumps({"u1": 0}), encoding="utf-8")
    (artifact_dir / "movie_mapping.json").write_text(json.dumps({"m1": 0}), encoding="utf-8")
    np.save(artifact_dir / "user_embeddings.npy", np.array([[1.0]], dtype=np.float32))
    np.save(artifact_dir / "movie_embeddings.npy", np.array([[1.0]], dtype=np.float32))

    registry = ModelRegistry()
    registry.reload(artifact_dir)

    assert registry.status()["trained_at"] == trained_at
