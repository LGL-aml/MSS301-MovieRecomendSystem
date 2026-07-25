package com.movie.userservice.enums;

/**
 * Refund request lifecycle:
 * <pre>
 * PENDING → APPROVED | REJECTED
 * APPROVED, REJECTED → (terminal)
 * </pre>
 */
public enum RefundStatus {
    PENDING,
    APPROVED,
    REJECTED;

    public boolean canTransitionTo(RefundStatus next) {
        if (next == null) {
            return false;
        }
        if (next == this) {
            return true; // idempotent no-op
        }
        return this == PENDING && (next == APPROVED || next == REJECTED);
    }
}
