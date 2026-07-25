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

    /**
     * Selling option id ({@code subscription_plan_prices.id}).
     * Preferred purchase key — duration and amount come from the price row.
     */
    @NotNull(message = "Price ID is required")
    private UUID priceId;

    /**
     * Optional payment gateway override: VNPAY | STRIPE | MOCK.
     * When null/blank, the server default (app.payment.provider) is used.
     */
    @Size(max = 20)
    private String paymentMethod;
}
