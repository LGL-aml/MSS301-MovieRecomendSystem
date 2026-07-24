import math
from datetime import UTC, datetime, timedelta

from sqlalchemy import and_, func, select
from sqlalchemy.orm import Session

from app.core.config import get_settings
from app.event_service.models import RecommendationEvent
from app.recommendation_service.experiments import parse_variants
from app.recommendation_service.online_models import (
    RecommendationFeedbackEvent,
    RecommendationImpression,
)
from app.recommendation_service.online_schemas import (
    FeedbackEventType,
    ImpressionEventType,
)


def experiment_analysis(db: Session, window_days: int = 7) -> dict:
    """Decision support for the active A/B experiment.

    CTR intervals use Wilson score bounds and treatment comparisons use a
    two-proportion z-test. The result is advisory; operators still promote or
    stop an experiment explicitly.
    """
    settings = get_settings()
    since = datetime.now(UTC) - timedelta(days=window_days)
    configured_variants = parse_variants(settings.reco_experiment_variants)
    control_variant = configured_variants[0][0] if configured_variants else "control"
    experiment_id = settings.reco_experiment_name

    exposure_rows = db.execute(
        select(RecommendationImpression.experiment_variant, func.count())
        .where(
            RecommendationImpression.created_at >= since,
            RecommendationImpression.event_type == ImpressionEventType.EXPOSED.value,
            RecommendationImpression.experiment_id == experiment_id,
        )
        .group_by(RecommendationImpression.experiment_variant)
    ).all()
    exposures = {variant or "unassigned": int(count) for variant, count in exposure_rows}
    feedback = _feedback_by_variant(db, since, experiment_id)

    variant_names = list(dict.fromkeys([name for name, _ in configured_variants] + list(exposures)))
    variants: dict[str, dict] = {}
    for variant in variant_names:
        exposed = exposures.get(variant, 0)
        counts = feedback.get(variant, {})
        clicks = counts.get(FeedbackEventType.CLICK.value, 0)
        plays = counts.get(FeedbackEventType.PLAY.value, 0)
        dislikes = counts.get(FeedbackEventType.DISLIKE.value, 0)
        variants[variant] = {
            "exposed": exposed,
            "clicks": clicks,
            "plays": plays,
            "dislikes": dislikes,
            "ctr": round(clicks / exposed, 6) if exposed else 0.0,
            "ctr_ci_95": _wilson_interval(clicks, exposed),
            "play_rate": round(plays / exposed, 6) if exposed else 0.0,
            "dislike_rate": round(dislikes / exposed, 6) if exposed else 0.0,
            "sample_ready": exposed >= settings.reco_experiment_min_exposures_per_variant,
        }

    control = variants.get(control_variant, _empty_variant())
    comparisons = {}
    for variant, row in variants.items():
        if variant == control_variant:
            continue
        comparisons[variant] = _compare_variant(variant, row, control, settings)

    decision = _overall_experiment_decision(comparisons, variants, control_variant)
    return {
        "window_days": window_days,
        "experiment_id": experiment_id,
        "enabled": settings.reco_experiment_enabled,
        "control_variant": control_variant,
        "minimum_exposures_per_variant": settings.reco_experiment_min_exposures_per_variant,
        "decision": decision,
        "variants": variants,
        "comparisons": comparisons,
    }


