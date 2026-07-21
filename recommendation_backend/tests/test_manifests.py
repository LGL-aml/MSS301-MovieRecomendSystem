import json

import numpy as np
import pandas as pd
import pytest

from app.core.config import get_settings
from app.model_serving_service.model_registry import ModelRegistry
from app.training_pipeline.evaluate import evaluate_latest
from app.training_pipeline.train_lightgcn import train_lightgcn


def test_model_manifest_created(tmp_path, monkeypatch) -> None:
    settings = get_settings()
    monkeypatch.setattr(settings, "artifacts_dir", tmp_path)
    monkeypatch.setattr(settings, "lightgcn_epochs", 1)
    monkeypatch.setattr(settings, "lightgcn_embedding_dim", 4)
    monkeypatch.setattr(settings, "lightgcn_batch_size", 2)
    monkeypatch.setattr(settings, "dataset_min_interactions", 1)
    monkeypatch.setattr(settings, "dataset_min_users", 1)
    monkeypatch.setattr(settings, "dataset_min_movies", 1)
    dataset_dir = tmp_path / "datasets"
    dataset_dir.mkdir(parents=True)
    pd.DataFrame(
        [
            {
                "user_id": "u1",
                "movie_id": "m1",
                "user_index": 0,
                "movie_index": 0,
                "score": 1,
                "last_timestamp": "2026-01-01",
                "is_known_user": True,
                "is_known_movie": True,
            },
            {
                "user_id": "u1",
                "movie_id": "m2",
                "user_index": 0,
                "movie_index": 1,
                "score": 1,
                "last_timestamp": "2026-01-02",
                "is_known_user": True,
                "is_known_movie": True,
            },
        ]
    ).to_parquet(dataset_dir / "train.parquet", index=False)
    (dataset_dir / "user_mapping.json").write_text(json.dumps({"u1": 0}), encoding="utf-8")
    (dataset_dir / "movie_mapping.json").write_text(
        json.dumps({"m1": 0, "m2": 1}), encoding="utf-8"
    )
    (dataset_dir / "manifest.json").write_text(
        json.dumps({"dataset_version": "dataset_test"}), encoding="utf-8"
    )

    artifact_dir = train_lightgcn()
    manifest = json.loads((artifact_dir / "manifest.json").read_text(encoding="utf-8"))

    assert manifest["dataset_version"] == "dataset_test"
    assert manifest["status"] == "candidate"
    assert "artifact_paths" in manifest


def test_model_registry_loads_active_manifest(tmp_path) -> None:
    artifact_dir = tmp_path / "models" / "lightgcn" / "active"
    artifact_dir.mkdir(parents=True)
    (artifact_dir / "manifest.json").write_text(
        json.dumps(
            {
                "model_name": "lightgcn",
                "model_version": "model_test",
                "dataset_version": "dataset_test",
            }
        ),
        encoding="utf-8",
    )
    (artifact_dir / "user_mapping.json").write_text(json.dumps({"u1": 0}), encoding="utf-8")
    (artifact_dir / "movie_mapping.json").write_text(json.dumps({"m1": 0}), encoding="utf-8")
    np.save(artifact_dir / "user_embeddings.npy", np.array([[1.0]], dtype=np.float32))
    np.save(artifact_dir / "movie_embeddings.npy", np.array([[1.0]], dtype=np.float32))

    registry = ModelRegistry()
    model = registry.reload(tmp_path / "models" / "lightgcn" / "active")

    assert model.model_version == "model_test"
    assert model.dataset_version == "dataset_test"


def test_model_registry_fallback_when_missing(tmp_path) -> None:
    registry = ModelRegistry()

    assert registry.try_reload(tmp_path / "missing") is None
    assert registry.status()["ready"] is False


def test_train_requires_train_split(tmp_path, monkeypatch) -> None:
    settings = get_settings()
    monkeypatch.setattr(settings, "artifacts_dir", tmp_path)
    (tmp_path / "datasets").mkdir(parents=True)

    with pytest.raises(FileNotFoundError, match="train.parquet"):
        train_lightgcn()


def test_train_does_not_fallback_to_full_interactions(tmp_path, monkeypatch) -> None:
    settings = get_settings()
    monkeypatch.setattr(settings, "artifacts_dir", tmp_path)
    dataset_dir = tmp_path / "datasets"
    dataset_dir.mkdir(parents=True)
    pd.DataFrame(
        [{"user_id": "u1", "movie_id": "m1", "user_index": 0, "movie_index": 0, "score": 1}]
    ).to_parquet(dataset_dir / "interactions.parquet", index=False)
    (dataset_dir / "user_mapping.json").write_text(json.dumps({"u1": 0}), encoding="utf-8")
    (dataset_dir / "movie_mapping.json").write_text(json.dumps({"m1": 0}), encoding="utf-8")

    with pytest.raises(FileNotFoundError, match="full interactions"):
        train_lightgcn()


def test_evaluate_rejects_manifest_mismatch(tmp_path, monkeypatch) -> None:
    _write_minimal_eval_artifacts(tmp_path, "dataset_v1", "dataset_v2")
    settings = get_settings()
    monkeypatch.setattr(settings, "artifacts_dir", tmp_path)

    with pytest.raises(ValueError, match="dataset_version"):
        evaluate_latest(top_k=1)


def test_evaluate_allows_manifest_mismatch_only_when_explicit(tmp_path, monkeypatch) -> None:
    _write_minimal_eval_artifacts(tmp_path, "dataset_v1", "dataset_v2")
    settings = get_settings()
    monkeypatch.setattr(settings, "artifacts_dir", tmp_path)

    result = evaluate_latest(top_k=1, allow_manifest_mismatch=True)

    assert result["dataset_version"] == "dataset_v2"


def _write_minimal_eval_artifacts(
    root,
    model_dataset_version: str,
    dataset_version: str,
) -> None:
    dataset_dir = root / "datasets"
    model_dir = root / "models" / "lightgcn" / "latest"
    dataset_dir.mkdir(parents=True)
    model_dir.mkdir(parents=True)
    row = {
        "user_id": "u1",
        "movie_id": "m1",
        "user_index": 0,
        "movie_index": 0,
        "score": 1,
        "is_known_user": True,
        "is_known_movie": True,
    }
    pd.DataFrame([row]).to_parquet(dataset_dir / "train.parquet", index=False)
    pd.DataFrame([row]).to_parquet(dataset_dir / "val.parquet", index=False)
    pd.DataFrame([row]).to_parquet(dataset_dir / "test.parquet", index=False)
    (dataset_dir / "manifest.json").write_text(
        json.dumps({"dataset_version": dataset_version}), encoding="utf-8"
    )
    (model_dir / "manifest.json").write_text(
        json.dumps(
            {"model_version": "model_test", "dataset_version": model_dataset_version}
        ),
        encoding="utf-8",
    )
    (model_dir / "movie_mapping.json").write_text(json.dumps({"m1": 0}), encoding="utf-8")
    np.save(model_dir / "user_embeddings.npy", np.array([[1.0]], dtype=np.float32))
    np.save(model_dir / "movie_embeddings.npy", np.array([[1.0]], dtype=np.float32))
