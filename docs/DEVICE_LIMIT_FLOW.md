# Giới hạn thiết bị (Device Limit) — Hướng dẫn FE & BE

Tài liệu mô tả luồng nghiệp vụ giới hạn số thiết bị đăng nhập đồng thời theo gói thuê bao, và cách hệ thống **phân biệt loại thiết bị / nền tảng** (mobile, laptop Windows, MacBook, TV, …).

---

## 1. Nghiệp vụ tổng quan

| Gói | Số thiết bị đăng nhập đồng thời |
|-----|----------------------------------|
| Free (không có plan active) | 1 |
| VIP (`vip-*`) | 3 |
| Premium (`premium-*`) | 5 |

**Định nghĩa “thiết bị”:** một *browser profile* có `deviceId` UUID ổn định trong `localStorage` (key `lauphim_device_id`), **không** phải hardware fingerprint.

**Quota:** đếm số bản ghi `user_devices` với `revoked = false`. Hiện **không** quota theo loại thiết bị (mobile vs TV); marketing “xem trên mobile / laptop / TV” là mô tả trải nghiệm, không phải rule riêng.

**Luồng chính:**

1. User đăng nhập → FE `DeviceGuard` gọi `POST /devices/register`.
2. BE khóa account (`lockByAccountId`), upsert theo `(accountId, deviceId)`.
3. Nếu thiết bị mới và đã đủ quota → `409 DEVICE_LIMIT_REACHED`.
4. User có thể `POST /devices/replace` (kick thiết bị ít hoạt động nhất) hoặc tự revoke trong `/tai-khoan?tab=devices`.
5. Heartbeat 60s; nếu `active=false` (bị revoke / lệch Keycloak session) → FE `signOut`.
6. Phát stream token yêu cầu header `X-Device-Id` còn active.

```mermaid
sequenceDiagram
  participant FE as DeviceGuard (FE)
  participant API as UserDeviceController
  participant Svc as UserDeviceServiceImpl
  participant Cls as DeviceClassifier
  participant DB as user_devices

  FE->>FE: getDeviceInfo() — UUID + UA/Client Hints
  FE->>API: POST /register {deviceId, deviceName, deviceType, platform, browser}
  API->>Svc: register(request, User-Agent, IP)
  Svc->>DB: lock account; count active
  alt under quota hoặc đã biết device
    Svc->>Cls: classify(UA, client hints)
    Svc->>DB: upsert + device_type/platform/browser
  else full quota
    Svc-->>FE: 409 DEVICE_LIMIT_REACHED
    FE->>FE: modal → replace / quản lý thiết bị
  end
```

---

## 2. Phân biệt thiết bị & nền tảng

### 2.1 Trước đây

Chỉ parse **trình duyệt + OS thô** từ User-Agent → tên kiểu `"Chrome trên Windows"`.  
Không lưu `device_type` / `platform`. Icon FE đoán bằng regex trên chuỗi tên/UA.

### 2.2 Hiện tại

Mỗi thiết bị được gắn:

| Field | Ví dụ | Ý nghĩa |
|-------|--------|---------|
| `device_type` | `MOBILE`, `TABLET`, `LAPTOP`, `TV`, `UNKNOWN` | Form-factor |
| `platform` | `WINDOWS`, `MACOS`, `ANDROID`, `IOS`, `LINUX`, `CHROME_OS`, `SMART_TV` | Hệ điều hành / nền tảng |
| `browser` | `Chrome`, `Safari`, `Edge`, … | Trình duyệt |
| `device_name` | `Chrome trên Laptop Windows` | Label hiển thị |

**Quy ước label sản phẩm (UA không phân biệt được 100% hardware):**

| UA / tín hiệu | `device_type` | `platform` | Tên hiển thị |
|---------------|---------------|------------|--------------|
| Windows NT + Chrome/Edge | `LAPTOP` | `WINDOWS` | `… trên Laptop Windows` |
| Macintosh / Mac OS X (desktop Safari/Chrome) | `LAPTOP` | `MACOS` | `… trên MacBook` |
| iPhone | `MOBILE` | `IOS` | `… trên iPhone` |
| iPad | `TABLET` | `IOS` | `… trên iPad` |
| Android + `Mobile` | `MOBILE` | `ANDROID` | `… trên Android` |
| Android không `Mobile` | `TABLET` | `ANDROID` | `… trên Máy tính bảng Android` |
| Smart-TV / Android TV / Tizen / webOS / HbbTV | `TV` | `SMART_TV` hoặc `ANDROID` | `… trên Smart TV` |
| CrOS | `LAPTOP` | `CHROME_OS` | `… trên Chromebook` |
| Linux desktop | `LAPTOP` | `LINUX` | `… trên Laptop Linux` |

