package com.movie.userservice.dto.request;

import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SubscribeRequest {

    @NotNull(message = "Plan ID is required")
    private UUID planId;

    /** Payment method identifier, e.g. "VNPAY", "MOMO", "STRIPE", "MOCK" */
    @Builder.Default
    private String paymentMethod = "MOCK";
}
