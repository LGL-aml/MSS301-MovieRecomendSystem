# Recommendation ops runbook (nghiệp vụ)

## Mục tiêu

Khép vòng recommend theo chuẩn sản phẩm: **impression → click → play → dislike**,
train lại định kỳ, đo KPI nghiệp vụ, và đo lường thay đổi qua **A/B experiment**.

## KPI (PM / on-call)

```bash
curl -s "http://localhost:8000/recommendations/ops/kpi?window_days=7" | jq
```

Trường chính:

| Field | Ý nghĩa |
|---|---|
| `impressions` | Số item đã show trên shelf |
| `clicks` / `ctr` | Click card gợi ý |
| `plays` / `play_through` | Play có attribution từ shelf (`request_id`) |
| `dislikes` | “Không quan tâm” |
| `by_model_version` | Funnel tách theo model đang serve (so sánh trước/sau promote) |
| `by_variant` | Funnel tách theo variant A/B (`control` vs `explore`) |
| `ctr_by_position` | CTR theo vị trí hiển thị (đo position bias) |
| `unique_movies_shown` / `online_coverage` | Độ phủ catalog thực tế trên shelf |

Quy tắc đọc nhanh:

- `ctr` rất thấp + model đang sẵn sàng → kiểm FE attribution / auth feedback
- `dislikes` tăng mạnh sau promote → cân nhắc rollback model
- `play_through` thấp → click bait / wrong catalog IDs
- `online_coverage` thấp dần → hệ thống chỉ xoay quanh vài phim; kiểm exploration
- `by_variant`: nếu `explore` CTR không thua `control` đáng kể → giữ exploration
  (đổi lấy độ phủ + data mới); nếu thua nặng → giảm `RECO_EXPLORATION_EPSILON`

## A/B experiment + exploration + fatigue

- Bucketing user **deterministic** theo `RECO_EXPERIMENT_NAME` + `user_id`
  (không cần lưu assignment); variant ghi vào `recommendation_impressions.experiment_variant`.
- `RECO_EXPERIMENT_VARIANTS=control:50,explore:50` — variant `explore` được áp
  epsilon-exploration (`RECO_EXPLORATION_EPSILON`, mặc định 10% slot cuối shelf
  thay bằng ứng viên mới, tag `reason=exploration`).
- Tắt experiment (`RECO_EXPERIMENT_ENABLED=false`) → exploration áp cho mọi user
  (rollout); đặt `RECO_EXPLORATION_EPSILON=0` để tắt hẳn.
- **Fatigue capping**: item bị show >= `RECO_FATIGUE_IMPRESSIONS_THRESHOLD` lần
  trong `RECO_FATIGUE_WINDOW_DAYS` ngày mà user không click/play → tự ẩn khỏi home
  (trace có filter `fatigue`).

## Seed catalog sạch

```bash
cd recommendation_backend
RECO_SEED_FORCE=true RECO_SEED_REQUIRE_REAL=true ./scripts/bootstrap_model.sh
# hoặc
python scripts/seed_synthetic_events.py --force --require-real
```

`--require-real` bắt buộc slug lấy từ PhimAPI (tránh ID tiếng Anh không có poster).

## Retrain + promote

One-shot:

```bash
docker compose --profile reco-train run --rm reco-train
```

Lịch định kỳ (mặc định 7 ngày):

```bash
RECO_RETRAIN_INTERVAL_SECONDS=604800 docker compose --profile reco-cron up -d reco-cron
```

Pipeline train hiện có 3 lớp bảo vệ:

1. **Data-quality gate** (trước train): từ chối dataset quá nhỏ/degenerate
   (`DATASET_MIN_INTERACTIONS` / `_USERS` / `_MOVIES`).
2. **Time decay**: event weight giảm theo tuổi (half-life `DATASET_HALF_LIFE_DAYS`,
   mặc định 90 ngày) — taste gần đây thắng taste cũ.
3. **Early stopping**: đánh giá val NDCG@10 mỗi `LIGHTGCN_EVAL_EVERY` epoch,
   dừng sau `LIGHTGCN_EARLY_STOP_PATIENCE` lần không cải thiện và giữ checkpoint
   tốt nhất (xem `manifest.json > training`).

Promote:

- Mặc định: metric gate HR@10 / NDCG@10 (fail → không promote)
- Staging/bootstrap: `RECO_FORCE_PROMOTE=true`

Sau promote thành công, script gọi `POST /model/reload`.

Model staleness: gauge `recommendation_model_trained_timestamp` xuất trên
`/metrics`; alert `RecommendationModelStale` bắn khi model active > 14 ngày tuổi
(`GET /model/status` cũng trả `trained_at`).

Rollback thủ công:

```bash
python -m app.model_serving_service.registry_cli rollback
curl -X POST http://localhost:8000/model/reload
```

## Signal đã đóng vòng

| Signal | Nguồn | Offline `rec_events` | Online feedback |
|---|---|---|---|
| Impression | Reco response | — | `recommendation_impressions` |
| Click shelf | FE home / phim tương tự | mirror `search_click` | `click` |
| Play (từ shelf) | FE player + attribution | core `/events` play | `play` (cùng `request_id`) |
| Dislike / không quan tâm | FE nút X | mirror `dislike` | `dislike` → block home |
| Rating / favorite / progress | Core như cũ | có | — |

Home lọc `seen ∪ blocked` (dislike / weight < 0 / unfavorite).

### Hợp đồng attribution trên FE

- Chỉ các surface trả về `request_id`, `movie_id`, `position` mới đi vào CTR
  Recsys. Hero, catalog và trending không được gán nhầm là click model.
- Card phải nằm trong viewport ít nhất 50% trong 1 giây mới ghi `exposed`; click
  được xem là bằng chứng exposure ngay cả khi chưa đủ dwell time.
- Click lưu attribution riêng theo slug phim trong `sessionStorage` (TTL 30 phút),
  để lần play kế tiếp nối đúng `request_id` kể cả khi mở nhiều tab.
- Impression/feedback dùng `keepalive` và outbox trình duyệt tách theo account
  (TTL 24 giờ, tối đa 100 event), tự retry khi đúng session sẵn sàng hoặc browser
  online trở lại; event không bị gửi chéo khi đổi tài khoản trên cùng thiết bị.
- KPI `catalog_engagement` tổng hợp `rec_events` toàn site và luôn hiển thị tách
  khỏi funnel attributed; không dùng nó để ra quyết định A/B.

## Checklist weekly

1. `GET /readyz` → `model=ok`
2. `GET /recommendations/ops/kpi?window_days=7`
3. So sánh CTR trước/sau lần retrain gần nhất
4. Spot-check warm user: `source=lightgcn`, `reason=model_ranked`
