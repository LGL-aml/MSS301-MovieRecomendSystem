package com.movie.userservice.dto.response;

import com.movie.userservice.enums.UserStatus;

public interface UserStatusCountProjection {
    UserStatus getStatus();
    long getCount();
}
