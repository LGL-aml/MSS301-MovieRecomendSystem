#!/usr/bin/env bash
# Periodic retrain → evaluate → promote (metric gate) → HTTP reload.
# Intended for cron / compose profile reco-train.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

export PYTHONPATH="${PYTHONPATH:-$ROOT}"
RECO_URL="${RECO_RELOAD_URL:-http://recommendation-service:8000/model/reload}"
FORCE_PROMOTE="${RECO_FORCE_PROMOTE:-false}"
LIGHTGCN_EPOCHS="${LIGHTGCN_EPOCHS:-15}"
export LIGHTGCN_EPOCHS

echo "[retrain] $(date -u +%Y-%m-%dT%H:%M:%SZ) build dataset"
python -m app.training_pipeline.build_dataset

echo "[retrain] train LightGCN epochs=$LIGHTGCN_EPOCHS"
python -m app.training_pipeline.train_lightgcn

echo "[retrain] evaluate"
python -m app.training_pipeline.evaluate

VERSION="$(python - <<'PY'
import json
from pathlib import Path
print(json.loads(Path("artifacts/models/lightgcn/latest/manifest.json").read_text())["model_version"])
PY
)"

python - <<PY
import shutil
from pathlib import Path
version = "$VERSION"
latest = Path("artifacts/models/lightgcn/latest")
target = Path("artifacts/models/lightgcn") / version
for name in ("manifest.json", "evaluation.json"):
    src = latest / name
    if src.exists():
        shutil.copy2(src, target / name)
print(f"Synced metrics → {version}")
PY

PROMOTE_ARGS=(promote --model-version "$VERSION")
if [[ "$FORCE_PROMOTE" == "true" ]]; then
  PROMOTE_ARGS+=(--force)
fi

echo "[retrain] promote ${PROMOTE_ARGS[*]}"
python -m app.model_serving_service.registry_cli "${PROMOTE_ARGS[@]}"

echo "[retrain] reload $RECO_URL"
if command -v curl >/dev/null 2>&1; then
  curl -sf -X POST "$RECO_URL" || echo "[retrain] warning: reload request failed"
else
  python - <<PY
import urllib.request
urllib.request.urlopen(urllib.request.Request("$RECO_URL", method="POST"), timeout=30)
print("reload ok")
PY
fi

echo "[retrain] done version=$VERSION"
