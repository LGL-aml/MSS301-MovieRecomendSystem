package com.movie.userservice.controller;

import com.movie.userservice.dto.request.PaymentCallbackRequest;
import com.movie.userservice.dto.request.SubscribeRequest;
import com.movie.userservice.dto.response.ApiResponse;
import com.movie.userservice.dto.response.PaymentHistoryResponse;
import com.movie.userservice.dto.response.PaymentInitResponse;
import com.movie.userservice.dto.response.PendingPaymentResponse;
import com.movie.userservice.dto.response.SubscriptionPlanResponse;
import com.movie.userservice.dto.response.UserSubscriptionResponse;
import com.movie.userservice.service.SubscriptionService;
import com.movie.userservice.service.StripeWebhookService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RequestHeader;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/subscriptions")
@RequiredArgsConstructor
@Tag(name = "Subscriptions", description = "Subscription management and payment APIs")
public class SubscriptionController {

    private final SubscriptionService subscriptionService;
    private final StripeWebhookService stripeWebhookService;

    @GetMapping("/plans")
    @Operation(summary = "Get all active subscription plans (public)")
    public ResponseEntity<ApiResponse<List<SubscriptionPlanResponse>>> getPlans() {
        return ResponseEntity.ok(ApiResponse.success(
                subscriptionService.getActivePlans(),
                "Success"
        ));
    }

    @GetMapping("/my")
    @Operation(summary = "Get current user's active subscription")
    public ResponseEntity<ApiResponse<UserSubscriptionResponse>> getMySubscription(
            @AuthenticationPrincipal Jwt jwt) {
        UUID userId = UUID.fromString(jwt.getSubject());
        return ResponseEntity.ok(ApiResponse.success(
                subscriptionService.getCurrentSubscription(userId),
                "Success"
        ));
    }

    @PostMapping("/subscribe")
    @Operation(summary = "Subscribe to a plan (creates payment)")
    public ResponseEntity<ApiResponse<PaymentInitResponse>> subscribe(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody SubscribeRequest request) {
        UUID userId = UUID.fromString(jwt.getSubject());
        return ResponseEntity.ok(ApiResponse.success(
                subscriptionService.subscribe(userId, request),
                "Payment initiated"
        ));
    }

    @GetMapping("/pending")
    @Operation(summary = "Get current user's unfinished checkout (if any)")
    public ResponseEntity<ApiResponse<PendingPaymentResponse>> getPending(
            @AuthenticationPrincipal Jwt jwt) {
        UUID userId = UUID.fromString(jwt.getSubject());
        return ResponseEntity.ok(ApiResponse.success(
                subscriptionService.getPendingPayment(userId), "Success"));
    }

    @PostMapping("/pending/resume")
    @Operation(summary = "Re-issue a payment link to finish the pending checkout")
    public ResponseEntity<ApiResponse<PaymentInitResponse>> resumePending(
            @AuthenticationPrincipal Jwt jwt) {
        UUID userId = UUID.fromString(jwt.getSubject());
        return ResponseEntity.ok(ApiResponse.success(
                subscriptionService.resumePendingPayment(userId), "Payment resumed"));
    }

    @PostMapping("/pending/cancel")
    @Operation(summary = "Cancel the pending checkout so a new plan can be purchased")
    public ResponseEntity<ApiResponse<String>> cancelPending(
            @AuthenticationPrincipal Jwt jwt) {
        UUID userId = UUID.fromString(jwt.getSubject());
        subscriptionService.cancelPendingPayment(userId);
        return ResponseEntity.ok(ApiResponse.success("cancelled", "Pending checkout cancelled"));
    }

    @RequestMapping(value = "/payment-callback", method = {RequestMethod.GET, RequestMethod.POST})
    @Operation(summary = "Handle payment gateway callback/webhook")
    public ResponseEntity<ApiResponse<String>> paymentCallback(
            @RequestParam(required = false) String orderCode,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String gatewayTransactionId,
            @RequestParam(required = false) Map<String, String> allParams) {
        PaymentCallbackRequest callback = PaymentCallbackRequest.builder()
                .orderCode(orderCode)
                .status(status)
                .gatewayTransactionId(gatewayTransactionId)
                .rawParams(allParams)
                .build();
        subscriptionService.handlePaymentCallback(callback);
        return ResponseEntity.ok(ApiResponse.success("Payment processed", "Success"));
    }

    @PostMapping(value = "/payment-webhook/stripe", consumes = "application/json")
    @Operation(summary = "Handle signed Stripe Checkout webhook")
    public ResponseEntity<Void> stripeWebhook(
            @RequestHeader(name = "Stripe-Signature", required = false) String signature,
            @RequestBody String payload) {
        stripeWebhookService.process(payload, signature);
        return ResponseEntity.ok().build();
    }

    @GetMapping("/history")
    @Operation(summary = "Get payment history for current user")
    public ResponseEntity<ApiResponse<List<PaymentHistoryResponse>>> getPaymentHistory(
            @AuthenticationPrincipal Jwt jwt) {
        UUID userId = UUID.fromString(jwt.getSubject());
        return ResponseEntity.ok(ApiResponse.success(
                subscriptionService.getPaymentHistory(userId),
                "Success"
        ));
    }

    @PostMapping("/cancel")
    @Operation(summary = "Cancel auto-renew (keeps access until the period ends)")
    public ResponseEntity<ApiResponse<UserSubscriptionResponse>> cancel(
            @AuthenticationPrincipal Jwt jwt) {
        UUID userId = UUID.fromString(jwt.getSubject());
        return ResponseEntity.ok(ApiResponse.success(
                subscriptionService.cancel(userId),
                "Auto-renew cancelled"
        ));
    }

    @PostMapping("/auto-renew")
    @Operation(summary = "Enable or disable auto-renew for the active subscription")
    public ResponseEntity<ApiResponse<UserSubscriptionResponse>> setAutoRenew(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam boolean enabled) {
        UUID userId = UUID.fromString(jwt.getSubject());
        return ResponseEntity.ok(ApiResponse.success(
                subscriptionService.setAutoRenew(userId, enabled),
                enabled ? "Auto-renew enabled" : "Auto-renew disabled"
        ));
    }
}
