package com.movie.userservice.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AdminBillingStatsResponse {

    // ---- Snapshot KPIs ----
    @JsonProperty("active_subscriptions")
    private long activeSubscriptions;

    @JsonProperty("cancelled_subscriptions")
    private long cancelledSubscriptions;

    @JsonProperty("expired_subscriptions")
    private long expiredSubscriptions;

    @JsonProperty("pending_payments")
    private long pendingPayments;

    @JsonProperty("failed_payments")
    private long failedPayments;

    @JsonProperty("success_payments_total")
    private long successPaymentsTotal;

    @JsonProperty("success_payments_today")
    private long successPaymentsToday;

    @JsonProperty("revenue_success_total")
    private BigDecimal revenueSuccessTotal;

    @JsonProperty("revenue_success_today")
    private BigDecimal revenueSuccessToday;

    @JsonProperty("revenue_success_7d")
    private BigDecimal revenueSuccess7d;

    @JsonProperty("revenue_success_30d")
    private BigDecimal revenueSuccess30d;

    /** Average ticket of successful payments. */
    @JsonProperty("avg_order_value")
    private BigDecimal avgOrderValue;

    /**
     * Approximate monthly recurring revenue from active subscriptions
     * Approx MRR from active subscriptions (paid amount / durationMonths).
     */
    @JsonProperty("approx_mrr")
    private BigDecimal approxMrr;

    @JsonProperty("payment_success_rate")
    private Double paymentSuccessRate;

    // ---- Charts / breakdowns ----
    @JsonProperty("daily_revenue")
    private List<DailyPoint> dailyRevenue;

    @JsonProperty("revenue_by_plan")
    private List<NamedAmount> revenueByPlan;

    @JsonProperty("revenue_by_method")
    private List<NamedAmount> revenueByMethod;

    @JsonProperty("subscriptions_by_status")
    private List<NamedCount> subscriptionsByStatus;

    @JsonProperty("recent_payments")
    private List<AdminPaymentResponse> recentPayments;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class DailyPoint {
        private String date;
        private BigDecimal revenue;
        private long count;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class NamedAmount {
        private String name;
        private String key;
        private BigDecimal amount;
        private long count;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class NamedCount {
        private String name;
        private long count;
    }
}
