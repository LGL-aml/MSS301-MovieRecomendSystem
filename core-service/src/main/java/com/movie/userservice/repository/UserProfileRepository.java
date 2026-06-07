package com.movie.userservice.repository;

import com.movie.userservice.entity.UserProfile;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface UserProfileRepository extends JpaRepository<UserProfile, UUID> {
    Optional<UserProfile> findByAccountId(UUID accountId);
    Optional<UserProfile> findByEmail(String email);
    boolean existsByAccountId(UUID accountId);
    boolean existsByEmail(String email);

    @Query("SELECT u FROM UserProfile u WHERE LOWER(u.fullName) LIKE LOWER(CONCAT('%', :keyword, '%')) OR LOWER(u.email) LIKE LOWER(CONCAT('%', :keyword, '%'))")
    Page<UserProfile> searchByKeyword(@Param("keyword") String keyword, Pageable pageable);
}
