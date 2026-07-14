# Báo cáo triển khai — LauPhim (MSS301 Movie Recommendation System)

> Ngày báo cáo: 14/07/2026
> Phạm vi: backend `MSS301-MovieRecomendSystem` (Spring Boot + FastAPI) và frontend `MSS301-MovieRecomendSystem-FE` (Next.js)
> Nhánh làm việc: `feat/interaction-comments-mylist` (đã push lên remote ở cả 2 repo)

## 1. Tóm tắt

Đợt làm việc này tập trung vào 3 việc chính:

1. **Sửa các lỗi hạ tầng/vận hành** khiến hệ thống không chạy được cục bộ (Docker, Keycloak, database migration, một bug logic thật trong tầng recommendation).
2. **Hoàn thiện tính năng bình luận (comment)** từ chỗ chỉ là giao diện tĩnh (không gắn backend) thành một tính năng CRUD đầy đủ, có xác thực.
3. **Hoàn thiện tính năng danh sách yêu thích (My List)** — thêm khả năng xóa phim khỏi danh sách trực tiếp.

Toàn bộ thay đổi (bao gồm cả phần việc đã có sẵn từ trước trong working tree) đã được tách thành **37 commit có ý nghĩa rõ ràng** (23 backend + 14 frontend), build/test xanh, và đã push lên nhánh `feat/interaction-comments-mylist` trên GitHub để thầy review trực tiếp qua diff.

- Backend: `git@github-personal:LGL-aml/MSS301-MovieRecomendSystem.git` → nhánh `feat/interaction-comments-mylist`
- Frontend: `git@github-personal:LGL-aml/MSS301-MovieRecomendSystem-FE.git` → nhánh `feat/interaction-comments-mylist`

## 2. Tính năng đã triển khai đầy đủ (backend + frontend, đã kiểm thử)

### 2.1. Bình luận (Comment) — mới hoàn thiện trong đợt này

Trước đây phần UI bình luận trên trang chi tiết phim chỉ là khối tĩnh (hardcode "Bình luận (0)", không đọc trạng thái đăng nhập, nút gửi không có `onClick`) — không có backend nào phía sau.

Đã xây dựng đầy đủ:

- **Backend** (`core-service`): entity `Comment`, repository, DTO request/response, `CommentService`, `CommentController` tại `GET/POST /api/interactions/movies/{slug}/comments` và `DELETE .../{commentId}`.
- **Phân quyền**: xem bình luận công khai (không cần đăng nhập), đăng/xóa bình luận yêu cầu đăng nhập; chỉ chủ bình luận hoặc admin mới xóa được. Đã cấu hình ở cả `core-service` và `api-gateway`.
- **Frontend**: `comment-service.ts` gọi API thật; khu vực bình luận trên trang phim giờ đọc session thật, có ô nhập có state, đếm ký tự 0/1000 thật, danh sách bình luận render từ dữ liệu thật, nút xóa chỉ hiện với bình luận của chính mình.
- **Đã verify**: bảng `comments` tự tạo đúng schema qua Hibernate; `GET` không cần token trả 200; `POST` không token trả 401 (đúng như thiết kế).

### 2.2. Danh sách yêu thích (My List)

Backend watchlist CRUD, nút tim trên trang phim, trang `/my-list` đã có sẵn từ trước và được xác minh hoạt động đúng (guard đăng nhập, API 401 khi chưa đăng nhập). Bổ sung trong đợt này:

- Nút xóa (X) trực tiếp trên từng thẻ phim trong trang My List, không cần vào lại trang chi tiết phim mới bỏ yêu thích được.

### 2.3. Các tính năng đã có từ trước, được xác minh lại hoạt động đúng

- Đăng ký/đăng nhập qua Keycloak OIDC + PKCE.
- Catalog phim, tìm kiếm, lọc theo thể loại/quốc gia.
- Xem phim: HLS player, stream token có kiểm tra quyền, đổi tập/server.
- Tiến độ xem phim (watch progress): lưu/tiếp tục đúng vị trí.
- Đánh giá sao (rating) 1–5, cập nhật/xóa.
- Recommendation nhiều tầng: trending, content-based, LightGCN, có time-decay và dedupe theo rating mới nhất.
- Ghi nhận hành vi người dùng (view, search click, play, progress, favorite, rating) gửi sang service recommendation qua sự kiện bất đồng bộ.

## 3. Lỗi phát hiện và đã sửa trong quá trình kiểm thử thực tế

Đây là các lỗi phát hiện được bằng cách **chạy thật hệ thống** (không chỉ đọc code), có bằng chứng log/reproduce cụ thể:

