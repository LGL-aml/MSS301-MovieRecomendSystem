package com.movie.userservice.service.impl;

import com.movie.userservice.entity.Movie;
import com.movie.userservice.entity.SubscriptionPlan;
import com.movie.userservice.enums.PlanTier;
import com.movie.userservice.enums.PremiumType;
import com.movie.userservice.exception.AppException;
import com.movie.userservice.exception.ErrorCode;
import com.movie.userservice.repository.SubscriptionPlanRepository;
import com.movie.userservice.service.MoviePlanLinkService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class MoviePlanLinkServiceImpl implements MoviePlanLinkService {

    private final SubscriptionPlanRepository planRepository;

    @Override
    @Transactional
    public void syncFromPremiumType(Movie movie, PremiumType premiumType) {
        if (movie.getAllowedPlans() == null) {
            movie.setAllowedPlans(new LinkedHashSet<>());
        }
        Set<SubscriptionPlan> allowed = new LinkedHashSet<>();
        PremiumType effective = premiumType != null ? premiumType : PremiumType.VIP;
        switch (effective) {
            case FREE -> {
                // no paid plans required
            }
            case VIP, FREEMIUM -> {
                allowed.addAll(planRepository.findAllByTierAndIsActiveTrue(PlanTier.VIP));
                allowed.addAll(planRepository.findAllByTierAndIsActiveTrue(PlanTier.PREMIUM));
            }
            case PREMIUM -> allowed.addAll(planRepository.findAllByTierAndIsActiveTrue(PlanTier.PREMIUM));
        }
        movie.getAllowedPlans().clear();
        movie.getAllowedPlans().addAll(allowed);
    }

    @Override
    @Transactional
    public void setAllowedPlans(Movie movie, Collection<UUID> planIds) {
        if (movie.getAllowedPlans() == null) {
            movie.setAllowedPlans(new LinkedHashSet<>());
        }
        movie.getAllowedPlans().clear();
        if (planIds == null || planIds.isEmpty()) {
            return;
        }
        List<SubscriptionPlan> plans = planRepository.findAllById(planIds);
        if (plans.size() != planIds.stream().distinct().count()) {
            throw new AppException(ErrorCode.PLAN_NOT_FOUND);
        }
        movie.getAllowedPlans().addAll(plans);
    }
}
