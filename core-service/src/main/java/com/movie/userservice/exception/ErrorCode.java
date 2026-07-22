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
    PAYMENT_FAILED("Payment processing failed", HttpStatus.BAD_REQUEST),
    PAYMENT_ALREADY_PROCESSED("Payment has already been processed", HttpStatus.CONFLICT),
    PAYMENT_ALREADY_PENDING("A payment is already pending for this account", HttpStatus.CONFLICT),
    SUBSCRIPTION_ALREADY_ACTIVE("You already have an active subscription", HttpStatus.CONFLICT),
    PLAN_SLUG_EXISTS("Subscription plan slug already exists", HttpStatus.CONFLICT),
    COMMENT_NOT_FOUND("Comment not found", HttpStatus.NOT_FOUND),
    COMMENT_ALREADY_REPORTED("You have already reported this comment", HttpStatus.CONFLICT),
    DEVICE_LIMIT_REACHED("Tài khoản đã đăng nhập trên số thiết bị tối đa cho phép", HttpStatus.CONFLICT),
    DEVICE_REVOKED("Thiết bị này đã bị đăng xuất từ xa", HttpStatus.FORBIDDEN),
    DEVICE_REGISTRATION_REQUIRED("Thiết bị chưa được đăng ký hoặc phiên thiết bị không hợp lệ", HttpStatus.FORBIDDEN),
    DEVICE_NOT_FOUND("Device not found", HttpStatus.NOT_FOUND);

    private final String message;
    private final HttpStatus status;

    ErrorCode(String message, HttpStatus status) {
        this.message = message;
        this.status = status;
    }
}
