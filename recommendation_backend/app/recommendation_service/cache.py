import fnmatch
import pickle
import time
from dataclasses import dataclass, field
from typing import Any

from redis import Redis

from app.core.config import get_settings

SECURE_ENVS = {"staging", "production"}


class RecommendationCacheBackend:
    async def get(self, key: str):
        return self.get_sync(key)

    async def set(self, key: str, value, ttl_seconds: int):
        self.set_sync(key, value, ttl_seconds)

    async def delete(self, key: str):
        self.delete_sync(key)

    async def delete_pattern(self, pattern: str):
        self.delete_pattern_sync(pattern)

    async def healthcheck(self) -> bool:
        return self.health_check()

    def get_sync(self, key: str):
        raise NotImplementedError

    def set_sync(self, key: str, value, ttl_seconds: int) -> None:
        raise NotImplementedError

    def delete_sync(self, key: str) -> None:
        raise NotImplementedError

    def delete_pattern_sync(self, pattern: str) -> None:
        raise NotImplementedError

    def health_check(self) -> bool:
        raise NotImplementedError

    def get_user_event_version_sync(self, user_id: str) -> int:
        raise NotImplementedError

    def increment_user_event_version_sync(self, user_id: str) -> int:
        raise NotImplementedError


@dataclass
class MemoryRecommendationCache(RecommendationCacheBackend):
    _items: dict[str, tuple[float, Any]] = field(default_factory=dict)
    _user_event_versions: dict[str, int] = field(default_factory=dict)

    def get_sync(self, key: str):
        item = self._items.get(key)
        if not item:
            return None
        expires_at, value = item
        if expires_at <= time.monotonic():
            self._items.pop(key, None)
            return None
        return value

    def set_sync(self, key: str, value, ttl_seconds: int) -> None:
        self._items[key] = (time.monotonic() + ttl_seconds, value)

    def delete_sync(self, key: str) -> None:
        self._items.pop(key, None)

    def delete_pattern_sync(self, pattern: str) -> None:
        for key in list(self._items):
            if fnmatch.fnmatch(key, pattern):
                self._items.pop(key, None)

    def health_check(self) -> bool:
        key = "__health__"
        self.set_sync(key, "ok", ttl_seconds=1)
        return self.get_sync(key) == "ok"

    def get_user_event_version_sync(self, user_id: str) -> int:
        return self._user_event_versions.get(user_id, 0)

    def increment_user_event_version_sync(self, user_id: str) -> int:
        self._user_event_versions[user_id] = self.get_user_event_version_sync(user_id) + 1
        return self._user_event_versions[user_id]


class RedisRecommendationCache(RecommendationCacheBackend):
    def __init__(self, redis_url: str, redis_client: Redis | None = None) -> None:
        self.redis = redis_client or Redis.from_url(redis_url, decode_responses=False)

    def get_sync(self, key: str):
        raw = self.redis.get(key)
        if raw is None:
            return None
        return pickle.loads(raw)

    def set_sync(self, key: str, value, ttl_seconds: int) -> None:
        self.redis.setex(key, ttl_seconds, pickle.dumps(value))

    def delete_sync(self, key: str) -> None:
        self.redis.delete(key)

    def delete_pattern_sync(self, pattern: str) -> None:
        for key in self.redis.scan_iter(match=pattern):
            self.redis.delete(key)

    def health_check(self) -> bool:
        return bool(self.redis.ping())

    def get_user_event_version_sync(self, user_id: str) -> int:
        value = self.redis.get(user_event_version_key(user_id))
        if value is None:
            return 0
        return int(value)

    def increment_user_event_version_sync(self, user_id: str) -> int:
        return int(self.redis.incr(user_event_version_key(user_id)))


class RecommendationCache:
    def __init__(self) -> None:
        self.memory_backend = MemoryRecommendationCache()
        self._redis_backend: RedisRecommendationCache | None = None
        self._redis_url: str | None = None

    @property
    def _items(self):
        return self.memory_backend._items

    def backend(self) -> RecommendationCacheBackend:
        settings = get_settings()
        if settings.recommender_cache_backend == "redis":
            if not settings.redis_url:
                raise RuntimeError("REDIS_URL is required for Redis recommendation cache")
            if self._redis_backend is None or self._redis_url != settings.redis_url:
                self._redis_backend = RedisRecommendationCache(settings.redis_url)
                self._redis_url = settings.redis_url
            return self._redis_backend
        return self.memory_backend

    async def get(self, key: str):
        return await self.backend().get(key)

    async def set(self, key: str, value, ttl_seconds: int):
        await self.backend().set(key, value, ttl_seconds)

    async def delete(self, key: str):
        await self.backend().delete(key)

    async def delete_pattern(self, pattern: str):
        await self.backend().delete_pattern(pattern)

    async def healthcheck(self) -> bool:
        return await self.backend().healthcheck()

    def get_sync(self, key: str):
        return self.backend().get_sync(key)

    def set_sync(self, key: str, value, ttl_seconds: int) -> None:
        self.backend().set_sync(key, value, ttl_seconds)

    def delete_sync(self, key: str) -> None:
        self.backend().delete_sync(key)

    def delete_pattern_sync(self, pattern: str) -> None:
        self.backend().delete_pattern_sync(pattern)

    def health_check(self) -> bool:
        return self.backend().health_check()

    def get_user_event_version_sync(self, user_id: str) -> int:
        return self.backend().get_user_event_version_sync(user_id)

    def increment_user_event_version_sync(self, user_id: str) -> int:
        return self.backend().increment_user_event_version_sync(user_id)


recommendation_cache = RecommendationCache()


def recommendation_cache_key(
    user_id: str,
    model_version: str | None,
    graph_version: str,
    user_event_version: int,
    limit: int,
) -> str:
    return (
        f"recommendations:{user_id}:{model_version or 'no_model'}:"
        f"{graph_version}:{user_event_version}:{limit}"
    )


def user_event_version_key(user_id: str) -> str:
    return f"user_event_version:{user_id}"


def redis_required_for_cache() -> bool:
    settings = get_settings()
    return (
        settings.app_env.lower() in SECURE_ENVS
        and settings.recommender_cache_enabled
        and settings.recommender_cache_backend != "redis"
    )
