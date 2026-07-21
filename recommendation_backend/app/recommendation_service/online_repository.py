from sqlalchemy import and_, func, select
from sqlalchemy.exc import IntegrityError
from sqlalchemy.orm import Session

from app.core.metrics import (
    recommendation_delivery_event_total,
    recommendation_feedback_event_total,
    recommendation_impression_total,
    recommendation_telemetry_duplicate_total,
)
from app.event_service.repository import create_event
from app.event_service.schemas import EventCreate, EventType
from app.recommendation_service.cache import recommendation_cache
from app.recommendation_service.online_models import (
    RecommendationFeedbackEvent,
    RecommendationImpression,
)
from app.recommendation_service.online_schemas import (
    FeedbackCreate,
    FeedbackEventType,
    ImpressionCreate,
    ImpressionEventType,
)
from app.shared.schemas import RecommendationResponse

# Online shelf signals that should also train the offline graph.
_FEEDBACK_TO_OFFLINE: dict[FeedbackEventType, EventType] = {
    FeedbackEventType.CLICK: EventType.SEARCH_CLICK,
    FeedbackEventType.DISLIKE: EventType.DISLIKE,
    FeedbackEventType.LIKE: EventType.LIKE,
}


def log_impressions(db: Session, payloads: list[ImpressionCreate]) -> int:
    if not payloads:
        return 0

    resolved = [
        (
            payload,
            payload.event_id
            or (
                f"{payload.event_type.value}:{payload.request_id}:"
                f"{payload.movie_id}:{payload.rank}"
            ),
        )
        for payload in payloads
    ]
    event_ids = [event_id for _, event_id in resolved]
    existing_ids = set(
        db.scalars(
            select(RecommendationImpression.event_id).where(
                RecommendationImpression.event_id.in_(event_ids)
            )
        )
    )
    seen_ids = set(existing_ids)
    stored_by_type: dict[str, int] = {}
    duplicate_by_type: dict[str, int] = {}

    for payload, event_id in resolved:
        event_type = payload.event_type.value
        if event_id in seen_ids:
            duplicate_by_type[event_type] = duplicate_by_type.get(event_type, 0) + 1
            continue
        seen_ids.add(event_id)
        impression = RecommendationImpression(
            event_id=event_id,
            event_type=event_type,
            request_id=payload.request_id,
            slate_id=payload.slate_id or payload.request_id,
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
            experiment_id=payload.experiment_id,
            experiment_variant=payload.experiment_variant,
            surface=payload.surface,
            event_schema_version=payload.event_schema_version,
            viewport_ms=payload.viewport_ms,
            candidate_source=payload.candidate_source,
            reason_code=payload.reason_code,
        )
        try:
            with db.begin_nested():
                db.add(impression)
                db.flush()
        except IntegrityError:
            duplicate_by_type[event_type] = duplicate_by_type.get(event_type, 0) + 1
            continue
        stored_by_type[event_type] = stored_by_type.get(event_type, 0) + 1
    db.commit()
    for event_type, count in stored_by_type.items():
        recommendation_delivery_event_total.labels(event_type=event_type).inc(count)
    exposed = stored_by_type.get(ImpressionEventType.EXPOSED.value, 0)
    if exposed:
        recommendation_impression_total.inc(exposed)
    for event_type, count in duplicate_by_type.items():
        recommendation_telemetry_duplicate_total.labels(event_type=event_type).inc(count)
    return sum(stored_by_type.values())


