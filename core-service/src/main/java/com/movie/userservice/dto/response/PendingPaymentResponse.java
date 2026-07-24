package com.movie.userservice.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/** The user's current unfinished (PENDING, not yet expired) checkout, if any. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PendingPaymentResponse {

    @JsonProperty("order_code")
    private String orderCode;

    @JsonProperty("plan_id")
    private String planId;

    @JsonProperty("plan_name")
    private String planName;

    private BigDecimal amount;
    private String currency;

    @JsonProperty("payment_method")
    private String paymentMethod;

    @JsonProperty("created_at")
    private String createdAt;

    @JsonProperty("expires_at")
    private String expiresAt;
}
