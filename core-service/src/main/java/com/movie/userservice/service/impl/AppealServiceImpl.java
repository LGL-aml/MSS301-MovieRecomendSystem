package com.movie.userservice.service.impl;

import com.movie.userservice.dto.request.ReviewAppealRequest;
import com.movie.userservice.dto.request.SubmitAppealRequest;
import com.movie.userservice.dto.response.AppealResponse;
import com.movie.userservice.entity.AccountAppeal;
import com.movie.userservice.entity.UserProfile;
import com.movie.userservice.enums.AppealStatus;
import com.movie.userservice.enums.NotificationType;
import com.movie.userservice.enums.UserRole;
import com.movie.userservice.enums.UserStatus;
import com.movie.userservice.exception.AppException;
import com.movie.userservice.exception.ErrorCode;
import com.movie.userservice.repository.AccountAppealRepository;
import com.movie.userservice.repository.UserProfileRepository;
import com.movie.userservice.service.AppealService;
import com.movie.userservice.service.NotificationService;
import com.movie.userservice.util.JwtUserContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class AppealServiceImpl implements AppealService {

    private static final String LOCKED_PAGE_LINK = "/tai-khoan-bi-khoa";

    private final AccountAppealRepository appealRepository;
    private final UserProfileRepository userProfileRepository;
    private final NotificationService notificationService;

    @Override
    public AppealResponse getMyLatestAppeal() {
        UUID accountId = JwtUserContext.getCurrentAccountId();
        return appealRepository.findByAccountIdOrderByCreatedAtDesc(accountId).stream()
                .findFirst()
                .map(this::toResponse)
                .orElse(null);
    }

    @Override
    @Transactional
    public AppealResponse submitAppeal(SubmitAppealRequest request) {
        UUID accountId = JwtUserContext.getCurrentAccountId();
        UserProfile profile = userProfileRepository.findByAccountId(accountId)
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));

        // Chỉ user đang bị khoá mềm (INACTIVE/BANNED) mới được khiếu nại.
        if (profile.getStatus() != UserStatus.INACTIVE && profile.getStatus() != UserStatus.BANNED) {
            throw new AppException(ErrorCode.APPEAL_NOT_ALLOWED);
        }
        // Đã từng bị từ chối thì không được khiếu nại nữa.
        if (appealRepository.existsByAccountIdAndStatus(accountId, AppealStatus.REJECTED)) {
            throw new AppException(ErrorCode.APPEAL_NOT_ALLOWED);
        }
        // Đang có khiếu nại chờ xử lý.
        if (appealRepository.existsByAccountIdAndStatus(accountId, AppealStatus.PENDING)) {
            throw new AppException(ErrorCode.APPEAL_ALREADY_PENDING);
        }

        AccountAppeal appeal = AccountAppeal.builder()
                .accountId(accountId)
                .email(profile.getEmail())
                .originalStatus(profile.getStatus())
                .originalReason(profile.getStatusReason())
                .appealMessage(request.getMessage() == null ? null : request.getMessage().trim())
                .status(AppealStatus.PENDING)
                .build();

        AccountAppeal saved = appealRepository.save(appeal);
        return toResponse(saved);
    }

    @Override
    public Page<AppealResponse> listAppeals(AppealStatus status, Pageable pageable) {
        Page<AccountAppeal> page = (status == null)
                ? appealRepository.findAllByOrderByCreatedAtDesc(pageable)
                : appealRepository.findByStatusOrderByCreatedAtAsc(status, pageable);
        return page.map(this::toResponse);
    }

    @Override
    @Transactional
    public AppealResponse approve(UUID appealId, ReviewAppealRequest request) {
        AccountAppeal appeal = loadPendingAppeal(appealId);
        UserProfile profile = loadModifiableTarget(appeal.getAccountId());

        // Duyệt = mở khoá tài khoản.
        profile.setStatus(UserStatus.ACTIVE);
        profile.setStatusReason(null);
        profile.setStatusChangedBy(JwtUserContext.getCurrentAccountIdOrNull());
        profile.setStatusChangedAt(LocalDateTime.now());
        userProfileRepository.save(profile);

        markReviewed(appeal, AppealStatus.APPROVED, request);
        notify(profile.getAccountId(),
                "Khiếu nại được chấp nhận",
                "Tài khoản của bạn đã được mở khoá và hoạt động trở lại.");
        return toResponse(appeal);
    }

    @Override
    @Transactional
    public AppealResponse reject(UUID appealId, ReviewAppealRequest request) {
        AccountAppeal appeal = loadPendingAppeal(appealId);
        UserProfile profile = loadModifiableTarget(appeal.getAccountId());

        // Từ chối = vô hiệu hoá vĩnh viễn; giữ lại lý do khoá ban đầu để hiển thị.
        String reason = appeal.getOriginalReason() != null ? appeal.getOriginalReason() : profile.getStatusReason();
        profile.setStatus(UserStatus.DISABLED);
        profile.setStatusReason(reason);
        profile.setStatusChangedBy(JwtUserContext.getCurrentAccountIdOrNull());
        profile.setStatusChangedAt(LocalDateTime.now());
        userProfileRepository.save(profile);

        markReviewed(appeal, AppealStatus.REJECTED, request);
        notify(profile.getAccountId(),
                "Khiếu nại bị từ chối",
                "Tài khoản của bạn đã bị vô hiệu hoá." + (reason != null ? " Lý do: " + reason : ""));
        return toResponse(appeal);
    }

    @Override
    public long pendingCount() {
        return appealRepository.countByStatus(AppealStatus.PENDING);
    }

    private AccountAppeal loadPendingAppeal(UUID appealId) {
        AccountAppeal appeal = appealRepository.findById(appealId)
                .orElseThrow(() -> new AppException(ErrorCode.APPEAL_NOT_FOUND));
        if (appeal.getStatus() != AppealStatus.PENDING) {
            throw new AppException(ErrorCode.APPEAL_ALREADY_REVIEWED);
        }
        return appeal;
    }

    private UserProfile loadModifiableTarget(UUID accountId) {
        UserProfile profile = userProfileRepository.findByAccountId(accountId)
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
        UserRole targetRole = profile.getRole() == null ? UserRole.USER : profile.getRole();
        if (!JwtUserContext.isSuperAdmin() && targetRole != UserRole.USER) {
            throw new AppException(ErrorCode.CANNOT_MODIFY_ADMIN);
        }
        return profile;
    }

    private void markReviewed(AccountAppeal appeal, AppealStatus status, ReviewAppealRequest request) {
        appeal.setStatus(status);
        appeal.setReviewedBy(JwtUserContext.getCurrentAccountIdOrNull());
        appeal.setReviewNote(request != null && request.getNote() != null ? request.getNote().trim() : null);
        appeal.setReviewedAt(LocalDateTime.now());
        appealRepository.save(appeal);
    }

    private void notify(UUID accountId, String title, String message) {
        try {
            notificationService.create(accountId, NotificationType.ACCOUNT, title, message, LOCKED_PAGE_LINK);
        } catch (Exception e) {
            log.warn("Không gửi được thông báo khiếu nại cho account {}: {}", accountId, e.getMessage());
        }
    }

    private AppealResponse toResponse(AccountAppeal appeal) {
        return AppealResponse.builder()
                .id(appeal.getId())
                .accountId(appeal.getAccountId())
                .email(appeal.getEmail())
                .originalStatus(appeal.getOriginalStatus())
                .originalReason(appeal.getOriginalReason())
                .appealMessage(appeal.getAppealMessage())
                .status(appeal.getStatus())
                .reviewedBy(appeal.getReviewedBy())
                .reviewNote(appeal.getReviewNote())
                .createdAt(appeal.getCreatedAt())
                .reviewedAt(appeal.getReviewedAt())
                .build();
    }
}
