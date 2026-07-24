package com.movie.userservice.config;

import com.movie.userservice.constant.PlanFeatureCodes;
import com.movie.userservice.entity.PlanFeature;
import com.movie.userservice.entity.SubscriptionPlan;
import com.movie.userservice.entity.SubscriptionPlanFeature;
import com.movie.userservice.enums.FeatureValueType;
import com.movie.userservice.enums.PlanTier;
import com.movie.userservice.repository.PlanFeatureRepository;
import com.movie.userservice.repository.SubscriptionPlanRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Seeds feature catalog + default plans (including Free) and plan↔feature values.
 * Existing rows are never overwritten so admin edits survive restarts.
 */
@Component
@Order(1)
@RequiredArgsConstructor
@Slf4j
public class SubscriptionPlanSeeder implements ApplicationRunner {

    private final SubscriptionPlanRepository planRepository;
    private final PlanFeatureRepository featureRepository;

    private record FeatureSeed(
            String code,
            String name,
            String description,
            FeatureValueType valueType,
            int displayOrder
    ) {}

    private record PlanSeed(
            String name,
            String slug,
            PlanTier tier,
            int durationMonths,
            long price,
            long originalPrice,
            String description,
            int displayOrder,
            boolean active,
            boolean purchasable,
            Map<String, String> featureValues
    ) {}

    private static final List<FeatureSeed> FEATURES = List.of(
            new FeatureSeed(PlanFeatureCodes.MAX_DEVICES, "Số thiết bị đăng nhập",
                    "Số thiết bị tối đa được đăng nhập cùng lúc", FeatureValueType.NUMBER, 10),
            new FeatureSeed(PlanFeatureCodes.NO_ADS, "Không quảng cáo",
                    "Xem không bị xen quảng cáo", FeatureValueType.BOOLEAN, 20),
            new FeatureSeed(PlanFeatureCodes.ASIAN_LIBRARY, "Kho phim Châu Á",
                    "Truy cập kho phim Châu Á", FeatureValueType.BOOLEAN, 30),
            new FeatureSeed(PlanFeatureCodes.EUROPE_LIBRARY, "Kho phim Châu Âu",
                    "Truy cập kho phim Châu Âu", FeatureValueType.BOOLEAN, 40),
            new FeatureSeed(PlanFeatureCodes.INTL_CINEMA, "Phim điện ảnh quốc tế chọn lọc",
                    "Phim điện ảnh quốc tế chọn lọc", FeatureValueType.BOOLEAN, 50),
            new FeatureSeed(PlanFeatureCodes.TV_SERIES, "Phim truyền hình",
                    "Số lượng / quyền xem phim truyền hình", FeatureValueType.NUMBER, 60),
            new FeatureSeed(PlanFeatureCodes.VN_CINEMA, "Kho phim điện ảnh Việt",
                    "Truy cập kho phim điện ảnh Việt Nam", FeatureValueType.BOOLEAN, 70),
            new FeatureSeed(PlanFeatureCodes.QUALITY, "Chất lượng xem",
                    "Độ phân giải tối đa (SD / HD / FULL_HD / 4K)", FeatureValueType.STRING, 80),
            new FeatureSeed(PlanFeatureCodes.SUBTITLE, "Phụ đề",
                    "Hỗ trợ phụ đề", FeatureValueType.BOOLEAN, 90),
            new FeatureSeed(PlanFeatureCodes.DUBBING, "Thuyết minh",
                    "Hỗ trợ thuyết minh", FeatureValueType.BOOLEAN, 100)
    );

    private static Map<String, String> freeFeatures() {
        Map<String, String> m = new LinkedHashMap<>();
        m.put(PlanFeatureCodes.MAX_DEVICES, "1");
        m.put(PlanFeatureCodes.NO_ADS, "false");
        m.put(PlanFeatureCodes.ASIAN_LIBRARY, "false");
        m.put(PlanFeatureCodes.EUROPE_LIBRARY, "false");
        m.put(PlanFeatureCodes.INTL_CINEMA, "false");
        m.put(PlanFeatureCodes.TV_SERIES, "2");
        m.put(PlanFeatureCodes.VN_CINEMA, "false");
        m.put(PlanFeatureCodes.QUALITY, "SD");
        m.put(PlanFeatureCodes.SUBTITLE, "true");
        m.put(PlanFeatureCodes.DUBBING, "false");
        return m;
    }

    private static Map<String, String> vipFeatures() {
        Map<String, String> m = new LinkedHashMap<>();
        m.put(PlanFeatureCodes.MAX_DEVICES, "3");
        m.put(PlanFeatureCodes.NO_ADS, "true");
        m.put(PlanFeatureCodes.ASIAN_LIBRARY, "true");
        m.put(PlanFeatureCodes.EUROPE_LIBRARY, "true");
        m.put(PlanFeatureCodes.INTL_CINEMA, "true");
        m.put(PlanFeatureCodes.TV_SERIES, "100");
        m.put(PlanFeatureCodes.VN_CINEMA, "false");
        m.put(PlanFeatureCodes.QUALITY, "FULL_HD");
        m.put(PlanFeatureCodes.SUBTITLE, "true");
        m.put(PlanFeatureCodes.DUBBING, "true");
        return m;
    }

    private static Map<String, String> premiumFeatures() {
        Map<String, String> m = new LinkedHashMap<>(vipFeatures());
        m.put(PlanFeatureCodes.MAX_DEVICES, "5");
        m.put(PlanFeatureCodes.VN_CINEMA, "true");
        return m;
    }

