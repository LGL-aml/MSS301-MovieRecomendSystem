from collections.abc import Mapping

from app.core.config import Settings, get_settings

PROTECTED_ENVIRONMENTS = {"staging", "production"}
SYNTHETIC_USER_PREFIXES = ("seed-user-", "synthetic-", "test-user-", "demo-user-")


def validate_artifact_safety(
    manifest: Mapping,
    user_mapping: Mapping,
    movie_mapping: Mapping,
    settings: Settings | None = None,
) -> None:
    """Fail closed for model artifacts loaded in staging/production.

    This gate is deliberately separate from offline quality metrics so an
    emergency metric override cannot publish a toy or synthetic model.
    """
    config = settings or get_settings()
    if config.app_env.lower() not in PROTECTED_ENVIRONMENTS:
        return

    problems = artifact_safety_problems(manifest, user_mapping, movie_mapping, config)
    if problems:
        raise ValueError("Production artifact safety gate failed: " + "; ".join(problems))


def artifact_safety_report(
    manifest: Mapping,
    user_mapping: Mapping,
    movie_mapping: Mapping,
    settings: Settings | None = None,
) -> dict:
    """Report production eligibility even while the app runs in development."""
    config = settings or get_settings()
    problems = artifact_safety_problems(manifest, user_mapping, movie_mapping, config)
    return {"eligible": not problems, "problems": problems}


def artifact_safety_problems(
    manifest: Mapping,
    user_mapping: Mapping,
    movie_mapping: Mapping,
    settings: Settings,
) -> list[str]:
    config = settings
    quality = manifest.get("data_quality", {})
    if not isinstance(quality, Mapping):
        quality = {}
    interactions = int(quality.get("num_interactions", manifest.get("num_interactions", 0)) or 0)
    problems: list[str] = []
    if interactions < config.promotion_min_interactions:
        problems.append(
            f"interactions {interactions} < promotion minimum {config.promotion_min_interactions}"
        )
    if len(user_mapping) < config.promotion_min_users:
        problems.append(
            f"users {len(user_mapping)} < promotion minimum {config.promotion_min_users}"
        )
    if len(movie_mapping) < config.promotion_min_movies:
        problems.append(
            f"movies {len(movie_mapping)} < promotion minimum {config.promotion_min_movies}"
        )

    contains_synthetic = bool(
        quality.get("contains_synthetic_users", manifest.get("contains_synthetic_users", False))
    ) or any(str(user_id).lower().startswith(SYNTHETIC_USER_PREFIXES) for user_id in user_mapping)
    if config.promotion_reject_synthetic_users and contains_synthetic:
        problems.append("artifact contains seeded/synthetic user identifiers")
    if bool(quality.get("contains_bootstrap_events", False)):
        problems.append("artifact contains development bootstrap interactions")

    return problems
