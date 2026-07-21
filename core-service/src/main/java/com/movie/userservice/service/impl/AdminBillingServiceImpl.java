package com.movie.userservice.service.impl;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.movie.userservice.dto.request.AdminExtendSubscriptionRequest;
import com.movie.userservice.dto.request.AdminGrantSubscriptionRequest;
import com.movie.userservice.dto.request.AdminPlanUpsertRequest;
import com.movie.userservice.dto.response.AdminBillingStatsResponse;
import com.movie.userservice.dto.response.AdminPaymentResponse;
import com.movie.userservice.dto.response.AdminPlanResponse;
import com.movie.userservice.dto.response.AdminSubscriptionResponse;
import com.movie.userservice.entity.PaymentTransaction;
import com.movie.userservice.entity.SubscriptionPlan;
import com.movie.userservice.entity.UserProfile;
import com.movie.userservice.entity.UserSubscription;
import com.movie.userservice.enums.PaymentStatus;
import com.movie.userservice.enums.SubscriptionStatus;
import com.movie.userservice.exception.AppException;
import com.movie.userservice.exception.ErrorCode;
import com.movie.userservice.repository.PaymentTransactionRepository;
import com.movie.userservice.repository.SubscriptionPlanRepository;
import com.movie.userservice.repository.UserProfileRepository;
import com.movie.userservice.repository.UserSubscriptionRepository;
import com.movie.userservice.service.AdminBillingService;
import com.movie.userservice.service.AuditService;
import com.movie.userservice.util.JwtUserContext;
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
import java.util.Collections;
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
    private final UserSubscriptionRepository subscriptionRepository;
    private final PaymentTransactionRepository paymentTransactionRepository;
    private final UserProfileRepository userProfileRepository;
    private final AuditService auditService;
    private final ObjectMapper objectMapper;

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

        // Approx MRR: for each ACTIVE sub, allocate plan.price / durationMonths
        BigDecimal approxMrr = BigDecimal.ZERO;
        for (UserSubscription sub : subscriptionRepository.findAllByStatus(SubscriptionStatus.ACTIVE)) {
            SubscriptionPlan plan = sub.getPlan();
            if (plan == null || plan.getPrice() == null || plan.getDurationMonths() == null
                    || plan.getDurationMonths() <= 0) {
                continue;
            }
            approxMrr = approxMrr.add(plan.getPrice()
                    .divide(BigDecimal.valueOf(plan.getDurationMonths()), 0, RoundingMode.HALF_UP));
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
        return planRepository.findAllByOrderByDisplayOrderAsc().stream()
                .map(this::toPlanResponse)
                .toList();
    }

    @Override
    @Transactional
    public AdminPlanResponse createPlan(AdminPlanUpsertRequest request) {
        if (planRepository.findBySlug(request.getSlug().trim().toLowerCase(Locale.ROOT)).isPresent()) {
            throw new AppException(ErrorCode.PLAN_SLUG_EXISTS);
        }
        SubscriptionPlan plan = applyPlanFields(new SubscriptionPlan(), request);
        plan = planRepository.save(plan);
        audit("BILLING_PLAN_CREATE", "SubscriptionPlan", plan.getId().toString(),
                "Created plan " + plan.getSlug());
        return toPlanResponse(plan);
    }

    @Override
    @Transactional
    public AdminPlanResponse updatePlan(UUID planId, AdminPlanUpsertRequest request) {
        SubscriptionPlan plan = planRepository.findById(planId)
                .orElseThrow(() -> new AppException(ErrorCode.PLAN_NOT_FOUND));
        String slug = request.getSlug().trim().toLowerCase(Locale.ROOT);
        if (planRepository.existsBySlugAndIdNot(slug, planId)) {
            throw new AppException(ErrorCode.PLAN_SLUG_EXISTS);
        }
        applyPlanFields(plan, request);
        plan = planRepository.save(plan);
        audit("BILLING_PLAN_UPDATE", "SubscriptionPlan", planId.toString(), "Updated plan " + slug);
        return toPlanResponse(plan);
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
        return toPlanResponse(plan);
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
        if (sub.getStatus() == SubscriptionStatus.EXPIRED || sub.getStatus() == SubscriptionStatus.CANCELLED) {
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
        LocalDateTime end = request.getDays() != null
                ? start.plusDays(request.getDays())
                : start.plusMonths(plan.getDurationMonths());

        UserSubscription sub = UserSubscription.builder()
                .userId(userId)
                .plan(plan)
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
        if (tx.getStatus() == PaymentStatus.SUCCESS || tx.getStatus() == PaymentStatus.REFUNDED) {
            throw new AppException(ErrorCode.PAYMENT_ALREADY_PROCESSED);
        }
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
        if (tx.getStatus() != PaymentStatus.SUCCESS) {
            throw new AppException(ErrorCode.PAYMENT_FAILED);
        }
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

    private SubscriptionPlan applyPlanFields(SubscriptionPlan plan, AdminPlanUpsertRequest request) {
        plan.setName(request.getName().trim());
        plan.setSlug(request.getSlug().trim().toLowerCase(Locale.ROOT));
        plan.setDurationMonths(request.getDurationMonths());
        plan.setPrice(request.getPrice());
        plan.setOriginalPrice(request.getOriginalPrice());
        plan.setCurrency(request.getCurrency() == null || request.getCurrency().isBlank()
                ? "VND" : request.getCurrency().trim().toUpperCase(Locale.ROOT));
        plan.setDescription(request.getDescription());
        plan.setFeatures(serializeFeatures(request.getFeatures()));
        plan.setActive(request.getIsActive() == null || Boolean.TRUE.equals(request.getIsActive()));
        plan.setDisplayOrder(request.getDisplayOrder() == null ? 0 : request.getDisplayOrder());
        return plan;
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
        return AdminPlanResponse.builder()
                .id(plan.getId().toString())
                .name(plan.getName())
                .slug(plan.getSlug())
                .durationMonths(plan.getDurationMonths())
                .price(plan.getPrice())
                .originalPrice(plan.getOriginalPrice())
                .currency(plan.getCurrency())
                .description(plan.getDescription())
                .features(parseFeatures(plan.getFeatures()))
                .isActive(plan.isActive())
                .displayOrder(plan.getDisplayOrder())
                .discountPercent(calcDiscount(plan.getOriginalPrice(), plan.getPrice()))
                .createdAt(format(plan.getCreatedAt()))
                .updatedAt(format(plan.getUpdatedAt()))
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

    private List<String> parseFeatures(String raw) {
        if (raw == null || raw.isBlank()) {
            return Collections.emptyList();
        }
        try {
            return objectMapper.readValue(raw, new TypeReference<List<String>>() {});
        } catch (Exception e) {
            return Collections.emptyList();
        }
    }

    private String serializeFeatures(List<String> features) {
        if (features == null) {
            return "[]";
        }
        try {
            return objectMapper.writeValueAsString(features);
        } catch (Exception e) {
            return "[]";
        }
    }

    private String format(LocalDateTime value) {
        return value == null ? null : value.format(DT_FORMAT);
    }
}
