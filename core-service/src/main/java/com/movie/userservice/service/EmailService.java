package com.movie.userservice.service;

import java.time.LocalDate;

public interface EmailService {
    void sendSubscriptionExpiringEmail(String toEmail, String fullName, String planName, LocalDate endDate, long daysLeft);
}
