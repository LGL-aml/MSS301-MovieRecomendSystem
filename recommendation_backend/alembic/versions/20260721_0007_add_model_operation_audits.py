"""add model operation audit trail

Revision ID: 20260721_0007
Revises: 20260721_0006
"""

import sqlalchemy as sa
from sqlalchemy.dialects import postgresql

from alembic import op

revision = "20260721_0007"
down_revision = "20260721_0006"
branch_labels = None
depends_on = None


def upgrade() -> None:
    op.create_table(
        "model_operation_audits",
        sa.Column("id", postgresql.UUID(as_uuid=True), nullable=False),
        sa.Column("action", sa.String(length=32), nullable=False),
        sa.Column("from_model_version", sa.String(length=255), nullable=True),
        sa.Column("to_model_version", sa.String(length=255), nullable=True),
        sa.Column("actor_id", sa.String(length=255), nullable=False),
        sa.Column("reason", sa.Text(), nullable=True),
        sa.Column("created_at", sa.DateTime(timezone=True), nullable=False),
        sa.PrimaryKeyConstraint("id"),
    )
    op.create_index(
        "idx_model_operation_audits_action",
        "model_operation_audits",
        ["action"],
    )
    op.create_index(
        "idx_model_operation_audits_target",
        "model_operation_audits",
        ["to_model_version"],
    )
    op.create_index(
        "idx_model_operation_audits_created",
        "model_operation_audits",
        ["created_at"],
    )


def downgrade() -> None:
    op.drop_index("idx_model_operation_audits_created", table_name="model_operation_audits")
    op.drop_index("idx_model_operation_audits_target", table_name="model_operation_audits")
    op.drop_index("idx_model_operation_audits_action", table_name="model_operation_audits")
    op.drop_table("model_operation_audits")
