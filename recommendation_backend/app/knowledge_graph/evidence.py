ATTRIBUTE_WEIGHTS = {
    "genre": 0.4,
    "actor": 0.3,
    "director": 0.2,
    "country": 0.1,
    "year": 0.1,
    "tag": 0.1,
}


def normalize_graph_score(raw_score: float) -> float:
    return max(0.0, min(raw_score, 1.0))

