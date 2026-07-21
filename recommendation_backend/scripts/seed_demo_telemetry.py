"""Seed reversible, production-blocked telemetry for the RecsysOps demo.

Locked demo hypothesis:
  For authenticated Home viewers, replacing 10% of recommendation slots with
  exploratory candidates raises attributed CTR from 8% to at least 11%
  without increasing dislike rate by more than 2 percentage points.

This data is for UI/statistics demonstration only. Every synthetic identifier
uses the ``demo:``/``demo-user-`` namespace, so the existing model promotion
safety gate rejects artifacts trained from it. The seed is deterministic and
can be completely removed with ``--cleanup``.

Usage (inside recommendation-service):
  python scripts/seed_demo_telemetry.py --force
  python scripts/seed_demo_telemetry.py --cleanup
"""

from __future__ import annotations

import argparse
import random
import sys
from collections import Counter
from datetime import UTC, datetime, timedelta
from pathlib import Path
from zoneinfo import ZoneInfo

import httpx
from sqlalchemy import delete, func, select

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from app.core.config import get_settings
from app.core.database import SessionLocal, create_all_tables
from app.event_service.models import RecommendationEvent
from app.recommendation_service.online_models import (
    RecommendationFeedbackEvent,
    RecommendationImpression,
)

DEMO_EVENT_PREFIX = "demo:"
DEMO_USER_PREFIX = "demo-user-"
DEFAULT_CATALOG_URL = "http://core-service:8081/api/movies/latest"
VARIANTS = ("control", "explore")
DEMO_TIMEZONE = ZoneInfo("Asia/Ho_Chi_Minh")


def cleanup_demo_data(db) -> dict[str, int]:
    feedback = db.execute(
        delete(RecommendationFeedbackEvent).where(
            RecommendationFeedbackEvent.event_id.like(f"{DEMO_EVENT_PREFIX}%")
        )
    ).rowcount
    impressions = db.execute(
        delete(RecommendationImpression).where(
            RecommendationImpression.event_id.like(f"{DEMO_EVENT_PREFIX}%")
        )
    ).rowcount
    interactions = db.execute(
        delete(RecommendationEvent).where(
            RecommendationEvent.user_id.like(f"{DEMO_USER_PREFIX}%")
        )
    ).rowcount
    db.commit()
    return {
        "impressions": int(impressions or 0),
        "feedback": int(feedback or 0),
        "interactions": int(interactions or 0),
    }


def load_catalog_movies(catalog_url: str, target: int) -> list[str]:
    movie_ids: list[str] = []
    with httpx.Client(timeout=15.0) as client:
        for page in range(1, 8):
            response = client.get(catalog_url, params={"page": page, "limit": 48})
            response.raise_for_status()
            items = response.json().get("data", {}).get("items", [])
            for item in items:
                movie_id = item.get("slug") or item.get("id")
                if movie_id and movie_id not in movie_ids:
                    movie_ids.append(str(movie_id))
            if len(movie_ids) >= target or not items:
                break
    if len(movie_ids) < target:
        raise RuntimeError(
            f"Catalog only returned {len(movie_ids)} unique movies; need at least {target}."
        )
    return movie_ids[:target]


def natural_timestamp(rng: random.Random, now: datetime, days: int) -> datetime:
    """Spread sessions across the window with a mild recent/evening bias."""
    day_offset = int((rng.random() ** 1.25) * days)
    hour = rng.choices(
        population=list(range(24)),
        weights=[1, 1, 1, 1, 1, 1, 2, 3, 4, 4, 3, 3, 3, 3, 3, 4, 5, 7, 10, 12, 12, 9, 5, 3],
        k=1,
    )[0]
    local_now = now.astimezone(DEMO_TIMEZONE)
    candidate = (local_now - timedelta(days=day_offset)).replace(
        hour=hour,
        minute=rng.randrange(60),
        second=rng.randrange(60),
        microsecond=rng.randrange(1_000_000),
    )
    if candidate > local_now:
        candidate -= timedelta(days=1)
    return candidate.astimezone(UTC)


