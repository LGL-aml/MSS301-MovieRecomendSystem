package com.movie.userservice.service;

import com.movie.userservice.dto.request.AdminExtendSubscriptionRequest;
import com.movie.userservice.dto.request.AdminFeatureUpsertRequest;
import com.movie.userservice.dto.request.AdminGrantSubscriptionRequest;
import com.movie.userservice.dto.request.AdminPlanUpsertRequest;
import com.movie.userservice.dto.response.AdminBillingStatsResponse;
import com.movie.userservice.dto.response.AdminPaymentResponse;
import com.movie.userservice.dto.response.AdminPlanResponse;
import com.movie.userservice.dto.response.AdminSubscriptionResponse;
import com.movie.userservice.dto.response.PlanFeatureResponse;
import com.movie.userservice.enums.PaymentStatus;
import com.movie.userservice.enums.SubscriptionStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.UUID;

public interface AdminBillingService {

    AdminBillingStatsResponse getStats();

    List<AdminPlanResponse> listPlans();

    AdminPlanResponse createPlan(AdminPlanUpsertRequest request);

    AdminPlanResponse updatePlan(UUID planId, AdminPlanUpsertRequest request);

    AdminPlanResponse setPlanActive(UUID planId, boolean active);

    List<PlanFeatureResponse> listFeatures();

    PlanFeatureResponse getFeature(UUID featureId);

    PlanFeatureResponse createFeature(AdminFeatureUpsertRequest request);

    PlanFeatureResponse updateFeature(UUID featureId, AdminFeatureUpsertRequest request);

    PlanFeatureResponse setFeatureActive(UUID featureId, boolean active);

    void deleteFeature(UUID featureId);

    Page<AdminSubscriptionResponse> listSubscriptions(
            SubscriptionStatus status, UUID planId, String keyword, Pageable pageable);

    AdminSubscriptionResponse getSubscription(UUID subscriptionId);

    AdminSubscriptionResponse cancelSubscription(UUID subscriptionId);

    AdminSubscriptionResponse extendSubscription(UUID subscriptionId, AdminExtendSubscriptionRequest request);

    AdminSubscriptionResponse grantSubscription(AdminGrantSubscriptionRequest request);

    Page<AdminPaymentResponse> listPayments(
            PaymentStatus status, String method, String orderCode, UUID userId, Pageable pageable);

    AdminPaymentResponse getPayment(UUID paymentId);

    AdminPaymentResponse markPaymentFailed(UUID paymentId);

    AdminPaymentResponse markPaymentRefunded(UUID paymentId);
}
