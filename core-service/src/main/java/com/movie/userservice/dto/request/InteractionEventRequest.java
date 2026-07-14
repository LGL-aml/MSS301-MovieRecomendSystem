package com.movie.userservice.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record InteractionEventRequest(
        @NotBlank
        @Pattern(regexp = "view_detail|search_click|play", message = "Unsupported interaction event")
        String eventType,
        @Size(max = 255) String sessionId
) {
}
