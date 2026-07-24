package com.movie.userservice.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

@Getter
public enum ErrorCode {
    USER_NOT_FOUND("User profile not found", HttpStatus.NOT_FOUND),
    USER_EXISTED("User profile already exists", HttpStatus.BAD_REQUEST),
    CATALOG_NOT_FOUND("Catalog resource not found", HttpStatus.NOT_FOUND),
    API_SOURCE_NOT_FOUND("API Source not found", HttpStatus.NOT_FOUND),
    RESOURCE_NOT_FOUND("Resource not found", HttpStatus.NOT_FOUND),
    UNAUTHORIZED("Unauthorized", HttpStatus.UNAUTHORIZED),
    UNAUTHORIZED_ACCESS("Unauthorized access", HttpStatus.FORBIDDEN),
    INTERNAL_SERVER_ERROR("Internal server error", HttpStatus.INTERNAL_SERVER_ERROR),
    RECOMMENDATION_SERVICE_UNAVAILABLE("Recommendation service unavailable", HttpStatus.BAD_GATEWAY),
    MOVIE_NOT_FOUND("Movie not found", HttpStatus.NOT_FOUND),
    WATCHLIST_NOT_FOUND("Movie not in watchlist", HttpStatus.NOT_FOUND),
    WATCHLIST_ALREADY_EXISTS("Movie already in watchlist", HttpStatus.CONFLICT),
    SUBSCRIPTION_REQUIRED("Subscription required to access this content", HttpStatus.FORBIDDEN),
    SUBSCRIPTION_NOT_FOUND("No active subscription found", HttpStatus.NOT_FOUND),
    PLAN_NOT_FOUND("Subscription plan not found", HttpStatus.NOT_FOUND),
    PLAN_PRICE_NOT_FOUND("Subscription plan price not found", HttpStatus.NOT_FOUND),
    PAYMENT_FAILED("Payment processing failed", HttpStatus.BAD_REQUEST),
    PAYMENT_ALREADY_PROCESSED("Payment has already been processed", HttpStatus.CONFLICT),
    PAYMENT_ALREADY_PENDING("A payment is already pending for this account", HttpStatus.CONFLICT),
    SUBSCRIPTION_ALREADY_ACTIVE("You already have an active subscription", HttpStatus.CONFLICT),
    PLAN_SLUG_EXISTS("Subscription plan slug already exists", HttpStatus.CONFLICT),
    FEATURE_NOT_FOUND("Plan feature not found", HttpStatus.NOT_FOUND),
    FEATURE_CODE_EXISTS("Plan feature code already exists", HttpStatus.CONFLICT),
    FEATURE_IN_USE("Feature is assigned to one or more plans and cannot be deleted", HttpStatus.CONFLICT),
    COMMENT_NOT_FOUND("Comment not found", HttpStatus.NOT_FOUND),
    COMMENT_ALREADY_REPORTED("You have already reported this comment", HttpStatus.CONFLICT),
    DEVICE_LIMIT_REACHED("Tài khoản đã đăng nhập trên số thiết bị tối đa cho phép", HttpStatus.CONFLICT),
    DEVICE_REVOKED("Thiết bị này đã bị đăng xuất từ xa", HttpStatus.FORBIDDEN),
    DEVICE_REGISTRATION_REQUIRED("Thiết bị chưa được đăng ký hoặc phiên thiết bị không hợp lệ", HttpStatus.FORBIDDEN),
    DEVICE_NOT_FOUND("Device not found", HttpStatus.NOT_FOUND),
    STATUS_REASON_REQUIRED("Vui lòng nhập lý do thay đổi trạng thái", HttpStatus.BAD_REQUEST),
    CANNOT_MODIFY_ADMIN("Bạn không có quyền thay đổi trạng thái tài khoản quản trị", HttpStatus.FORBIDDEN),
    ACCOUNT_LOCKED("Tài khoản của bạn đang bị khoá", HttpStatus.FORBIDDEN),
    ACCOUNT_DISABLED("Tài khoản của bạn đã bị vô hiệu hoá", HttpStatus.FORBIDDEN),
    APPEAL_NOT_ALLOWED("Tài khoản hiện không thể gửi khiếu nại", HttpStatus.BAD_REQUEST),
    APPEAL_ALREADY_PENDING("Bạn đã gửi khiếu nại và đang chờ xử lý", HttpStatus.CONFLICT),
    APPEAL_NOT_FOUND("Không tìm thấy khiếu nại", HttpStatus.NOT_FOUND),
    APPEAL_ALREADY_REVIEWED("Khiếu nại này đã được xử lý", HttpStatus.CONFLICT),
    INVALID_STATUS_TRANSITION("Chuyển trạng thái không hợp lệ", HttpStatus.CONFLICT),
    PLAN_TIER_LOCKED("Không thể đổi tier của gói đang có người dùng hoạt động", HttpStatus.CONFLICT),
    REFUND_NOT_FOUND("Không tìm thấy yêu cầu hoàn tiền", HttpStatus.NOT_FOUND),
    REFUND_NOT_ELIGIBLE("Giao dịch này không đủ điều kiện hoàn tiền", HttpStatus.BAD_REQUEST),
    REFUND_ALREADY_REQUESTED("Giao dịch này đã có yêu cầu hoàn tiền", HttpStatus.CONFLICT),
    REFUND_ALREADY_REVIEWED("Yêu cầu hoàn tiền này đã được xử lý", HttpStatus.CONFLICT),
    SYNCED_MOVIE_NOT_EDITABLE("Phim đồng bộ từ nguồn không được sửa metadata", HttpStatus.CONFLICT);

    private final String message;
    private final HttpStatus status;

    ErrorCode(String message, HttpStatus status) {
        this.message = message;
        this.status = status;
    }
}
