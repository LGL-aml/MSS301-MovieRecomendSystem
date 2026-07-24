package com.movie.userservice.repository;

import com.movie.userservice.entity.Movie;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.Optional;
import java.util.UUID;
import java.util.List;
import java.time.LocalDateTime;
import com.movie.userservice.enums.ContentLifecycleStatus;

@Repository
public interface MovieRepository extends JpaRepository<Movie, UUID>, JpaSpecificationExecutor<Movie> {

    @EntityGraph(attributePaths = {"categories", "countries"})
    @Query("select distinct m from Movie m where m.id = :id")
    Optional<Movie> findSearchDocumentById(@Param("id") UUID id);

    @EntityGraph(attributePaths = {"categories", "countries"})
    @Query("select distinct m from Movie m order by m.id")
    List<Movie> findAllSearchDocuments();

    @EntityGraph(attributePaths = {"categories", "countries"})
    List<Movie> findAllBySlugInAndIsVisibleTrue(Collection<String> slugs);

    @EntityGraph(attributePaths = {"categories", "countries"})
    Page<Movie> findAllByIsFeaturedTrueAndIsVisibleTrueOrderByDisplayOrderDescPopularityScoreDesc(Pageable pageable);

    @EntityGraph(attributePaths = {"categories", "countries"})
    Page<Movie> findAllByIsHotTrueAndIsVisibleTrueOrderByDisplayOrderDescPopularityScoreDesc(Pageable pageable);

    @EntityGraph(attributePaths = {"categories", "countries"})
    Page<Movie> findAllByIsVisibleTrueOrderByReleaseRankDesc(Pageable pageable);

    @EntityGraph(attributePaths = {"categories", "countries"})
    Page<Movie> findAllByIsVisibleTrueOrderByPopularityScoreDescReleaseRankDesc(Pageable pageable);

    /**
     * Editorial ordering for the home hero. Admin-curated featured titles win,
     * hot titles fill the remaining slots, then catalog popularity provides a
     * deterministic fallback so the hero never depends on hardcoded slugs.
     */
    @Query("""
            select m from Movie m
            where m.isVisible = true
            order by
                case when m.isFeatured = true then 0
                     when m.isHot = true then 1
                     else 2 end,
                m.displayOrder desc,
                m.popularityScore desc,
                m.releaseRank desc
            """)
    Page<Movie> findHomeHeroMovies(Pageable pageable);

    @EntityGraph(attributePaths = {"categories", "countries"})
    Page<Movie> findByCountriesSlugAndIsVisibleTrueOrderByPopularityScoreDescReleaseRankDesc(String countrySlug, Pageable pageable);

    @EntityGraph(attributePaths = {"categories", "countries"})
    Page<Movie> findByCategoriesSlugAndIsVisibleTrueOrderByPopularityScoreDescReleaseRankDesc(String categorySlug, Pageable pageable);

    @EntityGraph(attributePaths = {"categories", "countries"})
    Page<Movie> findByCategoriesSlugInAndIsVisibleTrueOrderByPopularityScoreDescReleaseRankDesc(Collection<String> categorySlugs, Pageable pageable);

    @EntityGraph(attributePaths = {"categories", "countries"})
    Optional<Movie> findBySlug(String slug);

    boolean existsBySlug(String slug);

    long countByIsVisibleTrue();
    long countByIsVisibleFalse();
    long countByIsFeaturedTrue();
    long countByIsHotTrue();

    @EntityGraph(attributePaths = {"categories", "countries"})
    Page<Movie> findByTmdbTypeAndIsVisibleTrueOrderByPopularityScoreDescReleaseRankDesc(String tmdbType, Pageable pageable);

