from datetime import UTC, datetime, timedelta

from sqlalchemy import and_, select
from sqlalchemy.orm import Session

from app.event_service.models import RecommendationEvent
from app.event_service.repository import top_movies_by_weight
from app.shared.movie_client import PhimApiClient
from app.shared.schemas import MovieMetadata


def trending_candidates(
    db: Session, limit: int = 20, window_days: int = 7
) -> list[MovieMetadata]:
    client = PhimApiClient()
    event_ranked_ids = [
        movie_id
        for movie_id, _ in top_movies_by_weight(
            db, limit=limit, window_days=window_days
        )
    ]
    movies: list[MovieMetadata] = []
    for movie_id in event_ranked_ids:
        movie = client.movie_detail(movie_id)
        if movie:
            movies.append(movie)

    if len(movies) < limit:
        movies.extend(client.latest_movies(limit=limit - len(movies)))

    return _dedupe_movies(movies)[:limit]


def content_based_candidates(
    history: list[RecommendationEvent], limit: int = 20
) -> list[MovieMetadata]:
    client = PhimApiClient()
    movies: list[MovieMetadata] = []
    genre_slugs: list[str] = []
    country_slugs: list[str] = []

    for event in history[:10]:
        detail = client.movie_detail(event.movie_id)
        if not detail:
            continue
        genre_slugs.extend(detail.genres[:3])
        country_slugs.extend(detail.countries[:2])

    for genre in _top_values(genre_slugs, limit=4):
        movies.extend(client.movies_by_category(genre, limit=limit))
    for country in _top_values(country_slugs, limit=2):
        movies.extend(client.movies_by_country(country, limit=limit))

    if len(movies) < limit:
        movies.extend(latest_candidates(limit=limit - len(movies)))

    return _dedupe_movies(movies)[:limit]


def covisitation_candidates(
    db: Session,
    history: list[RecommendationEvent],
    limit: int = 20,
    window_days: int = 30,
) -> list[MovieMetadata]:
    """Users who interacted with seed movies also interacted with these."""
    seed_ids = [
        event.movie_id
        for event in history[:15]
        if getattr(event, "event_weight", 0) and float(event.event_weight) > 0
    ]
    if not seed_ids or db is None:
        return []

    since = datetime.now(UTC) - timedelta(days=window_days)
    seed_rows = db.execute(
        select(RecommendationEvent.user_id).where(
            and_(
                RecommendationEvent.movie_id.in_(seed_ids),
                RecommendationEvent.event_weight > 0,
                RecommendationEvent.timestamp >= since,
            )
        )
    ).all()
    user_ids = {row[0] for row in seed_rows}
    if not user_ids:
        return []

    co_rows = db.execute(
        select(RecommendationEvent.movie_id, RecommendationEvent.user_id).where(
            and_(
                RecommendationEvent.user_id.in_(user_ids),
                RecommendationEvent.event_weight > 0,
                RecommendationEvent.timestamp >= since,
                RecommendationEvent.movie_id.notin_(seed_ids),
            )
        )
    ).all()

    counts: dict[str, int] = {}
    for movie_id, _user_id in co_rows:
        counts[str(movie_id)] = counts.get(str(movie_id), 0) + 1

    ranked_ids = [
        movie_id
        for movie_id, _ in sorted(counts.items(), key=lambda item: item[1], reverse=True)[
            :limit
        ]
    ]
    if not ranked_ids:
        return []

    client = PhimApiClient()
    movies: list[MovieMetadata] = []
    for movie_id in ranked_ids:
        movie = client.movie_detail(movie_id)
        if movie:
            movies.append(movie)
    return _dedupe_movies(movies)[:limit]


def latest_candidates(limit: int = 20) -> list[MovieMetadata]:
    client = PhimApiClient()
    movies: list[MovieMetadata] = []
    page = 1
    while len(movies) < limit and page <= 5:
        movies.extend(client.latest_movies(limit=min(64, limit), page=page))
        movies = _dedupe_movies(movies)
        page += 1
    return movies[:limit]


def _dedupe_movies(movies: list[MovieMetadata]) -> list[MovieMetadata]:
    seen: set[str] = set()
    deduped: list[MovieMetadata] = []
    for movie in movies:
        if movie.movie_id in seen:
            continue
        seen.add(movie.movie_id)
        deduped.append(movie)
    return deduped


def _top_values(values: list[str], limit: int) -> list[str]:
    counts: dict[str, int] = {}
    for value in values:
        counts[value] = counts.get(value, 0) + 1
    return [
        value
        for value, _ in sorted(counts.items(), key=lambda item: item[1], reverse=True)[:limit]
    ]