def telemetry_health(db: Session, window_days: int = 7) -> dict:
    settings = get_settings()
    now = datetime.now(UTC)
    since = now - timedelta(days=window_days)
    served = _impression_count(db, since, ImpressionEventType.SERVED.value)
    exposed = _impression_count(db, since, ImpressionEventType.EXPOSED.value)
    delivery_rate = exposed / served if served else 0.0

    feedback_total = int(
        db.scalar(
            select(func.count())
            .select_from(RecommendationFeedbackEvent)
            .where(RecommendationFeedbackEvent.created_at >= since)
        )
        or 0
    )
    matching_exposure = (
        select(RecommendationImpression.id)
        .where(
            RecommendationImpression.request_id
            == RecommendationFeedbackEvent.request_id,
            RecommendationImpression.movie_id == RecommendationFeedbackEvent.movie_id,
            RecommendationImpression.event_type == ImpressionEventType.EXPOSED.value,
        )
        .exists()
    )
    orphan_feedback = int(
        db.scalar(
            select(func.count())
            .select_from(RecommendationFeedbackEvent)
            .where(
                RecommendationFeedbackEvent.created_at >= since,
                ~matching_exposure,
            )
        )
        or 0
    )
    orphan_rate = orphan_feedback / feedback_total if feedback_total else 0.0

    complete_lineage = int(
        db.scalar(
            select(func.count())
            .select_from(RecommendationImpression)
            .where(
                RecommendationImpression.created_at >= since,
                RecommendationImpression.event_type == ImpressionEventType.EXPOSED.value,
                RecommendationImpression.event_id.is_not(None),
                RecommendationImpression.slate_id.is_not(None),
                RecommendationImpression.surface.is_not(None),
                RecommendationImpression.event_schema_version == "v2",
            )
        )
        or 0
    )
    lineage_rate = complete_lineage / exposed if exposed else 0.0
    latest_exposure = db.scalar(
        select(func.max(RecommendationImpression.created_at)).where(
            RecommendationImpression.event_type == ImpressionEventType.EXPOSED.value
        )
    )

    training = _training_data_health(db, since)
    freshness_minutes = _age_minutes(latest_exposure, now)
    checks = {
        "exposure_delivery": {
            "status": _minimum_status(
                delivery_rate,
                settings.telemetry_delivery_warning_rate,
                has_data=served > 0,
            ),
            "value": round(delivery_rate, 6),
            "minimum": settings.telemetry_delivery_warning_rate,
            "served": served,
            "exposed": exposed,
        },
        "orphan_feedback": {
            "status": (
                "warning"
                if orphan_rate > settings.telemetry_orphan_feedback_warning_rate
                else "healthy"
            ),
            "value": round(orphan_rate, 6),
            "maximum": settings.telemetry_orphan_feedback_warning_rate,
            "orphan_events": orphan_feedback,
            "feedback_events": feedback_total,
        },
        "lineage_completeness": {
            "status": _minimum_status(lineage_rate, 0.99, has_data=exposed > 0),
            "value": round(lineage_rate, 6),
            "minimum": 0.99,
        },
        "exposure_freshness": {
            "status": _freshness_status(freshness_minutes, settings.telemetry_stale_minutes),
            "age_minutes": round(freshness_minutes, 1) if freshness_minutes is not None else None,
            "maximum_minutes": settings.telemetry_stale_minutes,
            "latest_at": latest_exposure.isoformat() if latest_exposure else None,
        },
        "training_readiness": training,
    }
    statuses = [check["status"] for check in checks.values()]
    overall = (
        "critical"
        if "critical" in statuses
        else "warning"
        if "warning" in statuses
        else "healthy"
    )
    return {"window_days": window_days, "status": overall, "checks": checks}


def demo_data_summary(db: Session, window_days: int = 7) -> dict:
    """Identify reversible synthetic demo rows without mixing them into promotion safety."""
    since = datetime.now(UTC) - timedelta(days=window_days)
    impressions = int(
        db.scalar(
            select(func.count())
            .select_from(RecommendationImpression)
            .where(
                RecommendationImpression.created_at >= since,
                RecommendationImpression.event_id.like("demo:%"),
            )
        )
        or 0
    )
    feedback = int(
        db.scalar(
            select(func.count())
            .select_from(RecommendationFeedbackEvent)
            .where(
                RecommendationFeedbackEvent.created_at >= since,
                RecommendationFeedbackEvent.event_id.like("demo:%"),
            )
        )
        or 0
    )
    interactions = int(
        db.scalar(
            select(func.count())
            .select_from(RecommendationEvent)
            .where(
                RecommendationEvent.timestamp >= since,
                RecommendationEvent.user_id.like("demo-user-%"),
            )
        )
        or 0
    )
    users = int(
        db.scalar(
            select(func.count(func.distinct(RecommendationEvent.user_id))).where(
                RecommendationEvent.timestamp >= since,
                RecommendationEvent.user_id.like("demo-user-%"),
            )
        )
        or 0
    )
    return {
        "active": any((impressions, feedback, interactions)),
        "impressions": impressions,
        "feedback": feedback,
        "interactions": interactions,
        "users": users,
        "namespace": "demo:* / demo-user-*",
        "production_eligible": False,
    }