def reason_for(variant: str, rng: random.Random) -> tuple[str, str]:
    if variant == "explore":
        reasons = (
            ("model_ranked", "lightgcn", 0.46),
            ("content_based_history", "content_based", 0.24),
            ("exploration", "exploration", 0.10),
            ("trending_fallback", "event_stats", 0.15),
            ("safe_latest_fallback", "catalog", 0.05),
        )
    else:
        reasons = (
            ("model_ranked", "lightgcn", 0.56),
            ("content_based_history", "content_based", 0.24),
            ("trending_fallback", "event_stats", 0.15),
            ("safe_latest_fallback", "catalog", 0.05),
        )
    draw = rng.random()
    cumulative = 0.0
    for reason, source, weight in reasons:
        cumulative += weight
        if draw <= cumulative:
            return reason, source
    reason, source, _ = reasons[-1]
    return reason, source


def add_feedback(
    db,
    *,
    rng: random.Random,
    impression: RecommendationImpression,
    variant: str,
    affinity_match: bool,
    timestamp: datetime,
    counters: Counter,
) -> None:
    rank_factor = max(0.55, 1.16 - 0.07 * (impression.rank - 1))
    affinity_factor = 1.18 if affinity_match else 0.86
    reason_factor = {
        "model_ranked": 1.08,
        "content_based_history": 1.04,
        "exploration": 0.86,
        "trending_fallback": 0.94,
        "safe_latest_fallback": 0.82,
    }.get(impression.reason_code, 1.0)
    # Calibrated before rank/affinity factors to yield roughly 8% vs 11% overall.
    base_ctr = 0.080 if variant == "control" else 0.122
    clicked = rng.random() < min(0.35, base_ctr * rank_factor * affinity_factor * reason_factor)

    def store(event_type: str, *, progress: float | None = None) -> None:
        event_id = f"{DEMO_EVENT_PREFIX}{event_type}:{impression.request_id}:{impression.movie_id}"
        db.add(
            RecommendationFeedbackEvent(
                event_id=event_id,
                request_id=impression.request_id,
                user_id=impression.user_id or f"{DEMO_USER_PREFIX}anonymous",
                movie_id=impression.movie_id,
                event_type=event_type,
                watch_progress=progress,
                position=impression.rank,
                model_version=impression.model_version,
                dataset_version=impression.dataset_version,
                graph_version=impression.graph_version,
                created_at=timestamp + timedelta(seconds=rng.randint(2, 90)),
            )
        )
        counters[event_type] += 1

    if clicked:
        store("click")
        if rng.random() < 0.68:
            store("play", progress=0.0)
            if rng.random() < 0.58:
                progress = round(rng.uniform(0.22, 0.92), 3)
                store("watch_progress", progress=progress)
                if progress > 0.72 and rng.random() < 0.28:
                    store("watch_complete", progress=1.0)
    elif rng.random() < (0.006 if variant == "control" else 0.008):
        store("dislike")


