package com.movie.userservice.repository;

import com.movie.userservice.entity.MovieCountry;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface MovieCountryRepository extends JpaRepository<MovieCountry, UUID> {
    Optional<MovieCountry> findBySlug(String slug);
    List<MovieCountry> findAllByOrderByNameAsc();
}
