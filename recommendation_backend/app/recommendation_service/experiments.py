"""Lightweight A/B experimentation.

Deterministic bucketing: the same user always lands in the same variant for a
given experiment name, without any storage. The assigned variant is written to
`recommendation_impressions.experiment_variant` so business KPIs can be
segmented per variant (see /recommendations/ops/kpi).
"""

import hashlib
import logging

from app.core.config import get_settings

logger = logging.getLogger(__name__)

_BUCKETS = 100


def parse_variants(spec: str) -> list[tuple[str, int]]:
    """Parse "control:50,explore:50" into [("control", 50), ("explore", 50)].

    Falls back to a single "control" variant when the spec is malformed so a
    bad env value can never break serving.
    """
    variants: list[tuple[str, int]] = []
    try:
        for part in spec.split(","):
            name, _, percent = part.strip().partition(":")
            if not name:
                raise ValueError(f"empty variant name in {spec!r}")
            variants.append((name.strip(), int(percent)))
        total = sum(percent for _, percent in variants)
        if total != _BUCKETS:
            raise ValueError(f"variant percents must sum to 100, got {total}")
    except ValueError as exc:
        logger.warning("Invalid experiment variant spec %r (%s); using control", spec, exc)
        return [("control", _BUCKETS)]
    return variants


def bucket_for(experiment_name: str, user_id: str) -> int:
    digest = hashlib.md5(f"{experiment_name}:{user_id}".encode()).hexdigest()
    return int(digest, 16) % _BUCKETS


def assign_variant(user_id: str) -> str | None:
    """Return the experiment variant for this user, or None when disabled."""
    settings = get_settings()
    if not settings.reco_experiment_enabled or not user_id:
        return None
    variants = parse_variants(settings.reco_experiment_variants)
    bucket = bucket_for(settings.reco_experiment_name, user_id)
    cumulative = 0
    for name, percent in variants:
        cumulative += percent
        if bucket < cumulative:
            return name
    return variants[-1][0]


def exploration_allowed(variant: str | None) -> bool:
    """Exploration is a treatment: only the "explore" variant gets it while an
    experiment runs. Without an experiment it applies to everyone."""
    settings = get_settings()
    if settings.reco_exploration_epsilon <= 0:
        return False
    if not settings.reco_experiment_enabled or variant is None:
        return True
    return variant == "explore"
