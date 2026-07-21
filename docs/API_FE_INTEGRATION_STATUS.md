# API Backend & Trạng thái tích hợp Frontend

> Cập nhật: 2026-07-14
> Nguồn: quét controller (Java) + router (FastAPI) của backend, đối chiếu với các lời gọi `/api/proxy/**` trong FE (`app/service/**`, `app/**`).
> Quy ước cột **FE**: ✅ = đã tích hợp (FE có gọi) · ❌ = **Chưa tích hợp**.
> Tất cả đi qua **API Gateway :8080**. FE gọi qua Next.js proxy prefix `/api/proxy/...` → gateway.

## Tổng quan

| Cụm | Tổng endpoint | Đã tích hợp | Chưa tích hợp |
|---|---|---|---|
| 1. Identity | 3 | 3 | 0 |
| 2. Movie Catalog (public) | 8 | 6 | 2 |
| 3. Categories | 1 | 1 | 0 |
| 4. User Profile & Watchlist | 15 | 10 | 5 |
| 5. Interactions & Comments | 9 | 9 | 0 |
| 6. Subscriptions | 5 | 5 | 0 |
| 7. Streaming | 4 | 0 | 4 |
| 8. Admin | 17 | 17 | 0 |
| 9. Recommendation (public) | 6 | 2 | 4 |
| **Tổng** | **68** | **53** | **15** |

---

## 🔐 Cụm 1 — Identity Service (`/api/identity`)

| FE | Method | Path | Chức năng |
|----|--------|------|-----------|
| ✅ | POST | `/api/identity/register` | Đăng ký tài khoản |
| ✅ | POST | `/api/identity/admin/accounts` | Admin tạo account |
| ✅ | PUT | `/api/identity/admin/accounts/{id}/status` | Admin đổi trạng thái account |

> Login/token do **Keycloak** đảm nhiệm (không phải endpoint tự viết).

## 🎬 Cụm 2 — Movie Catalog public (`/api/movies`)

| FE | Method | Path | Chức năng |
|----|--------|------|-----------|
| ✅ | GET | `/api/movies` | Danh sách phim |
| ✅ | GET | `/api/movies/latest` | Phim mới nhất |
| ❌ | GET | `/api/movies/trending` | **Chưa tích hợp** — FE dùng `/api/recommendations/trending` thay thế |
| ✅ | GET | `/api/movies/search` | Tìm kiếm |
| ✅ | GET | `/api/movies/countries/{countrySlug}` | Lọc theo quốc gia |
| ❌ | GET | `/api/movies/categories/{categorySlug}` | **Chưa tích hợp** (trang thể loại chưa gọi endpoint này) |
| ✅ | GET | `/api/movies/{slug}` | Chi tiết phim |
| ✅ | GET | `/api/movies/{slug}/related` | Phim liên quan |

## 🏷️ Cụm 3 — Categories (`/api/categories`)

| FE | Method | Path | Chức năng |
|----|--------|------|-----------|
| ✅ | GET | `/api/categories` | Danh sách thể loại |

## 👤 Cụm 4 — User Profile & Watchlist (`/api/users`)

| FE | Method | Path | Chức năng |
|----|--------|------|-----------|
| ✅ | GET | `/api/users/me` | Profile của tôi |
| ✅ | GET | `/api/users/{accountId}` | Xem profile |
| ❌ | PUT | `/api/users/{accountId}` | **Chưa tích hợp** (chưa thấy call cập nhật) |
| ❌ | PATCH | `/api/users/{accountId}/status` | **Chưa tích hợp** |
| ❌ | GET | `/api/users` | **Chưa tích hợp** (list users) |
| ❌ | GET | `/api/users/search` | **Chưa tích hợp** |
| ✅ | GET | `/api/users/watchlist` | Danh sách xem sau |
| ❌ | GET | `/api/users/watchlist/count` | **Chưa tích hợp** |
| ✅ | GET | `/api/users/watchlist/check/{movieId}` | Kiểm tra phim trong list |
| ✅ | POST | `/api/users/watchlist/{movieId}` | Thêm watchlist |
| ✅ | DELETE | `/api/users/watchlist/{movieId}` | Xóa watchlist |
| ✅ | GET | `/api/users/admin/profiles` | (admin) List profiles |
| ✅ | GET | `/api/users/admin/profiles/{accountId}` | (admin) Chi tiết profile |
| ✅ | PUT | `/api/users/admin/profiles/{accountId}` | (admin) Sửa profile |
| ✅ | GET | `/api/users/admin/stats` | (admin) Thống kê user |

## 💬 Cụm 5 — Interactions & Comments (`/api/interactions/movies/{movieSlug}`)

| FE | Method | Path | Chức năng |
|----|--------|------|-----------|
| ✅ | POST | `.../events` | Ghi event xem/tương tác |
| ✅ | GET | `.../progress` | Lấy tiến độ xem |
| ✅ | PUT | `.../progress` | Lưu tiến độ xem |
| ✅ | GET | `.../rating` | Lấy đánh giá |
| ✅ | PUT | `.../rating` | Đặt đánh giá |
| ✅ | DELETE | `.../rating` | Xóa đánh giá |
| ✅ | GET | `.../comments` | Danh sách bình luận |
| ✅ | POST | `.../comments` | Thêm bình luận |
| ✅ | DELETE | `.../comments/{commentId}` | Xóa bình luận |

## 💳 Cụm 6 — Subscriptions (`/api/subscriptions`) — ✅ ĐÃ TÍCH HỢP FE

