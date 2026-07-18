# Recommendation ops runbook (nghiệp vụ)

## Mục tiêu

Khép vòng recommend theo chuẩn sản phẩm: **impression → click → play → dislike**,
train lại định kỳ, và đo KPI nghiệp vụ — không cần ANN/A/B.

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

Quy tắc đọc nhanh:

- `ctr` rất thấp + model đang sẵn sàng → kiểm FE attribution / auth feedback
- `dislikes` tăng mạnh sau promote → cân nhắc rollback model
- `play_through` thấp → click bait / wrong catalog IDs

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

Promote:

- Mặc định: metric gate HR@10 / NDCG@10 (fail → không promote)
- Staging/bootstrap: `RECO_FORCE_PROMOTE=true`

Sau promote thành công, script gọi `POST /model/reload`.

Rollback thủ công:

```bash
python -m app.model_serving_service.registry_cli rollback
curl -X POST http://localhost:8000/model/reload
```

## Signal đã đóng vòng

| Signal | Nguồn | Offline `rec_events` | Online feedback |
|---|---|---|---|
| Impression | Reco response | — | `recommendation_impressions` |
| Click shelf | FE home card | mirror `search_click` | `click` |
| Play (từ shelf) | FE player + attribution | core `/events` play | `play` (cùng `request_id`) |
| Dislike / không quan tâm | FE nút X | mirror `dislike` | `dislike` → block home |
| Rating / favorite / progress | Core như cũ | có | — |

Home lọc `seen ∪ blocked` (dislike / weight < 0 / unfavorite).

## Checklist weekly

1. `GET /readyz` → `model=ok`
2. `GET /recommendations/ops/kpi?window_days=7`
3. So sánh CTR trước/sau lần retrain gần nhất
4. Spot-check warm user: `source=lightgcn`, `reason=model_ranked`
