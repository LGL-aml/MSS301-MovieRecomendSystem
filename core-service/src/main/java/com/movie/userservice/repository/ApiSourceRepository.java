package com.movie.userservice.repository;

import com.movie.userservice.entity.ApiSource;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface ApiSourceRepository extends JpaRepository<ApiSource, UUID> {
    Optional<ApiSource> findByCode(String code);
}
