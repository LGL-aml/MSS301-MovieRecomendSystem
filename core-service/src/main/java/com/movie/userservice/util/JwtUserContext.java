package com.movie.userservice.util;

import com.movie.userservice.exception.AppException;
import com.movie.userservice.exception.ErrorCode;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import jakarta.servlet.http.HttpServletRequest;
import java.util.Base64;
import java.util.UUID;
import org.json.JSONObject;

public class JwtUserContext {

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
        try {
            ServletRequestAttributes attributes = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
            if (attributes != null) {
                HttpServletRequest request = attributes.getRequest();
                
                // 1. Try reading headers first
                String userIdHeader = request.getHeader("X-User-Id");
                if (userIdHeader != null && !userIdHeader.isEmpty()) {
                    return UUID.fromString(userIdHeader);
                }

                // 2. Fallback to parsing JWT
                String authHeader = request.getHeader("Authorization");
                if (authHeader != null && authHeader.startsWith("Bearer ")) {
                    String token = authHeader.substring(7);
                    String[] chunks = token.split("\\.");
                    if (chunks.length == 3) {
                        Base64.Decoder decoder = Base64.getUrlDecoder();
                        String payload = new String(decoder.decode(chunks[1]));
                        JSONObject jsonObject = new JSONObject(payload);
                        String accountId = jsonObject.has("accountId") 
                                ? jsonObject.getString("accountId") 
                                : jsonObject.getString("sub");
                        return UUID.fromString(accountId);
                    }
                }
            }
        } catch (Exception e) {
            // Ignored
        }
        
        throw new AppException(ErrorCode.UNAUTHORIZED);
    }

    public static UserClaims getCurrentUserClaims() {
        try {
            ServletRequestAttributes attributes = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
            if (attributes != null) {
                HttpServletRequest request = attributes.getRequest();
                
                // 1. Try reading headers first
                String userIdHeader = request.getHeader("X-User-Id");
                if (userIdHeader != null && !userIdHeader.isEmpty()) {
                    String email = request.getHeader("X-User-Email");
                    String name = request.getHeader("X-User-Name");
                    return new UserClaims(UUID.fromString(userIdHeader), email, name);
                }

                // 2. Fallback to parsing JWT
                String authHeader = request.getHeader("Authorization");
                if (authHeader != null && authHeader.startsWith("Bearer ")) {
                    String token = authHeader.substring(7);
                    String[] chunks = token.split("\\.");
                    if (chunks.length == 3) {
                        Base64.Decoder decoder = Base64.getUrlDecoder();
                        String payload = new String(decoder.decode(chunks[1]));
                        JSONObject jsonObject = new JSONObject(payload);
                        String accountIdStr = jsonObject.has("accountId") 
                                ? jsonObject.getString("accountId") 
                                : jsonObject.getString("sub");
                        String email = jsonObject.has("email") ? jsonObject.getString("email") : null;
                        String name = jsonObject.has("name") ? jsonObject.getString("name") : null;
                        if (name == null && jsonObject.has("preferred_username")) {
                            name = jsonObject.getString("preferred_username");
                        }
                        return new UserClaims(UUID.fromString(accountIdStr), email, name);
                    }
                }
            }
        } catch (Exception e) {
            // Ignored
        }
        throw new AppException(ErrorCode.UNAUTHORIZED);
    }

    public static void verifyAdminRole() {
        try {
            ServletRequestAttributes attributes = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
            if (attributes != null) {
                HttpServletRequest request = attributes.getRequest();
                
                // 1. Try reading headers first
                String rolesHeader = request.getHeader("X-User-Roles");
                if (rolesHeader != null && !rolesHeader.isEmpty()) {
                    String[] roles = rolesHeader.split(",");
                    for (String role : roles) {
                        if ("ADMIN".equalsIgnoreCase(role.trim())) {
                            return;
                        }
                    }
                }

                // 2. Fallback to parsing JWT
                String authHeader = request.getHeader("Authorization");
                if (authHeader != null && authHeader.startsWith("Bearer ")) {
                    String token = authHeader.substring(7);
                    String[] chunks = token.split("\\.");
                    if (chunks.length == 3) {
                        Base64.Decoder decoder = Base64.getUrlDecoder();
                        String payload = new String(decoder.decode(chunks[1]));
                        JSONObject jsonObject = new JSONObject(payload);
                        
                        if (jsonObject.has("roles")) {
                            org.json.JSONArray roles = jsonObject.getJSONArray("roles");
                            for (int i = 0; i < roles.length(); i++) {
                                if ("ADMIN".equalsIgnoreCase(roles.getString(i))) {
                                    return;
                                }
                            }
                        }
                        
                        if (jsonObject.has("realm_access")) {
                            JSONObject realmAccess = jsonObject.getJSONObject("realm_access");
                            if (realmAccess.has("roles")) {
                                org.json.JSONArray roles = realmAccess.getJSONArray("roles");
                                for (int i = 0; i < roles.length(); i++) {
                                    if ("ADMIN".equalsIgnoreCase(roles.getString(i))) {
                                        return;
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } catch (Exception e) {
            // Ignored
        }
        throw new AppException(ErrorCode.UNAUTHORIZED);
    }
}
