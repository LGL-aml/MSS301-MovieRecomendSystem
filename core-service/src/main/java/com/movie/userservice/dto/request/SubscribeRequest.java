package com.movie.userservice.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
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

    /**
     * Optional payment gateway override: VNPAY | STRIPE | MOCK.
     * When null/blank, the server default (app.payment.provider) is used.
     */
    @Size(max = 20)
    private String paymentMethod;
}
