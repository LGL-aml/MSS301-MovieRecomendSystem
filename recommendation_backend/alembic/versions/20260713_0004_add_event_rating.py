"""add rating value to recommendation events

Revision ID: 20260713_0004
Revises: 20260602_0003
"""

import sqlalchemy as sa

from alembic import op

revision = "20260713_0004"
down_revision = "20260602_0003"
branch_labels = None
depends_on = None


def upgrade() -> None:
    op.add_column("rec_events", sa.Column("rating", sa.Integer(), nullable=True))


def downgrade() -> None:
    op.drop_column("rec_events", "rating")