def log_impressions_for_response(db: Session, response: RecommendationResponse) -> int:
    trace = response.trace or {}
    request_id = str(trace.get("request_id", "unknown"))
    payloads = [
        ImpressionCreate(
            event_id=f"served:{request_id}:{item.movie_id}:{index}",
            event_type=ImpressionEventType.SERVED,
            request_id=request_id,
            slate_id=request_id,
            user_id=response.user_id,
            movie_id=item.movie_id,
            rank=index,
            score=item.score,
            graph_score=item.graph_score,
            model_version=trace.get("model_version"),
            dataset_version=trace.get("dataset_version"),
            graph_version=trace.get("graph_version"),
            experiment_id=trace.get("experiment_id"),
            experiment_variant=trace.get("experiment_variant"),
            surface=str(trace.get("route_type") or "home"),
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
        recommendation_telemetry_duplicate_total.labels(
            event_type=f"feedback:{payload.event_type.value}"
        ).inc()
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
    try:
        db.commit()
    except IntegrityError:
        db.rollback()
        existing = db.scalar(
            select(RecommendationFeedbackEvent).where(
                RecommendationFeedbackEvent.event_id == payload.event_id
            )
        )
        if existing:
            recommendation_telemetry_duplicate_total.labels(
                event_type=f"feedback:{payload.event_type.value}"
            ).inc()
            return 0, True
        raise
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


def get_fatigued_movie_ids(
    db: Session,
    user_id: str,
    *,
    threshold: int,
    window_days: int,
) -> set[str]:
    """Movies shown to this user at least `threshold` times in the window
    without any positive engagement — hide them to avoid shelf fatigue."""
    if threshold <= 0 or db is None:
        return set()
    from datetime import UTC, datetime, timedelta

    try:
        since = datetime.now(UTC) - timedelta(days=window_days)
        shown = set(
            db.scalars(
                select(RecommendationImpression.movie_id)
                .where(
                    RecommendationImpression.user_id == user_id,
                    RecommendationImpression.created_at >= since,
                    RecommendationImpression.event_type
                    == ImpressionEventType.EXPOSED.value,
                )
                .group_by(RecommendationImpression.movie_id)
                .having(func.count() >= threshold)
            )
        )
        if not shown:
            return set()
        engaged = set(
            db.scalars(
                select(RecommendationFeedbackEvent.movie_id).where(
                    RecommendationFeedbackEvent.user_id == user_id,
                    RecommendationFeedbackEvent.created_at >= since,
                    RecommendationFeedbackEvent.event_type.in_(
                        (
                            FeedbackEventType.CLICK.value,
                            FeedbackEventType.PLAY.value,
                            FeedbackEventType.LIKE.value,
                            FeedbackEventType.FAVORITE.value,
                        )
                    ),
                )
            )
        )
        return shown - engaged
    except Exception:
        try:
            db.rollback()
        except Exception:
            pass
        return set()


def business_kpi(db: Session, window_days: int = 7) -> dict:
    """Business funnel KPIs for PM/ops (not ML metrics)."""
    from datetime import UTC, datetime, timedelta

    since = datetime.now(UTC) - timedelta(days=window_days)

    served = int(
        db.scalar(
            select(func.count())
            .select_from(RecommendationImpression)
            .where(
                RecommendationImpression.created_at >= since,
                RecommendationImpression.event_type == ImpressionEventType.SERVED.value,
            )
        )
        or 0
    )
    impressions = int(
        db.scalar(
            select(func.count())
            .select_from(RecommendationImpression)
            .where(
                RecommendationImpression.created_at >= since,
                RecommendationImpression.event_type == ImpressionEventType.EXPOSED.value,
            )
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
                            RecommendationImpression.created_at >= since,
                            RecommendationImpression.event_type
                            == ImpressionEventType.EXPOSED.value,
                        )
                    ),
                )
            )
        )
        or 0
    )

    return {
        "window_days": window_days,
        "served": served,
        "exposed": impressions,
        "impressions": impressions,
        "exposure_delivery_rate": round(impressions / served, 4) if served else 0.0,
        "clicks": clicks,
        "plays": plays,
        "dislikes": dislikes,
        "ctr": round(clicks / impressions, 4) if impressions else 0.0,
        "attributed_ctr": round(attributed_clicks / impressions, 4) if impressions else 0.0,
        "play_through": round(plays / clicks, 4) if clicks else 0.0,
        "unique_movies_shown": _unique_movies_shown(db, since),
        "online_coverage": _online_coverage(db, since),
        "by_model_version": _kpi_by_model_version(db, since),
        "by_variant": _kpi_by_variant(db, since),
        "ctr_by_position": _ctr_by_position(db, since),
    }


