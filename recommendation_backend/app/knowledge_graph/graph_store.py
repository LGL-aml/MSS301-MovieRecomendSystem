from collections import defaultdict
from datetime import UTC, datetime
from typing import Any
from uuid import UUID

from sqlalchemy import select, update
from sqlalchemy.orm import Session

from app.core.database import SessionLocal
from app.knowledge_graph.models import (
    KnowledgeGraphEdge,
    KnowledgeGraphEntity,
    KnowledgeGraphVersion,
)
from app.knowledge_graph.schema import EdgeType, GraphEdge, GraphNode, NodeType

RELATION_TO_ATTRIBUTE = {
    "HAS_GENRE": "genre",
    "ACTED_BY": "actor",
    "DIRECTED_BY": "director",
    "FROM_COUNTRY": "country",
    "RELEASED_IN": "year",
    "HAS_TAG": "tag",
}
EDGE_TYPE_TO_RELATION = {
    EdgeType.MOVIE_HAS_GENRE: "HAS_GENRE",
    EdgeType.MOVIE_ACTED_BY: "ACTED_BY",
    EdgeType.MOVIE_DIRECTED_BY: "DIRECTED_BY",
    EdgeType.MOVIE_FROM_COUNTRY: "FROM_COUNTRY",
    EdgeType.MOVIE_RELEASED_IN: "RELEASED_IN",
    EdgeType.MOVIE_HAS_TAG: "HAS_TAG",
}


class GraphStore:
    async def upsert_entity(self, *args, **kwargs):
        return self.upsert_entity_sync(*args, **kwargs)

    async def upsert_edge(self, *args, **kwargs):
        return self.upsert_edge_sync(*args, **kwargs)

    async def get_movie_neighbors(self, *args, **kwargs):
        return self.get_movie_neighbors_sync(*args, **kwargs)

    async def get_shared_evidence(self, *args, **kwargs):
        return self.get_shared_evidence_sync(*args, **kwargs)

    async def get_active_graph_version(self):
        return self.get_active_graph_version_sync()

    async def activate_graph_version(self, graph_version: str):
        self.activate_graph_version_sync(graph_version)

    async def healthcheck(self) -> bool:
        return self.health_check()

    def upsert_entity_sync(self, *args, **kwargs):
        raise NotImplementedError

    def upsert_edge_sync(self, *args, **kwargs):
        raise NotImplementedError

    def get_movie_neighbors_sync(self, *args, **kwargs):
        raise NotImplementedError

    def get_shared_evidence_sync(self, *args, **kwargs):
        raise NotImplementedError

    def get_active_graph_version_sync(self) -> str | None:
        raise NotImplementedError

    def activate_graph_version_sync(self, graph_version: str) -> None:
        raise NotImplementedError

    def health_check(self) -> bool:
        raise NotImplementedError


