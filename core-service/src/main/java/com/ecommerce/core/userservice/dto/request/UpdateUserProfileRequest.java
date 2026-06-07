package com.movie.userservice.dto.request;

import com.movie.userservice.enums.Gender;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UpdateUserProfileRequest {
    
    private String fullName;
    private String avatarUrl;
    private String bio;
    private String phone;
    private LocalDate dateOfBirth;
    private Gender gender;
}
