package com.movie.userservice.service;

import com.movie.userservice.dto.request.PaymentCallbackRequest;
import com.movie.userservice.dto.request.SubscribeRequest;
import com.movie.userservice.dto.response.PaymentHistoryResponse;
import com.movie.userservice.dto.response.PaymentInitResponse;
import com.movie.userservice.dto.response.PendingPaymentResponse;
import com.movie.userservice.dto.response.SubscriptionPlanResponse;
import com.movie.userservice.dto.response.UserSubscriptionResponse;

import java.util.List;
import java.util.UUID;

public interface SubscriptionService {

    List<SubscriptionPlanResponse> getActivePlans();

    UserSubscriptionResponse getCurrentSubscription(UUID userId);

    PaymentInitResponse subscribe(UUID userId, SubscribeRequest request);

    /** The user's current unfinished checkout (PENDING, still within TTL), or null. */
    PendingPaymentResponse getPendingPayment(UUID userId);

    /** Regenerate a fresh payment link for the existing pending checkout so the user can finish it. */
    PaymentInitResponse resumePendingPayment(UUID userId);

    /** Cancel the pending checkout so the user can start a new one (e.g. for a different plan). */
    void cancelPendingPayment(UUID userId);

    void handlePaymentCallback(PaymentCallbackRequest callback);

    void handleVerifiedStripeCheckout(
            String sessionId,
            String orderCode,
            String paymentStatus,
            Long amountTotal,
            String currency,
            String paymentIntentId);

    List<PaymentHistoryResponse> getPaymentHistory(UUID userId);

    UserSubscriptionResponse setAutoRenew(UUID userId, boolean enabled);

    UserSubscriptionResponse cancel(UUID userId);
}
