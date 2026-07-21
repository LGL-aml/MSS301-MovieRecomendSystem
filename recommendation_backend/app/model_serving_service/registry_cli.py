import argparse
import shutil
from datetime import UTC, datetime
from pathlib import Path
from uuid import uuid4

import numpy as np
from sqlalchemy import select
from sqlalchemy.orm import Session

from app.core.config import get_settings
from app.core.database import SessionLocal
from app.model_serving_service.artifact_safety import (
    artifact_safety_report,
    validate_artifact_safety,
)
from app.model_serving_service.models import ModelOperationAudit, ModelVersion
from app.training_pipeline.io import read_json


def list_model_versions(db: Session | None = None) -> list[dict]:
    settings = get_settings()
    with _session(db) as session:
        rows = session.scalars(select(ModelVersion).order_by(ModelVersion.created_at.desc())).all()
        registry_rows = {row.model_version: row for row in rows}
        versions = set(registry_rows) | set(_artifact_versions(settings.artifacts_dir))
        result = []
        for version in versions:
            row = registry_rows.get(version)
            artifact_dir = _artifact_dir(version)
            inspection = _inspect_artifact(artifact_dir)
            result.append(
                {
                    "model_version": version,
                    "dataset_version": (
                        row.dataset_version
                        if row
                        else inspection.get("dataset_version", "unknown")
                    ),
                    "graph_version": row.graph_version if row else inspection.get("graph_version"),
                    "status": row.status if row else "candidate",
                    "metrics": row.metrics_json if row else inspection.get("metrics", {}),
                    "trained_at": inspection.get("trained_at"),
                    "num_users": inspection.get("num_users"),
                    "num_movies": inspection.get("num_movies"),
                    "num_interactions": inspection.get("num_interactions"),
                    "artifact_available": inspection.get("artifact_available", False),
                    "production_eligible": inspection.get("production_eligible", False),
                    "safety_problems": inspection.get("safety_problems", []),
                    "metric_gate": inspection.get("metric_gate", "unknown"),
                    "created_at": row.created_at.isoformat() if row else None,
                    "activated_at": (
                        row.activated_at.isoformat() if row and row.activated_at else None
                    ),
                    "archived_at": row.archived_at.isoformat() if row and row.archived_at else None,
                }
            )
        return sorted(
            result,
            key=lambda item: item.get("trained_at") or item.get("created_at") or "",
            reverse=True,
        )


