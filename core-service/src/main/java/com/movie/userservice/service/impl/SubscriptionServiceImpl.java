package com.movie.userservice.service.impl;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.movie.userservice.dto.request.PaymentCallbackRequest;
import com.movie.userservice.dto.request.SubscribeRequest;
import com.movie.userservice.dto.response.PaymentHistoryResponse;
import com.movie.userservice.dto.response.PaymentInitResponse;
import com.movie.userservice.dto.response.SubscriptionPlanResponse;
import com.movie.userservice.dto.response.UserSubscriptionResponse;
import com.movie.userservice.entity.PaymentTransaction;
import com.movie.userservice.entity.SubscriptionPlan;
import com.movie.userservice.entity.UserSubscription;
import com.movie.userservice.enums.NotificationType;
import com.movie.userservice.enums.PaymentStatus;
import com.movie.userservice.enums.SubscriptionStatus;
import com.movie.userservice.exception.AppException;
import com.movie.userservice.exception.ErrorCode;
import com.movie.userservice.repository.PaymentTransactionRepository;
import com.movie.userservice.repository.SubscriptionPlanRepository;
import com.movie.userservice.repository.UserProfileRepository;
import com.movie.userservice.repository.UserSubscriptionRepository;
import com.movie.userservice.service.AuditService;
import com.movie.userservice.service.NotificationService;
import com.movie.userservice.service.PaymentService;
import com.movie.userservice.service.SubscriptionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
@Slf4j
public class SubscriptionServiceImpl implements SubscriptionService {

    private final SubscriptionPlanRepository planRepository;
    private final UserProfileRepository userProfileRepository;
    private final UserSubscriptionRepository subscriptionRepository;
    private final PaymentTransactionRepository paymentTransactionRepository;
    private final List<PaymentService> paymentServices;
    private final ObjectMapper objectMapper;
    private final NotificationService notificationService;
    private final AuditService auditService;

    @Value("${app.payment.provider:STRIPE}")
    private String configuredPaymentProvider;

    @Value("${app.payment.mock-enabled:false}")
    private boolean mockPaymentEnabled;

    @Value("${app.payment.pending-ttl-minutes:30}")
    private long pendingPaymentTtlMinutes;

    private static final DateTimeFormatter DT_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    @Override
    public List<SubscriptionPlanResponse> getActivePlans() {
        return planRepository.findAllByIsActiveTrueOrderByDisplayOrderAsc().stream()
                .filter(plan -> isPremiumPlan(plan.getSlug()))
                .map(this::toPlanResponse)
                .toList();
    }

    @Override
    @Transactional
    public UserSubscriptionResponse getCurrentSubscription(UUID userId) {
        // Auto-heal: activate any pending subscription whose payment transaction is already SUCCESS
        List<PaymentTransaction> successfulTransactions = paymentTransactionRepository
                .findAllByUserIdOrderByCreatedAtDesc(userId, PageRequest.of(0, 20))
                .getContent().stream()
                .filter(tx -> tx.getStatus() == PaymentStatus.SUCCESS)
                .toList();

        for (PaymentTransaction tx : successfulTransactions) {
            subscriptionRepository.findFirstByPaymentTransactionId(tx.getId())
                    .filter(sub -> sub.getStatus() == SubscriptionStatus.PENDING)
                    .ifPresent(sub -> {
                        log.info("Auto-activating pending subscription {} for successful order {}", sub.getId(), tx.getOrderCode());
                        activateSubscription(tx, tx.getGatewayTransactionId(), null);
                    });
        }

        return subscriptionRepository
                .findEffectiveSubscription(userId, LocalDateTime.now())
                .map(this::toSubscriptionResponse)
                .orElse(null);
    }

