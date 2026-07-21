package com.movie.userservice.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.LocalDateTime;
import java.util.UUID;

public record CommentReportResponse(
        UUID id,
        @JsonProperty("comment_id") UUID commentId,
        @JsonProperty("comment_content") String commentContent,
        @JsonProperty("comment_hidden") boolean commentHidden,
        @JsonProperty("movie_id") UUID movieId,
        @JsonProperty("reporter_account_id") UUID reporterAccountId,
        @JsonProperty("reporter_name") String reporterName,
        String reason,
        String status,
        @JsonProperty("created_at") LocalDateTime createdAt
) {
}
