import random

import pandas as pd


def popular_movies_baseline(train: pd.DataFrame, k: int) -> list[str]:
    if train.empty:
        return []
    ranked = (
        train.groupby("movie_id")["score"]
        .sum()
        .sort_values(ascending=False)
        .head(k)
        .index.astype(str)
        .tolist()
    )
    return ranked


def random_movies_baseline(movie_ids: list[str], k: int, seed: int = 0) -> list[str]:
    rng = random.Random(seed)
    candidates = list(movie_ids)
    rng.shuffle(candidates)
    return candidates[:k]


def genre_based_baseline(
    train: pd.DataFrame,
    user_id: str,
    movie_genres: dict[str, list[str]],
    k: int,
) -> list[str]:
    user_movies = train[train["user_id"].astype(str) == user_id]["movie_id"].astype(str).tolist()
    preferred_genres: set[str] = set()
    for movie_id in user_movies:
        preferred_genres.update(movie_genres.get(movie_id, []))
    if not preferred_genres:
        return []

    scored: list[tuple[str, int]] = []
    seen = set(user_movies)
    for movie_id, genres in movie_genres.items():
        if movie_id in seen:
            continue
        overlap = len(preferred_genres & set(genres))
        if overlap:
            scored.append((movie_id, overlap))
    return [
        movie_id
        for movie_id, _ in sorted(scored, key=lambda item: item[1], reverse=True)[:k]
    ]

