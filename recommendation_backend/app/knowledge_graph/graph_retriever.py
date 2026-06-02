from app.knowledge_graph.evidence import ATTRIBUTE_WEIGHTS, normalize_graph_score
from app.knowledge_graph.graph_store import GraphStore
from app.knowledge_graph.schema import EvidenceItem, GraphEvidence


def retrieve_graph_evidence(
    store: GraphStore,
    candidate_movie_ids: list[str],
    user_history_movie_ids: list[str],
    graph_version: str | None = None,
) -> dict[str, GraphEvidence]:
    results: dict[str, GraphEvidence] = {}
    history_attributes = {
        movie_id: _attributes_for_movie(store, movie_id, graph_version)
        for movie_id in user_history_movie_ids
    }
    for candidate_id in candidate_movie_ids:
        candidate_attributes = _attributes_for_movie(store, candidate_id, graph_version)
        evidence_items: list[EvidenceItem] = []
        raw_score = 0.0
        for attr_type, values in candidate_attributes.items():
            for value in values:
                matched_from = [
                    movie_id
                    for movie_id, attrs in history_attributes.items()
                    if value in attrs.get(attr_type, set())
                ]
                if not matched_from:
                    continue
                weight = ATTRIBUTE_WEIGHTS.get(attr_type, 0.0)
                raw_score += weight
                evidence_items.append(
                    EvidenceItem(
                        type=attr_type,
                        value=value,
                        matched_from_movie_ids=matched_from,
                        weight=weight,
                    )
                )
        results[candidate_id] = GraphEvidence(
            movie_id=candidate_id,
            graph_score=normalize_graph_score(raw_score),
            evidence=evidence_items,
        )
    return results


def _attributes_for_movie(
    store: GraphStore,
    movie_id: str,
    graph_version: str | None,
) -> dict[str, set[str]]:
    if hasattr(store, "attributes_for_movie"):
        return store.attributes_for_movie(movie_id)
    return store.get_movie_neighbors_sync(movie_id, graph_version)
