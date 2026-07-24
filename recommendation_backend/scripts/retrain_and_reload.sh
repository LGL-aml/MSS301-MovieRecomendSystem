#!/usr/bin/env bash
# Backward-compatible one-shot entrypoint. Training only creates a candidate;
# promotion remains an explicit audited operator decision.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

export PYTHONPATH="${PYTHONPATH:-$ROOT}"
bash "$ROOT/scripts/train_candidate.sh"
echo "[retrain] candidate ready; waiting for operator approval"
