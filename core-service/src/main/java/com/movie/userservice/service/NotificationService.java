package com.movie.userservice.service;

import com.movie.userservice.dto.response.NotificationResponse;
import com.movie.userservice.enums.NotificationType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.UUID;

public interface NotificationService {

    void create(UUID accountId, NotificationType type, String title, String message, String link);

    Page<NotificationResponse> list(Pageable pageable);

    long unreadCount();

    void markRead(UUID id);

    void markAllRead();
}
