from functools import lru_cache
from pathlib import Path

from pydantic import Field
from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    model_config = SettingsConfigDict(env_file=".env", env_file_encoding="utf-8", extra="ignore")

    app_name: str = "LauPhim Recommendation Backend"
    app_env: str = "development"
    database_url: str = Field(
        default="postgresql+psycopg://postgres:password@localhost:5432/movie_recommendation_db",
        validation_alias="DATABASE_URL",
    )
    phimapi_base_url: str = "https://phimapi.com"
    phimapi_cache_ttl_seconds: int = 300
    artifacts_dir: Path = Path("artifacts")
    lightgcn_embedding_dim: int = 64
    lightgcn_num_layers: int = 3
    lightgcn_epochs: int = 30
    lightgcn_batch_size: int = 2048
    lightgcn_learning_rate: float = 0.001
    recommendation_min_model_events: int = 5
    recommender_auth_enabled: bool = False
    recommender_api_token: str = "change-me"
    recommender_rate_limit_enabled: bool = True
    recommender_rate_limit_backend: str = "memory"
    recommender_rate_limit_per_minute: int = 60
    recommender_cache_enabled: bool = True
    recommender_cache_backend: str = "memory"
    recommender_cache_ttl_seconds: int = 900
    redis_url: str | None = "redis://localhost:6379/0"
    graph_rag_enabled: bool = False
    knowledge_graph_backend: str = "memory"
    graph_version: str = "kg_disabled"
    rec_score_lightgcn_weight: float = 0.7
    rec_score_graph_weight: float = 0.2
    rec_score_diversity_weight: float = 0.1
    min_hr_at_10: float = 0.1
    min_ndcg_at_10: float = 0.05
    max_popularity_bias: float = 0.8


@lru_cache
def get_settings() -> Settings:
    return Settings()
