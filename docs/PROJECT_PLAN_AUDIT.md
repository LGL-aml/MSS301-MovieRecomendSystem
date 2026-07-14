# Báo cáo đối chiếu định hướng dự án LauPhim

> Ngày rà soát: 13/07/2026  
> Phạm vi: backend `MSS301-MovieRecomendSystem` và frontend `MSS301-MovieRecomendSystem-FE`  
> Mục tiêu đánh giá: xác định phần đã làm, đang làm dở, chưa làm và nên hoãn/bỏ khỏi phạm vi đồ án MVP.

> Cập nhật triển khai P0/P1 ngày 13/07/2026: các hạng mục stream hardening, watch progress, favorite UI, rating, interaction delivery và trending time decay đã được bổ sung. Các kết luận bên dưới đã được cập nhật theo code mới.

> Tái xác minh ngày 14/07/2026: đối chiếu lại toàn bộ ma trận với code hiện tại. Không có thay đổi nghiệp vụ nào kể từ bản rà soát trước; phần diff chưa commit chỉ gồm việc siết referer/origin matching trong `MovieProxyController` (so khớp chính xác thay vì `startsWith` thô) và thêm `http://localhost:3001` vào danh sách origin cho phép, không ảnh hưởng tới kết luận trạng thái của bất kỳ nhóm nghiệp vụ nào. Xác nhận độc lập rằng nhóm 8 (bình luận), 13 (quảng cáo) và 14 (thông báo) không có bất kỳ entity/controller/route nào trong `core-service`, `identity-service` lẫn frontend — đúng như kết luận "Chưa làm".
>
> Lưu ý vận hành: toàn bộ code P0/P1 nói trên (watch progress, rating, interaction publisher, `docs/PROJECT_PLAN_AUDIT.md`) hiện đang nằm ở dạng staged/unstaged, chưa commit, trên nhánh `chore/simplify-observability-stack` — một nhánh có tên chỉ nói về việc đơn giản hóa observability. Nên tách các thay đổi này thành commit/nhánh riêng đúng phạm vi trước khi merge, để lịch sử git phản ánh đúng nội dung.

## 1. Kết luận tổng quan

LauPhim đã có nền tảng kỹ thuật tương đối rộng: Next.js, Spring Boot microservices, FastAPI recommendation, Keycloak, PostgreSQL, Redis, Kafka, Eureka, Prometheus, Grafana, Loki và Docker Compose. Các luồng mạnh nhất hiện tại là quản lý catalog phim, đồng bộ PhimAPI, xác thực/phân quyền, quản trị phim và phần khung recommendation.

P0/P1 đã khép kín được phần lớn vòng interaction: frontend lưu/resume tiến độ, favorite, rating và phát view/search/play; core-service phát milestone 50%/90% sang recommendation bằng account ID lấy từ JWT. Khoảng trống lớn nhất còn lại là chạy hệ thống với traffic thật, tạo dataset đủ lớn và chứng minh LightGCN đã được train/evaluate bằng interaction LauPhim.

Đối với đồ án MVP, nên tập trung vào bốn trục:

1. Catalog và tìm kiếm phim hoạt động ổn định.
2. Xác thực, phân quyền và xem phim có kiểm tra quyền.
3. Thu thập interaction thật: search click, play, progress, complete, favorite và rating/like.
4. Recommendation dùng interaction thật, có trending và fallback rõ ràng.

Các nhóm bình luận, quảng cáo, thông báo, quản lý thiết bị và billing nâng cao làm phạm vi tăng rất lớn nhưng đóng góp ít cho mục tiêu chính của đồ án recommendation. Nên đưa chúng ra khỏi MVP.

## 2. Quy ước trạng thái

| Trạng thái | Ý nghĩa |
|---|---|
| **Đã làm** | Có implementation thực tế và đã nối được phần lớn luồng cần thiết. |
| **Làm một phần** | Đã có code hoặc giao diện nhưng còn thiếu tích hợp, yêu cầu quan trọng, kiểm thử hoặc độ an toàn. |
| **Chưa làm** | Không tìm thấy model, API và giao diện tương ứng; hoặc chỉ có tên topic/DTO nhưng chưa tạo thành nghiệp vụ. |
| **Nên hoãn/bỏ khỏi MVP** | Không cần thiết cho mục tiêu đồ án hiện tại hoặc chi phí hoàn thiện quá lớn so với giá trị demo. |

