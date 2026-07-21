from datetime import UTC, datetime
from uuid import uuid4

from sqlalchemy import DateTime, Float, Integer, String, UniqueConstraint, Uuid
from sqlalchemy.orm import Mapped, mapped_column

from app.core.database import Base


class RecommendationImpression(Base):
    __tablename__ = "recommendation_impressions"
    __table_args__ = (UniqueConstraint("event_id", name="uq_recommendation_impression_event_id"),)

    id: Mapped[str] = mapped_column(Uuid(as_uuid=True), primary_key=True, default=uuid4)
    event_id: Mapped[str] = mapped_column(
        String(255), nullable=False, default=lambda: f"legacy-exposed:{uuid4()}"
    )
    event_type: Mapped[str] = mapped_column(
        String(32), index=True, nullable=False, default="exposed"
    )
    request_id: Mapped[str] = mapped_column(String(255), index=True)
    slate_id: Mapped[str | None] = mapped_column(String(255), index=True, nullable=True)
    user_id: Mapped[str | None] = mapped_column(String(255), index=True, nullable=True)
    movie_id: Mapped[str] = mapped_column(String(255), index=True)
    rank: Mapped[int] = mapped_column(Integer)
    score: Mapped[float] = mapped_column(Float)
    lightgcn_score: Mapped[float | None] = mapped_column(Float, nullable=True)
    graph_score: Mapped[float | None] = mapped_column(Float, nullable=True)
    diversity_score: Mapped[float | None] = mapped_column(Float, nullable=True)
    model_version: Mapped[str | None] = mapped_column(String(255), nullable=True)
    dataset_version: Mapped[str | None] = mapped_column(String(255), nullable=True)
    graph_version: Mapped[str | None] = mapped_column(String(255), nullable=True)
    experiment_id: Mapped[str | None] = mapped_column(String(255), index=True, nullable=True)
    experiment_variant: Mapped[str | None] = mapped_column(String(64), nullable=True)
    surface: Mapped[str] = mapped_column(String(64), index=True, nullable=False, default="home")
    event_schema_version: Mapped[str] = mapped_column(String(32), nullable=False, default="v2")
    viewport_ms: Mapped[int | None] = mapped_column(Integer, nullable=True)
    candidate_source: Mapped[str] = mapped_column(String(255))
    reason_code: Mapped[str] = mapped_column(String(255))
    created_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), default=lambda: datetime.now(UTC), nullable=False
    )


class RecommendationFeedbackEvent(Base):
    __tablename__ = "recommendation_feedback_events"
    __table_args__ = (UniqueConstraint("event_id", name="uq_recommendation_feedback_event_id"),)

    id: Mapped[str] = mapped_column(Uuid(as_uuid=True), primary_key=True, default=uuid4)
    event_id: Mapped[str] = mapped_column(String(255), nullable=False)
    request_id: Mapped[str] = mapped_column(String(255), index=True)
    user_id: Mapped[str] = mapped_column(String(255), index=True)
    movie_id: Mapped[str] = mapped_column(String(255), index=True)
    event_type: Mapped[str] = mapped_column(String(64), index=True)
    watch_progress: Mapped[float | None] = mapped_column(Float, nullable=True)
    position: Mapped[int | None] = mapped_column(Integer, nullable=True)
    model_version: Mapped[str | None] = mapped_column(String(255), nullable=True)
    dataset_version: Mapped[str | None] = mapped_column(String(255), nullable=True)
    graph_version: Mapped[str | None] = mapped_column(String(255), nullable=True)
    created_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), default=lambda: datetime.now(UTC), nullable=False
    )
