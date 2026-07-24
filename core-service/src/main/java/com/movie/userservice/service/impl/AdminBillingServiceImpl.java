package com.movie.userservice.service.impl;

import com.movie.userservice.dto.request.AdminExtendSubscriptionRequest;
import com.movie.userservice.dto.request.AdminFeatureUpsertRequest;
import com.movie.userservice.dto.request.AdminGrantSubscriptionRequest;
import com.movie.userservice.dto.request.AdminPlanPriceUpsertRequest;
import com.movie.userservice.dto.request.AdminPlanUpsertRequest;
import com.movie.userservice.dto.request.PlanFeatureAssignmentRequest;
import com.movie.userservice.dto.response.AdminBillingStatsResponse;
import com.movie.userservice.dto.response.AdminPaymentResponse;
import com.movie.userservice.dto.response.AdminPlanResponse;
import com.movie.userservice.dto.response.AdminSubscriptionResponse;
import com.movie.userservice.dto.response.PlanFeatureResponse;
import com.movie.userservice.dto.response.PlanFeatureValueResponse;
import com.movie.userservice.dto.response.SubscriptionPlanPriceResponse;
import com.movie.userservice.entity.PaymentTransaction;
import com.movie.userservice.entity.PlanFeature;
import com.movie.userservice.entity.SubscriptionPlan;
import com.movie.userservice.entity.SubscriptionPlanFeature;
import com.movie.userservice.entity.SubscriptionPlanPrice;
import com.movie.userservice.entity.UserProfile;
import com.movie.userservice.entity.UserSubscription;
import com.movie.userservice.enums.FeatureValueType;
import com.movie.userservice.enums.PaymentStatus;
import com.movie.userservice.enums.SubscriptionStatus;
import com.movie.userservice.exception.AppException;
import com.movie.userservice.exception.ErrorCode;
import com.movie.userservice.repository.PaymentTransactionRepository;
import com.movie.userservice.repository.PlanFeatureRepository;
import com.movie.userservice.repository.SubscriptionPlanFeatureRepository;
import com.movie.userservice.repository.SubscriptionPlanPriceRepository;
import com.movie.userservice.repository.SubscriptionPlanRepository;
import com.movie.userservice.repository.UserProfileRepository;
import com.movie.userservice.repository.UserSubscriptionRepository;
import com.movie.userservice.service.AdminBillingService;
import com.movie.userservice.service.AuditService;
import com.movie.userservice.util.JwtUserContext;
import com.movie.userservice.util.PlanFeatureMapper;
import com.movie.userservice.util.StatusTransition;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
@Slf4j
public class AdminBillingServiceImpl implements AdminBillingService {

    private static final DateTimeFormatter DT_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final SubscriptionPlanRepository planRepository;
    private final SubscriptionPlanPriceRepository priceRepository;
    private final PlanFeatureRepository featureRepository;
    private final SubscriptionPlanFeatureRepository planFeatureRepository;
    private final UserSubscriptionRepository subscriptionRepository;
    private final PaymentTransactionRepository paymentTransactionRepository;
    private final UserProfileRepository userProfileRepository;
    private final AuditService auditService;