> **Lưu ý kỹ thuật:** User-Agent không phân biệt Windows desktop tower vs laptop, cũng không phân biệt MacBook vs iMac. Hệ thống dùng nhãn sản phẩm **Laptop Windows** / **MacBook** theo convention ngành streaming (Netflix/FPT Play style), không khẳng định model phần cứng.

**Nguồn truth:** BE luôn classify từ header `User-Agent`. Client hints (`deviceType` / `platform` / `browser` từ FE) chỉ dùng khi UA cho ra `UNKNOWN`.

---

## 3. Đoạn code phân loại thiết bị (map chính)

### 3.1 Backend — classifier (source of truth khi persist)

**File:** `core-service/src/main/java/com/movie/userservice/util/DeviceClassifier.java`

| Method | Vai trò |
|--------|---------|
| `classify(userAgent, hintType, hintPlatform, hintBrowser)` | Entry point |
| `detectType` | TV → tablet → Android phone/tablet → mobile → laptop |
| `detectPlatform` | Windows / Android / iOS / macOS / Linux / ChromeOS / Smart TV |
| `detectBrowser` | Edge → Opera → Samsung → Firefox → Chrome → Safari |
| `buildDisplayName` / `platformLabel` | Tên tiếng Việt: Laptop Windows, MacBook, iPhone, Smart TV, … |

**Enums:**

- `enums/DeviceType.java` — `MOBILE | TABLET | LAPTOP | TV | UNKNOWN`
- `enums/DevicePlatform.java` — `WINDOWS | MACOS | ANDROID | IOS | LINUX | CHROME_OS | SMART_TV | UNKNOWN`

**Persist khi register/replace:**

**File:** `…/service/impl/UserDeviceServiceImpl.java` → `applyClassification(...)`

Gọi `DeviceClassifier.classify`, ghi vào entity:

- `device_type`, `platform`, `browser`, `device_name`, `user_agent`, `ip_address`

**Entity / DB:** `entity/UserDevice.java` — cột `device_type`, `platform`, `browser`  
(Hibernate `ddl-auto: update` thêm cột; không đổi logic quota.)

**API response:** `dto/response/UserDeviceResponse.java` — JSON `device_type`, `platform`, `browser`.

**Unit tests mẫu UA:** `src/test/java/com/movie/userservice/util/DeviceClassifierTest.java`  
(Windows Chrome, MacBook Safari, iPhone, iPad, Android phone, Android TV, Edge, client hints).

### 3.2 Frontend — classify + đăng ký

**File:** `MSS301-MovieRecomendSystem-FE/app/lib/device.ts`

| Export | Vai trò |
|--------|---------|
| `getDeviceId()` | UUID trong `localStorage` |
| `getDeviceInfo()` | `{ deviceId, deviceName, deviceType, platform, browser }` |
| `classifyDevice(ua, hints)` | Mirror logic BE (+ `navigator.userAgentData` Client Hints) |
| `buildDisplayName` / `platformLabel` | Cùng convention nhãn với BE |

**Đăng ký mang đủ metadata:**

- `app/components/device-guard.tsx` — `registerDevice` / `replaceOldestDevice` với full payload
- `app/service/device-service.ts` — `DeviceRegisterPayload`

**Icon theo `device_type` (không còn chỉ đoán browser):**

- `app/tai-khoan/page.tsx` — `DeviceGlyph`
- `app/dashboard/admin-user-devices-panel.tsx` — `DeviceGlyph`  
  Ưu tiên `device.device_type`; fallback regex UA cho bản ghi cũ.

---

## 4. API contract (liên quan device)

### User — `/api/users/devices`

| Method | Path | Mô tả |
|--------|------|--------|
| POST | `/register` | Đăng ký / refresh; body có thể kèm `deviceType`, `platform`, `browser` |
| POST | `/replace` | Thu hồi LRU, kích hoạt thiết bị hiện tại |
| POST | `/heartbeat?deviceId=` | `{ active: boolean }` |
| GET | `/?currentDeviceId=` | Active + history + `max_devices` + `plan_tier` |
| DELETE | `/{id}` | Revoke theo DB id |
| POST | `/revoke-others?deviceId=` | Revoke mọi thiết bị khác |
| DELETE | `/?deviceId=` | Unregister khi sign-out |

