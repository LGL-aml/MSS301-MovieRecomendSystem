from app.knowledge_graph.graph_store import InMemoryGraphStore
from app.knowledge_graph.schema import EdgeType, GraphNode, NodeType
from app.shared.schemas import MovieMetadata


def build_movie_knowledge_graph(movies: list[MovieMetadata]) -> InMemoryGraphStore:
    store = InMemoryGraphStore()
    for movie in movies:
        movie_node = GraphNode(NodeType.MOVIE, movie.movie_id)
        for genre in movie.genres:
            store.add_edge(movie_node, EdgeType.MOVIE_HAS_GENRE, GraphNode(NodeType.GENRE, genre))
        for country in movie.countries:
            store.add_edge(
                movie_node, EdgeType.MOVIE_FROM_COUNTRY, GraphNode(NodeType.COUNTRY, country)
            )
        if movie.year is not None:
            store.add_edge(
                movie_node,
                EdgeType.MOVIE_RELEASED_IN,
                GraphNode(NodeType.YEAR, str(movie.year)),
            )
    return store

