package com.movie.userservice.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

public record CommentResponse(
        UUID id,
        @JsonProperty("movie_id") UUID movieId,
        @JsonProperty("movie_slug") String movieSlug,
        @JsonProperty("account_id") UUID accountId,
        @JsonProperty("author_name") String authorName,
        String content,
        @JsonProperty("parent_id") UUID parentId,
        boolean hidden,
        @JsonProperty("created_at") LocalDateTime createdAt,
        @JsonProperty("updated_at") LocalDateTime updatedAt,
        boolean own,
        int upvotes,
        int downvotes,
        List<CommentResponse> replies
) {
}
