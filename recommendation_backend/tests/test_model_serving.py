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


def test_score_candidates_selects_top_k_before_building_results(monkeypatch) -> None:
    from app.model_serving_service.model_registry import model_registry
    from app.model_serving_service.service import score_candidates

    monkeypatch.setattr(
        model_registry,
        "_model",
        type(
            "Loaded",
            (),
            {
                "model_name": "lightgcn",
                "user_mapping": {"u1": 0},
                "movie_mapping": {"m1": 0, "m2": 1, "m3": 2, "m4": 3},
                "user_embeddings": np.array([[1.0, 0.0]], dtype=np.float32),
                "movie_embeddings": np.array(
                    [[0.1, 0.0], [0.9, 0.0], [0.3, 0.0], [0.8, 0.0]],
                    dtype=np.float32,
                ),
            },
        )(),
    )

    result = score_candidates("u1", ["m1", "m2", "m3", "m4"], limit=2)

    assert [item.movie_id for item in result] == ["m2", "m4"]
