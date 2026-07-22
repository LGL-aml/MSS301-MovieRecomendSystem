package com.movie.userservice.repository;

import com.movie.userservice.entity.ApiSource;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface ApiSourceRepository extends JpaRepository<ApiSource, UUID> {
    Optional<ApiSource> findByCode(String code);

    @Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select source from ApiSource source where source.id = :id")
    Optional<ApiSource> findByIdForUpdate(@Param("id") UUID id);
}
