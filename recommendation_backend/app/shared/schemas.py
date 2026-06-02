from pydantic import BaseModel, Field


class MovieMetadata(BaseModel):
    movie_id: str
    title: str
    original_title: str | None = None
    slug: str
    poster_url: str | None = None
    thumb_url: str | None = None
    genres: list[str] = Field(default_factory=list)
    countries: list[str] = Field(default_factory=list)
    year: int | None = None
    tmdb_id: str | None = None
    is_active: bool | None = None
    is_deleted: bool | None = None
    is_available: bool | None = None
    age_rating: int | None = None


class RecommendationItem(BaseModel):
    movie_id: str
    score: float
    reason: str
    source: str
    reason_detail: str | None = None
    movie: MovieMetadata | None = None
    evidence: list[dict] = Field(default_factory=list)
    graph_score: float | None = None


class RecommendationResponse(BaseModel):
    user_id: str | None = None
    items: list[RecommendationItem]
    trace: dict | None = None