    @Override
    @Transactional
    public PaymentInitResponse subscribe(UUID userId, SubscribeRequest request) {
        // The profile always exists before checkout and gives every payment mutation a
        // stable per-user row to lock, including the first subscription ever created.
        userProfileRepository.lockByAccountId(userId);
        List<UserSubscription> subscriptions = subscriptionRepository.lockAllByUserId(userId);
        LocalDateTime now = LocalDateTime.now();

        List<UserSubscription> pending = subscriptions.stream()
                .filter(sub -> sub.getStatus() == SubscriptionStatus.PENDING)
                .toList();
        LocalDateTime pendingCutoff = now.minusMinutes(Math.max(1, pendingPaymentTtlMinutes));
        boolean hasLivePending = pending.stream().anyMatch(sub -> {
            LocalDateTime created = sub.getCreatedAt() != null ? sub.getCreatedAt() : sub.getStartDate();
            return created != null && created.isAfter(pendingCutoff);
        });
        if (hasLivePending) {
            throw new AppException(ErrorCode.PAYMENT_ALREADY_PENDING,
                    "Bạn đang có một giao dịch chờ thanh toán. Vui lòng hoàn tất hoặc thử lại sau.");
        }
        pending.forEach(this::expireAbandonedPendingSubscription);

        SubscriptionPlan plan = planRepository.findById(request.getPlanId())
                .filter(SubscriptionPlan::isActive)
                .filter(candidate -> isPremiumPlan(candidate.getSlug()))
                .orElseThrow(() -> new AppException(ErrorCode.PLAN_NOT_FOUND));

        String orderCode = "SUB-" + System.currentTimeMillis() + "-" + UUID.randomUUID().toString().substring(0, 8);
        String paymentMethod = resolvePaymentMethod(request.getPaymentMethod());
        PaymentTransaction transaction = PaymentTransaction.builder()
                .userId(userId)
                .planId(plan.getId())
                .orderCode(orderCode)
                .amount(plan.getPrice())
                .currency(plan.getCurrency())
                .paymentMethod(paymentMethod)
                .status(PaymentStatus.PENDING)
                .build();

        paymentTransactionRepository.save(transaction);

        UserSubscription subscription = UserSubscription.builder()
                .userId(userId)
                .plan(plan)
                .status(SubscriptionStatus.PENDING)
                .startDate(now)
                .endDate(now.plusMonths(plan.getDurationMonths()))
                .autoRenew(false)
                .paymentTransactionId(transaction.getId())
                .build();

        subscriptionRepository.save(subscription);

        log.info("Created subscription order {} for user {} with plan {}", orderCode, userId, plan.getName());

        PaymentService selectedPaymentService = getPaymentService(paymentMethod);
        return selectedPaymentService.createPayment(transaction);
    }

    @Override
    @Transactional
    public void handlePaymentCallback(PaymentCallbackRequest callback) {
        String orderCode = callback.getOrderCode();
        String status = callback.getStatus();
        String gatewayTxId = callback.getGatewayTransactionId();
        Map<String, String> rawParams = callback.getRawParams();

        // VNPay return URL uses vnp_* query params.
        if (rawParams != null && rawParams.containsKey("vnp_TxnRef")) {
            orderCode = rawParams.get("vnp_TxnRef");
            gatewayTxId = rawParams.get("vnp_TransactionNo");
            String responseCode = rawParams.get("vnp_ResponseCode");
            status = "00".equals(responseCode) ? "SUCCESS" : "FAILED";
        } else if (gatewayTxId == null && rawParams != null) {
            // Stripe Checkout return URL provides session_id.
            gatewayTxId = rawParams.get("session_id");
        }

        if (orderCode == null || orderCode.isEmpty()) {
            throw new AppException(ErrorCode.PAYMENT_FAILED);
        }

        PaymentTransaction transaction = paymentTransactionRepository
                .findByOrderCodeForUpdate(orderCode)
                .orElseThrow(() -> new AppException(ErrorCode.PAYMENT_FAILED));

        // Idempotent: check if transaction is already SUCCESS but subscription is still PENDING
        if (transaction.getStatus() == PaymentStatus.SUCCESS) {
            UserSubscription sub = subscriptionRepository
                    .findFirstByPaymentTransactionId(transaction.getId())
                    .orElse(null);
            if (sub != null && sub.getStatus() == SubscriptionStatus.PENDING) {
                activateSubscription(transaction, gatewayTxId != null ? gatewayTxId : transaction.getGatewayTransactionId(), rawParams);
                return;
            }
            log.info("Payment callback ignored — order {} already {}", orderCode, transaction.getStatus());
            return;
        }
        if (transaction.getStatus() == PaymentStatus.FAILED || transaction.getStatus() == PaymentStatus.REFUNDED) {
            log.info("Payment callback ignored — order {} already {}", orderCode, transaction.getStatus());
            return;
        }

        PaymentService selectedPaymentService = getPaymentService(transaction.getPaymentMethod());

        Map<String, String> params = rawParams != null
                ? new HashMap<>(rawParams)
                : new HashMap<>();
        params.putIfAbsent("orderCode", orderCode);
        if (status != null) {
            params.putIfAbsent("status", status);
        }
        if (gatewayTxId != null) {
            params.putIfAbsent("session_id", gatewayTxId);
            params.putIfAbsent("gatewayTransactionId", gatewayTxId);
        }

        boolean verified = selectedPaymentService.verifyCallback(params, transaction);
        // Stripe browser return may omit status=SUCCESS; verification against Stripe API is enough.
        boolean successClaimed = "STRIPE".equalsIgnoreCase(transaction.getPaymentMethod())
                || "SUCCESS".equalsIgnoreCase(status);

        if (verified && successClaimed) {
            String resolvedGatewayId = gatewayTxId != null ? gatewayTxId : params.get("session_id");
            activateSubscription(transaction, resolvedGatewayId, rawParams);
            return;
        }

        if (isExplicitFailure(status, rawParams)) {
            failPendingPayment(transaction);
            return;
        }

        // Forged/tampered or temporarily unverifiable success must not destroy a recoverable pending order.
        // Signed Stripe webhook can still fulfill it.
        throw new AppException(ErrorCode.PAYMENT_FAILED, "Không xác minh được giao dịch");
    }

