package com.movie.userservice.util;

import com.movie.userservice.exception.AppException;
import com.movie.userservice.exception.ErrorCode;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class JwtUserContext {

    public static final String ROLE_ADMIN = "ADMIN";
    public static final String ROLE_SUPER_ADMIN = "SUPER_ADMIN";

    public static class UserClaims {
        private final UUID accountId;
        private final String email;
        private final String fullName;

        public UserClaims(UUID accountId, String email, String fullName) {
            this.accountId = accountId;
            this.email = email;
            this.fullName = fullName;
        }

        public UUID getAccountId() { return accountId; }
        public String getEmail() { return email; }
        public String getFullName() { return fullName; }
    }

    public static UUID getCurrentAccountId() {
        return getCurrentUserClaims().getAccountId();
    }

    public static UUID getCurrentAccountIdOrNull() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication instanceof JwtAuthenticationToken jwtAuth) {
            return UUID.fromString(jwtAuth.getToken().getSubject());
        }
        return null;
    }

    public static UserClaims getCurrentUserClaims() {
        Jwt jwt = getAuthenticatedJwt();
        String accountIdStr = jwt.getSubject();
        String email = jwt.getClaimAsString("email");
        String name = jwt.getClaimAsString("name");
        if (name == null) {
            name = jwt.getClaimAsString("preferred_username");
        }
        return new UserClaims(UUID.fromString(accountIdStr), email, name);
    }

    /** Tập realm role của người dùng hiện tại (rỗng nếu chưa xác thực). */
    public static Set<String> getCurrentRoles() {
        Set<String> roles = new HashSet<>();
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!(authentication instanceof JwtAuthenticationToken jwtAuth)) {
            return roles;
        }
        Jwt jwt = jwtAuth.getToken();
        Map<String, Object> realmAccess = jwt.getClaimAsMap("realm_access");
        if (realmAccess != null && realmAccess.get("roles") instanceof Collection<?> coll) {
            for (Object role : coll) {
                roles.add(role.toString().toUpperCase());
            }
        }
        Object flatRoles = jwt.getClaim("roles");
        if (flatRoles instanceof Collection<?> coll) {
            for (Object role : coll) {
                roles.add(role.toString().toUpperCase());
            }
        }
        return roles;
    }

    public static boolean isSuperAdmin() {
        return getCurrentRoles().contains(ROLE_SUPER_ADMIN);
    }

    public static boolean isAdmin() {
        return getCurrentRoles().contains(ROLE_ADMIN);
    }

    /** Suy ra vai trò cao nhất từ tập role realm. */
    public static com.movie.userservice.enums.UserRole highestRole(Set<String> roles) {
        if (roles.contains(ROLE_SUPER_ADMIN)) {
            return com.movie.userservice.enums.UserRole.SUPER_ADMIN;
        }
        if (roles.contains(ROLE_ADMIN)) {
            return com.movie.userservice.enums.UserRole.ADMIN;
        }
        return com.movie.userservice.enums.UserRole.USER;
    }

    public static void verifyAdminRole() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()) {
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }

        boolean isAdmin = authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(role -> "ROLE_ADMIN".equals(role));

        if (!isAdmin) {
            throw new AppException(ErrorCode.UNAUTHORIZED_ACCESS);
        }
    }

    public static void verifySelfOnly(UUID accountId) {
        if (!getCurrentAccountId().equals(accountId)) {
            throw new AppException(ErrorCode.UNAUTHORIZED_ACCESS);
        }
    }

    public static void verifySelfOrAdmin(UUID accountId) {
        if (getCurrentAccountId().equals(accountId)) {
            return;
        }
        verifyAdminRole();
    }

    private static Jwt getAuthenticatedJwt() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication instanceof JwtAuthenticationToken jwtAuth) {
            return jwtAuth.getToken();
        }
        throw new AppException(ErrorCode.UNAUTHORIZED);
    }

    @SuppressWarnings("unused")
    private static boolean hasAdminRoleInJwt(Jwt jwt) {
        Map<String, Object> realmAccess = jwt.getClaimAsMap("realm_access");
        if (realmAccess != null) {
            Object roles = realmAccess.get("roles");
            if (roles instanceof Collection<?> coll) {
                for (Object role : coll) {
                    if ("ADMIN".equalsIgnoreCase(role.toString())) {
                        return true;
                    }
                }
            }
        }

        Object flatRoles = jwt.getClaim("roles");
        if (flatRoles instanceof List<?> list) {
            for (Object role : list) {
                if ("ADMIN".equalsIgnoreCase(role.toString())) {
                    return true;
                }
            }
        }

        return false;
    }
}
