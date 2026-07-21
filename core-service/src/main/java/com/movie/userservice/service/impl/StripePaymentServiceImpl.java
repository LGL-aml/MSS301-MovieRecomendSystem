package com.movie.userservice.service.impl;

import com.movie.userservice.dto.response.PaymentInitResponse;
import com.movie.userservice.entity.PaymentTransaction;
import com.movie.userservice.exception.AppException;
import com.movie.userservice.exception.ErrorCode;
import com.movie.userservice.repository.SubscriptionPlanRepository;
import com.movie.userservice.service.PaymentService;
import com.stripe.Stripe;
import com.stripe.model.checkout.Session;
import com.stripe.param.checkout.SessionCreateParams;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.Map;

@Service
@Slf4j
@RequiredArgsConstructor
public class StripePaymentServiceImpl implements PaymentService {

    private final SubscriptionPlanRepository planRepository;

    @Value("${app.payment.stripe.secret-key}")
    private String secretKey;

    @Value("${app.payment.stripe.return-url}")
    private String returnUrl;

    @Override
    public PaymentInitResponse createPayment(PaymentTransaction transaction) {
        log.info("[STRIPE] Creating checkout session for order: {}, amount: {} {}",
                transaction.getOrderCode(), transaction.getAmount(), transaction.getCurrency());

        if (secretKey == null || secretKey.isBlank()) {
            throw new AppException(ErrorCode.PAYMENT_FAILED,
                    "Cổng thanh toán hiện chưa sẵn sàng");
        }

        // Set Stripe API Key
        Stripe.apiKey = secretKey;

        try {
            // Determine price in smallest currency unit (cents/zero-decimal format)
            BigDecimal rawAmount = transaction.getAmount();
            long amountInSmallestUnit;
            if ("VND".equalsIgnoreCase(transaction.getCurrency()) || "JPY".equalsIgnoreCase(transaction.getCurrency())) {
                amountInSmallestUnit = rawAmount.longValue();
            } else {
                amountInSmallestUnit = rawAmount.multiply(new BigDecimal("100")).longValue();
            }

            // Success and Cancel URLs
            // Pass orderCode and status, and Stripe checkout session_id placeholder
            String successUrl = returnUrl + "?orderCode=" + transaction.getOrderCode() 
                    + "&status=SUCCESS&session_id={CHECKOUT_SESSION_ID}";
            String cancelUrl = returnUrl + "?orderCode=" + transaction.getOrderCode() 
                    + "&status=FAILED&session_id={CHECKOUT_SESSION_ID}";

            String planName = planRepository.findById(transaction.getPlanId())
                    .map(p -> p.getName())
                    .orElse("Gói thuê bao LauPhim");

            SessionCreateParams params = SessionCreateParams.builder()
                    .setMode(SessionCreateParams.Mode.PAYMENT)
                    .setSuccessUrl(successUrl)
                    .setCancelUrl(cancelUrl)
                    .setClientReferenceId(transaction.getOrderCode())
                    .putMetadata("orderCode", transaction.getOrderCode())
                    .putMetadata("planId", transaction.getPlanId().toString())
                    .addLineItem(
                            SessionCreateParams.LineItem.builder()
                                    .setQuantity(1L)
                                    .setPriceData(
                                            SessionCreateParams.LineItem.PriceData.builder()
                                                    .setCurrency(transaction.getCurrency().toLowerCase())
                                                    .setUnitAmount(amountInSmallestUnit)
                                                    .setProductData(
                                                            SessionCreateParams.LineItem.PriceData.ProductData.builder()
                                                                    .setName(planName)
                                                                    .setDescription("Thanh toán kích hoạt gói LauPhim · " + transaction.getOrderCode())
                                                                    .build()
                                                    )
                                                    .build()
                                    )
                                    .build()
                    )
                    .build();

            Session session = Session.create(params);
            log.info("[STRIPE] Checkout session created: {}", session.getId());

            return PaymentInitResponse.builder()
                    .orderCode(transaction.getOrderCode())
                    .paymentUrl(session.getUrl())
                    .paymentMethod(getPaymentMethod())
                    .message("Payment checkout initialized successfully")
                    .build();

        } catch (AppException e) {
            throw e;
        } catch (Exception e) {
            log.error("[STRIPE] Failed to create checkout session for order: {}", transaction.getOrderCode(), e);
            throw new AppException(ErrorCode.PAYMENT_FAILED,
                    "Không khởi tạo được thanh toán. Vui lòng thử lại sau");
        }
    }

    @Override
    public boolean verifyCallback(Map<String, String> params, PaymentTransaction transaction) {
        String sessionId = params.get("session_id");
        if (sessionId == null || sessionId.isEmpty()) {
            log.warn("[STRIPE] Missing session_id parameter for callback verification");
            return false;
        }

        // Set Stripe API Key
        Stripe.apiKey = secretKey;

        try {
            Session session = Session.retrieve(sessionId);
            String paymentStatus = session.getPaymentStatus();
            log.info("[STRIPE] Session {} payment status: {}", sessionId, paymentStatus);

            return "paid".equalsIgnoreCase(paymentStatus)
                    && transaction.getOrderCode().equals(session.getClientReferenceId())
                    && expectedAmount(transaction) == session.getAmountTotal()
                    && transaction.getCurrency().equalsIgnoreCase(session.getCurrency());
        } catch (Exception e) {
            log.error("[STRIPE] Failed to retrieve/verify session: {}", sessionId, e);
            return false;
        }
    }

    @Override
    public String getPaymentMethod() {
        return "STRIPE";
    }

    private long expectedAmount(PaymentTransaction transaction) {
        if ("VND".equalsIgnoreCase(transaction.getCurrency())
                || "JPY".equalsIgnoreCase(transaction.getCurrency())) {
            return transaction.getAmount().longValueExact();
        }
        return transaction.getAmount().movePointRight(2).longValueExact();
    }
}
