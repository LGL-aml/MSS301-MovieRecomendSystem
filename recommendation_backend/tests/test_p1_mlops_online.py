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
from app.model_serving_service.models import ModelVersion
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
    engine = create_engine("sqlite+pysqlite:///:memory:")
    for table in [
        ModelVersion.__table__,
        RecommendationImpression.__table__,
        RecommendationFeedbackEvent.__table__,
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


def test_rollback_restores_previous_active_model(tmp_path, monkeypatch, p1_session) -> None:
    settings = get_settings()
    monkeypatch.setattr(settings, "artifacts_dir", tmp_path)
    _write_artifact(tmp_path, "model1")
    _write_artifact(tmp_path, "model2")
    promote_model("model1", db=p1_session)
    promote_model("model2", db=p1_session)

    result = rollback_model(db=p1_session)

    assert result["rolled_back_to"] == "model1"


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
    assert p1_session.scalar(select(func.count()).select_from(RecommendationImpression)) == 1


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

    assert recommendation_cache.get_user_event_version_sync("u1") == 1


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
