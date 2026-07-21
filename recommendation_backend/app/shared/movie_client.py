import logging
import time
from collections.abc import Iterable
from concurrent.futures import ThreadPoolExecutor
from typing import Any

import httpx

from app.core.config import get_settings
from app.shared.schemas import MovieMetadata

logger = logging.getLogger(__name__)

_CACHE: dict[str, tuple[float, Any]] = {}


class PhimApiClient:
    def __init__(self, base_url: str | None = None, timeout: float = 10.0) -> None:
        settings = get_settings()
        self.base_url = (base_url or settings.phimapi_base_url).rstrip("/")
        self.timeout = timeout

    def latest_movies(self, limit: int = 20, page: int = 1) -> list[MovieMetadata]:
        cache_key = f"latest:{page}:{limit}"
        return self._cached(cache_key, lambda: self._latest_movies_uncached(limit=limit, page=page))

    def movie_detail(self, slug: str) -> MovieMetadata | None:
        return self._cached(f"detail:{slug}", lambda: self._movie_detail_uncached(slug))

    def movie_details(self, slugs: Iterable[str]) -> dict[str, MovieMetadata]:
        unique_slugs = list(dict.fromkeys(slugs))
        if not unique_slugs:
            return {}
        workers = min(8, len(unique_slugs))
        with ThreadPoolExecutor(max_workers=workers) as executor:
            details = executor.map(self.movie_detail, unique_slugs)
        return {
            slug: movie
            for slug, movie in zip(unique_slugs, details, strict=False)
            if movie is not None
        }

    def _latest_movies_uncached(self, limit: int = 20, page: int = 1) -> list[MovieMetadata]:
        data = self._get("/danh-sach/phim-moi-cap-nhat-v2", params={"page": page})
        items = data.get("items") or data.get("data", {}).get("items") or []
        return [movie for movie in self._normalize_many(items, limit)][:limit]

    def _movie_detail_uncached(self, slug: str) -> MovieMetadata | None:
        data = self._get(f"/phim/{slug}")
        raw_movie = (
            data.get("movie") or data.get("data", {}).get("movie") or data.get("data") or data
        )
        if not isinstance(raw_movie, dict):
            return None
        return self._normalize_movie(raw_movie)

    def movies_by_category(self, category_slug: str, limit: int = 20) -> list[MovieMetadata]:
        cache_key = f"category:{category_slug}:{limit}"
        return self._cached(
            cache_key,
            lambda: self._movies_from_v1_list(f"/v1/api/the-loai/{category_slug}", limit=limit),
        )

    def movies_by_country(self, country_slug: str, limit: int = 20) -> list[MovieMetadata]:
        cache_key = f"country:{country_slug}:{limit}"
        return self._cached(
            cache_key,
            lambda: self._movies_from_v1_list(f"/v1/api/quoc-gia/{country_slug}", limit=limit),
        )

    def _cached(self, key: str, loader):
        settings = get_settings()
        now = time.monotonic()
        cached = _CACHE.get(key)
        if cached and cached[0] > now:
            return cached[1]
        value = loader()
        _CACHE[key] = (now + settings.phimapi_cache_ttl_seconds, value)
        return value

    def _movies_from_v1_list(self, path: str, limit: int) -> list[MovieMetadata]:
        data = self._get(path, params={"page": 1, "limit": min(limit, 64)})
        items = (
            data.get("items")
            or data.get("data", {}).get("items")
            or data.get("data", {}).get("data", {}).get("items")
            or []
        )
        return [movie for movie in self._normalize_many(items, limit)][:limit]

    def _get(self, path: str, params: dict | None = None) -> dict:
        url = f"{self.base_url}{path}"
        try:
            with httpx.Client(timeout=self.timeout) as client:
                response = client.get(url, params=params)
                response.raise_for_status()
                data = response.json()
                return data if isinstance(data, dict) else {}
        except httpx.HTTPError as exc:
            logger.warning("PhimAPI request failed: %s %s", url, exc)
            return {}

    def _normalize_many(self, raw_items: Iterable[dict], limit: int) -> list[MovieMetadata]:
        movies: list[MovieMetadata] = []
        for item in raw_items:
            if not isinstance(item, dict):
                continue
            movie = self._normalize_movie(item)
            if movie:
                movies.append(movie)
            if len(movies) >= limit:
                break
        return movies

    def _normalize_movie(self, raw: dict) -> MovieMetadata | None:
        slug = str(raw.get("slug") or raw.get("_id") or raw.get("id") or "").strip()
        title = str(raw.get("name") or raw.get("title") or raw.get("origin_name") or slug).strip()
        if not slug or not title:
            return None

        poster_url = raw.get("poster_url")
        thumb_url = raw.get("thumb_url")
        tmdb = raw.get("tmdb") if isinstance(raw.get("tmdb"), dict) else {}

        categories = raw.get("category") or raw.get("categories") or []
        countries = raw.get("country") or raw.get("countries") or []

        return MovieMetadata(
            movie_id=slug,
            slug=slug,
            title=title,
            original_title=raw.get("origin_name") or raw.get("original_title"),
            poster_url=str(poster_url) if poster_url else None,
            thumb_url=str(thumb_url) if thumb_url else None,
            genres=self._extract_slugs_or_names(categories),
            countries=self._extract_slugs_or_names(countries),
            year=self._safe_int(raw.get("year")),
            tmdb_id=str(tmdb.get("id")) if tmdb.get("id") else None,
        )

    def _extract_slugs_or_names(self, values: object) -> list[str]:
        if not isinstance(values, list):
            return []
        extracted: list[str] = []
        for value in values:
            if isinstance(value, dict):
                raw = value.get("slug") or value.get("name")
            else:
                raw = value
            if raw:
                extracted.append(str(raw))
        return extracted

    def _safe_int(self, value: object) -> int | None:
        try:
            return int(value) if value is not None and value != "" else None
        except (TypeError, ValueError):
            return None
