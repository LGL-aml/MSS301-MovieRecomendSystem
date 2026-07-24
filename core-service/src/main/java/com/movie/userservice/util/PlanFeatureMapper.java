package com.movie.userservice.util;

import com.movie.userservice.dto.response.PlanFeatureValueResponse;
import com.movie.userservice.entity.PlanFeature;
import com.movie.userservice.entity.SubscriptionPlan;
import com.movie.userservice.entity.SubscriptionPlanFeature;
import com.movie.userservice.enums.FeatureValueType;

import java.util.Comparator;
import java.util.List;

public final class PlanFeatureMapper {

    private PlanFeatureMapper() {
    }

    public static List<PlanFeatureValueResponse> toFeatureValues(SubscriptionPlan plan) {
        if (plan.getPlanFeatures() == null || plan.getPlanFeatures().isEmpty()) {
            return List.of();
        }
        return plan.getPlanFeatures().stream()
                .filter(pf -> pf.getFeature() != null && pf.getFeature().isActive())
                .sorted(Comparator.comparing(
                        pf -> pf.getFeature().getDisplayOrder() == null
                                ? 0
                                : pf.getFeature().getDisplayOrder()))
                .map(PlanFeatureMapper::toFeatureValue)
                .toList();
    }

    public static List<String> toFeatureLabels(List<PlanFeatureValueResponse> features) {
        return features.stream()
                .map(PlanFeatureMapper::toLabel)
                .toList();
    }

    public static PlanFeatureValueResponse toFeatureValue(SubscriptionPlanFeature pf) {
        PlanFeature feature = pf.getFeature();
        return PlanFeatureValueResponse.builder()
                .id(feature.getId() != null ? feature.getId().toString() : null)
                .code(feature.getCode())
                .name(feature.getName())
                .description(feature.getDescription())
                .valueType(feature.getValueType())
                .value(pf.getValue())
                .displayOrder(feature.getDisplayOrder())
                .build();
    }

    private static String toLabel(PlanFeatureValueResponse feature) {
        if (feature.getValueType() == FeatureValueType.BOOLEAN) {
            boolean enabled = Boolean.parseBoolean(feature.getValue());
            return enabled ? feature.getName() : "Không có " + feature.getName().toLowerCase();
        }
        if (feature.getValueType() == FeatureValueType.NUMBER) {
            if ("MAX_DEVICES".equalsIgnoreCase(feature.getCode())) {
                return feature.getValue() + " thiết bị đăng nhập";
            }
            if ("TV_SERIES".equalsIgnoreCase(feature.getCode())) {
                return feature.getValue() + "+ phim truyền hình";
            }
            return feature.getName() + ": " + feature.getValue();
        }
        if ("QUALITY".equalsIgnoreCase(feature.getCode())) {
            return mapQualityLabel(feature.getValue());
        }
        return feature.getName() + ": " + feature.getValue();
    }

    private static String mapQualityLabel(String value) {
        if (value == null) {
            return "Chất lượng xem";
        }
        return switch (value.toUpperCase()) {
            case "SD" -> "Chất lượng SD";
            case "HD" -> "Chất lượng HD";
            case "FULL_HD", "1080P", "1080" -> "Full HD";
            case "4K", "UHD" -> "Chất lượng 4K";
            default -> "Chất lượng " + value;
        };
    }
}