def seed_training_history(
    db,
    *,
    rng: random.Random,
    users: list[str],
    movies: list[str],
    affinities: dict[str, set[str]],
    now: datetime,
    days: int,
) -> int:
    inserted = 0
    used_movies: set[str] = set()
    for user_index, user_id in enumerate(users):
        event_count = rng.randint(6, 11)
        preferred = list(affinities[user_id])
        for event_index in range(event_count):
            # Ensure the first users cover the full catalog, then follow affinity.
            movie_id = (
                movies[(user_index * 3 + event_index) % len(movies)]
                if user_index < len(movies)
                else rng.choice(preferred if rng.random() < 0.78 else movies)
            )
            used_movies.add(movie_id)
            event_type = rng.choices(
                ["play", "watch_complete", "favorite", "like"],
                weights=[0.55, 0.20, 0.12, 0.13],
                k=1,
            )[0]
            weight = {"play": 1.0, "watch_complete": 1.5, "favorite": 2.0, "like": 1.5}[
                event_type
            ]
            timestamp = natural_timestamp(rng, now, days)
            db.add(
                RecommendationEvent(
                    user_id=user_id,
                    movie_id=movie_id,
                    event_type=event_type,
                    event_weight=weight,
                    timestamp=timestamp,
                    progress=(
                        1.0
                        if event_type in {"watch_complete", "favorite"}
                        else rng.uniform(0.2, 0.9)
                    ),
                    watch_duration_seconds=rng.randint(600, 7200),
                    session_id=f"demo-history-{user_index:04d}-{event_index // 3}",
                    created_at=timestamp,
                )
            )
            inserted += 1

    # Guarantee every requested movie is represented in the readiness count.
    missing = set(movies) - used_movies
    for index, movie_id in enumerate(sorted(missing)):
        user_id = users[index % len(users)]
        timestamp = natural_timestamp(rng, now, days)
        db.add(
            RecommendationEvent(
                user_id=user_id,
                movie_id=movie_id,
                event_type="play",
                event_weight=1.0,
                timestamp=timestamp,
                progress=round(rng.uniform(0.3, 0.9), 3),
                watch_duration_seconds=rng.randint(900, 5400),
                session_id=f"demo-coverage-{index:04d}",
                created_at=timestamp,
            )
        )
        inserted += 1
    return inserted


