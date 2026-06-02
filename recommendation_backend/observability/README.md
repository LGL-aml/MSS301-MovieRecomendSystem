# Observability

This folder contains Prometheus and Grafana starter assets for the recommendation
backend:

- `prometheus.yml` scrapes `GET /metrics`
- `grafana-dashboard.json` defines the main recommendation panels
- `alert-rules.yml` defines latency, error, fallback, empty result, cache, graph,
  and rate-limit alerts

These files are deployment assets, not proof of production readiness. A staging
environment still needs Prometheus/Grafana deployed, scrape targets verified,
alerts routed, and p95/p99 load-test reports reviewed.
