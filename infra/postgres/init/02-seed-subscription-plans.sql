-- ============================================================
-- Seed data for subscription plans
-- Run this after the application starts and creates tables via JPA ddl-auto
-- ============================================================

INSERT INTO subscription_plans (id, name, slug, duration_months, price, original_price, currency, description, features, is_active, display_order, created_at, updated_at)
VALUES
    (gen_random_uuid(), 'Gói 1 Tháng', '1-month', 1, 79000, 79000, 'VND',
     'Trải nghiệm nội dung premium trong 1 tháng',
     '["Xem phim Full HD","Không giới hạn số lượng phim","Xem trên mọi thiết bị"]',
     true, 1, NOW(), NOW()),

    (gen_random_uuid(), 'Gói 3 Tháng', '3-months', 3, 199000, 237000, 'VND',
     'Tiết kiệm 16% so với gói tháng',
     '["Xem phim Full HD","Không giới hạn số lượng phim","Xem trên mọi thiết bị","Tiết kiệm 16%"]',
     true, 2, NOW(), NOW()),

    (gen_random_uuid(), 'Gói 6 Tháng', '6-months', 6, 349000, 474000, 'VND',
     'Tiết kiệm 26% so với gói tháng',
     '["Xem phim Full HD","Không giới hạn số lượng phim","Xem trên mọi thiết bị","Tiết kiệm 26%","Ưu tiên chất lượng 4K"]',
     true, 3, NOW(), NOW()),

    (gen_random_uuid(), 'Gói 1 Năm', '1-year', 12, 599000, 948000, 'VND',
     'Tiết kiệm 37% - Gói tiết kiệm nhất!',
     '["Xem phim Full HD & 4K","Không giới hạn số lượng phim","Xem trên mọi thiết bị","Tiết kiệm 37%","Ưu tiên chất lượng 4K","Hỗ trợ ưu tiên"]',
     true, 4, NOW(), NOW())

ON CONFLICT DO NOTHING;
