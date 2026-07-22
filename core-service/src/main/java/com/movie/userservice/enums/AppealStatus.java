package com.movie.userservice.enums;

/**
 * Trạng thái khiếu nại (report) của user bị khoá.
 */
public enum AppealStatus {
    /** User đã gửi, chờ admin xử lý. */
    PENDING,
    /** Admin duyệt (chấp nhận) — tài khoản được mở khoá. */
    APPROVED,
    /** Admin từ chối — tài khoản bị vô hiệu hoá và không khiếu nại được nữa. */
    REJECTED
}
