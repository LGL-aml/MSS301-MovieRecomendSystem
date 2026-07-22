package com.movie.userservice.dto.request;

import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class ReviewAppealRequest {

    /** Ghi chú tuỳ chọn của admin khi duyệt/từ chối khiếu nại. */
    @Size(max = 1000, message = "Ghi chú tối đa 1000 ký tự")
    private String note;
}
