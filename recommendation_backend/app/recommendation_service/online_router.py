from fastapi import APIRouter, Depends, Query
from sqlalchemy.orm import Session

from app.core.database import get_db
from app.recommendation_service.online_repository import (
    business_kpi,
    log_feedback_event,
    log_impressions,
)
from app.recommendation_service.online_schemas import (
    FeedbackCreate,
    ImpressionBatchCreate,
    OnlineEventAck,
)

router = APIRouter(tags=["Online Recommendation Feedback"])


@router.post("/recommendations/impressions", response_model=OnlineEventAck, status_code=201)
def post_impressions(
    payload: ImpressionBatchCreate,
    db: Session = Depends(get_db),
) -> OnlineEventAck:
    stored = log_impressions(db, payload.impressions)
    return OnlineEventAck(stored=stored)


@router.post("/recommendations/feedback", response_model=OnlineEventAck, status_code=201)
def post_feedback(payload: FeedbackCreate, db: Session = Depends(get_db)) -> OnlineEventAck:
    stored, duplicate = log_feedback_event(db, payload)
    return OnlineEventAck(stored=stored, duplicate=duplicate)


@router.get("/recommendations/ops/kpi")
def get_business_kpi(
    window_days: int = Query(default=7, ge=1, le=90),
    db: Session = Depends(get_db),
) -> dict:
    """Business funnel: impressions → clicks → plays (ops dashboard)."""
    return business_kpi(db, window_days=window_days)
