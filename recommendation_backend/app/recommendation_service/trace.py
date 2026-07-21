from dataclasses import asdict, dataclass, field
from time import perf_counter
from uuid import uuid4

from app.core.config import get_settings
from app.knowledge_graph.graph_store import PostgresGraphStore
from app.model_serving_service.model_registry import model_registry


@dataclass
class RecommendationTrace:
    request_id: str
    route_type: str = "home"
    user_id: str | None = None
    model_version: str | None = None
    dataset_version: str | None = None
    graph_version: str = "kg_disabled"
    experiment_id: str | None = None
    experiment_variant: str | None = None
    candidate_sources: list[str] = field(default_factory=list)
    filters_applied: list[str] = field(default_factory=list)
    fallback_used: bool = False
    num_candidates_before_filter: int = 0
    num_candidates_after_filter: int = 0
    latency_ms: dict[str, float] = field(default_factory=dict)
    _start: float = field(default_factory=perf_counter, repr=False)

    def finish(self) -> dict:
        self.latency_ms["total"] = round((perf_counter() - self._start) * 1000, 3)
        data = asdict(self)
        data.pop("_start", None)
        return data


def create_trace(
    user_id: str | None = None,
    request_id: str | None = None,
    route_type: str = "home",
) -> RecommendationTrace:
    settings = get_settings()
    model = model_registry.model
    return RecommendationTrace(
        request_id=request_id or str(uuid4()),
        route_type=route_type,
        user_id=user_id,
        model_version=model.model_version if model else None,
        dataset_version=model.dataset_version if model else None,
        graph_version=_current_graph_version(settings),
    )


def _current_graph_version(settings) -> str:
    if settings.graph_rag_enabled and settings.knowledge_graph_backend == "postgres":
        try:
            return PostgresGraphStore().get_active_graph_version_sync() or settings.graph_version
        except Exception:
            return settings.graph_version
    return settings.graph_version
