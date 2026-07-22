package com.movie.userservice.config;

import com.movie.userservice.entity.SubscriptionPlan;
import com.movie.userservice.repository.SubscriptionPlanRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

/**
 * Ensures VIP / Premium plan matrix (1 / 6 / 12 months) exists after JPA schema is ready.
 * Idempotent upsert by slug — safe on every boot.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class SubscriptionPlanSeeder implements ApplicationRunner {

    private final SubscriptionPlanRepository planRepository;

    private record PlanSeed(
            String name,
            String slug,
            int durationMonths,
            long price,
            long originalPrice,
            String description,
            String featuresJson,
            int displayOrder
    ) {}

    private static final List<String> LEGACY_SLUGS = List.of("1-month", "3-months", "6-months", "1-year");

    private static final List<PlanSeed> PLANS = List.of(
            new PlanSeed(
                    "VIP 1 Tháng", "vip-1-month", 1, 39_000, 39_000,
                    "Gói VIP theo tháng",
                    "[\"Không quảng cáo\",\"Full HD\",\"Thuyết minh / Phụ đề\",\"Kho phim Châu Á\",\"Kho phim Châu Âu\",\"Phim điện ảnh quốc tế chọn lọc\",\"100+ phim truyền hình\",\"3 thiết bị đăng nhập\"]",
                    10),
            new PlanSeed(
                    "VIP 6 Tháng", "vip-6-months", 6, 210_600, 234_000,
                    "Gói VIP 6 tháng — tiết kiệm 10%",
                    "[\"Không quảng cáo\",\"Full HD\",\"Thuyết minh / Phụ đề\",\"Kho phim Châu Á\",\"Kho phim Châu Âu\",\"Phim điện ảnh quốc tế chọn lọc\",\"100+ phim truyền hình\",\"3 thiết bị đăng nhập\",\"Tiết kiệm 10%\"]",
                    11),
            new PlanSeed(
                    "VIP 1 Năm", "vip-1-year", 12, 374_400, 468_000,
                    "Gói VIP 12 tháng — tiết kiệm 20%",
                    "[\"Không quảng cáo\",\"Full HD\",\"Thuyết minh / Phụ đề\",\"Kho phim Châu Á\",\"Kho phim Châu Âu\",\"Phim điện ảnh quốc tế chọn lọc\",\"100+ phim truyền hình\",\"3 thiết bị đăng nhập\",\"Tiết kiệm 20%\"]",
                    12),
            new PlanSeed(
                    "Premium 1 Tháng", "premium-1-month", 1, 69_000, 69_000,
                    "Gói Premium theo tháng — kho phim đầy đủ",
                    "[\"Không quảng cáo\",\"Full HD\",\"Thuyết minh / Phụ đề\",\"Kho phim Châu Á\",\"Kho phim Châu Âu\",\"Phim điện ảnh quốc tế chọn lọc\",\"100+ phim truyền hình\",\"Kho phim điện ảnh Việt\",\"5 thiết bị đăng nhập\"]",
                    20),
            new PlanSeed(
                    "Premium 6 Tháng", "premium-6-months", 6, 372_600, 414_000,
                    "Gói Premium 6 tháng — tiết kiệm 10%",
                    "[\"Không quảng cáo\",\"Full HD\",\"Thuyết minh / Phụ đề\",\"Kho phim Châu Á\",\"Kho phim Châu Âu\",\"Phim điện ảnh quốc tế chọn lọc\",\"100+ phim truyền hình\",\"Kho phim điện ảnh Việt\",\"5 thiết bị đăng nhập\",\"Tiết kiệm 10%\"]",
                    21),
            new PlanSeed(
                    "Premium 1 Năm", "premium-1-year", 12, 662_400, 828_000,
                    "Gói Premium 12 tháng — tiết kiệm 20%",
                    "[\"Không quảng cáo\",\"Full HD\",\"Thuyết minh / Phụ đề\",\"Kho phim Châu Á\",\"Kho phim Châu Âu\",\"Phim điện ảnh quốc tế chọn lọc\",\"100+ phim truyền hình\",\"Kho phim điện ảnh Việt\",\"5 thiết bị đăng nhập\",\"Tiết kiệm 20%\"]",
                    22)
    );

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        for (String legacy : LEGACY_SLUGS) {
            planRepository.findBySlug(legacy).ifPresent(plan -> {
                if (plan.isActive()) {
                    plan.setActive(false);
                    planRepository.save(plan);
                }
            });
        }

        int upserted = 0;
        for (PlanSeed seed : PLANS) {
            SubscriptionPlan plan = planRepository.findBySlug(seed.slug()).orElseGet(SubscriptionPlan::new);
            boolean isNew = plan.getId() == null;
            plan.setName(seed.name());
            plan.setSlug(seed.slug());
            plan.setDurationMonths(seed.durationMonths());
            plan.setPrice(BigDecimal.valueOf(seed.price()));
            plan.setOriginalPrice(BigDecimal.valueOf(seed.originalPrice()));
            plan.setCurrency("VND");
            plan.setDescription(seed.description());
            plan.setFeatures(seed.featuresJson());
            plan.setActive(true);
            plan.setDisplayOrder(seed.displayOrder());
            planRepository.save(plan);
            upserted++;
            if (isNew) {
                log.info("Seeded subscription plan {}", seed.slug());
            }
        }
        log.info("Subscription plan seed complete ({} VIP/Premium plans ensured).", upserted);
    }
}
