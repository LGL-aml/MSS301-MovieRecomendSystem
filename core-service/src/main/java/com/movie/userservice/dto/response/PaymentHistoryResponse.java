package com.movie.userservice.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PaymentHistoryResponse {

    private String id;

    @JsonProperty("order_code")
    private String orderCode;

    @JsonProperty("plan_name")
    private String planName;

    private BigDecimal amount;
    private String currency;

    @JsonProperty("payment_method")
    private String paymentMethod;

    private String status;

    @JsonProperty("paid_at")
    private String paidAt;

    @JsonProperty("created_at")
    private String createdAt;
}
