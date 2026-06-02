from app.core.config import get_settings
from app.knowledge_graph.explanation_builder import build_evidence_explanation
from app.knowledge_graph.graph_builder import build_movie_knowledge_graph
from app.knowledge_graph.graph_retriever import retrieve_graph_evidence
from app.knowledge_graph.graph_store import PostgresGraphStore
from app.shared.schemas import MovieMetadata, RecommendationItem


def apply_graph_rag_rerank(
    items: list[RecommendationItem],
    history_movies: list[MovieMetadata],
) -> list[RecommendationItem]:
    if not items:
        return items
    settings = get_settings()
    if settings.knowledge_graph_backend == "postgres":
        store = PostgresGraphStore()
        graph_version = store.get_active_graph_version_sync() or settings.graph_version
    else:
        movies = [item.movie for item in items if item.movie] + history_movies
        store = build_movie_knowledge_graph(movies)
        graph_version = None
    history_ids = [movie.movie_id for movie in history_movies]
    evidence_by_movie = retrieve_graph_evidence(
        store=store,
        candidate_movie_ids=[item.movie_id for item in items],
        user_history_movie_ids=history_ids,
        graph_version=graph_version,
    )
    normalized_lightgcn_scores = _min_max_normalize([item.score for item in items])

    reranked: list[RecommendationItem] = []
    for index, item in enumerate(items):
        graph_evidence = evidence_by_movie.get(item.movie_id)
        graph_score = graph_evidence.graph_score if graph_evidence else 0.0
        diversity_score = 1.0 / (index + 1)
        final_score = (
            settings.rec_score_lightgcn_weight * normalized_lightgcn_scores[index]
            + settings.rec_score_graph_weight * graph_score
            + settings.rec_score_diversity_weight * diversity_score
        )
        explanation = build_evidence_explanation(graph_evidence) if graph_evidence else None
        reranked.append(
            RecommendationItem(
                movie_id=item.movie_id,
                score=final_score,
                reason=item.reason,
                source=f"{item.source}+graphrag",
                reason_detail=explanation or item.reason_detail,
                movie=item.movie,
                evidence=[evidence.to_dict() for evidence in graph_evidence.evidence]
                if graph_evidence
                else [],
                graph_score=graph_score,
            )
        )
    return sorted(reranked, key=lambda item: item.score, reverse=True)


def _min_max_normalize(scores: list[float]) -> list[float]:
    if not scores:
        return []
    min_score = min(scores)
    max_score = max(scores)
    if max_score == min_score:
        return [0.5 for _ in scores]
    span = max_score - min_score
    return [(score - min_score) / span for score in scores]
