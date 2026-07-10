package com.movie.userservice.dto.request;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PaymentCallbackRequest {

    private String orderCode;
    private String status;
    private String gatewayTransactionId;
    private Map<String, String> rawParams;
}