    @Override
    public AdminBillingStatsResponse getStats() {
        LocalDate today = LocalDate.now();
        LocalDateTime startOfDay = today.atStartOfDay();
        LocalDateTime endOfDay = today.plusDays(1).atStartOfDay();
        LocalDateTime from7d = today.minusDays(6).atStartOfDay();
        LocalDateTime from30d = today.minusDays(29).atStartOfDay();

        long successTotal = paymentTransactionRepository.countByStatus(PaymentStatus.SUCCESS);
        long failedTotal = paymentTransactionRepository.countByStatus(PaymentStatus.FAILED);
        long pendingTotal = paymentTransactionRepository.countByStatus(PaymentStatus.PENDING);
        BigDecimal revenueTotal = nz(paymentTransactionRepository.sumAmountByStatus(PaymentStatus.SUCCESS));
        BigDecimal revenueToday = nz(paymentTransactionRepository.sumAmountByStatusAndPaidAtBetween(
                PaymentStatus.SUCCESS, startOfDay, endOfDay));
        BigDecimal revenue7d = nz(paymentTransactionRepository.sumAmountByStatusAndPaidAtBetween(
                PaymentStatus.SUCCESS, from7d, endOfDay));
        BigDecimal revenue30d = nz(paymentTransactionRepository.sumAmountByStatusAndPaidAtBetween(
                PaymentStatus.SUCCESS, from30d, endOfDay));

        BigDecimal avgOrder = successTotal > 0
                ? revenueTotal.divide(BigDecimal.valueOf(successTotal), 0, RoundingMode.HALF_UP)
                : BigDecimal.ZERO;

        double successRate = (successTotal + failedTotal) > 0
                ? (successTotal * 100.0) / (successTotal + failedTotal)
                : 0.0;

        Map<UUID, SubscriptionPlan> plansById = planRepository.findAll().stream()
                .collect(Collectors.toMap(SubscriptionPlan::getId, Function.identity()));

        // Approx MRR: for each ACTIVE sub, allocate paid amount / durationMonths
        BigDecimal approxMrr = BigDecimal.ZERO;
        for (UserSubscription sub : subscriptionRepository.findAllByStatus(SubscriptionStatus.ACTIVE)) {
            int months = sub.getDurationMonths() != null && sub.getDurationMonths() > 0
                    ? sub.getDurationMonths()
                    : 1;
            BigDecimal amount = null;
            if (sub.getPaymentTransactionId() != null) {
                amount = paymentTransactionRepository.findById(sub.getPaymentTransactionId())
                        .map(PaymentTransaction::getAmount)
                        .orElse(null);
            }
            if (amount == null && sub.getPriceId() != null) {
                amount = priceRepository.findById(sub.getPriceId())
                        .map(SubscriptionPlanPrice::getPrice)
                        .orElse(null);
            }
            if (amount == null || amount.signum() <= 0) {
                continue;
            }
            approxMrr = approxMrr.add(amount.divide(BigDecimal.valueOf(months), 0, RoundingMode.HALF_UP));
        }

        // Daily series — fill missing days with 0
        Map<String, AdminBillingStatsResponse.DailyPoint> dailyMap = new java.util.LinkedHashMap<>();
        for (int i = 29; i >= 0; i--) {
            String key = today.minusDays(i).toString();
            dailyMap.put(key, AdminBillingStatsResponse.DailyPoint.builder()
                    .date(key)
                    .revenue(BigDecimal.ZERO)
                    .count(0)
                    .build());
        }
        for (Object[] row : paymentTransactionRepository.aggregateDailyRevenue(PaymentStatus.SUCCESS, from30d)) {
            String dateKey = String.valueOf(row[0]);
            if (dailyMap.containsKey(dateKey)) {
                dailyMap.put(dateKey, AdminBillingStatsResponse.DailyPoint.builder()
                        .date(dateKey)
                        .revenue(nz((BigDecimal) row[1]))
                        .count(((Number) row[2]).longValue())
                        .build());
            }
        }

        List<AdminBillingStatsResponse.NamedAmount> byPlan = paymentTransactionRepository
                .aggregateRevenueByPlan(PaymentStatus.SUCCESS).stream()
                .map(row -> {
                    UUID planId = (UUID) row[0];
                    SubscriptionPlan plan = plansById.get(planId);
                    return AdminBillingStatsResponse.NamedAmount.builder()
                            .key(planId != null ? planId.toString() : "unknown")
                            .name(plan != null ? plan.getName() : "Unknown plan")
                            .amount(nz((BigDecimal) row[1]))
                            .count(((Number) row[2]).longValue())
                            .build();
                })
                .toList();

        List<AdminBillingStatsResponse.NamedAmount> byMethod = paymentTransactionRepository
                .aggregateRevenueByMethod(PaymentStatus.SUCCESS).stream()
                .map(row -> AdminBillingStatsResponse.NamedAmount.builder()
                        .key(String.valueOf(row[0]))
                        .name(String.valueOf(row[0]))
                        .amount(nz((BigDecimal) row[1]))
                        .count(((Number) row[2]).longValue())
                        .build())
                .toList();

        List<AdminBillingStatsResponse.NamedCount> byStatus = List.of(
                namedCount("ACTIVE", subscriptionRepository.countByStatus(SubscriptionStatus.ACTIVE)),
                namedCount("PENDING", subscriptionRepository.countByStatus(SubscriptionStatus.PENDING)),
                namedCount("EXPIRED", subscriptionRepository.countByStatus(SubscriptionStatus.EXPIRED)),
                namedCount("CANCELLED", subscriptionRepository.countByStatus(SubscriptionStatus.CANCELLED))
        );

        List<AdminPaymentResponse> recent = paymentTransactionRepository
                .findAll(PageRequest.of(0, 8, Sort.by(Sort.Direction.DESC, "createdAt")))
                .map(tx -> {
                    UserProfile profile = userProfileRepository.findByAccountId(tx.getUserId()).orElse(null);
                    SubscriptionPlan plan = plansById.get(tx.getPlanId());
                    return toPaymentResponse(tx, profile, plan);
                })
                .getContent();

        return AdminBillingStatsResponse.builder()
                .activeSubscriptions(subscriptionRepository.countByStatus(SubscriptionStatus.ACTIVE))
                .cancelledSubscriptions(subscriptionRepository.countByStatus(SubscriptionStatus.CANCELLED))
                .expiredSubscriptions(subscriptionRepository.countByStatus(SubscriptionStatus.EXPIRED))
                .pendingPayments(pendingTotal)
                .failedPayments(failedTotal)
                .successPaymentsTotal(successTotal)
                .successPaymentsToday(paymentTransactionRepository.countByStatusAndPaidAtBetween(
                        PaymentStatus.SUCCESS, startOfDay, endOfDay))
                .revenueSuccessTotal(revenueTotal)
                .revenueSuccessToday(revenueToday)
                .revenueSuccess7d(revenue7d)
                .revenueSuccess30d(revenue30d)
                .avgOrderValue(avgOrder)
                .approxMrr(approxMrr)
                .paymentSuccessRate(Math.round(successRate * 10) / 10.0)
                .dailyRevenue(new ArrayList<>(dailyMap.values()))
                .revenueByPlan(byPlan)
                .revenueByMethod(byMethod)
                .subscriptionsByStatus(byStatus)
                .recentPayments(recent)
                .build();
    }

