package com.movie.userservice.dto.request;

import jakarta.validation.constraints.Min;
import lombok.Data;

@Data
public class AdminExtendSubscriptionRequest {

    @Min(1)
    private Integer days;
}
