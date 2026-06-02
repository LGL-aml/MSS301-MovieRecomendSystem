from app.knowledge_graph.schema import GraphEvidence


def build_evidence_explanation(graph_evidence: GraphEvidence) -> str | None:
    if not graph_evidence.evidence:
        return None
    evidence = graph_evidence.evidence[0]
    matched = ", ".join(evidence.matched_from_movie_ids[:3])
    return (
        f"Recommended because this movie shares {evidence.type} '{evidence.value}' "
        f"with movies from your history: {matched}."
    )

