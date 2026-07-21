package com.movie.userservice.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.movie.userservice.dto.request.SubscribeRequest;
import com.movie.userservice.dto.response.PaymentInitResponse;
import com.movie.userservice.entity.PaymentTransaction;
import com.movie.userservice.entity.SubscriptionPlan;
import com.movie.userservice.exception.AppException;
import com.movie.userservice.repository.PaymentTransactionRepository;
import com.movie.userservice.repository.SubscriptionPlanRepository;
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

    @BeforeEach
    void setUp() {
        service = new SubscriptionServiceImpl(
                planRepository,
                subscriptionRepository,
                paymentTransactionRepository,
                List.of(stripePaymentService, mockPaymentService),
                new ObjectMapper(),
                notificationService,
                auditService);
        ReflectionTestUtils.setField(service, "configuredPaymentProvider", "STRIPE");
        ReflectionTestUtils.setField(service, "mockPaymentEnabled", false);

        userId = UUID.randomUUID();
        planId = UUID.randomUUID();
        SubscriptionPlan plan = SubscriptionPlan.builder()
                .id(planId)
                .name("Gói 1 Tháng")
                .slug("1-month")
                .durationMonths(1)
                .price(BigDecimal.valueOf(79000))
                .currency("VND")
                .isActive(true)
                .build();
        when(subscriptionRepository.existsByUserIdAndStatus(any(), any())).thenReturn(false);
        when(planRepository.findById(planId)).thenReturn(Optional.of(plan));
    }

    @Test
    void subscribeUsesServerConfiguredProvider() {
        when(stripePaymentService.getPaymentMethod()).thenReturn("STRIPE");
        when(stripePaymentService.createPayment(any())).thenReturn(
                PaymentInitResponse.builder()
                        .orderCode("order")
                        .paymentUrl("https://checkout.example.test")
                        .paymentMethod("STRIPE")
                        .build());

        service.subscribe(userId, SubscribeRequest.builder().planId(planId).build());

        ArgumentCaptor<PaymentTransaction> transaction =
                ArgumentCaptor.forClass(PaymentTransaction.class);
        verify(paymentTransactionRepository).save(transaction.capture());
        assertEquals("STRIPE", transaction.getValue().getPaymentMethod());
        verify(stripePaymentService).createPayment(transaction.getValue());
        verify(mockPaymentService, never()).createPayment(any());
    }

    @Test
    void mockProviderFailsClosedWhenDisabled() {
        ReflectionTestUtils.setField(service, "configuredPaymentProvider", "MOCK");

        assertThrows(
                AppException.class,
                () -> service.subscribe(
                        userId,
                        SubscribeRequest.builder().planId(planId).build()));

        verify(stripePaymentService, never()).createPayment(any());
        verify(mockPaymentService, never()).createPayment(any());
    }
}
