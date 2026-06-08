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

    public static UUID getCurrentAccountId() {
        try {
            ServletRequestAttributes attributes = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
            if (attributes != null) {
                HttpServletRequest request = attributes.getRequest();
                String authHeader = request.getHeader("Authorization");
                if (authHeader != null && authHeader.startsWith("Bearer ")) {
                    String token = authHeader.substring(7);
                    String[] chunks = token.split("\\.");
                    if (chunks.length == 3) {
                        Base64.Decoder decoder = Base64.getUrlDecoder();
                        String payload = new String(decoder.decode(chunks[1]));
                        JSONObject jsonObject = new JSONObject(payload);
                        String accountId = jsonObject.getString("accountId");
                        return UUID.fromString(accountId);
                    }
                }
            }
        } catch (Exception e) {
            // Ignored, fallback to exception below
        }
        
        throw new AppException(ErrorCode.UNAUTHORIZED);
    }

    public static void verifyAdminRole() {
        try {
            ServletRequestAttributes attributes = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
            if (attributes != null) {
                HttpServletRequest request = attributes.getRequest();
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
                    }
                }
            }
        } catch (Exception e) {
            // Ignored, fallback to exception below
        }
        throw new AppException(ErrorCode.UNAUTHORIZED);
    }
}
