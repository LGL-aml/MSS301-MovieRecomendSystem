from typing import Literal

from fastapi import APIRouter, Depends, HTTPException, Query, Request
from sqlalchemy.orm import Session

from app.core.database import get_db
from app.core.metrics import recommendation_telemetry_drop_total
from app.event_service.repository import get_user_history
from app.event_service.service import build_user_profile
from app.model_serving_service.model_registry import model_registry
from app.recommendation_service.online_repository import (
    business_kpi,
    log_feedback_event,
    log_impressions,
    ops_overview,
    path_mix,
)
from app.recommendation_service.online_schemas import (
    FeedbackCreate,
    ImpressionBatchCreate,
    OnlineEventAck,
)
from app.recommendation_service.ops_analytics import (
    experiment_analysis,
    signal_summary,
    telemetry_health,
)
from app.recommendation_service.service import home_recommendations, similar_recommendations

router = APIRouter(tags=["Online Recommendation Feedback"])


@router.post("/recommendations/impressions", response_model=OnlineEventAck, status_code=201)
def post_impressions(
    request: Request,
    payload: ImpressionBatchCreate,
    db: Session = Depends(get_db),
) -> OnlineEventAck:
    authenticated_user_id = request.headers.get("x-authenticated-user-id")
    if authenticated_user_id:
        payload = payload.model_copy(update={
            "impressions": [
                impression.model_copy(update={"user_id": authenticated_user_id})
                for impression in payload.impressions
            ]
        })
    try:
        stored = log_impressions(db, payload.impressions)
    except Exception:
        recommendation_telemetry_drop_total.labels(event_type="impression").inc(
            len(payload.impressions)
        )
        raise
    return OnlineEventAck(stored=stored, duplicate=stored < len(payload.impressions))


@router.post("/recommendations/feedback", response_model=OnlineEventAck, status_code=201)
def post_feedback(
    request: Request,
    payload: FeedbackCreate,
    db: Session = Depends(get_db),
) -> OnlineEventAck:
    authenticated_user_id = request.headers.get("x-authenticated-user-id")
    if authenticated_user_id:
        payload = payload.model_copy(update={"user_id": authenticated_user_id})
    try:
        stored, duplicate = log_feedback_event(db, payload)
    except Exception:
        recommendation_telemetry_drop_total.labels(event_type="feedback").inc()
        raise
    return OnlineEventAck(stored=stored, duplicate=duplicate)


@router.get("/recommendations/ops/kpi")
def get_business_kpi(
    window_days: int = Query(default=7, ge=1, le=90),
    db: Session = Depends(get_db),
) -> dict:
    """Business funnel: impressions → clicks → plays (ops dashboard)."""
    return business_kpi(db, window_days=window_days)


@router.get("/recommendations/ops/path-mix")
def get_path_mix(
    window_days: int = Query(default=7, ge=1, le=90),
    db: Session = Depends(get_db),
) -> dict:
    """Impression mix by reason / source / cold-start ladder."""
    return path_mix(db, window_days=window_days)


@router.get("/recommendations/ops/overview")
def get_ops_overview(
    window_days: int = Query(default=7, ge=1, le=90),
    db: Session = Depends(get_db),
) -> dict:
    """Admin overview: model + config + KPI + path-mix."""
    return ops_overview(db, window_days=window_days)


@router.get("/recommendations/ops/signals")
def get_signal_summary(
    window_days: int = Query(default=7, ge=1, le=90),
    scope: Literal["platform", "movie", "user"] = "platform",
    entity_id: str | None = Query(default=None, min_length=1, max_length=255),
    db: Session = Depends(get_db),
) -> dict:
    """Signals and model-weight contribution for the platform, one movie or one user."""
    if scope != "platform" and not entity_id:
        raise HTTPException(status_code=422, detail="entity_id is required for this scope")
    return signal_summary(
        db,
        window_days=window_days,
        scope=scope,
        entity_id=entity_id,
    )


@router.get("/recommendations/ops/experiment")
def get_experiment_analysis(
    window_days: int = Query(default=7, ge=1, le=90),
    db: Session = Depends(get_db),
) -> dict:
    """A/B confidence, lift and guardrail decision support."""
    return experiment_analysis(db, window_days=window_days)


@router.get("/recommendations/ops/telemetry-health")
def get_telemetry_health(
    window_days: int = Query(default=7, ge=1, le=90),
    db: Session = Depends(get_db),
) -> dict:
    """Exposure integrity, freshness and training-data readiness."""
    return telemetry_health(db, window_days=window_days)


@router.get("/recommendations/ops/debug/home")
def debug_home_recommendations(
    request: Request,
    user_id: str = Query(min_length=1),
    limit: int = Query(default=10, ge=1, le=50),
    db: Session = Depends(get_db),
) -> dict:
    """One-shot admin debugger: user profile + home shelf with full trace."""
    history = get_user_history(db, user_id, limit=100)
    profile = build_user_profile(user_id, history)
    recommendation = home_recommendations(
        db,
        user_id,
        limit,
        request_id=getattr(request.state, "request_id", None),
    )
    return {
        "profile": profile.model_dump(),
        "recommendation": recommendation.model_dump(),
        "model_in_mapping": bool(
            model_registry.model and user_id in model_registry.model.user_mapping
        ),
    }


@router.get("/recommendations/ops/debug/similar")
def debug_similar_recommendations(
    request: Request,
    movie_id: str = Query(min_length=1),
    limit: int = Query(default=10, ge=1, le=50),
) -> dict:
    """One-shot admin debugger: similar shelf with full trace."""
    recommendation = similar_recommendations(
        movie_id,
        limit,
        request_id=getattr(request.state, "request_id", None),
    )
    return {"movie_id": movie_id, "recommendation": recommendation.model_dump()}
