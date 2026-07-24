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
public class RefundRequestResponse {

    private String id;

    @JsonProperty("payment_transaction_id")
    private String paymentTransactionId;

    @JsonProperty("order_code")
    private String orderCode;

    @JsonProperty("plan_name")
    private String planName;

    @JsonProperty("user_id")
    private String userId;

    @JsonProperty("user_email")
    private String userEmail;

    @JsonProperty("user_name")
    private String userName;

    private BigDecimal amount;
    private String currency;

    @JsonProperty("bank_name")
    private String bankName;

    @JsonProperty("bank_account_number")
    private String bankAccountNumber;

    @JsonProperty("bank_account_holder")
    private String bankAccountHolder;

    private String reason;
    private String status;

    @JsonProperty("admin_note")
    private String adminNote;

    @JsonProperty("processed_at")
    private String processedAt;

    @JsonProperty("created_at")
    private String createdAt;
}
