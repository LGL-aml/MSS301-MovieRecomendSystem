from pathlib import Path

import numpy as np
import pandas as pd

from app.core.config import get_settings
from app.training_pipeline.baselines import popular_movies_baseline, random_movies_baseline
from app.training_pipeline.io import read_json, write_json
from app.training_pipeline.metrics import aggregate_ranking_metrics

MANIFEST_MISMATCH_MESSAGE = (
    "Model manifest dataset_version does not match dataset manifest dataset_version"
)


def evaluate_latest(
    top_k: int = 10,
    split: str | None = None,
    allow_manifest_mismatch: bool = False,
) -> dict:
    settings = get_settings()
    dataset_dir = settings.artifacts_dir / "datasets"
    model_dir = settings.artifacts_dir / "models" / "lightgcn" / "latest"
    train = _read_split(dataset_dir / "train.parquet")
    val = _read_split(dataset_dir / "val.parquet")
    test = _read_split(dataset_dir / "test.parquet")
    dataset_manifest = _safe_read_json(dataset_dir / "manifest.json")
    model_manifest = _safe_read_json(model_dir / "manifest.json")
    _validate_manifest_match(model_manifest, dataset_manifest, allow_manifest_mismatch)

    requested_splits = _requested_splits(split)
    if train.empty or not model_dir.exists():
        result = _empty_result(model_manifest, dataset_manifest, top_k)
        _write_evaluation(model_dir, result)
        return result

    user_embeddings = np.load(model_dir / "user_embeddings.npy")
    movie_embeddings = np.load(model_dir / "movie_embeddings.npy")
    movie_mapping = read_json(model_dir / "movie_mapping.json")
    index_to_movie = {int(index): movie_id for movie_id, index in movie_mapping.items()}
    popularity = train.groupby("movie_id")["score"].sum().to_dict()

    train_seen_by_user = _train_seen_by_user(train)
    split_frames = {"val": val, "test": test}
    metrics = {}
    baselines = {}
    for split_name in requested_splits:
        split_metrics, split_baselines = _evaluate_split(
            eval_split=split_frames[split_name],
            train=train,
            train_seen_by_user=train_seen_by_user,
            user_embeddings=user_embeddings,
            movie_embeddings=movie_embeddings,
            movie_mapping=movie_mapping,
            index_to_movie=index_to_movie,
            popularity=popularity,
            top_k=top_k,
        )
        metrics[split_name] = split_metrics
        baselines[split_name] = split_baselines

    result = {
        "model_version": model_manifest.get("model_version", "unknown"),
        "dataset_version": dataset_manifest.get("dataset_version", "unknown"),
        "split_strategy": "temporal",
        "k": top_k,
        "metrics": metrics,
        "baselines": baselines,
    }
    _write_evaluation(model_dir, result)
    return result


def _evaluate_split(
    eval_split: pd.DataFrame,
    train: pd.DataFrame,
    train_seen_by_user: dict[str, set[str]],
    user_embeddings: np.ndarray,
    movie_embeddings: np.ndarray,
    movie_mapping: dict,
    index_to_movie: dict[int, str],
    popularity: dict[str, float],
    top_k: int,
) -> tuple[dict[str, float], dict[str, dict[str, float] | dict]]:
    if eval_split.empty:
        return _empty_metrics(top_k), {"popular": {}, "random": {}, "genre": {}}

    relevant_by_user = _relevant_by_known_user(eval_split)
    recommendations_by_user: dict[str, list[str]] = {}
    for user_id, relevant_items in relevant_by_user.items():
        user_rows = eval_split[eval_split["user_id"].astype(str) == user_id]
        known_user_index = user_rows["user_index"].dropna()
        if known_user_index.empty:
            recommendations_by_user[user_id] = []
            continue
        user_index = int(known_user_index.iloc[0])
        scores = movie_embeddings @ user_embeddings[user_index]
        for seen_movie in train_seen_by_user.get(user_id, set()):
            movie_index = movie_mapping.get(seen_movie)
            if movie_index is not None:
                scores[int(movie_index)] = -np.inf
        ranked_indices = np.argsort(scores)[::-1]
        recommendations_by_user[user_id] = [
            index_to_movie[int(index)]
            for index in ranked_indices
            if index_to_movie[int(index)] not in train_seen_by_user.get(user_id, set())
        ][:top_k]
        relevant_by_user[user_id] = relevant_items & set(movie_mapping)

    relevant_by_user = {user: items for user, items in relevant_by_user.items() if items}
    if not relevant_by_user:
        return _empty_metrics(top_k), {"popular": {}, "random": {}, "genre": {}}

    metrics = aggregate_ranking_metrics(
        recommendations_by_user=recommendations_by_user,
        relevant_by_user=relevant_by_user,
        k=top_k,
        catalog_size=len(movie_mapping),
        popularity_by_item={str(k): float(v) for k, v in popularity.items()},
    )
    baselines = _evaluate_baselines(train, relevant_by_user, list(movie_mapping), popularity, top_k)
    return metrics, baselines


