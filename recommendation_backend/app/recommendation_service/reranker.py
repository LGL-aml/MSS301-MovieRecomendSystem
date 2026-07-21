import random

from app.shared.schemas import RecommendationItem


def sort_and_limit(items: list[RecommendationItem], limit: int) -> list[RecommendationItem]:
    return sorted(items, key=lambda item: item.score, reverse=True)[:limit]


def apply_exploration(
    selected: list[RecommendationItem],
    pool: list[RecommendationItem],
    epsilon: float,
    seed: str | None = None,
) -> list[RecommendationItem]:
    """Replace the tail `epsilon` share of slots with random unexposed
    candidates so fresh/long-tail content collects feedback (counters the
    exploit-only feedback loop). Deterministic per request via `seed`.
    Swapped items are tagged reason="exploration" for impression logging."""
    slots = int(epsilon * len(selected))
    if slots <= 0 or not pool:
        return selected

    selected_ids = {item.movie_id for item in selected}
    candidates = [item for item in pool if item.movie_id not in selected_ids]
    if not candidates:
        return selected

    rng = random.Random(seed)
    picks = rng.sample(candidates, k=min(slots, len(candidates)))
    result = selected[: len(selected) - len(picks)]
    for pick in picks:
        explored = pick.model_copy(
            update={
                "reason": "exploration",
                "reason_detail": "Exploration slot to gather feedback on fresh content.",
            }
        )
        result.append(explored)
    return result


def remove_seen(
    items: list[RecommendationItem], seen_movie_ids: set[str]
) -> list[RecommendationItem]:
    return [item for item in items if item.movie_id not in seen_movie_ids]


def diversity_rerank(items: list[RecommendationItem], limit: int) -> list[RecommendationItem]:
    ranked = sorted(items, key=lambda item: item.score, reverse=True)
    selected: list[RecommendationItem] = []
    genre_counts: dict[str, int] = {}
    country_counts: dict[str, int] = {}

    while ranked and len(selected) < limit:
        best_index = 0
        best_score = float("-inf")
        for index, item in enumerate(ranked):
            diversity_penalty = _metadata_penalty(item, genre_counts, country_counts)
            adjusted_score = item.score - diversity_penalty
            if adjusted_score > best_score:
                best_score = adjusted_score
                best_index = index

        chosen = ranked.pop(best_index)
        selected.append(chosen)
        if chosen.movie:
            for genre in chosen.movie.genres:
                genre_counts[genre] = genre_counts.get(genre, 0) + 1
            for country in chosen.movie.countries:
                country_counts[country] = country_counts.get(country, 0) + 1

    return selected


def _metadata_penalty(
    item: RecommendationItem, genre_counts: dict[str, int], country_counts: dict[str, int]
) -> float:
    if not item.movie:
        return 0.0
    genre_penalty = sum(genre_counts.get(genre, 0) for genre in item.movie.genres[:3]) * 0.03
    country_penalty = (
        sum(country_counts.get(country, 0) for country in item.movie.countries[:2]) * 0.02
    )
    return genre_penalty + country_penalty