    private static BigDecimal nz(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private static AdminBillingStatsResponse.NamedCount namedCount(String name, long count) {
        return AdminBillingStatsResponse.NamedCount.builder().name(name).count(count).build();
    }

    @Override
    public List<AdminPlanResponse> listPlans() {
        return planRepository.findAllWithFeaturesOrderByDisplayOrderAsc().stream()
                .map(this::toPlanResponse)
                .toList();
    }

    @Override
    @Transactional
    public AdminPlanResponse createPlan(AdminPlanUpsertRequest request) {
        validateRequiredForCreate(request);
        String slug = request.getSlug().trim().toLowerCase(Locale.ROOT);
        if (planRepository.findBySlug(slug).isPresent()) {
            throw new AppException(ErrorCode.PLAN_SLUG_EXISTS);
        }
        SubscriptionPlan plan = new SubscriptionPlan();
        applyPlanCreateFields(plan, request);
        plan = planRepository.save(plan);
        audit("BILLING_PLAN_CREATE", "SubscriptionPlan", plan.getId().toString(),
                "Created plan " + plan.getSlug());
        return toPlanResponse(planRepository.findWithFeaturesById(plan.getId())
                .orElseThrow(() -> new AppException(ErrorCode.PLAN_NOT_FOUND)));
    }

    @Override
    @Transactional
    public AdminPlanResponse updatePlan(UUID planId, AdminPlanUpsertRequest request) {
        SubscriptionPlan plan = planRepository.findWithFeaturesById(planId)
                .orElseThrow(() -> new AppException(ErrorCode.PLAN_NOT_FOUND));
        if (request.getSlug() != null && !request.getSlug().isBlank()) {
            String slug = request.getSlug().trim().toLowerCase(Locale.ROOT);
            if (planRepository.existsBySlugAndIdNot(slug, planId)) {
                throw new AppException(ErrorCode.PLAN_SLUG_EXISTS);
            }
        }
        patchPlanFields(plan, request);
        plan = planRepository.save(plan);
        audit("BILLING_PLAN_UPDATE", "SubscriptionPlan", planId.toString(),
                "Patched plan " + plan.getSlug());
        return toPlanResponse(planRepository.findWithFeaturesById(plan.getId())
                .orElseThrow(() -> new AppException(ErrorCode.PLAN_NOT_FOUND)));
    }

    @Override
    @Transactional
    public AdminPlanResponse setPlanActive(UUID planId, boolean active) {
        SubscriptionPlan plan = planRepository.findById(planId)
                .orElseThrow(() -> new AppException(ErrorCode.PLAN_NOT_FOUND));
        plan.setActive(active);
        plan = planRepository.save(plan);
        audit("BILLING_PLAN_ACTIVE", "SubscriptionPlan", planId.toString(),
                "isActive=" + active);
        return toPlanResponse(planRepository.findWithFeaturesById(plan.getId())
                .orElseThrow(() -> new AppException(ErrorCode.PLAN_NOT_FOUND)));
    }

    @Override
    public List<PlanFeatureResponse> listFeatures() {
        return featureRepository.findAllByOrderByDisplayOrderAsc().stream()
                .map(this::toFeatureResponse)
                .toList();
    }

    @Override
    public PlanFeatureResponse getFeature(UUID featureId) {
        return featureRepository.findById(featureId)
                .map(this::toFeatureResponse)
                .orElseThrow(() -> new AppException(ErrorCode.FEATURE_NOT_FOUND));
    }

    @Override
    @Transactional
    public PlanFeatureResponse createFeature(AdminFeatureUpsertRequest request) {
        if (request.getCode() == null || request.getCode().isBlank()) {
            throw new IllegalArgumentException("code is required");
        }
        if (request.getName() == null || request.getName().isBlank()) {
            throw new IllegalArgumentException("name is required");
        }
        String code = request.getCode().trim().toUpperCase(Locale.ROOT);
        if (featureRepository.existsByCode(code)) {
            throw new AppException(ErrorCode.FEATURE_CODE_EXISTS);
        }
        PlanFeature feature = applyFeatureCreateFields(new PlanFeature(), request, code);
        feature = featureRepository.save(feature);
        audit("BILLING_FEATURE_CREATE", "PlanFeature", feature.getId().toString(),
                "Created feature " + feature.getCode());
        return toFeatureResponse(feature);
    }

    @Override
    @Transactional
    public PlanFeatureResponse updateFeature(UUID featureId, AdminFeatureUpsertRequest request) {
        PlanFeature feature = featureRepository.findById(featureId)
                .orElseThrow(() -> new AppException(ErrorCode.FEATURE_NOT_FOUND));
        patchFeatureFields(feature, request);
        feature = featureRepository.save(feature);
        audit("BILLING_FEATURE_UPDATE", "PlanFeature", featureId.toString(),
                "Updated feature " + feature.getCode());
        return toFeatureResponse(feature);
    }

    @Override
    @Transactional
    public PlanFeatureResponse setFeatureActive(UUID featureId, boolean active) {
        PlanFeature feature = featureRepository.findById(featureId)
                .orElseThrow(() -> new AppException(ErrorCode.FEATURE_NOT_FOUND));
        feature.setActive(active);
        feature = featureRepository.save(feature);
        audit("BILLING_FEATURE_ACTIVE", "PlanFeature", featureId.toString(),
                "isActive=" + active);
        return toFeatureResponse(feature);
    }

    @Override
    @Transactional
    public void deleteFeature(UUID featureId) {
        PlanFeature feature = featureRepository.findById(featureId)
                .orElseThrow(() -> new AppException(ErrorCode.FEATURE_NOT_FOUND));
        if (planFeatureRepository.existsByFeatureId(featureId)) {
            throw new AppException(ErrorCode.FEATURE_IN_USE);
        }
        featureRepository.delete(feature);
        audit("BILLING_FEATURE_DELETE", "PlanFeature", featureId.toString(),
                "Deleted feature " + feature.getCode());
    }

    @Override
    public Page<AdminSubscriptionResponse> listSubscriptions(
            SubscriptionStatus status, UUID planId, String keyword, Pageable pageable) {
        List<UUID> userIds = resolveUserIdsByKeyword(keyword);
        if (keyword != null && !keyword.isBlank() && userIds.isEmpty()) {
            return Page.empty(pageable);
        }

        Specification<UserSubscription> spec = (root, query, cb) -> {
            if (query != null
                    && query.getResultType() != Long.class
                    && query.getResultType() != long.class) {
                root.fetch("plan", JoinType.LEFT);
            }
            List<Predicate> predicates = new ArrayList<>();
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (planId != null) {
                predicates.add(cb.equal(root.get("plan").get("id"), planId));
            }
            if (userIds != null && !userIds.isEmpty()) {
                predicates.add(root.get("userId").in(userIds));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Page<UserSubscription> page = subscriptionRepository.findAll(spec, pageable);
        Map<UUID, UserProfile> profiles = loadProfiles(page.getContent().stream()
                .map(UserSubscription::getUserId)
                .distinct()
                .toList());
        return page.map(sub -> toSubscriptionResponse(sub, profiles.get(sub.getUserId())));
    }

    @Override
    public AdminSubscriptionResponse getSubscription(UUID subscriptionId) {
        UserSubscription sub = subscriptionRepository.findById(subscriptionId)
                .orElseThrow(() -> new AppException(ErrorCode.SUBSCRIPTION_NOT_FOUND));
        // ensure plan loaded
        sub.getPlan().getName();
        UserProfile profile = userProfileRepository.findByAccountId(sub.getUserId()).orElse(null);
        return toSubscriptionResponse(sub, profile);
    }

    @Override
    @Transactional
    public AdminSubscriptionResponse cancelSubscription(UUID subscriptionId) {
        UserSubscription sub = subscriptionRepository.findById(subscriptionId)
                .orElseThrow(() -> new AppException(ErrorCode.SUBSCRIPTION_NOT_FOUND));
        StatusTransition.assertAllowed(sub.getStatus(), SubscriptionStatus.CANCELLED);
        sub.setStatus(SubscriptionStatus.CANCELLED);
        sub.setAutoRenew(false);
        sub.setEndDate(LocalDateTime.now());
        sub = subscriptionRepository.save(sub);
        audit("BILLING_SUB_FORCE_CANCEL", "UserSubscription", subscriptionId.toString(),
                "Force cancelled subscription for user " + sub.getUserId());
        return getSubscription(subscriptionId);
    }

    @Override
    @Transactional
    public AdminSubscriptionResponse extendSubscription(UUID subscriptionId, AdminExtendSubscriptionRequest request) {
        if (request.getDays() == null || request.getDays() < 1) {
            throw new AppException(ErrorCode.PAYMENT_FAILED);
        }
        UserSubscription sub = subscriptionRepository.findById(subscriptionId)
                .orElseThrow(() -> new AppException(ErrorCode.SUBSCRIPTION_NOT_FOUND));
        LocalDateTime base = sub.getEndDate() != null && sub.getEndDate().isAfter(LocalDateTime.now())
                ? sub.getEndDate()
                : LocalDateTime.now();
        sub.setEndDate(base.plusDays(request.getDays()));
        if (sub.getStatus() != SubscriptionStatus.ACTIVE) {
            // Only EXPIRED may be re-activated; CANCELLED is terminal — grant a new subscription instead.
            StatusTransition.assertAllowed(sub.getStatus(), SubscriptionStatus.ACTIVE);
            sub.setStatus(SubscriptionStatus.ACTIVE);
        }
        sub = subscriptionRepository.save(sub);
        audit("BILLING_SUB_EXTEND", "UserSubscription", subscriptionId.toString(),
                "Extended +" + request.getDays() + " days");
        return getSubscription(subscriptionId);
    }

    @Override
    @Transactional
    public AdminSubscriptionResponse grantSubscription(AdminGrantSubscriptionRequest request) {
        UUID userId = resolveUserId(request.getUserId(), request.getEmail());
        SubscriptionPlan plan = planRepository.findById(request.getPlanId())
                .orElseThrow(() -> new AppException(ErrorCode.PLAN_NOT_FOUND));

        // Cancel existing active/pending so grant is clean
        subscriptionRepository.findFirstByUserIdAndStatusOrderByEndDateDesc(userId, SubscriptionStatus.ACTIVE)
                .ifPresent(existing -> {
                    existing.setStatus(SubscriptionStatus.CANCELLED);
                    existing.setAutoRenew(false);
                    existing.setEndDate(LocalDateTime.now());
                    subscriptionRepository.save(existing);
                });
        subscriptionRepository.findFirstByUserIdAndStatusOrderByEndDateDesc(userId, SubscriptionStatus.PENDING)
                .ifPresent(existing -> {
                    existing.setStatus(SubscriptionStatus.CANCELLED);
                    existing.setAutoRenew(false);
                    subscriptionRepository.save(existing);
                });

        LocalDateTime start = LocalDateTime.now();
        int durationMonths = request.getDurationMonths() != null && request.getDurationMonths() > 0
                ? request.getDurationMonths()
                : 1;
        LocalDateTime end = request.getDays() != null
                ? start.plusDays(request.getDays())
                : start.plusMonths(durationMonths);

        UserSubscription sub = UserSubscription.builder()
                .userId(userId)
                .plan(plan)
                .durationMonths(durationMonths)
                .status(SubscriptionStatus.ACTIVE)
                .startDate(start)
                .endDate(end)
                .autoRenew(false)
                .build();
        sub = subscriptionRepository.save(sub);
        audit("BILLING_SUB_GRANT", "UserSubscription", sub.getId().toString(),
                "Granted plan " + plan.getSlug() + " to user " + userId);
        return getSubscription(sub.getId());
    }

    @Override
    public Page<AdminPaymentResponse> listPayments(
            PaymentStatus status, String method, String orderCode, UUID userId, Pageable pageable) {
        Specification<PaymentTransaction> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (method != null && !method.isBlank()) {
                predicates.add(cb.equal(cb.lower(root.get("paymentMethod")), method.trim().toLowerCase(Locale.ROOT)));
            }
            if (orderCode != null && !orderCode.isBlank()) {
                predicates.add(cb.like(cb.lower(root.get("orderCode")),
                        "%" + orderCode.trim().toLowerCase(Locale.ROOT) + "%"));
            }
            if (userId != null) {
                predicates.add(cb.equal(root.get("userId"), userId));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Page<PaymentTransaction> page = paymentTransactionRepository.findAll(spec, pageable);
        Map<UUID, UserProfile> profiles = loadProfiles(page.getContent().stream()
                .map(PaymentTransaction::getUserId)
                .distinct()
                .toList());
        Map<UUID, SubscriptionPlan> plans = loadPlans(page.getContent().stream()
                .map(PaymentTransaction::getPlanId)
                .distinct()
                .toList());
        return page.map(tx -> toPaymentResponse(tx, profiles.get(tx.getUserId()), plans.get(tx.getPlanId())));
    }

    @Override
    public AdminPaymentResponse getPayment(UUID paymentId) {
        PaymentTransaction tx = paymentTransactionRepository.findById(paymentId)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND));
        UserProfile profile = userProfileRepository.findByAccountId(tx.getUserId()).orElse(null);
        SubscriptionPlan plan = planRepository.findById(tx.getPlanId()).orElse(null);
        return toPaymentResponse(tx, profile, plan);
    }

    @Override
    @Transactional
    public AdminPaymentResponse markPaymentFailed(UUID paymentId) {
        PaymentTransaction tx = paymentTransactionRepository.findById(paymentId)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND));
        StatusTransition.assertAllowed(tx.getStatus(), PaymentStatus.FAILED);
        tx.setStatus(PaymentStatus.FAILED);
        paymentTransactionRepository.save(tx);
        subscriptionRepository.findFirstByPaymentTransactionId(paymentId).ifPresent(sub -> {
            if (sub.getStatus() == SubscriptionStatus.PENDING) {
                sub.setStatus(SubscriptionStatus.CANCELLED);
                subscriptionRepository.save(sub);
            }
        });
        audit("BILLING_PAYMENT_MARK_FAILED", "PaymentTransaction", paymentId.toString(), tx.getOrderCode());
        return getPayment(paymentId);
    }

