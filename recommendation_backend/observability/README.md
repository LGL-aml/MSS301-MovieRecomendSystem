# Observability

This folder contains Prometheus and Grafana starter assets for the recommendation
backend:

- `prometheus.yml` scrapes `GET /metrics`
- `grafana-dashboard.json` defines serving, delivery telemetry, model-readiness,
  latency, fallback, and feedback panels
- `alert-rules.yml` defines serving SLO alerts plus model-not-ready, stale model,
  low exposure delivery, telemetry persistence failure, and duplicate-rate alerts

These files are deployment assets, not proof of production readiness. A staging
environment still needs Prometheus/Grafana deployed, scrape targets verified,
alerts routed, and p95/p99 load-test reports reviewed.

The operator dashboard is the source for windowed data-quality and experiment
decision support. Prometheus alerts provide the faster operational signal; an
A/B result never promotes a model automatically.
