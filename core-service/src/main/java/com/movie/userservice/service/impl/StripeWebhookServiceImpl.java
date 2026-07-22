package com.movie.userservice.service.impl;

import com.movie.userservice.exception.AppException;
import com.movie.userservice.exception.ErrorCode;
import com.movie.userservice.service.StripeWebhookService;
import com.movie.userservice.service.SubscriptionService;
import com.stripe.Stripe;
import com.stripe.model.Event;
import com.stripe.model.StripeObject;
import com.stripe.model.checkout.Session;
import com.stripe.net.Webhook;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.Set;

@Service
@RequiredArgsConstructor
@Slf4j
public class StripeWebhookServiceImpl implements StripeWebhookService {

    private static final Set<String> FULFILLMENT_EVENTS = Set.of(
            "checkout.session.completed",
            "checkout.session.async_payment_succeeded");

    private final SubscriptionService subscriptionService;

    @Value("${app.payment.stripe.secret-key:}")
    private String secretKey;

    @Value("${app.payment.stripe.webhook-secret:}")
    private String webhookSecret;

    @Override
    public void process(String payload, String signature) {
        if (webhookSecret == null || webhookSecret.isBlank()) {
            throw new AppException(ErrorCode.PAYMENT_FAILED, "Stripe webhook chưa được cấu hình");
        }
        if (signature == null || signature.isBlank()) {
            throw new IllegalArgumentException("Missing Stripe-Signature header");
        }

        final Event event;
        try {
            event = Webhook.constructEvent(payload, signature, webhookSecret);
        } catch (Exception exception) {
            log.warn("Rejected Stripe webhook with invalid signature");
            throw new IllegalArgumentException("Invalid Stripe webhook signature");
        }

        if (!FULFILLMENT_EVENTS.contains(event.getType())) {
            return;
        }

        Stripe.apiKey = secretKey;
        StripeObject stripeObject = event.getDataObjectDeserializer().getObject()
                .orElseThrow(() -> new IllegalArgumentException("Unsupported Stripe event payload version"));
        if (!(stripeObject instanceof Session session)) {
            throw new IllegalArgumentException("Stripe event does not contain a Checkout Session");
        }

        subscriptionService.handleVerifiedStripeCheckout(
                session.getId(),
                session.getClientReferenceId(),
                session.getPaymentStatus(),
                session.getAmountTotal(),
                session.getCurrency(),
                session.getPaymentIntent());
    }
}
