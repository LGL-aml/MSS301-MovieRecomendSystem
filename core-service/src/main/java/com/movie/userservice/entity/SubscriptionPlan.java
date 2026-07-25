package com.movie.userservice.entity;

import com.movie.userservice.enums.PlanTier;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Subscription product (e.g. VIP, Premium). Entitlements/features belong here.
 * Selling options (1 / 6 / 12 months + money) live on {@link SubscriptionPlanPrice}.
 */
@Entity
@Table(name = "subscription_plans")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SubscriptionPlan {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    /**
     * Stable product code (also exposed as API {@code slug} for clients).
     * Examples: {@code free}, {@code vip}, {@code premium}.
     */
    @Column(nullable = false, unique = true, length = 50)
    private String slug;

    @Column(nullable = false, length = 100)
    private String name;

    /** Logical tier for comparison / entitlement grouping (FREE / VIP / PREMIUM). */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20, columnDefinition = "varchar(20) default 'VIP'")
    @Builder.Default
    private PlanTier tier = PlanTier.VIP;

    @Column(columnDefinition = "TEXT")
    private String description;

    /**
     * When false, plan is shown for comparison (e.g. Free) but cannot be purchased.
     */
    @Column(name = "is_purchasable", nullable = false, columnDefinition = "boolean default true")
    @Builder.Default
    private boolean isPurchasable = true;

    @Column(name = "is_active", nullable = false, columnDefinition = "boolean default true")
    @Builder.Default
    private boolean isActive = true;

    @Column(name = "display_order", nullable = false, columnDefinition = "integer default 0")
    @Builder.Default
    private Integer displayOrder = 0;

    /**
     * Use {@link Set} (not List/bag) so Hibernate can fetch features + prices together
     * without MultipleBagFetchException.
     */
    @OneToMany(mappedBy = "plan", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id ASC")
    @Builder.Default
    private Set<SubscriptionPlanFeature> planFeatures = new LinkedHashSet<>();

    @OneToMany(mappedBy = "plan", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("durationMonths ASC")
    @Builder.Default
    private Set<SubscriptionPlanPrice> prices = new LinkedHashSet<>();

    /** Movies this plan is allowed to unlock (N-N). Inverse side of Movie.allowedPlans. */
    @ManyToMany(mappedBy = "allowedPlans")
    @Builder.Default
    private Set<Movie> movies = new HashSet<>();

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    /** Alias for product code — matches enterprise schema naming. */
    public String getCode() {
        return slug;
    }

    public void setCode(String code) {
        this.slug = code;
    }

    public void clearPlanFeatures() {
        planFeatures.clear();
    }

    public void addPlanFeature(SubscriptionPlanFeature planFeature) {
        planFeatures.add(planFeature);
        planFeature.setPlan(this);
    }

    public void addPrice(SubscriptionPlanPrice price) {
        prices.add(price);
        price.setPlan(this);
    }
}
