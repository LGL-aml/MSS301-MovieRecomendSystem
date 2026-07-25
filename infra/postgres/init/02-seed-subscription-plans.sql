-- ============================================================
-- Seed data for subscription products + selling options
-- Run after the application creates tables via JPA ddl-auto
-- ============================================================

-- Products (features are assigned by SubscriptionPlanSeeder at boot)
INSERT INTO subscription_plans (id, name, slug, tier, description, is_purchasable, is_active, display_order, created_at, updated_at)
VALUES
    (gen_random_uuid(), 'Free', 'free', 'FREE',
     'Gói miễn phí — xem thử phim bộ (tối đa 2 tập), có quảng cáo',
     false, true, 1, NOW(), NOW()),
    (gen_random_uuid(), 'VIP', 'vip', 'VIP',
     'Gói VIP — Full HD, không quảng cáo, 3 thiết bị',
     true, true, 10, NOW(), NOW()),
    (gen_random_uuid(), 'Premium', 'premium', 'PREMIUM',
     'Gói Premium — kho phim đầy đủ, 5 thiết bị',
     true, true, 20, NOW(), NOW())
ON CONFLICT (slug) DO NOTHING;

-- Selling options (pricing independent of features)
INSERT INTO subscription_plan_prices (id, plan_id, duration_months, price, original_price, discount_percent, currency, is_active, created_at, updated_at)
SELECT gen_random_uuid(), p.id, v.duration_months, v.price, v.original_price, v.discount_percent, 'VND', true, NOW(), NOW()
FROM subscription_plans p
JOIN (VALUES
    ('vip', 1, 39000::numeric, 39000::numeric, NULL::integer),
    ('vip', 6, 210600::numeric, 234000::numeric, 10),
    ('vip', 12, 374400::numeric, 468000::numeric, 20),
    ('premium', 1, 69000::numeric, 69000::numeric, NULL::integer),
    ('premium', 6, 372600::numeric, 414000::numeric, 10),
    ('premium', 12, 662400::numeric, 828000::numeric, 20)
) AS v(slug, duration_months, price, original_price, discount_percent)
  ON p.slug = v.slug
WHERE NOT EXISTS (
    SELECT 1 FROM subscription_plan_prices spp
    WHERE spp.plan_id = p.id AND spp.duration_months = v.duration_months
);
