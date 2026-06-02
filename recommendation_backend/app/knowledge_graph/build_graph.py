import argparse
from datetime import UTC, datetime

from app.knowledge_graph.graph_store import PostgresGraphStore
from app.shared.movie_client import PhimApiClient
from app.shared.schemas import MovieMetadata


def build_persistent_movie_graph(
    movies: list[MovieMetadata],
    dataset_version: str,
    graph_version: str,
    activate: bool = True,
    store: PostgresGraphStore | None = None,
) -> dict:
    graph_store = store or PostgresGraphStore()
    graph_store.create_graph_version_sync(
        graph_version=graph_version,
        source_dataset_version=dataset_version,
        metadata_snapshot_version=datetime.now(UTC).strftime("metadata_%Y%m%d_%H%M%S"),
        status="candidate",
    )
    entity_count = 0
    edge_count = 0
    for movie in movies:
        movie_entity_id = graph_store.upsert_entity_sync(
            "movie",
            movie.movie_id,
            movie.title,
            movie.model_dump(),
        )
        entity_count += 1
        for genre in movie.genres:
            target_id = graph_store.upsert_entity_sync("genre", genre, genre)
            graph_store.upsert_edge_sync(graph_version, movie_entity_id, target_id, "HAS_GENRE")
            entity_count += 1
            edge_count += 1
        for country in movie.countries:
            target_id = graph_store.upsert_entity_sync("country", country, country)
            graph_store.upsert_edge_sync(graph_version, movie_entity_id, target_id, "FROM_COUNTRY")
            entity_count += 1
            edge_count += 1
        if movie.year is not None:
            year = str(movie.year)
            target_id = graph_store.upsert_entity_sync("year", year, year)
            graph_store.upsert_edge_sync(graph_version, movie_entity_id, target_id, "RELEASED_IN")
            entity_count += 1
            edge_count += 1
    if activate and edge_count > 0:
        graph_store.activate_graph_version_sync(graph_version)
    return {
        "graph_version": graph_version,
        "dataset_version": dataset_version,
        "movies": len(movies),
        "entities_seen": entity_count,
        "edges_seen": edge_count,
        "activated": activate and edge_count > 0,
    }


def load_movie_metadata(limit: int) -> list[MovieMetadata]:
    return PhimApiClient().latest_movies(limit=limit)


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--dataset-version", required=True)
    parser.add_argument("--graph-version", required=True)
    parser.add_argument("--limit", type=int, default=100)
    parser.add_argument("--no-activate", action="store_true")
    args = parser.parse_args()
    result = build_persistent_movie_graph(
        movies=load_movie_metadata(args.limit),
        dataset_version=args.dataset_version,
        graph_version=args.graph_version,
        activate=not args.no_activate,
    )
    print(result)


if __name__ == "__main__":
    main()
