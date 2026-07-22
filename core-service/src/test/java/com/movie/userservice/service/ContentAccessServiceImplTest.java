package com.movie.userservice.service;

import com.movie.userservice.entity.Movie;
import com.movie.userservice.entity.SubscriptionPlan;
import com.movie.userservice.entity.UserSubscription;
import com.movie.userservice.enums.PremiumType;
import com.movie.userservice.repository.UserSubscriptionRepository;
import com.movie.userservice.service.impl.ContentAccessServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ContentAccessServiceImplTest {

    @Mock
    private UserSubscriptionRepository subscriptionRepository;

    private ContentAccessServiceImpl service;
    private UUID userId;

    @BeforeEach
    void setUp() {
        service = new ContentAccessServiceImpl(subscriptionRepository);
        ReflectionTestUtils.setField(service, "defaultFreeEpisodeLimit", 2);
        userId = UUID.randomUUID();
    }

    @Test
    void vipSubscriptionDoesNotUnlockPremiumContent() {
        when(subscriptionRepository.findEffectiveSubscription(eq(userId), any()))
                .thenReturn(Optional.of(subscription("vip-1-month")));

        assertFalse(service.canAccessEpisode(userId, premiumMovie(), 0));
    }

    @Test
    void premiumSubscriptionUnlocksPremiumContent() {
        when(subscriptionRepository.findEffectiveSubscription(eq(userId), any()))
                .thenReturn(Optional.of(subscription("premium-1-month")));

        assertTrue(service.canAccessEpisode(userId, premiumMovie(), 0));
    }

    @Test
    void freemiumLimitAppliesToLogicalZeroBasedEpisodeIndex() {
        Movie movie = Movie.builder()
                .premiumType(PremiumType.FREEMIUM)
                .freeEpisodeLimit(2)
                .build();

        assertTrue(service.canAccessEpisode(null, movie, 0));
        assertTrue(service.canAccessEpisode(null, movie, 1));
        assertFalse(service.canAccessEpisode(null, movie, 2));
    }

    @Test
    void repositoryEffectiveWindowControlsActiveEntitlement() {
        when(subscriptionRepository.existsEffectiveSubscription(eq(userId), any())).thenReturn(false);

        assertFalse(service.hasActiveSubscription(userId));
    }

    private Movie premiumMovie() {
        return Movie.builder().premiumType(PremiumType.PREMIUM).build();
    }

    private UserSubscription subscription(String slug) {
        return UserSubscription.builder()
                .plan(SubscriptionPlan.builder().slug(slug).build())
                .build();
    }
}
