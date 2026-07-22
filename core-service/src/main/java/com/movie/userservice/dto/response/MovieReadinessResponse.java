package com.movie.userservice.dto.response;

import java.util.List;

public record MovieReadinessResponse(
        String movieId,
        boolean ready,
        int passedChecks,
        int totalChecks,
        long activeEpisodeCount,
        long playableEpisodeCount,
        List<String> blockingIssues,
        List<String> warnings
) {
}
