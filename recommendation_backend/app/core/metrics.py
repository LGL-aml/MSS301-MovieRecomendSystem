from prometheus_client import CONTENT_TYPE_LATEST, Counter, Gauge, Histogram, generate_latest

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
    "Recommendation viewport exposures (legacy metric name)",
)
recommendation_delivery_event_total = Counter(
    "recommendation_delivery_event_total",
    "Recommendation delivery telemetry split by served and exposed",
    ["event_type"],
)
recommendation_telemetry_duplicate_total = Counter(
    "recommendation_telemetry_duplicate_total",
    "Duplicate recommendation telemetry events ignored by idempotency key",
    ["event_type"],
)
recommendation_telemetry_drop_total = Counter(
    "recommendation_telemetry_drop_total",
    "Recommendation telemetry events that could not be persisted",
    ["event_type"],
)
recommendation_model_trained_timestamp = Gauge(
    "recommendation_model_trained_timestamp",
    "Unix timestamp of when the active model was trained (0 = unknown). "
    "Alert on time() - this to detect stale models.",
)
recommendation_model_ready = Gauge(
    "recommendation_model_ready",
    "Whether a production-loadable recommendation model is active (1=yes, 0=no)",
)


def metrics_response() -> tuple[bytes, str]:
    return generate_latest(), CONTENT_TYPE_LATEST
