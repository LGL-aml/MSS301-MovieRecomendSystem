package com.movie.userservice.service.impl;

import com.movie.userservice.dto.response.PaymentInitResponse;
import com.movie.userservice.entity.PaymentTransaction;
import com.movie.userservice.service.PaymentService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Map;

/**
 * Mock payment service for development and testing.
 * Simulates instant successful payment without contacting any gateway.
 * Replace with real implementation (VNPay, MoMo, Stripe) in production.
 */
@Service
@Slf4j
public class MockPaymentServiceImpl implements PaymentService {

    @Override
    public PaymentInitResponse createPayment(PaymentTransaction transaction) {
        log.info("[MOCK PAYMENT] Creating payment for order: {}, amount: {} {}",
                transaction.getOrderCode(), transaction.getAmount(), transaction.getCurrency());

        // In real implementation, this would redirect to payment gateway
        // For mock, we return a fake URL that simulates instant success
        return PaymentInitResponse.builder()
                .orderCode(transaction.getOrderCode())
                .paymentUrl("/api/subscriptions/payment-callback?orderCode="
                        + transaction.getOrderCode() + "&status=SUCCESS&mock=true")
                .paymentMethod(getPaymentMethod())
                .message("Mock payment created. Use the payment URL to simulate callback.")
                .build();
    }

    @Override
    public boolean verifyCallback(Map<String, String> params, PaymentTransaction transaction) {
        // Mock always returns true for testing
        log.info("[MOCK PAYMENT] Verifying callback: {}", params);
        return "SUCCESS".equalsIgnoreCase(params.getOrDefault("status", ""));
    }

    @Override
    public String getPaymentMethod() {
        return "MOCK";
    }
}