def _attributed_click_counts(db: Session, since, group_column):
    """Clicks joined back to their impression row (request_id + movie_id),
    grouped by an impression column. The join is 1:1 because a movie appears
    at most once per recommendation response."""
    rows = db.execute(
        select(group_column, func.count())
        .select_from(RecommendationFeedbackEvent)
        .join(
            RecommendationImpression,
            and_(
                RecommendationImpression.request_id == RecommendationFeedbackEvent.request_id,
                RecommendationImpression.movie_id == RecommendationFeedbackEvent.movie_id,
            ),
        )
        .where(
            RecommendationFeedbackEvent.created_at >= since,
            RecommendationFeedbackEvent.event_type == FeedbackEventType.CLICK.value,
            RecommendationImpression.event_type == ImpressionEventType.EXPOSED.value,
        )
        .group_by(group_column)
    ).all()
    return {key: int(count) for key, count in rows}


def _kpi_by_model_version(db: Session, since) -> dict:
    impression_rows = db.execute(
        select(RecommendationImpression.model_version, func.count())
        .where(
            RecommendationImpression.created_at >= since,
            RecommendationImpression.event_type == ImpressionEventType.EXPOSED.value,
        )
        .group_by(RecommendationImpression.model_version)
    ).all()
    clicks = _attributed_click_counts(db, since, RecommendationImpression.model_version)
    result = {}
    for model_version, impression_count in impression_rows:
        key = model_version or "unknown"
        click_count = clicks.get(model_version, 0)
        result[key] = {
            "impressions": int(impression_count),
            "clicks": click_count,
            "ctr": round(click_count / impression_count, 4) if impression_count else 0.0,
        }
    return result


def _kpi_by_variant(db: Session, since) -> dict:
    impression_rows = db.execute(
        select(RecommendationImpression.experiment_variant, func.count())
        .where(
            RecommendationImpression.created_at >= since,
            RecommendationImpression.event_type == ImpressionEventType.EXPOSED.value,
        )
        .group_by(RecommendationImpression.experiment_variant)
    ).all()
    clicks = _attributed_click_counts(db, since, RecommendationImpression.experiment_variant)
    result = {}
    for variant, impression_count in impression_rows:
        key = variant or "unassigned"
        click_count = clicks.get(variant, 0)
        result[key] = {
            "impressions": int(impression_count),
            "clicks": click_count,
            "ctr": round(click_count / impression_count, 4) if impression_count else 0.0,
        }
    return result


def _ctr_by_position(db: Session, since, max_rank: int = 20) -> dict:
    impression_rows = db.execute(
        select(RecommendationImpression.rank, func.count())
        .where(
            RecommendationImpression.created_at >= since,
            RecommendationImpression.event_type == ImpressionEventType.EXPOSED.value,
            RecommendationImpression.rank <= max_rank,
        )
        .group_by(RecommendationImpression.rank)
    ).all()
    clicks = _attributed_click_counts(db, since, RecommendationImpression.rank)
    result = {}
    for rank, impression_count in sorted(impression_rows):
        click_count = clicks.get(rank, 0)
        result[str(rank)] = {
            "impressions": int(impression_count),
            "clicks": click_count,
            "ctr": round(click_count / impression_count, 4) if impression_count else 0.0,
        }
    return result


def _unique_movies_shown(db: Session, since) -> int:
    return int(
        db.scalar(
            select(func.count(func.distinct(RecommendationImpression.movie_id))).where(
                RecommendationImpression.created_at >= since,
                RecommendationImpression.event_type == ImpressionEventType.EXPOSED.value,
            )
        )
        or 0
    )


def _online_coverage(db: Session, since) -> float | None:
    """Share of the model catalog actually shown to users in the window.
    Low coverage = the system keeps recommending the same few titles."""
    from app.model_serving_service.model_registry import model_registry

    model = model_registry.model
    if not model or not model.movie_mapping:
        return None
    return round(_unique_movies_shown(db, since) / len(model.movie_mapping), 4)


# Maps impression reason_code → cold-start ladder bucket for ops dashboards.
_REASON_TO_LADDER: dict[str, str] = {
    "trending_fallback": "cold_start",
    "content_based_history": "low_history",
    "model_ranked": "model",
    "content_based_fallback": "model_unavailable",
    "exploration": "exploration",
    "trending": "trending",
    "similar_movie_metadata": "similar_metadata",
    "similar_movie_embedding": "similar_embedding",
}


