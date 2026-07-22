import logging
from time import perf_counter

from sqlalchemy.orm import Session

from app.core.config import get_settings
from app.core.metrics import (
    recommendation_cache_hit_total,
    recommendation_cache_miss_total,
    recommendation_empty_result_total,
    recommendation_fallback_total,
    recommendation_filter_drop_total,
    recommendation_graph_latency_seconds,
    recommendation_telemetry_drop_total,
)
from app.event_service.repository import (
    count_positive_events,
    get_blocked_movie_ids,
    get_seen_movie_ids,
    get_user_history,
)
from app.knowledge_graph.graph_reranker import apply_graph_rag_rerank
from app.model_serving_service.model_registry import model_registry
from app.model_serving_service.service import score_candidates
from app.recommendation_service.cache import recommendation_cache, recommendation_cache_key
from app.recommendation_service.candidate_generators import (
    content_based_candidates,
    covisitation_candidates,
    latest_candidates,
    trending_candidates,
)
from app.recommendation_service.experiments import assign_variant, exploration_allowed
from app.recommendation_service.filters import apply_production_filters
from app.recommendation_service.online_repository import (
    get_fatigued_movie_ids,
    log_impressions_for_response,
)
from app.recommendation_service.reranker import apply_exploration, diversity_rerank, sort_and_limit
from app.recommendation_service.trace import RecommendationTrace, create_trace
from app.shared.movie_client import PhimApiClient
from app.shared.schemas import MovieMetadata, RecommendationItem, RecommendationResponse

logger = logging.getLogger(__name__)


def _safe_log_impressions(db: Session | None, response: RecommendationResponse) -> None:
    if db is None:
        return
    try:
        log_impressions_for_response(db, response)
    except Exception as exc:
        recommendation_telemetry_drop_total.labels(event_type="served").inc(
            len(response.items)
        )
        logger.warning("Failed to log recommendation impressions: %s", exc)


def _cache_hit_response(
    cached: RecommendationResponse,
    trace: RecommendationTrace,
) -> RecommendationResponse:
    """Return a fresh delivery trace without destroying cached decision metadata."""
    response = cached.model_copy(deep=True)
    decision_trace = dict(response.trace or {})
    delivery_trace = trace.finish()
    for key in (
        "request_id",
        "route_type",
        "user_id",
        "model_version",
        "dataset_version",
        "graph_version",
        "experiment_id",
        "experiment_variant",
        "latency_ms",
    ):
        decision_trace[key] = delivery_trace.get(key)
    decision_trace["cache_hit"] = True
    response.trace = decision_trace
    return response


