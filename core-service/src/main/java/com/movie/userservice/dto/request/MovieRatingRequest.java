package com.movie.userservice.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

public record MovieRatingRequest(@Min(1) @Max(5) int score) {
}