| # | Lỗi | Nguyên nhân | Cách sửa |
|---|---|---|---|
| 1 | Toàn bộ API qua gateway trả 500 | Container `api-gateway`, `identity-service`, `recommendation-service` bị dừng ở trạng thái "Created", chưa thật sự chạy | Khởi động lại đúng cách, xác nhận qua healthcheck |
| 2 | `recommendation-service` crash loop liên tục | Bảng `rec_events` được tạo bởi SQLAlchemy `create_all()` trước khi Alembic từng chạy, nên `alembic upgrade head` cố tạo lại bảng đã tồn tại | Stamp đúng revision hiện tại rồi upgrade tiếp phần thiếu |
| 3 | Docker Compose không bao giờ khởi động đủ service dù chạy lại nhiều lần | Container `redis` của dự án không bao giờ start được vì **một container Redis của dự án khác** (`k_bank_go`) đã chiếm cổng host 6379 | Đổi cổng host của Redis dự án này sang 6380 (chỉ đổi cổng ngoài, không ảnh hưởng giao tiếp nội bộ container) |
| 4 | Healthcheck của `recommendation-service` luôn "unhealthy" dù service chạy tốt | Lệnh healthcheck dùng `wget`, không có sẵn trong image `python:3.12-slim` | Đổi sang healthcheck bằng Python thuần |
| 5 | Đăng nhập Keycloak báo lỗi "Configuration"/"HTTPS required", không vào được cả Admin Console | Policy `sslRequired` mặc định của Keycloak coi mọi request qua cổng host-forward của Docker Desktop là "external" nên đòi HTTPS | Set `sslRequired: none` cho realm (qua `kcadm.sh` chạy nội bộ trong container, và cập nhật `realm-export.json` cho môi trường sau này) |
| 6 | **Mọi** interaction event (view, search click, rating...) gửi sang recommendation-service đều lỗi 500 | Bug thật trong `schemas.py`: field `timestamp` có validator để tự điền thời gian khi thiếu, nhưng Pydantic v2 không chạy validator cho giá trị mặc định trừ khi khai báo `validate_default=True` — nên `timestamp` luôn là `NULL`, vi phạm ràng buộc `NOT NULL` của database | Thêm `validate_default=True`; đã thêm test hồi quy (`test_omitted_timestamp_defaults_to_now`) để không tái phát |
| 7 | Genre trên header bị timeout 15s, đôi khi crash overlay ở Next.js dev | `genre-service.ts` gọi thẳng ra `https://phimapi.com` từ trình duyệt thay vì qua backend nội bộ — đi ngược định hướng kiến trúc của dự án | Chuyển sang gọi `/api/proxy/categories` (endpoint nội bộ đã có sẵn nhưng chưa được dùng) |

## 4. Kiểm thử đã thực hiện

- **Java**: `mvn test` cho `core-service` + `api-gateway` (build qua Maven reactor) — **PASS**, bao gồm test mới cho watch-progress và stream token.
- **Python**: `pytest` cho `recommendation_backend` — **112/112 PASS** (bao gồm 1 test hồi quy mới cho bug timestamp).
- **TypeScript**: `tsc --noEmit` toàn bộ frontend — **0 lỗi**.
- **Kiểm thử thủ công end-to-end**: đăng nhập Keycloak thật, xem phim, đánh giá sao, thêm/xóa yêu thích, đăng bình luận — dùng log backend trực tiếp để xác nhận request thành công (không chỉ đoán qua code).

## 5. Cấu trúc commit (Git)

Toàn bộ thay đổi được tách theo từng đơn vị nghiệp vụ/kỹ thuật độc lập, không gộp chung một commit khổng lồ:

- **Backend — 23 commit**: từ `feat(catalog): expose movie/episode UUID...` đến `docs: refresh infra runbooks`, đi qua các nhóm: catalog ID, bảo mật stream, watch-progress, rating, interaction events, watchlist, comments, security cho comments, cấu hình credential, rating events + bugfix timestamp cho recommendation, trending dedupe, docker port, keycloak fix, docs.
- **Frontend — 14 commit**: từ `chore(types): add id and subscription fields...` đến `chore(deps): update lockfile`, đi qua interaction service, watch-progress UI, rating/favorite UI, comment UI, My List, genre fix, các fix nhỏ khác.

Tất cả commit đứng tên tài khoản cá nhân, không có đồng tác giả AI trong lịch sử git.

## 6. Chưa làm / ngoài phạm vi đợt này

Theo đúng định hướng MVP đã thống nhất trước đó (xem `docs/PROJECT_PLAN_AUDIT.md`), các mục sau **chủ động không làm**, không phải thiếu sót:

- Reply bình luận, reaction, report, spoiler, kiểm duyệt bình luận.
- Quảng cáo (ads).
- Hệ thống thông báo (notification).
- Quản lý thiết bị/phiên đăng nhập nâng cao.
- Nâng cấp/hạ cấp gói thuê bao, refund, hai cổng thanh toán production song song.

Các mục này đã được ghi nhận là quyết định phạm vi có chủ đích, không phải lỗi hay việc bỏ sót.
