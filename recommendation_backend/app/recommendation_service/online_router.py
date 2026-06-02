from fastapi import APIRouter, Depends
from sqlalchemy.orm import Session

from app.core.database import get_db
from app.recommendation_service.online_repository import log_feedback_event, log_impressions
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