def catalog_engagement_summary(db: Session, window_days: int = 7) -> dict:
    """Site-wide catalog interactions, intentionally separate from attributed Recsys KPIs."""
    since = datetime.now(UTC) - timedelta(days=window_days)
    rows = db.execute(
        select(RecommendationEvent.event_type, func.count())
        .where(RecommendationEvent.timestamp >= since)
        .group_by(RecommendationEvent.event_type)
    ).all()
    by_event_type = {str(event_type): int(count) for event_type, count in rows}
    return {
        "window_days": window_days,
        "total": sum(by_event_type.values()),
        "detail_views": by_event_type.get("view_detail", 0),
        "plays": by_event_type.get("play", 0),
        "favorites": by_event_type.get("favorite", 0),
        "search_clicks": by_event_type.get("search_click", 0),
        "by_event_type": by_event_type,
    }


def signal_summary(
    db: Session,
    *,
    window_days: int = 7,
    scope: str = "platform",
    entity_id: str | None = None,
) -> dict:
    """Interaction signals and their model contribution for one observable scope."""
    from app.event_service.schemas import EventType
    from app.event_service.service import BASE_WEIGHTS, EVENT_WEIGHT_RULES

    since = datetime.now(UTC) - timedelta(days=window_days)
    filters = [RecommendationEvent.timestamp >= since]
    feedback_filters = [RecommendationFeedbackEvent.created_at >= since]
    if scope == "movie":
        filters.append(RecommendationEvent.movie_id == entity_id)
        feedback_filters.append(RecommendationFeedbackEvent.movie_id == entity_id)
    elif scope == "user":
        filters.append(RecommendationEvent.user_id == entity_id)
        feedback_filters.append(RecommendationFeedbackEvent.user_id == entity_id)

    rows = db.execute(
        select(
            RecommendationEvent.event_type,
            func.count(),
            func.coalesce(func.sum(RecommendationEvent.event_weight), 0.0),
            func.coalesce(func.avg(RecommendationEvent.event_weight), 0.0),
        )
        .where(*filters)
        .group_by(RecommendationEvent.event_type)
    ).all()
    aggregates = {
        str(event_type): {
            "count": int(count),
            "total_weight": round(float(total_weight), 2),
            "average_weight": round(float(average_weight), 2),
        }
        for event_type, count, total_weight, average_weight in rows
    }
    attributed_rows = db.execute(
        select(RecommendationFeedbackEvent.event_type, func.count())
        .where(*feedback_filters)
        .group_by(RecommendationFeedbackEvent.event_type)
    ).all()
    attributed_aliases = {"click": "search_click"}
    attributed: dict[str, int] = {}
    for event_type, count in attributed_rows:
        key = attributed_aliases.get(str(event_type), str(event_type))
        attributed[key] = attributed.get(key, 0) + int(count)

    definitions = []
    for event_type in EventType:
        aggregate = aggregates.get(event_type.value, {})
        definitions.append({
            "event_type": event_type.value,
            "count": aggregate.get("count", 0),
            "configured_weight": BASE_WEIGHTS[event_type],
            "weight_rule": EVENT_WEIGHT_RULES[event_type],
            "total_weight": aggregate.get("total_weight", 0.0),
            "average_weight": aggregate.get("average_weight", 0.0),
            "attributed_count": attributed.get(event_type.value, 0),
        })

    totals = db.execute(
        select(
            func.count(),
            func.count().filter(RecommendationEvent.event_weight > 0),
            func.count().filter(RecommendationEvent.event_weight < 0),
            func.coalesce(func.sum(RecommendationEvent.event_weight), 0.0),
            func.count(func.distinct(RecommendationEvent.user_id)),
            func.count(func.distinct(RecommendationEvent.movie_id)),
        ).where(*filters)
    ).one()
    return {
        "scope": scope,
        "entity_id": entity_id,
        "window_days": window_days,
        "total_events": int(totals[0] or 0),
        "positive_events": int(totals[1] or 0),
        "negative_events": int(totals[2] or 0),
        "net_weight": round(float(totals[3] or 0.0), 2),
        "unique_users": int(totals[4] or 0),
        "unique_movies": int(totals[5] or 0),
        "attributed_events": sum(attributed.values()),
        "signals": definitions,
    }


