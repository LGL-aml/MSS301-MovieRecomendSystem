package com.movie.userservice.dto.request;

import com.movie.userservice.enums.SyncMode;
import lombok.Data;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

@Data
public class SyncRequestDto {
    private SyncMode mode;
    @Min(1)
    @Max(10000)
    private Integer pageFrom;
    @Min(1)
    @Max(10000)
    private Integer pageTo;
    private Boolean fetchDetails;

    @AssertTrue(message = "PAGE_RANGE yêu cầu pageFrom/pageTo hợp lệ và tối đa 500 trang mỗi lượt")
    public boolean isPageRangeValid() {
        if (mode != SyncMode.PAGE_RANGE) return true;
        return pageFrom != null && pageTo != null && pageTo >= pageFrom && pageTo - pageFrom < 500;
    }
}
