# Kế hoạch rà soát và sửa Business Rule — LauPhim

Ngày rà soát: 22/07/2026  
Phạm vi: backend `MSS301-MovieRecomendSystem` và frontend `MSS301-MovieRecomendSystem-FE`  
Mục tiêu: khóa rule trước khi sửa, ưu tiên lỗi có thể cấp sai quyền, bán sai gói, khóa tài khoản không hiệu lực hoặc làm sai dữ liệu nghiệp vụ.

## 1. Kết luận nhanh

Không nên bắt đầu bằng việc sửa rời rạc từng màn hình. Hiện tại các khái niệm `ACTIVE`, VIP/Premium, thiết bị, episode và user status chưa có một nguồn sự thật duy nhất. Một số UI mô tả rule mà backend chưa thi hành.

Các lỗi cần xử lý trước khi demo thanh toán thật:

1. Checkout Premium có thể chọn nhầm plan VIP vì chỉ tìm theo số tháng.
2. Mọi subscription `ACTIVE` đều được coi như nhau; VIP hiện mở được nội dung Premium.
3. Một user có thể tạo nhiều đơn `PENDING`, sau đó thanh toán nhiều đơn và có nhiều subscription `ACTIVE`.
4. Subscription hết hạn vẫn có quyền cho tới khi scheduler chạy lúc 02:00.
5. Dashboard khóa user chỉ đổi profile trong core-service, không disable user trong Keycloak.
6. Device limit chủ yếu được thi hành ở UI; API và stream token chưa ràng buộc request với device đã đăng ký.

## 2. Các quyết định sản phẩm phải khóa trước khi code

| Mã | Câu hỏi cần chốt | Khuyến nghị cho MVP |
|---|---|---|
| D-01 | VIP có bán ngay hay chỉ “Sắp ra mắt”? | Chỉ bán Premium. Không trả VIP trong public plans hoặc để `isActive=false` cho tới khi entitlement VIP hoàn chỉnh. |
| D-02 | Phân tầng nội dung thế nào? | Dùng `requiredTier = FREE | VIP | PREMIUM`; không dùng một boolean “có subscription”. |
| D-03 | Auto-renew có thực sự hỗ trợ không? | Tắt UI/API auto-renew cho tới khi có Stripe recurring subscription + payment method/token + webhook renewal. |
| D-04 | “Giới hạn thiết bị” là đăng nhập hay xem đồng thời? | Giữ đúng copy FE hiện tại: số thiết bị đăng nhập; stream concurrency là rule khác và chưa cam kết. |
| D-05 | User cancel có mất quyền ngay không? | User cancel chỉ tắt gia hạn, giữ quyền đến `endDate`; admin force-cancel/refund thu hồi ngay. |
| D-06 | Mốc hết hạn có chính xác tới giây không? | Quyền hợp lệ khi `status=ACTIVE && startDate <= now && now < endDate`; scheduler chỉ đồng bộ trạng thái, không quyết định entitlement. |
| D-07 | Free episode tính theo server hay theo tập phim? | Theo logical episode/episode slug; các server chỉ là nguồn phát thay thế của cùng một tập. |

## 3. Backlog lỗi đã xác minh

### P0 — có thể bán sai, cấp sai quyền hoặc khóa user không hiệu lực

#### BR-001 — Checkout Premium chọn nhầm plan VIP

- Bằng chứng: `app/thanh-toan/page.tsx` tìm plan chỉ bằng `duration_months`; backend trả VIP trước Premium theo `displayOrder`.
- Hậu quả: UI ghi “Premium” nhưng request có thể gửi ID của `vip-1-month`, `vip-6-months` hoặc `vip-1-year`; số tiền và quyền nhận được không đúng lời chào bán.
- Rule đúng: checkout phải mang cả `tier` và `duration`; server vẫn xác nhận plan active và price.
- Fix tối thiểu: URL `/thanh-toan?tier=premium&months=...`; FE lọc `plan.slug.startsWith("premium-")`; thêm test contract với danh sách plan bị đảo thứ tự.