**Request register (mới):**

```json
{
  "deviceId": "uuid-from-localStorage",
  "deviceName": "Chrome trên Laptop Windows",
  "deviceType": "LAPTOP",
  "platform": "WINDOWS",
  "browser": "Chrome"
}
```

**Response device item (mới):**

```json
{
  "id": "...",
  "device_id": "...",
  "device_name": "Chrome trên MacBook",
  "device_type": "LAPTOP",
  "platform": "MACOS",
  "browser": "Safari",
  "user_agent": "...",
  "ip_address": "...",
  "is_current": true,
  "revoked": false,
  "last_active_at": "...",
  "created_at": "..."
}
```

FE gọi qua proxy: `/api/proxy/users/devices/...` và gắn `X-Device-Id` trên request authenticated (`app/lib/api-client.ts`).

---

## 5. File map nhanh

| Layer | Path |
|-------|------|
| Quota & register | `core-service/.../UserDeviceServiceImpl.java` |
| Classify UA | `core-service/.../util/DeviceClassifier.java` |
| Controller | `core-service/.../UserDeviceController.java` |
| Entity | `core-service/.../entity/UserDevice.java` |
| FE identity + classify | `FE/app/lib/device.ts` |
| FE guard | `FE/app/components/device-guard.tsx` |
| FE API | `FE/app/service/device-service.ts` |
| UI user | `FE/app/tai-khoan/page.tsx` |
| UI admin | `FE/app/dashboard/admin-user-devices-panel.tsx` |

---

## 6. Giới hạn & best practice đã áp dụng

1. **BE classify từ UA** — không tin tuyệt đối client (tránh spoof type để lách rule sau này).
2. **Client Hints chỉ bổ sung khi UNKNOWN** — hữu ích khi UA bị rút gọn.
3. **Quota vẫn flat theo tier** — phân loại phục vụ hiển thị / audit / mở rộng sau; chưa đổi rule số lượng.
4. **Backfill khi list** — bản ghi cũ thiếu cột type/platform vẫn được classify on-the-fly từ `user_agent` trong `toResponse`.
5. **Giữ đồng bộ rule FE ↔ BE** — khi sửa pattern, cập nhật cả `device.ts` và `DeviceClassifier.java` (+ test).

---

## 7. Không nằm trong scope hiện tại

- Quota riêng theo loại thiết bị (ví dụ tối đa 1 TV).
- Phân biệt MacBook vs iMac / Windows laptop vs PC để bàn ở mức hardware.
- Concurrent **stream** limit (khác concurrent **login** device) — xem `PROJECT_PLAN_AUDIT.md` nếu cần.

---

## 8. Mobile (Flutter)

App: `MSS301-MovieRecomendSystem-Mobile`

**Bug đã gặp:** Mobile chỉ gửi header `X-Device-Id`, **không** gọi `POST /users/devices/register` → BE không tạo bản ghi → không thông báo thiết bị mới, không tăng quota, không hiện trong quản lý thiết bị.

**Luồng đúng (đã bổ sung):**

1. Login / restore session → `DeviceSessionNotifier.ensureRegistered()`
2. `resolveDeviceInfo()` → UUID SharedPreferences + `Platform` → `MOBILE` / `ANDROID|IOS` / `LauPhim App`
3. `POST /users/devices/register` kèm `User-Agent: LauPhimMobile/1.0 (...) Flutter`
4. Heartbeat 60s; 409 → `DeviceLimitGate`; logout → `DELETE /users/devices?deviceId=`
5. Tab **Thiết bị** trong `/tai-khoan?tab=devices`

| File | Vai trò |
|------|---------|
| `lib/core/utils/device_info.dart` | Classify native platform |
| `lib/services/device_service.dart` | API register/heartbeat/list/revoke |
| `lib/providers/device_session_provider.dart` | Lifecycle sau login |
| `lib/shared/widgets/device_limit_gate.dart` | UI khi đủ quota |
| `lib/providers/auth_provider.dart` | Gọi register sau login/restore; unregister khi logout |
