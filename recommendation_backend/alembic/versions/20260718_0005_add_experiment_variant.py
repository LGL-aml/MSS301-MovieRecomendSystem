"""add experiment_variant to recommendation impressions

Revision ID: 20260718_0005
Revises: 20260713_0004
"""

from alembic import op
import sqlalchemy as sa


revision = "20260718_0005"
down_revision = "20260713_0004"
branch_labels = None
depends_on = None


def upgrade() -> None:
    op.add_column(
        "recommendation_impressions",
        sa.Column("experiment_variant", sa.String(length=64), nullable=True),
    )
    op.create_index(
        "idx_recommendation_impressions_variant",
        "recommendation_impressions",
        ["experiment_variant"],
    )


def downgrade() -> None:
    op.drop_index(
        "idx_recommendation_impressions_variant",
        table_name="recommendation_impressions",
    )
    op.drop_column("recommendation_impressions", "experiment_variant")
