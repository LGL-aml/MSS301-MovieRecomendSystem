package com.movie.userservice.dto.request;

import com.movie.userservice.enums.PremiumType;
import jakarta.validation.constraints.Min;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AdminPremiumSettingsRequest {

    /** Set to null to use auto-detection (single → VIP, series → FREEMIUM) */
    private PremiumType premiumType;

    @Min(value = 0, message = "Free episode limit must be >= 0")
    private Integer freeEpisodeLimit;

    /**
     * Optional explicit plan IDs allowed to unlock this movie.
     * null = auto-sync from premiumType; empty = clear links (fallback to premiumType rules).
     */
    private List<UUID> allowedPlanIds;
}
