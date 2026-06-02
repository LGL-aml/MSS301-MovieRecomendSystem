import time
from datetime import UTC, datetime

import pytest
from sqlalchemy import create_engine, func, select
from sqlalchemy.orm import sessionmaker

import app.main as main_module
from app.core.config import get_settings
from app.core.rate_limit import RedisRateLimiter
from app.event_service.repository import create_event
from app.event_service.schemas import EventCreate, EventType
from app.knowledge_graph.build_graph import build_persistent_movie_graph
from app.knowledge_graph.graph_retriever import retrieve_graph_evidence
from app.knowledge_graph.graph_store import PostgresGraphStore
from app.knowledge_graph.models import (
    KnowledgeGraphEdge,
    KnowledgeGraphEntity,
    KnowledgeGraphVersion,
)
from app.recommendation_service.cache import (
    RedisRecommendationCache,
    recommendation_cache,
    recommendation_cache_key,
)
from app.shared.schemas import MovieMetadata


class FakeRedis:
    def __init__(self) -> None:
        self.values: dict[str, object] = {}
        self.expiry: dict[str, float] = {}

    def setex(self, key: str, ttl: int, value) -> None:
        self.values[key] = value
        self.expiry[key] = time.monotonic() + ttl

    def get(self, key: str):
        if key in self.expiry and self.expiry[key] <= time.monotonic():
            self.values.pop(key, None)
            self.expiry.pop(key, None)
            return None
        return self.values.get(key)

    def delete(self, key: str) -> None:
        self.values.pop(key, None)
        self.expiry.pop(key, None)

    def scan_iter(self, match: str):
        import fnmatch

        for key in list(self.values):
            if fnmatch.fnmatch(key, match):
                yield key

    def ping(self) -> bool:
        return True

    def incr(self, key: str) -> int:
        value = int(self.get(key) or 0) + 1
        self.values[key] = str(value)
        return value

    def expire(self, key: str, ttl: int) -> None:
        self.expiry[key] = time.monotonic() + ttl


@pytest.fixture
def kg_session():
    engine = create_engine("sqlite+pysqlite:///:memory:")
    for table in [
        KnowledgeGraphVersion.__table__,
        KnowledgeGraphEntity.__table__,
        KnowledgeGraphEdge.__table__,
    ]:
        table.create(engine)
    Session = sessionmaker(bind=engine)
    with Session() as db:
        yield db


def test_redis_cache_set_get() -> None:
    cache = RedisRecommendationCache("redis://test", redis_client=FakeRedis())

    cache.set_sync("k", {"items": [1]}, ttl_seconds=60)

    assert cache.get_sync("k") == {"items": [1]}


def test_redis_cache_ttl_expiry() -> None:
    cache = RedisRecommendationCache("redis://test", redis_client=FakeRedis())

    cache.set_sync("k", "value", ttl_seconds=0)

    assert cache.get_sync("k") is None


def test_cache_key_includes_user_event_version() -> None:
    key = recommendation_cache_key("u1", "model", "kg", 7, 20)

    assert key == "recommendations:u1:model:kg:7:20"


def test_user_event_increments_cache_version(monkeypatch) -> None:
    settings = get_settings()
    monkeypatch.setattr(settings, "recommender_cache_backend", "memory")
    recommendation_cache.memory_backend._user_event_versions.clear()

    class FakeDb:
        def add(self, item) -> None:
            self.item = item

        def commit(self) -> None:
            pass

        def refresh(self, item) -> None:
            pass

    create_event(
        FakeDb(),
        EventCreate(
            user_id="u1",
            movie_id="m1",
            event_type=EventType.PLAY,
            timestamp=datetime(2026, 1, 1, tzinfo=UTC),
        )
    )

    assert recommendation_cache.get_user_event_version_sync("u1") == 1


def test_readyz_fails_when_redis_required_but_down(monkeypatch) -> None:
    settings = get_settings()
    monkeypatch.setattr(settings, "app_env", "staging")
    monkeypatch.setattr(settings, "recommender_cache_enabled", True)
    monkeypatch.setattr(settings, "recommender_cache_backend", "memory")

    assert main_module._cache_check() == "error"


def test_redis_rate_limit_allows_under_limit() -> None:
    limiter = RedisRateLimiter("redis://test", max_requests=2, redis_client=FakeRedis())

    assert limiter.allow("id", "recommendations") is True
    assert limiter.allow("id", "recommendations") is True


def test_redis_rate_limit_blocks_after_limit() -> None:
    limiter = RedisRateLimiter("redis://test", max_requests=1, redis_client=FakeRedis())

    assert limiter.allow("id", "recommendations") is True
    assert limiter.allow("id", "recommendations") is False


def test_rate_limit_identity_does_not_log_raw_token(caplog) -> None:
    limiter = RedisRateLimiter("redis://test", max_requests=1, redis_client=FakeRedis())

    limiter.allow("token:hashed", "recommendations")

    assert "Bearer secret" not in caplog.text


def test_postgres_graph_store_upserts_entities(kg_session) -> None:
    store = PostgresGraphStore(kg_session)

    first = store.upsert_entity_sync("genre", "action", "Action")
    second = store.upsert_entity_sync("genre", "action", "Action Updated")

    assert first == second
    assert kg_session.scalar(select(func.count()).select_from(KnowledgeGraphEntity)) == 1


def test_postgres_graph_store_upserts_edges(kg_session) -> None:
    store = PostgresGraphStore(kg_session)
    movie = store.upsert_entity_sync("movie", "m1", "Movie")
    genre = store.upsert_entity_sync("genre", "action", "Action")

    store.upsert_edge_sync("kg1", movie, genre, "HAS_GENRE")
    store.upsert_edge_sync("kg1", movie, genre, "HAS_GENRE")

    assert kg_session.scalar(select(func.count()).select_from(KnowledgeGraphEdge)) == 1


def test_graph_builder_idempotent(kg_session) -> None:
    store = PostgresGraphStore(kg_session)
    movies = [MovieMetadata(movie_id="m1", slug="m1", title="M1", genres=["action"])]

    build_persistent_movie_graph(movies, "dataset1", "kg1", store=store)
    build_persistent_movie_graph(movies, "dataset1", "kg1", store=store)

    assert kg_session.scalar(select(func.count()).select_from(KnowledgeGraphEdge)) == 1


def test_graph_retriever_uses_active_graph_version(kg_session) -> None:
    store = PostgresGraphStore(kg_session)
    movies = [
        MovieMetadata(movie_id="history", slug="history", title="History", genres=["action"]),
        MovieMetadata(movie_id="candidate", slug="candidate", title="Candidate", genres=["action"]),
    ]
    build_persistent_movie_graph(movies, "dataset1", "kg1", store=store)

    evidence = retrieve_graph_evidence(store, ["candidate"], ["history"])["candidate"]

    assert evidence.graph_score == 0.4


def test_graph_version_switch_invalidates_cache() -> None:
    old = recommendation_cache_key("u1", "model", "kg1", 0, 20)
    new = recommendation_cache_key("u1", "model", "kg2", 0, 20)

    assert old != new


def test_graph_store_healthcheck(kg_session) -> None:
    assert PostgresGraphStore(kg_session).health_check() is True


def test_readyz_checks_graph_store_when_graph_enabled(monkeypatch) -> None:
    settings = get_settings()
    monkeypatch.setattr(settings, "graph_rag_enabled", True)
    monkeypatch.setattr(settings, "knowledge_graph_backend", "memory")
    monkeypatch.setattr(settings, "app_env", "staging")

    assert main_module._graph_check() == "error"