def seed_demo(args) -> dict:
    settings = get_settings()
    rng = random.Random(args.seed)
    now = datetime.now(UTC)
    movies = load_catalog_movies(args.catalog_url, args.movies)
    users = [f"{DEMO_USER_PREFIX}{index:04d}" for index in range(1, args.users + 1)]
    shuffled_users = users.copy()
    rng.shuffle(shuffled_users)
    variant_users = {
        "control": shuffled_users[::2],
        "explore": shuffled_users[1::2],
    }
    user_variant = {
        user_id: variant
        for variant, assigned_users in variant_users.items()
        for user_id in assigned_users
    }
    affinities = {
        user_id: set(rng.sample(movies, k=min(18, len(movies)))) for user_id in users
    }

    with SessionLocal() as db:
        existing = int(
            db.scalar(
                select(func.count())
                .select_from(RecommendationImpression)
                .where(RecommendationImpression.event_id.like(f"{DEMO_EVENT_PREFIX}%"))
            )
            or 0
        )
        if existing and not args.force:
            raise RuntimeError(
                f"Found {existing} demo impressions. Use --force to replace or --cleanup to remove."
            )
        if args.force:
            cleanup_demo_data(db)

        latest_lineage = db.execute(
            select(
                RecommendationImpression.model_version,
                RecommendationImpression.dataset_version,
                RecommendationImpression.graph_version,
            )
            .where(RecommendationImpression.model_version.is_not(None))
            .order_by(RecommendationImpression.created_at.desc())
            .limit(1)
        ).first()
        model_version = latest_lineage[0] if latest_lineage else "lightgcn_demo"
        dataset_version = latest_lineage[1] if latest_lineage else "demo_dataset"
        graph_version = latest_lineage[2] if latest_lineage else "kg_disabled"

        interaction_count = seed_training_history(
            db,
            rng=rng,
            users=users,
            movies=movies,
            affinities=affinities,
            now=now,
            days=args.days,
        )

        exposed_by_variant: Counter = Counter()
        served_by_variant: Counter = Counter()
        feedback_by_type: Counter = Counter()
        session_sequence = 0

        while any(
            exposed_by_variant[variant] < args.exposures_per_variant for variant in VARIANTS
        ):
            for variant in VARIANTS:
                if exposed_by_variant[variant] >= args.exposures_per_variant:
                    continue
                session_sequence += 1
                user_id = rng.choice(variant_users[variant])
                request_id = f"demo-{variant}-{session_sequence:06d}-{rng.randrange(16**6):06x}"
                timestamp = natural_timestamp(rng, now, args.days)
                preferred = affinities[user_id]
                chosen: list[tuple[str, bool]] = []
                available = movies.copy()
                for _ in range(10):
                    preferred_available = [movie for movie in available if movie in preferred]
                    affinity_match = bool(preferred_available and rng.random() < 0.72)
                    pool = preferred_available if affinity_match else available
                    movie_id = rng.choice(pool)
                    available.remove(movie_id)
                    chosen.append((movie_id, affinity_match))

                for rank, (movie_id, affinity_match) in enumerate(chosen, start=1):
                    reason_code, candidate_source = reason_for(variant, rng)
                    score = max(0.05, 1.02 - rank * 0.073 + rng.uniform(-0.025, 0.025))
                    common = dict(
                        request_id=request_id,
                        slate_id=request_id,
                        user_id=user_id,
                        movie_id=movie_id,
                        rank=rank,
                        score=round(score, 5),
                        lightgcn_score=round(score * rng.uniform(0.72, 0.92), 5),
                        graph_score=round(score * rng.uniform(0.06, 0.18), 5),
                        diversity_score=round(score * rng.uniform(0.05, 0.16), 5),
                        model_version=model_version,
                        dataset_version=dataset_version,
                        graph_version=graph_version,
                        experiment_id=settings.reco_experiment_name,
                        experiment_variant=user_variant[user_id],
                        surface="home",
                        event_schema_version="v2",
                        candidate_source=candidate_source,
                        reason_code=reason_code,
                        created_at=timestamp + timedelta(milliseconds=rank * rng.randint(8, 35)),
                    )
                    served = RecommendationImpression(
                        event_id=f"{DEMO_EVENT_PREFIX}served:{request_id}:{movie_id}:{rank}",
                        event_type="served",
                        viewport_ms=None,
                        **common,
                    )
                    db.add(served)
                    served_by_variant[variant] += 1

                    exposure_probability = max(0.30, 0.96 - 0.075 * (rank - 1))
                    if (
                        exposed_by_variant[variant] < args.exposures_per_variant
                        and rng.random() < exposure_probability
                    ):
                        exposure_time = timestamp + timedelta(seconds=rng.uniform(0.3, 12.0))
                        exposed = RecommendationImpression(
                            event_id=f"{DEMO_EVENT_PREFIX}exposed:{request_id}:{movie_id}:{rank}",
                            event_type="exposed",
                            viewport_ms=min(
                                45_000,
                                max(1_000, int(rng.lognormvariate(8.25, 0.72))),
                            ),
                            created_at=exposure_time,
                            **{key: value for key, value in common.items() if key != "created_at"},
                        )
                        db.add(exposed)
                        exposed_by_variant[variant] += 1
                        add_feedback(
                            db,
                            rng=rng,
                            impression=exposed,
                            variant=variant,
                            affinity_match=affinity_match,
                            timestamp=exposure_time,
                            counters=feedback_by_type,
                        )

        db.commit()
        return {
            "users": len(users),
            "movies": len(movies),
            "training_interactions": interaction_count,
            "served": dict(served_by_variant),
            "exposed": dict(exposed_by_variant),
            "feedback": dict(feedback_by_type),
            "seed": args.seed,
        }


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--cleanup", action="store_true", help="Delete all demo-prefixed rows")
    parser.add_argument("--force", action="store_true", help="Replace an existing demo seed")
    parser.add_argument("--days", type=int, default=7)
    parser.add_argument("--users", type=int, default=300)
    parser.add_argument("--movies", type=int, default=120)
    parser.add_argument("--exposures-per-variant", type=int, default=1850)
    parser.add_argument("--seed", type=int, default=20260721)
    parser.add_argument("--catalog-url", default=DEFAULT_CATALOG_URL)
    args = parser.parse_args()

    if args.users < 100 or args.movies < 100 or args.exposures_per_variant < 1498:
        parser.error(
            "Demo requires >=100 users, >=100 movies and >=1498 exposures per variant "
            "to satisfy the locked readiness/power assumptions."
        )

    create_all_tables()
    if args.cleanup:
        with SessionLocal() as db:
            print({"removed": cleanup_demo_data(db)})
        return
    print(seed_demo(args))


if __name__ == "__main__":
    main()
