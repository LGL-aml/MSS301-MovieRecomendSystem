package com.movie.userservice.enums;

public enum UserStatus {
    /** Bình thường. */
    ACTIVE,
    /** Ngừng hoạt động (tạm khoá) — vẫn đăng nhập được để xem lý do và khiếu nại. */
    INACTIVE,
    /** Khoá do vi phạm policy — vẫn đăng nhập được để xem lý do và khiếu nại. */
    BANNED,
    /** Vô hiệu hoá vĩnh viễn (sau khi khiếu nại bị từ chối) — không dùng được gì, không khiếu nại nữa. */
    DISABLED
}
