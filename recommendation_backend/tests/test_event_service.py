from datetime import UTC, datetime

from app.event_service.schemas import EventCreate, EventType
from app.event_service.service import calculate_event_weight


def test_watch_progress_weight_uses_progress_threshold() -> None:
    low = EventCreate(
        user_id="u1",
        movie_id="m1",
        event_type=EventType.WATCH_PROGRESS,
        timestamp=datetime.now(UTC),
        progress=0.25,
    )
    high = EventCreate(
        user_id="u1",
        movie_id="m1",
        event_type=EventType.WATCH_PROGRESS,
        timestamp=datetime.now(UTC),
        progress=0.75,
    )

    assert calculate_event_weight(low) == 1.0
    assert calculate_event_weight(high) == 3.0


def test_dislike_is_negative_signal() -> None:
    event = EventCreate(
        user_id="u1",
        movie_id="m1",
        event_type=EventType.DISLIKE,
        timestamp=datetime.now(UTC),
    )

    assert calculate_event_weight(event) == -3.0

