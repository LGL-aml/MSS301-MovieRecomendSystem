package com.movie.userservice.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.UUID;

/**
 * Join entity for Plan ↔ Feature (N-N) with a per-plan {@code value}.
 * Example: VIP + MAX_DEVICES → "3", VIP + QUALITY → "FULL_HD".
 */
@Entity
@Table(
        name = "subscription_plan_features",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_plan_feature",
                columnNames = {"plan_id", "feature_id"}
        )
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SubscriptionPlanFeature {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "plan_id", nullable = false)
    private SubscriptionPlan plan;

    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "feature_id", nullable = false)
    private PlanFeature feature;

    /** Stored as string; interpret via {@link PlanFeature#getValueType()}. */
    @Column(nullable = false, length = 100)
    private String value;
}
