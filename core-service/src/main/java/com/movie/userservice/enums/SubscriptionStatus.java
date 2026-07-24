package com.movie.userservice.enums;

/**
 * Subscription lifecycle. Legal transitions only:
 * <pre>
 * PENDING → ACTIVE | CANCELLED
 * ACTIVE  → EXPIRED | CANCELLED
 * EXPIRED → ACTIVE            (admin extend / re-activation)
 * CANCELLED → (terminal — grant a new subscription instead)
 * </pre>
 */
public enum SubscriptionStatus {
    PENDING,
    ACTIVE,
    EXPIRED,
    CANCELLED;

    public boolean canTransitionTo(SubscriptionStatus next) {
        if (next == null) {
            return false;
        }
        if (next == this) {
            return true; // idempotent no-op
        }
        return switch (this) {
            case PENDING -> next == ACTIVE || next == CANCELLED;
            case ACTIVE -> next == EXPIRED || next == CANCELLED;
            case EXPIRED -> next == ACTIVE;
            case CANCELLED -> false;
        };
    }
}
