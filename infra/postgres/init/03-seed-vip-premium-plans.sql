-- ============================================================
-- VIP / Premium plan matrix (1 / 6 / 12 months)
-- Safe to re-run: deactivates legacy duration-only packs, upserts by slug.
-- ============================================================

-- Hide legacy seed packs so the new comparison UI stays clean
UPDATE subscription_plans
SET is_active = false, updated_at = NOW()
WHERE slug IN ('1-month', '3-months', '6-months', '1-year');

-- VIP 1 month — 39.000đ
INSERT INTO subscription_plans (id, name, slug, duration_months, price, original_price, currency, description, features, is_active, display_order, created_at, updated_at)
VALUES (
    gen_random_uuid(), 'VIP 1 Tháng', 'vip-1-month', 1, 39000, 39000, 'VND',
    'Gói VIP theo tháng',
    '["Không quảng cáo","Full HD","Thuyết minh / Phụ đề","Kho phim Châu Á","Kho phim Châu Âu","Phim điện ảnh quốc tế chọn lọc","100+ phim truyền hình","3 thiết bị đăng nhập"]',
    true, 10, NOW(), NOW()
)
ON CONFLICT (slug) DO UPDATE SET
    name = EXCLUDED.name,
    duration_months = EXCLUDED.duration_months,
    price = EXCLUDED.price,
    original_price = EXCLUDED.original_price,
    description = EXCLUDED.description,
    features = EXCLUDED.features,
    is_active = true,
    display_order = EXCLUDED.display_order,
    updated_at = NOW();

-- VIP 6 months — 10% off (39k * 6 * 0.9 = 210.600)
INSERT INTO subscription_plans (id, name, slug, duration_months, price, original_price, currency, description, features, is_active, display_order, created_at, updated_at)
VALUES (
    gen_random_uuid(), 'VIP 6 Tháng', 'vip-6-months', 6, 210600, 234000, 'VND',
    'Gói VIP 6 tháng — tiết kiệm 10%',
    '["Không quảng cáo","Full HD","Thuyết minh / Phụ đề","Kho phim Châu Á","Kho phim Châu Âu","Phim điện ảnh quốc tế chọn lọc","100+ phim truyền hình","3 thiết bị đăng nhập","Tiết kiệm 10%"]',
    true, 11, NOW(), NOW()
)
ON CONFLICT (slug) DO UPDATE SET
    name = EXCLUDED.name,
    duration_months = EXCLUDED.duration_months,
    price = EXCLUDED.price,
    original_price = EXCLUDED.original_price,
    description = EXCLUDED.description,
    features = EXCLUDED.features,
    is_active = true,
    display_order = EXCLUDED.display_order,
    updated_at = NOW();

-- VIP 12 months — 20% off (39k * 12 * 0.8 = 374.400)
INSERT INTO subscription_plans (id, name, slug, duration_months, price, original_price, currency, description, features, is_active, display_order, created_at, updated_at)
VALUES (
    gen_random_uuid(), 'VIP 1 Năm', 'vip-1-year', 12, 374400, 468000, 'VND',
    'Gói VIP 12 tháng — tiết kiệm 20%',
    '["Không quảng cáo","Full HD","Thuyết minh / Phụ đề","Kho phim Châu Á","Kho phim Châu Âu","Phim điện ảnh quốc tế chọn lọc","100+ phim truyền hình","3 thiết bị đăng nhập","Tiết kiệm 20%"]',
    true, 12, NOW(), NOW()
)
ON CONFLICT (slug) DO UPDATE SET
    name = EXCLUDED.name,
    duration_months = EXCLUDED.duration_months,
    price = EXCLUDED.price,
    original_price = EXCLUDED.original_price,
    description = EXCLUDED.description,
    features = EXCLUDED.features,
    is_active = true,
    display_order = EXCLUDED.display_order,
    updated_at = NOW();

-- Premium 1 month — 69.000đ
INSERT INTO subscription_plans (id, name, slug, duration_months, price, original_price, currency, description, features, is_active, display_order, created_at, updated_at)
VALUES (
    gen_random_uuid(), 'Premium 1 Tháng', 'premium-1-month', 1, 69000, 69000, 'VND',
    'Gói Premium theo tháng — kho phim đầy đủ',
    '["Không quảng cáo","Full HD","Thuyết minh / Phụ đề","Kho phim Châu Á","Kho phim Châu Âu","Phim điện ảnh quốc tế chọn lọc","100+ phim truyền hình","Kho phim điện ảnh Việt","5 thiết bị đăng nhập"]',
    true, 20, NOW(), NOW()
)
ON CONFLICT (slug) DO UPDATE SET
    name = EXCLUDED.name,
    duration_months = EXCLUDED.duration_months,
    price = EXCLUDED.price,
    original_price = EXCLUDED.original_price,
    description = EXCLUDED.description,
    features = EXCLUDED.features,
    is_active = true,
    display_order = EXCLUDED.display_order,
    updated_at = NOW();

-- Premium 6 months — 10% off (69k * 6 * 0.9 = 372.600)
INSERT INTO subscription_plans (id, name, slug, duration_months, price, original_price, currency, description, features, is_active, display_order, created_at, updated_at)
VALUES (
    gen_random_uuid(), 'Premium 6 Tháng', 'premium-6-months', 6, 372600, 414000, 'VND',
    'Gói Premium 6 tháng — tiết kiệm 10%',
    '["Không quảng cáo","Full HD","Thuyết minh / Phụ đề","Kho phim Châu Á","Kho phim Châu Âu","Phim điện ảnh quốc tế chọn lọc","100+ phim truyền hình","Kho phim điện ảnh Việt","5 thiết bị đăng nhập","Tiết kiệm 10%"]',
    true, 21, NOW(), NOW()
)
ON CONFLICT (slug) DO UPDATE SET
    name = EXCLUDED.name,
    duration_months = EXCLUDED.duration_months,
    price = EXCLUDED.price,
    original_price = EXCLUDED.original_price,
    description = EXCLUDED.description,
    features = EXCLUDED.features,
    is_active = true,
    display_order = EXCLUDED.display_order,
    updated_at = NOW();

-- Premium 12 months — 20% off (69k * 12 * 0.8 = 662.400)
INSERT INTO subscription_plans (id, name, slug, duration_months, price, original_price, currency, description, features, is_active, display_order, created_at, updated_at)
VALUES (
    gen_random_uuid(), 'Premium 1 Năm', 'premium-1-year', 12, 662400, 828000, 'VND',
    'Gói Premium 12 tháng — tiết kiệm 20%',
    '["Không quảng cáo","Full HD","Thuyết minh / Phụ đề","Kho phim Châu Á","Kho phim Châu Âu","Phim điện ảnh quốc tế chọn lọc","100+ phim truyền hình","Kho phim điện ảnh Việt","5 thiết bị đăng nhập","Tiết kiệm 20%"]',
    true, 22, NOW(), NOW()
)
ON CONFLICT (slug) DO UPDATE SET
    name = EXCLUDED.name,
    duration_months = EXCLUDED.duration_months,
    price = EXCLUDED.price,
    original_price = EXCLUDED.original_price,
    description = EXCLUDED.description,
    features = EXCLUDED.features,
    is_active = true,
    display_order = EXCLUDED.display_order,
    updated_at = NOW();
