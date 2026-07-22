package com.movie.userservice.dto.response;

import java.util.List;

public record CloudinarySignatureResponse(
        String cloudName,
        String apiKey,
        long timestamp,
        String signature,
        String folder,
        String resourceType,
        String deliveryType,
        String uploadUrl,
        String eagerTransformation,
        boolean eagerAsync,
        String purpose,
        long maxBytes,
        Long maxDurationSeconds,
        List<String> allowedFormats
) {
}
