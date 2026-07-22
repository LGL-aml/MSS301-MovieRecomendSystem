package com.movie.userservice.enums;

/** Editorial lifecycle of a catalog title. Playback health and sync health are tracked separately. */
public enum ContentLifecycleStatus {
    DRAFT,
    NEEDS_REVIEW,
    READY,
    SCHEDULED,
    PUBLISHED,
    UNPUBLISHED,
    ARCHIVED
}
