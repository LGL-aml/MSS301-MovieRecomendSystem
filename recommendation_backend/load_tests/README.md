# Recommendation Load Tests

Run manually against a staging deployment:

```bash
locust -f load_tests/locustfile.py --host http://localhost:8001
```

Suggested scenarios are encoded as Locust tasks:

- cold start user home recommendations
- active user home recommendations
- trending recommendations
- similar movie recommendations
- feedback event ingestion
- cache hit after first request through repeated home calls
- graph enabled recommendation when staging config has `GRAPH_RAG_ENABLED=true`

Latency budgets for reports:

- cache hit: p95 < 300ms, p99 < 700ms, error rate < 1%
- cache miss + GraphRAG: p95 < 1200ms, p99 < 2500ms, error rate < 2%
- event ingestion: p95 < 150ms, p99 < 500ms

Store manual outputs under:

```text
load_test_results/YYYYMMDD_summary.json
load_test_results/YYYYMMDD_report.md
```

This repository includes the script only. Do not claim production-ready until a
real staging run produces and reviews those reports.
