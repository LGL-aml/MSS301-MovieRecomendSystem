"""create knowledge graph tables

Revision ID: 20260602_0002
Revises: 20260602_0001
Create Date: 2026-06-02
"""

from collections.abc import Sequence

import sqlalchemy as sa
from sqlalchemy.dialects import postgresql

from alembic import op

revision: str = "20260602_0002"
down_revision: str | None = "20260602_0001"
branch_labels: str | Sequence[str] | None = None
depends_on: str | Sequence[str] | None = None


def upgrade() -> None:
    op.create_table(
        "kg_versions",
        sa.Column("id", postgresql.UUID(as_uuid=True), nullable=False),
        sa.Column("graph_version", sa.String(length=255), nullable=False),
        sa.Column("status", sa.String(length=32), nullable=False),
        sa.Column("source_dataset_version", sa.String(length=255), nullable=True),
        sa.Column("metadata_snapshot_version", sa.String(length=255), nullable=True),
        sa.Column("created_at", sa.DateTime(timezone=True), nullable=False),
        sa.Column("activated_at", sa.DateTime(timezone=True), nullable=True),
        sa.PrimaryKeyConstraint("id"),
        sa.UniqueConstraint("graph_version"),
    )
    op.create_table(
        "kg_entities",
        sa.Column("id", postgresql.UUID(as_uuid=True), nullable=False),
        sa.Column("entity_type", sa.String(length=64), nullable=False),
        sa.Column("external_id", sa.String(length=255), nullable=False),
        sa.Column("name", sa.String(length=512), nullable=False),
        sa.Column("normalized_name", sa.String(length=512), nullable=False),
        sa.Column("metadata_json", sa.JSON(), nullable=False),
        sa.Column("created_at", sa.DateTime(timezone=True), nullable=False),
        sa.Column("updated_at", sa.DateTime(timezone=True), nullable=False),
        sa.PrimaryKeyConstraint("id"),
        sa.UniqueConstraint(
            "entity_type",
            "external_id",
            name="uq_kg_entities_type_external_id",
        ),
    )
    op.create_table(
        "kg_edges",
        sa.Column("id", postgresql.UUID(as_uuid=True), nullable=False),
        sa.Column("graph_version", sa.String(length=255), nullable=False),
        sa.Column("source_entity_id", postgresql.UUID(as_uuid=True), nullable=False),
        sa.Column("target_entity_id", postgresql.UUID(as_uuid=True), nullable=False),
        sa.Column("relation_type", sa.String(length=64), nullable=False),
        sa.Column("weight", sa.Float(), nullable=False),
        sa.Column("metadata_json", sa.JSON(), nullable=False),
        sa.Column("created_at", sa.DateTime(timezone=True), nullable=False),
        sa.ForeignKeyConstraint(["source_entity_id"], ["kg_entities.id"]),
        sa.ForeignKeyConstraint(["target_entity_id"], ["kg_entities.id"]),
        sa.PrimaryKeyConstraint("id"),
        sa.UniqueConstraint(
            "graph_version",
            "source_entity_id",
            "target_entity_id",
            "relation_type",
            name="uq_kg_edges_version_source_target_relation",
        ),
    )
    op.create_index(
        "idx_kg_entities_type_external_id",
        "kg_entities",
        ["entity_type", "external_id"],
    )
    op.create_index(
        "idx_kg_entities_type_normalized_name",
        "kg_entities",
        ["entity_type", "normalized_name"],
    )
    op.create_index(
        "idx_kg_edges_source_relation",
        "kg_edges",
        ["source_entity_id", "relation_type"],
    )
    op.create_index(
        "idx_kg_edges_target_relation",
        "kg_edges",
        ["target_entity_id", "relation_type"],
    )
    op.create_index("idx_kg_edges_graph_version", "kg_edges", ["graph_version"])
    op.create_index("idx_kg_versions_status", "kg_versions", ["status"])


def downgrade() -> None:
    op.drop_index("idx_kg_versions_status", table_name="kg_versions")
    op.drop_index("idx_kg_edges_graph_version", table_name="kg_edges")
    op.drop_index("idx_kg_edges_target_relation", table_name="kg_edges")
    op.drop_index("idx_kg_edges_source_relation", table_name="kg_edges")
    op.drop_index("idx_kg_entities_type_normalized_name", table_name="kg_entities")
    op.drop_index("idx_kg_entities_type_external_id", table_name="kg_entities")
    op.drop_table("kg_edges")
    op.drop_table("kg_entities")
    op.drop_table("kg_versions")
