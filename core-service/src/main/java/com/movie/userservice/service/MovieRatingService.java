package com.movie.userservice.service;

import com.movie.userservice.dto.response.MovieRatingSummaryResponse;

public interface MovieRatingService {

    MovieRatingSummaryResponse rate(String movieSlug, int score);

    MovieRatingSummaryResponse delete(String movieSlug);

    MovieRatingSummaryResponse get(String movieSlug);
}