def list_model_audits(db: Session | None = None, limit: int = 50) -> list[dict]:
    with _session(db) as session:
        rows = session.scalars(
            select(ModelOperationAudit)
            .order_by(ModelOperationAudit.created_at.desc())
            .limit(limit)
        ).all()
        return [
            {
                "id": str(row.id),
                "action": row.action,
                "from_model_version": row.from_model_version,
                "to_model_version": row.to_model_version,
                "actor_id": row.actor_id,
                "reason": row.reason,
                "created_at": row.created_at.isoformat(),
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
    actor_id: str = "system",
    reason: str | None = None,
) -> dict:
    settings = get_settings()
    artifact_dir = _artifact_dir(model_version)
    manifest = _validate_candidate_artifact(artifact_dir)
    if not skip_metric_gate:
        _validate_metrics(manifest.get("metrics", {}))
    _smoke_inference(artifact_dir)
    backup = _activate_artifact(artifact_dir)
    try:
        with _session(db) as session:
            previous_active = session.scalar(
                select(ModelVersion).where(ModelVersion.status == "active")
            )
            previous_version = previous_active.model_version if previous_active else None
            if previous_active and previous_version != model_version:
                previous_active.status = "archived"
                previous_active.archived_at = datetime.now(UTC)
            row = session.scalar(
                select(ModelVersion).where(ModelVersion.model_version == model_version)
            )
            if row is None:
                row = ModelVersion(
                    model_version=model_version,
                    dataset_version="unknown",
                    status="candidate",
                )
                session.add(row)
            row.dataset_version = str(manifest.get("dataset_version", "unknown"))
            row.graph_version = str(manifest.get("graph_version", settings.graph_version))
            row.status = "active"
            row.metrics_json = manifest.get("metrics", {})
            row.artifact_paths_json = manifest.get("artifact_paths", {})
            row.activated_at = datetime.now(UTC)
            row.archived_at = None
            session.add(
                ModelOperationAudit(
                    action="promote",
                    from_model_version=previous_version,
                    to_model_version=model_version,
                    actor_id=actor_id,
                    reason=reason,
                )
            )
            session.commit()
    except Exception:
        _restore_active_artifact(backup)
        raise
    _discard_backup(backup)
    return {
        "promoted": model_version,
        "previous_active": previous_version,
    }


def rollback_model(
    db: Session | None = None,
    *,
    actor_id: str = "system",
    reason: str | None = None,
) -> dict:
    with _session(db) as session:
        active = session.scalar(select(ModelVersion).where(ModelVersion.status == "active"))
        previous = session.scalar(
            select(ModelVersion)
            .where(ModelVersion.status == "archived")
            .order_by(ModelVersion.archived_at.desc())
        )
        if previous is None:
            raise RuntimeError("No archived model available for rollback")
        restored_version = previous.model_version
        active_version = active.model_version if active else None
        _validate_candidate_artifact(_artifact_dir(restored_version))

    backup = _activate_artifact(_artifact_dir(restored_version))
    try:
        with _session(db) as session:
            active = session.scalar(select(ModelVersion).where(ModelVersion.status == "active"))
            previous = session.scalar(
                select(ModelVersion).where(ModelVersion.model_version == restored_version)
            )
            if active:
                active.status = "archived"
                active.archived_at = datetime.now(UTC)
            previous.status = "active"
            previous.activated_at = datetime.now(UTC)
            previous.archived_at = None
            session.add(
                ModelOperationAudit(
                    action="rollback",
                    from_model_version=active_version,
                    to_model_version=restored_version,
                    actor_id=actor_id,
                    reason=reason,
                )
            )
            session.commit()
    except Exception:
        _restore_active_artifact(backup)
        raise
    _discard_backup(backup)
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
    validate_artifact_safety(
        manifest,
        read_json(artifact_dir / "user_mapping.json"),
        read_json(artifact_dir / "movie_mapping.json"),
    )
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


def _artifact_versions(artifacts_dir: Path) -> list[str]:
    root = artifacts_dir / "models" / "lightgcn"
    if not root.exists():
        return []
    return [
        path.name
        for path in root.iterdir()
        if path.is_dir()
        and path.name not in {"active", "latest"}
        and not path.name.startswith(".")
        and (path / "manifest.json").exists()
    ]


def _inspect_artifact(artifact_dir: Path) -> dict:
    required = (
        "manifest.json",
        "user_mapping.json",
        "movie_mapping.json",
        "user_embeddings.npy",
        "movie_embeddings.npy",
    )
    if any(not (artifact_dir / name).exists() for name in required):
        return {"artifact_available": False, "safety_problems": ["artifact files missing"]}
    try:
        manifest = read_json(artifact_dir / "manifest.json")
        user_mapping = read_json(artifact_dir / "user_mapping.json")
        movie_mapping = read_json(artifact_dir / "movie_mapping.json")
        safety = artifact_safety_report(manifest, user_mapping, movie_mapping)
        try:
            _validate_metrics(manifest.get("metrics", {}))
            metric_gate = "passed"
        except ValueError:
            metric_gate = "failed"
        quality = manifest.get("data_quality", {})
        interactions = (
            quality.get("num_interactions", manifest.get("num_interactions", 0))
            if isinstance(quality, dict)
            else manifest.get("num_interactions", 0)
        )
        return {
            "artifact_available": True,
            "dataset_version": str(manifest.get("dataset_version", "unknown")),
            "graph_version": manifest.get("graph_version"),
            "metrics": manifest.get("metrics", {}),
            "trained_at": manifest.get("trained_at"),
            "num_users": len(user_mapping),
            "num_movies": len(movie_mapping),
            "num_interactions": int(interactions or 0),
            "production_eligible": safety["eligible"],
            "safety_problems": safety["problems"],
            "metric_gate": metric_gate,
        }
    except (OSError, ValueError) as exc:
        return {
            "artifact_available": False,
            "production_eligible": False,
            "safety_problems": [str(exc)],
            "metric_gate": "unknown",
        }


def _activate_artifact(source: Path) -> Path | None:
    """Atomically swap the active artifact directory, retaining a rollback copy."""
    root = get_settings().artifacts_dir / "models" / "lightgcn"
    root.mkdir(parents=True, exist_ok=True)
    active = root / "active"
    staging = root / f".active-stage-{uuid4()}"
    backup = root / f".active-backup-{uuid4()}" if active.exists() else None
    try:
        shutil.copytree(source, staging)
        _smoke_inference(staging)
        if backup:
            active.rename(backup)
        staging.rename(active)
        return backup
    except Exception:
        if staging.exists():
            shutil.rmtree(staging)
        if backup and backup.exists() and not active.exists():
            backup.rename(active)
        raise


def _restore_active_artifact(backup: Path | None) -> None:
    active = get_settings().artifacts_dir / "models" / "lightgcn" / "active"
    if active.exists():
        shutil.rmtree(active)
    if backup and backup.exists():
        backup.rename(active)


def _discard_backup(backup: Path | None) -> None:
    if backup and backup.exists():
        shutil.rmtree(backup)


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