def home_recommendations(
    db: Session,
    user_id: str,
    limit: int = 20,
    request_id: str | None = None,
) -> RecommendationResponse:
    settings = get_settings()
    trace = create_trace(user_id=user_id, request_id=request_id)
    trace.experiment_id = (
        settings.reco_experiment_name if settings.reco_experiment_enabled else None
    )
    trace.experiment_variant = assign_variant(user_id)
    user_event_version = recommendation_cache.get_user_event_version_sync(user_id)
    cache_key = recommendation_cache_key(
        user_id=user_id,
        model_version=trace.model_version,
        graph_version=trace.graph_version,
        user_event_version=user_event_version,
        limit=limit,
    )
    if settings.recommender_cache_enabled:
        cached = recommendation_cache.get_sync(cache_key)
        if cached is not None:
            recommendation_cache_hit_total.labels(route="home").inc()
            cached = _cache_hit_response(cached, trace)
            logger.info("recommendation_trace", extra={"request_id": trace.request_id})
            _safe_log_impressions(db, cached)
            return cached
        recommendation_cache_miss_total.labels(route="home").inc()

    history = get_user_history(db, user_id, limit=100)
    seen_movie_ids = get_seen_movie_ids(db, user_id) | get_blocked_movie_ids(db, user_id)
    fatigued_movie_ids = get_fatigued_movie_ids(
        db,
        user_id,
        threshold=settings.reco_fatigue_impressions_threshold,
        window_days=settings.reco_fatigue_window_days,
    )
    if fatigued_movie_ids:
        seen_movie_ids |= fatigued_movie_ids
        trace.filters_applied.append("fatigue")
    positive_count = count_positive_events(db, user_id)

    if positive_count == 0:
        items = _items_from_movies(
            trending_candidates(db, limit=limit),
            "trending_fallback",
            "event_stats",
        )
        trace.candidate_sources.extend(["event_stats", "latest"])
        trace.fallback_used = True
        recommendation_fallback_total.labels(route="home", reason="cold_start").inc()
        trace.num_candidates_before_filter = len(items)
        filtered = _filter_or_safe_fallback(items, seen_movie_ids, limit, trace)
        trace.filters_applied.extend(["watched", "availability", "metadata", "duplicate"])
        trace.num_candidates_after_filter = len(filtered)
        ranked_items = diversity_rerank(filtered, limit)
        ranked_items = _apply_graph_if_enabled(ranked_items, history, trace)
        ranked_items = _explore_if_enabled(ranked_items, filtered, trace)
        response = RecommendationResponse(
            user_id=user_id,
            items=ranked_items[:limit],
            trace=trace.finish(),
        )
        _record_empty_if_needed("home", response)
        _cache_response(cache_key, response)
        _safe_log_impressions(db, response)
        return response

    if positive_count < settings.recommendation_min_model_events:
        candidates = content_based_candidates(history, limit=limit * 2)
        items = _items_from_movies(candidates, "content_based_history", "phimapi")
        trace.candidate_sources.append("content_based_history")
        trace.fallback_used = True
        recommendation_fallback_total.labels(route="home", reason="low_history").inc()
        trace.num_candidates_before_filter = len(items)
        filtered = _filter_or_safe_fallback(items, seen_movie_ids, limit, trace)
        trace.filters_applied.extend(["watched", "availability", "metadata", "duplicate"])
        trace.num_candidates_after_filter = len(filtered)
        ranked_items = diversity_rerank(filtered, limit)
        ranked_items = _apply_graph_if_enabled(ranked_items, history, trace)
        ranked_items = _explore_if_enabled(ranked_items, filtered, trace)
        response = RecommendationResponse(
            user_id=user_id,
            items=ranked_items[:limit],
            trace=trace.finish(),
        )
        _record_empty_if_needed("home", response)
        _cache_response(cache_key, response)
        _safe_log_impressions(db, response)
        return response

    candidates = _candidate_pool(db, history, limit=limit * 4)
    trace.candidate_sources.extend(
        ["content_based_history", "covisitation", "trending", "latest"]
    )
    candidate_ids = [movie.movie_id for movie in candidates]
    enrichment_limit = min(max(limit * 5, 50), 250)
    model_items = score_candidates(user_id, candidate_ids, limit=enrichment_limit)
    model = model_registry.model
    if model and user_id in model.user_mapping:
        # Always score the in-model catalog for warm users so warm path
        # does not depend on PhimAPI ID overlap with the trained movie set.
        catalog_ids = list(model.movie_mapping.keys())
        catalog_items = score_candidates(user_id, catalog_ids, limit=enrichment_limit)
        by_id = {item.movie_id: item for item in model_items}
        for item in catalog_items:
            existing = by_id.get(item.movie_id)
            if existing is None or item.score > existing.score:
                by_id[item.movie_id] = item
        model_items = sorted(by_id.values(), key=lambda item: item.score, reverse=True)
        model_items = model_items[:enrichment_limit]
        if catalog_items and "model_catalog" not in trace.candidate_sources:
            trace.candidate_sources.append("model_catalog")
    if model_items:
        movie_by_id = {movie.movie_id: movie for movie in candidates}
        missing_ids = [item.movie_id for item in model_items if item.movie_id not in movie_by_id]
        if missing_ids:
            movie_by_id.update(PhimApiClient().movie_details(missing_ids))
        ranked = [
            RecommendationItem(
                movie_id=item.movie_id,
                score=item.score,
                reason="model_ranked",
                source=item.source,
                reason_detail="Ranked by LightGCN from this user's interaction pattern.",
                movie=movie_by_id.get(item.movie_id) or _stub_movie(item.movie_id),
            )
            for item in model_items
        ]
    else:
        ranked = _items_from_movies(candidates, "content_based_fallback", "phimapi")
        trace.fallback_used = True
        recommendation_fallback_total.labels(route="home", reason="model_unavailable").inc()

    trace.num_candidates_before_filter = len(ranked)
    filtered = _filter_or_safe_fallback(ranked, seen_movie_ids, limit, trace)
    trace.filters_applied.extend(["watched", "availability", "metadata", "duplicate"])
    trace.num_candidates_after_filter = len(filtered)
    ranked_items = diversity_rerank(filtered, limit)
    ranked_items = _apply_graph_if_enabled(ranked_items, history, trace)
    ranked_items = _explore_if_enabled(ranked_items, filtered, trace)
    response = RecommendationResponse(
        user_id=user_id,
        items=ranked_items[:limit],
        trace=trace.finish(),
    )
    _record_empty_if_needed("home", response)
    _cache_response(cache_key, response)
    _safe_log_impressions(db, response)
    return response


