package com.movie.userservice.repository;

import com.movie.userservice.entity.AccountAppeal;
import com.movie.userservice.enums.AppealStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface AccountAppealRepository extends JpaRepository<AccountAppeal, UUID> {

    List<AccountAppeal> findByAccountIdOrderByCreatedAtDesc(UUID accountId);

    Optional<AccountAppeal> findFirstByAccountIdAndStatus(UUID accountId, AppealStatus status);

    boolean existsByAccountIdAndStatus(UUID accountId, AppealStatus status);

    long countByStatus(AppealStatus status);

    Page<AccountAppeal> findByStatusOrderByCreatedAtAsc(AppealStatus status, Pageable pageable);

    Page<AccountAppeal> findAllByOrderByCreatedAtDesc(Pageable pageable);
}
