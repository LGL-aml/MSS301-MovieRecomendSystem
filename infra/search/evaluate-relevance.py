#!/usr/bin/env python3
"""Evaluate movie search with Recall@K, MRR@K and NDCG@K."""

from __future__ import annotations

import argparse
import json
import math
import urllib.parse
import urllib.request
from pathlib import Path


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--api", default="http://127.0.0.1:8081")
    parser.add_argument("--cases", default=str(Path(__file__).with_name("relevance-synthetic.json")))
    parser.add_argument("--k", type=int, default=10)
    parser.add_argument("--min-recall", type=float, default=0.70)
    args = parser.parse_args()

    cases = json.loads(Path(args.cases).read_text(encoding="utf-8"))
    reciprocal_ranks: list[float] = []
    recalls: list[float] = []
    ndcgs: list[float] = []
    zeros = 0
    by_type: dict[str, list[float]] = {}
    for case in cases:
        query = urllib.parse.urlencode({"keyword": case["query"], "limit": args.k, "sortField": "relevance"})
        with urllib.request.urlopen(f"{args.api.rstrip('/')}/api/movies/search?{query}", timeout=15) as response:
            payload = json.loads(response.read())
        returned = [item["slug"] for item in payload.get("data", {}).get("items", [])]
        relevant = set(case["relevant"])
        ranks = [index + 1 for index, slug in enumerate(returned) if slug in relevant]
        if not returned:
            zeros += 1
        recall = len(ranks) / max(1, len(relevant))
        rr = 1 / min(ranks) if ranks else 0.0
        dcg = sum(1 / math.log2(rank + 1) for rank in ranks)
        ideal = sum(1 / math.log2(rank + 1) for rank in range(1, min(len(relevant), args.k) + 1))
        recalls.append(recall)
        reciprocal_ranks.append(rr)
        ndcgs.append(dcg / ideal if ideal else 0.0)
        by_type.setdefault(case.get("query_type", "unknown"), []).append(recall)

    mean = lambda values: sum(values) / max(1, len(values))
    summary = {
        "cases": len(cases),
        f"recall@{args.k}": round(mean(recalls), 4),
        f"mrr@{args.k}": round(mean(reciprocal_ranks), 4),
        f"ndcg@{args.k}": round(mean(ndcgs), 4),
        "zero_result_rate": round(zeros / max(1, len(cases)), 4),
        "recall_by_query_type": {key: round(mean(value), 4) for key, value in sorted(by_type.items())},
    }
    print(json.dumps(summary, ensure_ascii=False, indent=2))
    if mean(recalls) < args.min_recall:
        raise SystemExit(f"quality gate failed: recall@{args.k} < {args.min_recall}")


if __name__ == "__main__":
    main()
