from datetime import UTC, datetime

from app.event_service.models import RecommendationEvent
from app.event_service.service import build_user_profile
from app.shared.schemas import MovieMetadata


def test_user_profile_infers_recent_movies_and_metadata(monkeypatch) -> None:
    class FakeClient:
        def movie_details(self, movie_ids):
            return {
                movie_id: MovieMetadata(
                    movie_id=movie_id,
                    slug=movie_id,
                    title=movie_id,
                    genres=["hanh-dong"] if movie_id == "m1" else ["hai"],
                    countries=["han-quoc"],
                )
                for movie_id in movie_ids
            }

    monkeypatch.setattr("app.event_service.service.PhimApiClient", lambda: FakeClient())
    now = datetime.now(UTC)
    history = [
        RecommendationEvent(
            user_id="u1",
            movie_id="m1",
            event_type="watch_complete",
            event_weight=5,
            timestamp=now,
        ),
        RecommendationEvent(
            user_id="u1",
            movie_id="m2",
            event_type="play",
            event_weight=2,
            timestamp=now,
        ),
        RecommendationEvent(
            user_id="u1",
            movie_id="m3",
            event_type="dislike",
            event_weight=-3,
            timestamp=now,
        ),
    ]

    profile = build_user_profile("u1", history)

    assert profile.positive_event_count == 2
    assert profile.recent_movie_ids == ["m1", "m2"]
    assert profile.top_countries == ["han-quoc"]
    assert profile.top_genres == ["hanh-dong", "hai"]

