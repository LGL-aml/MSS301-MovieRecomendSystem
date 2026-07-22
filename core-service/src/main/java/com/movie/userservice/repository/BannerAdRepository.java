package com.movie.userservice.repository;

import com.movie.userservice.entity.BannerAd;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface BannerAdRepository extends JpaRepository<BannerAd, UUID> {
    
    @Query("SELECT b FROM BannerAd b WHERE b.isActive = true " +
           "AND (b.startDate IS NULL OR b.startDate <= CURRENT_TIMESTAMP) " +
           "AND (b.endDate IS NULL OR b.endDate >= CURRENT_TIMESTAMP)")
    List<BannerAd> findActiveBanners();
}
