package com.movie.userservice.service;

import com.movie.userservice.service.impl.StripeWebhookServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class StripeWebhookServiceTest {

    @Mock
    private SubscriptionService subscriptionService;

    @Test
    void invalidSignatureFailsClosedBeforeFulfillment() {
        StripeWebhookService service = new StripeWebhookServiceImpl(subscriptionService);
        ReflectionTestUtils.setField(service, "secretKey", "sk_test_placeholder");
        ReflectionTestUtils.setField(service, "webhookSecret", "whsec_test_placeholder");

        assertThrows(IllegalArgumentException.class, () -> service.process("{}", "invalid"));

        verifyNoInteractions(subscriptionService);
    }
}
