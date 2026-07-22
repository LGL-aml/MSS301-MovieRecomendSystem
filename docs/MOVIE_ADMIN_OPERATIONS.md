# Movie Admin Operations

## Scope

The admin catalog is an operational publishing workflow. Source sync, playback readiness,
entitlement, editorial placement, and publication lifecycle are separate concerns.

## Lifecycle

`DRAFT -> SCHEDULED -> PUBLISHED -> UNPUBLISHED -> ARCHIVED`

- Existing records without a lifecycle value remain backward compatible: visible records are
  treated as `PUBLISHED`, hidden records as `DRAFT`.
- Newly imported records start hidden in `DRAFT`.
- `PUBLISHED`, `SCHEDULED`, and editorial/Hot placement require readiness validation.
- `UNPUBLISHED` and `ARCHIVED` require an operator reason.
- A scheduler publishes due `SCHEDULED` records and unpublishes expired records.
- Legacy records may still show `NEEDS_REVIEW` or `READY`, but admin no longer transitions titles into those intermediate states.

## Readiness checks

A title is publishable only when it has:

1. display title;
2. description;
3. poster;
4. release year;
5. at least one category;
6. at least one active episode;
7. at least one active episode with an HLS source;
8. a valid entitlement configuration;
9. a valid availability window.

Country, SEO metadata, and failed source sync are non-blocking warnings.

## Admin endpoints

- `GET /api/admin/movies/{id}/readiness`
- `GET /api/admin/movies/{id}/episodes`
- `PATCH /api/admin/movies/{id}/episodes/{episodeId}`
- `PUT /api/admin/movies/{id}/availability`
- `POST /api/admin/movies/{id}/publish`
- `POST /api/admin/movies/{id}/schedule`
- `POST /api/admin/movies/{id}/unpublish`
- `POST /api/admin/movies/{id}/archive`
- `GET /api/admin/movies/{id}/audit`

All sensitive state changes append to the shared audit log. Sync health is stored on the title,
including the last attempt and error message.

## Admin routes

- `/dashboard/movies`: search, filters, readiness and sync-health work queue.
- `/dashboard/movies/{id}`: lifecycle, readiness, entitlement, scheduling, source health and audit.
- `/dashboard/movies/{id}/episodes`: source variants, playable state, ordering and soft visibility.
- `/dashboard/programming`: effective home Hero preview and merchandising controls.
- `/dashboard/api-sources`: import and source-run management.

Hero scheduling uses `editorial_placements` with position and start/end time. Existing `featured`,
`hot`, and `displayOrder` fields remain as a fallback during migration. The public Hero resolves
effective placements first, then legacy featured, behavioral trending, Hot, and catalog fallback.
