package com.movie.userservice.service;

import com.movie.userservice.entity.Movie;
import com.movie.userservice.entity.SubscriptionPlan;
import com.movie.userservice.entity.UserSubscription;
import com.movie.userservice.enums.PlanTier;
import com.movie.userservice.enums.PremiumType;
import com.movie.userservice.repository.MovieRepository;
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

    @Mock
    private MovieRepository movieRepository;

    private ContentAccessServiceImpl service;
    private UUID userId;

    @BeforeEach
    void setUp() {
        service = new ContentAccessServiceImpl(subscriptionRepository, movieRepository);
        ReflectionTestUtils.setField(service, "defaultFreeEpisodeLimit", 2);
        userId = UUID.randomUUID();
    }

    @Test
    void vipSubscriptionDoesNotUnlockPremiumContent() {
        Movie movie = premiumMovie();
        when(movieRepository.hasAllowedPlans(movie.getId())).thenReturn(false);
        when(subscriptionRepository.findEffectiveSubscription(eq(userId), any()))
                .thenReturn(Optional.of(subscription("vip-1-month", PlanTier.VIP)));

        assertFalse(service.canAccessEpisode(userId, movie, 0));
    }

    @Test
    void premiumSubscriptionUnlocksPremiumContent() {
        Movie movie = premiumMovie();
        when(movieRepository.hasAllowedPlans(movie.getId())).thenReturn(false);
        when(subscriptionRepository.findEffectiveSubscription(eq(userId), any()))
                .thenReturn(Optional.of(subscription("premium-1-month", PlanTier.PREMIUM)));

        assertTrue(service.canAccessEpisode(userId, movie, 0));
    }

    @Test
    void planLinksRestrictVipFromPremiumOnlyMovie() {
        Movie movie = premiumMovie();
        UUID vipPlanId = UUID.randomUUID();
        when(movieRepository.hasAllowedPlans(movie.getId())).thenReturn(true);
        when(movieRepository.isAllowedForPlan(eq(movie.getId()), eq(vipPlanId))).thenReturn(false);
        when(subscriptionRepository.findEffectiveSubscription(eq(userId), any()))
                .thenReturn(Optional.of(subscriptionWithPlanId("vip-1-month", PlanTier.VIP, vipPlanId)));

        assertFalse(service.canAccessEpisode(userId, movie, 0));
    }

    @Test
    void freemiumLimitAppliesToLogicalZeroBasedEpisodeIndex() {
        Movie movie = Movie.builder()
                .id(UUID.randomUUID())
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
        return Movie.builder().id(UUID.randomUUID()).premiumType(PremiumType.PREMIUM).build();
    }

    private UserSubscription subscription(String slug, PlanTier tier) {
        return UserSubscription.builder()
                .plan(SubscriptionPlan.builder().slug(slug).tier(tier).build())
                .build();
    }

    private UserSubscription subscriptionWithPlanId(String slug, PlanTier tier, UUID planId) {
        return UserSubscription.builder()
                .plan(SubscriptionPlan.builder().id(planId).slug(slug).tier(tier).build())
                .build();
    }
}
