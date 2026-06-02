"""create rec_events

Revision ID: 20260602_0001
Revises:
Create Date: 2026-06-02
"""

from collections.abc import Sequence

import sqlalchemy as sa
from sqlalchemy.dialects import postgresql

from alembic import op

revision: str = "20260602_0001"
down_revision: str | None = None
branch_labels: str | Sequence[str] | None = None
depends_on: str | Sequence[str] | None = None


def upgrade() -> None:
    op.create_table(
        "rec_events",
        sa.Column("id", postgresql.UUID(as_uuid=True), nullable=False),
        sa.Column("user_id", sa.String(length=255), nullable=False),
        sa.Column("movie_id", sa.String(length=255), nullable=False),
        sa.Column("event_type", sa.String(length=64), nullable=False),
        sa.Column("event_weight", sa.Float(), nullable=False),
        sa.Column("timestamp", sa.DateTime(timezone=True), nullable=False),
        sa.Column("progress", sa.Float(), nullable=True),
        sa.Column("watch_duration_seconds", sa.Integer(), nullable=True),
        sa.Column("session_id", sa.String(length=255), nullable=True),
        sa.Column("created_at", sa.DateTime(timezone=True), nullable=False),
        sa.PrimaryKeyConstraint("id"),
    )
    op.create_index("ix_rec_events_user_id", "rec_events", ["user_id"])
    op.create_index("ix_rec_events_movie_id", "rec_events", ["movie_id"])
    op.create_index("ix_rec_events_timestamp", "rec_events", ["timestamp"])


def downgrade() -> None:
    op.drop_index("ix_rec_events_timestamp", table_name="rec_events")
    op.drop_index("ix_rec_events_movie_id", table_name="rec_events")
    op.drop_index("ix_rec_events_user_id", table_name="rec_events")
    op.drop_table("rec_events")

