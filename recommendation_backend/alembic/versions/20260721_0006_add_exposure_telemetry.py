"""separate served and exposed recommendation telemetry

Revision ID: 20260721_0006
Revises: 20260718_0005
"""

import sqlalchemy as sa

from alembic import op

revision = "20260721_0006"
down_revision = "20260718_0005"
branch_labels = None
depends_on = None


def upgrade() -> None:
    op.add_column(
        "recommendation_impressions",
        sa.Column("event_id", sa.String(255), nullable=True),
    )
    op.add_column(
        "recommendation_impressions",
        sa.Column("event_type", sa.String(32), nullable=False, server_default="served"),
    )
    op.add_column(
        "recommendation_impressions",
        sa.Column("slate_id", sa.String(255), nullable=True),
    )
    op.add_column(
        "recommendation_impressions", sa.Column("experiment_id", sa.String(255), nullable=True)
    )
    op.add_column(
        "recommendation_impressions",
        sa.Column("surface", sa.String(64), nullable=False, server_default="home"),
    )
    op.add_column(
        "recommendation_impressions",
        sa.Column("event_schema_version", sa.String(32), nullable=False, server_default="v1"),
    )
    op.add_column(
        "recommendation_impressions",
        sa.Column("viewport_ms", sa.Integer(), nullable=True),
    )

    op.execute(
        """
        UPDATE recommendation_impressions
        SET event_id = 'legacy-served:' || id::text
        WHERE event_id IS NULL
        """
    )
    op.alter_column("recommendation_impressions", "event_id", nullable=False)
    op.alter_column(
        "recommendation_impressions",
        "event_type",
        server_default="exposed",
    )
    op.alter_column(
        "recommendation_impressions",
        "event_schema_version",
        server_default="v2",
    )
    op.create_unique_constraint(
        "uq_recommendation_impression_event_id", "recommendation_impressions", ["event_id"]
    )
    op.create_index(
        "idx_recommendation_impressions_event_type",
        "recommendation_impressions",
        ["event_type"],
    )
    op.create_index(
        "idx_recommendation_impressions_slate",
        "recommendation_impressions",
        ["slate_id"],
    )
    op.create_index(
        "idx_recommendation_impressions_experiment",
        "recommendation_impressions",
        ["experiment_id"],
    )
    op.create_index(
        "idx_recommendation_impressions_surface", "recommendation_impressions", ["surface"]
    )


def downgrade() -> None:
    op.drop_index("idx_recommendation_impressions_surface", table_name="recommendation_impressions")
    op.drop_index(
        "idx_recommendation_impressions_experiment",
        table_name="recommendation_impressions",
    )
    op.drop_index("idx_recommendation_impressions_slate", table_name="recommendation_impressions")
    op.drop_index(
        "idx_recommendation_impressions_event_type",
        table_name="recommendation_impressions",
    )
    op.drop_constraint(
        "uq_recommendation_impression_event_id",
        "recommendation_impressions",
        type_="unique",
    )
    op.drop_column("recommendation_impressions", "viewport_ms")
    op.drop_column("recommendation_impressions", "event_schema_version")
    op.drop_column("recommendation_impressions", "surface")
    op.drop_column("recommendation_impressions", "experiment_id")
    op.drop_column("recommendation_impressions", "slate_id")
    op.drop_column("recommendation_impressions", "event_type")
    op.drop_column("recommendation_impressions", "event_id")
