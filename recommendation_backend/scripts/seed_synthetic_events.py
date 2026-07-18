"""Insert synthetic interaction events when rec_events is empty/sparse.

Prefers real PhimAPI movie IDs so warm-path ranking survives metadata filters.

Usage:
  python scripts/seed_synthetic_events.py
  python scripts/seed_synthetic_events.py --force   # delete seed-* events then reseed
"""

from __future__ import annotations

import argparse
import sys
from datetime import UTC, datetime, timedelta
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from sqlalchemy import delete, func, select

from app.core.database import SessionLocal, create_all_tables
from app.event_service.models import RecommendationEvent
from app.shared.movie_client import PhimApiClient


MIN_EVENTS = 40
USERS = [f"seed-user-{i}" for i in range(1, 9)]
FALLBACK_MOVIES = [
    "avengers-endgame",
    "inception",
    "interstellar",
    "the-dark-knight",
    "parasite-2019",
    "spirited-away",
    "your-name",
    "dune-2021",
    "oppenheimer",
    "everything-everywhere-all-at-once",
]


def _movie_ids(*, require_real: bool) -> list[str]:
    try:
        movies = PhimApiClient().latest_movies(limit=24)
        ids = [movie.movie_id for movie in movies if movie.movie_id]
        if len(ids) >= 8:
            return ids[:24]
    except Exception as exc:
        print(f"PhimAPI seed fetch failed: {exc}")
    if require_real:
        raise RuntimeError(
            "Could not fetch real PhimAPI IDs. Fix network/API then retry, "
            "or omit --require-real to allow fallback slugs."
        )
    print("Using fallback English slug IDs (metadata/poster may be sparse)")
    return FALLBACK_MOVIES


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument(
        "--force",
        action="store_true",
        help="Delete previous seed-user-* events before inserting",
    )
    parser.add_argument(
        "--require-real",
        action="store_true",
        help="Fail if PhimAPI IDs cannot be fetched",
    )
    args = parser.parse_args()

    create_all_tables()
    movies = _movie_ids(require_real=args.require_real)
    with SessionLocal() as db:
        if args.force:
            deleted = db.execute(
                delete(RecommendationEvent).where(
                    RecommendationEvent.user_id.like("seed-user-%")
                )
            )
            db.commit()
            print(f"Deleted seed events (rowcount={deleted.rowcount})")

        count = db.scalar(select(func.count()).select_from(RecommendationEvent)) or 0
        if count >= MIN_EVENTS and not args.force:
            print(f"rec_events already has {count} rows — skip synthetic seed")
            return

        now = datetime.now(UTC)
        inserted = 0
        for user_idx, user_id in enumerate(USERS):
            for offset in range(8):
                movie_id = movies[(user_idx * 3 + offset) % len(movies)]
                db.add(
                    RecommendationEvent(
                        user_id=user_id,
                        movie_id=movie_id,
                        event_type="play",
                        event_weight=1.0,
                        timestamp=now - timedelta(days=30 - offset, hours=user_idx),
                        session_id=f"seed-session-{user_idx}",
                    )
                )
                inserted += 1
        db.commit()
        print(f"Inserted {inserted} synthetic events (previous count={count})")
        print(f"Movie ID sample: {movies[:5]}")


if __name__ == "__main__":
    main()