def path_mix(db: Session, window_days: int = 7) -> dict:
    """Impression mix by reason_code / candidate_source / cold-start ladder."""
    from datetime import UTC, datetime, timedelta

    since = datetime.now(UTC) - timedelta(days=window_days)
    total = int(
        db.scalar(
            select(func.count())
            .select_from(RecommendationImpression)
            .where(
                RecommendationImpression.created_at >= since,
                RecommendationImpression.event_type == ImpressionEventType.EXPOSED.value,
            )
        )
        or 0
    )

    by_reason = _count_share(
        db.execute(
            select(RecommendationImpression.reason_code, func.count())
            .where(
                RecommendationImpression.created_at >= since,
                RecommendationImpression.event_type == ImpressionEventType.EXPOSED.value,
            )
            .group_by(RecommendationImpression.reason_code)
        ).all(),
        total,
    )
    by_source = _count_share(
        db.execute(
            select(RecommendationImpression.candidate_source, func.count())
            .where(
                RecommendationImpression.created_at >= since,
                RecommendationImpression.event_type == ImpressionEventType.EXPOSED.value,
            )
            .group_by(RecommendationImpression.candidate_source)
        ).all(),
        total,
    )

    ladder_raw: dict[str, int] = {}
    for reason, count in (
        db.execute(
            select(RecommendationImpression.reason_code, func.count())
            .where(
                RecommendationImpression.created_at >= since,
                RecommendationImpression.event_type == ImpressionEventType.EXPOSED.value,
            )
            .group_by(RecommendationImpression.reason_code)
        ).all()
    ):
        bucket = _REASON_TO_LADDER.get(reason or "", "other")
        ladder_raw[bucket] = ladder_raw.get(bucket, 0) + int(count)
    by_ladder = {
        key: {
            "count": count,
            "share": round(count / total, 4) if total else 0.0,
        }
        for key, count in sorted(ladder_raw.items(), key=lambda item: item[1], reverse=True)
    }

    return {
        "window_days": window_days,
        "total_impressions": total,
        "by_reason": by_reason,
        "by_source": by_source,
        "by_ladder": by_ladder,
    }


def _count_share(rows, total: int) -> dict:
    result = {}
    for key, count in rows:
        label = key or "unknown"
        result[label] = {
            "count": int(count),
            "share": round(int(count) / total, 4) if total else 0.0,
        }
    return result


def ops_overview(db: Session, window_days: int = 7) -> dict:
    """Single payload for admin Recsys overview page."""
    from app.core.config import get_settings
    from app.model_serving_service.model_registry import model_registry
    from app.recommendation_service.ops_analytics import (
        catalog_engagement_summary,
        demo_data_summary,
        experiment_analysis,
        telemetry_health,
    )

    settings = get_settings()
    model_status = model_registry.status()
    ready_status = "ready" if model_status.get("ready") else "degraded"

    return {
        "ready_status": ready_status,
        "model": model_status,
        "config": {
            "recommendation_min_model_events": settings.recommendation_min_model_events,
            "reco_experiment_enabled": settings.reco_experiment_enabled,
            "reco_experiment_name": settings.reco_experiment_name,
            "reco_experiment_variants": settings.reco_experiment_variants,
            "reco_exploration_epsilon": settings.reco_exploration_epsilon,
            "reco_fatigue_impressions_threshold": settings.reco_fatigue_impressions_threshold,
            "reco_fatigue_window_days": settings.reco_fatigue_window_days,
            "promotion_min_interactions": settings.promotion_min_interactions,
            "promotion_min_users": settings.promotion_min_users,
            "promotion_min_movies": settings.promotion_min_movies,
            "promotion_reject_synthetic_users": settings.promotion_reject_synthetic_users,
            "reco_experiment_min_exposures_per_variant": (
                settings.reco_experiment_min_exposures_per_variant
            ),
            "reco_experiment_ctr_guardrail_relative_drop": (
                settings.reco_experiment_ctr_guardrail_relative_drop
            ),
            "reco_experiment_dislike_guardrail_absolute_increase": (
                settings.reco_experiment_dislike_guardrail_absolute_increase
            ),
        },
        "kpi": business_kpi(db, window_days=window_days),
        "path_mix": path_mix(db, window_days=window_days),
        "experiment": experiment_analysis(db, window_days=window_days),
        "telemetry_health": telemetry_health(db, window_days=window_days),
        "catalog_engagement": catalog_engagement_summary(db, window_days=window_days),
        "demo_data": demo_data_summary(db, window_days=window_days),
    }
