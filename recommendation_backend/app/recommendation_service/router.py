from datetime import UTC, datetime

from fastapi import APIRouter, Depends, Query, Request
from pydantic import BaseModel, Field
from sqlalchemy.orm import Session

from app.core.database import get_db
from app.event_service.repository import top_movies_by_weight
from app.recommendation_service.service import (
    home_recommendations,
    rerank,
    similar_recommendations,
    trending_recommendations,
)
from app.shared.schemas import RecommendationResponse

router = APIRouter(tags=["Recommendation Service"])


class RerankRequest(BaseModel):
    user_id: str = Field(min_length=1)
    candidate_movie_ids: list[str] = Field(min_length=1)
    limit: int = Field(default=20, ge=1, le=100)


class TrendingSignalItem(BaseModel):
    movie_id: str
    score: float


class TrendingSignalsResponse(BaseModel):
    window_days: int
    generated_at: datetime
    items: list[TrendingSignalItem]


@router.get("/recommendations/home", response_model=RecommendationResponse)
def get_home_recommendations(
    request: Request,
    user_id: str,
    limit: int = Query(default=20, ge=1, le=100),
    db: Session = Depends(get_db),
) -> RecommendationResponse:
    authenticated_user_id = request.headers.get("x-authenticated-user-id")
    effective_user_id = authenticated_user_id or user_id
    return home_recommendations(
        db, effective_user_id, limit, request_id=request.state.request_id
    )


@router.get("/recommendations/trending", response_model=RecommendationResponse)
def get_trending_recommendations(
    request: Request,
    limit: int = Query(default=20, ge=1, le=100),
    window_days: int = Query(default=7, ge=1, le=30),
    db: Session = Depends(get_db),
) -> RecommendationResponse:
    return trending_recommendations(
        db, limit, window_days=window_days, request_id=request.state.request_id
    )


@router.get("/recommendations/trending/signals", response_model=TrendingSignalsResponse)
def get_trending_signals(
    limit: int = Query(default=20, ge=1, le=100),
    window_days: int = Query(default=7, ge=1, le=30),
    db: Session = Depends(get_db),
) -> TrendingSignalsResponse:
    """Lightweight behavioral ranking for trusted internal home orchestration."""
    return TrendingSignalsResponse(
        window_days=window_days,
        generated_at=datetime.now(UTC),
        items=[
            TrendingSignalItem(movie_id=movie_id, score=score)
            for movie_id, score in top_movies_by_weight(
                db, limit=limit, window_days=window_days
            )
        ],
    )


@router.get("/recommendations/similar", response_model=RecommendationResponse)
def get_similar_recommendations(
    request: Request,
    movie_id: str,
    limit: int = Query(default=20, ge=1, le=100),
) -> RecommendationResponse:
    return similar_recommendations(movie_id, limit, request_id=request.state.request_id)


@router.post("/recommendations/rerank", response_model=RecommendationResponse)
def post_rerank(request: Request, payload: RerankRequest) -> RecommendationResponse:
    effective_user_id = request.headers.get("x-authenticated-user-id") or payload.user_id
    return rerank(
        effective_user_id,
        payload.candidate_movie_ids,
        payload.limit,
        request_id=request.state.request_id,
    )