    @Override
    @Transactional
    public void handleVerifiedStripeCheckout(
            String sessionId,
            String orderCode,
            String paymentStatus,
            Long amountTotal,
            String currency,
            String paymentIntentId) {
        if (orderCode == null || orderCode.isBlank()) {
            throw new AppException(ErrorCode.PAYMENT_FAILED, "Stripe session không có mã đơn hàng");
        }

        PaymentTransaction transaction = paymentTransactionRepository
                .findByOrderCodeForUpdate(orderCode)
                .orElseThrow(() -> new AppException(ErrorCode.PAYMENT_FAILED));

        if (transaction.getStatus() == PaymentStatus.SUCCESS) {
            UserSubscription sub = subscriptionRepository
                    .findFirstByPaymentTransactionId(transaction.getId())
                    .orElse(null);
            if (sub != null && sub.getStatus() == SubscriptionStatus.PENDING) {
                activateSubscription(transaction, paymentIntentId == null || paymentIntentId.isBlank() ? sessionId : paymentIntentId, null);
            }
            return;
        }
        if (transaction.getStatus() != PaymentStatus.PENDING) {
            throw new AppException(ErrorCode.PAYMENT_ALREADY_PROCESSED);
        }

        if (!"STRIPE".equalsIgnoreCase(transaction.getPaymentMethod())
                || !"paid".equalsIgnoreCase(paymentStatus)
                || amountTotal == null
                || expectedSmallestUnit(transaction) != amountTotal
                || currency == null
                || !transaction.getCurrency().equalsIgnoreCase(currency)) {
            log.warn("Rejected mismatched Stripe checkout for order {}", orderCode);
            throw new AppException(ErrorCode.PAYMENT_FAILED, "Stripe checkout không khớp đơn hàng");
        }

        Map<String, String> audit = new HashMap<>();
        audit.put("session_id", sessionId);
        audit.put("payment_status", paymentStatus);
        audit.put("currency", currency);
        audit.put("amount_total", String.valueOf(amountTotal));
        activateSubscription(
                transaction,
                paymentIntentId == null || paymentIntentId.isBlank() ? sessionId : paymentIntentId,
                audit);
    }

