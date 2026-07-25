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
public class UserSubscriptionResponse {

    private String id;
    private String status;

    @JsonProperty("plan_name")
    private String planName;

    @JsonProperty("plan_slug")
    private String planSlug;

    /** Logical tier of the effective plan (FREE / VIP / PREMIUM) — lets the FE explain renew vs upgrade vs downgrade. */
    private String tier;

    @JsonProperty("start_date")
    private String startDate;

    @JsonProperty("end_date")
    private String endDate;

    @JsonProperty("auto_renew")
    private boolean autoRenew;

    @JsonProperty("days_remaining")
    private long daysRemaining;

    @JsonProperty("is_active")
    private boolean isActive;
}
