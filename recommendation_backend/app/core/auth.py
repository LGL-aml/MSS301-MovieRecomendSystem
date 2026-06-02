import hashlib

from fastapi import Request

from app.core.config import Settings

PUBLIC_PATHS = {"/health", "/livez", "/readyz", "/metrics", "/openapi.json"}
PUBLIC_PREFIXES = ("/docs", "/redoc")
SECURE_ENVS = {"staging", "production"}
INVALID_TOKENS = {"", "change-me"}


def is_public_path(path: str, settings: Settings) -> bool:
    if path in PUBLIC_PATHS:
        return True
    if settings.app_env == "development" and path.startswith(PUBLIC_PREFIXES):
        return True
    return False


def is_authorized(request: Request, settings: Settings) -> bool:
    if not is_auth_enabled(settings):
        return True
    if not is_token_configured(settings):
        return False
    auth_header = request.headers.get("authorization", "")
    expected = f"Bearer {settings.recommender_api_token}"
    return auth_header == expected


def rate_limit_identity(request: Request) -> str:
    auth_header = request.headers.get("authorization")
    if auth_header:
        return f"token:{_hash_identity(auth_header)}"
    client_host = request.client.host if request.client else "unknown"
    return f"ip:{client_host}"


def is_auth_enabled(settings: Settings) -> bool:
    return settings.recommender_auth_enabled or settings.app_env.lower() in SECURE_ENVS


def is_token_configured(settings: Settings) -> bool:
    token = settings.recommender_api_token.strip()
    return token not in INVALID_TOKENS


def security_config_errors(settings: Settings) -> list[str]:
    if is_auth_enabled(settings) and not is_token_configured(settings):
        return ["RECOMMENDER_API_TOKEN must be set to a non-default value when auth is enabled"]
    return []


def _hash_identity(value: str) -> str:
    return hashlib.sha256(value.encode("utf-8")).hexdigest()[:16]