    private void activateSubscription(
            PaymentTransaction transaction,
            String gatewayTransactionId,
            Map<String, String> gatewayResponse) {
        userProfileRepository.lockByAccountId(transaction.getUserId());
        subscriptionRepository.lockAllByUserId(transaction.getUserId());

        transaction.setStatus(PaymentStatus.SUCCESS);
        transaction.setGatewayTransactionId(gatewayTransactionId);
        transaction.setPaidAt(LocalDateTime.now());
        if (gatewayResponse != null) {
            try {
                transaction.setGatewayResponse(objectMapper.writeValueAsString(gatewayResponse));
            } catch (Exception e) {
                log.warn("Failed to serialize gateway response for order {}", transaction.getOrderCode());
            }
        }
        paymentTransactionRepository.save(transaction);

        UserSubscription subscription = subscriptionRepository
                .findFirstByPaymentTransactionId(transaction.getId())
                .filter(sub -> sub.getStatus() == SubscriptionStatus.PENDING)
                .orElseThrow(() -> new AppException(ErrorCode.SUBSCRIPTION_NOT_FOUND));

        LocalDateTime now = LocalDateTime.now();
        LocalDateTime periodStart = subscriptionRepository
                .findFirstByUserIdAndStatusOrderByEndDateDesc(transaction.getUserId(), SubscriptionStatus.ACTIVE)
                .map(UserSubscription::getEndDate)
                .filter(endDate -> endDate != null && endDate.isAfter(now))
                .orElse(now);
        subscription.setStatus(SubscriptionStatus.ACTIVE);
        subscription.setStartDate(now);
        subscription.setEndDate(periodStart.plusMonths(subscription.getPlan().getDurationMonths()));
        subscription.setAutoRenew(false);
        subscriptionRepository.save(subscription);

        log.info("Subscription activated for user {} until {}", transaction.getUserId(), subscription.getEndDate());
        notificationService.create(transaction.getUserId(), NotificationType.SUBSCRIPTION,
                "Kích hoạt gói thành công",
                "Gói " + subscription.getPlan().getName() + " đã được kích hoạt, hiệu lực đến "
                        + subscription.getEndDate().toLocalDate() + ".",
                "/tai-khoan?tab=billing");
    }

    private void failPendingPayment(PaymentTransaction transaction) {
        transaction.setStatus(PaymentStatus.FAILED);
        paymentTransactionRepository.save(transaction);

        subscriptionRepository
                .findFirstByPaymentTransactionId(transaction.getId())
                .filter(sub -> sub.getStatus() == SubscriptionStatus.PENDING)
                .ifPresent(sub -> {
                    sub.setStatus(SubscriptionStatus.CANCELLED);
                    subscriptionRepository.save(sub);
                });

        notificationService.create(transaction.getUserId(), NotificationType.PAYMENT,
                "Thanh toán không thành công",
                "Giao dịch " + transaction.getOrderCode() + " chưa được xử lý thành công. "
                        + "Vui lòng thử lại hoặc chọn phương thức thanh toán khác.",
                "/subcription");

        log.info("Payment cancelled or failed for order {}", transaction.getOrderCode());
    }

    private boolean isExplicitFailure(String status, Map<String, String> rawParams) {
        if ("FAILED".equalsIgnoreCase(status) || "CANCELLED".equalsIgnoreCase(status)) {
            return true;
        }
        return rawParams != null
                && rawParams.containsKey("vnp_ResponseCode")
                && !"00".equals(rawParams.get("vnp_ResponseCode"));
    }

    private long expectedSmallestUnit(PaymentTransaction transaction) {
        if ("VND".equalsIgnoreCase(transaction.getCurrency())
                || "JPY".equalsIgnoreCase(transaction.getCurrency())) {
            return transaction.getAmount().longValueExact();
        }
        return transaction.getAmount().movePointRight(2).longValueExact();
    }

    @Override
    public List<PaymentHistoryResponse> getPaymentHistory(UUID userId) {
        return paymentTransactionRepository
                .findAllByUserIdOrderByCreatedAtDesc(userId, PageRequest.of(0, 50))
                .getContent().stream()
                .map(this::toPaymentHistoryResponse)
                .toList();
    }

