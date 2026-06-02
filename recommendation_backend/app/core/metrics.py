from prometheus_client import CONTENT_TYPE_LATEST, Counter, Histogram, generate_latest

recommendation_request_total = Counter(
    "recommendation_request_total",
    "Total recommendation API requests",
    ["route", "status"],
)
recommendation_latency_seconds = Histogram(
    "recommendation_latency_seconds",
    "Recommendation API latency",
    ["route"],
)
recommendation_empty_result_total = Counter(
    "recommendation_empty_result_total",
    "Recommendation responses with empty item lists",
    ["route"],
)
recommendation_fallback_total = Counter(
    "recommendation_fallback_total",
    "Recommendation fallback usage",
    ["route", "reason"],
)
recommendation_cache_hit_total = Counter(
    "recommendation_cache_hit_total",
    "Recommendation cache hits",
    ["route"],
)
recommendation_cache_miss_total = Counter(
    "recommendation_cache_miss_total",
    "Recommendation cache misses",
    ["route"],
)
recommendation_graph_latency_seconds = Histogram(
    "recommendation_graph_latency_seconds",
    "GraphRAG latency",
)
recommendation_model_latency_seconds = Histogram(
    "recommendation_model_latency_seconds",
    "Model scoring latency",
)
recommendation_filter_drop_total = Counter(
    "recommendation_filter_drop_total",
    "Recommendation items dropped by filters",
    ["filter_name"],
)
recommendation_rate_limited_total = Counter(
    "recommendation_rate_limited_total",
    "Rate limited requests",
)
recommendation_auth_failed_total = Counter(
    "recommendation_auth_failed_total",
    "Failed auth requests",
)
recommendation_feedback_event_total = Counter(
    "recommendation_feedback_event_total",
    "Online feedback events",
    ["event_type"],
)
recommendation_impression_total = Counter(
    "recommendation_impression_total",
    "Recommendation impressions",
)


def metrics_response() -> tuple[bytes, str]:
    return generate_latest(), CONTENT_TYPE_LATEST
