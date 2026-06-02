from app.core.config import get_settings
from app.knowledge_graph.evidence import normalize_graph_score
from app.knowledge_graph.explanation_builder import build_evidence_explanation
from app.knowledge_graph.graph_builder import build_movie_knowledge_graph
from app.knowledge_graph.graph_reranker import _min_max_normalize, apply_graph_rag_rerank
from app.knowledge_graph.graph_retriever import retrieve_graph_evidence
from app.recommendation_service.service import _apply_graph_if_enabled
from app.recommendation_service.trace import create_trace
from app.shared.schemas import MovieMetadata, RecommendationItem


def test_graph_builder_creates_movie_genre_edges() -> None:
    store = build_movie_knowledge_graph(
        [MovieMetadata(movie_id="m1", slug="m1", title="M1", genres=["action"])]
    )

    assert store.attributes_for_movie("m1")["genre"] == {"action"}


def test_graph_retriever_returns_shared_genre_evidence() -> None:
    movies = [
        MovieMetadata(movie_id="history", slug="history", title="History", genres=["action"]),
        MovieMetadata(movie_id="candidate", slug="candidate", title="Candidate", genres=["action"]),
    ]
    store = build_movie_knowledge_graph(movies)

    result = retrieve_graph_evidence(store, ["candidate"], ["history"])["candidate"]

    assert result.graph_score == 0.4
    assert result.evidence[0].type == "genre"
    assert result.evidence[0].matched_from_movie_ids == ["history"]


def test_graph_score_normalized() -> None:
    assert normalize_graph_score(2.5) == 1.0
    assert normalize_graph_score(-1) == 0.0


def test_hybrid_score_uses_graph_score(monkeypatch) -> None:
    settings = get_settings()
    monkeypatch.setattr(settings, "rec_score_lightgcn_weight", 0.7)
    monkeypatch.setattr(settings, "rec_score_graph_weight", 0.2)
    monkeypatch.setattr(settings, "rec_score_diversity_weight", 0.1)
    item = RecommendationItem(
        movie_id="candidate",
        score=0.5,
        reason="model_ranked",
        source="lightgcn",
        movie=MovieMetadata(
            movie_id="candidate",
            slug="candidate",
            title="Candidate",
            genres=["action"],
        ),
    )
    history = [
        MovieMetadata(movie_id="history", slug="history", title="History", genres=["action"])
    ]

    reranked = apply_graph_rag_rerank([item], history)

    assert reranked[0].graph_score == 0.4
    assert reranked[0].score == 0.7 * 0.5 + 0.2 * 0.4 + 0.1 * 1.0


def test_lightgcn_score_normalized_before_blend(monkeypatch) -> None:
    settings = get_settings()
    monkeypatch.setattr(settings, "rec_score_lightgcn_weight", 1.0)
    monkeypatch.setattr(settings, "rec_score_graph_weight", 0.0)
    monkeypatch.setattr(settings, "rec_score_diversity_weight", 0.0)
    items = [
        RecommendationItem(
            movie_id="low",
            score=100,
            reason="model",
            source="lightgcn",
            movie=MovieMetadata(movie_id="low", slug="low", title="Low"),
        ),
        RecommendationItem(
            movie_id="high",
            score=200,
            reason="model",
            source="lightgcn",
            movie=MovieMetadata(movie_id="high", slug="high", title="High"),
        ),
    ]

    reranked = apply_graph_rag_rerank(items, history_movies=[])

    assert {item.movie_id: item.score for item in reranked} == {"low": 0.0, "high": 1.0}


def test_hybrid_score_no_divide_by_zero() -> None:
    assert _min_max_normalize([3.0, 3.0]) == [0.5, 0.5]


def test_graph_score_can_affect_ranking(monkeypatch) -> None:
    settings = get_settings()
    monkeypatch.setattr(settings, "rec_score_lightgcn_weight", 0.0)
    monkeypatch.setattr(settings, "rec_score_graph_weight", 1.0)
    monkeypatch.setattr(settings, "rec_score_diversity_weight", 0.0)
    items = [
        RecommendationItem(
            movie_id="plain",
            score=0.9,
            reason="model",
            source="lightgcn",
            movie=MovieMetadata(movie_id="plain", slug="plain", title="Plain"),
        ),
        RecommendationItem(
            movie_id="matched",
            score=0.1,
            reason="model",
            source="lightgcn",
            movie=MovieMetadata(
                movie_id="matched", slug="matched", title="Matched", genres=["action"]
            ),
        ),
    ]
    history = [
        MovieMetadata(movie_id="history", slug="history", title="History", genres=["action"])
    ]

    reranked = apply_graph_rag_rerank(items, history)

    assert reranked[0].movie_id == "matched"


def test_explanation_uses_only_evidence() -> None:
    movies = [
        MovieMetadata(movie_id="history", slug="history", title="History", genres=["action"]),
        MovieMetadata(movie_id="candidate", slug="candidate", title="Candidate", genres=["action"]),
    ]
    store = build_movie_knowledge_graph(movies)
    evidence = retrieve_graph_evidence(store, ["candidate"], ["history"])["candidate"]

    explanation = build_evidence_explanation(evidence)

    assert "action" in explanation
    assert "history" in explanation
    assert "comedy" not in explanation


def test_response_keeps_backward_compatibility() -> None:
    item = RecommendationItem(movie_id="m1", score=1, reason="x", source="test")

    data = item.model_dump()

    assert data["movie_id"] == "m1"
    assert data["evidence"] == []


def test_graph_failure_falls_back_to_lightgcn(monkeypatch) -> None:
    settings = get_settings()
    monkeypatch.setattr(settings, "graph_rag_enabled", True)
    monkeypatch.setattr(
        "app.recommendation_service.service.apply_graph_rag_rerank",
        lambda items, history: (_ for _ in ()).throw(RuntimeError("graph down")),
    )
    items = [RecommendationItem(movie_id="m1", score=1, reason="model_ranked", source="lightgcn")]
    trace = create_trace("u1", "req-1")

    result = _apply_graph_if_enabled(items, history=[], trace=trace)

    assert result == items
    assert trace.fallback_used is True
