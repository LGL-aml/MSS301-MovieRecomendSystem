from time import perf_counter

from pydantic import BaseModel, Field

from app.core.metrics import recommendation_model_latency_seconds
from app.model_serving_service.model_registry import model_registry
from app.shared.schemas import RecommendationItem


class ModelScoreRequest(BaseModel):
    user_id: str = Field(min_length=1)
    candidate_movie_ids: list[str] = Field(min_length=1)


class ModelScoreResponse(BaseModel):
    model_name: str
    model_version: str
    scores: list[RecommendationItem]


def score_candidates(user_id: str, candidate_movie_ids: list[str]) -> list[RecommendationItem]:
    started = perf_counter()
    model = model_registry.model
    if not model:
        recommendation_model_latency_seconds.observe(perf_counter() - started)
        return []

    user_index = model.user_mapping.get(user_id)
    if user_index is None:
        recommendation_model_latency_seconds.observe(perf_counter() - started)
        return []

    user_vector = model.user_embeddings[user_index]
    scored: list[RecommendationItem] = []
    for movie_id in candidate_movie_ids:
        movie_index = model.movie_mapping.get(movie_id)
        if movie_index is None:
            continue
        movie_vector = model.movie_embeddings[movie_index]
        score = float(user_vector @ movie_vector)
        scored.append(
            RecommendationItem(
                movie_id=movie_id,
                score=score,
                reason="model_ranked",
                source=model.model_name,
            )
        )
    result = sorted(scored, key=lambda item: item.score, reverse=True)
    recommendation_model_latency_seconds.observe(perf_counter() - started)
    return result


def model_score(payload: ModelScoreRequest) -> ModelScoreResponse:
    model = model_registry.model
    if not model:
        from app.shared.errors import model_not_ready

        raise model_not_ready()
    if payload.user_id not in model.user_mapping:
        from app.shared.errors import user_not_in_model

        raise user_not_in_model()

    return ModelScoreResponse(
        model_name=model.model_name,
        model_version=model.model_version,
        scores=score_candidates(payload.user_id, payload.candidate_movie_ids),
    )
