package com.movie.userservice.service;

import com.movie.userservice.dto.response.NotificationResponse;
import com.movie.userservice.entity.Notification;
import com.movie.userservice.enums.NotificationType;
import com.movie.userservice.repository.NotificationRepository;
import com.movie.userservice.util.JwtUserContext;
import com.movie.userservice.websocket.NotificationWebSocketHandler;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class NotificationService {

    private final NotificationRepository notificationRepository;
    private final NotificationWebSocketHandler webSocketHandler;

    /**
     * Create a notification for a user and push it in realtime over WebSocket.
     * No-op for null accountId. Never throws to callers.
     */
    @Transactional
    public void create(UUID accountId, NotificationType type, String title, String message, String link) {
        if (accountId == null) {
            return;
        }
        try {
            Notification saved = notificationRepository.save(Notification.builder()
                    .accountId(accountId)
                    .type(type)
                    .title(title)
                    .message(message)
                    .link(link)
                    .build());
            pushRealtime(accountId, saved);
        } catch (Exception e) {
            log.warn("Failed to create notification for {}: {}", accountId, e.getMessage());
        }
    }

    @Transactional(readOnly = true)
    public Page<NotificationResponse> list(Pageable pageable) {
        UUID accountId = JwtUserContext.getCurrentAccountId();
        return notificationRepository.findByAccountIdOrderByCreatedAtDesc(accountId, pageable)
                .map(this::toResponse);
    }

    @Transactional(readOnly = true)
    public long unreadCount() {
        return notificationRepository.countByAccountIdAndReadFalse(JwtUserContext.getCurrentAccountId());
    }

    @Transactional
    public void markRead(UUID id) {
        UUID accountId = JwtUserContext.getCurrentAccountId();
        notificationRepository.findById(id)
                .filter(n -> n.getAccountId().equals(accountId))
                .ifPresent(n -> {
                    n.setRead(true);
                    notificationRepository.save(n);
                });
    }

    @Transactional
    public void markAllRead() {
        notificationRepository.markAllRead(JwtUserContext.getCurrentAccountId());
    }

    private void pushRealtime(UUID accountId, Notification notification) {
        try {
            webSocketHandler.sendToAccount(accountId, Map.of(
                    "event", "notification",
                    "data", toResponse(notification)));
        } catch (Exception e) {
            log.debug("Realtime notification push failed for {}: {}", accountId, e.getMessage());
        }
    }

    private NotificationResponse toResponse(Notification n) {
        return new NotificationResponse(n.getId(), n.getType().name(), n.getTitle(),
                n.getMessage(), n.getLink(), n.isRead(), n.getCreatedAt());
    }
}
