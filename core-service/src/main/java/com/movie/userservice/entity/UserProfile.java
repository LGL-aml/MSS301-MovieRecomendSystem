package com.movie.userservice.entity;

import com.movie.userservice.enums.Gender;
import com.movie.userservice.enums.UserRole;
import com.movie.userservice.enums.UserStatus;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "user_profiles")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class UserProfile {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "account_id", unique = true, nullable = false)
    private UUID accountId;

    @Column(unique = true, nullable = false)
    private String email;

    @Column(name = "full_name")
    private String fullName;

    @Column(name = "avatar_url", columnDefinition = "TEXT")
    private String avatarUrl;

    @Column(columnDefinition = "TEXT")
    private String bio;

    private String phone;

    @Column(name = "date_of_birth")
    private LocalDate dateOfBirth;

    @Enumerated(EnumType.STRING)
    private Gender gender;

    @Enumerated(EnumType.STRING)
    private UserStatus status;

    /** Vai trò cao nhất đồng bộ từ Keycloak (USER/ADMIN/SUPER_ADMIN). */
    @Enumerated(EnumType.STRING)
    @Column(name = "role")
    private UserRole role;

    /** Lý do admin đặt trạng thái hiện tại (bắt buộc khi khoá/ngừng/vô hiệu hoá). */
    @Column(name = "status_reason", columnDefinition = "TEXT")
    private String statusReason;

    /** accountId của admin/super admin đã thay đổi trạng thái gần nhất. */
    @Column(name = "status_changed_by")
    private UUID statusChangedBy;

    @Column(name = "status_changed_at")
    private LocalDateTime statusChangedAt;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}
