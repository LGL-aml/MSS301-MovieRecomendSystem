from datetime import UTC, datetime
from uuid import uuid4

from sqlalchemy import JSON, DateTime, Float, ForeignKey, String, UniqueConstraint, Uuid
from sqlalchemy.orm import Mapped, mapped_column

from app.core.database import Base


class KnowledgeGraphVersion(Base):
    __tablename__ = "kg_versions"

    id: Mapped[str] = mapped_column(Uuid(as_uuid=True), primary_key=True, default=uuid4)
    graph_version: Mapped[str] = mapped_column(String(255), unique=True, index=True)
    status: Mapped[str] = mapped_column(String(32), index=True)
    source_dataset_version: Mapped[str | None] = mapped_column(String(255), nullable=True)
    metadata_snapshot_version: Mapped[str | None] = mapped_column(String(255), nullable=True)
    created_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), default=lambda: datetime.now(UTC), nullable=False
    )
    activated_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True), nullable=True)


class KnowledgeGraphEntity(Base):
    __tablename__ = "kg_entities"
    __table_args__ = (
        UniqueConstraint("entity_type", "external_id", name="uq_kg_entities_type_external_id"),
    )

    id: Mapped[str] = mapped_column(Uuid(as_uuid=True), primary_key=True, default=uuid4)
    entity_type: Mapped[str] = mapped_column(String(64), nullable=False)
    external_id: Mapped[str] = mapped_column(String(255), nullable=False)
    name: Mapped[str] = mapped_column(String(512), nullable=False)
    normalized_name: Mapped[str] = mapped_column(String(512), nullable=False)
    metadata_json: Mapped[dict] = mapped_column(JSON, default=dict, nullable=False)
    created_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), default=lambda: datetime.now(UTC), nullable=False
    )
    updated_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True),
        default=lambda: datetime.now(UTC),
        onupdate=lambda: datetime.now(UTC),
        nullable=False,
    )


class KnowledgeGraphEdge(Base):
    __tablename__ = "kg_edges"
    __table_args__ = (
        UniqueConstraint(
            "graph_version",
            "source_entity_id",
            "target_entity_id",
            "relation_type",
            name="uq_kg_edges_version_source_target_relation",
        ),
    )

    id: Mapped[str] = mapped_column(Uuid(as_uuid=True), primary_key=True, default=uuid4)
    graph_version: Mapped[str] = mapped_column(String(255), index=True)
    source_entity_id: Mapped[str] = mapped_column(
        Uuid(as_uuid=True), ForeignKey("kg_entities.id"), nullable=False
    )
    target_entity_id: Mapped[str] = mapped_column(
        Uuid(as_uuid=True), ForeignKey("kg_entities.id"), nullable=False
    )
    relation_type: Mapped[str] = mapped_column(String(64), nullable=False)
    weight: Mapped[float] = mapped_column(Float, default=1.0, nullable=False)
    metadata_json: Mapped[dict] = mapped_column(JSON, default=dict, nullable=False)
    created_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), default=lambda: datetime.now(UTC), nullable=False
    )
