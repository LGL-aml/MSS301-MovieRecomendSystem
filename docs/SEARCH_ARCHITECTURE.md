# Movie search architecture

Status: P0 active; P1/P2 implemented with fail-open switches and bootstrap quality gates.

## Decision

PostgreSQL remains the catalog source of truth. Meilisearch is the primary lexical search engine for full search and type-ahead. PostgreSQL `tsvector` + `pg_trgm` remains the automatic request-time fallback.

Movie writes are captured by PostgreSQL triggers into `movie_search_outbox` in the same transaction as the catalog change. A scheduled publisher sends the event to Kafka topic `movie.search.index`; the index consumer then upserts or deletes the Meilisearch document. Delivery is at-least-once and operations are idempotent by movie UUID. A periodic reconciliation repairs missed upserts, while Meilisearch's persistent volume preserves the index between restarts.

This is intentionally inside `core-service` for P0: all catalog writes already terminate there and a separate deployable would add another failure boundary without changing ownership. Split the publisher/indexer only when catalog write volume or team ownership requires independent scaling.

## Query path

1. Core-service queries Meilisearch with typo tolerance, proximity, exactness and business ranking.
2. `is_visible=true` is mandatory; category, country, year, language and type are filterable.
3. Results below ranking score `0.20` are rejected to prevent unrelated fuzzy matches.
4. If Meilisearch is disabled, not ready or returns an error, the same query runs against PostgreSQL FTS/trigram.
5. Full search (not autocomplete) blends lexical and semantic scores with the pinned multilingual MiniLM embedder.
6. Core-service rehydrates candidates from PostgreSQL. Metarank reranks relevance searches only; an explicit year/popularity/update sort is never overridden.
7. Every result page receives an immutable `searchRequestId`. Click/play events preserve the same movie slug, request ID, query, position and search session so Metarank can join outcomes to impressions.
8. Any Meilisearch or Metarank failure is fail-open: PostgreSQL retrieves candidates and/or the original candidate order is preserved.

## Operations

Start or rebuild:

```bash
docker compose up -d meilisearch kafka-init
docker compose up -d metarank
docker compose build core-service
docker compose up -d core-service
```

Readiness and document count:

```bash
curl -fsS http://localhost:8081/actuator/prometheus | grep lauphim_search_meilisearch_ready
curl -fsS -H "Authorization: Bearer $MEILI_MASTER_KEY" \
  http://127.0.0.1:7700/indexes/movies/stats
```

The core service retries recovery every 10 seconds. Do not delete the PostgreSQL search indexes; they are the production fallback. Rotate `MEILI_MASTER_KEY` outside local development and never expose port 7700 publicly.

Key alerts: Meilisearch unavailable for 5 minutes, PostgreSQL fallback unavailable, search p95 above 500 ms, error rate above 2%, or outbox backlog above 1,000.

## P1: Metarank learn-to-rank

Metarank 0.7.9 runs as a secondary LambdaMART/XGBoost ranker with Redis-backed feature, ranking and model state. Meilisearch remains the candidate generator. Ranking and interaction events are also copied to Kafka topics `search.ranking` and `search.interaction` for replay/audit. The runtime timeout is 350ms and failures preserve candidate order.

Bootstrap from current catalog metadata without contaminating production interaction tables:

```bash
python3 infra/search/generate-synthetic-search-data.py --sessions 1800
curl -fsS -X POST http://127.0.0.1:8084/train/search | jq
```

Generated traffic is deterministically tagged `dataset=synthetic_v1`. It exists to validate plumbing and produce a bootstrap model; it is not evidence of user impact. Retrain on attributed live traffic and promote through an online A/B test only after NDCG/MRR improve without harming latency, zero-result rate or click-to-play.

## P2: hybrid semantic search

Meilisearch uses the pinned `sentence-transformers/paraphrase-multilingual-MiniLM-L12-v2` revision and a movie-specific Liquid document template. `semanticRatio=0.25` keeps lexical precision dominant. Autocomplete remains lexical for low latency; only full searches are hybrid.

The generator creates at least 240 catalog-derived cases across titles, no-diacritic titles, typos, people, directors and natural-language intent. Evaluate with:

```bash
python3 infra/search/evaluate-relevance.py --k 10 --min-recall 0.70
```

`relevance-synthetic.json` is a reproducible smoke/engineering set, not a substitute for at least 100 human-judged Vietnamese queries. Use the human set for ratio tuning and production promotion.

## Rollback

Set `SEARCH_METARANK_ENABLED=false` to preserve Meilisearch order, or `SEARCH_SEMANTIC_ENABLED=false` to return to lexical retrieval. Set `MEILISEARCH_ENABLED=false` to use PostgreSQL FTS/trigram. No catalog data must be restored from Meilisearch or Metarank.
