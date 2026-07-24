package com.movie.userservice.controller;

import com.movie.userservice.dto.request.AdminExtendSubscriptionRequest;
import com.movie.userservice.dto.request.AdminFeatureUpsertRequest;
import com.movie.userservice.dto.request.AdminGrantSubscriptionRequest;
import com.movie.userservice.dto.request.AdminPlanUpsertRequest;
import com.movie.userservice.dto.response.AdminBillingStatsResponse;
import com.movie.userservice.dto.response.AdminPaymentResponse;
import com.movie.userservice.dto.response.AdminPlanResponse;
import com.movie.userservice.dto.response.AdminSubscriptionResponse;
import com.movie.userservice.dto.response.ApiResponse;
import com.movie.userservice.dto.response.PlanFeatureResponse;
import com.movie.userservice.enums.PaymentStatus;
import com.movie.userservice.enums.SubscriptionStatus;
import com.movie.userservice.service.AdminBillingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/admin/billing")
@RequiredArgsConstructor
@Tag(name = "Admin Billing", description = "Admin plans, subscriptions, and payments")
public class AdminBillingController {

    private final AdminBillingService adminBillingService;

    @GetMapping("/stats")
    @Operation(summary = "Billing overview stats")
    public ResponseEntity<ApiResponse<AdminBillingStatsResponse>> stats() {
        return ResponseEntity.ok(ApiResponse.success(adminBillingService.getStats(), "Success"));
    }

    // ---------- Plans ----------

    @GetMapping("/plans")
    @Operation(summary = "List all subscription plans (including inactive)")
    public ResponseEntity<ApiResponse<List<AdminPlanResponse>>> listPlans() {
        return ResponseEntity.ok(ApiResponse.success(adminBillingService.listPlans(), "Success"));
    }

    @PostMapping("/plans")
    @Operation(summary = "Create a subscription plan")
    public ResponseEntity<ApiResponse<AdminPlanResponse>> createPlan(
            @Valid @RequestBody AdminPlanUpsertRequest request) {
        return ResponseEntity.ok(ApiResponse.success(adminBillingService.createPlan(request), "Created"));
    }

    @PutMapping("/plans/{planId}")
    @Operation(summary = "Update a subscription plan")
    public ResponseEntity<ApiResponse<AdminPlanResponse>> updatePlan(
            @PathVariable UUID planId,
            @Valid @RequestBody AdminPlanUpsertRequest request) {
        return ResponseEntity.ok(ApiResponse.success(adminBillingService.updatePlan(planId, request), "Updated"));
    }

    @PutMapping("/plans/{planId}/active")
    @Operation(summary = "Activate or deactivate a plan")
    public ResponseEntity<ApiResponse<AdminPlanResponse>> setPlanActive(
            @PathVariable UUID planId,
            @RequestParam boolean active) {
        return ResponseEntity.ok(ApiResponse.success(
                adminBillingService.setPlanActive(planId, active), "Updated"));
    }

    // ---------- Features ----------

    @GetMapping("/features")
    @Operation(summary = "List all plan features (catalog)")
    public ResponseEntity<ApiResponse<List<PlanFeatureResponse>>> listFeatures() {
        return ResponseEntity.ok(ApiResponse.success(adminBillingService.listFeatures(), "Success"));
    }

    @GetMapping("/features/{featureId}")
    @Operation(summary = "Get a plan feature by id")
    public ResponseEntity<ApiResponse<PlanFeatureResponse>> getFeature(@PathVariable UUID featureId) {
        return ResponseEntity.ok(ApiResponse.success(adminBillingService.getFeature(featureId), "Success"));
    }

    @PostMapping("/features")
    @Operation(summary = "Create a plan feature")
    public ResponseEntity<ApiResponse<PlanFeatureResponse>> createFeature(
            @Valid @RequestBody AdminFeatureUpsertRequest request) {
        return ResponseEntity.ok(ApiResponse.success(adminBillingService.createFeature(request), "Created"));
    }

    @PutMapping("/features/{featureId}")
    @Operation(summary = "Update a plan feature (partial)")
    public ResponseEntity<ApiResponse<PlanFeatureResponse>> updateFeature(
            @PathVariable UUID featureId,
            @Valid @RequestBody AdminFeatureUpsertRequest request) {
        return ResponseEntity.ok(ApiResponse.success(
                adminBillingService.updateFeature(featureId, request), "Updated"));
    }

    @PutMapping("/features/{featureId}/active")
    @Operation(summary = "Activate or deactivate a feature")
    public ResponseEntity<ApiResponse<PlanFeatureResponse>> setFeatureActive(
            @PathVariable UUID featureId,
            @RequestParam boolean active) {
        return ResponseEntity.ok(ApiResponse.success(
                adminBillingService.setFeatureActive(featureId, active), "Updated"));
    }

