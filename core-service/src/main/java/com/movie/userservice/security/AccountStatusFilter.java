package com.movie.userservice.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.movie.userservice.entity.UserProfile;
import com.movie.userservice.enums.UserStatus;
import com.movie.userservice.repository.UserProfileRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Chặn ở TẦNG ỨNG DỤNG các tài khoản không ở trạng thái ACTIVE.
 *
 * <p>Đây là điểm thực thi thật sự cho tính năng khoá tài khoản: Keycloak vẫn cho user
 * đăng nhập (để họ xem được lý do và khiếu nại), nhưng mọi API đều bị từ chối trừ
 * whitelist tối thiểu.
 * <ul>
 *   <li>INACTIVE / BANNED: chỉ cho xem hồ sơ của mình, đọc thông báo và gửi/xem khiếu nại.</li>
 *   <li>DISABLED: chỉ cho xem hồ sơ của mình và đọc thông báo (không khiếu nại được nữa).</li>
 * </ul>
 */
@Component
@RequiredArgsConstructor
public class AccountStatusFilter extends OncePerRequestFilter {

    private final UserProfileRepository userProfileRepository;
    private final ObjectMapper objectMapper;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {

        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!(authentication instanceof JwtAuthenticationToken jwtAuth)) {
            chain.doFilter(request, response);
            return;
        }

        UUID accountId;
        try {
            accountId = UUID.fromString(jwtAuth.getToken().getSubject());
        } catch (IllegalArgumentException ex) {
            chain.doFilter(request, response);
            return;
        }

        Optional<UserProfile> profileOpt = userProfileRepository.findByAccountId(accountId);
        if (profileOpt.isEmpty()) {
            // Chưa có profile (sẽ được tạo lazy ở /me) — cho đi tiếp.
            chain.doFilter(request, response);
            return;
        }

        UserProfile profile = profileOpt.get();
        UserStatus status = profile.getStatus();
        if (status == null || status == UserStatus.ACTIVE) {
            chain.doFilter(request, response);
            return;
        }

        if (isAllowedWhileLocked(request.getMethod(), request.getRequestURI(), status)) {
            chain.doFilter(request, response);
            return;
        }

        writeLockedResponse(response, status, profile.getStatusReason());
    }

    private boolean isAllowedWhileLocked(String method, String path, UserStatus status) {
        if ("OPTIONS".equalsIgnoreCase(method)) {
            return true;
        }
        // Luôn cho xem hồ sơ của chính mình (để hiển thị lý do) và đọc thông báo.
        if (path.equals("/api/users/me") || path.startsWith("/api/users/notifications")) {
            return true;
        }
        // Khiếu nại chỉ dành cho trạng thái khoá mềm (chưa bị vô hiệu hoá).
        if ((status == UserStatus.INACTIVE || status == UserStatus.BANNED)
                && path.startsWith("/api/users/me/appeals")) {
            return true;
        }
        return false;
    }

    private void writeLockedResponse(HttpServletResponse response, UserStatus status, String reason) throws IOException {
        response.setStatus(HttpStatus.FORBIDDEN.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("success", false);
        body.put("locked", true);
        body.put("status", status.name());
        body.put("reason", reason);
        body.put("message", status == UserStatus.DISABLED
                ? "Tài khoản của bạn đã bị vô hiệu hoá"
                : "Tài khoản của bạn đang bị khoá");

        objectMapper.writeValue(response.getWriter(), body);
    }
}
