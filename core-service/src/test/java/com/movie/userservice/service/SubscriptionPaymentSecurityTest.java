package com.movie.userservice.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.movie.userservice.dto.request.SubscribeRequest;
import com.movie.userservice.dto.response.PaymentInitResponse;
import com.movie.userservice.entity.PaymentTransaction;
import com.movie.userservice.entity.SubscriptionPlan;
import com.movie.userservice.entity.SubscriptionPlanPrice;
import com.movie.userservice.entity.UserSubscription;
import com.movie.userservice.exception.AppException;
import com.movie.userservice.enums.PaymentStatus;
import com.movie.userservice.enums.SubscriptionStatus;
import com.movie.userservice.repository.PaymentTransactionRepository;
import com.movie.userservice.repository.SubscriptionPlanPriceRepository;
import com.movie.userservice.repository.SubscriptionPlanRepository;
import com.movie.userservice.repository.UserProfileRepository;
import com.movie.userservice.repository.UserSubscriptionRepository;
import com.movie.userservice.service.impl.SubscriptionServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SubscriptionPaymentSecurityTest {

    @Mock
    private SubscriptionPlanRepository planRepository;
    @Mock
    private SubscriptionPlanPriceRepository priceRepository;
    @Mock
    private UserProfileRepository userProfileRepository;
    @Mock
    private UserSubscriptionRepository subscriptionRepository;
    @Mock
    private PaymentTransactionRepository paymentTransactionRepository;
    @Mock
    private NotificationService notificationService;
    @Mock
    private AuditService auditService;
    @Mock
    private PaymentService stripePaymentService;
    @Mock
    private PaymentService mockPaymentService;

    private SubscriptionServiceImpl service;
    private UUID userId;
    private UUID planId;
    private UUID priceId;

    @BeforeEach
    void setUp() {
        service = new SubscriptionServiceImpl(
                planRepository,
                priceRepository,
                userProfileRepository,
                subscriptionRepository,
                paymentTransactionRepository,
                List.of(stripePaymentService, mockPaymentService),
                new ObjectMapper(),
                notificationService,
                auditService);
        ReflectionTestUtils.setField(service, "configuredPaymentProvider", "STRIPE");
        ReflectionTestUtils.setField(service, "mockPaymentEnabled", false);
        ReflectionTestUtils.setField(service, "pendingPaymentTtlMinutes", 30L);

        userId = UUID.randomUUID();
        planId = UUID.randomUUID();
        priceId = UUID.randomUUID();
    }

    private SubscriptionPlanPrice activePrice() {
        SubscriptionPlan plan = SubscriptionPlan.builder()
                .id(planId)
                .name("Premium")
                .slug("premium")
                .isActive(true)
                .isPurchasable(true)
                .build();
        return SubscriptionPlanPrice.builder()
                .id(priceId)
                .plan(plan)
                .durationMonths(1)
                .price(BigDecimal.valueOf(79000))
                .currency("VND")
                .isActive(true)
                .build();
    }

    @Test
    void subscribeUsesServerConfiguredProvider() {
        when(subscriptionRepository.lockAllByUserId(userId)).thenReturn(List.of());
        when(priceRepository.findWithPlanById(priceId)).thenReturn(Optional.of(activePrice()));
        when(stripePaymentService.getPaymentMethod()).thenReturn("STRIPE");
        when(stripePaymentService.createPayment(any())).thenReturn(
                PaymentInitResponse.builder()
                        .orderCode("order")
                        .paymentUrl("https://checkout.example.test")
                        .paymentMethod("STRIPE")
                        .build());

        service.subscribe(userId, SubscribeRequest.builder().priceId(priceId).build());

        ArgumentCaptor<PaymentTransaction> transaction =
                ArgumentCaptor.forClass(PaymentTransaction.class);
        verify(paymentTransactionRepository).save(transaction.capture());
        assertEquals("STRIPE", transaction.getValue().getPaymentMethod());
        assertEquals(priceId, transaction.getValue().getPriceId());
        assertEquals(planId, transaction.getValue().getPlanId());
        verify(stripePaymentService).createPayment(transaction.getValue());
        verify(mockPaymentService, never()).createPayment(any());
    }

    @Test
    void mockProviderFailsClosedWhenDisabled() {
        ReflectionTestUtils.setField(service, "configuredPaymentProvider", "MOCK");
        when(subscriptionRepository.lockAllByUserId(userId)).thenReturn(List.of());
        when(priceRepository.findWithPlanById(priceId)).thenReturn(Optional.of(activePrice()));

        assertThrows(
                AppException.class,
                () -> service.subscribe(
                        userId,
                        SubscribeRequest.builder().priceId(priceId).build()));

        verify(stripePaymentService, never()).createPayment(any());
        verify(mockPaymentService, never()).createPayment(any());
    }

    @Test
    void verifiedStripeCheckoutMustMatchOrderAmountAndCurrency() {
        UUID transactionId = UUID.randomUUID();
        PaymentTransaction transaction = PaymentTransaction.builder()
                .id(transactionId)
                .userId(userId)
                .planId(planId)
                .priceId(priceId)
                .orderCode("SUB-secure-order")
                .amount(BigDecimal.valueOf(79000))
                .currency("VND")
                .paymentMethod("STRIPE")
                .status(PaymentStatus.PENDING)
                .build();
        SubscriptionPlan plan = SubscriptionPlan.builder()
                .id(planId)
                .name("Premium")
                .slug("premium")
                .isActive(true)
                .build();
        UserSubscription pending = UserSubscription.builder()
                .id(UUID.randomUUID())
                .userId(userId)
                .plan(plan)
                .priceId(priceId)
                .durationMonths(1)
                .paymentTransactionId(transactionId)
                .status(SubscriptionStatus.PENDING)
                .build();
        when(paymentTransactionRepository.findByOrderCodeForUpdate("SUB-secure-order"))
                .thenReturn(Optional.of(transaction));
        when(subscriptionRepository.findFirstByPaymentTransactionId(transactionId))
                .thenReturn(Optional.of(pending));

        service.handleVerifiedStripeCheckout(
                "cs_test_secure",
                "SUB-secure-order",
                "paid",
                79000L,
                "vnd",
                "pi_test_secure");

        assertEquals(PaymentStatus.SUCCESS, transaction.getStatus());
        assertEquals("pi_test_secure", transaction.getGatewayTransactionId());
        assertEquals(SubscriptionStatus.ACTIVE, pending.getStatus());
        assertEquals(false, pending.isAutoRenew());
        verify(paymentTransactionRepository).save(transaction);
        verify(subscriptionRepository).save(pending);
    }

    @Test
    void mismatchedStripeAmountFailsClosed() {
        PaymentTransaction transaction = PaymentTransaction.builder()
                .id(UUID.randomUUID())
                .userId(userId)
                .planId(planId)
                .priceId(priceId)
                .orderCode("SUB-mismatch")
                .amount(BigDecimal.valueOf(79000))
                .currency("VND")
                .paymentMethod("STRIPE")
                .status(PaymentStatus.PENDING)
                .build();
        when(paymentTransactionRepository.findByOrderCodeForUpdate("SUB-mismatch"))
                .thenReturn(Optional.of(transaction));

        assertThrows(AppException.class, () -> service.handleVerifiedStripeCheckout(
                "cs_test_wrong",
                "SUB-mismatch",
                "paid",
                1000L,
                "vnd",
                "pi_test_wrong"));

        verify(paymentTransactionRepository, never()).save(transaction);
    }

    @Test
    void cancelSetsAutoRenewFalseAndKeepsActiveUntilEndDate() {
        SubscriptionPlan plan = SubscriptionPlan.builder()
                .id(planId)
                .name("Premium")
                .slug("premium")
                .build();
        UserSubscription activeSub = UserSubscription.builder()
                .id(UUID.randomUUID())
                .userId(userId)
                .plan(plan)
                .status(SubscriptionStatus.ACTIVE)
                .startDate(java.time.LocalDateTime.now().minusDays(5))
                .endDate(java.time.LocalDateTime.now().plusDays(25))
                .autoRenew(true)
                .build();

        when(subscriptionRepository.findEffectiveSubscription(any(), any()))
                .thenReturn(Optional.of(activeSub));

        var response = service.cancel(userId);

        assertEquals(false, activeSub.isAutoRenew());
        assertEquals(SubscriptionStatus.ACTIVE, activeSub.getStatus());
        assertEquals(false, response.isAutoRenew());
        assertEquals(true, response.isActive());
        verify(subscriptionRepository).save(activeSub);
    }

    @Test
    void setAutoRenewCanBeToggledToTrueOrFalse() {
        SubscriptionPlan plan = SubscriptionPlan.builder()
                .id(planId)
                .name("Premium")
                .slug("premium")
                .build();
        UserSubscription activeSub = UserSubscription.builder()
                .id(UUID.randomUUID())
                .userId(userId)
                .plan(plan)
                .status(SubscriptionStatus.ACTIVE)
                .startDate(java.time.LocalDateTime.now().minusDays(5))
                .endDate(java.time.LocalDateTime.now().plusDays(25))
                .autoRenew(false)
                .build();

        when(subscriptionRepository.findEffectiveSubscription(any(), any()))
                .thenReturn(Optional.of(activeSub));

        var response = service.setAutoRenew(userId, true);

        assertEquals(true, activeSub.isAutoRenew());
        assertEquals(true, response.isAutoRenew());
        verify(subscriptionRepository).save(activeSub);
    }
}