    @DeleteMapping("/features/{featureId}")
    @Operation(summary = "Delete a feature (only if not assigned to any plan)")
    public ResponseEntity<ApiResponse<Void>> deleteFeature(@PathVariable UUID featureId) {
        adminBillingService.deleteFeature(featureId);
        return ResponseEntity.ok(ApiResponse.success(null, "Deleted"));
    }

    // ---------- Subscriptions ----------

    @GetMapping("/subscriptions")
    @Operation(summary = "List subscriptions with filters")
    public ResponseEntity<ApiResponse<Page<AdminSubscriptionResponse>>> listSubscriptions(
            @RequestParam(required = false) SubscriptionStatus status,
            @RequestParam(required = false) UUID planId,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(ApiResponse.success(
                adminBillingService.listSubscriptions(
                        status, planId, keyword,
                        PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100),
                                Sort.by(Sort.Direction.DESC, "createdAt"))),
                "Success"));
    }

    @GetMapping("/subscriptions/{subscriptionId}")
    @Operation(summary = "Get subscription detail")
    public ResponseEntity<ApiResponse<AdminSubscriptionResponse>> getSubscription(
            @PathVariable UUID subscriptionId) {
        return ResponseEntity.ok(ApiResponse.success(
                adminBillingService.getSubscription(subscriptionId), "Success"));
    }

    @PostMapping("/subscriptions/{subscriptionId}/cancel")
    @Operation(summary = "Force-cancel a subscription (revokes access immediately)")
    public ResponseEntity<ApiResponse<AdminSubscriptionResponse>> cancelSubscription(
            @PathVariable UUID subscriptionId) {
        return ResponseEntity.ok(ApiResponse.success(
                adminBillingService.cancelSubscription(subscriptionId), "Cancelled"));
    }

    @PostMapping("/subscriptions/{subscriptionId}/extend")
    @Operation(summary = "Extend a subscription by N days")
    public ResponseEntity<ApiResponse<AdminSubscriptionResponse>> extendSubscription(
            @PathVariable UUID subscriptionId,
            @Valid @RequestBody AdminExtendSubscriptionRequest request) {
        return ResponseEntity.ok(ApiResponse.success(
                adminBillingService.extendSubscription(subscriptionId, request), "Extended"));
    }

    @PostMapping("/subscriptions/grant")
    @Operation(summary = "Grant a complimentary subscription without payment")
    public ResponseEntity<ApiResponse<AdminSubscriptionResponse>> grantSubscription(
            @Valid @RequestBody AdminGrantSubscriptionRequest request) {
        return ResponseEntity.ok(ApiResponse.success(
                adminBillingService.grantSubscription(request), "Granted"));
    }

    // ---------- Payments ----------

    @GetMapping("/payments")
    @Operation(summary = "List payment transactions with filters")
    public ResponseEntity<ApiResponse<Page<AdminPaymentResponse>>> listPayments(
            @RequestParam(required = false) PaymentStatus status,
            @RequestParam(required = false) String method,
            @RequestParam(required = false) String orderCode,
            @RequestParam(required = false) UUID userId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(ApiResponse.success(
                adminBillingService.listPayments(
                        status, method, orderCode, userId,
                        PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100),
                                Sort.by(Sort.Direction.DESC, "createdAt"))),
                "Success"));
    }

    @GetMapping("/payments/{paymentId}")
    @Operation(summary = "Get payment detail")
    public ResponseEntity<ApiResponse<AdminPaymentResponse>> getPayment(@PathVariable UUID paymentId) {
        return ResponseEntity.ok(ApiResponse.success(adminBillingService.getPayment(paymentId), "Success"));
    }

    @PostMapping("/payments/{paymentId}/mark-failed")
    @Operation(summary = "Mark a pending payment as failed")
    public ResponseEntity<ApiResponse<AdminPaymentResponse>> markFailed(@PathVariable UUID paymentId) {
        return ResponseEntity.ok(ApiResponse.success(
                adminBillingService.markPaymentFailed(paymentId), "Updated"));
    }

    @PostMapping("/payments/{paymentId}/mark-refunded")
    @Operation(summary = "Mark a successful payment as refunded (ops only; does not call gateway)")
    public ResponseEntity<ApiResponse<AdminPaymentResponse>> markRefunded(@PathVariable UUID paymentId) {
        return ResponseEntity.ok(ApiResponse.success(
                adminBillingService.markPaymentRefunded(paymentId), "Updated"));
    }
}
