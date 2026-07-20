"""Self-healing Alembic migration runner.

Historically the service materialised its schema via two uncoordinated paths:
`Base.metadata.create_all()` in the FastAPI startup hook AND Alembic migrations
in the container CMD. `create_all` never writes to `alembic_version`, so a DB
that already had the tables (but no stamp) made `alembic upgrade head` crash with
`relation "rec_events" already exists`, which — combined with `restart:
unless-stopped` — turned into a crash-loop.

This runner reconciles that state before upgrading: if the schema is already
materialised but Alembic never stamped it, it adopts the current head first, so
`upgrade` becomes a safe no-op instead of trying to re-create existing tables.

Run it as the container entrypoint:  python -m app.core.db_migrate
"""

from __future__ import annotations

import logging

from alembic import command
from alembic.config import Config
from sqlalchemy import inspect, text

from app.core.database import engine

logger = logging.getLogger(__name__)

# A table that is guaranteed to exist once the very first migration (0001) has
# been applied. Used as the "schema is already materialised" sentinel.
SENTINEL_TABLE = "rec_events"


def _current_revision(conn) -> str | None:
    """Return the stamped Alembic revision, or None if never stamped."""
    if not inspect(conn).has_table("alembic_version"):
        return None
    row = conn.execute(text("SELECT version_num FROM alembic_version LIMIT 1")).first()
    return row[0] if row else None


def run_migrations() -> None:
    with engine.connect() as conn:
        tables = set(inspect(conn).get_table_names())
        revision = _current_revision(conn)

    cfg = Config("alembic.ini")

    if SENTINEL_TABLE in tables and revision is None:
        logger.warning(
            "Schema already present but Alembic is unstamped — stamping head to "
            "reconcile before upgrade (avoids duplicate-table crash-loop)."
        )
        command.stamp(cfg, "head")

    command.upgrade(cfg, "head")
    logger.info("Alembic migrations are at head.")


if __name__ == "__main__":
    logging.basicConfig(level=logging.INFO)
    run_migrations()
