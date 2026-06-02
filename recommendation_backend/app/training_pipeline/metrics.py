import math
from collections.abc import Sequence


def hit_rate_at_k(recommended: Sequence[str], relevant: set[str], k: int) -> float:
    if not relevant:
        return 0.0
    return 1.0 if set(recommended[:k]) & relevant else 0.0


def ndcg_at_k(recommended: Sequence[str], relevant: set[str], k: int) -> float:
    if not relevant:
        return 0.0
    dcg = 0.0
    for index, item in enumerate(recommended[:k], start=1):
        if item in relevant:
            dcg += 1.0 / math.log2(index + 1)
    ideal_hits = min(len(relevant), k)
    ideal_dcg = sum(1.0 / math.log2(index + 1) for index in range(1, ideal_hits + 1))
    return dcg / ideal_dcg if ideal_dcg else 0.0


def recall_at_k(recommended: Sequence[str], relevant: set[str], k: int) -> float:
    if not relevant:
        return 0.0
    return len(set(recommended[:k]) & relevant) / len(relevant)


def precision_at_k(recommended: Sequence[str], relevant: set[str], k: int) -> float:
    if k <= 0:
        return 0.0
    return len(set(recommended[:k]) & relevant) / k


def coverage(recommended_lists: Sequence[Sequence[str]], catalog_size: int) -> float:
    if catalog_size <= 0:
        return 0.0
    unique_recommended = {item for recs in recommended_lists for item in recs}
    return len(unique_recommended) / catalog_size


def popularity_bias(
    recommended_lists: Sequence[Sequence[str]], popularity_by_item: dict[str, float]
) -> float:
    scores = [
        popularity_by_item.get(item, 0.0)
        for recs in recommended_lists
        for item in recs
    ]
    if not scores:
        return 0.0
    max_popularity = max(popularity_by_item.values(), default=1.0) or 1.0
    return sum(scores) / len(scores) / max_popularity


def aggregate_ranking_metrics(
    recommendations_by_user: dict[str, list[str]],
    relevant_by_user: dict[str, set[str]],
    k: int,
    catalog_size: int,
    popularity_by_item: dict[str, float],
) -> dict[str, float]:
    users = sorted(relevant_by_user)
    if not users:
        return {
            f"hr@{k}": 0.0,
            f"ndcg@{k}": 0.0,
            f"recall@{k}": 0.0,
            f"precision@{k}": 0.0,
            "coverage": 0.0,
            "popularity_bias": 0.0,
        }

    rec_lists = [recommendations_by_user.get(user, []) for user in users]
    return {
        f"hr@{k}": sum(
            hit_rate_at_k(recommendations_by_user.get(user, []), relevant_by_user[user], k)
            for user in users
        )
        / len(users),
        f"ndcg@{k}": sum(
            ndcg_at_k(recommendations_by_user.get(user, []), relevant_by_user[user], k)
            for user in users
        )
        / len(users),
        f"recall@{k}": sum(
            recall_at_k(recommendations_by_user.get(user, []), relevant_by_user[user], k)
            for user in users
        )
        / len(users),
        f"precision@{k}": sum(
            precision_at_k(recommendations_by_user.get(user, []), relevant_by_user[user], k)
            for user in users
        )
        / len(users),
        "coverage": coverage(rec_lists, catalog_size),
        "popularity_bias": popularity_bias(rec_lists, popularity_by_item),
    }