def trending_recommendations(
    db: Session,
    limit: int = 20,
    window_days: int = 7,
    request_id: str | None = None,
) -> RecommendationResponse:
    trace = create_trace(request_id=request_id, route_type="trending")
    items = _items_from_movies(
        trending_candidates(db, limit=limit, window_days=window_days),
        "trending",
        "event_stats",
    )
    trace.candidate_sources.append("event_stats")
    trace.num_candidates_before_filter = len(items)
    filtered = _filter_or_safe_fallback(items, set(), limit, trace)
    trace.filters_applied.extend(["availability", "metadata", "duplicate"])
    trace.num_candidates_after_filter = len(filtered)
    response = RecommendationResponse(items=sort_and_limit(filtered, limit), trace=trace.finish())
    _record_empty_if_needed("trending", response)
    _safe_log_impressions(db, response)
    return response


def similar_recommendations(
    movie_id: str,
    limit: int = 20,
    request_id: str | None = None,
) -> RecommendationResponse:
    settings = get_settings()
    trace = create_trace(request_id=request_id, route_type="similar")
    # Similar-by-movie is user-independent, so it caches extremely well and
    # shields PhimAPI from one metadata fan-out per detail-page view.
    cache_key = f"similar:{movie_id}:{trace.model_version or 'no_model'}:{limit}"
    if settings.recommender_cache_enabled:
        cached = recommendation_cache.get_sync(cache_key)
        if cached is not None:
            recommendation_cache_hit_total.labels(route="similar").inc()
            return _cache_hit_response(cached, trace)
        recommendation_cache_miss_total.labels(route="similar").inc()

    embedding_items = _similar_by_embeddings(movie_id, limit=limit * 2)
    if embedding_items:
        trace.candidate_sources.append("movie_embeddings")
        for item in embedding_items:
            if not item.reason_detail:
                item.reason_detail = "Similar by LightGCN movie embedding proximity."
        items = embedding_items
    else:
        client = PhimApiClient()
        movie = client.movie_detail(movie_id)
        candidates = []
        if movie:
            for genre in movie.genres[:2]:
                candidates.extend(client.movies_by_category(genre, limit=limit))
            for country in movie.countries[:1]:
                candidates.extend(client.movies_by_country(country, limit=limit))
        if not candidates:
            candidates = latest_candidates(limit=limit)
            trace.fallback_used = True
            trace.candidate_sources.append("latest")
        else:
            trace.candidate_sources.append("similar_movie_metadata")
            trace.fallback_used = True

        items = [
            item
            for item in _items_from_movies(candidates, "similar_movie_metadata", "phimapi")
            if item.movie_id != movie_id
        ]

    trace.num_candidates_before_filter = len(items)
    filtered = _filter_or_safe_fallback(items, {movie_id}, limit, trace)
    trace.filters_applied.extend(["watched", "availability", "metadata", "duplicate"])
    trace.num_candidates_after_filter = len(filtered)
    response = RecommendationResponse(items=sort_and_limit(filtered, limit), trace=trace.finish())
    _record_empty_if_needed("similar", response)
    if response.items:
        _cache_response(cache_key, response)
    return response


