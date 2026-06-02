from dataclasses import dataclass, field
from enum import StrEnum


class NodeType(StrEnum):
    MOVIE = "Movie"
    GENRE = "Genre"
    ACTOR = "Actor"
    DIRECTOR = "Director"
    COUNTRY = "Country"
    YEAR = "Year"
    TAG = "Tag"


class EdgeType(StrEnum):
    MOVIE_HAS_GENRE = "MOVIE_HAS_GENRE"
    MOVIE_ACTED_BY = "MOVIE_ACTED_BY"
    MOVIE_DIRECTED_BY = "MOVIE_DIRECTED_BY"
    MOVIE_FROM_COUNTRY = "MOVIE_FROM_COUNTRY"
    MOVIE_RELEASED_IN = "MOVIE_RELEASED_IN"
    MOVIE_HAS_TAG = "MOVIE_HAS_TAG"


@dataclass(frozen=True)
class GraphNode:
    node_type: NodeType
    value: str


@dataclass(frozen=True)
class GraphEdge:
    source: GraphNode
    edge_type: EdgeType
    target: GraphNode


@dataclass(frozen=True)
class EvidenceItem:
    type: str
    value: str
    matched_from_movie_ids: list[str]
    weight: float

    def to_dict(self) -> dict:
        return {
            "type": self.type,
            "value": self.value,
            "matched_from_movie_ids": self.matched_from_movie_ids,
            "weight": self.weight,
        }


@dataclass
class GraphEvidence:
    movie_id: str
    graph_score: float
    evidence: list[EvidenceItem] = field(default_factory=list)

