package com.movie.userservice.service.impl;

import com.movie.userservice.dto.response.CommentReportResponse;
import com.movie.userservice.dto.response.CommentResponse;
import com.movie.userservice.entity.Comment;
import com.movie.userservice.entity.CommentReport;
import com.movie.userservice.entity.Movie;
import com.movie.userservice.entity.UserProfile;
import com.movie.userservice.enums.ReportStatus;
import com.movie.userservice.exception.AppException;
import com.movie.userservice.exception.ErrorCode;
import com.movie.userservice.repository.CommentReportRepository;
import com.movie.userservice.repository.CommentRepository;
import com.movie.userservice.repository.MovieRepository;
import com.movie.userservice.repository.UserProfileRepository;
import com.movie.userservice.service.AuditService;
import com.movie.userservice.service.CommentService;
import com.movie.userservice.util.JwtUserContext;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class CommentServiceImpl implements CommentService {

    private static final String DEFAULT_AUTHOR_NAME = "LauPhim User";
    private static final String PROFANITY_REGEX = "(?i)(dm|clgt|vl|đm|vcl|địt|đụ|cặc|lồn)";

    private final CommentRepository commentRepository;
    private final CommentReportRepository commentReportRepository;
    private final MovieRepository movieRepository;
    private final UserProfileRepository userProfileRepository;
    private final AuditService auditService;

    @Override
    @Transactional(readOnly = true)
    public Page<CommentResponse> list(String movieSlug, Pageable pageable) {
        Movie movie = findMovie(movieSlug);
        UUID currentAccountId = JwtUserContext.getCurrentAccountIdOrNull();
        return commentRepository
                .findByMovieIdAndParentIdIsNullAndHiddenFalseOrderByCreatedAtDesc(movie.getId(), pageable)
                .map(comment -> toResponse(comment, movie.getSlug(), currentAccountId, true));
    }

    @Override
    @Transactional
    public CommentResponse create(String movieSlug, String content) {
        UUID accountId = JwtUserContext.getCurrentAccountId();
        Movie movie = findMovie(movieSlug);

        Comment comment = Comment.builder()
                .movieId(movie.getId())
                .accountId(accountId)
                .content(filterProfanity(content))
                .build();
        Comment saved = commentRepository.save(comment);
        return toResponse(saved, movie.getSlug(), accountId, false);
    }

    @Override
    @Transactional
    public CommentResponse reply(String movieSlug, UUID parentId, String content) {
        UUID accountId = JwtUserContext.getCurrentAccountId();
        Movie movie = findMovie(movieSlug);
        Comment parent = commentRepository.findById(parentId)
                .orElseThrow(() -> new AppException(ErrorCode.COMMENT_NOT_FOUND));
        if (!parent.getMovieId().equals(movie.getId())) {
            throw new AppException(ErrorCode.COMMENT_NOT_FOUND);
        }
        // Keep replies one level deep: attach to the root comment.
        UUID rootParentId = parent.getParentId() != null ? parent.getParentId() : parent.getId();

        Comment reply = Comment.builder()
                .movieId(movie.getId())
                .accountId(accountId)
                .parentId(rootParentId)
                .content(filterProfanity(content))
                .build();
        Comment saved = commentRepository.save(reply);
        return toResponse(saved, movie.getSlug(), accountId, false);
    }

    @Override
    @Transactional
    public void delete(String movieSlug, UUID commentId) {
        UUID accountId = JwtUserContext.getCurrentAccountId();
        Comment comment = findCommentForMovie(movieSlug, commentId);

        if (!comment.getAccountId().equals(accountId)) {
            JwtUserContext.verifyAdminRole();
        }
        List<Comment> replies = commentRepository.findByParentId(commentId);
        replies.forEach(reply -> commentReportRepository.deleteByCommentId(reply.getId()));
        commentRepository.deleteAll(replies);
        commentReportRepository.deleteByCommentId(commentId);
        commentRepository.delete(comment);
    }

    @Override
    @Transactional
    public void vote(String movieSlug, UUID commentId, boolean isUpvote) {
        UUID accountId = JwtUserContext.getCurrentAccountId(); // Require auth
        Movie movie = findMovie(movieSlug);
        Comment comment = commentRepository.findByIdForUpdate(commentId)
                .filter(candidate -> candidate.getMovieId().equals(movie.getId()))
                .orElseThrow(() -> new AppException(ErrorCode.COMMENT_NOT_FOUND));

        boolean removedUpvote = comment.getUpvoters().remove(accountId);
        boolean removedDownvote = comment.getDownvoters().remove(accountId);

        if (isUpvote) {
            if (!removedUpvote) comment.getUpvoters().add(accountId);
        } else {
            if (!removedDownvote) comment.getDownvoters().add(accountId);
        }

        comment.setUpvotes(comment.getUpvoters().size());
        comment.setDownvotes(comment.getDownvoters().size());

        commentRepository.save(comment);
    }

    @Override
    @Transactional
    public void report(String movieSlug, UUID commentId, String reason) {
        UUID accountId = JwtUserContext.getCurrentAccountId();
        findCommentForMovie(movieSlug, commentId);
        if (commentReportRepository.existsByCommentIdAndReporterAccountId(commentId, accountId)) {
            throw new AppException(ErrorCode.COMMENT_ALREADY_REPORTED);
        }
        CommentReport report = CommentReport.builder()
                .commentId(commentId)
                .reporterAccountId(accountId)
                .reason(reason == null ? "" : reason.trim())
                .status(ReportStatus.PENDING)
                .build();
        commentReportRepository.save(report);
    }

    // --- Moderation (admin) ---

    @Override
    @Transactional(readOnly = true)
    public List<CommentReportResponse> listReports() {
        JwtUserContext.verifyAdminRole();
        return commentReportRepository.findByStatusOrderByCreatedAtDesc(ReportStatus.PENDING).stream()
                .map(this::toReportResponse)
                .toList();
    }

    @Override
    @Transactional
    public void setHidden(UUID commentId, boolean hidden) {
        JwtUserContext.verifyAdminRole();
        Comment comment = commentRepository.findById(commentId)
                .orElseThrow(() -> new AppException(ErrorCode.COMMENT_NOT_FOUND));
        comment.setHidden(hidden);
        commentRepository.save(comment);
        auditService.log(JwtUserContext.getCurrentAccountIdOrNull(),
                hidden ? "COMMENT_HIDE" : "COMMENT_UNHIDE", "Comment",
                commentId.toString(), "Moderation action by admin");
        // Resolve any pending reports tied to this comment.
        commentReportRepository.findByCommentId(commentId).forEach(report -> {
            if (report.getStatus() == ReportStatus.PENDING) {
                report.setStatus(hidden ? ReportStatus.RESOLVED : ReportStatus.DISMISSED);
                commentReportRepository.save(report);
            }
        });
    }

    private String filterProfanity(String content) {
        // Naive regex over ML filter, add better filter when volume needs it.
        return content.replaceAll(PROFANITY_REGEX, "***").trim();
    }

    private CommentResponse toResponse(Comment comment, String movieSlug, UUID currentAccountId, boolean withReplies) {
        String authorName = resolveAuthorName(comment.getAccountId());
        boolean own = currentAccountId != null && currentAccountId.equals(comment.getAccountId());
        List<CommentResponse> replies = withReplies
                ? commentRepository.findByParentIdAndHiddenFalseOrderByCreatedAtAsc(comment.getId()).stream()
                        .map(reply -> toResponse(reply, movieSlug, currentAccountId, false))
                        .toList()
                : List.of();
        return new CommentResponse(comment.getId(), comment.getMovieId(), movieSlug, comment.getAccountId(),
                authorName, comment.getContent(), comment.getParentId(), comment.isHidden(),
                comment.getCreatedAt(), comment.getUpdatedAt(), own,
                comment.getUpvotes(), comment.getDownvotes(), replies);
    }

    private CommentReportResponse toReportResponse(CommentReport report) {
        Comment comment = commentRepository.findById(report.getCommentId()).orElse(null);
        return new CommentReportResponse(
                report.getId(),
                report.getCommentId(),
                comment != null ? comment.getContent() : "(đã xóa)",
                comment != null && comment.isHidden(),
                comment != null ? comment.getMovieId() : null,
                report.getReporterAccountId(),
                resolveAuthorName(report.getReporterAccountId()),
                report.getReason(),
                report.getStatus().name(),
                report.getCreatedAt());
    }

    private String resolveAuthorName(UUID accountId) {
        return userProfileRepository.findByAccountId(accountId)
                .map(UserProfile::getFullName)
                .filter(name -> name != null && !name.isBlank())
                .orElse(DEFAULT_AUTHOR_NAME);
    }

    private Movie findMovie(String slug) {
        return movieRepository.findBySlug(slug)
                .filter(Movie::isVisible)
                .orElseThrow(() -> new AppException(ErrorCode.MOVIE_NOT_FOUND));
    }

    private Comment findCommentForMovie(String movieSlug, UUID commentId) {
        Movie movie = findMovie(movieSlug);
        return commentRepository.findById(commentId)
                .filter(comment -> comment.getMovieId().equals(movie.getId()))
                .orElseThrow(() -> new AppException(ErrorCode.COMMENT_NOT_FOUND));
    }
}
