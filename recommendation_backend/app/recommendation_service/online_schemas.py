from enum import StrEnum

from pydantic import BaseModel, Field


class FeedbackEventType(StrEnum):
    IMPRESSION = "impression"
    CLICK = "click"
    PLAY = "play"
    WATCH_PROGRESS = "watch_progress"
    WATCH_COMPLETE = "watch_complete"
    LIKE = "like"
    DISLIKE = "dislike"
    FAVORITE = "favorite"


class ImpressionCreate(BaseModel):
    request_id: str = Field(min_length=1)
    user_id: str | None = None
    movie_id: str = Field(min_length=1)
    rank: int = Field(ge=1)
    score: float
    lightgcn_score: float | None = None
    graph_score: float | None = None
    diversity_score: float | None = None
    model_version: str | None = None
    dataset_version: str | None = None
    graph_version: str | None = None
    experiment_variant: str | None = None
    candidate_source: str = Field(min_length=1)
    reason_code: str = Field(min_length=1)


class ImpressionBatchCreate(BaseModel):
    impressions: list[ImpressionCreate] = Field(min_length=1)


class FeedbackCreate(BaseModel):
    event_id: str = Field(min_length=1)
    request_id: str = Field(min_length=1)
    user_id: str = Field(min_length=1)
    movie_id: str = Field(min_length=1)
    event_type: FeedbackEventType
    watch_progress: float | None = Field(default=None, ge=0.0, le=1.0)
    position: int | None = Field(default=None, ge=1)
    model_version: str | None = None
    dataset_version: str | None = None
    graph_version: str | None = None


class OnlineEventAck(BaseModel):
    stored: int
    duplicate: bool = False
