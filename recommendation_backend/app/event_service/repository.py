from datetime import UTC, datetime, timedelta

from sqlalchemy import Select, func, select
from sqlalchemy.orm import Session

from app.event_service.models import RecommendationEvent
from app.event_service.schemas import EventCreate, MovieStats
from app.event_service.service import calculate_event_weight
from app.recommendation_service.cache import recommendation_cache


def create_event(db: Session, payload: EventCreate) -> RecommendationEvent:
    event = RecommendationEvent(
        user_id=payload.user_id,
        movie_id=payload.movie_id,
        event_type=payload.event_type.value,
        event_weight=calculate_event_weight(payload),
        timestamp=payload.timestamp,
        progress=payload.progress,
        watch_duration_seconds=payload.watch_duration_seconds,
        session_id=payload.session_id,
        rating=payload.rating,
    )
    db.add(event)
    db.commit()
    db.refresh(event)
    recommendation_cache.increment_user_event_version_sync(payload.user_id)
    return event


def get_user_history(db: Session, user_id: str, limit: int = 100) -> list[RecommendationEvent]:
    stmt = (
        select(RecommendationEvent)
        .where(RecommendationEvent.user_id == user_id)
        .order_by(RecommendationEvent.timestamp.desc())
        .limit(limit)
    )
    return list(db.scalars(stmt))


def get_seen_movie_ids(db: Session, user_id: str) -> set[str]:
    stmt = select(RecommendationEvent.movie_id).where(
        RecommendationEvent.user_id == user_id,
        RecommendationEvent.event_weight > 0,
    )
    return set(db.scalars(stmt))


def get_blocked_movie_ids(db: Session, user_id: str) -> set[str]:
    """Movies the user should not see again (dislike / low rating / unfavorite)."""
    stmt = select(RecommendationEvent.movie_id).where(
        RecommendationEvent.user_id == user_id,
        (
            (RecommendationEvent.event_type.in_(("dislike", "unfavorite")))
            | (RecommendationEvent.event_weight < 0)
        ),
    )
    return set(db.scalars(stmt))


def count_positive_events(db: Session, user_id: str) -> int:
    stmt = select(func.count()).select_from(RecommendationEvent).where(
        RecommendationEvent.user_id == user_id,
        RecommendationEvent.event_weight > 0,
    )
    return int(db.scalar(stmt) or 0)


def top_movies_by_weight(
    db: Session,
    limit: int = 20,
    window_days: int = 7,
    half_life_days: float = 3.0,
) -> list[tuple[str, float]]:
    now = datetime.now(UTC)
    cutoff = now - timedelta(days=window_days)
    rows = list(
        db.execute(
            select(RecommendationEvent).where(RecommendationEvent.timestamp >= cutoff)
        ).scalars()
    )

    latest_ratings: dict[tuple[str, str], RecommendationEvent] = {}
    events: list[RecommendationEvent] = []
    for event in rows:
        if event.event_type in {"rating", "rating_removed"}:
            key = (event.user_id, event.movie_id)
            previous = latest_ratings.get(key)
            if previous is None or event.timestamp > previous.timestamp:
                latest_ratings[key] = event
        else:
            events.append(event)
    events.extend(
        event for event in latest_ratings.values() if event.event_type == "rating"
    )

    scores: dict[str, float] = {}
    for event in events:
        timestamp = event.timestamp
        if timestamp.tzinfo is None:
            timestamp = timestamp.replace(tzinfo=UTC)
        age_days = max(0.0, (now - timestamp).total_seconds() / 86_400)
        decay = 0.5 ** (age_days / half_life_days)
        scores[event.movie_id] = scores.get(event.movie_id, 0.0) + event.event_weight * decay

    return [
        (movie_id, score)
        for movie_id, score in sorted(scores.items(), key=lambda item: item[1], reverse=True)
        if score > 0
    ][:limit]


def movie_stats(db: Session, movie_id: str) -> MovieStats:
    total_stmt = _stats_base(movie_id)
    row = db.execute(total_stmt).one()
    return MovieStats(
        movie_id=movie_id,
        total_events=int(row.total_events or 0),
        positive_events=int(row.positive_events or 0),
        negative_events=int(row.negative_events or 0),
        total_weight=float(row.total_weight or 0.0),
    )


def _stats_base(movie_id: str) -> Select:
    return select(
        func.count().label("total_events"),
        func.count().filter(RecommendationEvent.event_weight > 0).label("positive_events"),
        func.count().filter(RecommendationEvent.event_weight < 0).label("negative_events"),
        func.coalesce(func.sum(RecommendationEvent.event_weight), 0.0).label("total_weight"),
    ).where(RecommendationEvent.movie_id == movie_id)
