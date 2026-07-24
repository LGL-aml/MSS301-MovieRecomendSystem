package com.movie.userservice.util;

import com.movie.userservice.enums.PaymentStatus;
import com.movie.userservice.enums.RefundStatus;
import com.movie.userservice.enums.SubscriptionStatus;
import com.movie.userservice.exception.AppException;
import com.movie.userservice.exception.ErrorCode;

/**
 * Central guard for status state machines. Every status mutation must go through
 * these helpers so illegal jumps (e.g. FAILED → SUCCESS, CANCELLED → ACTIVE)
 * are rejected consistently across user, admin and webhook flows.
 */
public final class StatusTransition {

    private StatusTransition() {
    }

    public static void assertAllowed(PaymentStatus from, PaymentStatus to) {
        if (from == null || !from.canTransitionTo(to)) {
            throw new AppException(ErrorCode.INVALID_STATUS_TRANSITION,
                    "Không thể chuyển giao dịch từ " + from + " sang " + to);
        }
    }

    public static void assertAllowed(SubscriptionStatus from, SubscriptionStatus to) {
        if (from == null || !from.canTransitionTo(to)) {
            throw new AppException(ErrorCode.INVALID_STATUS_TRANSITION,
                    "Không thể chuyển gói từ " + from + " sang " + to);
        }
    }

    public static void assertAllowed(RefundStatus from, RefundStatus to) {
        if (from == null || !from.canTransitionTo(to)) {
            throw new AppException(ErrorCode.INVALID_STATUS_TRANSITION,
                    "Không thể chuyển yêu cầu hoàn tiền từ " + from + " sang " + to);
        }
    }
}
