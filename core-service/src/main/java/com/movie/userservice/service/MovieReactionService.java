package com.movie.userservice.service;

import com.movie.userservice.dto.response.MovieReactionSummaryResponse;
import com.movie.userservice.enums.ReactionType;

public interface MovieReactionService {

    MovieReactionSummaryResponse react(String movieSlug, ReactionType type);

    MovieReactionSummaryResponse remove(String movieSlug);

    MovieReactionSummaryResponse get(String movieSlug);
}
