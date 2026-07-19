package com.movie.userservice.service;

import com.movie.userservice.dto.response.CommentResponse;
import com.movie.userservice.entity.Comment;
import com.movie.userservice.entity.Movie;
import com.movie.userservice.entity.UserProfile;
import com.movie.userservice.exception.AppException;
import com.movie.userservice.exception.ErrorCode;
import com.movie.userservice.repository.CommentRepository;
import com.movie.userservice.repository.MovieRepository;
import com.movie.userservice.repository.UserProfileRepository;
import com.movie.userservice.util.JwtUserContext;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class CommentService {

    private static final String DEFAULT_AUTHOR_NAME = "LauPhim User";

    private final CommentRepository commentRepository;
    private final MovieRepository movieRepository;
    private final UserProfileRepository userProfileRepository;

    @Transactional(readOnly = true)
    public Page<CommentResponse> list(String movieSlug, Pageable pageable) {
        Movie movie = findMovie(movieSlug);
        UUID currentAccountId = JwtUserContext.getCurrentAccountIdOrNull();
        return commentRepository.findByMovieIdOrderByCreatedAtDesc(movie.getId(), pageable)
                .map(comment -> toResponse(comment, movie.getSlug(), currentAccountId));
    }

    @Transactional
    public CommentResponse create(String movieSlug, String content) {
        UUID accountId = JwtUserContext.getCurrentAccountId();
        Movie movie = findMovie(movieSlug);

        // Naive regex over ML filter, add better filter when volume needs it
        String filtered = content.replaceAll("(?i)(dm|clgt|vl|đm|vcl|địt|đụ|cặc|lồn)", "***");
        
        Comment comment = Comment.builder()
                .movieId(movie.getId())
                .accountId(accountId)
                .content(filtered.trim())
                .build();
        Comment saved = commentRepository.save(comment);
        return toResponse(saved, movie.getSlug(), accountId);
    }

    @Transactional
    public void delete(UUID commentId) {
        UUID accountId = JwtUserContext.getCurrentAccountId();
        Comment comment = commentRepository.findById(commentId)
                .orElseThrow(() -> new AppException(ErrorCode.COMMENT_NOT_FOUND));

        if (!comment.getAccountId().equals(accountId)) {
            JwtUserContext.verifyAdminRole();
        }
        commentRepository.delete(comment);
    }

    @Transactional
    public void vote(UUID commentId, boolean isUpvote) {
        UUID accountId = JwtUserContext.getCurrentAccountId(); // Require auth
        Comment comment = commentRepository.findById(commentId)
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

    private CommentResponse toResponse(Comment comment, String movieSlug, UUID currentAccountId) {
        String authorName = userProfileRepository.findByAccountId(comment.getAccountId())
                .map(UserProfile::getFullName)
                .filter(name -> name != null && !name.isBlank())
                .orElse(DEFAULT_AUTHOR_NAME);
        boolean own = currentAccountId != null && currentAccountId.equals(comment.getAccountId());
        return new CommentResponse(comment.getId(), comment.getMovieId(), movieSlug, comment.getAccountId(),
                authorName, comment.getContent(), comment.getCreatedAt(), comment.getUpdatedAt(), own,
                comment.getUpvotes(), comment.getDownvotes());
    }

    private Movie findMovie(String slug) {
        return movieRepository.findBySlug(slug)
                .filter(Movie::isVisible)
                .orElseThrow(() -> new AppException(ErrorCode.MOVIE_NOT_FOUND));
    }
}