#### BR-002 — VIP và Premium đang có cùng entitlement nội dung

- Bằng chứng: `ContentAccessServiceImpl.hasActiveSubscription()` chỉ kiểm tra có bản ghi `ACTIVE`; `canAccessEpisode()` không đọc tier của plan.
- Hậu quả: user mua VIP có thể xem content được quảng cáo chỉ dành cho Premium, bao gồm “Kho phim điện ảnh Việt”.
- Rule đúng: entitlement so sánh `userTier >= content.requiredTier` và kiểm tra thời gian hiệu lực.
- Thiết kế đề xuất: thêm enum tier vào `SubscriptionPlan`; thêm `requiredTier` vào Movie. `PremiumType` hiện tại chỉ nên diễn tả FREE/FREEMIUM gating hoặc được thay thế bằng policy rõ hơn.

#### BR-003 — Nhiều pending payment có thể tạo nhiều active subscription

- Bằng chứng: `subscribe()` chỉ chặn subscription `ACTIVE`, không chặn/reuse `PENDING`; mỗi callback thành công kích hoạt subscription gắn với transaction riêng.
- Hậu quả: double charge, nhiều gói active, chọn entitlement không xác định và hoàn tiền phức tạp.
- Rule đúng: mỗi user chỉ có tối đa một checkout chưa hết hạn; callback đến muộn phải idempotent và không tạo active period chồng lấn ngoài policy.
- Fix đề xuất: trạng thái checkout có TTL; lock theo user khi tạo/fulfill; reuse hoặc cancel pending cũ; unique/partial constraint phù hợp; test hai callback chạy đồng thời.

#### BR-004 — Subscription hết hạn vẫn được cấp quyền

- Bằng chứng: entitlement, device tier, subscribe guard và `/subscriptions/my` đều truy vấn theo `status=ACTIVE`; trạng thái chỉ được đổi bởi scheduler chạy mỗi ngày lúc 02:00.
- Hậu quả: user có thể xem Premium sau `endDate`, có quota thiết bị cũ và bị chặn mua gói mới cho tới lần chạy scheduler.
- Rule đúng: mọi quyết định online phải kiểm tra cả status và khoảng thời gian. Scheduler chỉ làm denormalization/notification.
- Fix đề xuất: một query `findEffectiveSubscription(userId, now)` dùng chung cho billing, entitlement, ads và devices.

#### BR-005 — Khóa tài khoản từ dashboard không khóa đăng nhập

- Bằng chứng: FE `app/service/user-service.ts` gọi `PATCH /api/users/{id}/status` của core-service; endpoint này chỉ cập nhật `UserProfile.status`. Chỉ endpoint identity-service mới gọi Keycloak `setUserEnabled()`.
- Hậu quả: dashboard hiển thị BANNED/INACTIVE nhưng access token và đăng nhập Keycloak vẫn hoạt động.
- Rule đúng: identity-service/Keycloak là nguồn sự thật cho account lifecycle; core profile nhận status qua event.
- Fix đề xuất: FE gọi `/api/identity/admin/accounts/{id}/status`; bỏ hoặc biến core endpoint thành internal-only; xử lý token/session đang tồn tại theo policy; thêm audit và integration test.

#### BR-006 — Device limit có thể bị bypass ngoài UI

- Bằng chứng: `DeviceGuard` tự register/heartbeat; `apiClient` không gửi device ID trên mọi request; stream token chỉ kiểm JWT và subscription. Backend không chặn API/stream của device chưa đăng ký hoặc đã revoked.
- Hậu quả: copy “1/3/5 thiết bị đăng nhập” không được thi hành ở trust boundary; client tùy chỉnh có thể bỏ qua guard.
- Rule đúng: paid access/stream token phải gắn với một device active của account. Revoke phải làm lần cấp token tiếp theo thất bại.
- Fix MVP: gửi header `X-Device-Id`; gateway strip spoofed identity headers nhưng giữ device header; core filter/service xác minh ownership + active state cho stream token và API cần bảo vệ; dùng transaction/DB lock để tránh hai login đồng thời vượt quota.

