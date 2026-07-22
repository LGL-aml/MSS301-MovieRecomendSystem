package com.movie.userservice.service.impl;

import com.movie.userservice.dto.response.PaymentInitResponse;
import com.movie.userservice.entity.PaymentTransaction;
import com.movie.userservice.exception.AppException;
import com.movie.userservice.exception.ErrorCode;
import com.movie.userservice.service.PaymentService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@Slf4j
public class VnpayPaymentServiceImpl implements PaymentService {

    @Value("${app.payment.vnpay.tmn-code}")
    private String tmnCode;

    @Value("${app.payment.vnpay.hash-secret}")
    private String hashSecret;

    @Value("${app.payment.vnpay.url}")
    private String vnpPayUrl;

    @Value("${app.payment.vnpay.return-url}")
    private String returnUrl;

    private static final String VNP_VERSION = "2.1.0";
    private static final String VNP_COMMAND = "pay";
    private static final String VNP_CURR_CODE = "VND";
    private static final String VNP_LOCALE = "vn";
    private static final String VNP_ORDER_TYPE = "190000"; // Entertainment/Media category

    @Override
    public PaymentInitResponse createPayment(PaymentTransaction transaction) {
        log.info("[VNPAY] Creating payment request for order: {}, amount: {}",
                transaction.getOrderCode(), transaction.getAmount());

        if (tmnCode == null || tmnCode.isBlank() || hashSecret == null || hashSecret.isBlank()) {
            throw new AppException(ErrorCode.PAYMENT_FAILED, "Cổng thanh toán hiện chưa sẵn sàng");
        }

        // Amount must be multiplied by 100 as integer format for VNPay
        long amountInCents = transaction.getAmount().multiply(new java.math.BigDecimal("100")).longValue();

        LocalDateTime now = LocalDateTime.now();
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");
        String createDate = now.format(formatter);
        String expireDate = now.plusMinutes(15).format(formatter);

        Map<String, String> vnpParams = new HashMap<>();
        vnpParams.put("vnp_Version", VNP_VERSION);
        vnpParams.put("vnp_Command", VNP_COMMAND);
        vnpParams.put("vnp_TmnCode", tmnCode);
        vnpParams.put("vnp_Amount", String.valueOf(amountInCents));
        vnpParams.put("vnp_CurrCode", VNP_CURR_CODE);
        vnpParams.put("vnp_TxnRef", transaction.getOrderCode());
        vnpParams.put("vnp_OrderInfo", "Thanh toan goi cuoc xem phim: " + transaction.getOrderCode());
        vnpParams.put("vnp_OrderType", VNP_ORDER_TYPE);
        vnpParams.put("vnp_Locale", VNP_LOCALE);
        vnpParams.put("vnp_ReturnUrl", returnUrl);
        vnpParams.put("vnp_IpAddr", "127.0.0.1");
        vnpParams.put("vnp_CreateDate", createDate);
        vnpParams.put("vnp_ExpireDate", expireDate);

        // Sort parameters alphabetically
        List<String> fieldNames = new ArrayList<>(vnpParams.keySet());
        Collections.sort(fieldNames);

        // Build query string and hash data
        List<String> queryParts = new ArrayList<>();
        List<String> hashParts = new ArrayList<>();
        
        for (String fieldName : fieldNames) {
            String fieldValue = vnpParams.get(fieldName);
            if (fieldValue != null && !fieldValue.isEmpty()) {
                String encodedKey = urlEncode(fieldName);
                String encodedValue = urlEncode(fieldValue);
                queryParts.add(encodedKey + "=" + encodedValue);
                hashParts.add(fieldName + "=" + encodedValue);
            }
        }

        String queryString = String.join("&", queryParts);
        String hashDataString = String.join("&", hashParts);

        // Calculate secure hash using HMAC-SHA512
        String secureHash = hmacSha512(hashSecret, hashDataString);
        
        // Append secure hash to query string
        String paymentUrl = vnpPayUrl + "?" + queryString + "&vnp_SecureHash=" + secureHash;
        log.info("[VNPAY] Generated payment URL successfully");

        return PaymentInitResponse.builder()
                .orderCode(transaction.getOrderCode())
                .paymentUrl(paymentUrl)
                .paymentMethod(getPaymentMethod())
                .message("VNPAY payment initialized successfully")
                .build();
    }

    @Override
    public boolean verifyCallback(Map<String, String> params, PaymentTransaction transaction) {
        log.info("[VNPAY] Verifying callback parameters...");
        
        String incomingSecureHash = params.get("vnp_SecureHash");
        if (incomingSecureHash == null || incomingSecureHash.isEmpty()) {
            log.warn("[VNPAY] Missing secure hash parameter in callback");
            return false;
        }

        // Sort parameters alphabetically, excluding secure hash parameters
        List<String> fieldNames = new ArrayList<>(params.keySet());
        Collections.sort(fieldNames);

        List<String> hashParts = new ArrayList<>();
        for (String fieldName : fieldNames) {
            String fieldValue = params.get(fieldName);
            
            // Exclude secure hash variables
            if (!"vnp_SecureHash".equals(fieldName) && !"vnp_SecureHashType".equals(fieldName)) {
                if (fieldValue != null && !fieldValue.isEmpty()) {
                    String encodedValue = urlEncode(fieldValue);
                    hashParts.add(fieldName + "=" + encodedValue);
                }
            }
        }

        String rawHashString = String.join("&", hashParts);

        // Calculate expected hash
        String calculatedSecureHash = hmacSha512(hashSecret, rawHashString);
        
        boolean isMatch = calculatedSecureHash.equalsIgnoreCase(incomingSecureHash);
        if (!isMatch) {
            log.warn("[VNPAY] Signature validation failed");
            return false;
        }

        String responseCode = params.get("vnp_ResponseCode");
        if (responseCode != null && !"00".equals(responseCode)) {
            log.info("[VNPAY] Signature OK but response code={} — treating as unpaid", responseCode);
            return false;
        }

        log.info("[VNPAY] Signature validation succeeded");
        return true;
    }

    @Override
    public String getPaymentMethod() {
        return "VNPAY";
    }

    // ====================== Utility Methods ======================

    private String urlEncode(String value) {
        try {
            return URLEncoder.encode(value, StandardCharsets.UTF_8.toString()).replace("+", "%20");
        } catch (Exception e) {
            log.error("Failed to URL encode value: {}", value, e);
            return "";
        }
    }

    // ====================== Utility Methods ======================

    private String hmacSha512(String key, String data) {
        try {
            Mac hmacSha512 = Mac.getInstance("HmacSHA512");
            SecretKeySpec secretKeySpec = new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA512");
            hmacSha512.init(secretKeySpec);
            byte[] hashBytes = hmacSha512.doFinal(data.getBytes(StandardCharsets.UTF_8));
            
            StringBuilder hashString = new StringBuilder();
            for (byte b : hashBytes) {
                hashString.append(String.format("%02x", b));
            }
            return hashString.toString();
        } catch (NoSuchAlgorithmException | InvalidKeyException e) {
            log.error("Error computing HMAC-SHA512 signature", e);
            throw new RuntimeException("Failed to compute secure hash", e);
        }
    }
}
