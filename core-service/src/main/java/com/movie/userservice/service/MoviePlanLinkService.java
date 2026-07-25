package com.movie.userservice.service;

import com.movie.userservice.entity.Movie;
import com.movie.userservice.enums.PremiumType;

import java.util.Collection;
import java.util.UUID;


public interface MoviePlanLinkService {


    void syncFromPremiumType(Movie movie, PremiumType premiumType);

    void setAllowedPlans(Movie movie, Collection<UUID> planIds);
}
