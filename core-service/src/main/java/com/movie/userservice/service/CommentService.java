package com.movie.userservice.service;

import com.movie.userservice.dto.response.CommentReportResponse;
import com.movie.userservice.dto.response.CommentResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.UUID;

public interface CommentService {

    Page<CommentResponse> list(String movieSlug, Pageable pageable);

    CommentResponse create(String movieSlug, String content);

    CommentResponse reply(String movieSlug, UUID parentId, String content);

    void delete(String movieSlug, UUID commentId);

    void vote(String movieSlug, UUID commentId, boolean isUpvote);

    void report(String movieSlug, UUID commentId, String reason);

    List<CommentReportResponse> listReports();

    void setHidden(UUID commentId, boolean hidden);
}