def rerank(
    user_id: str,
    candidate_movie_ids: list[str],
    limit: int = 20,
    request_id: str | None = None,
) -> RecommendationResponse:
    trace = create_trace(user_id=user_id, request_id=request_id, route_type="rerank")
    trace.candidate_sources.append("lightgcn")
    model_items = score_candidates(user_id, candidate_movie_ids)
    model_items = model_items[: min(max(limit * 3, limit), 100)]
    if model_items:
        enriched = _enrich_model_items(model_items)
        trace.num_candidates_before_filter = len(enriched)
        filtered = _filter_or_safe_fallback(enriched, set(), limit, trace)
        trace.filters_applied.extend(["availability", "metadata", "duplicate"])
        trace.num_candidates_after_filter = len(filtered)
        response = RecommendationResponse(
            user_id=user_id,
            items=sort_and_limit(filtered, limit),
            trace=trace.finish(),
        )
        _record_empty_if_needed("rerank", response)
        return response

    fallback = [
        RecommendationItem(
            movie_id=movie_id,
            score=1.0 / (index + 1),
            reason="input_order",
            source="fallback",
        )
        for index, movie_id in enumerate(candidate_movie_ids)
    ]
    trace.fallback_used = True
    trace.candidate_sources.append("input_order")
    enriched_fallback = _enrich_model_items(fallback)
    trace.num_candidates_before_filter = len(enriched_fallback)
    filtered = _filter_or_safe_fallback(enriched_fallback, set(), limit, trace)
    trace.filters_applied.extend(["availability", "metadata", "duplicate"])
    trace.num_candidates_after_filter = len(filtered)
    response = RecommendationResponse(
        user_id=user_id,
        items=sort_and_limit(filtered, limit),
        trace=trace.finish(),
    )
    _record_empty_if_needed("rerank", response)
    return response