Không đánh dấu một chức năng là **Đã làm** chỉ vì có class, route, topic Kafka hoặc cấu hình Docker. Chức năng phải có logic thực và, nếu cần, phải nối được qua các tầng FE–API–database/service.

## 3. Ma trận đối chiếu 16 nhóm nghiệp vụ

| # | Nhóm nghiệp vụ | Trạng thái | Đã có | Còn thiếu | Quyết định MVP |
|---:|---|---|---|---|---|
| 1 | Tài khoản và xác thực | **Làm một phần** | Đăng ký; đăng nhập/đăng xuất qua Keycloak OIDC; Authorization Code + PKCE; refresh token; profile; role USER/ADMIN; tạo và khóa/mở tài khoản từ admin | Quên mật khẩu; SMTP/xác minh email thực; danh sách thiết bị; đăng xuất từ xa; giới hạn phiên/thiết bị | **Giữ** auth, profile và role. **Hoãn** quản lý thiết bị/phiên nâng cao |
| 2 | Quản lý phim | **Làm một phần, gần hoàn thành** | Đồng bộ PhimAPI; phim và episode; category/country/year; latest/trending catalog; admin override; ẩn/hiện; featured/hot; đồng bộ lại không ghi đè các trường override nội bộ | Season chưa có model riêng; chưa có trạng thái source unavailable/soft delete hoàn chỉnh; episode đang bị xóa và tạo lại khi sync | **Giữ và hoàn thiện** soft-unavailable cùng tính ổn định của sync. Không cần model season riêng nếu provider không cung cấp cấu trúc season ổn định |
| 3 | Tìm kiếm và bộ lọc | **Làm một phần** | Tìm theo tên, tên gốc, local title, nội dung, category và country; lọc category/country/year/lang; phân trang; sort; search result click đã phát event | Không lưu actor/director/keyword; chưa lọc rõ movie/series/anime; chưa sort theo view/rating; không có search history | **Giữ** tìm kiếm cơ bản và search-click. **Hoãn** actor/director và lịch sử tìm kiếm |
| 4 | Xem phim và phát video | **Làm một phần** | HLS player; token một lần; HLS proxy; session cookie; nhiều server; entitlement; endpoint token đã yêu cầu auth, từ chối URL trực tiếp và fail-closed khi kiểm tra quyền lỗi | Stream session/token vẫn ở memory; chưa giới hạn concurrent stream | **Giữ** bản đã gia cố. **Hoãn** concurrent-device limit |
| 5 | Tiến độ xem phim | **Đã làm ở mức MVP** | Bảng/API watch progress; lưu theo user–movie–episode slug; resume; lưu mỗi 10 giây và khi pause/end/close; hoàn thành 90%; milestone 50%/90% chỉ phát một lần | Chưa có màn “continue watching” riêng và chưa kiểm thử trên nhiều trình duyệt/thiết bị thật | **Giữ**, bổ sung integration/E2E test khi dựng staging |
| 6 | Danh sách yêu thích | **Đã làm ở mức MVP** | Backend watchlist; nút favorite; trang My List; check/add/remove; `favorite/unfavorite` event | Chưa có optimistic rollback/message chi tiết khi mạng lỗi | **Giữ** |
| 7 | Rating, like và dislike | **Đã làm rating MVP** | Entity/API/UI rating 1–5; update/delete; average/count; event `rating/rating_removed`; training và trending chỉ giữ rating state mới nhất | Chưa triển khai like/dislike UI riêng | **Giữ rating**, không cần thêm like/dislike cho MVP |
| 8 | Bình luận | **Chưa làm** | Không có implementation nghiệp vụ | Toàn bộ comment, reply, reaction, report, spoiler, moderation, anti-spam | **Bỏ khỏi MVP** |
| 9 | Recommendation system | **Làm một phần, đã nối interaction MVP** | Event Service; content-based; fallback; LightGCN; temporal split/evaluation; registry; reranking; cache/filter/trace/metrics; core phát view/search/play/progress/complete/favorite/rating bằng account ID từ JWT | Chưa có bằng chứng model đã train bằng dataset interaction LauPhim đủ lớn; artifacts production không có trong repo; graph mặc định tắt | **Ưu tiên vận hành/đánh giá** bằng dữ liệu thật. MovieLens chỉ dùng để chứng minh pipeline |
| 10 | Trending | **Đã làm ở mức MVP** | Endpoint hỗ trợ cửa sổ 1–30 ngày; mặc định 7 ngày; half-life 3 ngày; rating mới nhất; fallback catalog local | Endpoint catalog Spring vẫn có `popularityScore` riêng; cần chốt FastAPI là nguồn trending cá nhân hóa chính | **Giữ FastAPI trending** làm nguồn chính |
| 11 | Gói thuê bao | **Làm một phần** | Subscription plan; seed plan; đăng ký gói; trạng thái pending/active/expired; entitlement; expiry scheduler; lịch sử giao dịch | Chưa có API gia hạn, hủy gia hạn, upgrade/downgrade; chưa thi hành chất lượng video và số màn hình theo gói; `autoRenew` chủ yếu mới là dữ liệu | **Giữ bản tối giản** phục vụ entitlement. **Hoãn** vòng đời thuê bao nâng cao |
| 12 | Thanh toán | **Làm một phần/demo** | Mock payment; tạo Stripe Checkout; tạo và xác minh VNPay signature; transaction history; kích hoạt subscription; credential đã chuyển sang environment variable | Chưa có webhook chuẩn cho Stripe; idempotency chưa đầy đủ; chưa refund/invoice; chưa xử lý replay/concurrency | **Chỉ demo bằng mock hoặc một gateway**. **Hoãn** refund/invoice và không tuyên bố production-ready |
| 13 | Quảng cáo | **Chưa làm** | Không có implementation nghiệp vụ | Toàn bộ campaign, placement, impression/click/completion và frequency cap | **Bỏ khỏi MVP** |
| 14 | Thông báo | **Chưa làm** | Có Kafka infrastructure nhưng không có notification service/topic/consumer tương ứng | In-app, email, template, preference và các trigger nghiệp vụ | **Bỏ khỏi MVP** |
| 15 | Báo cáo và dashboard | **Làm một phần** | Prometheus, Grafana, Loki, Promtail, Kafka exporter; recommendation metrics/dashboard/alerts; admin dashboard thống kê movie và sync | Chưa có dashboard user/view/watch/revenue/subscription đầy đủ; `apiHealth` admin đang hard-code; chưa có bằng chứng staging scrape/load-test; thiếu metric Kafka nghiệp vụ | **Giữ observability hiện có**; chỉ thêm metric phục vụ demo và recommendation |
| 16 | Quản trị viên | **Làm một phần** | Quản lý user; role/status; movie; override metadata; visibility/featured/hot; API source; sync run; episode view; dashboard cơ bản | Chưa quản lý subscription plan, transaction, comment report, ad, notification và audit log; một số trang admin còn khung/dở | **Giữ** user, movie và sync. **Hoãn** các màn tương ứng với chức năng bị loại khỏi MVP |

