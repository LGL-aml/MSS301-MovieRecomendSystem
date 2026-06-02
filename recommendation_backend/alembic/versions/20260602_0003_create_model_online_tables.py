"""create model registry and online feedback tables

Revision ID: 20260602_0003
Revises: 20260602_0002
Create Date: 2026-06-02
"""

from collections.abc import Sequence

import sqlalchemy as sa
from sqlalchemy.dialects import postgresql

from alembic import op

revision: str = "20260602_0003"
down_revision: str | None = "20260602_0002"
branch_labels: str | Sequence[str] | None = None
depends_on: str | Sequence[str] | None = None


def upgrade() -> None:
    op.create_table(
        "model_versions",
        sa.Column("id", postgresql.UUID(as_uuid=True), nullable=False),
        sa.Column("model_version", sa.String(length=255), nullable=False),
        sa.Column("dataset_version", sa.String(length=255), nullable=False),
        sa.Column("graph_version", sa.String(length=255), nullable=True),
        sa.Column("status", sa.String(length=32), nullable=False),
        sa.Column("metrics_json", sa.JSON(), nullable=False),
        sa.Column("artifact_paths_json", sa.JSON(), nullable=False),
        sa.Column("created_at", sa.DateTime(timezone=True), nullable=False),
        sa.Column("activated_at", sa.DateTime(timezone=True), nullable=True),
        sa.Column("archived_at", sa.DateTime(timezone=True), nullable=True),
        sa.PrimaryKeyConstraint("id"),
        sa.UniqueConstraint("model_version"),
    )
    op.create_index("idx_model_versions_status", "model_versions", ["status"])
    op.create_index("idx_model_versions_dataset", "model_versions", ["dataset_version"])

    op.create_table(
        "recommendation_impressions",
        sa.Column("id", postgresql.UUID(as_uuid=True), nullable=False),
        sa.Column("request_id", sa.String(length=255), nullable=False),
        sa.Column("user_id", sa.String(length=255), nullable=True),
        sa.Column("movie_id", sa.String(length=255), nullable=False),
        sa.Column("rank", sa.Integer(), nullable=False),
        sa.Column("score", sa.Float(), nullable=False),
        sa.Column("lightgcn_score", sa.Float(), nullable=True),
        sa.Column("graph_score", sa.Float(), nullable=True),
        sa.Column("diversity_score", sa.Float(), nullable=True),
        sa.Column("model_version", sa.String(length=255), nullable=True),
        sa.Column("dataset_version", sa.String(length=255), nullable=True),
        sa.Column("graph_version", sa.String(length=255), nullable=True),
        sa.Column("candidate_source", sa.String(length=255), nullable=False),
        sa.Column("reason_code", sa.String(length=255), nullable=False),
        sa.Column("created_at", sa.DateTime(timezone=True), nullable=False),
        sa.PrimaryKeyConstraint("id"),
    )
    op.create_index(
        "idx_recommendation_impressions_request",
        "recommendation_impressions",
        ["request_id"],
    )
    op.create_index(
        "idx_recommendation_impressions_user",
        "recommendation_impressions",
        ["user_id"],
    )
    op.create_index(
        "idx_recommendation_impressions_movie",
        "recommendation_impressions",
        ["movie_id"],
    )

    op.create_table(
        "recommendation_feedback_events",
        sa.Column("id", postgresql.UUID(as_uuid=True), nullable=False),
        sa.Column("event_id", sa.String(length=255), nullable=False),
        sa.Column("request_id", sa.String(length=255), nullable=False),
        sa.Column("user_id", sa.String(length=255), nullable=False),
        sa.Column("movie_id", sa.String(length=255), nullable=False),
        sa.Column("event_type", sa.String(length=64), nullable=False),
        sa.Column("watch_progress", sa.Float(), nullable=True),
        sa.Column("position", sa.Integer(), nullable=True),
        sa.Column("model_version", sa.String(length=255), nullable=True),
        sa.Column("dataset_version", sa.String(length=255), nullable=True),
        sa.Column("graph_version", sa.String(length=255), nullable=True),
        sa.Column("created_at", sa.DateTime(timezone=True), nullable=False),
        sa.PrimaryKeyConstraint("id"),
        sa.UniqueConstraint("event_id", name="uq_recommendation_feedback_event_id"),
    )
    op.create_index(
        "idx_recommendation_feedback_request",
        "recommendation_feedback_events",
        ["request_id"],
    )
    op.create_index(
        "idx_recommendation_feedback_user",
        "recommendation_feedback_events",
        ["user_id"],
    )
    op.create_index(
        "idx_recommendation_feedback_movie",
        "recommendation_feedback_events",
        ["movie_id"],
    )
    op.create_index(
        "idx_recommendation_feedback_type",
        "recommendation_feedback_events",
        ["event_type"],
    )


def downgrade() -> None:
    op.drop_index("idx_recommendation_feedback_type", table_name="recommendation_feedback_events")
    op.drop_index("idx_recommendation_feedback_movie", table_name="recommendation_feedback_events")
    op.drop_index("idx_recommendation_feedback_user", table_name="recommendation_feedback_events")
    op.drop_index(
        "idx_recommendation_feedback_request",
        table_name="recommendation_feedback_events",
    )
    op.drop_table("recommendation_feedback_events")
    op.drop_index("idx_recommendation_impressions_movie", table_name="recommendation_impressions")
    op.drop_index("idx_recommendation_impressions_user", table_name="recommendation_impressions")
    op.drop_index("idx_recommendation_impressions_request", table_name="recommendation_impressions")
    op.drop_table("recommendation_impressions")
    op.drop_index("idx_model_versions_dataset", table_name="model_versions")
    op.drop_index("idx_model_versions_status", table_name="model_versions")
    op.drop_table("model_versions")