### P1 — rule sai hoặc thiếu gây trải nghiệm/dữ liệu không nhất quán

#### BR-007 — Auto-renew đang hứa nhiều hơn hệ thống thực hiện

- `autoRenew` mặc định `true`; API/UI cho bật lại và notification nói “sẽ tự động gia hạn”.
- Không có recurring Stripe subscription, stored payment method hoặc renewal job.
- Khuyến nghị MVP: luôn `autoRenew=false`, ẩn toggle và đổi copy thành “mua/gia hạn thủ công”.

#### BR-008 — Free episode bị tính theo row/server, không theo logical episode

- `MovieCatalogServiceImpl` và `MovieProxyController` lấy index trên toàn bộ row episode trước khi group server.
- Với hai server cùng chứa tập 1, tập 2, server thứ hai có thể bị khóa khác server thứ nhất.
- Rule đúng: ordinal dựa trên distinct logical episode slug; server là variant của episode.

#### BR-009 — Sync episode làm ID không ổn định và gửi thông báo sai

- Mỗi sync có payload episode đều `deleteByMovieId()` rồi insert lại.
- `episodesUpdated=true` dẫn tới thông báo “có tập mới” ngay cả khi chỉ metadata/URL thay đổi.
- Rule đúng: upsert theo `(movieId, serverName, episodeSlug)`; chỉ notify khi tập logical mới xuất hiện; source mất tạm thời nên soft-disable theo policy thay vì xóa ngay.

#### BR-010 — Seeder ghi đè thay đổi plan của admin khi restart

- `SubscriptionPlanSeeder` upsert lại tên, giá, active, feature và display order ở mỗi lần boot.
- Hậu quả: admin sửa/tắt plan nhưng service restart sẽ phục hồi dữ liệu seed.
- Rule đúng: seed chỉ tạo dữ liệu thiếu trong môi trường demo; migration quản lý default, admin CRUD quản lý dữ liệu sau đó.

#### BR-011 — Feature matrix chưa được backend thi hành

- FE cam kết Free=SD, VIP/Premium=1080p và Premium có kho nội dung riêng.
- Backend chưa chọn quality/source theo tier; plan tier đang suy luận từ prefix slug chỉ cho device quota.
- Rule đúng: feature bán cho user phải là field/policy máy đọc được, không chỉ là chuỗi JSON để hiển thị.

#### BR-012 — Comment action không ràng buộc comment với movie trong URL

- Delete/vote/report nhận `movieSlug` nhưng service chỉ lookup `commentId`; reply là action duy nhất kiểm movie.
- Xóa root comment theo kiểu physical delete có thể để replies thành orphan vì `parentId` chỉ là UUID, không có quan hệ cascade.
- Rule đúng: mọi nested resource phải thuộc movie trong route; dùng soft delete cho comment có replies hoặc cascade rõ ràng; vote cần chống lost update khi concurrent.

#### BR-013 — Recommendation identity và service auth chưa thống nhất

- FE gửi `user_id` query/body; recommendation-service không bind giá trị này với subject JWT.
- Ở `development`, auth service có thể tắt; ở `production`, middleware bắt internal API token nhưng gateway hiện forward user bearer token, không thay bằng service credential.
- Rule đúng: client không được chọn user khác; gateway/core lấy account ID từ JWT và gọi recommender bằng service credential, hoặc recommender xác minh JWT và tự lấy `sub`.

#### BR-014 — Registration/status event chưa có delivery guarantee