## 4. Bằng chứng chính trong codebase

### 4.1. Xác thực và tài khoản

- Backend đăng ký và quản trị tài khoản nằm ở `identity-service`, đặc biệt là `RegistrationController`, `AdminAccountController` và `KeycloakIdentityAdapter`.
- API Gateway xác minh JWT và phân quyền ADMIN trong `api-gateway/src/main/java/com/movie/apigateway/config/SecurityConfig.java`.
- Realm Keycloak có USER/ADMIN, web client public và PKCE S256 trong `infra/keycloak/realm-export.json`.
- Frontend sử dụng NextAuth Keycloak, lưu access/refresh token, refresh access token và lấy role trong `MSS301-MovieRecomendSystem-FE/auth.ts`.
- Trang đăng nhập, đăng ký, profile và admin user management đã tồn tại trên frontend.

Đây là một luồng tương đối đầy đủ, nhưng chưa có SMTP hoặc flow quên mật khẩu/xác minh email được cấu hình cho môi trường chạy thật.

### 4.2. Catalog, đồng bộ và quản trị phim

- Public catalog API nằm trong `MovieCatalogController`: danh sách, mới cập nhật, trending, country, category, search, related và detail.
- `ApiSyncServiceImpl` lấy detail từ PhimAPI, cập nhật movie, taxonomy và episode; các trường local/admin override không nằm trong nhóm field bị đồng bộ ghi đè.
- `MovieCatalogAdminController` và `MovieAdminServiceImpl` cung cấp visibility, featured, hot, bulk action, sync từng phim và metadata override.
- Frontend có trang catalog, chi tiết phim, tìm kiếm, category/country và các trang admin movie/API source/sync run.

