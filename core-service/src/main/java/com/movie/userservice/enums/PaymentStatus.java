package com.movie.userservice.enums;

/**
 * Payment lifecycle. Legal transitions only — anything else is a business error:
 * <pre>
 * PENDING → SUCCESS | FAILED
 * SUCCESS → REFUNDED
 * FAILED, REFUNDED → (terminal)
 * </pre>
 */
public enum PaymentStatus {
    PENDING,
    SUCCESS,
    FAILED,
    REFUNDED;

    public boolean canTransitionTo(PaymentStatus next) {
        if (next == null) {
            return false;
        }
        if (next == this) {
            return true; // idempotent no-op (e.g. webhook + return URL both confirm)
        }
        return switch (this) {
            case PENDING -> next == SUCCESS || next == FAILED;
            case SUCCESS -> next == REFUNDED;
            case FAILED, REFUNDED -> false;
        };
    }
}
