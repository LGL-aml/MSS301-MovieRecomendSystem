from datetime import UTC, datetime

import pytest
from pydantic import ValidationError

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


def test_rating_weight_uses_latest_score_semantics() -> None:
    low = EventCreate(user_id="u1", movie_id="m1", event_type=EventType.RATING, rating=1)
    high = EventCreate(user_id="u1", movie_id="m1", event_type=EventType.RATING, rating=5)

    assert calculate_event_weight(low) == -4.0
    assert calculate_event_weight(high) == 6.0


def test_rating_event_requires_score() -> None:
    with pytest.raises(ValidationError):
        EventCreate(user_id="u1", movie_id="m1", event_type=EventType.RATING)


def test_unfavorite_reverses_favorite_signal() -> None:
    event = EventCreate(user_id="u1", movie_id="m1", event_type=EventType.UNFAVORITE)

    assert calculate_event_weight(event) == -6.0


def test_omitted_timestamp_defaults_to_now() -> None:
    event = EventCreate(user_id="u1", movie_id="m1", event_type=EventType.VIEW_DETAIL)

    assert event.timestamp is not None
    assert event.timestamp.tzinfo is not None
    assert (datetime.now(UTC) - event.timestamp).total_seconds() < 5
