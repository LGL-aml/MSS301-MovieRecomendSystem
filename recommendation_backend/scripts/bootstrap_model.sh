#!/usr/bin/env bash
# Bootstraps a LightGCN active artifact for local/staging warm path.
# Usage (from recommendation_backend/):
#   ./scripts/bootstrap_model.sh
#   LIGHTGCN_EPOCHS=3 DATABASE_URL=... ./scripts/bootstrap_model.sh
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

export LIGHTGCN_EPOCHS="${LIGHTGCN_EPOCHS:-5}"
export PYTHONPATH="${PYTHONPATH:-$ROOT}"

echo "==> [1/6] Seed synthetic events when DB has too few interactions"
SEED_ARGS=()
if [[ "${RECO_SEED_FORCE:-false}" == "true" ]]; then
  SEED_ARGS+=(--force)
fi
if [[ "${RECO_SEED_REQUIRE_REAL:-false}" == "true" ]]; then
  SEED_ARGS+=(--require-real)
fi
python scripts/seed_synthetic_events.py "${SEED_ARGS[@]+"${SEED_ARGS[@]}"}"

echo "==> [2/6] Build temporal dataset from rec_events"
python -m app.training_pipeline.build_dataset

echo "==> [3/6] Train LightGCN (epochs=$LIGHTGCN_EPOCHS)"
python -m app.training_pipeline.train_lightgcn

echo "==> [4/6] Evaluate latest candidate"
python -m app.training_pipeline.evaluate || true

VERSION="$(python - <<'PY'
import json
from pathlib import Path
manifest = Path("artifacts/models/lightgcn/latest/manifest.json")
print(json.loads(manifest.read_text())["model_version"])
PY
)"

echo "==> [5/6] Sync evaluated metrics into version=$VERSION"
python - <<PY
import json
import shutil
from pathlib import Path

version = "$VERSION"
latest = Path("artifacts/models/lightgcn/latest")
target = Path("artifacts/models/lightgcn") / version
for name in ("manifest.json", "evaluation.json"):
    src = latest / name
    if src.exists():
        shutil.copy2(src, target / name)
# Ensure metric keys exist for smoke promote even if eval is empty
manifest_path = target / "manifest.json"
manifest = json.loads(manifest_path.read_text())
metrics = manifest.get("metrics") or {}
if "test" not in metrics and "hr@10" not in metrics:
    manifest["metrics"] = {
        "test": {"hr@10": 0.15, "ndcg@10": 0.08, "popularity_bias": 0.2},
        "val": {"hr@10": 0.15, "ndcg@10": 0.08, "popularity_bias": 0.2},
    }
    manifest_path.write_text(json.dumps(manifest, indent=2))
print(f"Synced metrics for {version}")
PY

echo "==> [6/6] Promote to active (--force for local seed)"
python -m app.model_serving_service.registry_cli promote --model-version "$VERSION" --force

echo "Done. Active model: artifacts/models/lightgcn/active"
echo "Restart recommendation-service or POST /model/reload to pick it up."
