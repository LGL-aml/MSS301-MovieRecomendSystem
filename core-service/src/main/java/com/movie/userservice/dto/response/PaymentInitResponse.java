package com.movie.userservice.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PaymentInitResponse {

    @JsonProperty("order_code")
    private String orderCode;

    @JsonProperty("payment_url")
    private String paymentUrl;

    @JsonProperty("payment_method")
    private String paymentMethod;

    /** QR code data URL for mobile payments (optional, gateway-dependent) */
    @JsonProperty("qr_code")
    private String qrCode;

    private String message;
}
