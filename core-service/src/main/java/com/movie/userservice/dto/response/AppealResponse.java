package com.movie.userservice.dto.response;

import com.movie.userservice.enums.AppealStatus;
import com.movie.userservice.enums.UserStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AppealResponse {
    private UUID id;
    private UUID accountId;
    private String email;
    private UserStatus originalStatus;
    private String originalReason;
    private String appealMessage;
    private AppealStatus status;
    private UUID reviewedBy;
    private String reviewNote;
    private LocalDateTime createdAt;
    private LocalDateTime reviewedAt;
}