- Sau khi tạo Keycloak user, việc assign role và publish Kafka không có saga/outbox.
- Consumer bắt exception rồi log, không retry/DLQ; identity-service hiện không có test.
- Hậu quả: user tồn tại trong Keycloak nhưng thiếu role/profile hoặc status giữa hai service lệch nhau.
- Rule đúng: event idempotent, retry được; consumer create/update phải idempotent; có reconciliation hoặc outbox.

### P2 — dọn sau P0/P1

- Search history tăng không giới hạn và không deduplicate query gần nhau.
- FE còn client function `/admin/movies/{id}/episodes/sync` nhưng backend không có endpoint tương ứng.
- Payment result page có thể hiển thị success từ query string; nên lấy trạng thái transaction từ backend.
- Ad impression/click chưa gắn với ad serve/session nên số liệu dễ bị ghi khống; chưa có frequency cap.
- Password do admin tạo dùng `java.util.Random`, không phải `SecureRandom`, và password không phải temporary credential.

## 4. Test bắt buộc trước khi merge

| Test ID | Scenario | Kỳ vọng |
|---|---|---|
| T-01 | Plans trả VIP trước Premium, user checkout Premium 1 tháng | Request dùng đúng `premium-1-month` và đúng giá server. |
| T-02 | Tạo hai checkout rồi callback success đồng thời | Không double-activate; trạng thái và audit xác định, không double entitlement. |
| T-03 | Subscription `ACTIVE` nhưng `endDate <= now` | Không xem Premium, không ad-free, quota trở về Free, được phép mua gói mới. |
| T-04 | VIP xem content `requiredTier=PREMIUM` | Bị từ chối; Premium được phép. |
| T-05 | Hai server cùng có tập 1–3, free limit=2 | Tập 1–2 free trên cả hai server; tập 3 khóa trên cả hai. |
| T-06 | Admin đặt BANNED | Keycloak user disabled và core profile eventually BANNED; login mới thất bại. |
| T-07 | Device bị revoke gọi stream token | Bị từ chối dù JWT còn hạn. |
| T-08 | Hai device đăng ký đồng thời ở quota cuối | Chỉ một request thành công. |
| T-09 | Sync chỉ đổi URL/source metadata | Episode ID ổn định; không phát “tập mới”. |
| T-10 | Xóa root comment có replies | Không tạo orphan; public listing đúng policy soft-delete/cascade đã chốt. |
| T-11 | User A gửi `user_id` của user B tới recommendation | Bị từ chối hoặc server bỏ qua và dùng subject của A. |

Ngoài unit test, cần ít nhất một integration flow xuyên FE → Gateway → Service → DB/Keycloak cho checkout, ban user và stream entitlement.

## 5. Chia việc cho 6 người

| Người/track | Phạm vi chính | Ticket | Phụ thuộc |
|---|---|---|---|
| 1 — Billing BE | Subscription/payment lifecycle, pending lock, expiry query, tắt auto-renew giả | BR-003, BR-004, BR-007, BR-010 | Chốt D-01, D-03, D-05, D-06 |
| 2 — Entitlement BE | Tier model, content access, ads, stream/device enforcement | BR-002, BR-006, BR-011 | Migration tier từ track 1; chốt D-02, D-04 |
| 3 — Identity BE | Ban/unban Keycloak, event idempotency, outbox/retry/DLQ | BR-005, BR-014 | Contract status dùng chung |
| 4 — Catalog/Interaction BE | Logical episode, sync stable ID, comment ownership/cascade | BR-008, BR-009, BR-012 | Chốt D-07 |
| 5 — FE | Checkout tier, account/device/access copy, bỏ auto-renew chưa thật, payment result authoritative | BR-001 và phần FE của BR-005/006/007/011 | API contracts từ track 1–3 |
| 6 — Integration/Recommendation | Recommendation identity/auth, contract tests, E2E và regression gate | BR-013, T-01…T-11 | Có thể viết test skeleton ngay từ ngày đầu |

Nguyên tắc chia branch: mỗi track một nhánh theo domain; migration/schema merge trước, sau đó BE contract, FE, cuối cùng E2E. Không chia một business rule cho nhiều branch cùng sửa một file nếu tránh được.