def _feedback_by_variant(
    db: Session,
    since: datetime,
    experiment_id: str,
) -> dict[str, dict[str, int]]:
    rows = db.execute(
        select(
            RecommendationImpression.experiment_variant,
            RecommendationFeedbackEvent.event_type,
            func.count(func.distinct(RecommendationFeedbackEvent.event_id)),
        )
        .select_from(RecommendationFeedbackEvent)
        .join(
            RecommendationImpression,
            and_(
                RecommendationImpression.request_id
                == RecommendationFeedbackEvent.request_id,
                RecommendationImpression.movie_id == RecommendationFeedbackEvent.movie_id,
            ),
        )
        .where(
            RecommendationFeedbackEvent.created_at >= since,
            RecommendationImpression.created_at >= since,
            RecommendationImpression.event_type == ImpressionEventType.EXPOSED.value,
            RecommendationImpression.experiment_id == experiment_id,
        )
        .group_by(
            RecommendationImpression.experiment_variant,
            RecommendationFeedbackEvent.event_type,
        )
    ).all()
    result: dict[str, dict[str, int]] = {}
    for variant, event_type, count in rows:
        result.setdefault(variant or "unassigned", {})[event_type] = int(count)
    return result


def _compare_variant(variant: str, treatment: dict, control: dict, settings) -> dict:
    treatment_ctr = treatment["ctr"]
    control_ctr = control["ctr"]
    absolute_lift = treatment_ctr - control_ctr
    relative_lift = absolute_lift / control_ctr if control_ctr else None
    p_value = _two_proportion_p_value(
        treatment["clicks"], treatment["exposed"], control["clicks"], control["exposed"]
    )
    enough_data = treatment["sample_ready"] and control["sample_ready"]
    ctr_guardrail_failed = bool(
        control_ctr > 0
        and treatment_ctr
        < control_ctr * (1 - settings.reco_experiment_ctr_guardrail_relative_drop)
    )
    dislike_guardrail_failed = (
        treatment["dislike_rate"]
        > control["dislike_rate"]
        + settings.reco_experiment_dislike_guardrail_absolute_increase
    )
    if not enough_data:
        decision = "insufficient_data"
    elif ctr_guardrail_failed or dislike_guardrail_failed:
        decision = "guardrail_failed"
    elif p_value < 0.05 and absolute_lift > 0:
        decision = "promote_candidate"
    elif p_value < 0.05 and absolute_lift < 0:
        decision = "stop_candidate"
    else:
        decision = "no_significant_change"
    return {
        "variant": variant,
        "decision": decision,
        "absolute_ctr_lift": round(absolute_lift, 6),
        "relative_ctr_lift": round(relative_lift, 6) if relative_lift is not None else None,
        "p_value": round(p_value, 6),
        "statistically_significant": enough_data and p_value < 0.05,
        "guardrails": {
            "ctr_drop": "failed" if ctr_guardrail_failed else "passed",
            "dislike_increase": "failed" if dislike_guardrail_failed else "passed",
        },
    }


