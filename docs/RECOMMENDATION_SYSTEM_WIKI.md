# LauPhim Recommendation System Wiki

> Tài liệu nguồn cho luồng gợi ý phim của LauPhim. Các liên kết **Mở code** dùng đường dẫn tương đối và line anchor, có thể bấm trực tiếp trên GitHub để đi tới phần triển khai tương ứng.

## 1. Mục tiêu nghiệp vụ

Recsys trả lời ba câu hỏi khác nhau:

1. **Home recommendation**: người dùng này nên xem gì tiếp theo?
2. **Trending**: nội dung nào đang nhận tín hiệu tích cực gần đây?
3. **Similar movies**: phim nào giống phim đang xem?

Search là một hệ thống riêng. Meilisearch tìm theo ý định truy vấn; recsys học từ hành vi và lịch sử người dùng.

Các API công khai của recommendation service nằm tại [router.py – Mở code](../recommendation_backend/app/recommendation_service/router.py#L31-L94).

## 2. Kiến trúc tổng thể

```mermaid
flowchart LR
    U["Người dùng trên FE"] --> C["Core service"]
    C -->|"view, play, progress, rating, reaction, favorite"| E["Recommendation events"]
    E --> D[("Recommendation PostgreSQL")]
    D --> P["Candidate generators"]
    P --> R["LightGCN / fallback ranking"]
    R --> F["Availability, seen, blocked, fatigue, dedupe"]
    F --> V["Diversity + exploration"]
    V --> U
    V --> T["Impression telemetry"]
    U -->|"click, play, dislike"| T
    T --> A["Ops dashboard / A-B analysis"]
    D --> B["Offline dataset + training"]
    B --> G["Safety + metric gates"]
    G --> M["Model registry / promote / rollback"]
    M --> R
```

| Thành phần | Trách nhiệm | Code |
|---|---|---|
| Core event publisher | Chuyển hành vi từ ứng dụng chính sang recsys | [RecommendationEventPublisher.java](../core-service/src/main/java/com/movie/userservice/service/RecommendationEventPublisher.java#L16-L71) |
| Event API | Nhận và lưu interaction | [event_service/router.py](../recommendation_backend/app/event_service/router.py#L10-L38) |
| Home pipeline | Chọn cold-start, low-history hoặc model path | [recommendation_service/service.py](../recommendation_backend/app/recommendation_service/service.py#L68-L235) |
| Candidate generators | Trending, content-based, co-visitation, latest | [candidate_generators.py](../recommendation_backend/app/recommendation_service/candidate_generators.py#L10-L134) |
| LightGCN serving | Chấm điểm user–movie từ embeddings | [model_serving_service/service.py](../recommendation_backend/app/model_serving_service/service.py#L25-L86) |
| Production filters | Loại phim không hợp lệ hoặc không nên lặp lại | [filters.py](../recommendation_backend/app/recommendation_service/filters.py#L4-L85) |
| Diversity/exploration | Chống lặp nội dung và thu tín hiệu long-tail | [reranker.py](../recommendation_backend/app/recommendation_service/reranker.py#L6-L86) |
| Online telemetry | Impression, feedback, KPI, experiment | [online_router.py](../recommendation_backend/app/recommendation_service/online_router.py#L26-L132) |
| Model registry | Load, promote, rollback và audit model | [model_serving_service/router.py](../recommendation_backend/app/model_serving_service/router.py#L26-L111) |

## 3. Tín hiệu người dùng

Mỗi interaction được chuyển thành `event_weight`. Trọng số dương thể hiện quan tâm; trọng số âm thể hiện phản hồi không mong muốn.

| Hành động | Event | Trọng số | Ý nghĩa |
|---|---|---:|---|
| Mở chi tiết | `view_detail` | +1 | Quan tâm nhẹ |
| Click từ Search | `search_click` | +1 | Có ý định tìm hiểu |
| Bấm phát | `play` | +2 | Ý định xem rõ hơn |
| Xem dưới 50% | `watch_progress` | +1 | Tín hiệu xem yếu |
| Xem từ 50% | `watch_progress` | +3 | Tín hiệu xem mạnh |
| Xem hoàn tất | `watch_complete` | +5 | Mức phù hợp cao |
| Like | `like` | +4 | Phản hồi tích cực rõ ràng |
| Thêm My List | `favorite` | +6 | Ý định lưu/xem rất mạnh |
| Bỏ My List | `unfavorite` | -6 | Không còn muốn lưu |
| Dislike | `dislike` | -3 | Phản hồi tiêu cực |
| Rating 1–5 | `rating` | -4, -2, +1, +4, +6 | Tín hiệu tường minh theo mức sao |

- Bảng trọng số: [event_service/service.py – Mở code](../recommendation_backend/app/event_service/service.py#L5-L28)
- Lưu event và làm mới cache version của user: [event_service/repository.py – Mở code](../recommendation_backend/app/event_service/repository.py#L10-L29)
- Rating phát event: [MovieRatingServiceImpl.java – Mở code](../core-service/src/main/java/com/movie/userservice/service/impl/MovieRatingServiceImpl.java#L27-L54)
- Watch progress/completion phát event: [WatchProgressServiceImpl.java – Mở code](../core-service/src/main/java/com/movie/userservice/service/impl/WatchProgressServiceImpl.java#L35-L72)
- Favorite/unfavorite phát event: [WatchlistServiceImpl.java – Mở code](../core-service/src/main/java/com/movie/userservice/service/impl/WatchlistServiceImpl.java#L37-L74)

### Tín hiệu được dùng ở đâu?

1. **Chọn recommendation ladder** bằng số event dương.
2. **Lập hồ sơ sở thích** từ metadata các phim gần đây.
3. **Tính trending** bằng tổng trọng số có time decay.
4. **Tạo co-visitation** từ hành vi của những user cùng quan tâm seed movies.
5. **Tạo training dataset** cho LightGCN.
6. **Chặn nội dung** với dislike, rating thấp hoặc unfavorite.
7. **Invalidation cache** để request sau phản ánh hành vi mới.

## 4. Recommendation ladder

```mermaid
flowchart TD
    A["Đếm positive events"] --> B{"Số event"}
    B -->|"0"| C["Cold start: trending + latest"]
    B -->|"1–4"| D["Low history: content-based"]
    B -->|">= 5"| E["Warm path: candidate pool"]
    E --> F{"User/model có embedding?"}
    F -->|"Có"| G["LightGCN ranking"]
    F -->|"Không"| H["Content-based fallback"]
    C --> I["Filters + diversity + exploration"]
    D --> I
    G --> I
    H --> I
```

Ngưỡng mặc định `recommendation_min_model_events = 5` được cấu hình tại [core/config.py](../recommendation_backend/app/core/config.py#L30-L48).

### 4.1 Cold-start: chưa có event dương

- Lấy trending theo interaction gần đây.
- Nếu không đủ số lượng, bổ sung phim mới.
- Reason: `trending_fallback`; ladder trên dashboard: `cold_start`.
- Code: [home cold-start branch](../recommendation_backend/app/recommendation_service/service.py#L105-L137).

### 4.2 Low-history: có 1–4 event dương

- Đọc tối đa 10 interaction gần nhất.
- Tổng hợp thể loại và quốc gia thường xuất hiện.
- Lấy phim cùng metadata, thiếu thì bổ sung phim mới.
- Reason: `content_based_history`; ladder: `low_history`.
- Code: [home low-history branch](../recommendation_backend/app/recommendation_service/service.py#L139-L168), [content-based generator](../recommendation_backend/app/recommendation_service/candidate_generators.py#L35-L63).

### 4.3 Warm path: từ 5 event dương

Candidate pool chia gần đều cho bốn nguồn:

1. Content-based theo lịch sử.
2. Co-visitation trong 30 ngày.
3. Trending.
4. Latest.

Candidate sau đó được LightGCN xếp hạng. Nếu model hoặc mapping không dùng được, hệ thống chuyển sang `content_based_fallback` thay vì trả lỗi.

- Candidate pool: [service.py](../recommendation_backend/app/recommendation_service/service.py#L325-L339)
- Co-visitation: [candidate_generators.py](../recommendation_backend/app/recommendation_service/candidate_generators.py#L66-L126)
- LightGCN ranking branch: [service.py](../recommendation_backend/app/recommendation_service/service.py#L170-L218)

## 5. Trending được tính như thế nào?

Trending không phải chỉ là lượt xem. Trong cửa sổ mặc định 7 ngày:

```text
movie_score = Σ(event_weight × 0.5 ^ (age_days / 3))
```

- Event mới có giá trị cao hơn event cũ.
- Điểm giảm một nửa sau mỗi 3 ngày.
- Chỉ giữ phim có tổng điểm dương.
- Rating mới nhất thay thế rating cũ của cùng user–movie.
- Không đủ phim thì bổ sung latest.

Code: [top_movies_by_weight](../recommendation_backend/app/event_service/repository.py#L69-L112), [trending_candidates](../recommendation_backend/app/recommendation_service/candidate_generators.py#L10-L32).

Home hero dùng behavioral trending rồi mới fallback catalog: [MovieCatalogServiceImpl.java](../core-service/src/main/java/com/movie/userservice/service/impl/MovieCatalogServiceImpl.java#L143-L183).

## 6. LightGCN làm gì?

LightGCN học hai embedding:

- `user_embedding`: biểu diễn sở thích của user.
- `movie_embedding`: biểu diễn vị trí của phim trong đồ thị interaction.

Điểm phục vụ online về bản chất là độ phù hợp giữa embedding user và movie. Model học bằng BPR loss: phim tương tác dương phải có điểm cao hơn negative sample.

- Kiến trúc LightGCN: [lightgcn_model.py](../recommendation_backend/app/model_serving_service/lightgcn_model.py#L6-L35)
- Training loop và BPR: [train_lightgcn.py](../recommendation_backend/app/training_pipeline/train_lightgcn.py#L52-L155)
- Online scoring: [model_serving_service/service.py](../recommendation_backend/app/model_serving_service/service.py#L25-L86)

### Similar movies

Trang chi tiết ưu tiên cosine/dot-product proximity giữa movie embeddings. Nếu seed movie chưa có embedding, hệ thống dùng chung thể loại/quốc gia; nếu vẫn thiếu thì dùng latest.

Code: [similar recommendation](../recommendation_backend/app/recommendation_service/service.py#L237-L307), [embedding similarity](../recommendation_backend/app/recommendation_service/service.py#L342-L387).

## 7. Filtering, diversity và exploration

### Production filters

Pipeline loại:

- Phim đã nằm trong tập `seen`.
- Phim dislike, rating âm hoặc unfavorite.
- Phim inactive/deleted/unavailable.
- Phim thiếu `movie_id`, `slug` hoặc `title`.
- Phim trùng.
- Phim vượt age rating nếu có policy tuổi.

Code: [filters.py](../recommendation_backend/app/recommendation_service/filters.py#L4-L85), [seen/blocked queries](../recommendation_backend/app/event_service/repository.py#L39-L59).

### Fatigue

Phim được hiển thị ít nhất 6 lần trong 14 ngày nhưng không có click/play sẽ tạm bị loại khỏi shelf của user đó.

Cấu hình: [core/config.py](../recommendation_backend/app/core/config.py#L45-L49), truy vấn fatigue: [online_repository.py](../recommendation_backend/app/recommendation_service/online_repository.py#L181-L229).

### Diversity

Mỗi phim cùng thể loại/quốc gia với các phim đã chọn bị trừ một phần điểm, tránh shelf toàn một loại nội dung.

Code: [diversity_rerank](../recommendation_backend/app/recommendation_service/reranker.py#L48-L86).

### Exploration A/B

- Experiment mặc định: `home_exploration_v1`.
- Chia user ổn định `control:50`, `explore:50`.
- Nhánh explore thay khoảng 10% slot cuối bằng candidate chưa chọn.
- Mục tiêu: thu tín hiệu cho phim mới/long-tail và giảm feedback-loop bias.

Code: [experiments.py](../recommendation_backend/app/recommendation_service/experiments.py#L1-L62), [apply_exploration](../recommendation_backend/app/recommendation_service/reranker.py#L10-L45).

## 8. Cache và độ tươi

Home recommendation cache theo:

```text
user_id + model_version + graph_version + user_event_version + limit
```

Mỗi event mới tăng `user_event_version`, khiến cache key cũ không còn được dùng. TTL mặc định 900 giây và Docker sử dụng Redis.

- Cache key/invalidation: [cache.py](../recommendation_backend/app/recommendation_service/cache.py#L83-L134)
- Config cache: [core/config.py](../recommendation_backend/app/core/config.py#L59-L67)

## 9. Impression và feedback attribution

`served` chỉ nói backend đã trả item. Muốn đo chất lượng phải có chuỗi:

```text
served → exposed → click → play / dislike
```

- Impression ghi `request_id`, position, model version, reason, source và experiment variant.
- Feedback phải gắn lại đúng impression/request để CTR và play-through có ý nghĩa.
- FE có telemetry outbox để retry khi mạng lỗi.

Code:

- Backend impression logging: [online_repository.py](../recommendation_backend/app/recommendation_service/online_repository.py#L112-L179)
- Feedback attribution: [online_repository.py](../recommendation_backend/app/recommendation_service/online_repository.py#L231-L289)
- FE telemetry outbox: [reco-telemetry-outbox.ts](../../MSS301-MovieRecomendSystem-FE/app/lib/reco-telemetry-outbox.ts#L1-L92)
- FE recommendation shelf: [personalized-recommendations.tsx](../../MSS301-MovieRecomendSystem-FE/app/components/personalized-recommendations.tsx#L115-L495)

## 10. Training pipeline

```mermaid
flowchart LR
    A["Recommendation events"] --> B["Build dataset"]
    B --> C["Time decay + aggregate user/movie"]
    C --> D["Temporal train/val/test split"]
    D --> E["Train LightGCN"]
    E --> F["Offline evaluation"]
    F --> G["Export candidate artifact"]
    G --> H{"Metric + safety gates"}
    H -->|"Pass"| I["Promote"]
    H -->|"Fail"| J["Giữ model active"]
    I --> K["Hot reload"]
```

### Dataset

- Rating cũ bị thay bởi rating mới nhất.
- Event được gom theo user–movie.
- Chỉ tổng score dương đi vào collaborative training.
- Time decay training có half-life mặc định 90 ngày.
- Split theo thời gian, không random split.

Code: [build_dataset.py](../recommendation_backend/app/training_pipeline/build_dataset.py#L13-L120), [split.py](../recommendation_backend/app/training_pipeline/split.py#L1-L98).

### Điều kiện tối thiểu

Training gate mặc định:

- Ít nhất 10 interactions.
- Ít nhất 2 users.
- Ít nhất 2 movies.

Production promotion gate:

- Ít nhất 1.000 interactions.
- Ít nhất 100 users.
- Ít nhất 100 movies.
- Không chứa user ID synthetic/seed nếu policy đang bật.
- HR@10 ≥ 0,10.
- NDCG@10 ≥ 0,05.
- Popularity bias ≤ 0,80.

Cấu hình: [core/config.py](../recommendation_backend/app/core/config.py#L50-L81), safety gate: [artifact_safety.py](../recommendation_backend/app/model_serving_service/artifact_safety.py#L43-L79), metric gate: [registry_cli.py](../recommendation_backend/app/model_serving_service/registry_cli.py#L180-L203).

### Lệnh vận hành

```bash
cd recommendation_backend
python -m app.training_pipeline.build_dataset
python -m app.training_pipeline.train_lightgcn
python -m app.training_pipeline.evaluate
python -m app.training_pipeline.export_artifacts
python -m app.model_serving_service.registry_cli promote --model-version lightgcn_YYYYMMDD_HHMMSS
```

Runbook chi tiết: [OPS_RUNBOOK.md](../recommendation_backend/docs/OPS_RUNBOOK.md#L60-L96).

## 11. Model registry và thao tác admin

| Thao tác | Ý nghĩa | Code |
|---|---|---|
| Reload | Nạp lại artifact active mà không restart service | [router.py](../recommendation_backend/app/model_serving_service/router.py#L31-L56) |
| Promote | Kiểm tra artifact, metric, inference rồi activate | [registry_cli.py](../recommendation_backend/app/model_serving_service/registry_cli.py#L69-L135) |
| Rollback | Khôi phục model archived gần nhất | [registry_cli.py](../recommendation_backend/app/model_serving_service/registry_cli.py#L138-L178) |
| Audit | Lưu actor, lý do, model trước/sau | [models.py](../recommendation_backend/app/model_serving_service/models.py#L38-L75) |

Admin dashboard gọi recommendation service qua:

- [AdminRecommendationsController.java](../core-service/src/main/java/com/movie/userservice/controller/AdminRecommendationsController.java#L21-L100)
- [AdminRecommendationsServiceImpl.java](../core-service/src/main/java/com/movie/userservice/service/impl/AdminRecommendationsServiceImpl.java#L24-L151)
- [FE recommendations dashboard](../../MSS301-MovieRecomendSystem-FE/app/dashboard/recommendations/page.tsx#L1)

## 12. Cách đọc dashboard

| Chỉ số | Ý nghĩa | Dùng để quyết định |
|---|---|---|
| Served | Số item backend đã trả | Tải phục vụ, không phải số user thực sự thấy |
| Exposed | Item đã xuất hiện thực tế trên viewport | Mẫu hợp lệ cho CTR |
| Delivery rate | `exposed / served` | Thấp nghĩa là telemetry hoặc UI delivery có vấn đề |
| CTR | `click / exposed` | Sức hấp dẫn ban đầu |
| Play-through | `play / click` | Click có chuyển thành xem hay không |
| Dislike rate | `dislike / exposed` | Guardrail chất lượng |
| Path mix | Tỷ lệ model/cold-start/content fallback | Model có thật sự phục vụ phần lớn traffic không |
| Coverage | Số phim khác nhau được expose | Tránh chỉ lặp vài phim hot |
| Staleness | Tuổi của exposure mới nhất | Telemetry có còn chảy không |
| Tín hiệu người xem | Số hành vi và tổng điểm đóng góp | Có thể đổi phạm vi toàn nền tảng, một phim hoặc một người xem |
| Từ gợi ý | Tín hiệu truy ngược được về một slate Recsys | Tách tác động của Recsys khỏi tương tác tự nhiên trên catalog |

KPI và path mix được tổng hợp tại [online_repository.py](../recommendation_backend/app/recommendation_service/online_repository.py#L291-L486). Phân tích confidence/lift/guardrail của A/B test nằm tại [ops_analytics.py](../recommendation_backend/app/recommendation_service/ops_analytics.py#L276-L359).

Thống kê tín hiệu đa phạm vi đi qua API [`/recommendations/ops/signals`](../recommendation_backend/app/recommendation_service/online_router.py), được tổng hợp tại [signal_summary](../recommendation_backend/app/recommendation_service/ops_analytics.py) và hiển thị tại [FE recommendations dashboard](../../MSS301-MovieRecomendSystem-FE/app/dashboard/recommendations/page.tsx). Quy tắc điểm luôn lấy từ [event_service/service.py](../recommendation_backend/app/event_service/service.py), không sao chép cứng sang frontend.

## 13. Reason codes

| Reason | Khi xuất hiện |
|---|---|
| `model_ranked` | LightGCN đã xếp hạng |
| `content_based_history` | User có ít lịch sử, dùng metadata |
| `trending_fallback` | User cold-start |
| `content_based_fallback` | Đủ history nhưng model không dùng được |
| `similar_movie_metadata` | Similar-by-movie fallback theo metadata |
| `embedding_similar` | Similar bằng movie embedding |
| `exploration` | Slot thử nghiệm phim mới/long-tail |
| `safe_latest_fallback` | Candidate sau filter không đủ, bổ sung catalog an toàn |

Mapping reason → ladder: [online_repository.py](../recommendation_backend/app/recommendation_service/online_repository.py#L475-L486).

## 14. Known limitations cần theo dõi

1. **Seen đang quá rộng**: mọi event dương, kể cả `view_detail` và `search_click`, đều đưa phim vào tập seen. Về nghiệp vụ nên cân nhắc chỉ coi `play` hoặc watch progress đạt ngưỡng là “đã xem”. Code: [get_seen_movie_ids](../recommendation_backend/app/event_service/repository.py#L39-L45).
2. **Content-based đọc cả history âm**: generator hiện duyệt `history[:10]` mà không lọc `event_weight > 0`; phim dislike gần đây có thể vô tình ảnh hưởng genre profile. Code: [content_based_candidates](../recommendation_backend/app/recommendation_service/candidate_generators.py#L35-L63).
3. **Event delivery từ core là fail-soft**: lỗi gửi chỉ được log, chưa có durable outbox/Kafka cho training events. Restart/network outage có thể mất tín hiệu. Code: [RecommendationEventPublisher.java](../core-service/src/main/java/com/movie/userservice/service/RecommendationEventPublisher.java#L29-L70).
4. **Metadata dependency**: candidate enrichment còn phụ thuộc PhimAPI; timeout hoặc ID mismatch làm tăng fallback/drop.
5. **Model runtime phải khớp source**: image cũ có thể vẫn load artifact legacy chưa đạt safety gate mới. Sau thay đổi gate cần rebuild recommendation-service và kiểm tra `/readyz`, model versions, `production_eligible`.

## 15. Checklist điều tra khi gợi ý không đúng

1. Mở debug user và kiểm tra `positive_event_count`, `top_genres`, `model_in_mapping`.
2. Kiểm tra từng item: `reason`, `source`, `reason_detail`.
3. Xác nhận event mới đã vào `/events/users/{user_id}/history`.
4. Kiểm tra `path_mix`: request đang chạy model hay fallback.
5. Kiểm tra availability/metadata/seen/fatigue có loại candidate không.
6. Kiểm tra model active có chứa user và movie mapping không.
7. Kiểm tra delivery rate và telemetry staleness trước khi tin CTR.
8. Nếu chất lượng giảm sau promote, dùng audit rồi rollback với lý do rõ ràng.

Admin debug endpoints: [online_router.py](../recommendation_backend/app/recommendation_service/online_router.py#L106-L161). Runbook xử lý sự cố: [OPS_RUNBOOK.md](../recommendation_backend/docs/OPS_RUNBOOK.md#L1-L96).

## 16. Trạng thái runtime tham khảo

Snapshot ngày **2026-07-24** trên môi trường local:

- Active model: `lightgcn_20260714_161234`.
- Model mapping: 7 users, 10 movies.
- Ngưỡng model path: 5 positive events/user.
- Experiment: `control:50`, `explore:50`, epsilon 0,1.
- Fatigue: 6 impressions / 14 ngày.

Đây chỉ là snapshot vận hành, không phải cấu hình bất biến. Nguồn đúng tại thời điểm kiểm tra là API `/recommendations/ops/overview` và các file config được liên kết ở trên.