## 6. Trình tự triển khai đề xuất

### Wave 0 — khóa rule và test đỏ

1. Chốt D-01…D-07.
2. Viết test fail cho T-01…T-11.
3. Chốt OpenAPI/DTO mới: tier, effective subscription, device header và status lifecycle.

### Wave 1 — P0

1. Fix chọn plan và payment concurrency.
2. Tạo effective-subscription query dùng chung.
3. Đưa account status về identity-service.
4. Enforce tier/device tại stream token boundary.

### Wave 2 — P1

1. Upsert logical episode và notification diff.
2. Sửa comment aggregate.
3. Chuẩn hóa recommendation auth/identity.
4. Xóa các lời hứa UI chưa được backend thi hành hoặc hoàn thiện policy tương ứng.

## 7. Definition of Done

- Rule được ghi thành acceptance criteria, không chỉ mô tả bằng UI copy.
- Server là nguồn quyết định giá, tier, entitlement, status và ownership.
- Test cho boundary time, callback lặp/concurrent, user khác, device revoked và multi-server episode đều pass.
- FE không suy luận tier bằng thứ tự array hay text hiển thị.
- `mvn test`, recommendation `pytest` và FE lint/build có baseline xanh.
- Không dùng scheduler như điều kiện duy nhất cho quyết định quyền online.
- API contract và tài liệu được cập nhật cùng commit với code.

## 8. Baseline kỹ thuật tại thời điểm audit

- FE `npm run lint`: fail với 7 errors và 35 warnings. Đây là technical baseline, không phải toàn bộ business backlog.
- Maven reactor `mvn test`: pass (12 tests tổng cộng), nhưng mất khoảng 7 phút 15 giây vì context test kết nối Eureka thật; cần test profile tắt discovery/external dependencies.
- Recommendation `pytest` chưa chạy được bằng runtime hiện có vì chưa cài package `pytest` trong Python environment.
- `core-service/src/main/resources/application.yml` đang có thay đổi local về database username/password; không đưa thay đổi này vào các branch business-rule.
- Test hiện có tập trung nhiều vào payment signature, stream token, watch progress, search và recommendation pipeline; chưa bao phủ các scenario T-01…T-11 ở trên.

## 9. Trạng thái triển khai ngày 22/07/2026

Đã triển khai trong working tree:

- `BR-001`: FE chọn plan bằng cả tier Premium và thời hạn; public billing API chỉ trả `premium-*`; server từ chối mua plan không phải Premium.
- `BR-002/004`: entitlement dùng effective window `startDate <= now < endDate`; VIP không còn mở nội dung Premium; device tier cũng dùng cùng query.
- `BR-003`: checkout được serialize theo user, pending có TTL, callback chỉ xử lý transaction `PENDING`, và các kỳ thanh toán thành công được xếp nối tiếp thay vì chồng lấn.
- `BR-005`: dashboard đổi trạng thái qua identity-service/Keycloak trước khi cập nhật projection hồ sơ.
- `BR-006`: FE gửi `X-Device-Id`, proxy giữ header, core xác minh ownership/revocation khi cấp stream token; đăng ký device được khóa theo user để bảo vệ quota.
- `BR-007`: subscription mới luôn `autoRenew=false`, API không cho bật auto-renew giả, UI hiển thị gia hạn thủ công.
- `BR-008`: free limit dùng index theo distinct episode slug trên mọi server.
- `BR-009`: sync upsert/soft-disable episode, giữ ID ổn định và chỉ notify khi có logical episode mới.
- `BR-010`: seeder chỉ tạo plan còn thiếu và không ghi đè dữ liệu do admin chỉnh.
- `BR-012`: delete/vote/report xác minh comment thuộc movie trong route; xóa root cascade reply/report; vote dùng pessimistic lock.
- `BR-013`: gateway đổi user bearer thành recommender service token, gắn subject JWT bằng internal header; home/rerank/feedback/impression bỏ qua `user_id` giả mạo từ client; ops endpoints yêu cầu ADMIN.
- P2 security: password do admin tạo đã chuyển từ `Random` sang `SecureRandom`.