class InMemoryGraphStore(GraphStore):
    def __init__(self) -> None:
        self.edges: list[GraphEdge] = []
        self.movie_attributes: dict[str, dict[str, set[str]]] = defaultdict(
            lambda: defaultdict(set)
        )
        self.active_graph_version = "memory_active"

    def add_edge(self, source: GraphNode, edge_type: EdgeType, target: GraphNode) -> None:
        self.edges.append(GraphEdge(source=source, edge_type=edge_type, target=target))
        if source.node_type == NodeType.MOVIE:
            key = _attribute_key(edge_type)
            if key:
                self.movie_attributes[source.value][key].add(target.value)

    def attributes_for_movie(self, movie_id: str) -> dict[str, set[str]]:
        return self.movie_attributes.get(movie_id, {})

    def upsert_entity_sync(
        self,
        entity_type: str,
        external_id: str,
        name: str,
        metadata: dict[str, Any] | None = None,
    ) -> str:
        return f"{entity_type}:{external_id}:{name}:{bool(metadata)}"

    def upsert_edge_sync(
        self,
        graph_version: str,
        source_entity_id: str,
        target_entity_id: str,
        relation_type: str,
        weight: float = 1.0,
        metadata: dict[str, Any] | None = None,
    ) -> str:
        return f"{graph_version}:{source_entity_id}:{target_entity_id}:{relation_type}:{weight}"

    def get_movie_neighbors_sync(
        self, movie_id: str, graph_version: str | None = None
    ) -> dict[str, set[str]]:
        return self.attributes_for_movie(movie_id)

    def get_shared_evidence_sync(
        self,
        candidate_movie_ids: list[str],
        user_history_movie_ids: list[str],
        graph_version: str | None = None,
    ) -> dict[str, dict[str, set[str]]]:
        history_attributes: dict[str, set[str]] = defaultdict(set)
        for movie_id in user_history_movie_ids:
            for attr_type, values in self.attributes_for_movie(movie_id).items():
                history_attributes[attr_type].update(values)
        result: dict[str, dict[str, set[str]]] = {}
        for movie_id in candidate_movie_ids:
            shared: dict[str, set[str]] = {}
            for attr_type, values in self.attributes_for_movie(movie_id).items():
                matches = values & history_attributes.get(attr_type, set())
                if matches:
                    shared[attr_type] = matches
            result[movie_id] = shared
        return result

    def get_active_graph_version_sync(self) -> str | None:
        return self.active_graph_version

    def activate_graph_version_sync(self, graph_version: str) -> None:
        self.active_graph_version = graph_version

    def health_check(self) -> bool:
        probe = GraphNode(NodeType.MOVIE, "__health_movie__")
        self.add_edge(probe, EdgeType.MOVIE_HAS_GENRE, GraphNode(NodeType.GENRE, "__health__"))
        return "__health__" in self.attributes_for_movie("__health_movie__").get("genre", set())