    @EntityGraph(attributePaths = {"categories", "countries"})
    @Query(
            value = """
                    select distinct m from Movie m
                    where m.isVisible = true and (
                       lower(m.name) like lower(concat('%', :keyword, '%'))
                       or lower(m.originName) like lower(concat('%', :keyword, '%'))
                       or lower(m.localTitle) like lower(concat('%', :keyword, '%'))
                       or lower(coalesce(m.content, '')) like lower(concat('%', :keyword, '%'))
                       or exists (
                            select 1 from m.categories c
                            where lower(c.name) like lower(concat('%', :keyword, '%'))
                               or lower(c.slug) like lower(concat('%', :keyword, '%'))
                       )
                       or exists (
                            select 1 from m.countries c
                            where lower(c.name) like lower(concat('%', :keyword, '%'))
                               or lower(c.slug) like lower(concat('%', :keyword, '%'))
                       )
                    )
                    order by m.popularityScore desc, m.releaseRank desc
                    """,
            countQuery = """
                    select count(distinct m.id) from Movie m
                    where m.isVisible = true and (
                       lower(m.name) like lower(concat('%', :keyword, '%'))
                       or lower(m.originName) like lower(concat('%', :keyword, '%'))
                       or lower(m.localTitle) like lower(concat('%', :keyword, '%'))
                       or lower(coalesce(m.content, '')) like lower(concat('%', :keyword, '%'))
                       or exists (
                            select 1 from m.categories c
                            where lower(c.name) like lower(concat('%', :keyword, '%'))
                               or lower(c.slug) like lower(concat('%', :keyword, '%'))
                       )
                       or exists (
                            select 1 from m.countries c
                            where lower(c.name) like lower(concat('%', :keyword, '%'))
                               or lower(c.slug) like lower(concat('%', :keyword, '%'))
                       )
                    )
                    """
    )
    Page<Movie> searchCatalog(@Param("keyword") String keyword, Pageable pageable);

    @EntityGraph(attributePaths = {"categories", "countries"})
    @Query(
            value = """
                    select distinct m from Movie m
                    where :keyword = ''
                       or lower(m.name) like lower(concat('%', :keyword, '%'))
                       or lower(m.originName) like lower(concat('%', :keyword, '%'))
                       or lower(coalesce(m.content, '')) like lower(concat('%', :keyword, '%'))
                    """,
            countQuery = """
                    select count(distinct m.id) from Movie m
                    where :keyword = ''
                       or lower(m.name) like lower(concat('%', :keyword, '%'))
                       or lower(m.originName) like lower(concat('%', :keyword, '%'))
                       or lower(coalesce(m.content, '')) like lower(concat('%', :keyword, '%'))
                    """
    )
    Page<Movie> searchAdminMovies(@Param("keyword") String keyword, Pageable pageable);

    @EntityGraph(attributePaths = {"categories", "countries"})
    Page<Movie> findDistinctByCategoriesSlugInAndSlugNotAndIsVisibleTrueOrderByPopularityScoreDescReleaseRankDesc(
            Collection<String> categorySlugs,
            String slug,
            Pageable pageable
    );

    @Query("select count(m.id) from Movie m join m.categories c where c.slug = :categorySlug")
    long countByCategorySlug(@Param("categorySlug") String categorySlug);

    List<Movie> findByLifecycleStatusAndAvailabilityStartAtLessThanEqual(
            ContentLifecycleStatus lifecycleStatus, LocalDateTime now);

    List<Movie> findByIsVisibleTrueAndAvailabilityEndAtLessThanEqual(LocalDateTime now);

    @Query("""
            select case when count(p) > 0 then true else false end
            from Movie m join m.allowedPlans p
            where m.id = :movieId
            """)
    boolean hasAllowedPlans(@Param("movieId") UUID movieId);

    @Query("""
            select case when count(p) > 0 then true else false end
            from Movie m join m.allowedPlans p
            where m.id = :movieId and p.id = :planId
            """)
    boolean isAllowedForPlan(@Param("movieId") UUID movieId, @Param("planId") UUID planId);

    @EntityGraph(attributePaths = {"allowedPlans"})
    @Query("select m from Movie m where m.id = :id")
    Optional<Movie> findByIdWithAllowedPlans(@Param("id") UUID id);
}