def _candidate_pool(db: Session, history: list, limit: int) -> list:
    movies = []
    quarter = max(1, limit // 4)
    movies.extend(content_based_candidates(history, limit=quarter))
    movies.extend(covisitation_candidates(db, history, limit=quarter))
    movies.extend(trending_candidates(db, limit=quarter))
    movies.extend(latest_candidates(limit=quarter))

    seen: set[str] = set()
    deduped = []
    for movie in movies:
        if movie.movie_id in seen:
            continue
        seen.add(movie.movie_id)
        deduped.append(movie)
    return deduped[:limit]


def _similar_by_embeddings(movie_id: str, limit: int) -> list[RecommendationItem]:
    model = model_registry.model
    if not model:
        return []
    seed_index = model.movie_mapping.get(movie_id)
    if seed_index is None:
        return []

    seed_vector = model.movie_embeddings[seed_index]
    scores = model.movie_embeddings @ seed_vector
    order = scores.argsort()[::-1]
    index_to_movie = {index: mid for mid, index in model.movie_mapping.items()}
    ranked_ids: list[str] = []
    for idx in order:
        movie_index = int(idx)
        if movie_index == seed_index:
            continue
        candidate_id = index_to_movie.get(movie_index)
        if not candidate_id:
            continue
        ranked_ids.append(candidate_id)
        if len(ranked_ids) >= limit:
            break

    if not ranked_ids:
        return []

    client = PhimApiClient()
    movie_by_id = client.movie_details(ranked_ids)
    model_name = model.model_name
    return [
        RecommendationItem(
            movie_id=candidate_id,
            score=float(scores[model.movie_mapping[candidate_id]]),
            reason="embedding_similar",
            source=model_name,
            reason_detail="Similar by LightGCN movie embedding proximity.",
            movie=movie_by_id.get(candidate_id) or _stub_movie(candidate_id),
        )
        for candidate_id in ranked_ids
    ]


def _stub_movie(movie_id: str) -> MovieMetadata:
    return MovieMetadata(movie_id=movie_id, slug=movie_id, title=movie_id)


def _items_from_movies(movies: list, reason: str, source: str) -> list[RecommendationItem]:
    return [
        RecommendationItem(
            movie_id=movie.movie_id,
            score=1.0 / (index + 1),
            reason=reason,
            source=source,
            reason_detail=_reason_detail(reason, movie),
            movie=movie,
        )
        for index, movie in enumerate(movies)
    ]


def _enrich_model_items(items: list[RecommendationItem]) -> list[RecommendationItem]:
    client = PhimApiClient()
    movie_by_id = client.movie_details(item.movie_id for item in items)
    return [
        RecommendationItem(
            movie_id=item.movie_id,
            score=item.score,
            reason=item.reason,
            source=item.source,
            reason_detail=item.reason_detail
            or "Ranked by the active model from user and movie embeddings.",
            movie=movie_by_id.get(item.movie_id),
        )
        for item in items
    ]


def _reason_detail(reason: str, movie: MovieMetadata) -> str:
    if reason == "trending_fallback":
        return "Recommended from trending interaction signals and latest movie fallback."
    if reason == "trending":
        return "Currently popular from collected interaction signals."
    if reason == "content_based_history":
        tags = ", ".join([*movie.genres[:2], *movie.countries[:1]])
        return f"Similar to this user's recent watch history via metadata: {tags}."
    if reason == "content_based_fallback":
        return "Model was unavailable, so metadata-based fallback was used."
    if reason == "similar_movie_metadata":
        tags = ", ".join([*movie.genres[:2], *movie.countries[:1]])
        return f"Similar movie candidate based on shared metadata: {tags}."
    return "Recommended by fallback ranking."


def _explore_if_enabled(
    ranked_items: list[RecommendationItem],
    pool: list[RecommendationItem],
    trace,
) -> list[RecommendationItem]:
    settings = get_settings()
    if not exploration_allowed(trace.experiment_variant):
        return ranked_items
    explored = apply_exploration(
        ranked_items,
        pool,
        epsilon=settings.reco_exploration_epsilon,
        seed=trace.request_id,
    )
    if any(item.reason == "exploration" for item in explored):
        if "exploration" not in trace.candidate_sources:
            trace.candidate_sources.append("exploration")
    return explored


def _apply_graph_if_enabled(
    items: list[RecommendationItem],
    history: list,
    trace,
) -> list[RecommendationItem]:
    settings = get_settings()
    if not settings.graph_rag_enabled:
        return items
    started = perf_counter()
    try:
        client = PhimApiClient()
        history_movie_ids = [event.movie_id for event in history if event.event_weight > 0][:20]
        history_movies = list(client.movie_details(history_movie_ids).values())
        graph_items = apply_graph_rag_rerank(items, history_movies)
        trace.candidate_sources.append("graphrag")
        trace.latency_ms["graph"] = round((perf_counter() - started) * 1000, 3)
        recommendation_graph_latency_seconds.observe(perf_counter() - started)
        return graph_items
    except Exception as exc:
        trace.latency_ms["graph"] = round((perf_counter() - started) * 1000, 3)
        recommendation_graph_latency_seconds.observe(perf_counter() - started)
        trace.fallback_used = True
        logger.warning("GraphRAG fallback used: %s", exc, extra={"request_id": trace.request_id})
        return items


def _cache_response(key: str, response: RecommendationResponse) -> None:
    settings = get_settings()
    if settings.recommender_cache_enabled:
        recommendation_cache.set_sync(key, response, settings.recommender_cache_ttl_seconds)


def _filter_or_safe_fallback(
    items: list[RecommendationItem],
    watched_movie_ids: set[str],
    limit: int,
    trace=None,
) -> list[RecommendationItem]:
    filtered = apply_production_filters(items, watched_movie_ids)
    dropped = max(0, len(items) - len(filtered))
    if dropped:
        recommendation_filter_drop_total.labels(filter_name="production").inc(dropped)
    if filtered:
        return filtered
    if trace:
        trace.fallback_used = True
        trace.candidate_sources.append("safe_latest_fallback")
    fallback_items = _items_from_movies(
        latest_candidates(limit=limit * 2),
        "safe_latest_fallback",
        "phimapi",
    )
    return apply_production_filters(fallback_items, watched_movie_ids)[:limit]


def _record_empty_if_needed(route: str, response: RecommendationResponse) -> None:
    if not response.items:
        recommendation_empty_result_total.labels(route=route).inc()
