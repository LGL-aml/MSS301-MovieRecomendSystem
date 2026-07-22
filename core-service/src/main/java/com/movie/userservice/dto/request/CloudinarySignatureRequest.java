package com.movie.userservice.dto.request;

public record CloudinarySignatureRequest(
        String purpose,
        String resourceType,
        Integer maxHeight
) {
}
