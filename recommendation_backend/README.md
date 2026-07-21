# LauPhim Recommendation Backend

FastAPI backend module hoa cho 4 thanh phan recommendation:

1. Event Service
2. Training Pipeline
3. Model Serving Service
4. Recommendation Service

## Readiness Level

Current status: production-oriented staging backend.

The recommendation backend now has temporal evaluation, dataset/model manifests,
Redis-capable cache and rate limiting, production filters, trace logging,
Postgres-backed knowledge graph tables, model promote/rollback workflow, online
feedback logging, Prometheus metrics, load-test scaffolding, and observability
assets. It is still not guaranteed production-ready until validated with real
staging traffic.

Remaining production gaps:

- Neo4j/vector DB are not used yet. Persistent KG currently uses Postgres graph
  tables.
- Cache and rate limit can use Redis. In-memory backends are only for local
  development and are rejected by readiness checks in staging/production when
  the feature is enabled.
- `/readyz` can report `degraded` when the model is unavailable but fallback logic
  can still serve recommendations. Treat that as usable for controlled staging,
  not as full model readiness.
- Load tests are scripts only until a real staging benchmark produces p95/p99
  reports.
- Dashboard/alerts are configuration assets until Prometheus/Grafana are
  deployed and scraping the service.
- Production still needs secret manager integration, backups, resource limits,
  alert routing, and operational runbooks.

## Run Local

```bash
cd recommendation_backend
python -m venv .venv
source .venv/bin/activate
pip install -e ".[dev]"
docker compose up -d
uvicorn app.main:app --reload --port 8001
```

For staging-like local runs, copy `.env.example` to `.env`, set a non-default
`RECOMMENDER_API_TOKEN`, then enable auth:

```bash
cp .env.example .env
# edit DATABASE_URL and RECOMMENDER_API_TOKEN
RECOMMENDER_AUTH_ENABLED=true uvicorn app.main:app --host 0.0.0.0 --port 8001
```

For staging-like runs, use Redis and Postgres KG:

```env
APP_ENV=staging
RECOMMENDER_AUTH_ENABLED=true
RECOMMENDER_API_TOKEN=<set-a-real-secret>
RECOMMENDER_CACHE_ENABLED=true
RECOMMENDER_CACHE_BACKEND=redis
RECOMMENDER_RATE_LIMIT_ENABLED=true
RECOMMENDER_RATE_LIMIT_BACKEND=redis
REDIS_URL=redis://recommendation-redis:6379/0
GRAPH_RAG_ENABLED=true
KNOWLEDGE_GRAPH_BACKEND=postgres
```

API docs:

```text
http://localhost:8001/docs
```

Health endpoints:

```text
GET /livez
GET /readyz
```

## Training

```bash
python -m app.training_pipeline.build_dataset
python -m app.training_pipeline.train_lightgcn
python -m app.training_pipeline.evaluate
python -m app.training_pipeline.export_artifacts
```

## Knowledge Graph

Build and activate a Postgres-backed graph version:

```bash
python -m app.knowledge_graph.build_graph \
  --dataset-version dataset_xxx \
  --graph-version kg_xxx
```

## Model Registry

```bash
python -m app.model_serving_service.registry_cli list
python -m app.model_serving_service.registry_cli promote --model-version lightgcn_xxx
python -m app.model_serving_service.registry_cli rollback
python -m app.model_serving_service.registry_cli status
```

## Online Feedback

```http
POST /recommendations/impressions
POST /recommendations/feedback
```

Feedback events increment the user event version used in recommendation cache
keys, which invalidates stale per-user cached recommendations.

## Observability

```http
GET /metrics
```

Starter Prometheus/Grafana assets are in `observability/`. Load-test scaffolding
is in `load_tests/`. These assets need a real staging run before any
production-ready claim.

### RecsysOps demo data

Seed a deterministic seven-day demo funnel (300 synthetic users, 120 real
catalog movies, balanced control/explore exposure):

```bash
docker compose exec -T recommendation-service \
  python scripts/seed_demo_telemetry.py --force
```

All generated event IDs use `demo:` and users use `demo-user-`. The marker is
kept internal for reversible cleanup and the production promotion gate rejects
model artifacts containing these users; the operator dashboard does not render
a demo badge. Remove the seed without touching real events:

```bash
docker compose exec -T recommendation-service \
  python scripts/seed_demo_telemetry.py --cleanup
```

## Main APIs

```http
POST /events
GET /events/users/{user_id}/history
GET /events/users/{user_id}/profile
GET /events/movies/{movie_id}/stats

GET /model/status
POST /model/reload
POST /model/score

GET /recommendations/home?user_id=u123&limit=20
GET /recommendations/trending?limit=20
GET /recommendations/similar?movie_id=m1&limit=20
POST /recommendations/rerank
```
