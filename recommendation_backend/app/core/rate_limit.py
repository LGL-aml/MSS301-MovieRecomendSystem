import time
from dataclasses import dataclass, field

from redis import Redis

from app.core.config import get_settings

SECURE_ENVS = {"staging", "production"}


class RateLimiter:
    def allow(self, identity: str, route_group: str = "default") -> bool:
        raise NotImplementedError

    def health_check(self) -> bool:
        raise NotImplementedError


@dataclass
class InMemoryRateLimiter(RateLimiter):
    max_requests: int
    window_seconds: int = 60
    _buckets: dict[str, list[float]] = field(default_factory=dict)

    def allow(self, identity: str, route_group: str = "default") -> bool:
        now = time.monotonic()
        window_start = now - self.window_seconds
        key = f"{identity}:{route_group}"
        bucket = [
            timestamp
            for timestamp in self._buckets.get(key, [])
            if timestamp > window_start
        ]
        if len(bucket) >= self.max_requests:
            self._buckets[key] = bucket
            return False
        bucket.append(now)
        self._buckets[key] = bucket
        return True

    def health_check(self) -> bool:
        return True


class RedisRateLimiter(RateLimiter):
    def __init__(
        self,
        redis_url: str,
        max_requests: int,
        window_seconds: int = 60,
        redis_client: Redis | None = None,
    ) -> None:
        self.redis = redis_client or Redis.from_url(redis_url, decode_responses=True)
        self.max_requests = max_requests
        self.window_seconds = window_seconds

    def allow(self, identity: str, route_group: str = "default") -> bool:
        window = int(time.time() // self.window_seconds)
        key = f"rate_limit:{identity}:{route_group}:{window}"
        count = int(self.redis.incr(key))
        if count == 1:
            self.redis.expire(key, self.window_seconds)
        return count <= self.max_requests

    def health_check(self) -> bool:
        return bool(self.redis.ping())


def create_rate_limiter() -> RateLimiter:
    settings = get_settings()
    if settings.recommender_rate_limit_backend == "redis":
        if not settings.redis_url:
            raise RuntimeError("REDIS_URL is required for Redis rate limiting")
        return RedisRateLimiter(
            settings.redis_url,
            max_requests=settings.recommender_rate_limit_per_minute,
        )
    return InMemoryRateLimiter(settings.recommender_rate_limit_per_minute)


def redis_required_for_rate_limit() -> bool:
    settings = get_settings()
    return (
        settings.app_env.lower() in SECURE_ENVS
        and settings.recommender_rate_limit_enabled
        and settings.recommender_rate_limit_backend != "redis"
    )