def _evaluate_baselines(
    train: pd.DataFrame,
    relevant_by_user: dict[str, set[str]],
    movie_ids: list[str],
    popularity: dict[str, float],
    k: int,
) -> dict[str, dict[str, float] | dict]:
    popular = popular_movies_baseline(train, k)
    random_items = random_movies_baseline(movie_ids, k)
    popular_recs = {user: popular for user in relevant_by_user}
    random_recs = {user: random_items for user in relevant_by_user}
    return {
        "popular": aggregate_ranking_metrics(
            popular_recs, relevant_by_user, k, len(movie_ids), popularity
        ),
        "random": aggregate_ranking_metrics(
            random_recs, relevant_by_user, k, len(movie_ids), popularity
        ),
        "genre": {},
    }


def _relevant_by_known_user(eval_split: pd.DataFrame) -> dict[str, set[str]]:
    known = eval_split[
        eval_split["is_known_user"].fillna(False) & eval_split["is_known_movie"].fillna(False)
    ]
    result: dict[str, set[str]] = {}
    for user_id, rows in known.groupby("user_id"):
        result[str(user_id)] = set(rows["movie_id"].astype(str).tolist())
    return result


def _train_seen_by_user(train: pd.DataFrame) -> dict[str, set[str]]:
    result: dict[str, set[str]] = {}
    for user_id, rows in train.groupby("user_id"):
        result[str(user_id)] = set(rows["movie_id"].astype(str).tolist())
    return result


def _read_split(path: Path) -> pd.DataFrame:
    if not path.exists():
        return pd.DataFrame()
    return pd.read_parquet(path)


def _safe_read_json(path: Path) -> dict:
    if not path.exists():
        return {}
    return read_json(path)


def _write_evaluation(model_dir: Path, result: dict) -> None:
    if not model_dir.exists():
        return
    targets = [model_dir]
    model_version = str(result.get("model_version", ""))
    version_dir = model_dir.parent / model_version
    if model_dir.name == "latest" and model_version and version_dir.exists():
        targets.append(version_dir)
    for target in targets:
        write_json(target / "evaluation.json", result)
        manifest_path = target / "manifest.json"
        if manifest_path.exists():
            manifest = read_json(manifest_path)
            manifest["metrics"] = result["metrics"]
            manifest["evaluation_file"] = str(target / "evaluation.json")
            write_json(manifest_path, manifest)


def _validate_manifest_match(
    model_manifest: dict,
    dataset_manifest: dict,
    allow_manifest_mismatch: bool,
) -> None:
    model_dataset_version = model_manifest.get("dataset_version")
    dataset_version = dataset_manifest.get("dataset_version")
    if (
        model_dataset_version
        and dataset_version
        and model_dataset_version != dataset_version
        and not allow_manifest_mismatch
    ):
        raise ValueError(
            f"{MANIFEST_MISMATCH_MESSAGE}: model={model_dataset_version}, "
            f"dataset={dataset_version}"
        )


def _requested_splits(split: str | None) -> tuple[str, ...]:
    if split is None:
        return ("val", "test")
    normalized = split.lower()
    if normalized not in {"val", "test"}:
        raise ValueError("split must be 'val', 'test', or None")
    return (normalized,)


def _empty_metrics(k: int) -> dict[str, float]:
    return {
        f"hr@{k}": 0.0,
        f"ndcg@{k}": 0.0,
        f"recall@{k}": 0.0,
        f"precision@{k}": 0.0,
        "coverage": 0.0,
        "popularity_bias": 0.0,
    }


def _empty_result(model_manifest: dict, dataset_manifest: dict, k: int) -> dict:
    return {
        "model_version": model_manifest.get("model_version", "unknown"),
        "dataset_version": dataset_manifest.get("dataset_version", "unknown"),
        "split_strategy": "temporal",
        "k": k,
        "metrics": {"val": _empty_metrics(k), "test": _empty_metrics(k)},
        "baselines": {
            "val": {"popular": {}, "random": {}, "genre": {}},
            "test": {"popular": {}, "random": {}, "genre": {}},
        },
    }


def main() -> None:
    metrics = evaluate_latest()
    print(metrics)


if __name__ == "__main__":
    main()
