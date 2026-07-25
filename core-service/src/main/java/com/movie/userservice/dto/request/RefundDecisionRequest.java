package com.movie.userservice.dto.request;

import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RefundDecisionRequest {

    /** Optional for approve; required for reject (validated in the service). */
    @Size(max = 2000)
    private String adminNote;
}
