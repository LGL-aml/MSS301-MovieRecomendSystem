from app.event_service.models import RecommendationEvent
from app.event_service.schemas import EventCreate, EventType, UserInteractionProfile
from app.shared.movie_client import PhimApiClient

BASE_WEIGHTS: dict[EventType, float] = {
    EventType.VIEW_DETAIL: 1.0,
    EventType.SEARCH_CLICK: 1.0,
    EventType.PLAY: 2.0,
    EventType.WATCH_PROGRESS: 1.0,
    EventType.WATCH_COMPLETE: 5.0,
    EventType.LIKE: 4.0,
    EventType.FAVORITE: 6.0,
    EventType.UNFAVORITE: -6.0,
    EventType.DISLIKE: -3.0,
    EventType.RATING: 0.0,
    EventType.RATING_REMOVED: 0.0,
}

EVENT_WEIGHT_RULES: dict[EventType, str] = {
    EventType.VIEW_DETAIL: "+1",
    EventType.SEARCH_CLICK: "+1",
    EventType.PLAY: "+2",
    EventType.WATCH_PROGRESS: "+1; +3 khi xem từ 50%",
    EventType.WATCH_COMPLETE: "+5",
    EventType.LIKE: "+4",
    EventType.FAVORITE: "+6",
    EventType.UNFAVORITE: "-6",
    EventType.DISLIKE: "-3",
    EventType.RATING: "1★ -4; 2★ -2; 3★ +1; 4★ +4; 5★ +6",
    EventType.RATING_REMOVED: "0 (xóa đánh giá cũ)",
}


def calculate_event_weight(event: EventCreate) -> float:
    if event.event_type == EventType.WATCH_PROGRESS:
        return 3.0 if event.progress is not None and event.progress >= 0.5 else 1.0
    if event.event_type == EventType.RATING:
        if event.rating is None:
            raise ValueError("rating is required for rating events")
        return {1: -4.0, 2: -2.0, 3: 1.0, 4: 4.0, 5: 6.0}[event.rating]
    return BASE_WEIGHTS[event.event_type]


def build_user_profile(user_id: str, history: list[RecommendationEvent]) -> UserInteractionProfile:
    positive_history = [event for event in history if event.event_weight > 0]
    recent_movie_ids = _dedupe([event.movie_id for event in positive_history])[:20]
    client = PhimApiClient()
    movies = client.movie_details(recent_movie_ids)
    genres: list[str] = []
    countries: list[str] = []
    for movie in movies.values():
        genres.extend(movie.genres)
        countries.extend(movie.countries)

    return UserInteractionProfile(
        user_id=user_id,
        positive_event_count=len(positive_history),
        recent_movie_ids=recent_movie_ids,
        top_genres=_top_values(genres, limit=10),
        top_countries=_top_values(countries, limit=10),
    )


def _dedupe(values: list[str]) -> list[str]:
    seen: set[str] = set()
    result: list[str] = []
    for value in values:
        if value in seen:
            continue
        seen.add(value)
        result.append(value)
    return result


def _top_values(values: list[str], limit: int) -> list[str]:
    counts: dict[str, int] = {}
    for value in values:
        counts[value] = counts.get(value, 0) + 1
    return [
        value
        for value, _ in sorted(counts.items(), key=lambda item: item[1], reverse=True)[:limit]
    ]
