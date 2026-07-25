package com.movie.userservice.repository;

import com.movie.userservice.enums.UserRole;
import com.movie.userservice.enums.UserStatus;
import com.movie.userservice.entity.UserProfile;
import com.movie.userservice.dto.response.UserStatusCountProjection;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.LockModeType;

@Repository
public interface UserProfileRepository extends JpaRepository<UserProfile, UUID> {
    Optional<UserProfile> findByAccountId(UUID accountId);
    List<UserProfile> findAllByAccountIdIn(Collection<UUID> accountIds);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT u FROM UserProfile u WHERE u.accountId = :accountId")
    Optional<UserProfile> lockByAccountId(@Param("accountId") UUID accountId);
    Optional<UserProfile> findByEmail(String email);
    boolean existsByAccountId(UUID accountId);
    boolean existsByEmail(String email);
    long countByStatus(com.movie.userservice.enums.UserStatus status);

    @Query("""
            SELECT u FROM UserProfile u
            WHERE (:keyword = '' OR LOWER(COALESCE(u.fullName, '')) LIKE LOWER(CONCAT('%', :keyword, '%'))
                   OR LOWER(u.email) LIKE LOWER(CONCAT('%', :keyword, '%')))
              AND (:status IS NULL OR u.status = :status)
              AND (:excludeRole IS NULL OR u.role IS NULL OR u.role <> :excludeRole)
            """)
    Page<UserProfile> findForAdmin(
            @Param("keyword") String keyword,
            @Param("status") UserStatus status,
            @Param("excludeRole") UserRole excludeRole,
            Pageable pageable
    );

    @Query("SELECT u FROM UserProfile u WHERE LOWER(u.fullName) LIKE LOWER(CONCAT('%', :keyword, '%')) OR LOWER(u.email) LIKE LOWER(CONCAT('%', :keyword, '%'))")
    Page<UserProfile> searchByKeyword(@Param("keyword") String keyword, Pageable pageable);

    @Query("SELECT u.status AS status, COUNT(u) AS count FROM UserProfile u GROUP BY u.status")
    java.util.List<UserStatusCountProjection> countGroupedByStatus();
}