def _overall_experiment_decision(comparisons: dict, variants: dict, control_variant: str) -> str:
    if not variants or control_variant not in variants:
        return "insufficient_data"
    decisions = {row["decision"] for row in comparisons.values()}
    for priority in ("guardrail_failed", "stop_candidate", "promote_candidate"):
        if priority in decisions:
            return priority
    if decisions and decisions == {"no_significant_change"}:
        return "no_significant_change"
    return "insufficient_data"


def _wilson_interval(successes: int, total: int, z: float = 1.959964) -> list[float]:
    if total <= 0:
        return [0.0, 0.0]
    proportion = successes / total
    denominator = 1 + z * z / total
    centre = proportion + z * z / (2 * total)
    margin = z * math.sqrt(
        proportion * (1 - proportion) / total + z * z / (4 * total * total)
    )
    return [
        round((centre - margin) / denominator, 6),
        round((centre + margin) / denominator, 6),
    ]


def _two_proportion_p_value(x1: int, n1: int, x2: int, n2: int) -> float:
    if n1 <= 0 or n2 <= 0:
        return 1.0
    pooled = (x1 + x2) / (n1 + n2)
    variance = pooled * (1 - pooled) * (1 / n1 + 1 / n2)
    if variance <= 0:
        return 1.0
    z_score = (x1 / n1 - x2 / n2) / math.sqrt(variance)
    return math.erfc(abs(z_score) / math.sqrt(2))


def _impression_count(db: Session, since: datetime, event_type: str) -> int:
    return int(
        db.scalar(
            select(func.count())
            .select_from(RecommendationImpression)
            .where(
                RecommendationImpression.created_at >= since,
                RecommendationImpression.event_type == event_type,
            )
        )
        or 0
    )


def _training_data_health(db: Session, since: datetime) -> dict:
    settings = get_settings()
    interactions = int(
        db.scalar(
            select(func.count())
            .select_from(RecommendationEvent)
            .where(RecommendationEvent.timestamp >= since)
        )
        or 0
    )
    users = int(
        db.scalar(
            select(func.count(func.distinct(RecommendationEvent.user_id))).where(
                RecommendationEvent.timestamp >= since
            )
        )
        or 0
    )
    movies = int(
        db.scalar(
            select(func.count(func.distinct(RecommendationEvent.movie_id))).where(
                RecommendationEvent.timestamp >= since
            )
        )
        or 0
    )
    ready = (
        interactions >= settings.promotion_min_interactions
        and users >= settings.promotion_min_users
        and movies >= settings.promotion_min_movies
    )
    return {
        "status": "healthy" if ready else "warning",
        "ready": ready,
        "interactions": interactions,
        "users": users,
        "movies": movies,
        "minimums": {
            "interactions": settings.promotion_min_interactions,
            "users": settings.promotion_min_users,
            "movies": settings.promotion_min_movies,
        },
    }


def _minimum_status(value: float, minimum: float, *, has_data: bool) -> str:
    if not has_data:
        return "warning"
    return "healthy" if value >= minimum else "warning"


def _freshness_status(age_minutes: float | None, maximum: int) -> str:
    if age_minutes is None:
        return "warning"
    return "healthy" if age_minutes <= maximum else "warning"


def _age_minutes(value: datetime | None, now: datetime) -> float | None:
    if value is None:
        return None
    normalized = value if value.tzinfo else value.replace(tzinfo=UTC)
    return max(0.0, (now - normalized).total_seconds() / 60)


def _empty_variant() -> dict:
    return {
        "exposed": 0,
        "clicks": 0,
        "plays": 0,
        "dislikes": 0,
        "ctr": 0.0,
        "ctr_ci_95": [0.0, 0.0],
        "play_rate": 0.0,
        "dislike_rate": 0.0,
        "sample_ready": False,
    }
