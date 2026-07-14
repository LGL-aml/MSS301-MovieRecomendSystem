from datetime import UTC, datetime
from enum import StrEnum
from typing import Self
from uuid import UUID

from pydantic import BaseModel, Field, field_validator, model_validator


class EventType(StrEnum):
    VIEW_DETAIL = "view_detail"
    PLAY = "play"
    WATCH_PROGRESS = "watch_progress"
    WATCH_COMPLETE = "watch_complete"
    FAVORITE = "favorite"
    UNFAVORITE = "unfavorite"
    LIKE = "like"
    DISLIKE = "dislike"
    RATING = "rating"
    RATING_REMOVED = "rating_removed"
    SEARCH_CLICK = "search_click"


class EventCreate(BaseModel):
    user_id: str = Field(min_length=1, max_length=255)
    movie_id: str = Field(min_length=1, max_length=255)
    event_type: EventType
    timestamp: datetime | None = Field(default=None, validate_default=True)
    progress: float | None = Field(default=None, ge=0, le=1)
    watch_duration_seconds: int | None = Field(default=None, ge=0)
    session_id: str | None = Field(default=None, max_length=255)
    rating: int | None = Field(default=None, ge=1, le=5)

    @model_validator(mode="after")
    def validate_rating_event(self) -> Self:
        if self.event_type == EventType.RATING and self.rating is None:
            raise ValueError("rating is required for rating events")
        return self

    @field_validator("timestamp")
    @classmethod
    def default_timezone(cls, value: datetime | None) -> datetime:
        if value is None:
            return datetime.now(UTC)
        if value.tzinfo is None:
            return value.replace(tzinfo=UTC)
        return value


class EventRead(BaseModel):
    id: UUID
    user_id: str
    movie_id: str
    event_type: EventType
    event_weight: float
    timestamp: datetime
    progress: float | None
    watch_duration_seconds: int | None
    session_id: str | None
    rating: int | None
    created_at: datetime

    model_config = {"from_attributes": True}


class MovieStats(BaseModel):
    movie_id: str
    total_events: int
    positive_events: int
    negative_events: int
    total_weight: float


class UserInteractionProfile(BaseModel):
    user_id: str
    positive_event_count: int
    recent_movie_ids: list[str]
    top_genres: list[str]
    top_countries: list[str]
