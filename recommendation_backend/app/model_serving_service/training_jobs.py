from __future__ import annotations

import json
import logging
import os
import subprocess
import sys
import threading
from datetime import UTC, datetime
from pathlib import Path
from uuid import uuid4

from app.core.config import get_settings

logger = logging.getLogger(__name__)

_lock = threading.Lock()
_process: subprocess.Popen[str] | None = None
_active_job_id: str | None = None


def training_status() -> dict:
    """Return the last durable job state and scheduler configuration."""
    state = _read_state()
    if state.get("status") == "running" and state.get("job_id"):
        log_path = _job_dir() / f"{state['job_id']}.log"
        if log_path.exists():
            state["log_tail"] = _tail(log_path)
            state["stage"] = _stage_from_log(state["log_tail"])
    state["auto_build"] = {
        "enabled": os.getenv("RECO_AUTO_TRAIN_ENABLED", "false").lower() == "true",
        "interval_seconds": int(os.getenv("RECO_RETRAIN_INTERVAL_SECONDS", "604800")),
        "policy": "candidate_only",
    }
    return state


def start_training(*, actor_id: str, reason: str) -> dict:
    global _active_job_id, _process
    with _lock:
        if _active_job_id is not None:
            raise RuntimeError("Một phiên huấn luyện đang chạy. Vui lòng chờ phiên hiện tại hoàn tất.")
        if _process is not None and _process.poll() is None:
            raise RuntimeError("Một phiên huấn luyện đang chạy. Vui lòng chờ phiên hiện tại hoàn tất.")
        existing = _read_state()
        if existing.get("status") in {"queued", "running"}:
            # A service restart can leave a stale state behind; only keep it when
            # the recorded process still exists on this host.
            pid = existing.get("pid")
            if isinstance(pid, int) and _pid_alive(pid):
                raise RuntimeError("Một phiên huấn luyện đang chạy. Vui lòng chờ phiên hiện tại hoàn tất.")

        job_id = str(uuid4())
        _active_job_id = job_id
        state = {
            "job_id": job_id,
            "status": "queued",
            "stage": "queued",
            "actor_id": actor_id,
            "reason": reason,
            "created_at": _now(),
            "started_at": None,
            "finished_at": None,
            "model_version": None,
            "error": None,
            "log_tail": [],
        }
        _write_state(state)
        thread = threading.Thread(target=_run_job, args=(state,), daemon=True)
        thread.start()
        return training_status()


def _run_job(state: dict) -> None:
    global _active_job_id, _process
    script = Path(__file__).resolve().parents[2] / "scripts" / "train_candidate.sh"
    log_path = _job_dir() / f"{state['job_id']}.log"
    state.update(status="running", stage="preparing_data", started_at=_now())
    _write_state(state)
    try:
        with log_path.open("w", encoding="utf-8") as output:
            _process = subprocess.Popen(
                ["bash", str(script)],
                cwd=str(Path(__file__).resolve().parents[2]),
                stdout=output,
                stderr=subprocess.STDOUT,
                text=True,
            )
            state["pid"] = _process.pid
            _write_state(state)
            return_code = _process.wait()
        state["log_tail"] = _tail(log_path)
        if return_code != 0:
            raise RuntimeError(_last_error(state["log_tail"]) or "Huấn luyện không thành công")
        manifest_path = get_settings().artifacts_dir / "models" / "lightgcn" / "latest" / "manifest.json"
        manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
        state.update(
            status="succeeded",
            stage="awaiting_approval",
            model_version=manifest.get("model_version"),
            error=None,
        )
    except Exception as exc:
        logger.exception("Recommendation training job failed")
        state.update(status="failed", stage="failed", error=str(exc)[:1000])
        if log_path.exists():
            state["log_tail"] = _tail(log_path)
    finally:
        state["finished_at"] = _now()
        state.pop("pid", None)
        _write_state(state)
        _process = None
        _active_job_id = None


def _job_dir() -> Path:
    path = get_settings().artifacts_dir / "training_jobs"
    path.mkdir(parents=True, exist_ok=True)
    return path


def _state_path() -> Path:
    return _job_dir() / "latest.json"


def _read_state() -> dict:
    path = _state_path()
    if not path.exists():
        return {"status": "idle", "stage": "idle", "job_id": None}
    try:
        return json.loads(path.read_text(encoding="utf-8"))
    except (OSError, json.JSONDecodeError):
        return {"status": "idle", "stage": "idle", "job_id": None}


def _write_state(state: dict) -> None:
    path = _state_path()
    temporary = path.with_suffix(".tmp")
    temporary.write_text(json.dumps(state, ensure_ascii=False, indent=2), encoding="utf-8")
    temporary.replace(path)


def _tail(path: Path, lines: int = 20) -> list[str]:
    return path.read_text(encoding="utf-8", errors="replace").splitlines()[-lines:]


def _last_error(lines: list[str]) -> str | None:
    return next((line.strip() for line in reversed(lines) if line.strip()), None)


def _stage_from_log(lines: list[str]) -> str:
    for line in reversed(lines):
        if line.startswith("[stage] "):
            return line.removeprefix("[stage] ").split()[0]
    return "preparing_data"


def _pid_alive(pid: int) -> bool:
    try:
        os.kill(pid, 0)
        return True
    except OSError:
        return False


def _now() -> str:
    return datetime.now(UTC).isoformat()