Phần còn lại cần một wave riêng vì đòi hỏi schema/hạ tầng hoặc quyết định sản phẩm:

- `BR-011`: quality/source theo tier chưa thể enforce vì catalog hiện chỉ lưu một HLS source, chưa có rendition/quality metadata.
- `BR-014`: Kafka transactional outbox, retry/DLQ và reconciliation chưa được bổ sung.
- Session stream đã cấp vẫn có hiệu lực tối đa theo TTL hiện tại; revoke được enforce ở lần xin token tiếp theo, đúng phạm vi MVP đã chốt.
- Cần integration test với PostgreSQL/Keycloak/Kafka thật cho callback đồng thời, ban user, quota device và sync diff.

### Bổ sung rule đăng nhập thiết bị

- IP không phải định danh thiết bị: nhiều thiết bị có thể chung NAT/Wi-Fi và một thiết bị có thể đổi IP. IP chỉ được lưu làm metadata bảo mật gần nhất.
- Định danh quota dùng `(accountId, deviceId)`; phiên sử dụng hiện tại còn được ràng buộc với Keycloak `sid/session_state` để token refresh của phiên đã bị revoke không thể quay lại.
- Gói Free có một slot. Login trên thiết bị B khi A đang active nhận `409` và không tự động đá A.
- Người dùng phải chọn rõ: giữ A và logout B, tự quản lý danh sách, hoặc “đăng xuất thiết bị cũ và dùng thiết bị này”.
- Thao tác replace khóa theo account, revoke thiết bị active cũ nhất và activate B trong cùng transaction. A thất bại ở heartbeat/stream-token tiếp theo.
- Đổi IP trên cùng device/session chỉ cập nhật audit metadata, không tiêu thụ thêm slot. Hai device cùng IP vẫn là hai thiết bị.
- Trang quản lý hiển thị riêng thiết bị đang hoạt động và tối đa 20 thiết bị đã đăng xuất gần nhất; bao gồm tên trình duyệt/thiết bị, IP gần nhất, lần đầu và lần hoạt động cuối.
- Người dùng có thể revoke từng thiết bị hoặc đăng xuất tất cả thiết bị khác. Thao tác hàng loạt giữ nguyên browser hiện tại và khóa theo account để tránh race condition.
- Đăng xuất thông thường chuyển thiết bị sang trạng thái revoked thay vì xóa record, nhờ đó vẫn giữ được lịch sử bảo mật và không chiếm quota.

### Luồng admin quản lý thiết bị

- `/dashboard/users` hiển thị số thiết bị đang hoạt động/quota theo từng tài khoản; chi tiết user có tab `Thiết bị & bảo mật` thay vì tạo một dashboard session toàn hệ thống ở scope hiện tại.
- Admin xem được phiên active và tối đa 20 thiết bị đã đăng xuất gần nhất, gồm tên thiết bị, lần hoạt động cuối và IP audit gần nhất.
- Thu hồi một thiết bị hoặc toàn bộ thiết bị bắt buộc nhập lý do. Core Service revoke `user_devices`, Identity Service revoke Keycloak session tương ứng và kết quả đồng bộ được trả về UI.
- Nếu Identity Service tạm lỗi, thiết bị vẫn bị chặn tại LauPhim; UI cảnh báo Keycloak chưa đồng bộ để vận hành kiểm tra lại.
- Mọi thao tác admin ghi append-only audit với actor admin, target account/device, lý do, số phiên và trạng thái đồng bộ identity.
- API admin nằm dưới `/api/users/admin/**`, được API Gateway và Core Service giới hạn role `ADMIN`; Core không giữ Keycloak admin credential mà chuyển thao tác session sang Identity Service.
