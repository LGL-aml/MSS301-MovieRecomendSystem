package com.movie.userservice.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.movie.userservice.dto.request.PaymentCallbackRequest;
import com.movie.userservice.dto.request.SubscribeRequest;
import com.movie.userservice.dto.response.PaymentHistoryResponse;
import com.movie.userservice.dto.response.PaymentInitResponse;
import com.movie.userservice.dto.response.SubscriptionPlanPriceResponse;
import com.movie.userservice.dto.response.PendingPaymentResponse;
import com.movie.userservice.dto.response.SubscriptionPlanResponse;
import com.movie.userservice.dto.response.UserSubscriptionResponse;
import com.movie.userservice.entity.PaymentTransaction;
import com.movie.userservice.entity.SubscriptionPlan;
import com.movie.userservice.entity.SubscriptionPlanPrice;
import com.movie.userservice.entity.UserSubscription;
import com.movie.userservice.enums.NotificationType;
import com.movie.userservice.enums.PaymentStatus;
import com.movie.userservice.enums.SubscriptionStatus;
import com.movie.userservice.exception.AppException;
import com.movie.userservice.exception.ErrorCode;
import com.movie.userservice.repository.PaymentTransactionRepository;
import com.movie.userservice.repository.SubscriptionPlanPriceRepository;
import com.movie.userservice.repository.SubscriptionPlanRepository;
import com.movie.userservice.repository.UserProfileRepository;
import com.movie.userservice.repository.UserSubscriptionRepository;
import com.movie.userservice.service.AuditService;
import com.movie.userservice.service.NotificationService;
import com.movie.userservice.service.PaymentService;
import com.movie.userservice.service.SubscriptionService;
import com.movie.userservice.util.StatusTransition;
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
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
@Slf4j
public class SubscriptionServiceImpl implements SubscriptionService {

    private final SubscriptionPlanRepository planRepository;
    private final SubscriptionPlanPriceRepository priceRepository;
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
        // Include Free (non-purchasable) for comparison UI + all active VIP/Premium variants
        return planRepository.findAllActiveWithFeatures().stream()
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

        SubscriptionPlanPrice planPrice = priceRepository.findWithPlanById(request.getPriceId())
                .filter(SubscriptionPlanPrice::isActive)
                .orElseThrow(() -> new AppException(ErrorCode.PLAN_PRICE_NOT_FOUND));

        SubscriptionPlan plan = planPrice.getPlan();
        if (plan == null || !plan.isActive() || !plan.isPurchasable()) {
            throw new AppException(ErrorCode.PLAN_NOT_FOUND);
        }

        String orderCode = "SUB-" + System.currentTimeMillis() + "-" + UUID.randomUUID().toString().substring(0, 8);
        String paymentMethod = resolvePaymentMethod(request.getPaymentMethod());
        PaymentTransaction transaction = PaymentTransaction.builder()
                .userId(userId)
                .planId(plan.getId())
                .priceId(planPrice.getId())
                .orderCode(orderCode)
                .amount(planPrice.getPrice())
                .currency(planPrice.getCurrency())
                .paymentMethod(paymentMethod)
                .status(PaymentStatus.PENDING)
                .build();

        paymentTransactionRepository.save(transaction);

        UserSubscription subscription = UserSubscription.builder()
                .userId(userId)
                .plan(plan)
                .priceId(planPrice.getId())
                .durationMonths(planPrice.getDurationMonths())
                .status(SubscriptionStatus.PENDING)
                .startDate(now)
                .endDate(now.plusMonths(planPrice.getDurationMonths()))
                // No payment mandate is stored, so nothing can be charged automatically.
                .autoRenew(false)
                .paymentTransactionId(transaction.getId())
                .build();

        subscriptionRepository.save(subscription);

        log.info("Created subscription order {} for user {} with plan {} / price {}m",
                orderCode, userId, plan.getName(), planPrice.getDurationMonths());

