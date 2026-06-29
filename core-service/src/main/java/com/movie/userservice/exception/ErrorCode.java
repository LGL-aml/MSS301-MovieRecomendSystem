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
    INTERNAL_SERVER_ERROR("Internal server error", HttpStatus.INTERNAL_SERVER_ERROR);

    private final String message;
    private final HttpStatus status;

    ErrorCode(String message, HttpStatus status) {
        this.message = message;
        this.status = status;
    }
}
