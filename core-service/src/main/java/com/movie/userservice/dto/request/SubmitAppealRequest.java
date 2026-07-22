package com.movie.userservice.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class SubmitAppealRequest {

    @NotBlank(message = "Vui lòng nhập nội dung khiếu nại")
    @Size(max = 2000, message = "Nội dung khiếu nại tối đa 2000 ký tự")
    private String message;
}