Điểm cần lưu ý: đồng bộ episode hiện dùng chiến lược xóa rồi tạo lại. Cách này có thể làm thay đổi episode ID và phá liên kết watch-progress nếu sau này tiến độ xem tham chiếu trực tiếp episode UUID.

### 4.3. Streaming và entitlement

- `MovieProxyController` tạo stream token, proxy playlist/segment và kiểm tra origin/referer.
- `StreamTokenServiceImpl` tạo token một lần có TTL 15 phút và stream session 3 giờ.
- `ContentAccessServiceImpl` xử lý FREE, FREEMIUM và PREMIUM.
- Frontend có `VideoPlayer` dùng Hls.js và giao diện đổi episode/server.

Các rủi ro hiện tại:

- Token và session nằm trong `ConcurrentHashMap`, mất khi restart và không dùng chung giữa nhiều instance.
- Token endpoint hiện bắt buộc đăng nhập, chỉ nhận episode ID hợp lệ và kiểm tra entitlement theo hướng fail-closed; nhánh cấp token từ `m3u8Url` trực tiếp đã bị loại bỏ.
- Chưa có playback session nghiệp vụ, concurrent screen limit hoặc audit lượt phát.

### 4.4. Recommendation

- FastAPI có `/events`, `/recommendations/home`, `/recommendations/trending`, `/recommendations/similar`, `/recommendations/rerank`, model serving và online feedback.
- Candidate generation đã có trending, content-based và latest fallback.
- LightGCN, BPR loss, temporal dataset split, evaluation, artifacts và model registry đã có implementation.
- Knowledge graph/reranking, Redis-capable cache/rate limit, trace, Prometheus metrics, load-test script và Grafana dashboard đã tồn tại.
- Frontend có `personalized-recommendations.tsx` gọi recommendation API và fallback sang catalog local.
- Frontend/core-service đã phát `view_detail`, `search_click`, `play`, milestone tiến độ, `favorite/unfavorite` và `rating/rating_removed`; core-service luôn suy ra account ID từ JWT thay vì tin user ID do client gửi.
- Trending dùng cửa sổ mặc định 7 ngày, half-life 3 ngày và chỉ giữ trạng thái rating mới nhất của từng user–movie.

Khoảng trống quan trọng nhất còn lại là dữ liệu vận hành: chưa có traffic LauPhim đủ lớn, model artifact được train từ dữ liệu đó và báo cáo offline/online chứng minh chất lượng. Vì thế recommendation vẫn là **làm một phần**, dù vòng event MVP đã được nối kín về mặt code.

### 4.5. Subscription và payment

- Core service có plan, user subscription, payment transaction, entitlement và expiry scheduler.
- Có Mock, Stripe và VNPay payment service.
- Frontend hiện chưa có đầy đủ luồng subscription/payment tương ứng.

Phần này chỉ phù hợp để demo. Stripe đang xác minh bằng checkout session trả về qua callback thay vì webhook ký chuẩn; VNPay có signature verification nhưng chưa có thiết kế idempotency/replay hoàn chỉnh. Các secret/test credential cần được chuyển hoàn toàn sang biến môi trường và rotate nếu đã từng dùng thật.

### 4.6. Hạ tầng và observability

- `docker-compose.yml` dựng PostgreSQL, Redis, Kafka KRaft, Keycloak, Eureka, API Gateway, core/identity/recommendation service, Prometheus, Grafana, Loki và Promtail.
- `docker-compose.infra.yml` hỗ trợ chạy hạ tầng riêng khi service chạy từ IDE.
- Recommendation có dashboard và alert rules riêng; Grafana cũng được provision trong `infra/grafana`.

