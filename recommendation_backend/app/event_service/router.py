from fastapi import APIRouter, Depends, Query
from sqlalchemy.orm import Session

from app.core.database import get_db
from app.event_service.repository import create_event, get_user_history, movie_stats
from app.event_service.schemas import EventCreate, EventRead, MovieStats, UserInteractionProfile
from app.event_service.service import build_user_profile

router = APIRouter(tags=["Event Service"])


@router.post("/events", response_model=EventRead, status_code=201)
def post_event(payload: EventCreate, db: Session = Depends(get_db)) -> EventRead:
    return create_event(db, payload)


@router.get("/events/users/{user_id}/history", response_model=list[EventRead])
def user_history(
    user_id: str,
    limit: int = Query(default=100, ge=1, le=500),
    db: Session = Depends(get_db),
) -> list[EventRead]:
    return get_user_history(db, user_id, limit)


@router.get("/events/users/{user_id}/profile", response_model=UserInteractionProfile)
def user_profile(
    user_id: str,
    limit: int = Query(default=100, ge=1, le=500),
    db: Session = Depends(get_db),
) -> UserInteractionProfile:
    history = get_user_history(db, user_id, limit)
    return build_user_profile(user_id, history)


@router.get("/events/movies/{movie_id}/stats", response_model=MovieStats)
def get_movie_stats(movie_id: str, db: Session = Depends(get_db)) -> MovieStats:
    return movie_stats(db, movie_id)