    private SubscriptionPlanResponse toPlanResponse(SubscriptionPlan plan) {
        List<String> featureList = Collections.emptyList();
        if (plan.getFeatures() != null && !plan.getFeatures().isBlank()) {
            try {
                featureList = objectMapper.readValue(plan.getFeatures(), new TypeReference<>() {});
            } catch (Exception e) {
                log.warn("Failed to parse features JSON for plan {}", plan.getSlug(), e);
            }
        }

        Integer discountPercent = null;
        if (plan.getOriginalPrice() != null && plan.getOriginalPrice().compareTo(BigDecimal.ZERO) > 0
                && plan.getPrice().compareTo(plan.getOriginalPrice()) < 0) {
            discountPercent = plan.getOriginalPrice().subtract(plan.getPrice())
                    .multiply(BigDecimal.valueOf(100))
                    .divide(plan.getOriginalPrice(), 0, RoundingMode.HALF_UP)
                    .intValue();
        }

        return SubscriptionPlanResponse.builder()
                .id(plan.getId().toString())
                .name(plan.getName())
                .slug(plan.getSlug())
                .durationMonths(plan.getDurationMonths())
                .price(plan.getPrice())
                .originalPrice(plan.getOriginalPrice())
                .currency(plan.getCurrency())
                .description(plan.getDescription())
                .features(featureList)
                .displayOrder(plan.getDisplayOrder())
                .discountPercent(discountPercent)
                .build();
    }

    @Override
    @Transactional
    public UserSubscriptionResponse setAutoRenew(UUID userId, boolean enabled) {
        if (enabled) {
            throw new AppException(ErrorCode.PAYMENT_FAILED,
                    "Gia hạn tự động chưa được hỗ trợ. Vui lòng gia hạn thủ công khi gói sắp hết hạn.");
        }
        UserSubscription sub = subscriptionRepository
                .findEffectiveSubscription(userId, LocalDateTime.now())
                .orElseThrow(() -> new AppException(ErrorCode.SUBSCRIPTION_NOT_FOUND));
        sub.setAutoRenew(enabled);
        subscriptionRepository.save(sub);
        log.info("User {} set auto-renew={} for subscription {}", userId, enabled, sub.getId());
        notificationService.create(userId, NotificationType.SUBSCRIPTION,
                enabled ? "Đã bật gia hạn tự động" : "Đã tắt gia hạn tự động",
                enabled
                        ? "Gói " + sub.getPlan().getName() + " sẽ tự động gia hạn khi hết hạn vào "
                                + sub.getEndDate().toLocalDate() + "."
                        : "Gói " + sub.getPlan().getName() + " sẽ không tự gia hạn. Bạn vẫn dùng được đến "
                                + sub.getEndDate().toLocalDate() + ".",
                "/tai-khoan?tab=billing");
        return toSubscriptionResponse(sub);
    }

    @Override
    @Transactional
    public UserSubscriptionResponse cancel(UUID userId) {
        UserSubscription sub = subscriptionRepository
                .findEffectiveSubscription(userId, LocalDateTime.now())
                .orElseThrow(() -> new AppException(ErrorCode.SUBSCRIPTION_NOT_FOUND));
        sub.setAutoRenew(false);
        subscriptionRepository.save(sub);
        auditService.log(userId, "SUBSCRIPTION_CANCEL_AUTORENEW", "UserSubscription",
                sub.getId().toString(), "Auto-renew cancelled by user");
        log.info("User {} cancelled auto-renew for subscription {} (active until {})",
                userId, sub.getId(), sub.getEndDate());
        notificationService.create(userId, NotificationType.SUBSCRIPTION,
                "Đã hủy gia hạn gói",
                "Bạn đã hủy gia hạn gói " + sub.getPlan().getName() + ". Gói vẫn có hiệu lực đến "
                        + sub.getEndDate().toLocalDate() + ".",
                "/tai-khoan?tab=billing");
        return toSubscriptionResponse(sub);
    }

    private UserSubscriptionResponse toSubscriptionResponse(UserSubscription sub) {
        long daysRemaining = Math.max(0, ChronoUnit.DAYS.between(LocalDateTime.now(), sub.getEndDate()));

        LocalDateTime earliestStart = subscriptionRepository
                .findAllByUserIdAndStatusOrderByCreatedAtDesc(sub.getUserId(), SubscriptionStatus.ACTIVE)
                .stream()
                .map(UserSubscription::getStartDate)
                .filter(d -> d != null)
                .min(LocalDateTime::compareTo)
                .orElse(sub.getStartDate());

        String displayName = "Gói Premium";
        if (sub.getPlan() != null && sub.getPlan().getName() != null) {
            String raw = sub.getPlan().getName().toLowerCase();
            if (raw.contains("vip")) {
                displayName = "Gói VIP";
            } else if (raw.contains("premium")) {
                displayName = "Gói Premium";
            } else {
                displayName = sub.getPlan().getName();
            }
        }

        return UserSubscriptionResponse.builder()
                .id(sub.getId().toString())
                .status(sub.getStatus().name())
                .planName(displayName)
                .planSlug(sub.getPlan().getSlug())
                .startDate(earliestStart.format(DT_FORMAT))
                .endDate(sub.getEndDate().format(DT_FORMAT))
                .autoRenew(sub.isAutoRenew())
                .daysRemaining(daysRemaining)
                .isActive(sub.getStatus() == SubscriptionStatus.ACTIVE && sub.getEndDate().isAfter(LocalDateTime.now()))
                .build();
    }

