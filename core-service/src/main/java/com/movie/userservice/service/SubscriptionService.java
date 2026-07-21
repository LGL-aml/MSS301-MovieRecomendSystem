package com.movie.userservice.service;

import com.movie.userservice.dto.request.PaymentCallbackRequest;
import com.movie.userservice.dto.request.SubscribeRequest;
import com.movie.userservice.dto.response.PaymentHistoryResponse;
import com.movie.userservice.dto.response.PaymentInitResponse;
import com.movie.userservice.dto.response.SubscriptionPlanResponse;
import com.movie.userservice.dto.response.UserSubscriptionResponse;

import java.util.List;
import java.util.UUID;

public interface SubscriptionService {

    List<SubscriptionPlanResponse> getActivePlans();

    UserSubscriptionResponse getCurrentSubscription(UUID userId);

    PaymentInitResponse subscribe(UUID userId, SubscribeRequest request);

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
