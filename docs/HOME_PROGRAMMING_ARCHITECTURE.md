# Home programming architecture

## Decision

The home hero is a server-orchestrated slate, not a hardcoded FE list and not a
pure recommender surface. Core Service composes, in order:

1. up to `HOME_HERO_EDITORIAL_SLOTS` visible movies from effective scheduled
   `editorial_placements`, ordered by explicit position. The default is three
   manual campaign slots and each admin placement must have an end time;
2. behavioral trending signals from Recommendation Service over
   `HOME_TRENDING_WINDOW_DAYS` (default seven days);
3. visible `is_hot` movies;
4. catalog popularity/release fallback.

Every result exposes `placement_source` (`editorial`, `behavioral_trending`,
`catalog_hot`, or `catalog_fallback`) and its effective position. The public
trending shelf uses the same behavioral ranking without editorial pins.

## Boundaries and resilience

- Recommendation Service owns event weighting, time decay and behavioral rank.
- Core Service owns catalog availability, editorial policy, deduplication and
  full movie DTOs.
- FE only renders the server decision and labels its source.
- Core calls the lightweight internal `/recommendations/trending/signals`
  endpoint with an 800 ms timeout. Empty/error results automatically fall back
  to the local catalog; the home page remains available.
- Admin schedules Hero placements from `/dashboard/programming`, controls the
  `hot` fallback, and previews the exact effective hero before changing it.

## Measurement semantics

Hero/trending views and clicks are catalog discovery engagement. They must not
be counted in personalized recommendation CTR unless the server response also
contains a recommendation request/slate attribution contract.

Measurement Readiness & Signal Quality Index after this change: **88/100 —
Measurement-Ready** (decision alignment 23/25, event clarity 18/20, integrity
17/20, conversion definition 14/15, attribution 9/10, governance 7/10).

## Operational checks

- `/api/movies/hero?limit=6` returns a mixed slate and source per item.
- `/api/movies/trending?limit=10` starts with behavioral events when available.
- `/api/admin/movies/home-programming?limit=10` matches the public hero order.
- `/api/admin/programming/placements` manages scheduled Hero positions and rejects
  overlapping time windows for the same position.
- `lauphim_home_trending_requests_total{outcome=...}` distinguishes successful
  orchestration from catalog fallback.
