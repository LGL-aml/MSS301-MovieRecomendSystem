from sqlalchemy import select
from sqlalchemy.orm import Session

from app.core.metrics import recommendation_feedback_event_total, recommendation_impression_total
from app.recommendation_service.cache import recommendation_cache
from app.recommendation_service.online_models import (
    RecommendationFeedbackEvent,
    RecommendationImpression,
)
from app.recommendation_service.online_schemas import FeedbackCreate, ImpressionCreate
from app.shared.schemas import RecommendationResponse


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
    return 1, False
