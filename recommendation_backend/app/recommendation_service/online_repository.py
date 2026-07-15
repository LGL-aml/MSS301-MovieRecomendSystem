from sqlalchemy import and_, func, select
from sqlalchemy.orm import Session

from app.core.metrics import recommendation_feedback_event_total, recommendation_impression_total
from app.event_service.repository import create_event
from app.event_service.schemas import EventCreate, EventType
from app.recommendation_service.cache import recommendation_cache
from app.recommendation_service.online_models import (
    RecommendationFeedbackEvent,
    RecommendationImpression,
)
from app.recommendation_service.online_schemas import FeedbackCreate, FeedbackEventType, ImpressionCreate
from app.shared.schemas import RecommendationResponse

# Online shelf signals that should also train the offline graph.
_FEEDBACK_TO_OFFLINE: dict[FeedbackEventType, EventType] = {
    FeedbackEventType.CLICK: EventType.SEARCH_CLICK,
    FeedbackEventType.DISLIKE: EventType.DISLIKE,
    FeedbackEventType.LIKE: EventType.LIKE,
}


def log_impressions(db: Session, payloads: list[ImpressionCreate]) -> int:
    for payload in payloads:
        db.add(
            RecommendationImpression(
                request_id=payload.request_id,
                user_id=payload.user_id,
                movie_id=payload.movie_id,
                rank=payload.rank,
                score=payload.score,
                lightgcn_score=payload.lightgcn_score,
                graph_score=payload.graph_score,
                diversity_score=payload.diversity_score,
                model_version=payload.model_version,
                dataset_version=payload.dataset_version,
                graph_version=payload.graph_version,
                candidate_source=payload.candidate_source,
                reason_code=payload.reason_code,
            )
        )
    db.commit()
    recommendation_impression_total.inc(len(payloads))
    return len(payloads)


def log_impressions_for_response(db: Session, response: RecommendationResponse) -> int:
    trace = response.trace or {}
    request_id = str(trace.get("request_id", "unknown"))
    payloads = [
        ImpressionCreate(
            request_id=request_id,
            user_id=response.user_id,
            movie_id=item.movie_id,
            rank=index,
            score=item.score,
            graph_score=item.graph_score,
            model_version=trace.get("model_version"),
            dataset_version=trace.get("dataset_version"),
            graph_version=trace.get("graph_version"),
            candidate_source=item.source,
            reason_code=item.reason,
        )
        for index, item in enumerate(response.items, start=1)
    ]
    return log_impressions(db, payloads) if payloads else 0


def log_feedback_event(db: Session, payload: FeedbackCreate) -> tuple[int, bool]:
    existing = db.scalar(
        select(RecommendationFeedbackEvent).where(
            RecommendationFeedbackEvent.event_id == payload.event_id
        )
    )
    if existing:
        return 0, True
    db.add(
        RecommendationFeedbackEvent(
            event_id=payload.event_id,
            request_id=payload.request_id,
            user_id=payload.user_id,
            movie_id=payload.movie_id,
            event_type=payload.event_type.value,
            watch_progress=payload.watch_progress,
            position=payload.position,
            model_version=payload.model_version,
            dataset_version=payload.dataset_version,
            graph_version=payload.graph_version,
        )
    )
    db.commit()
    recommendation_cache.increment_user_event_version_sync(payload.user_id)
    recommendation_feedback_event_total.labels(event_type=payload.event_type.value).inc()
    _mirror_feedback_to_offline_events(db, payload)
    return 1, False


def _mirror_feedback_to_offline_events(db: Session, payload: FeedbackCreate) -> None:
    """Copy shelf signals into rec_events so training / blocklists stay closed-loop."""
    offline_type = _FEEDBACK_TO_OFFLINE.get(payload.event_type)
    if offline_type is None:
        return
    try:
        create_event(
            db,
            EventCreate(
                user_id=payload.user_id,
                movie_id=payload.movie_id,
                event_type=offline_type,
                session_id=f"reco-feedback:{payload.request_id}",
            ),
        )
    except Exception:
        db.rollback()


def business_kpi(db: Session, window_days: int = 7) -> dict:
    """Business funnel KPIs for PM/ops (not ML metrics)."""
    from datetime import UTC, datetime, timedelta

    since = datetime.now(UTC) - timedelta(days=window_days)

    impressions = int(
        db.scalar(
            select(func.count())
            .select_from(RecommendationImpression)
            .where(RecommendationImpression.created_at >= since)
        )
        or 0
    )
    clicks = int(
        db.scalar(
            select(func.count())
            .select_from(RecommendationFeedbackEvent)
            .where(
                and_(
                    RecommendationFeedbackEvent.created_at >= since,
                    RecommendationFeedbackEvent.event_type == FeedbackEventType.CLICK.value,
                )
            )
        )
        or 0
    )
    plays = int(
        db.scalar(
            select(func.count())
            .select_from(RecommendationFeedbackEvent)
            .where(
                and_(
                    RecommendationFeedbackEvent.created_at >= since,
                    RecommendationFeedbackEvent.event_type == FeedbackEventType.PLAY.value,
                )
            )
        )
        or 0
    )
    dislikes = int(
        db.scalar(
            select(func.count())
            .select_from(RecommendationFeedbackEvent)
            .where(
                and_(
                    RecommendationFeedbackEvent.created_at >= since,
                    RecommendationFeedbackEvent.event_type == FeedbackEventType.DISLIKE.value,
                )
            )
        )
        or 0
    )

    attributed_clicks = int(
        db.scalar(
            select(func.count(func.distinct(RecommendationFeedbackEvent.event_id))).where(
                and_(
                    RecommendationFeedbackEvent.created_at >= since,
                    RecommendationFeedbackEvent.event_type == FeedbackEventType.CLICK.value,
                    RecommendationFeedbackEvent.request_id.in_(
                        select(RecommendationImpression.request_id).where(
                            RecommendationImpression.created_at >= since
                        )
                    ),
                )
            )
        )
        or 0
    )

    return {
        "window_days": window_days,
        "impressions": impressions,
        "clicks": clicks,
        "plays": plays,
        "dislikes": dislikes,
        "ctr": round(clicks / impressions, 4) if impressions else 0.0,
        "attributed_ctr": round(attributed_clicks / impressions, 4) if impressions else 0.0,
        "play_through": round(plays / clicks, 4) if clicks else 0.0,
    }
