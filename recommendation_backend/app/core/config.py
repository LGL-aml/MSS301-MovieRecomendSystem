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
    reco_autoload_model: bool = Field(default=True, validation_alias="RECO_AUTOLOAD_MODEL")
    lightgcn_embedding_dim: int = 64
    lightgcn_num_layers: int = 3
    lightgcn_epochs: int = 30
    lightgcn_batch_size: int = 2048
    lightgcn_learning_rate: float = 0.001
    # Early stopping: evaluate val NDCG@10 every N epochs, stop after
    # `patience` evaluations without improvement (0 disables).
    lightgcn_eval_every: int = 5
    lightgcn_early_stop_patience: int = 3
    recommendation_min_model_events: int = 5
    # A/B experimentation: deterministic user bucketing. Variants are
    # "name:percent" pairs; percents must sum to 100.
    reco_experiment_enabled: bool = True
    reco_experiment_name: str = "home_exploration_v1"
    reco_experiment_variants: str = "control:50,explore:50"
    # Exploration: fraction of home slots replaced with fresh candidates to
    # combat feedback-loop bias. Applies to the "explore" variant only when
    # the experiment is enabled, otherwise to all users. 0 disables.
    reco_exploration_epsilon: float = 0.1
    # Experiment decision guardrails. P1 reports recommendations only; it
    # never auto-promotes a variant without an operator decision.
    reco_experiment_min_exposures_per_variant: int = 1000
    reco_experiment_ctr_guardrail_relative_drop: float = 0.1
    reco_experiment_dislike_guardrail_absolute_increase: float = 0.02
    # Impression fatigue: hide items shown >= threshold times within the
    # window without any click/play from that user (0 disables).
    reco_fatigue_impressions_threshold: int = 6
    reco_fatigue_window_days: int = 14
    # Training-data time decay half-life in days (0 disables decay).
    dataset_half_life_days: float = 90.0
    # Data-quality gate checked before training.
    dataset_min_interactions: int = 10
    dataset_min_users: int = 2
    dataset_min_movies: int = 2
    # Non-bypassable production model gate. Metric overrides may never promote
    # a toy or seeded artifact into serving.
    promotion_min_interactions: int = 1000
    promotion_min_users: int = 100
    promotion_min_movies: int = 100
    promotion_reject_synthetic_users: bool = True
    telemetry_delivery_warning_rate: float = 0.2
    telemetry_orphan_feedback_warning_rate: float = 0.01
    telemetry_stale_minutes: int = 60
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

    # Vault Configurations
    vault_enabled: bool = False
    vault_url: str = "http://localhost:8200"
    vault_token: str = "my-root-token"
    vault_path: str = "secret/data/recommendation-service"


@lru_cache
def get_settings() -> Settings:
    settings = Settings()
    if settings.vault_enabled:
        try:
            import hvac
            client = hvac.Client(url=settings.vault_url, token=settings.vault_token)
            if client.is_authenticated():
                path = settings.vault_path
                mount_point = "secret"
                if path.startswith("secret/data/"):
                    path = path[12:]
                elif path.startswith("secret/"):
                    path = path[7:]

                response = client.secrets.kv.v2.read_secret_version(
                    path=path,
                    mount_point=mount_point
                )
                if response and "data" in response and "data" in response["data"]:
                    secret_data = response["data"]["data"]
                    for key, val in secret_data.items():
                        lowered_key = key.lower()
                        if hasattr(settings, lowered_key):
                            setattr(settings, lowered_key, val)
        except Exception as e:
            import logging
            logging.getLogger(__name__).warning(f"Failed to load secrets from Vault: {e}")
    return settings