    private PaymentHistoryResponse toPaymentHistoryResponse(PaymentTransaction tx) {
        String planName = planRepository.findById(tx.getPlanId())
                .map(SubscriptionPlan::getName)
                .orElse("Unknown Plan");

        return PaymentHistoryResponse.builder()
                .id(tx.getId().toString())
                .orderCode(tx.getOrderCode())
                .planName(planName)
                .amount(tx.getAmount())
                .currency(tx.getCurrency())
                .paymentMethod(tx.getPaymentMethod())
                .status(tx.getStatus().name())
                .paidAt(tx.getPaidAt() != null ? tx.getPaidAt().format(DT_FORMAT) : null)
                .createdAt(tx.getCreatedAt().format(DT_FORMAT))
                .build();
    }

    private PaymentService getPaymentService(String method) {
        if ("MOCK".equalsIgnoreCase(method) && !mockPaymentEnabled) {
            throw new AppException(
                    ErrorCode.PAYMENT_FAILED,
                    "Cổng thanh toán thử nghiệm đã bị vô hiệu hóa");
        }
        return paymentServices.stream()
                .filter(ps -> ps.getPaymentMethod().equalsIgnoreCase(method))
                .findFirst()
                .orElseThrow(() -> new AppException(
                        ErrorCode.PAYMENT_FAILED,
                        "Cổng thanh toán chưa sẵn sàng"));
    }

    private String configuredPaymentMethod() {
        String method = configuredPaymentProvider == null
                ? ""
                : configuredPaymentProvider.trim().toUpperCase();
        if (method.isBlank()) {
            throw new AppException(ErrorCode.PAYMENT_FAILED, "Cổng thanh toán chưa được cấu hình");
        }
        if ("MOCK".equals(method) && !mockPaymentEnabled) {
            throw new AppException(
                    ErrorCode.PAYMENT_FAILED,
                    "Cổng thanh toán thử nghiệm đã bị vô hiệu hóa");
        }
        return method;
    }

    /** Prefer the client-selected gateway when valid; otherwise fall back to server default. */
    private String resolvePaymentMethod(String requested) {
        if (requested == null || requested.isBlank()) {
            return configuredPaymentMethod();
        }
        String method = requested.trim().toUpperCase();
        if (!method.equals("VNPAY") && !method.equals("STRIPE") && !method.equals("MOCK")) {
            throw new AppException(ErrorCode.PAYMENT_FAILED, "Phương thức thanh toán không hỗ trợ");
        }
        if ("MOCK".equals(method) && !mockPaymentEnabled) {
            throw new AppException(
                    ErrorCode.PAYMENT_FAILED,
                    "Cổng thanh toán thử nghiệm đã bị vô hiệu hóa");
        }
        return method;
    }

    private boolean isPremiumPlan(String slug) {
        return slug != null && slug.trim().toLowerCase(Locale.ROOT).startsWith("premium-");
    }

    private void expireAbandonedPendingSubscription(UserSubscription subscription) {
        subscription.setStatus(SubscriptionStatus.CANCELLED);
        subscription.setAutoRenew(false);
        subscriptionRepository.save(subscription);
        if (subscription.getPaymentTransactionId() == null) {
            return;
        }
        paymentTransactionRepository.findById(subscription.getPaymentTransactionId())
                .filter(transaction -> transaction.getStatus() == PaymentStatus.PENDING)
                .ifPresent(transaction -> {
                    transaction.setStatus(PaymentStatus.FAILED);
                    paymentTransactionRepository.save(transaction);
                });
    }
}