`infra/README.md` đã được đồng bộ lại theo PostgreSQL, Keycloak và tên `identity-service`. Hai file Docker Compose đều qua bước kiểm tra cú pháp `docker compose ... config -q`.

## 5. Những phần nên giữ, nên bổ sung và nên bỏ

### 5.1. Giữ làm lõi đồ án

- Keycloak OIDC/PKCE, JWT Gateway và role USER/ADMIN.
- Profile người dùng và quản trị user cơ bản.
- Phim, taxonomy, episode, đồng bộ PhimAPI và admin override.
- Tìm kiếm/lọc cơ bản.
- HLS player, đổi tập/server và entitlement tối giản.
- Watchlist/favorite.
- Recommendation nhiều tầng: trending, content-based, LightGCN và fallback.
- Prometheus/Grafana/Loki ở mức hỗ trợ demo và quan sát service.

### 5.2. Đã bổ sung trong P1 và phần còn lại

Đã hoàn thành trong code:

- Watch progress bền vững trong PostgreSQL: movie, episode slug, current time, duration, completion và timestamp.
- Resume giữa các lần mở; dữ liệu gắn với account nên có thể dùng giữa thiết bị.
- Event integration cho view detail, search click, play, 50% progress, 90% complete, favorite/unfavorite và rating/rating-removed.
- Deduplication milestone 50%/90% ở tầng lưu progress.
- Trending theo cửa sổ thời gian với time decay và latest-rating state.
- LightGCN training pipeline dùng account/movie ID thu được từ interaction thật.

Chưa thể hoàn thành chỉ bằng code:

- Thu đủ interaction LauPhim thật, chạy train/evaluate/promote model và lưu báo cáo kết quả.
- Chạy E2E nhiều trình duyệt/thiết bị cùng staging stack và xác minh resume/event delivery thực tế.

### 5.3. Hoãn hoặc bỏ khỏi MVP

- Bình luận, reply, reaction, report, spoiler và moderation.
- Quảng cáo và campaign management.
- Notification service, email notification và promotion notification.
- Danh sách thiết bị, remote logout và concurrent-device management.
- Search history; chỉ cần ghi `search_click` phục vụ recommendation.
- Actor/director/keyword search nếu chưa lưu metadata tương ứng.
- Subscription upgrade/downgrade, auto-renew thực, nhiều mức chất lượng và số màn hình.
- Refund, invoice và hai payment gateway production cùng lúc.
- Dashboard doanh thu và business analytics đầy đủ.
- Audit log toàn hệ thống ở mức production.

Không cần xóa ngay code subscription/payment đã có. Chỉ nên xác định chúng là tính năng demo/ngoài MVP, tránh tiếp tục mở rộng trước khi hoàn thiện luồng recommendation cốt lõi.

## 6. Roadmap đề xuất

### P0 — Làm hệ thống hiện tại chạy và demo ổn định

- **Đã làm:** sửa lỗi lint chặn build; frontend production build thành công.
- **Đã làm:** thêm unit test core cho stream token và watch-progress milestone; toàn bộ Maven reactor test thành công.
- **Đã làm:** kiểm tra cú pháp cả hai Docker Compose.
- **Đã làm:** stream token fail-closed, yêu cầu auth và không còn nhận URL trực tiếp.
- **Đã làm:** đưa payment/recommendation credential ra biến môi trường và sửa tài liệu hạ tầng.
- **Chưa làm trong môi trường rà soát:** dựng toàn bộ stack và chạy browser E2E cho đăng ký → xem phim → event → recommendation; cần database/provider và staging runtime hoạt động.

### P1 — Khép kín vòng lặp recommendation

- **Đã làm:** bảng/API watch progress và tích hợp HLS player lưu mỗi 10 giây, pause/end/close.
- **Đã làm:** watchlist/My List, favorite/unfavorite và rating 1–5 trên frontend.
- **Đã làm:** event FE/core → recommendation với account ID từ JWT và movie ID nhất quán.
- **Đã làm:** `unfavorite`, `rating`, `rating_removed`, milestone deduplication và trending time decay.
- **Đã làm ở mức cấu hình/code:** Redis cache/rate-limit backend và migration Alembic khi container khởi động.
- **Chưa làm do thiếu dữ liệu thật:** train, evaluate và promote LightGCN từ interaction LauPhim production/staging.
- **Làm một phần:** frontend có reason/fallback và backend có metric; cần xác minh dashboard bằng traffic staging thật.