        PaymentService selectedPaymentService = getPaymentService(paymentMethod);
        return selectedPaymentService.createPayment(transaction);
    }

    @Override
    public PendingPaymentResponse getPendingPayment(UUID userId) {
        LocalDateTime now = LocalDateTime.now();
        return findLivePending(subscriptionRepository.findAllByUserIdOrderByCreatedAtDesc(userId), now)
                .flatMap(sub -> resolvePendingTransaction(sub)
                        .map(tx -> toPendingResponse(sub, tx)))
                .orElse(null);
    }

    @Override
    @Transactional
    public PaymentInitResponse resumePendingPayment(UUID userId) {
        userProfileRepository.lockByAccountId(userId);
        List<UserSubscription> subscriptions = subscriptionRepository.lockAllByUserId(userId);
        LocalDateTime now = LocalDateTime.now();

        UserSubscription pending = findLivePending(subscriptions, now)
                .orElseThrow(() -> new AppException(ErrorCode.PAYMENT_FAILED,
                        "Không có giao dịch chờ thanh toán để tiếp tục."));
        PaymentTransaction transaction = resolvePendingTransaction(pending)
                .orElseThrow(() -> new AppException(ErrorCode.PAYMENT_FAILED,
                        "Không có giao dịch chờ thanh toán để tiếp tục."));

        // Re-issue a fresh gateway checkout for the SAME order — the orderCode is unchanged so the
        // existing pending transaction/subscription still fulfils on the callback.
        log.info("Resuming pending order {} for user {}", transaction.getOrderCode(), userId);
        return getPaymentService(transaction.getPaymentMethod()).createPayment(transaction);
    }

    @Override
    @Transactional
    public void cancelPendingPayment(UUID userId) {
        userProfileRepository.lockByAccountId(userId);
        subscriptionRepository.lockAllByUserId(userId).stream()
                .filter(sub -> sub.getStatus() == SubscriptionStatus.PENDING)
                .forEach(this::expireAbandonedPendingSubscription);
        log.info("Cancelled pending checkout(s) for user {}", userId);
    }

    /** Newest PENDING subscription created within the pending TTL window, if any. */
    private Optional<UserSubscription> findLivePending(List<UserSubscription> subscriptions, LocalDateTime now) {
        LocalDateTime cutoff = now.minusMinutes(Math.max(1, pendingPaymentTtlMinutes));
        return subscriptions.stream()
                .filter(sub -> sub.getStatus() == SubscriptionStatus.PENDING)
                .filter(sub -> {
                    LocalDateTime created = pendingCreatedAt(sub);
                    return created != null && created.isAfter(cutoff);
                })
                .max(Comparator.comparing(this::pendingCreatedAt));
    }

    private Optional<PaymentTransaction> resolvePendingTransaction(UserSubscription subscription) {
        if (subscription.getPaymentTransactionId() == null) {
            return Optional.empty();
        }
        return paymentTransactionRepository.findById(subscription.getPaymentTransactionId())
                .filter(tx -> tx.getStatus() == PaymentStatus.PENDING);
    }

    private LocalDateTime pendingCreatedAt(UserSubscription sub) {
        return sub.getCreatedAt() != null ? sub.getCreatedAt() : sub.getStartDate();
    }

    private PendingPaymentResponse toPendingResponse(UserSubscription sub, PaymentTransaction tx) {
        LocalDateTime created = pendingCreatedAt(sub);
        LocalDateTime expires = created != null
                ? created.plusMinutes(Math.max(1, pendingPaymentTtlMinutes))
                : null;
        String planName = planRepository.findById(tx.getPlanId())
                .map(SubscriptionPlan::getName)
                .orElse(null);
        return PendingPaymentResponse.builder()
                .orderCode(tx.getOrderCode())
                .planId(tx.getPlanId() != null ? tx.getPlanId().toString() : null)
                .planName(planName)
                .amount(tx.getAmount())
                .currency(tx.getCurrency())
                .paymentMethod(tx.getPaymentMethod())
                .createdAt(created != null ? created.format(DT_FORMAT) : null)
                .expiresAt(expires != null ? expires.format(DT_FORMAT) : null)
                .build();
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

        StatusTransition.assertAllowed(transaction.getStatus(), PaymentStatus.SUCCESS);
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
        StatusTransition.assertAllowed(subscription.getStatus(), SubscriptionStatus.ACTIVE);

        LocalDateTime now = LocalDateTime.now();
        SubscriptionPlan newPlan = subscription.getPlan();
        int durationMonths = resolveDurationMonths(subscription);
        int newRank = tierRank(newPlan);

        // Business rules against every live (not yet ended) ACTIVE subscription:
        //  - same tier   → renewal: merge in place immediately (its full remaining days carry over as-is)
        //  - lower tier  → downgrade: keep the better entitlement until it naturally expires, then schedule the new plan after
        //  - higher tier → upgrade: convert its remaining value into extra days on the new (better) plan and close it now
        List<UserSubscription> liveSubscriptions = subscriptionRepository
                .findAllByUserIdAndStatusOrderByCreatedAtDesc(transaction.getUserId(), SubscriptionStatus.ACTIVE)
                .stream()
                .filter(sub -> sub.getEndDate() != null && sub.getEndDate().isAfter(now))
                .toList();

        LocalDateTime chainStart = now;
        long renewalCarryDays = 0;
        long upgradeCreditDays = 0;
        for (UserSubscription live : liveSubscriptions) {
            int liveRank = tierRank(live.getPlan());
            if (liveRank == newRank) {
                // Same plan renewed: fold its unused days straight into the new period — must be
                // visible immediately, not scheduled, otherwise "effective subscription" still
                // resolves to this (now-superseded) row until it naturally expires.
                long remainingDays = ChronoUnit.DAYS.between(now, live.getEndDate());
                if (remainingDays > 0) {
                    renewalCarryDays += remainingDays;
                }
                StatusTransition.assertAllowed(live.getStatus(), SubscriptionStatus.CANCELLED);
                live.setStatus(SubscriptionStatus.CANCELLED);
                live.setAutoRenew(false);
                live.setEndDate(now);
                subscriptionRepository.save(live);
            } else if (liveRank > newRank) {
                if (live.getEndDate().isAfter(chainStart)) {
                    chainStart = live.getEndDate();
                }
            } else {
                upgradeCreditDays += remainingValueInDaysOf(live, subscription, transaction, now);
                StatusTransition.assertAllowed(live.getStatus(), SubscriptionStatus.CANCELLED);
                live.setStatus(SubscriptionStatus.CANCELLED);
                live.setAutoRenew(false);
                live.setEndDate(now);
                subscriptionRepository.save(live);
            }
        }
        long creditDays = renewalCarryDays + upgradeCreditDays;

        subscription.setStatus(SubscriptionStatus.ACTIVE);
        subscription.setStartDate(chainStart);
        subscription.setEndDate(chainStart.plusMonths(durationMonths).plusDays(creditDays));
        subscription.setAutoRenew(false);
        subscriptionRepository.save(subscription);

        boolean scheduled = chainStart.isAfter(now);
        String detail;
        if (scheduled) {
            detail = "Gói " + newPlan.getName() + " sẽ bắt đầu từ " + chainStart.toLocalDate()
                    + " (sau khi gói hiện tại kết thúc) và có hiệu lực đến "
                    + subscription.getEndDate().toLocalDate() + ".";
        } else if (renewalCarryDays > 0) {
            detail = "Gói " + newPlan.getName() + " đã được gia hạn — cộng nối tiếp " + renewalCarryDays
                    + " ngày còn lại của chu kỳ trước, hiệu lực đến " + subscription.getEndDate().toLocalDate() + ".";
        } else if (upgradeCreditDays > 0) {
            detail = "Gói " + newPlan.getName() + " đã được kích hoạt ngay. Thời gian còn lại của gói cũ được quy đổi thành "
                    + upgradeCreditDays + " ngày cộng thêm — hiệu lực đến " + subscription.getEndDate().toLocalDate() + ".";
        } else {
            detail = "Gói " + newPlan.getName() + " đã được kích hoạt, hiệu lực đến "
                    + subscription.getEndDate().toLocalDate() + ".";
        }

        log.info("Subscription activated for user {}: start={}, end={}, creditDays={}",
                transaction.getUserId(), subscription.getStartDate(), subscription.getEndDate(), creditDays);
        notificationService.create(transaction.getUserId(), NotificationType.SUBSCRIPTION,
                scheduled ? "Đã đặt lịch gói mới" : "Kích hoạt gói thành công",
                detail,
                "/tai-khoan?tab=billing");
    }

    private int tierRank(SubscriptionPlan plan) {
        if (plan == null) {
            return 0;
        }
        if (plan.getTier() != null) {
            return plan.getTier().rank();
        }
        String slug = plan.getSlug() == null ? "" : plan.getSlug().toLowerCase(Locale.ROOT);
        if (slug.startsWith("premium")) return 2;
        if (slug.startsWith("vip")) return 1;
        return 0;
    }

    /**
     * Converts what's left of an old (lower-tier) subscription into whole days on the new plan,
     * pro-rated by price-per-day of each purchase. Never negative; 0 when prices are missing.
     */
    private long remainingValueInDaysOf(
            UserSubscription old,
            UserSubscription newSub,
            PaymentTransaction newTx,
            LocalDateTime now) {
        int oldMonths = resolveDurationMonths(old);
        int newMonths = resolveDurationMonths(newSub);
        BigDecimal oldPrice = resolvePaidAmount(old);
        BigDecimal newPrice = newTx != null && newTx.getAmount() != null
                ? newTx.getAmount()
                : resolvePaidAmount(newSub);

        if (oldMonths <= 0 || newMonths <= 0
                || oldPrice == null || newPrice == null
                || oldPrice.signum() <= 0 || newPrice.signum() <= 0) {
            return 0;
        }
        LocalDateTime from = old.getStartDate() != null && old.getStartDate().isAfter(now)
                ? old.getStartDate()
                : now;
        long remainingDays = ChronoUnit.DAYS.between(from, old.getEndDate());
        if (remainingDays <= 0) {
            return 0;
        }
        BigDecimal oldPerDay = oldPrice
                .divide(BigDecimal.valueOf(oldMonths * 30L), 6, RoundingMode.HALF_UP);
        BigDecimal newPerDay = newPrice
                .divide(BigDecimal.valueOf(newMonths * 30L), 6, RoundingMode.HALF_UP);
        return oldPerDay.multiply(BigDecimal.valueOf(remainingDays))
                .divide(newPerDay, 0, RoundingMode.DOWN)
                .longValue();
    }

    private int resolveDurationMonths(UserSubscription sub) {
        if (sub.getDurationMonths() != null && sub.getDurationMonths() > 0) {
            return sub.getDurationMonths();
        }
        if (sub.getPriceId() != null) {
            return priceRepository.findById(sub.getPriceId())
                    .map(SubscriptionPlanPrice::getDurationMonths)
                    .orElse(1);
        }
        return 1;
    }

    private BigDecimal resolvePaidAmount(UserSubscription sub) {
        if (sub.getPaymentTransactionId() != null) {
            BigDecimal fromTx = paymentTransactionRepository.findById(sub.getPaymentTransactionId())
                    .map(PaymentTransaction::getAmount)
                    .orElse(null);
            if (fromTx != null) {
                return fromTx;
            }
        }
        if (sub.getPriceId() != null) {
            return priceRepository.findById(sub.getPriceId())
                    .map(SubscriptionPlanPrice::getPrice)
                    .orElse(null);
        }
        return null;
    }

    private void failPendingPayment(PaymentTransaction transaction) {
        StatusTransition.assertAllowed(transaction.getStatus(), PaymentStatus.FAILED);
        transaction.setStatus(PaymentStatus.FAILED);
        paymentTransactionRepository.save(transaction);

        subscriptionRepository
                .findFirstByPaymentTransactionId(transaction.getId())
                .filter(sub -> sub.getStatus() == SubscriptionStatus.PENDING)
                .ifPresent(sub -> {
                    StatusTransition.assertAllowed(sub.getStatus(), SubscriptionStatus.CANCELLED);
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
        var featureValues = com.movie.userservice.util.PlanFeatureMapper.toFeatureValues(plan);
        List<SubscriptionPlanPriceResponse> prices = (plan.getPrices() == null
                ? java.util.Set.<SubscriptionPlanPrice>of()
                : plan.getPrices()).stream()
                .filter(SubscriptionPlanPrice::isActive)
                .sorted(java.util.Comparator.comparing(SubscriptionPlanPrice::getDurationMonths,
                        java.util.Comparator.nullsLast(Integer::compareTo)))
                .map(this::toPriceResponse)
                .toList();

        return SubscriptionPlanResponse.builder()
                .id(plan.getId().toString())
                .name(plan.getName())
                .slug(plan.getSlug())
                .tier(plan.getTier())
                .description(plan.getDescription())
                .features(featureValues)
                .featureLabels(com.movie.userservice.util.PlanFeatureMapper.toFeatureLabels(featureValues))
                .prices(prices)
                .isPurchasable(plan.isPurchasable())
                .displayOrder(plan.getDisplayOrder())
                .build();
    }

    private SubscriptionPlanPriceResponse toPriceResponse(SubscriptionPlanPrice price) {
        Integer discountPercent = price.getDiscountPercent();
        if (discountPercent == null
                && price.getOriginalPrice() != null
                && price.getOriginalPrice().compareTo(BigDecimal.ZERO) > 0
                && price.getPrice().compareTo(price.getOriginalPrice()) < 0) {
            discountPercent = price.getOriginalPrice().subtract(price.getPrice())
                    .multiply(BigDecimal.valueOf(100))
                    .divide(price.getOriginalPrice(), 0, RoundingMode.HALF_UP)
                    .intValue();
        }
        return SubscriptionPlanPriceResponse.builder()
                .id(price.getId().toString())
                .durationMonths(price.getDurationMonths())
                .price(price.getPrice())
                .originalPrice(price.getOriginalPrice())
                .currency(price.getCurrency())
                .discountPercent(discountPercent)
                .isActive(price.isActive())
                .build();
    }

    @Override
    @Transactional
    public UserSubscriptionResponse setAutoRenew(UUID userId, boolean enabled) {
        UserSubscription sub = subscriptionRepository
                .findEffectiveSubscription(userId, LocalDateTime.now())
                .orElseThrow(() -> new AppException(ErrorCode.SUBSCRIPTION_NOT_FOUND));
        sub.setAutoRenew(enabled);
        subscriptionRepository.save(sub);
        log.info("User {} set auto-renew={} for subscription {}", userId, enabled, sub.getId());
        // No stored payment mandate exists, so "auto-renew" only controls renewal reminders — never phrase it as automatic charging.
        notificationService.create(userId, NotificationType.SUBSCRIPTION,
                enabled ? "Đã bật nhắc gia hạn" : "Đã tắt nhắc gia hạn",
                enabled
                        ? "Bạn sẽ được nhắc gia hạn trước khi gói " + sub.getPlan().getName()
                                + " hết hạn vào " + sub.getEndDate().toLocalDate()
                                + ". Hệ thống không tự trừ tiền."
                        : "Gói " + sub.getPlan().getName() + " sẽ không được nhắc gia hạn. Bạn vẫn dùng được đến "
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
                .tier(sub.getPlan().getTier() != null ? sub.getPlan().getTier().name() : null)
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

    private void expireAbandonedPendingSubscription(UserSubscription subscription) {
        StatusTransition.assertAllowed(subscription.getStatus(), SubscriptionStatus.CANCELLED);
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