class PostgresGraphStore(GraphStore):
    def __init__(self, db: Session | None = None) -> None:
        self.db = db

    def _session(self):
        if self.db is not None:
            return _ExistingSession(self.db)
        return SessionLocal()

    def upsert_entity_sync(
        self,
        entity_type: str,
        external_id: str,
        name: str,
        metadata: dict[str, Any] | None = None,
    ) -> str:
        normalized_name = normalize_name(name)
        with self._session() as db:
            entity = db.scalar(
                select(KnowledgeGraphEntity).where(
                    KnowledgeGraphEntity.entity_type == entity_type,
                    KnowledgeGraphEntity.external_id == external_id,
                )
            )
            if entity is None:
                entity = KnowledgeGraphEntity(
                    entity_type=entity_type,
                    external_id=external_id,
                    name=name,
                    normalized_name=normalized_name,
                    metadata_json=metadata or {},
                )
                db.add(entity)
            else:
                entity.name = name
                entity.normalized_name = normalized_name
                entity.metadata_json = metadata or {}
            db.commit()
            return str(entity.id)

    def upsert_edge_sync(
        self,
        graph_version: str,
        source_entity_id: str,
        target_entity_id: str,
        relation_type: str,
        weight: float = 1.0,
        metadata: dict[str, Any] | None = None,
    ) -> str:
        source_id = _coerce_uuid(source_entity_id)
        target_id = _coerce_uuid(target_entity_id)
        with self._session() as db:
            edge = db.scalar(
                select(KnowledgeGraphEdge).where(
                    KnowledgeGraphEdge.graph_version == graph_version,
                    KnowledgeGraphEdge.source_entity_id == source_id,
                    KnowledgeGraphEdge.target_entity_id == target_id,
                    KnowledgeGraphEdge.relation_type == relation_type,
                )
            )
            if edge is None:
                edge = KnowledgeGraphEdge(
                    graph_version=graph_version,
                    source_entity_id=source_id,
                    target_entity_id=target_id,
                    relation_type=relation_type,
                    weight=weight,
                    metadata_json=metadata or {},
                )
                db.add(edge)
            else:
                edge.weight = weight
                edge.metadata_json = metadata or {}
            db.commit()
            return str(edge.id)

    def get_movie_neighbors_sync(
        self, movie_id: str, graph_version: str | None = None
    ) -> dict[str, set[str]]:
        version = graph_version or self.get_active_graph_version_sync()
        if not version:
            return {}
        with self._session() as db:
            movie = _get_entity(db, "movie", movie_id)
            if movie is None:
                return {}
            rows = db.execute(
                select(KnowledgeGraphEdge, KnowledgeGraphEntity)
                .join(
                    KnowledgeGraphEntity,
                    KnowledgeGraphEdge.target_entity_id == KnowledgeGraphEntity.id,
                )
                .where(
                    KnowledgeGraphEdge.graph_version == version,
                    KnowledgeGraphEdge.source_entity_id == movie.id,
                )
            ).all()
            attrs: dict[str, set[str]] = defaultdict(set)
            for edge, target in rows:
                attr = RELATION_TO_ATTRIBUTE.get(edge.relation_type)
                if attr:
                    attrs[attr].add(target.external_id)
            return attrs

    def get_shared_evidence_sync(
        self,
        candidate_movie_ids: list[str],
        user_history_movie_ids: list[str],
        graph_version: str | None = None,
    ) -> dict[str, dict[str, set[str]]]:
        history_attributes: dict[str, set[str]] = defaultdict(set)
        for movie_id in user_history_movie_ids:
            for attr_type, values in self.get_movie_neighbors_sync(movie_id, graph_version).items():
                history_attributes[attr_type].update(values)

        result: dict[str, dict[str, set[str]]] = {}
        for movie_id in candidate_movie_ids:
            shared: dict[str, set[str]] = {}
            for attr_type, values in self.get_movie_neighbors_sync(movie_id, graph_version).items():
                matches = values & history_attributes.get(attr_type, set())
                if matches:
                    shared[attr_type] = matches
            result[movie_id] = shared
        return result

    def create_graph_version_sync(
        self,
        graph_version: str,
        source_dataset_version: str | None = None,
        metadata_snapshot_version: str | None = None,
        status: str = "candidate",
    ) -> None:
        with self._session() as db:
            version = db.scalar(
                select(KnowledgeGraphVersion).where(
                    KnowledgeGraphVersion.graph_version == graph_version
                )
            )
            if version is None:
                version = KnowledgeGraphVersion(
                    graph_version=graph_version,
                    status=status,
                    source_dataset_version=source_dataset_version,
                    metadata_snapshot_version=metadata_snapshot_version,
                )
                db.add(version)
            else:
                version.status = status
                version.source_dataset_version = source_dataset_version
                version.metadata_snapshot_version = metadata_snapshot_version
            db.commit()

    def get_active_graph_version_sync(self) -> str | None:
        with self._session() as db:
            version = db.scalar(
                select(KnowledgeGraphVersion)
                .where(KnowledgeGraphVersion.status == "active")
                .order_by(KnowledgeGraphVersion.activated_at.desc())
            )
            return version.graph_version if version else None

    def activate_graph_version_sync(self, graph_version: str) -> None:
        with self._session() as db:
            db.execute(
                update(KnowledgeGraphVersion)
                .where(KnowledgeGraphVersion.status == "active")
                .values(status="archived")
            )
            version = db.scalar(
                select(KnowledgeGraphVersion).where(
                    KnowledgeGraphVersion.graph_version == graph_version
                )
            )
            if version is None:
                version = KnowledgeGraphVersion(graph_version=graph_version, status="active")
                db.add(version)
            version.status = "active"
            version.activated_at = datetime.now(UTC)
            db.commit()

    def health_check(self) -> bool:
        with self._session() as db:
            db.execute(select(KnowledgeGraphVersion).limit(1))
        return True


class _ExistingSession:
    def __init__(self, db: Session) -> None:
        self.db = db

    def __enter__(self) -> Session:
        return self.db

    def __exit__(self, exc_type, exc, tb) -> bool:
        return False


def _get_entity(db: Session, entity_type: str, external_id: str):
    return db.scalar(
        select(KnowledgeGraphEntity).where(
            KnowledgeGraphEntity.entity_type == entity_type,
            KnowledgeGraphEntity.external_id == external_id,
        )
    )


def _attribute_key(edge_type: EdgeType) -> str | None:
    return RELATION_TO_ATTRIBUTE.get(EDGE_TYPE_TO_RELATION.get(edge_type, ""))


def normalize_name(value: str) -> str:
    return " ".join(value.strip().lower().split())


def _coerce_uuid(value):
    if isinstance(value, UUID):
        return value
    return UUID(str(value))
