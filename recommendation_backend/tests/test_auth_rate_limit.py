import logging

from fastapi import FastAPI
from fastapi.testclient import TestClient

from app.core.auth import is_auth_enabled, security_config_errors
from app.core.config import get_settings
from app.core.middleware import AuthAndRateLimitMiddleware


def _test_app() -> FastAPI:
    app = FastAPI()
    app.add_middleware(AuthAndRateLimitMiddleware)

    @app.get("/private")
    def private() -> dict[str, str]:
        return {"ok": "true"}

    @app.get("/health")
    def health() -> dict[str, str]:
        return {"status": "ok"}

    return app


def test_auth_required_when_enabled(monkeypatch) -> None:
    settings = get_settings()
    monkeypatch.setattr(settings, "recommender_auth_enabled", True)
    monkeypatch.setattr(settings, "recommender_api_token", "secret")

    response = TestClient(_test_app()).get("/private")

    assert response.status_code == 401


def test_auth_skipped_when_disabled(monkeypatch) -> None:
    settings = get_settings()
    monkeypatch.setattr(settings, "recommender_auth_enabled", False)
    monkeypatch.setattr(settings, "recommender_rate_limit_enabled", False)

    response = TestClient(_test_app()).get("/private")

    assert response.status_code == 200


def test_invalid_token_returns_401(monkeypatch) -> None:
    settings = get_settings()
    monkeypatch.setattr(settings, "recommender_auth_enabled", True)
    monkeypatch.setattr(settings, "recommender_api_token", "secret")

    response = TestClient(_test_app()).get("/private", headers={"Authorization": "Bearer wrong"})

    assert response.status_code == 401


def test_rate_limit_returns_429(monkeypatch) -> None:
    settings = get_settings()
    monkeypatch.setattr(settings, "recommender_auth_enabled", False)
    monkeypatch.setattr(settings, "recommender_rate_limit_enabled", True)
    monkeypatch.setattr(settings, "recommender_rate_limit_per_minute", 1)
    client = TestClient(_test_app())

    assert client.get("/private").status_code == 200
    assert client.get("/private").status_code == 429


def test_staging_requires_auth_by_default(monkeypatch) -> None:
    settings = get_settings()
    monkeypatch.setattr(settings, "app_env", "staging")
    monkeypatch.setattr(settings, "recommender_auth_enabled", False)

    assert is_auth_enabled(settings) is True


def test_change_me_token_invalid_in_staging(monkeypatch) -> None:
    settings = get_settings()
    monkeypatch.setattr(settings, "app_env", "staging")
    monkeypatch.setattr(settings, "recommender_auth_enabled", False)
    monkeypatch.setattr(settings, "recommender_api_token", "change-me")

    assert security_config_errors(settings)


def test_rate_limit_not_bypassable_by_changing_user_id(monkeypatch) -> None:
    settings = get_settings()
    monkeypatch.setattr(settings, "app_env", "development")
    monkeypatch.setattr(settings, "recommender_auth_enabled", False)
    monkeypatch.setattr(settings, "recommender_rate_limit_enabled", True)
    monkeypatch.setattr(settings, "recommender_rate_limit_per_minute", 1)
    client = TestClient(_test_app())

    assert client.get("/private?user_id=u1").status_code == 200
    assert client.get("/private?user_id=u2").status_code == 429


def test_token_not_logged(monkeypatch, caplog) -> None:
    settings = get_settings()
    monkeypatch.setattr(settings, "recommender_auth_enabled", True)
    monkeypatch.setattr(settings, "recommender_api_token", "secret-token")
    caplog.set_level(logging.INFO)

    response = TestClient(_test_app()).get(
        "/private",
        headers={"Authorization": "Bearer secret-token"},
    )

    assert response.status_code == 200
    assert "secret-token" not in caplog.text
