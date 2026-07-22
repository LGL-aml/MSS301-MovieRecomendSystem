package com.movie.userservice.repository;

import com.movie.userservice.entity.EditorialPlacement;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

public interface EditorialPlacementRepository extends JpaRepository<EditorialPlacement, UUID> {

    List<EditorialPlacement> findByPlacementTypeAndPlacementKeyOrderByPositionAsc(String placementType, String placementKey);

    @Query("""
            select p from EditorialPlacement p
            where p.placementType = :type and p.placementKey = :key and p.enabled = true
              and (p.startAt is null or p.startAt <= :now)
              and (p.endAt is null or p.endAt > :now)
            order by p.position asc, p.updatedAt desc
            """)
    List<EditorialPlacement> findEffective(
            @Param("type") String type,
            @Param("key") String key,
            @Param("now") LocalDateTime now
    );
}
