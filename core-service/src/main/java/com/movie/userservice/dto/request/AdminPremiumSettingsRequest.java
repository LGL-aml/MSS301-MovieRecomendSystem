package com.movie.userservice.dto.request;

import com.movie.userservice.enums.PremiumType;
import jakarta.validation.constraints.Min;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AdminPremiumSettingsRequest {

    /** Set to null to use auto-detection (single → PREMIUM, series → FREEMIUM) */
    private PremiumType premiumType;

    @Min(value = 0, message = "Free episode limit must be >= 0")
    private Integer freeEpisodeLimit;
}
