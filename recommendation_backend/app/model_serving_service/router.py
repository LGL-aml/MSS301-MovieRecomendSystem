from fastapi import APIRouter, Depends, Header, HTTPException, Query
from pydantic import BaseModel, Field
from sqlalchemy.orm import Session

from app.core.database import get_db
from app.model_serving_service.model_registry import model_registry
from app.model_serving_service.models import ModelOperationAudit
from app.model_serving_service.registry_cli import (
    list_model_audits,
    list_model_versions,
    promote_model,
    rollback_model,
)
from app.model_serving_service.service import ModelScoreRequest, ModelScoreResponse, model_score
from app.model_serving_service.training_jobs import start_training, training_status

router = APIRouter(tags=["Model Serving Service"])


class ModelPromoteRequest(BaseModel):
    model_version: str = Field(min_length=1, max_length=255)
    reason: str = Field(min_length=3, max_length=1000)


class ModelRollbackRequest(BaseModel):
    reason: str = Field(min_length=3, max_length=1000)


class ModelTrainRequest(BaseModel):
    reason: str = Field(min_length=3, max_length=1000)


@router.get("/model/status")
def get_model_status() -> dict:
    return model_registry.status()


@router.post("/model/reload")
def reload_model(
    db: Session = Depends(get_db),
    x_actor_id: str | None = Header(default=None),
) -> dict:
    before = model_registry.model.model_version if model_registry.model else None
    model = model_registry.try_reload()
    if model is None:
        return {"ready": False, "model_name": None, "model_version": None, "dataset_version": None}
    db.add(
        ModelOperationAudit(
            action="reload",
            from_model_version=before,
            to_model_version=model.model_version,
            actor_id=_actor(x_actor_id),
            reason="Hot reload active artifact",
        )
    )
    db.commit()
    return {
        "ready": True,
        "model_name": model.model_name,
        "model_version": model.model_version,
        "dataset_version": model.dataset_version,
        "num_users": len(model.user_mapping),
        "num_movies": len(model.movie_mapping),
    }


@router.get("/model/versions")
def get_model_versions(db: Session = Depends(get_db)) -> dict:
    return {"items": list_model_versions(db)}


@router.get("/model/audits")
def get_model_audits(
    limit: int = Query(default=50, ge=1, le=200),
    db: Session = Depends(get_db),
) -> dict:
    return {"items": list_model_audits(db, limit=limit)}


@router.get("/model/training")
def get_model_training() -> dict:
    return training_status()


@router.post("/model/training")
def post_model_training(
    payload: ModelTrainRequest,
    x_actor_id: str | None = Header(default=None),
) -> dict:
    try:
        return start_training(actor_id=_actor(x_actor_id), reason=payload.reason)
    except RuntimeError as exc:
        raise HTTPException(status_code=409, detail=str(exc)) from exc


@router.post("/model/promote")
def post_promote_model(
    payload: ModelPromoteRequest,
    db: Session = Depends(get_db),
    x_actor_id: str | None = Header(default=None),
) -> dict:
    try:
        result = promote_model(
            payload.model_version,
            db,
            actor_id=_actor(x_actor_id),
            reason=payload.reason,
        )
        loaded = model_registry.reload()
        return result | {"model": _loaded_status(loaded)}
    except FileNotFoundError as exc:
        raise HTTPException(status_code=404, detail=str(exc)) from exc
    except (RuntimeError, ValueError, OSError) as exc:
        raise HTTPException(status_code=409, detail=str(exc)) from exc


@router.post("/model/rollback")
def post_rollback_model(
    payload: ModelRollbackRequest,
    db: Session = Depends(get_db),
    x_actor_id: str | None = Header(default=None),
) -> dict:
    try:
        result = rollback_model(
            db,
            actor_id=_actor(x_actor_id),
            reason=payload.reason,
        )
        loaded = model_registry.reload()
        return result | {"model": _loaded_status(loaded)}
    except FileNotFoundError as exc:
        raise HTTPException(status_code=404, detail=str(exc)) from exc
    except (RuntimeError, ValueError, OSError) as exc:
        raise HTTPException(status_code=409, detail=str(exc)) from exc


@router.post("/model/score", response_model=ModelScoreResponse)
def post_model_score(payload: ModelScoreRequest) -> ModelScoreResponse:
    return model_score(payload)


def _actor(value: str | None) -> str:
    return (value or "service").strip()[:255] or "service"


def _loaded_status(model) -> dict:
    return {
        "ready": True,
        "model_name": model.model_name,
        "model_version": model.model_version,
        "dataset_version": model.dataset_version,
        "num_users": len(model.user_mapping),
        "num_movies": len(model.movie_mapping),
    }
