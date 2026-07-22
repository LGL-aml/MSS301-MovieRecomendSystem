package com.movie.userservice.repository;

import com.movie.userservice.entity.Comment;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;

import java.util.List;
import java.util.UUID;
import java.util.Optional;

public interface CommentRepository extends JpaRepository<Comment, UUID> {
    Page<Comment> findByMovieIdOrderByCreatedAtDesc(UUID movieId, Pageable pageable);

    Page<Comment> findByMovieIdAndParentIdIsNullAndHiddenFalseOrderByCreatedAtDesc(UUID movieId, Pageable pageable);

    List<Comment> findByParentIdAndHiddenFalseOrderByCreatedAtAsc(UUID parentId);

    List<Comment> findByParentId(UUID parentId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM Comment c WHERE c.id = :id")
    Optional<Comment> findByIdForUpdate(@Param("id") UUID id);

    long countByMovieId(UUID movieId);
}
