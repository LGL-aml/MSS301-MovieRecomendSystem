import json

import numpy as np

from app.model_serving_service.model_registry import ModelRegistry


def test_model_registry_loads_exported_embeddings(tmp_path) -> None:
    artifact_dir = tmp_path / "latest"
    artifact_dir.mkdir()
    (artifact_dir / "manifest.json").write_text(
        json.dumps({"model_name": "lightgcn", "model_version": "test-version"}),
        encoding="utf-8",
    )
    (artifact_dir / "user_mapping.json").write_text(json.dumps({"u1": 0}), encoding="utf-8")
    (artifact_dir / "movie_mapping.json").write_text(json.dumps({"m1": 0}), encoding="utf-8")
    np.save(artifact_dir / "user_embeddings.npy", np.array([[1.0, 0.0]], dtype=np.float32))
    np.save(artifact_dir / "movie_embeddings.npy", np.array([[0.5, 0.0]], dtype=np.float32))

    registry = ModelRegistry()
    model = registry.reload(artifact_dir)

    assert model.model_version == "test-version"
    assert registry.status()["ready"] is True
    assert model.user_mapping["u1"] == 0
    assert model.movie_mapping["m1"] == 0

