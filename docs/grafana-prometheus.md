# Hướng dẫn chi tiết Giám sát hệ thống với Prometheus & Grafana

Khi mới bắt đầu nhìn vào Grafana, bạn sẽ thấy hàng trăm biểu đồ và con số nhảy múa. Điều này rất dễ gây "ngợp". Tuy nhiên, ở góc độ một Software Engineer, bạn chỉ cần tập trung vào **20% các biểu đồ quan trọng nhất** phản ánh sức khỏe của hệ thống. 

Tài liệu này sẽ hướng dẫn bạn cách setup và tập trung vào những "chỉ số sống còn" (Vital Metrics) của hệ thống Movie Recommendation.

---

## 1. Phân biệt vai trò
* **Prometheus (`http://localhost:9090`):** Đóng vai trò là "Người thu thập" (Scraper) và "Cơ sở dữ liệu" (Time-series DB). Prometheus tự động đi đến các service mỗi 15 giây để gom dữ liệu mang về cất trữ. Giao diện của Prometheus chủ yếu dùng để **Query/Debug nhanh** khi cần (bằng ngôn ngữ PromQL).
* **Grafana (`http://localhost:3002`):** Đóng vai trò là "Hoạ sĩ" (Visualizer). Grafana không tự lưu dữ liệu mà nó sẽ hỏi Prometheus lấy dữ liệu ra để vẽ thành các Dashboard trực quan, dễ nhìn, dùng cho việc **Giám sát hằng ngày**.

---

## 2. Các bước Setup nhanh Dashboard (Cho người mới)

Thay vì tự vẽ biểu đồ, cộng đồng đã làm sẵn những Dashboard chuẩn công nghiệp. Bạn chỉ cần Import theo mã ID.

**Cách import Dashboard vào Grafana:**
1. Truy cập `http://localhost:3002` (User: `admin` / Pass: `admin`)
2. Ở menu bên trái, click vào **Dashboards** > Nhấn nút **New** > Chọn **Import**.
3. Nhập một trong các mã ID dưới đây vào ô "Import via grafana.com" và bấm **Load**.
4. Ở mục Prometheus (hoặc Data Source), chọn `Prometheus` từ menu thả xuống và bấm **Import**.

### Danh sách các Dashboard cần Import:
* **ID `4701` (JVM Micrometer):** Dành cho 4 service Spring Boot (`api-gateway`, `core-service`, `iam-service`, `discovery-server`).
* **ID `7589` (Kafka Exporter):** Dành cho hệ thống Kafka Broker.
* **ID `16864` (FastAPI Observability):** Dành cho Python `recommendation-service`.

---

## 3. Cần theo dõi những biểu đồ nào? (Tránh bị ngợp)

Khi mở Dashboard lên, bạn hãy lờ đi các thông số màu mè và chỉ tập trung vào các nhóm biểu đồ cốt lõi sau:

### 3.1. Đối với Spring Boot Apps (Dashboard ID: `4701`)
*Chọn application tương ứng ở góc trên cùng bên trái (ví dụ chọn `core-service`).*

1. **JVM Heap Memory (Bộ nhớ):**
   * **Nó là gì?** Lượng RAM mà ứng dụng Java đang ăn.
   * **Nhìn vào đâu?** Biểu đồ dạng dải phân cách "Used" và "Committed".
   * **Khi nào có báo động?** Khi đường "Used" liên tục đi lên chạm nóc (Max/Committed) mà không bao giờ rớt xuống. Đó là dấu hiệu của **Memory Leak** (rò rỉ bộ nhớ), app sắp bị văng lỗi `OutOfMemoryError` (OOM). Nếu đường này hình răng cưa (lên cao rồi tụt xuống) là rất khoẻ mạnh vì bộ dọn rác (Garbage Collector) đang làm tốt việc của mình.

2. **Process CPU Usage (Vi xử lý):**
   * **Nó là gì?** Mức độ làm việc của CPU dành cho app này.
   * **Khi nào có báo động?** Nếu CPU luôn ở mức > 80% trong thời gian dài, app đang xử lý những thuật toán quá nặng hoặc đang bị lặp vô hạn (infinite loop).

