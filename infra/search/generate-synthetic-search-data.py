#!/usr/bin/env python3
"""Generate deterministic, clearly-labelled search bootstrap data from the real catalog.

The output is for wiring/training validation, not a substitute for human relevance
judgments or production traffic. It never writes synthetic events to PostgreSQL.
"""

from __future__ import annotations

import argparse
import json
import math
import random
import re
import subprocess
import time
import unicodedata
import urllib.request
import uuid
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
EVENTS_FILE = ROOT / "infra/metarank/data/synthetic-events.jsonl"
RELEVANCE_FILE = ROOT / "infra/search/relevance-synthetic.json"


def catalog() -> list[dict]:
    sql = r"""
      SELECT jsonb_build_object(
        'slug', m.slug,
        'title', COALESCE(NULLIF(m.local_title, ''), m.name),
        'origin_title', m.origin_name,
        'actor', COALESCE(m.actor, ''),
        'director', COALESCE(m.director, ''),
        'year', COALESCE(m.release_year, 0),
        'popularity', COALESCE(m.popularity_score, 0),
        'release_rank', COALESCE(m.release_rank, 0),
        'categories', COALESCE((
          SELECT jsonb_agg(c.name ORDER BY c.name)
          FROM movie_category_map mcm
          JOIN movie_categories c ON c.id = mcm.category_id
          WHERE mcm.movie_id = m.id
        ), '[]'::jsonb),
        'countries', COALESCE((
          SELECT jsonb_agg(c.name ORDER BY c.name)
          FROM movie_country_map mcm
          JOIN movie_countries c ON c.id = mcm.country_id
          WHERE mcm.movie_id = m.id
        ), '[]'::jsonb)
      )::text
      FROM movies m
      WHERE m.is_visible = true
      ORDER BY m.slug
    """
    result = subprocess.run(
        ["docker", "exec", "postgres", "psql", "-U", "root", "-d", "moviedb", "-At", "-c", sql],
        check=True,
        capture_output=True,
        text=True,
    )
    movies = [json.loads(line) for line in result.stdout.splitlines() if line.strip()]
    if len(movies) < 20:
        raise RuntimeError(f"Catalog too small for synthetic ranking data: {len(movies)}")
    return movies


def normalize(value: str) -> str:
    value = unicodedata.normalize("NFD", value or "")
    value = "".join(char for char in value if unicodedata.category(char) != "Mn")
    return re.sub(r"[^a-z0-9]+", " ", value.lower().replace("đ", "d")).strip()


def typo(value: str, rng: random.Random) -> str:
    words = [word for word in value.split() if len(word) >= 4]
    if not words:
        return value
    word = rng.choice(words)
    index = rng.randrange(1, len(word) - 1)
    return value.replace(word, word[:index] + word[index + 1 :], 1)


def query_for(movie: dict, variant: int, rng: random.Random) -> str:
    title = movie["title"] or movie["origin_title"]
    if variant == 0:
        return title
    if variant == 1:
        return normalize(title)
    if variant == 2:
        return typo(normalize(title), rng)
    actors = [part.strip() for part in movie["actor"].split(",") if len(part.strip()) >= 4]
    if variant == 3 and actors:
        return rng.choice(actors)
    directors = [part.strip() for part in movie["director"].split(",") if len(part.strip()) >= 4]
    if variant == 4 and directors:
        return f"phim của {rng.choice(directors)}"
    category = rng.choice(movie["categories"]) if movie["categories"] else "phim"
    country = rng.choice(movie["countries"]) if movie["countries"] else ""
    return f"phim {category} {country} {movie['year'] or ''}".strip()


def similarity(query: str, movie: dict) -> float:
    q = set(normalize(query).split())
    haystack = normalize(" ".join([
        movie["title"], movie["origin_title"], movie["actor"], movie["director"],
        *movie["categories"], *movie["countries"], str(movie["year"]),
    ]))
    terms = set(haystack.split())
    overlap = len(q & terms) / max(1, len(q))
    title_bonus = 0.9 if normalize(movie["title"]) in normalize(query) or normalize(query) in normalize(movie["title"]) else 0
    popularity = math.log1p(max(0, movie["popularity"])) / 30
    return round(overlap + title_bonus + popularity, 6)


def ranking_item(movie: dict, score: float) -> dict:
    return {
        "id": movie["slug"],
        "fields": [
            {"name": "relevancy", "value": score},
            {"name": "popularity", "value": movie["popularity"]},
            {"name": "release_rank", "value": movie["release_rank"]},
            {"name": "release_year", "value": movie["year"]},
        ],
    }


