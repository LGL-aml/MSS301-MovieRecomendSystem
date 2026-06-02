import json

import numpy as np
import pandas as pd

from app.core.config import get_settings
from app.training_pipeline.evaluate import evaluate_latest


def test_eval_does_not_train_on_test_interactions(tmp_path, monkeypatch) -> None:
    settings = get_settings()
    monkeypatch.setattr(settings, "artifacts_dir", tmp_path)
    dataset_dir = tmp_path / "datasets"
    model_dir = tmp_path / "models" / "lightgcn" / "latest"
    dataset_dir.mkdir(parents=True)
    model_dir.mkdir(parents=True)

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
            }
        ]
    ).to_parquet(dataset_dir / "train.parquet", index=False)
    pd.DataFrame(columns=["user_id", "movie_id"]).to_parquet(dataset_dir / "val.parquet")
    pd.DataFrame(
        [
            {
                "user_id": "u1",
                "movie_id": "m_test_only",
                "user_index": 0,
                "movie_index": None,
                "score": 1,
                "last_timestamp": "2026-01-02",
                "is_known_user": True,
                "is_known_movie": False,
            }
        ]
    ).to_parquet(dataset_dir / "test.parquet", index=False)
    (dataset_dir / "manifest.json").write_text(
        json.dumps({"dataset_version": "dataset_test", "split_strategy": "temporal"}),
        encoding="utf-8",
    )
    (model_dir / "manifest.json").write_text(
        json.dumps({"model_version": "model_test", "dataset_version": "dataset_test"}),
        encoding="utf-8",
    )
    (model_dir / "movie_mapping.json").write_text(json.dumps({"m1": 0}), encoding="utf-8")
    np.save(model_dir / "user_embeddings.npy", np.array([[1.0]], dtype=np.float32))
    np.save(model_dir / "movie_embeddings.npy", np.array([[1.0]], dtype=np.float32))

    result = evaluate_latest(top_k=1)

    assert result["dataset_version"] == "dataset_test"
    assert result["metrics"]["test"]["hr@1"] == 0.0


def test_evaluate_val_and_test_are_separate(tmp_path, monkeypatch) -> None:
    settings = get_settings()
    monkeypatch.setattr(settings, "artifacts_dir", tmp_path)
    dataset_dir = tmp_path / "datasets"
    model_dir = tmp_path / "models" / "lightgcn" / "latest"
    dataset_dir.mkdir(parents=True)
    model_dir.mkdir(parents=True)
    base = {
        "user_id": "u1",
        "user_index": 0,
        "score": 1,
        "is_known_user": True,
        "is_known_movie": True,
    }
    pd.DataFrame([{**base, "movie_id": "m1", "movie_index": 0}]).to_parquet(
        dataset_dir / "train.parquet", index=False
    )
    pd.DataFrame([{**base, "movie_id": "m2", "movie_index": 1}]).to_parquet(
        dataset_dir / "val.parquet", index=False
    )
    pd.DataFrame([{**base, "movie_id": "m3", "movie_index": 2}]).to_parquet(
        dataset_dir / "test.parquet", index=False
    )
    (dataset_dir / "manifest.json").write_text(
        json.dumps({"dataset_version": "dataset_test", "split_strategy": "temporal"}),
        encoding="utf-8",
    )
    (model_dir / "manifest.json").write_text(
        json.dumps({"model_version": "model_test", "dataset_version": "dataset_test"}),
        encoding="utf-8",
    )
    (model_dir / "movie_mapping.json").write_text(
        json.dumps({"m1": 0, "m2": 1, "m3": 2}), encoding="utf-8"
    )
    np.save(model_dir / "user_embeddings.npy", np.array([[1.0]], dtype=np.float32))
    np.save(model_dir / "movie_embeddings.npy", np.array([[0.0], [1.0], [0.5]], dtype=np.float32))

    result = evaluate_latest(top_k=1)

    assert set(result["metrics"]) == {"val", "test"}
    assert result["metrics"]["val"]["hr@1"] == 1.0
    assert result["metrics"]["test"]["hr@1"] == 0.0


def test_evaluate_does_not_merge_val_test(tmp_path, monkeypatch) -> None:
    settings = get_settings()
    monkeypatch.setattr(settings, "artifacts_dir", tmp_path)
    dataset_dir = tmp_path / "datasets"
    model_dir = tmp_path / "models" / "lightgcn" / "latest"
    dataset_dir.mkdir(parents=True)
    model_dir.mkdir(parents=True)
    base = {
        "user_id": "u1",
        "user_index": 0,
        "score": 1,
        "is_known_user": True,
        "is_known_movie": True,
    }
    pd.DataFrame([{**base, "movie_id": "m1", "movie_index": 0}]).to_parquet(
        dataset_dir / "train.parquet", index=False
    )
    pd.DataFrame([{**base, "movie_id": "m2", "movie_index": 1}]).to_parquet(
        dataset_dir / "val.parquet", index=False
    )
    pd.DataFrame([{**base, "movie_id": "m3", "movie_index": 2}]).to_parquet(
        dataset_dir / "test.parquet", index=False
    )
    (dataset_dir / "manifest.json").write_text(
        json.dumps({"dataset_version": "dataset_test"}), encoding="utf-8"
    )
    (model_dir / "manifest.json").write_text(
        json.dumps({"model_version": "model_test", "dataset_version": "dataset_test"}),
        encoding="utf-8",
    )
    (model_dir / "movie_mapping.json").write_text(
        json.dumps({"m1": 0, "m2": 1, "m3": 2}), encoding="utf-8"
    )
    np.save(model_dir / "user_embeddings.npy", np.array([[1.0]], dtype=np.float32))
    np.save(model_dir / "movie_embeddings.npy", np.array([[0.0], [1.0], [0.5]], dtype=np.float32))

    val_only = evaluate_latest(top_k=1, split="val")
    test_only = evaluate_latest(top_k=1, split="test")

    assert set(val_only["metrics"]) == {"val"}
    assert set(test_only["metrics"]) == {"test"}
    assert val_only["metrics"]["val"]["hr@1"] != test_only["metrics"]["test"]["hr@1"]