3. **Log Errors (Log lỗi):**
   * **Nó là gì?** Số lượng dòng log báo `ERROR` xuất hiện.
   * **Khi nào có báo động?** Bình thường nó phải = 0. Bất chợt nó tăng vọt, chứng tỏ trong code đang văng ra rất nhiều `Exception`. Bạn cần mở console/terminal lên xem ngay log.

---

### 3.2. Đối với Kafka (Dashboard ID: `7589`)
*Kafka là trái tim giao tiếp, nếu Kafka bệnh, dữ liệu sẽ kẹt.*

1. **Message in / byte in (Lượng dữ liệu vào):**
   * **Nó là gì?** Cho biết hệ thống đang sản xuất ra bao nhiêu event (vd: user click, user rate) mỗi giây.
   * **Tracking:** Biểu đồ này giúp bạn biết lúc nào hệ thống đang có "giờ cao điểm" (nhiều user tương tác).

2. **Consumer Lag (QUAN TRỌNG NHẤT):**
   * **Nó là gì?** Khoảng cách giữa việc Producer nhét tin nhắn vào và việc Consumer (ví dụ: `core-service`) lấy tin nhắn ra xử lý.
   * **Khi nào có báo động?** Tưởng tượng Lag như một hàng đợi ở siêu thị. Số Lag nên dao động quanh mức `0` đến `10`. Nếu số Lag tăng liên tục lên `100`, `1000`... có nghĩa là service của bạn xử lý quá chậm, tin nhắn đang bị kẹt lại. Cần phải tối ưu lại code xử lý hoặc tăng số lượng Consumer lên (Scale up).

---

### 3.3. Đối với FastAPI Recommendation (Dashboard ID: `16864`)
*Nơi chứa model AI chạy chậm nhất hệ thống.*

1. **Request Duration / Latency (Độ trễ API):**
   * **Nó là gì?** Thời gian để API gợi ý phim trả về kết quả (đo bằng ms hoặc giây).
   * **Khi nào có báo động?** Recommendation AI thường rất tốn tài nguyên. Nếu trung bình tốn quá 1-2 giây cho 1 request thì trải nghiệm user sẽ rất lag. Bạn cần nhìn biểu đồ này để biết có nên setup Redis Cache để chặn lại bớt request hay không.

2. **Request Rate (Số lượng request / s):**
   * Giúp bạn theo dõi service AI có đang bị "Spam" quá nhiều request không để tiến hành Rate Limit chặn đứng tại API Gateway.

---

## 4. Quy trình xử lý sự cố (Troubleshooting) bằng Grafana

Khi hệ thống bị lỗi hoặc phản hồi chậm, bạn hãy làm theo các bước "phá án" sau:

1. **Bước 1 (Check Mạng & Cửa ngõ):** Nhìn vào CPU và Memory của `api-gateway`. Nếu Gateway "chết", không ai vào được hệ thống.
2. **Bước 2 (Check Core logic):** Nhìn vào HTTP Error rate của `core-service` và `iam-service`. Xem có API nào đang văng lỗi 500 liên tục không.
3. **Bước 3 (Check Luồng Dữ Liệu Chìm):** Nhìn vào **Consumer Lag** của Kafka. Nếu API vẫn chạy nhưng dữ liệu phim gợi ý không được cập nhật, 90% là Kafka đang bị Lag, Consumer không kịp đọc event `movie.clicked` hoặc `movie.rated`.
4. **Bước 4 (Check Nút Thắt):** Mở dashboard của FastAPI (`recommendation-service`), check xem CPU hoặc Latency có đang cắm cờ đỏ (tốn quá nhiều thời gian) không.

> **Tips:** Hãy save sẵn 3 dashboard này làm "Favorite" (Bấm icon Ngôi sao trên Grafana) để khi cần có thể truy cập chỉ bằng 1 cú click!
