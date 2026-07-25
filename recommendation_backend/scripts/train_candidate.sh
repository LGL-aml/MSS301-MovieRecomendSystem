#!/usr/bin/env bash
# Build, train and evaluate a candidate. Promotion is always an operator decision.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"
export PYTHONPATH="${PYTHONPATH:-$ROOT}"

echo "[stage] preparing_data"
python -m app.training_pipeline.build_dataset

echo "[stage] training"
python -m app.training_pipeline.train_lightgcn

echo "[stage] evaluating"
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
print(f"[stage] awaiting_approval model={version}")
PY
