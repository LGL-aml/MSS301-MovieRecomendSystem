package com.movie.userservice.repository;

import com.movie.userservice.entity.Comment;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface CommentRepository extends JpaRepository<Comment, UUID> {
    Page<Comment> findByMovieIdOrderByCreatedAtDesc(UUID movieId, Pageable pageable);

    Page<Comment> findByMovieIdAndParentIdIsNullAndHiddenFalseOrderByCreatedAtDesc(UUID movieId, Pageable pageable);

    List<Comment> findByParentIdAndHiddenFalseOrderByCreatedAtAsc(UUID parentId);

    long countByMovieId(UUID movieId);
}
