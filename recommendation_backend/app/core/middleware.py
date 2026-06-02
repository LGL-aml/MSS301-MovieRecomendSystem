from time import perf_counter
from uuid import uuid4

from fastapi import Request
from starlette.middleware.base import BaseHTTPMiddleware
from starlette.responses import JSONResponse, Response

from app.core.auth import is_authorized, is_public_path, rate_limit_identity
from app.core.config import get_settings
from app.core.metrics import (
    recommendation_auth_failed_total,
    recommendation_latency_seconds,
    recommendation_rate_limited_total,
    recommendation_request_total,
)
from app.core.rate_limit import create_rate_limiter


class AuthAndRateLimitMiddleware(BaseHTTPMiddleware):
    def __init__(self, app):
        super().__init__(app)
        self.rate_limiter = create_rate_limiter()

    async def dispatch(self, request: Request, call_next) -> Response:
        settings = get_settings()
        request_id = request.headers.get("x-request-id") or str(uuid4())
        request.state.request_id = request_id
        route_group = request.url.path.split("/", 2)[1] or "root"
        started = perf_counter()
        if is_public_path(request.url.path, settings):
            response = await call_next(request)
            response.headers["x-request-id"] = request_id
            _record_request(route_group, response.status_code, started)
            return response

        if not is_authorized(request, settings):
            recommendation_auth_failed_total.inc()
            _record_request(route_group, 401, started)
            return JSONResponse({"detail": "UNAUTHORIZED"}, status_code=401)

        if settings.recommender_rate_limit_enabled:
            identity = rate_limit_identity(request)
            if not self.rate_limiter.allow(identity, route_group):
                recommendation_rate_limited_total.inc()
                _record_request(route_group, 429, started)
                return JSONResponse({"detail": "RATE_LIMIT_EXCEEDED"}, status_code=429)

        response = await call_next(request)
        response.headers["x-request-id"] = request_id
        _record_request(route_group, response.status_code, started)
        return response


def _record_request(route_group: str, status_code: int, started: float) -> None:
    status = str(status_code)
    recommendation_request_total.labels(route=route_group, status=status).inc()
    recommendation_latency_seconds.labels(route=route_group).observe(perf_counter() - started)
