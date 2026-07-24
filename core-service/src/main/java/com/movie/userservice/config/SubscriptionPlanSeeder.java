package com.movie.userservice.config;

import com.movie.userservice.constant.PlanFeatureCodes;
import com.movie.userservice.entity.PaymentTransaction;
import com.movie.userservice.entity.PlanFeature;
import com.movie.userservice.entity.SubscriptionPlan;
import com.movie.userservice.entity.SubscriptionPlanFeature;
import com.movie.userservice.entity.SubscriptionPlanPrice;
import com.movie.userservice.entity.UserSubscription;
import com.movie.userservice.enums.FeatureValueType;
import com.movie.userservice.enums.PlanTier;
import com.movie.userservice.repository.PaymentTransactionRepository;
import com.movie.userservice.repository.PlanFeatureRepository;
import com.movie.userservice.repository.SubscriptionPlanPriceRepository;
import com.movie.userservice.repository.SubscriptionPlanRepository;
import com.movie.userservice.repository.UserSubscriptionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Seeds feature catalog + product plans (Free / VIP / Premium) and independent price options.
 * Existing rows are never overwritten so admin edits survive restarts.
 * Legacy duration-as-plan rows (vip-1-month, …) are consolidated into product + price.
 */
@Component
@Order(1)
@RequiredArgsConstructor
@Slf4j
public class SubscriptionPlanSeeder implements ApplicationRunner {

    private final SubscriptionPlanRepository planRepository;
    private final SubscriptionPlanPriceRepository priceRepository;
    private final PlanFeatureRepository featureRepository;
    private final UserSubscriptionRepository subscriptionRepository;
    private final PaymentTransactionRepository paymentTransactionRepository;

    private record FeatureSeed(
            String code,
            String name,
            String description,
            FeatureValueType valueType,
            int displayOrder
    ) {}

    private record PriceSeed(
            int durationMonths,
            long price,
            long originalPrice,
            Integer discountPercent
    ) {}

    private record PlanSeed(
            String name,
            String slug,
            PlanTier tier,
            String description,
            int displayOrder,
            boolean active,
            boolean purchasable,
            Map<String, String> featureValues,
            List<PriceSeed> prices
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
            new PlanSeed("Free", "free", PlanTier.FREE,
                    "Gói miễn phí — xem thử phim bộ (tối đa 2 tập), có quảng cáo",
                    1, true, false, freeFeatures(), List.of()),
            new PlanSeed("VIP", "vip", PlanTier.VIP,
                    "Gói VIP — Full HD, không quảng cáo, 3 thiết bị",
                    10, true, true, vipFeatures(), List.of(
                    new PriceSeed(1, 39_000, 39_000, null),
                    new PriceSeed(6, 210_600, 234_000, 10),
                    new PriceSeed(12, 374_400, 468_000, 20)
            )),
            new PlanSeed("Premium", "premium", PlanTier.PREMIUM,
                    "Gói Premium — kho phim đầy đủ, 5 thiết bị",
                    20, true, true, premiumFeatures(), List.of(
                    new PriceSeed(1, 69_000, 69_000, null),
                    new PriceSeed(6, 372_600, 414_000, 10),
                    new PriceSeed(12, 662_400, 828_000, 20)
            ))
    );

    private static final Map<String, String> LEGACY_SLUG_TO_PRODUCT = Map.ofEntries(
            Map.entry("vip-1-month", "vip"),
            Map.entry("vip-6-months", "vip"),
            Map.entry("vip-1-year", "vip"),
            Map.entry("premium-1-month", "premium"),
            Map.entry("premium-6-months", "premium"),
            Map.entry("premium-1-year", "premium"),
            Map.entry("1-month", "premium"),
            Map.entry("3-months", "premium"),
            Map.entry("6-months", "premium"),
            Map.entry("1-year", "premium")
    );

    private static final Map<String, Integer> LEGACY_SLUG_TO_MONTHS = Map.ofEntries(
            Map.entry("vip-1-month", 1),
            Map.entry("vip-6-months", 6),
            Map.entry("vip-1-year", 12),
            Map.entry("premium-1-month", 1),
            Map.entry("premium-6-months", 6),
            Map.entry("premium-1-year", 12),
            Map.entry("1-month", 1),
            Map.entry("3-months", 3),
            Map.entry("6-months", 6),
            Map.entry("1-year", 12)
    );

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        Map<String, PlanFeature> featuresByCode = seedFeatures();
        Map<String, SubscriptionPlan> productsBySlug = new LinkedHashMap<>();
        int createdPlans = 0;
        int linkedFeatures = 0;
        int createdPrices = 0;

