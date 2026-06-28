# Runbook: Chạy kết quả LightGCN + MovieLens 32M từ A-Z

Pipeline tổng quan:

```
ml-32m.zip
    ↓  scripts/import_movielens.py
artifacts/datasets/  (train/val/test parquet + mappings)
    ↓  scripts/train_offline.py
artifacts/models/lightgcn/latest/  (embeddings + manifest)
    ↓  python -m app.training_pipeline.evaluate
kết quả HR@10, NDCG@10 in ra màn hình
    ↓  (tùy chọn) uvicorn app.main:app
API recommendations tại http://localhost:8000
```

---

## Yêu cầu

- Python 3.12+
- Docker Desktop đang chạy
- File `~/Downloads/ml-32m.zip` (đã download)
- RAM >= 8 GB (training full ml-32m cần ~3-4 GB)
- Thời gian training: **~30–90 phút** trên CPU tùy máy

---

## Bước 1 — Khởi động infra (Postgres + Redis)

> Chỉ cần Postgres và Redis cho recommendation backend. Không cần Kafka, MongoDB.

```bash
cd /Users/quanghuy/Code-and-chill/MSS301-MovieRecomendSystem

# Khởi động chỉ postgres và redis
docker compose -f docker-compose.infra.yml up -d postgres redis

# Kiểm tra đã sẵn sàng
docker compose -f docker-compose.infra.yml ps
```

Chờ đến khi cả hai service ở trạng thái `healthy` (khoảng 10-15 giây).

---

## Bước 2 — Setup Python environment

```bash
cd recommendation_backend

# Tạo virtual environment
python3 -m venv .venv
source .venv/bin/activate   # macOS/Linux
# Hoặc trên Windows: .venv\Scripts\activate

# Cài dependencies
pip install -e ".[dev]"
```

---

## Bước 3 — Cấu hình `.env`

```bash
cp .env.example .env
```

Mở `.env` và **sửa DATABASE_URL** (user là `root`, không phải `postgres`):

```env
DATABASE_URL=postgresql+psycopg://root:password@localhost:5432/movie_recommendation_db
REDIS_URL=redis://localhost:6379/0

# Các giá trị khác giữ nguyên mặc định
RECOMMENDER_CACHE_BACKEND=memory
RECOMMENDER_RATE_LIMIT_BACKEND=memory
GRAPH_RAG_ENABLED=false
```

> **Lý do**: docker-compose.infra.yml tạo postgres với `POSTGRES_USER=root`, không phải `postgres`.

---

## Bước 4 — Chạy database migrations

```bash
# Vẫn trong recommendation_backend/, venv đã activate
alembic upgrade head
```

Kết quả mong đợi: `Running upgrade -> xxx, ...` không có lỗi.

---

## Bước 5 — Import MovieLens 32M

Script này đọc `~/Downloads/ml-32m.zip`, tự extract, rồi thực hiện:
- Lọc ratings >= 4.0 → implicit positive feedback
- Per-user temporal leave-two-out split (đúng methodology trong paper)
- Lưu ra `artifacts/datasets/`

```bash
# Vẫn trong recommendation_backend/
python scripts/import_movielens.py
```

Nếu zip ở vị trí khác:

```bash
python scripts/import_movielens.py --ml-zip /path/to/ml-32m.zip
```

**Output mong đợi:**

```
[1/5] Loading ~/Downloads/ml-32m/ratings.csv ...
      32,000,204 total ratings loaded
[2/5] Filter rating >= 4.0: 15,938,231 positive interactions
[3/5] Per-user temporal leave-two-out split ...
      Eligible users (>= 3 interactions): 198,979
      Train: 15,540,273 | Val: 198,979 (198,979 users) | Test: 198,979 (198,979 users)
[4/5] Building user/movie mappings ...
      200,948 users | 83,239 movies
[5/5] Saving artifacts ...
Done! Artifacts saved to artifacts/datasets/
```

> Bước này mất khoảng **3-8 phút** (đọc 32M dòng CSV).

---

## Bước 6 — Training LightGCN

Script này train LightGCN với 1 full forward pass mỗi epoch (efficient), có early stopping theo Val NDCG@10.

```bash
python scripts/train_offline.py
```

**Tham số mặc định** (khớp paper):
- `--epochs 200` — tối đa 200 epochs
- `--pairs-per-epoch 524288` — ~512K BPR pairs mỗi epoch
- `--patience 10` — early stopping sau 10 eval không cải thiện
- `--eval-every 5` — evaluate mỗi 5 epochs
- `--embedding-dim 64` — embedding dimension
- `--num-layers 2` — số graph layers

**Để chạy đúng như paper** (cần thêm RAM và thời gian):

```bash
python scripts/train_offline.py \
  --epochs 200 \
  --pairs-per-epoch 1048576 \
  --patience 10 \
  --eval-every 5 \
  --embedding-dim 64 \
  --num-layers 2 \
  --lr 0.001
```

**Để chạy nhanh hơn** (kết quả thấp hơn paper nhưng nhanh trong 10-15 phút):

```bash
python scripts/train_offline.py \
  --epochs 50 \
  --pairs-per-epoch 262144 \
  --patience 5 \
  --eval-every 5
```

**Output mong đợi:**

