package com.movie.userservice.dto.request;

import jakarta.validation.constraints.Size;

public record CommentReportRequest(
        @Size(max = 500) String reason
) {
}
