from fastapi import APIRouter

from app.model_serving_service.model_registry import model_registry
from app.model_serving_service.service import ModelScoreRequest, ModelScoreResponse, model_score

router = APIRouter(tags=["Model Serving Service"])


@router.get("/model/status")
def get_model_status() -> dict:
    return model_registry.status()


@router.post("/model/reload")
def reload_model() -> dict:
    model = model_registry.try_reload()
    if model is None:
        return {"ready": False, "model_name": None, "model_version": None, "dataset_version": None}
    return {
        "ready": True,
        "model_name": model.model_name,
        "model_version": model.model_version,
        "dataset_version": model.dataset_version,
        "num_users": len(model.user_mapping),
        "num_movies": len(model.movie_mapping),
    }


@router.post("/model/score", response_model=ModelScoreResponse)
def post_model_score(payload: ModelScoreRequest) -> ModelScoreResponse:
    return model_score(payload)