| FE | Method | Path | Chức năng |
|----|--------|------|-----------|
| ✅ | GET | `/api/subscriptions/plans` | Danh sách gói — trang `/goi-vip` |
| ✅ | GET | `/api/subscriptions/my` | Gói của tôi — trang `/goi-cua-toi` |
| ✅ | POST | `/api/subscriptions/subscribe` | Đăng ký gói (MOCK) |
| ✅ | GET/POST | `/api/subscriptions/payment-callback` | Callback thanh toán MOCK |
| ✅ | GET | `/api/subscriptions/history` | Lịch sử giao dịch |

> FE dùng Mock payment: `subscribe` → `POST payment-callback?status=SUCCESS` → `/thanh-toan/ket-qua`. Premium gate trên `/phim/[slug]` và `/xem/[slug]`.

## ▶️ Cụm 7 — Streaming (`/api/stream`) — ⚠️ CHƯA TÍCH HỢP TOÀN BỘ

| FE | Method | Path | Chức năng |
|----|--------|------|-----------|
| ❌ | POST | `/api/stream/token` | **Chưa tích hợp** — Cấp stream token |
| ❌ | GET | `/api/stream/token` | **Chưa tích hợp** — Lấy stream token |
| ❌ | GET | `/api/stream/watch.m3u8` | **Chưa tích hợp** — Playlist HLS qua proxy |
| ❌ | GET | `/api/stream/{*subpath}` | **Chưa tích hợp** — Proxy segment |

> FE phát HLS qua `stream_url`/`m3u8Url` từ movie detail (BE đã nhúng `/api/stream/watch.m3u8?token=...` khi user có quyền). Chưa gọi riêng `POST /api/stream/token` từ FE.

## 🛠️ Cụm 8 — Admin (`/api/admin/**`)

**API Sources** (`/api/admin/api-sources`)

| FE | Method | Path | Chức năng |
|----|--------|------|-----------|
| ✅ | GET | `` | List nguồn API |
| ✅ | GET | `/{id}` | Chi tiết nguồn |
| ✅ | PATCH | `/{id}` | Sửa cấu hình nguồn |
| ✅ | POST | `/{id}/health-check` | Kiểm tra sức khỏe |
| ✅ | POST | `/{id}/sync` | Chạy đồng bộ |
| ✅ | GET | `/{id}/sync-runs` | Lịch sử sync |
| ✅ | GET | `/{id}/sync-runs/{runId}` | Chi tiết lần sync |

**Dashboard**

| FE | Method | Path | Chức năng |
|----|--------|------|-----------|
| ✅ | GET | `/api/admin/dashboard/stats` | Thống kê tổng quan |

**Movies Admin** (`/api/admin/movies`)

| FE | Method | Path | Chức năng |
|----|--------|------|-----------|
| ✅ | GET | `` | List phim (admin) |
| ✅ | GET | `/{movieId}` | Chi tiết |
| ✅ | GET | `/{movieId}/episodes` | Danh sách tập |
| ✅ | PATCH | `/{movieId}/visibility` | Đổi hiển thị |
| ✅ | PATCH | `/{movieId}/featured` | Đổi nổi bật |
| ✅ | PATCH | `/{movieId}/hot` | Đổi hot |
| ✅ | PATCH | `/{movieId}/overrides` | Ghi đè metadata |
| ✅ | POST | `/{movieId}/sync` | Sync 1 phim |
| ✅ | POST | `/bulk-action` | Thao tác hàng loạt |

## 🤖 Cụm 9 — Recommendation Service (public, qua gateway `/api/recommendations/**`)

| FE | Method | Path | Chức năng |
|----|--------|------|-----------|
| ✅ | GET | `/api/recommendations/home` | Gợi ý trang chủ |
| ✅ | GET | `/api/recommendations/trending` | Trending |
| ❌ | GET | `/api/recommendations/similar` | **Chưa tích hợp** — Phim tương tự |
| ❌ | POST | `/api/recommendations/rerank` | **Chưa tích hợp** — Rerank |
| ❌ | POST | `/api/recommendations/impressions` | **Chưa tích hợp** — Log impression |
| ❌ | POST | `/api/recommendations/feedback` | **Chưa tích hợp** — Log feedback |

### Recommendation nội bộ (KHÔNG expose qua gateway — chỉ gọi trực tiếp `:8000`)

| Method | Path | Ghi chú |
|--------|------|---------|
| POST | `/events` | Nội bộ — chưa route qua gateway |
| GET | `/events/users/{id}/history` · `/profile` | Nội bộ |
| GET | `/events/movies/{id}/stats` | Nội bộ |
| GET/POST | `/model/status` · `/model/reload` · `/model/score` | Nội bộ (quản lý model) |
| GET | `/health` `/livez` `/readyz` `/metrics` | Ops/health |

---

## Việc còn thiếu (gợi ý ưu tiên)

1. **Subscriptions** — cả cụm chưa có UI/tích hợp FE (thanh toán, gói).
2. **Streaming proxy/token** — backend có nhưng FE bỏ qua, phát m3u8 trực tiếp → cân nhắc bảo mật (token gate).
3. **Recommendation nâng cao** — `similar`, `rerank`, `impressions`, `feedback` chưa dùng → mất tín hiệu online learning.
4. **Route gateway cho `/events/**`** — nếu FE cần gửi event sang recommendation service.
5. Vài endpoint quản trị user (`search`, list, cập nhật status) chưa ráp FE.
