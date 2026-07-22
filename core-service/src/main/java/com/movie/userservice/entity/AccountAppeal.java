package com.movie.userservice.entity;

import com.movie.userservice.enums.AppealStatus;
import com.movie.userservice.enums.UserStatus;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Khiếu nại (report) của user khi bị admin khoá/ngừng hoạt động.
 * Một tài khoản chỉ có tối đa một khiếu nại PENDING; sau khi bị REJECTED thì không được tạo thêm.
 */
@Entity
@Table(name = "account_appeals")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AccountAppeal {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "account_id", nullable = false)
    private UUID accountId;

    @Column(nullable = false)
    private String email;

    /** Trạng thái tài khoản tại thời điểm bị khoá (INACTIVE/BANNED). */
    @Enumerated(EnumType.STRING)
    @Column(name = "original_status")
    private UserStatus originalStatus;

    /** Lý do admin đã điền khi khoá. */
    @Column(name = "original_reason", columnDefinition = "TEXT")
    private String originalReason;

    /** Nội dung user trình bày khi khiếu nại. */
    @Column(name = "appeal_message", columnDefinition = "TEXT")
    private String appealMessage;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private AppealStatus status;

    /** accountId của admin đã xử lý. */
    @Column(name = "reviewed_by")
    private UUID reviewedBy;

    /** Ghi chú của admin khi duyệt/từ chối. */
    @Column(name = "review_note", columnDefinition = "TEXT")
    private String reviewNote;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "reviewed_at")
    private LocalDateTime reviewedAt;
}