        for (PlanSeed seed : PLANS) {
            SubscriptionPlan plan = planRepository.findBySlug(seed.slug()).orElse(null);
            if (plan == null) {
                plan = new SubscriptionPlan();
                plan.setName(seed.name());
                plan.setSlug(seed.slug());
                plan.setTier(seed.tier());
                plan.setDescription(seed.description());
                plan.setActive(seed.active());
                plan.setPurchasable(seed.purchasable());
                plan.setDisplayOrder(seed.displayOrder());
                plan = planRepository.save(plan);
                createdPlans++;
                log.info("Seeded subscription plan product {}", seed.slug());
            } else {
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
            createdPrices += ensurePrices(plan, seed.prices());
            productsBySlug.put(seed.slug(), plan);
        }

        consolidateLegacyPlans(productsBySlug);

        log.info("Subscription seed complete ({} new plans, {} feature links, {} prices).",
                createdPlans, linkedFeatures, createdPrices);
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

    private int ensurePrices(SubscriptionPlan plan, List<PriceSeed> seeds) {
        int created = 0;
        for (PriceSeed seed : seeds) {
            Optional<SubscriptionPlanPrice> existing =
                    priceRepository.findByPlanIdAndDurationMonths(plan.getId(), seed.durationMonths());
            if (existing.isPresent()) {
                continue;
            }
            SubscriptionPlanPrice price = SubscriptionPlanPrice.builder()
                    .durationMonths(seed.durationMonths())
                    .price(BigDecimal.valueOf(seed.price()))
                    .originalPrice(BigDecimal.valueOf(seed.originalPrice()))
                    .discountPercent(seed.discountPercent() != null
                            ? seed.discountPercent()
                            : calcDiscount(seed.originalPrice(), seed.price()))
                    .currency("VND")
                    .isActive(true)
                    .build();
            plan.addPrice(price);
            created++;
            log.info("Seeded price {} months for plan {}", seed.durationMonths(), plan.getSlug());
        }
        if (created > 0) {
            planRepository.save(plan);
        }
        return created;
    }

    private void consolidateLegacyPlans(Map<String, SubscriptionPlan> productsBySlug) {
        for (SubscriptionPlan legacy : planRepository.findAll()) {
            String slug = legacy.getSlug() == null ? "" : legacy.getSlug().toLowerCase(Locale.ROOT);
            if (!LEGACY_SLUG_TO_PRODUCT.containsKey(slug)) {
                continue;
            }
            String productSlug = LEGACY_SLUG_TO_PRODUCT.get(slug);
            Integer months = LEGACY_SLUG_TO_MONTHS.get(slug);
            SubscriptionPlan product = productsBySlug.get(productSlug);
            if (product == null || months == null) {
                continue;
            }

            SubscriptionPlanPrice price = priceRepository
                    .findByPlanIdAndDurationMonths(product.getId(), months)
                    .orElse(null);
            if (price == null) {
                continue;
            }

            for (UserSubscription sub : subscriptionRepository.findAll()) {
                if (sub.getPlan() != null && legacy.getId().equals(sub.getPlan().getId())) {
                    sub.setPlan(product);
                    if (sub.getDurationMonths() == null) {
                        sub.setDurationMonths(months);
                    }
                    if (sub.getPriceId() == null) {
                        sub.setPriceId(price.getId());
                    }
                    subscriptionRepository.save(sub);
                }
            }

            for (PaymentTransaction tx : paymentTransactionRepository.findAll()) {
                if (legacy.getId().equals(tx.getPlanId())) {
                    tx.setPlanId(product.getId());
                    if (tx.getPriceId() == null) {
                        tx.setPriceId(price.getId());
                    }
                    paymentTransactionRepository.save(tx);
                }
            }

            if (legacy.isActive()) {
                legacy.setActive(false);
                legacy.setPurchasable(false);
                planRepository.save(legacy);
                log.info("Deactivated legacy duration-plan {} → product {}", slug, productSlug);
            }
        }
    }

    private static Integer calcDiscount(long original, long price) {
        if (original <= 0 || price >= original) {
            return null;
        }
        return BigDecimal.valueOf(original - price)
                .multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(original), 0, RoundingMode.HALF_UP)
                .intValue();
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