    @Override
    @Transactional
    public AdminPaymentResponse markPaymentRefunded(UUID paymentId) {
        PaymentTransaction tx = paymentTransactionRepository.findById(paymentId)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND));
        if (tx.getStatus() == PaymentStatus.REFUNDED) {
            return getPayment(paymentId);
        }
        StatusTransition.assertAllowed(tx.getStatus(), PaymentStatus.REFUNDED);
        tx.setStatus(PaymentStatus.REFUNDED);
        paymentTransactionRepository.save(tx);

        subscriptionRepository.findFirstByPaymentTransactionId(paymentId).ifPresent(sub -> {
            if (sub.getStatus() == SubscriptionStatus.ACTIVE || sub.getStatus() == SubscriptionStatus.PENDING) {
                sub.setStatus(SubscriptionStatus.CANCELLED);
                sub.setAutoRenew(false);
                sub.setEndDate(LocalDateTime.now());
                subscriptionRepository.save(sub);
            }
        });
        // Also cancel any active sub for same user if linked loosely
        subscriptionRepository.findFirstByUserIdAndStatusOrderByEndDateDesc(tx.getUserId(), SubscriptionStatus.ACTIVE)
                .ifPresent(sub -> {
                    if (paymentId.equals(sub.getPaymentTransactionId())) {
                        sub.setStatus(SubscriptionStatus.CANCELLED);
                        sub.setAutoRenew(false);
                        sub.setEndDate(LocalDateTime.now());
                        subscriptionRepository.save(sub);
                    }
                });

        audit("BILLING_PAYMENT_MARK_REFUNDED", "PaymentTransaction", paymentId.toString(),
                "Marked refunded (manual ops) " + tx.getOrderCode());
        return getPayment(paymentId);
    }

    // ----------------- helpers -----------------

    private void validateRequiredForCreate(AdminPlanUpsertRequest request) {
        if (request.getName() == null || request.getName().isBlank()) {
            throw new IllegalArgumentException("name is required");
        }
        if (request.getSlug() == null || request.getSlug().isBlank()) {
            throw new IllegalArgumentException("slug is required");
        }
        if (request.getTier() == null) {
            throw new IllegalArgumentException("tier is required");
        }
    }

    /** Full write used by create. */
    private void applyPlanCreateFields(SubscriptionPlan plan, AdminPlanUpsertRequest request) {
        plan.setName(request.getName().trim());
        plan.setSlug(request.getSlug().trim().toLowerCase(Locale.ROOT));
        plan.setTier(request.getTier());
        plan.setDescription(request.getDescription());
        plan.setPurchasable(request.getIsPurchasable() == null || Boolean.TRUE.equals(request.getIsPurchasable()));
        plan.setActive(request.getIsActive() == null || Boolean.TRUE.equals(request.getIsActive()));
        plan.setDisplayOrder(request.getDisplayOrder() == null ? 0 : request.getDisplayOrder());
        syncPlanFeatures(plan, request.getFeatures() == null ? List.of() : request.getFeatures());
        syncPlanPrices(plan, request.getPrices() == null ? List.of() : request.getPrices());
    }

    /** Partial update: only overwrite fields that are explicitly provided. */
    private void patchPlanFields(SubscriptionPlan plan, AdminPlanUpsertRequest request) {
        if (request.getName() != null && !request.getName().isBlank()) {
            plan.setName(request.getName().trim());
        }
        if (request.getSlug() != null && !request.getSlug().isBlank()) {
            plan.setSlug(request.getSlug().trim().toLowerCase(Locale.ROOT));
        }
        if (request.getTier() != null && request.getTier() != plan.getTier()) {
            // Changing tier silently re-scopes entitlements of every current subscriber.
            if (subscriptionRepository.existsByPlan_IdAndStatus(plan.getId(), SubscriptionStatus.ACTIVE)) {
                throw new AppException(ErrorCode.PLAN_TIER_LOCKED);
            }
            plan.setTier(request.getTier());
        }
        if (request.getDescription() != null) {
            plan.setDescription(request.getDescription());
        }
        if (request.getIsPurchasable() != null) {
            plan.setPurchasable(request.getIsPurchasable());
        }
        if (request.getIsActive() != null) {
            plan.setActive(request.getIsActive());
        }
        if (request.getDisplayOrder() != null) {
            plan.setDisplayOrder(request.getDisplayOrder());
        }
        // null features => keep existing; empty list => clear all
        if (request.getFeatures() != null) {
            syncPlanFeatures(plan, request.getFeatures());
        }
        if (request.getPrices() != null) {
            syncPlanPrices(plan, request.getPrices());
        }
    }

    /**
     * Sync selling options. Items with id update existing rows; without id create new ones.
     * Existing prices omitted from the payload are left untouched (not deleted) to preserve history.
     */
    private void syncPlanPrices(SubscriptionPlan plan, List<AdminPlanPriceUpsertRequest> requests) {
        for (AdminPlanPriceUpsertRequest req : requests) {
            if (req.getId() != null && !req.getId().isBlank()) {
                UUID priceId;
                try {
                    priceId = UUID.fromString(req.getId().trim());
                } catch (IllegalArgumentException e) {
                    throw new AppException(ErrorCode.PLAN_PRICE_NOT_FOUND);
                }
                SubscriptionPlanPrice existing = priceRepository.findById(priceId)
                        .orElseThrow(() -> new AppException(ErrorCode.PLAN_PRICE_NOT_FOUND));
                if (!existing.getPlan().getId().equals(plan.getId())) {
                    throw new AppException(ErrorCode.PLAN_PRICE_NOT_FOUND);
                }
                patchPriceFields(existing, req, plan.getId());
            } else {
                if (req.getDurationMonths() == null || req.getDurationMonths() < 1) {
                    throw new IllegalArgumentException("duration_months must be >= 1");
                }
                if (req.getPrice() == null || req.getPrice().compareTo(BigDecimal.ZERO) < 0) {
                    throw new IllegalArgumentException("price is required and must be >= 0");
                }
                if (priceRepository.findByPlanIdAndDurationMonths(plan.getId(), req.getDurationMonths()).isPresent()) {
                    throw new IllegalArgumentException(
                            "Price for " + req.getDurationMonths() + " months already exists on this plan");
                }
                SubscriptionPlanPrice created = SubscriptionPlanPrice.builder()
                        .durationMonths(req.getDurationMonths())
                        .price(req.getPrice())
                        .originalPrice(req.getOriginalPrice())
                        .discountPercent(req.getDiscountPercent() != null
                                ? req.getDiscountPercent()
                                : calcDiscount(req.getOriginalPrice(), req.getPrice()))
                        .currency(req.getCurrency() == null || req.getCurrency().isBlank()
                                ? "VND" : req.getCurrency().trim().toUpperCase(Locale.ROOT))
                        .isActive(req.getIsActive() == null || Boolean.TRUE.equals(req.getIsActive()))
                        .build();
                plan.addPrice(created);
            }
        }
    }

    private void patchPriceFields(SubscriptionPlanPrice price, AdminPlanPriceUpsertRequest req, UUID planId) {
        if (req.getDurationMonths() != null) {
            if (req.getDurationMonths() < 1) {
                throw new IllegalArgumentException("duration_months must be >= 1");
            }
            if (priceRepository.existsByPlanIdAndDurationMonthsAndIdNot(
                    planId, req.getDurationMonths(), price.getId())) {
                throw new IllegalArgumentException(
                        "Price for " + req.getDurationMonths() + " months already exists on this plan");
            }
            price.setDurationMonths(req.getDurationMonths());
        }
        if (req.getPrice() != null) {
            if (req.getPrice().compareTo(BigDecimal.ZERO) < 0) {
                throw new IllegalArgumentException("price must be >= 0");
            }
            price.setPrice(req.getPrice());
        }
        if (req.getOriginalPrice() != null) {
            price.setOriginalPrice(req.getOriginalPrice());
        }
        if (req.getDiscountPercent() != null) {
            price.setDiscountPercent(req.getDiscountPercent());
        } else if (req.getPrice() != null || req.getOriginalPrice() != null) {
            price.setDiscountPercent(calcDiscount(price.getOriginalPrice(), price.getPrice()));
        }
        if (req.getCurrency() != null && !req.getCurrency().isBlank()) {
            price.setCurrency(req.getCurrency().trim().toUpperCase(Locale.ROOT));
        }
        if (req.getIsActive() != null) {
            price.setActive(req.getIsActive());
        }
    }

    /**
     * Sync plan↔feature links in place.
     * Removals are deleted explicitly so unchecked features are actually dropped from DB.
     */
    private void syncPlanFeatures(SubscriptionPlan plan, List<PlanFeatureAssignmentRequest> assignments) {
        Map<UUID, String> desired = new java.util.LinkedHashMap<>();
        for (PlanFeatureAssignmentRequest assignment : assignments) {
            PlanFeature feature = resolveFeature(assignment);
            String value = assignment.getValue() == null ? "" : assignment.getValue().trim();
            if (value.isBlank()) {
                throw new IllegalArgumentException("Feature value is required for " + feature.getCode());
            }
            desired.put(feature.getId(), value);
        }

        List<SubscriptionPlanFeature> existing = new ArrayList<>(
                plan.getPlanFeatures() == null ? List.of() : plan.getPlanFeatures());
        List<SubscriptionPlanFeature> toRemove = new ArrayList<>();

        for (SubscriptionPlanFeature link : existing) {
            if (link.getFeature() == null || link.getFeature().getId() == null) {
                toRemove.add(link);
                continue;
            }
            UUID featureId = link.getFeature().getId();
            if (!desired.containsKey(featureId)) {
                toRemove.add(link);
            } else {
                String nextValue = desired.remove(featureId);
                if (!nextValue.equals(link.getValue())) {
                    link.setValue(nextValue);
                }
            }
        }

        if (!toRemove.isEmpty()) {
            plan.getPlanFeatures().removeAll(toRemove);
            planFeatureRepository.deleteAll(toRemove);
            planFeatureRepository.flush();
        }

        for (Map.Entry<UUID, String> entry : desired.entrySet()) {
            PlanFeature feature = featureRepository.findById(entry.getKey())
                    .orElseThrow(() -> new AppException(ErrorCode.FEATURE_NOT_FOUND));
            SubscriptionPlanFeature link = SubscriptionPlanFeature.builder()
                    .feature(feature)
                    .value(entry.getValue())
                    .build();
            plan.addPlanFeature(link);
        }
    }

    private PlanFeature resolveFeature(PlanFeatureAssignmentRequest assignment) {
        if (assignment.getFeatureCode() != null && !assignment.getFeatureCode().isBlank()) {
            return featureRepository.findByCode(assignment.getFeatureCode().trim().toUpperCase(Locale.ROOT))
                    .orElseThrow(() -> new AppException(ErrorCode.FEATURE_NOT_FOUND));
        }
        if (assignment.getFeatureId() != null && !assignment.getFeatureId().isBlank()) {
            try {
                UUID id = UUID.fromString(assignment.getFeatureId().trim());
                return featureRepository.findById(id)
                        .orElseThrow(() -> new AppException(ErrorCode.FEATURE_NOT_FOUND));
            } catch (IllegalArgumentException e) {
                throw new AppException(ErrorCode.FEATURE_NOT_FOUND);
            }
        }
        throw new AppException(ErrorCode.FEATURE_NOT_FOUND);
    }

    private PlanFeature applyFeatureCreateFields(PlanFeature feature, AdminFeatureUpsertRequest request, String code) {
        feature.setCode(code);
        feature.setName(request.getName().trim());
        feature.setDescription(request.getDescription());
        feature.setValueType(request.getValueType() == null ? FeatureValueType.BOOLEAN : request.getValueType());
        feature.setDisplayOrder(request.getDisplayOrder() == null ? 0 : request.getDisplayOrder());
        feature.setActive(request.getIsActive() == null || Boolean.TRUE.equals(request.getIsActive()));
        return feature;
    }

    private void patchFeatureFields(PlanFeature feature, AdminFeatureUpsertRequest request) {
        if (request.getCode() != null && !request.getCode().isBlank()) {
            String code = request.getCode().trim().toUpperCase(Locale.ROOT);
            if (featureRepository.existsByCodeAndIdNot(code, feature.getId())) {
                throw new AppException(ErrorCode.FEATURE_CODE_EXISTS);
            }
            feature.setCode(code);
        }
        if (request.getName() != null && !request.getName().isBlank()) {
            feature.setName(request.getName().trim());
        }
        if (request.getDescription() != null) {
            feature.setDescription(request.getDescription());
        }
        if (request.getValueType() != null) {
            feature.setValueType(request.getValueType());
        }
        if (request.getDisplayOrder() != null) {
            feature.setDisplayOrder(request.getDisplayOrder());
        }
        if (request.getIsActive() != null) {
            feature.setActive(request.getIsActive());
        }
    }

    private UUID resolveUserId(UUID userId, String email) {
        if (userId != null) {
            if (!userProfileRepository.existsByAccountId(userId)) {
                throw new AppException(ErrorCode.USER_NOT_FOUND);
            }
            return userId;
        }
        if (email == null || email.isBlank()) {
            throw new AppException(ErrorCode.USER_NOT_FOUND);
        }
        return userProfileRepository.findByEmail(email.trim())
                .map(UserProfile::getAccountId)
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
    }

    private List<UUID> resolveUserIdsByKeyword(String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return null;
        }
        return userProfileRepository.searchByKeyword(keyword.trim(), Pageable.ofSize(200))
                .getContent().stream()
                .map(UserProfile::getAccountId)
                .toList();
    }

    private Map<UUID, UserProfile> loadProfiles(List<UUID> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Map.of();
        }
        return userIds.stream()
                .map(userProfileRepository::findByAccountId)
                .flatMap(java.util.Optional::stream)
                .collect(Collectors.toMap(UserProfile::getAccountId, Function.identity(), (a, b) -> a));
    }

    private Map<UUID, SubscriptionPlan> loadPlans(List<UUID> planIds) {
        if (planIds == null || planIds.isEmpty()) {
            return Map.of();
        }
        return planRepository.findAllById(planIds).stream()
                .collect(Collectors.toMap(SubscriptionPlan::getId, Function.identity()));
    }

    private void audit(String action, String entityType, String entityId, String detail) {
        auditService.log(JwtUserContext.getCurrentAccountIdOrNull(), action, entityType, entityId, detail);
    }

    private AdminPlanResponse toPlanResponse(SubscriptionPlan plan) {
        List<PlanFeatureValueResponse> features = PlanFeatureMapper.toFeatureValues(plan);
        List<SubscriptionPlanPriceResponse> prices = (plan.getPrices() == null
                ? java.util.Set.<SubscriptionPlanPrice>of()
                : plan.getPrices()).stream()
                .sorted(java.util.Comparator.comparing(SubscriptionPlanPrice::getDurationMonths,
                        java.util.Comparator.nullsLast(Integer::compareTo)))
                .map(this::toPriceResponse)
                .toList();
        return AdminPlanResponse.builder()
                .id(plan.getId().toString())
                .name(plan.getName())
                .slug(plan.getSlug())
                .tier(plan.getTier())
                .description(plan.getDescription())
                .features(features)
                .featureLabels(PlanFeatureMapper.toFeatureLabels(features))
                .prices(prices)
                .isPurchasable(plan.isPurchasable())
                .isActive(plan.isActive())
                .displayOrder(plan.getDisplayOrder())
                .createdAt(format(plan.getCreatedAt()))
                .updatedAt(format(plan.getUpdatedAt()))
                .build();
    }

    private SubscriptionPlanPriceResponse toPriceResponse(SubscriptionPlanPrice price) {
        Integer discount = price.getDiscountPercent() != null
                ? price.getDiscountPercent()
                : calcDiscount(price.getOriginalPrice(), price.getPrice());
        return SubscriptionPlanPriceResponse.builder()
                .id(price.getId().toString())
                .durationMonths(price.getDurationMonths())
                .price(price.getPrice())
                .originalPrice(price.getOriginalPrice())
                .currency(price.getCurrency())
                .discountPercent(discount)
                .isActive(price.isActive())
                .build();
    }

    private PlanFeatureResponse toFeatureResponse(PlanFeature feature) {
        return PlanFeatureResponse.builder()
                .id(feature.getId().toString())
                .code(feature.getCode())
                .name(feature.getName())
                .description(feature.getDescription())
                .valueType(feature.getValueType())
                .displayOrder(feature.getDisplayOrder())
                .isActive(feature.isActive())
                .createdAt(format(feature.getCreatedAt()))
                .updatedAt(format(feature.getUpdatedAt()))
                .build();
    }

    private AdminSubscriptionResponse toSubscriptionResponse(UserSubscription sub, UserProfile profile) {
        long daysRemaining = 0;
        if (sub.getEndDate() != null && sub.getEndDate().isAfter(LocalDateTime.now())) {
            daysRemaining = ChronoUnit.DAYS.between(LocalDateTime.now(), sub.getEndDate());
        }
        return AdminSubscriptionResponse.builder()
                .id(sub.getId().toString())
                .userId(sub.getUserId().toString())
                .userEmail(profile != null ? profile.getEmail() : null)
                .userName(profile != null ? profile.getFullName() : null)
                .planId(sub.getPlan() != null ? sub.getPlan().getId().toString() : null)
                .planName(sub.getPlan() != null ? sub.getPlan().getName() : null)
                .planSlug(sub.getPlan() != null ? sub.getPlan().getSlug() : null)
                .status(sub.getStatus().name())
                .startDate(format(sub.getStartDate()))
                .endDate(format(sub.getEndDate()))
                .autoRenew(sub.isAutoRenew())
                .daysRemaining(daysRemaining)
                .paymentTransactionId(sub.getPaymentTransactionId() != null
                        ? sub.getPaymentTransactionId().toString() : null)
                .createdAt(format(sub.getCreatedAt()))
                .build();
    }

    private AdminPaymentResponse toPaymentResponse(
            PaymentTransaction tx, UserProfile profile, SubscriptionPlan plan) {
        return AdminPaymentResponse.builder()
                .id(tx.getId().toString())
                .userId(tx.getUserId().toString())
                .userEmail(profile != null ? profile.getEmail() : null)
                .planId(tx.getPlanId().toString())
                .planName(plan != null ? plan.getName() : null)
                .orderCode(tx.getOrderCode())
                .amount(tx.getAmount())
                .currency(tx.getCurrency())
                .paymentMethod(tx.getPaymentMethod())
                .status(tx.getStatus().name())
                .gatewayTransactionId(tx.getGatewayTransactionId())
                .paidAt(format(tx.getPaidAt()))
                .createdAt(format(tx.getCreatedAt()))
                .build();
    }

    private Integer calcDiscount(BigDecimal original, BigDecimal price) {
        if (original == null || price == null || original.compareTo(BigDecimal.ZERO) <= 0) {
            return null;
        }
        if (original.compareTo(price) <= 0) {
            return 0;
        }
        return original.subtract(price)
                .multiply(BigDecimal.valueOf(100))
                .divide(original, 0, RoundingMode.HALF_UP)
                .intValue();
    }

    private String format(LocalDateTime value) {
        return value == null ? null : value.format(DT_FORMAT);
    }
}