    private static final List<PlanSeed> PLANS = List.of(
            new PlanSeed("Free", "free", PlanTier.FREE, 1, 0, 0,
                    "Gói miễn phí — xem thử phim bộ (tối đa 2 tập), có quảng cáo",
                    1, true, false, freeFeatures()),
            new PlanSeed("VIP 1 Tháng", "vip-1-month", PlanTier.VIP, 1, 39_000, 39_000,
                    "Gói VIP theo tháng", 10, true, true, vipFeatures()),
            new PlanSeed("VIP 6 Tháng", "vip-6-months", PlanTier.VIP, 6, 210_600, 234_000,
                    "Gói VIP 6 tháng — tiết kiệm 10%", 11, true, true, vipFeatures()),
            new PlanSeed("VIP 1 Năm", "vip-1-year", PlanTier.VIP, 12, 374_400, 468_000,
                    "Gói VIP 12 tháng — tiết kiệm 20%", 12, true, true, vipFeatures()),
            new PlanSeed("Premium 1 Tháng", "premium-1-month", PlanTier.PREMIUM, 1, 69_000, 69_000,
                    "Gói Premium theo tháng — kho phim đầy đủ", 20, true, true, premiumFeatures()),
            new PlanSeed("Premium 6 Tháng", "premium-6-months", PlanTier.PREMIUM, 6, 372_600, 414_000,
                    "Gói Premium 6 tháng — tiết kiệm 10%", 21, true, true, premiumFeatures()),
            new PlanSeed("Premium 1 Năm", "premium-1-year", PlanTier.PREMIUM, 12, 662_400, 828_000,
                    "Gói Premium 12 tháng — tiết kiệm 20%", 22, true, true, premiumFeatures())
    );

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        Map<String, PlanFeature> featuresByCode = seedFeatures();
        int createdPlans = 0;
        int linkedFeatures = 0;

        for (PlanSeed seed : PLANS) {
            SubscriptionPlan plan = planRepository.findBySlug(seed.slug()).orElse(null);
            if (plan == null) {
                plan = new SubscriptionPlan();
                plan.setName(seed.name());
                plan.setSlug(seed.slug());
                plan.setTier(seed.tier());
                plan.setDurationMonths(seed.durationMonths());
                plan.setPrice(BigDecimal.valueOf(seed.price()));
                plan.setOriginalPrice(BigDecimal.valueOf(seed.originalPrice()));
                plan.setCurrency("VND");
                plan.setDescription(seed.description());
                plan.setActive(seed.active());
                plan.setPurchasable(seed.purchasable());
                plan.setDisplayOrder(seed.displayOrder());
                plan = planRepository.save(plan);
                createdPlans++;
                log.info("Seeded subscription plan {}", seed.slug());
            } else {
                // Backfill / correct tier & purchasable for rows created before this redesign
                boolean dirty = false;
                PlanTier expectedTier = inferTier(plan.getSlug(), seed.tier());
                if (plan.getTier() == null || plan.getTier() != expectedTier) {
                    plan.setTier(expectedTier);
                    dirty = true;
                }
                if (seed.tier() == PlanTier.FREE && plan.isPurchasable()) {
                    plan.setPurchasable(false);
                    dirty = true;
                }
                if (dirty) {
                    plan = planRepository.save(plan);
                    log.info("Corrected subscription plan {} tier={}", seed.slug(), expectedTier);
                }
            }

            linkedFeatures += ensurePlanFeatures(plan, seed.featureValues(), featuresByCode);
        }

        log.info("Subscription seed complete ({} new plans, {} feature links).", createdPlans, linkedFeatures);
    }

    private Map<String, PlanFeature> seedFeatures() {
        Map<String, PlanFeature> byCode = new LinkedHashMap<>();
        for (FeatureSeed seed : FEATURES) {
            PlanFeature feature = featureRepository.findByCode(seed.code()).orElse(null);
            if (feature == null) {
                feature = PlanFeature.builder()
                        .code(seed.code())
                        .name(seed.name())
                        .description(seed.description())
                        .valueType(seed.valueType())
                        .displayOrder(seed.displayOrder())
                        .isActive(true)
                        .build();
                feature = featureRepository.save(feature);
                log.info("Seeded plan feature {}", seed.code());
            }
            byCode.put(seed.code(), feature);
        }
        return byCode;
    }

    private int ensurePlanFeatures(
            SubscriptionPlan plan,
            Map<String, String> values,
            Map<String, PlanFeature> featuresByCode) {
        int created = 0;
        // Reload with collection if needed
        SubscriptionPlan managed = planRepository.findWithFeaturesById(plan.getId()).orElse(plan);
        for (Map.Entry<String, String> entry : values.entrySet()) {
            PlanFeature feature = featuresByCode.get(entry.getKey());
            if (feature == null) {
                continue;
            }
            boolean exists = managed.getPlanFeatures().stream()
                    .anyMatch(pf -> pf.getFeature() != null
                            && entry.getKey().equalsIgnoreCase(pf.getFeature().getCode()));
            if (exists) {
                continue;
            }
            SubscriptionPlanFeature link = SubscriptionPlanFeature.builder()
                    .feature(feature)
                    .value(entry.getValue())
                    .build();
            managed.addPlanFeature(link);
            created++;
        }
        if (created > 0) {
            planRepository.save(managed);
        }
        return created;
    }

    private static PlanTier inferTier(String slug, PlanTier fallback) {
        if (slug == null) {
            return fallback;
        }
        String normalized = slug.toLowerCase(Locale.ROOT);
        if (normalized.startsWith("premium")) {
            return PlanTier.PREMIUM;
        }
        if (normalized.startsWith("vip")) {
            return PlanTier.VIP;
        }
        if (normalized.startsWith("free")) {
            return PlanTier.FREE;
        }
        return fallback;
    }
}
