import json
import logging
from dataclasses import dataclass
from datetime import datetime
from pathlib import Path

import numpy as np

from app.core.config import get_settings
from app.core.metrics import recommendation_model_ready, recommendation_model_trained_timestamp
from app.model_serving_service.artifact_safety import validate_artifact_safety

logger = logging.getLogger(__name__)


@dataclass(frozen=True)
class LoadedModel:
    model_name: str
    model_version: str
    dataset_version: str
    user_mapping: dict[str, int]
    movie_mapping: dict[str, int]
    user_embeddings: np.ndarray
    movie_embeddings: np.ndarray
    trained_at: str | None = None


class ModelRegistry:
    def __init__(self) -> None:
        self._model: LoadedModel | None = None

    @property
    def model(self) -> LoadedModel | None:
        return self._model

    def status(self) -> dict:
        if not self._model:
            return {"ready": False, "model_name": None, "model_version": None}
        return {
            "ready": True,
            "model_name": self._model.model_name,
            "model_version": self._model.model_version,
            "dataset_version": self._model.dataset_version,
            "trained_at": self._model.trained_at,
            "num_users": len(self._model.user_mapping),
            "num_movies": len(self._model.movie_mapping),
        }

    def reload(self, artifact_dir: Path | None = None) -> LoadedModel:
        settings = get_settings()
        root = artifact_dir or _active_or_latest_dir(settings.artifacts_dir)
        try:
            manifest = _read_json(root / "manifest.json")
            user_mapping = _read_json(root / "user_mapping.json")
            movie_mapping = _read_json(root / "movie_mapping.json")
            validate_artifact_safety(manifest, user_mapping, movie_mapping, settings)
            user_embeddings = np.load(root / "user_embeddings.npy")
            movie_embeddings = np.load(root / "movie_embeddings.npy")

            trained_at = manifest.get("trained_at")
            self._model = LoadedModel(
                model_name=str(manifest.get("model_name", "lightgcn")),
                model_version=str(manifest.get("model_version", "unknown")),
                dataset_version=str(manifest.get("dataset_version", "unknown")),
                user_mapping={str(k): int(v) for k, v in user_mapping.items()},
                movie_mapping={str(k): int(v) for k, v in movie_mapping.items()},
                user_embeddings=user_embeddings,
                movie_embeddings=movie_embeddings,
                trained_at=str(trained_at) if trained_at else None,
            )
            recommendation_model_trained_timestamp.set(_to_unix_timestamp(trained_at))
            recommendation_model_ready.set(1)
        except (FileNotFoundError, ValueError, OSError) as exc:
            logger.warning("Failed to load model artifact from %s: %s", root, exc)
            self._model = None
            recommendation_model_ready.set(0)
            raise
        return self._model

    def try_reload(self, artifact_dir: Path | None = None) -> LoadedModel | None:
        try:
            return self.reload(artifact_dir)
        except (FileNotFoundError, ValueError, OSError):
            return None


def _to_unix_timestamp(trained_at) -> float:
    if not trained_at:
        return 0.0
    try:
        return datetime.fromisoformat(str(trained_at)).timestamp()
    except ValueError:
        return 0.0


def _read_json(path: Path) -> dict:
    with path.open("r", encoding="utf-8") as file:
        data = json.load(file)
    if not isinstance(data, dict):
        raise ValueError(f"Expected JSON object at {path}")
    return data


def _active_or_latest_dir(artifacts_dir: Path) -> Path:
    active = artifacts_dir / "models" / "lightgcn" / "active"
    if active.exists():
        return active
    return artifacts_dir / "models" / "lightgcn" / "latest"


model_registry = ModelRegistry()