def generate(movies: list[dict], sessions: int, seed: int) -> tuple[list[dict], list[dict]]:
    rng = random.Random(seed)
    now_ms = int(time.time() * 1000)
    start_ms = now_ms - 30 * 24 * 60 * 60 * 1000
    events: list[dict] = []
    relevance: list[dict] = []

    judged_targets = rng.sample(movies, min(240, len(movies)))
    for index, target in enumerate(judged_targets):
        variant = index % 6
        if variant == 5 and target["categories"]:
            intent_category = rng.choice(target["categories"])
            intent_country = rng.choice(target["countries"]) if target["countries"] else ""
            query = f"phim {intent_category} {intent_country} {target['year'] or ''}".strip()
        else:
            query = query_for(target, variant, rng)
        relevant = [target["slug"]]
        if variant == 3:
            relevant = [movie["slug"] for movie in movies if normalize(query) in normalize(movie["actor"])][:10] or relevant
        elif variant == 4:
            person = normalize(query.removeprefix("phim của "))
            relevant = [movie["slug"] for movie in movies if person in normalize(movie["director"])][:10] or relevant
        elif variant == 5 and target["categories"]:
            category = intent_category
            country = intent_country
            relevant = [movie["slug"] for movie in sorted(
                movies,
                key=lambda item: (item["popularity"], item["release_rank"]),
                reverse=True,
            ) if category in movie["categories"] and (not country or country in movie["countries"])][:10] or relevant
        relevance.append({
            "query": query,
            "relevant": relevant,
            "query_type": ["title", "no_diacritics", "typo", "person", "director", "intent"][index % 6],
            "provenance": "synthetic_v1",
        })

    for index in range(sessions):
        target = rng.choice(movies)
        query = query_for(target, rng.randrange(6), rng)
        distractors = rng.sample([movie for movie in movies if movie["slug"] != target["slug"]], 17)
        candidates = [target, *distractors]
        # Simulate a realistic candidate merge: lexical score is useful, while
        # typo/business rules add some ordering noise that an LTR model can learn
        # to correct from the original per-item score and catalog features.
        scored = sorted((
            (similarity(query, movie), similarity(query, movie) + rng.uniform(-0.45, 0.45), movie)
            for movie in candidates
        ), reverse=True, key=lambda row: row[1])[:12]
        ranking_id = str(uuid.uuid5(uuid.NAMESPACE_URL, f"lauphim-synthetic-ranking-{seed}-{index}"))
        user = f"synthetic-user-{index % 240:03d}"
        session = f"synthetic-session-{index:06d}"
        timestamp = start_ms + int((now_ms - start_ms - 600_000) * index / max(1, sessions))
        ranking = {
            "event": "ranking",
            "id": ranking_id,
            "timestamp": timestamp,
            "user": user,
            "session": session,
            "fields": [
                {"name": "query", "value": query},
                {"name": "source", "value": "search"},
                {"name": "dataset", "value": "synthetic_v1"},
            ],
            "items": [ranking_item(movie, score) for score, _, movie in scored],
        }
        events.append(ranking)

        # Position bias plus intent relevance: most sessions click, but not all.
        if rng.random() < 0.84:
            target_position = next((p for p, (_, _, movie) in enumerate(scored) if movie["slug"] == target["slug"]), 0)
            if rng.random() < 0.82:
                clicked_position = target_position
            else:
                weights = [1 / (position + 1) for position in range(len(scored))]
                clicked_position = rng.choices(range(len(scored)), weights=weights, k=1)[0]
            clicked = scored[clicked_position][2]
            interaction_ts = timestamp + rng.randint(4_000, 90_000)
            events.append({
                "event": "interaction",
                "id": str(uuid.uuid5(uuid.NAMESPACE_URL, f"lauphim-synthetic-click-{seed}-{index}")),
                "ranking": ranking_id,
                "timestamp": interaction_ts,
                "user": user,
                "session": session,
                "type": "click",
                "item": clicked["slug"],
                "fields": [{"name": "dataset", "value": "synthetic_v1"}],
            })
            if clicked["slug"] == target["slug"] and rng.random() < 0.58:
                events.append({
                    "event": "interaction",
                    "id": str(uuid.uuid5(uuid.NAMESPACE_URL, f"lauphim-synthetic-play-{seed}-{index}")),
                    "ranking": ranking_id,
                    "timestamp": interaction_ts + rng.randint(8_000, 120_000),
                    "user": user,
                    "session": session,
                    "type": "play",
                    "item": clicked["slug"],
                    "fields": [{"name": "dataset", "value": "synthetic_v1"}],
                })

    events.sort(key=lambda event: (event["timestamp"], 0 if event["event"] == "ranking" else 1))
    return events, relevance


def post_events(events: list[dict], url: str) -> None:
    for index, event in enumerate(events, 1):
        request = urllib.request.Request(
            f"{url.rstrip('/')}/feedback",
            data=json.dumps(event, ensure_ascii=False).encode(),
            headers={"Content-Type": "application/json"},
            method="POST",
        )
        with urllib.request.urlopen(request, timeout=10) as response:
            body = json.loads(response.read())
            if body.get("status") != "ok":
                raise RuntimeError(f"Metarank rejected event {event['id']}: {body}")
        if index % 500 == 0:
            print(f"seeded {index}/{len(events)} events")


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--sessions", type=int, default=1800)
    parser.add_argument("--seed", type=int, default=301)
    parser.add_argument("--metarank-url", default="http://127.0.0.1:8084")
    parser.add_argument("--generate-only", action="store_true")
    args = parser.parse_args()

    movies = catalog()
    events, relevance = generate(movies, args.sessions, args.seed)
    EVENTS_FILE.parent.mkdir(parents=True, exist_ok=True)
    with EVENTS_FILE.open("w", encoding="utf-8") as output:
        for event in events:
            output.write(json.dumps(event, ensure_ascii=False, separators=(",", ":")) + "\n")
    RELEVANCE_FILE.write_text(json.dumps(relevance, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(f"generated {len(events)} events from {len(movies)} real movies")
    print(f"generated {len(relevance)} synthetic relevance cases")
    if not args.generate_only:
        post_events(events, args.metarank_url)
        print("synthetic_v1 events accepted by Metarank")


if __name__ == "__main__":
    main()