```
============================================================
LightGCN Offline Training — MovieLens 32M
============================================================
[1/4] Loading dataset ...
      Users: 200,948 | Movies: 83,239 | Train interactions: 15,540,273
[2/4] Building normalized adjacency matrix ...
      Adjacency: 284,187 nodes, 31,080,546 non-zeros
[3/4] Training (200 max epochs, early stopping patience=10) ...
Epoch   1/200 | BPR Loss: 0.6931
Epoch   2/200 | BPR Loss: 0.6848
...
Epoch   5/200 | BPR Loss: 0.5921
      [eval sample=1000] HR@10=0.0231 | NDCG@10=0.0112
      *** New best! Epoch 5, NDCG@10=0.0112 ***
...
Epoch  70/200 | BPR Loss: 0.3142
      [eval sample=1000] HR@10=0.0441 | NDCG@10=0.0224
      *** New best! Epoch 70, NDCG@10=0.0224 ***
...
Early stopping at epoch 120. Best: epoch 70, NDCG@10=0.0224
[4/4] Saving best model (epoch 70, Val NDCG@10=0.0224) ...

Model saved: artifacts/models/lightgcn/lightgcn_20260627_XXXXXX
Best epoch:  70
Val NDCG@10: 0.0224
```

---

## Bước 7 — Evaluate (lấy kết quả cuối)

Bước này tính HR@10, NDCG@10, Recall@10, Precision@10, Coverage trên **toàn bộ test set**.

```bash
python -m app.training_pipeline.evaluate
```

> Lưu ý: eval toàn bộ 198K test users sẽ mất **15-30 phút** do phải score 83K movies cho mỗi user.
> Kết quả được lưu vào `artifacts/models/lightgcn/latest/evaluation.json`.

**Output mong đợi** (kết quả tương đương paper):

```json
{
  "model_version": "lightgcn_20260627_...",
  "k": 10,
  "metrics": {
    "test": {
      "hr@10": 0.0446,
      "ndcg@10": 0.0225,
      "recall@10": 0.0446,
      "precision@10": 0.0045,
      "coverage": 0.0050,
      "popularity_bias": 0.72
    }
  },
  "baselines": {
    "test": {
      "popular": {
        "hr@10": 0.0442,
        "ndcg@10": 0.0222
      }
    }
  }
}
```

**So sánh với paper:**

| Model            | HR@10  | NDCG@10 |
|-----------------|--------|---------|
| Popularity       | 0.0442 | 0.0222  |
| LightGCN         | 0.0446 | 0.0225  |
| LightGCN + Graph | 0.0554 | 0.0284  |

---

## Bước 8 (Tùy chọn) — Khởi động API và gọi recommendations

```bash
# Vẫn trong recommendation_backend/, venv đã activate
uvicorn app.main:app --reload --port 8000
```

Mở tab khác và kiểm tra:

```bash
# Health check
curl http://localhost:8000/health

# Readiness check
curl http://localhost:8000/readyz

# Lấy recommendations cho user (user_id là string ID từ MovieLens)
curl "http://localhost:8000/recommendations/home?user_id=1&limit=10"

# Swagger UI
open http://localhost:8000/docs
```

> Lần đầu start, model được load từ `artifacts/models/lightgcn/latest/` vào memory.
> `/readyz` sẽ trả về `"model": "ok"` thay vì `"fallback_available"` khi model đã load.

---

## Troubleshooting

### `psycopg.OperationalError: password authentication failed for user "postgres"`

Sửa DATABASE_URL trong `.env`:
```env
DATABASE_URL=postgresql+psycopg://root:password@localhost:5432/movie_recommendation_db
```

### `FileNotFoundError: artifacts/datasets/train.parquet`

Chạy bước 5 trước: `python scripts/import_movielens.py`

### `ValueError: MANIFEST_MISMATCH`

Model artifact và dataset không cùng phiên bản. Chạy lại evaluate với flag:

```bash
python -c "
from app.training_pipeline.evaluate import evaluate_latest
import json
print(json.dumps(evaluate_latest(allow_manifest_mismatch=True), indent=2))
"
```

### Training bị `killed` hoặc OOM

Giảm `--pairs-per-epoch`:
```bash
python scripts/train_offline.py --pairs-per-epoch 131072
```

### Training quá chậm

Kiểm tra PyTorch đang dùng gì:
```python
import torch
print(torch.backends.mps.is_available())  # macOS Apple Silicon
print(torch.cuda.is_available())          # NVIDIA GPU
```

Nếu có MPS (Mac M1/M2/M3/M4), thêm device support vào training script bằng cách đặt biến:
```bash
PYTORCH_ENABLE_MPS_FALLBACK=1 python scripts/train_offline.py
```
*(hiện tại script chạy CPU, việc thêm MPS/CUDA sẽ cần sửa script)*

---

## Cấu trúc artifacts sau khi chạy xong

```
recommendation_backend/artifacts/
├── datasets/
│   ├── manifest.json          # dataset metadata + split stats
│   ├── user_mapping.json      # userId → user_index (0-indexed)
│   ├── movie_mapping.json     # movieId → movie_index (0-indexed)
│   ├── train.parquet          # ~15.5M interactions
│   ├── val.parquet            # 198,979 interactions (1 per user)
│   ├── test.parquet           # 198,979 interactions (1 per user)
│   └── interactions.parquet   # tất cả combined
└── models/
    └── lightgcn/
        ├── latest/            # symlink đến best model
        │   ├── manifest.json
        │   ├── model.pt
        │   ├── user_embeddings.npy   # (num_users, 64)
        │   ├── movie_embeddings.npy  # (num_movies, 64)
        │   ├── user_mapping.json
        │   ├── movie_mapping.json
        │   └── evaluation.json       # kết quả HR@10, NDCG@10
        └── lightgcn_20260627_XXXXX/  # versioned artifact
            └── ...
```