### P2 — Tăng độ tin cậy và khả năng trình bày

- Chuyển stream token/session sang Redis nếu chạy nhiều instance.
- Thêm integration test cho Gateway–Keycloak–core–recommendation.
- Chạy load test thật, lưu p95/p99 và cấu hình alert routing.
- Bổ sung dashboard cho event rate, recommendation fallback, LightGCN hit ratio, stream error và Kafka publish/consume.
- Hoàn thiện subscription/payment chỉ khi đây là yêu cầu bắt buộc của môn học.

## 7. Tiêu chí hoàn thành MVP

MVP được coi là hoàn thành khi chứng minh được luồng sau:

1. Người dùng đăng ký và đăng nhập bằng Keycloak.
2. Người dùng tìm kiếm hoặc chọn phim từ catalog đã đồng bộ.
3. Hệ thống kiểm tra entitlement trước khi cấp stream token.
4. Player lưu/resume tiến độ và phát đúng event tại các milestone.
5. Favorite và rating/like tạo interaction tương ứng.
6. Trending phản ánh interaction gần đây thay vì chỉ dựa vào dữ liệu tĩnh.
7. LightGCN được train từ interaction LauPhim và có fallback khi user/model/mapping không đủ dữ liệu.
8. Frontend hiển thị recommendation cá nhân hoặc trending fallback mà không gọi trực tiếp PhimAPI như đường chạy chính.
9. Dashboard thể hiện được request, event, recommendation generated/fallback và health của các service.
10. Các test/build/lint chính chạy thành công và có hướng dẫn tái hiện trong README/runbook.

## 8. Tình trạng kiểm tra tại thời điểm rà soát

| Kiểm tra | Kết quả | Ghi chú |
|---|---|---|
| Frontend ESLint | **Đạt, còn cảnh báo** | 0 lỗi, 46 cảnh báo không chặn build |
| Frontend production build | **Đạt** | Next.js compile, TypeScript check và static page generation thành công |
| Java Maven reactor | **Đạt** | 5/5 module build thành công; gateway 1 test, discovery 1 test, core 2 test đều pass |
| Java test coverage | **Còn thiếu** | Đã có test P0/P1 cốt lõi nhưng identity, catalog, rating và integration coverage vẫn cần mở rộng |
| Python test suite | **Đạt** | 111 test pass; 4 cảnh báo deprecation/runtime không chặn |
| Python Ruff + compileall | **Đạt** | Ruff không còn lỗi; `app` và `alembic` compile thành công |
| Docker Compose config | **Đạt** | Cả full stack và infra-only compose đều hợp lệ về cú pháp/cấu hình |
| Recommendation readiness | **Staging-oriented, chưa production-ready** | Chính README của module cũng ghi rõ còn cần traffic thật, benchmark, secret manager, backup và runbook |

Các kết quả trên là snapshot tại ngày rà soát, không nên dùng như trạng thái CI lâu dài. Sau mỗi giai đoạn roadmap cần cập nhật lại bảng này bằng output CI hoặc runbook có thể tái hiện.

## 9. Thứ tự ưu tiên cuối cùng

1. **P0:** build/lint/test, stream security và luồng demo hiện tại.
2. **P1:** watch progress và interaction event end-to-end.
3. **P1:** train/evaluate LightGCN bằng dữ liệu LauPhim, trending có time decay.
4. **P2:** Redis session/cache, dashboard và integration/load test.
5. **Ngoài MVP:** comment, ads, notification, device management và billing nâng cao.

Nếu nguồn lực hạn chế, không nên mở thêm microservice mới trước khi hoàn thành bước 2 và 3. Giá trị chính của đồ án nằm ở việc chứng minh recommendation thực sự sử dụng hành vi người dùng của LauPhim, không nằm ở số lượng nhóm nghiệp vụ được liệt kê.
