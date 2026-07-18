import argparse
import shutil
from datetime import UTC, datetime
from pathlib import Path

import numpy as np
from sqlalchemy import select, update
from sqlalchemy.orm import Session

from app.core.config import get_settings
from app.core.database import SessionLocal
from app.model_serving_service.models import ModelVersion
from app.training_pipeline.io import read_json


def list_model_versions(db: Session | None = None) -> list[dict]:
    with _session(db) as session:
        rows = session.scalars(select(ModelVersion).order_by(ModelVersion.created_at.desc())).all()
        return [
            {
                "model_version": row.model_version,
                "dataset_version": row.dataset_version,
                "graph_version": row.graph_version,
                "status": row.status,
            }
            for row in rows
        ]


def registry_status(db: Session | None = None) -> dict:
    with _session(db) as session:
        active = session.scalar(select(ModelVersion).where(ModelVersion.status == "active"))
        return {
            "active_model_version": active.model_version if active else None,
            "dataset_version": active.dataset_version if active else None,
            "graph_version": active.graph_version if active else None,
        }


def promote_model(
    model_version: str,
    db: Session | None = None,
    *,
    skip_metric_gate: bool = False,
) -> dict:
    settings = get_settings()
    artifact_dir = _artifact_dir(model_version)
    manifest = _validate_candidate_artifact(artifact_dir)
    if not skip_metric_gate:
        _validate_metrics(manifest.get("metrics", {}))
    _smoke_inference(artifact_dir)
    with _session(db) as session:
        previous_active = session.scalar(
            select(ModelVersion).where(ModelVersion.status == "active")
        )
        if previous_active:
            previous_active.status = "archived"
            previous_active.archived_at = datetime.now(UTC)
        session.execute(
            update(ModelVersion)
            .where(ModelVersion.model_version == model_version)
            .values(status="archived")
        )
        row = ModelVersion(
            model_version=model_version,
            dataset_version=str(manifest.get("dataset_version", "unknown")),
            graph_version=str(manifest.get("graph_version", settings.graph_version)),
            status="active",
            metrics_json=manifest.get("metrics", {}),
            artifact_paths_json=manifest.get("artifact_paths", {}),
            activated_at=datetime.now(UTC),
        )
        session.add(row)
        session.commit()
    _copy_artifact_dir(artifact_dir, settings.artifacts_dir / "models" / "lightgcn" / "active")
    return {
        "promoted": model_version,
        "previous_active": previous_active.model_version if previous_active else None,
    }


def rollback_model(db: Session | None = None) -> dict:
    settings = get_settings()
    with _session(db) as session:
        active = session.scalar(select(ModelVersion).where(ModelVersion.status == "active"))
        previous = session.scalar(
            select(ModelVersion)
            .where(ModelVersion.status == "archived")
            .order_by(ModelVersion.archived_at.desc())
        )
        if previous is None:
            raise RuntimeError("No archived model available for rollback")
        if active:
            active.status = "archived"
            active.archived_at = datetime.now(UTC)
        previous.status = "active"
        previous.activated_at = datetime.now(UTC)
        session.commit()
        restored_version = previous.model_version
    _copy_artifact_dir(
        _artifact_dir(restored_version),
        settings.artifacts_dir / "models" / "lightgcn" / "active",
    )
    return {"rolled_back_to": restored_version}


def _validate_candidate_artifact(artifact_dir: Path) -> dict:
    required = [
        "manifest.json",
        "user_mapping.json",
        "movie_mapping.json",
        "user_embeddings.npy",
        "movie_embeddings.npy",
    ]
    missing = [name for name in required if not (artifact_dir / name).exists()]
    if missing:
        raise FileNotFoundError(f"Missing model artifact files: {missing}")
    manifest = read_json(artifact_dir / "manifest.json")
    if not manifest.get("dataset_version"):
        raise ValueError("Model manifest must contain dataset_version")
    return manifest


def _validate_metrics(metrics: dict) -> None:
    settings = get_settings()
    hr = _metric_value(metrics, "hr@10")
    ndcg = _metric_value(metrics, "ndcg@10")
    popularity_bias = _metric_value(metrics, "popularity_bias")
    if hr < settings.min_hr_at_10:
        raise ValueError(f"hr@10 below threshold: {hr} < {settings.min_hr_at_10}")
    if ndcg < settings.min_ndcg_at_10:
        raise ValueError(f"ndcg@10 below threshold: {ndcg} < {settings.min_ndcg_at_10}")
    if popularity_bias > settings.max_popularity_bias:
        raise ValueError(
            f"popularity_bias above threshold: {popularity_bias} > {settings.max_popularity_bias}"
        )


def _metric_value(metrics: dict, name: str) -> float:
    if name in metrics:
        return float(metrics[name])
    for split in ("test", "val"):
        if isinstance(metrics.get(split), dict) and name in metrics[split]:
            return float(metrics[split][name])
    return 0.0


def _smoke_inference(artifact_dir: Path) -> None:
    user_embeddings = np.load(artifact_dir / "user_embeddings.npy")
    movie_embeddings = np.load(artifact_dir / "movie_embeddings.npy")
    if user_embeddings.size == 0 or movie_embeddings.size == 0:
        raise ValueError("Smoke inference failed: empty embeddings")
    _ = movie_embeddings[0] @ user_embeddings[0]


def _artifact_dir(model_version: str) -> Path:
    return get_settings().artifacts_dir / "models" / "lightgcn" / model_version


def _copy_artifact_dir(source: Path, destination: Path) -> None:
    destination.mkdir(parents=True, exist_ok=True)
    for path in source.iterdir():
        if path.is_file():
            shutil.copy2(path, destination / path.name)


class _session:
    def __init__(self, db: Session | None) -> None:
        self.db = db
        self.created = db is None

    def __enter__(self) -> Session:
        self.session = self.db or SessionLocal()
        return self.session

    def __exit__(self, exc_type, exc, tb) -> bool:
        if self.created:
            self.session.close()
        return False


def main() -> None:
    parser = argparse.ArgumentParser()
    sub = parser.add_subparsers(dest="command", required=True)
    sub.add_parser("list")
    promote = sub.add_parser("promote")
    promote.add_argument("--model-version", required=True)
    promote.add_argument(
        "--force",
        action="store_true",
        help="Skip HR/NDCG metric gates (bootstrap / emergency promote)",
    )
    sub.add_parser("rollback")
    sub.add_parser("status")
    args = parser.parse_args()
    if args.command == "list":
        print(list_model_versions())
    elif args.command == "promote":
        print(promote_model(args.model_version, skip_metric_gate=args.force))
    elif args.command == "rollback":
        print(rollback_model())
    elif args.command == "status":
        print(registry_status())


if __name__ == "__main__":
    main()
