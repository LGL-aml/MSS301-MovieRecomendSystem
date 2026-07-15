import logging

from fastapi import FastAPI
from sqlalchemy import text
from starlette.responses import JSONResponse, Response

from app.core.auth import security_config_errors
from app.core.config import get_settings
from app.core.database import SessionLocal, create_all_tables
from app.core.logging import configure_logging
from app.core.metrics import metrics_response
from app.core.middleware import AuthAndRateLimitMiddleware
from app.core.rate_limit import create_rate_limiter, redis_required_for_rate_limit
from app.event_service.router import router as event_router
from app.knowledge_graph import models as kg_models  # noqa: F401
from app.knowledge_graph.graph_store import InMemoryGraphStore, PostgresGraphStore
from app.model_serving_service import models as model_models  # noqa: F401
from app.model_serving_service.model_registry import model_registry
from app.model_serving_service.router import router as model_router
from app.recommendation_service import online_models  # noqa: F401
from app.recommendation_service.cache import recommendation_cache, redis_required_for_cache
from app.recommendation_service.online_router import router as online_feedback_router
from app.recommendation_service.router import router as recommendation_router

logger = logging.getLogger(__name__)


def configure_otel(app: FastAPI) -> None:
    try:
        import os

        from opentelemetry import trace
        from opentelemetry.exporter.otlp.proto.grpc.trace_exporter import OTLPSpanExporter
        from opentelemetry.instrumentation.fastapi import FastAPIInstrumentor
        from opentelemetry.sdk.resources import SERVICE_NAME, Resource
        from opentelemetry.sdk.trace import TracerProvider
        from opentelemetry.sdk.trace.export import BatchSpanProcessor

        otel_endpoint = os.getenv("OTEL_EXPORTER_OTLP_ENDPOINT")
        if not otel_endpoint:
            return

        resource = Resource(attributes={
            SERVICE_NAME: os.getenv("OTEL_SERVICE_NAME", "recommendation-service")
        })
        provider = TracerProvider(resource=resource)
        processor = BatchSpanProcessor(OTLPSpanExporter(endpoint=otel_endpoint, insecure=True))
        provider.add_span_processor(processor)
        trace.set_tracer_provider(provider)

        FastAPIInstrumentor.instrument_app(app)
    except Exception as e:
        import logging
        logging.getLogger(__name__).warning(f"Failed to configure OpenTelemetry: {e}")


def create_app() -> FastAPI:
    configure_logging()
    app = FastAPI(title="LauPhim Recommendation Backend", version="0.1.0")
    app.add_middleware(AuthAndRateLimitMiddleware)
    configure_otel(app)

    @app.on_event("startup")
    def on_startup() -> None:
        create_all_tables()
        settings = get_settings()
        if not settings.reco_autoload_model:
            logger.info("RECO_AUTOLOAD_MODEL=false — skipping model registry load")
            return
        loaded = model_registry.try_reload()
        if loaded:
            logger.info(
                "Loaded active model version=%s dataset=%s",
                loaded.model_version,
                loaded.dataset_version,
            )
        else:
            logger.warning("No active model — using fallbacks (readyz degraded)")

    @app.get("/health")
    def health() -> dict[str, str]:
        return {"status": "ok"}

    @app.get("/livez")
    def livez() -> dict[str, str]:
        return {"status": "ok"}

    @app.get("/readyz")
    def readyz():
        checks = {
            "db": _db_check(),
            "model": _model_check(),
            "cache": _cache_check(),
            "rate_limit": _rate_limit_check(),
            "graph": _graph_check(),
            "security": _security_check(),
        }
        if checks["db"] != "ok":
            return JSONResponse({"status": "not_ready", "checks": checks}, status_code=503)
        critical_failed = (
            checks["cache"] == "error"
            or checks["rate_limit"] == "error"
            or checks["graph"] == "error"
            or checks["security"] != "ok"
        )
        if critical_failed:
            return JSONResponse({"status": "not_ready", "checks": checks}, status_code=503)
        if checks["model"] == "fallback_available":
            return {"status": "degraded", "checks": checks}
        return {"status": "ready", "checks": checks}

    @app.get("/metrics")
    def metrics() -> Response:
        body, media_type = metrics_response()
        return Response(content=body, media_type=media_type)

    app.include_router(event_router)
    app.include_router(model_router)
    app.include_router(recommendation_router)
    app.include_router(online_feedback_router)
    return app


app = create_app()


def _db_check() -> str:
    try:
        with SessionLocal() as db:
            db.execute(text("select 1"))
        return "ok"
    except Exception:
        return "error"


def _model_check() -> str:
    return "ok" if model_registry.model else "fallback_available"


def _cache_check() -> str:
    settings = get_settings()
    if not settings.recommender_cache_enabled:
        return "disabled"
    if redis_required_for_cache():
        return "error"
    try:
        return "ok" if recommendation_cache.health_check() else "error"
    except Exception:
        return "error"


def _rate_limit_check() -> str:
    settings = get_settings()
    if not settings.recommender_rate_limit_enabled:
        return "disabled"
    if redis_required_for_rate_limit():
        return "error"
    try:
        return "ok" if create_rate_limiter().health_check() else "error"
    except Exception:
        return "error"


def _graph_check() -> str:
    settings = get_settings()
    if not settings.graph_rag_enabled:
        return "disabled"
    try:
        if settings.knowledge_graph_backend == "postgres":
            return "ok" if PostgresGraphStore().health_check() else "error"
        if settings.app_env.lower() in {"staging", "production"}:
            return "error"
        return "ok" if InMemoryGraphStore().health_check() else "error"
    except Exception:
        return "error"


def _security_check() -> str:
    errors = security_config_errors(get_settings())
    return "ok" if not errors else "invalid_config"
