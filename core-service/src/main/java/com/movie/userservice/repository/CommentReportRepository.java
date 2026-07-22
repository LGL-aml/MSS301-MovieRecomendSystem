package com.movie.userservice.repository;

import com.movie.userservice.entity.CommentReport;
import com.movie.userservice.enums.ReportStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface CommentReportRepository extends JpaRepository<CommentReport, UUID> {
    boolean existsByCommentIdAndReporterAccountId(UUID commentId, UUID reporterAccountId);

    List<CommentReport> findByStatusOrderByCreatedAtDesc(ReportStatus status);

    List<CommentReport> findByCommentId(UUID commentId);

    void deleteByCommentId(UUID commentId);
}
