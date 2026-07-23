package com.movie.userservice.dto.response;

import lombok.Builder;
import lombok.Data;
import java.time.LocalDateTime;

@Data
@Builder
public class RecentActivityDto {
    private String action;
    private String detail;
    private LocalDateTime time;
}
