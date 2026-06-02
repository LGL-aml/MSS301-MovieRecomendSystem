from app.shared.schemas import MovieMetadata, RecommendationItem


def filter_watched_movies(
    items: list[RecommendationItem], watched_movie_ids: set[str]
) -> list[RecommendationItem]:
    return [item for item in items if item.movie_id not in watched_movie_ids]


def filter_inactive_movies(items: list[RecommendationItem]) -> list[RecommendationItem]:
    return [
        item
        for item in items
        if item.movie
        and (
            item.movie.is_active is not False
            and item.movie.is_deleted is not True
        )
    ]


def filter_unavailable_movies(items: list[RecommendationItem]) -> list[RecommendationItem]:
    return [
        item
        for item in items
        if item.movie and item.movie.is_available is not False
    ]


def filter_age_restricted_movies(
    items: list[RecommendationItem], max_allowed_age_rating: int | None = None
) -> list[RecommendationItem]:
    if max_allowed_age_rating is None:
        return items
    return [
        item
        for item in items
        if item.movie
        and (item.movie.age_rating is None or item.movie.age_rating <= max_allowed_age_rating)
    ]


def filter_missing_metadata(items: list[RecommendationItem]) -> list[RecommendationItem]:
    return [
        item
        for item in items
        if item.movie is not None and _has_required_metadata(item.movie)
    ]


def filter_duplicate_movies(items: list[RecommendationItem]) -> list[RecommendationItem]:
    seen: set[str] = set()
    deduped: list[RecommendationItem] = []
    for item in items:
        if item.movie_id in seen:
            continue
        seen.add(item.movie_id)
        deduped.append(item)
    return deduped


def apply_production_filters(
    items: list[RecommendationItem],
    watched_movie_ids: set[str],
    max_allowed_age_rating: int | None = None,
) -> list[RecommendationItem]:
    filtered = filter_watched_movies(items, watched_movie_ids)
    filtered = filter_inactive_movies(filtered)
    filtered = filter_unavailable_movies(filtered)
    filtered = filter_age_restricted_movies(filtered, max_allowed_age_rating)
    filtered = filter_missing_metadata(filtered)
    return filter_duplicate_movies(filtered)


def _has_required_metadata(movie: MovieMetadata) -> bool:
    return bool(movie.movie_id and movie.slug and movie.title)
