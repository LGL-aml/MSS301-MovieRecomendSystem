package com.movie.userservice.dto.request;

import com.movie.userservice.enums.SyncMode;
import lombok.Data;

@Data
public class SyncRequestDto {
    private SyncMode mode;
    private Integer pageFrom;
    private Integer pageTo;
    private Boolean fetchDetails;
}
