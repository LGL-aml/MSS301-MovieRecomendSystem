package com.movie.userservice.repository;

import com.movie.userservice.entity.MovieCategory;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface MovieCategoryRepository extends JpaRepository<MovieCategory, UUID> {
    Optional<MovieCategory> findBySlug(String slug);
    List<MovieCategory> findAllByOrderByNameAsc();
}
