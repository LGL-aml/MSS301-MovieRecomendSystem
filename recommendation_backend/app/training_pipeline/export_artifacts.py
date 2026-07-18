from pathlib import Path

from app.core.config import get_settings
from app.training_pipeline.io import ensure_dir


def export_latest() -> Path:
    settings = get_settings()
    root = settings.artifacts_dir / "models" / "lightgcn"
    versions = sorted(
        [
            path
            for path in root.iterdir()
            if path.is_dir() and path.name.startswith("lightgcn_")
        ],
        key=lambda path: path.name,
        reverse=True,
    )
    if not versions:
        raise RuntimeError("No LightGCN model versions found")

    source = versions[0]
    destination = ensure_dir(root / "latest")
    for path in source.iterdir():
        (destination / path.name).write_bytes(path.read_bytes())
    return destination


def main() -> None:
    latest = export_latest()
    print(f"Latest artifact exported to {latest}")


if __name__ == "__main__":
    main()

