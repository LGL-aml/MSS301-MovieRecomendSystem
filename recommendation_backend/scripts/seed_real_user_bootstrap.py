"""Bootstrap development interactions for real Core-Service account IDs.

The script never invents user identifiers. Operators must pass account IDs that
already exist in Core Service. Seeded rows are reversible through their
``bootstrap-real:`` session prefix and remain identifiable as development data.

Usage:
  python scripts/seed_real_user_bootstrap.py --user-id UUID --user-id UUID
  python scripts/seed_real_user_bootstrap.py --cleanup
"""

from __future__ import annotations

import argparse
import random
import sys
from datetime import UTC, datetime, timedelta
from pathlib import Path
from uuid import UUID

import httpx
from sqlalchemy import delete, func, select

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from app.core.database import SessionLocal, create_all_tables
from app.event_service.models import RecommendationEvent

SESSION_PREFIX = "bootstrap-real:"
DEFAULT_CATALOG_URL = "http://core-service:8081/api/movies/latest"


def load_catalog_movies(catalog_url: str, target: int) -> list[str]:
    movie_ids: list[str] = []
    with httpx.Client(timeout=15.0) as client:
        for page in range(1, 12):
            response = client.get(catalog_url, params={"page": page, "limit": 48})
            response.raise_for_status()
            items = response.json().get("data", {}).get("items", [])
            for item in items:
                movie_id = item.get("slug") or item.get("id")
                if movie_id and str(movie_id) not in movie_ids:
                    movie_ids.append(str(movie_id))
            if len(movie_ids) >= target or not items:
                break
    if len(movie_ids) < target:
        raise RuntimeError(f"Catalog returned {len(movie_ids)} movies; need {target}")
    return movie_ids[:target]


def cleanup(db) -> int:
    result = db.execute(
        delete(RecommendationEvent).where(
            RecommendationEvent.session_id.like(f"{SESSION_PREFIX}%")
        )
    )
    db.commit()
    return int(result.rowcount or 0)


def add_event(
    db,
    *,
    user_id: str,
    movie_id: str,
    event_type: str,
    weight: float,
    timestamp: datetime,
    session_id: str,
    progress: float | None = None,
    rating: int | None = None,
) -> None:
    db.add(RecommendationEvent(
        user_id=user_id,
        movie_id=movie_id,
        event_type=event_type,
        event_weight=weight,
        timestamp=timestamp,
        progress=progress,
        watch_duration_seconds=(int(5400 * progress) if progress is not None else None),
        session_id=session_id,
        rating=rating,
        created_at=timestamp,
    ))


def seed(db, *, user_ids: list[str], movies: list[str], seed_value: int) -> int:
    rng = random.Random(seed_value)
    now = datetime.now(UTC)
    inserted = 0
    cluster_size = max(12, (len(movies) - 6) // 2)
    clusters = [movies[:cluster_size], movies[cluster_size:cluster_size * 2]]
    shared = movies[cluster_size * 2:]

    for user_index, user_id in enumerate(user_ids):
        primary = list(clusters[user_index % 2])
        secondary = list(clusters[(user_index + 1) % 2])
        rng.shuffle(primary)
        rng.shuffle(secondary)
        selected = primary[:22] + shared[:4] + secondary[:4]

        for movie_index, movie_id in enumerate(selected):
            # Interleave all users over 42 days so temporal splits retain every user.
            timestamp = now - timedelta(
                days=max(1, 42 - movie_index),
                hours=(user_index * 3 + movie_index) % 20,
                minutes=rng.randrange(60),
            )
            session_id = f"{SESSION_PREFIX}{user_id}:{movie_index:03d}"
            add_event(
                db, user_id=user_id, movie_id=movie_id, event_type="view_detail",
                weight=1.0, timestamp=timestamp, session_id=session_id,
            )
            inserted += 1
            add_event(
                db, user_id=user_id, movie_id=movie_id, event_type="play",
                weight=2.0, timestamp=timestamp + timedelta(seconds=20),
                session_id=session_id, progress=0.0,
            )
            inserted += 1

            progress = round(rng.uniform(0.55, 0.96), 3)
            add_event(
                db, user_id=user_id, movie_id=movie_id, event_type="watch_progress",
                weight=3.0, timestamp=timestamp + timedelta(minutes=25),
                session_id=session_id, progress=progress,
            )
            inserted += 1
            if progress >= 0.78:
                add_event(
                    db, user_id=user_id, movie_id=movie_id, event_type="watch_complete",
                    weight=5.0, timestamp=timestamp + timedelta(minutes=70),
                    session_id=session_id, progress=1.0,
                )
                inserted += 1
            if movie_index % 4 == 0:
                add_event(
                    db, user_id=user_id, movie_id=movie_id, event_type="like",
                    weight=4.0, timestamp=timestamp + timedelta(minutes=72),
                    session_id=session_id,
                )
                inserted += 1
            if movie_index % 7 == 0:
                add_event(
                    db, user_id=user_id, movie_id=movie_id, event_type="favorite",
                    weight=6.0, timestamp=timestamp + timedelta(minutes=73),
                    session_id=session_id,
                )
                inserted += 1
            if movie_index % 9 == 0:
                rating = 4 if movie_index % 18 else 5
                add_event(
                    db, user_id=user_id, movie_id=movie_id, event_type="rating",
                    weight=4.0 if rating == 4 else 6.0,
                    timestamp=timestamp + timedelta(minutes=74), session_id=session_id,
                    rating=rating,
                )
                inserted += 1

        # Explicit negative preference outside the primary cluster.
        for negative_index, movie_id in enumerate(secondary[-3:]):
            timestamp = now - timedelta(days=negative_index + 1, hours=user_index)
            add_event(
                db, user_id=user_id, movie_id=movie_id, event_type="dislike",
                weight=-3.0, timestamp=timestamp,
                session_id=f"{SESSION_PREFIX}{user_id}:negative:{negative_index}",
            )
            inserted += 1

    db.commit()
    return inserted


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--user-id", action="append", default=[])
    parser.add_argument("--cleanup", action="store_true")
    parser.add_argument("--catalog-url", default=DEFAULT_CATALOG_URL)
    parser.add_argument("--movies", type=int, default=54)
    parser.add_argument("--seed", type=int, default=301)
    args = parser.parse_args()

    create_all_tables()
    with SessionLocal() as db:
        if args.cleanup:
            print({"deleted_bootstrap_events": cleanup(db)})
            if not args.user_id:
                return
        if not args.user_id:
            raise ValueError("Pass at least one existing Core-Service account ID")
        user_ids = list(dict.fromkeys(str(UUID(value)) for value in args.user_id))
        existing = int(
            db.scalar(
                select(func.count()).select_from(RecommendationEvent).where(
                    RecommendationEvent.session_id.like(f"{SESSION_PREFIX}%")
                )
            ) or 0
        )
        if existing:
            raise RuntimeError(
                f"Found {existing} bootstrap rows. Run with --cleanup before reseeding."
            )
        movies = load_catalog_movies(args.catalog_url, args.movies)
        print({
            "users": len(user_ids),
            "movies": len(movies),
            "inserted": seed(
                db, user_ids=user_ids, movies=movies, seed_value=args.seed
            ),
        })


if __name__ == "__main__":
    main()
