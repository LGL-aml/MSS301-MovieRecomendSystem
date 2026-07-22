package com.movie.userservice.enums;

/**
 * Vai trò cao nhất của tài khoản, đồng bộ từ realm role của Keycloak.
 * Dùng để phân quyền quản trị và ẩn/khoá tài khoản trong dashboard.
 */
public enum UserRole {
    USER,
    ADMIN,
    SUPER_ADMIN
}
