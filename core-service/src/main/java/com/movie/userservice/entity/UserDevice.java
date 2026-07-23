package com.movie.userservice.entity;

import com.movie.userservice.enums.DevicePlatform;
import com.movie.userservice.enums.DeviceType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * A device (browser installation) that has signed in to an account.
 * Identified by a client-generated stable deviceId (persisted in the
 * browser's localStorage). Used to enforce the concurrent-device limit.
 */
@Entity
@Table(name = "user_devices",
        uniqueConstraints = @UniqueConstraint(columnNames = {"account_id", "device_id"}),
        indexes = @Index(name = "idx_user_device_account", columnList = "account_id, revoked"))
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UserDevice {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "account_id", nullable = false)
    private UUID accountId;

    /** Stable client-generated identifier (localStorage UUID). */
    @Column(name = "device_id", nullable = false, length = 64)
    private String deviceId;

    /** Human-readable name, e.g. "Chrome trên Laptop Windows". */
    @Column(name = "device_name", length = 200)
    private String deviceName;

    /** Form-factor: MOBILE / TABLET / LAPTOP / TV / UNKNOWN. */
    @Enumerated(EnumType.STRING)
    @Column(name = "device_type", length = 32)
    private DeviceType deviceType;

    /** OS family: WINDOWS / MACOS / ANDROID / IOS / LINUX / … */
    @Enumerated(EnumType.STRING)
    @Column(name = "platform", length = 32)
    private DevicePlatform platform;

    /** Browser family label, e.g. Chrome, Safari, Edge. */
    @Column(name = "browser", length = 64)
    private String browser;

    @Column(name = "user_agent", length = 500)
    private String userAgent;

    @Column(name = "ip_address", length = 64)
    private String ipAddress;

    /** Keycloak login session identifier (sid/session_state), not the access token. */
    @Column(name = "auth_session_id", length = 100)
    private String authSessionId;

    @Column(name = "revoked", nullable = false, columnDefinition = "boolean default false")
    @Builder.Default
    private boolean revoked = false;

    /** When the device was revoked; compared against the JWT auth_time on re-register. */
    @Column(name = "revoked_at")
    private LocalDateTime revokedAt;

    @Column(name = "last_active_at", nullable = false)
    private LocalDateTime lastActiveAt;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;
}
