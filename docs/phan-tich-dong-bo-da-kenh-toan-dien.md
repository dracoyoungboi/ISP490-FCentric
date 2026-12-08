# Phân tích chuyên sâu & Kiểm toán toàn diện hệ thống đồng bộ sản phẩm đa kênh (FCentric Omnichannel)

> [!NOTE]
> **Phạm vi tài liệu:** Báo cáo phân tích kỹ thuật, nghiệp vụ, UX, lịch sử phát triển và chính sách nền tảng cho **7 nhóm vấn đề đồng bộ đa kênh** trên cả 4 sàn (**Shopify, Shopee, Lazada, TikTok Shop**). Tài liệu được chia theo đợt (**Batch 1: TASK 1–3**, **Batch 2: TASK 4–7**, **Final Plan: sau khi người dùng duyệt toàn bộ 7 task**) để đảm bảo độ sâu, chính xác và **chưa thay đổi bất kỳ mã nguồn ứng dụng nào**.

---

## 0. Thông tin chung, Nguồn đối chiếu & Bảng tiến độ

| Thuộc tính | Giá trị xác minh |
| :--- | :--- |
| **Ngày phân tích (Batch 1 + Batch 2)** | `2026-12-07` |
| **Nhánh & Commit nền** | `PhanAnh` @ `9ea1a621` → Batch 1 @ `41d9ab00` *(nhánh `origin/Dev` tại thời điểm `git fetch` có 24 commit mới hơn tới `3a38469a`, hoàn toàn thuộc module báo cáo/kế toán/người dùng/deploy, **không chạm** các tệp omnichannel được phân tích)* |
| **Quy chuẩn & Skill áp dụng** | [`AGENTS.md`](../AGENTS.md), [`.agents/rules/coding-standards.md`](../.agents/rules/coding-standards.md), [`.agents/rules/omnichannel-standards.md`](../.agents/rules/omnichannel-standards.md), `java-pro`, `api-design-principles`, `systematic-debugging`, `hunt-springboot` |
| **Tệp Backend đã đối chiếu** | [`KenhBanHang.java`](../backend/src/main/java/com/dev/backend/entities/KenhBanHang.java), [`KenhBanHangController.java`](../backend/src/main/java/com/dev/backend/controller/KenhBanHangController.java), [`KenhBanHangServiceImpl.java`](../backend/src/main/java/com/dev/backend/services/impl/entities/KenhBanHangServiceImpl.java), [`DongBoNgayService.java`](../backend/src/main/java/com/dev/backend/services/impl/entities/DongBoNgayService.java), [`KenhBanHangDongBoServiceImpl.java`](../backend/src/main/java/com/dev/backend/services/impl/entities/KenhBanHangDongBoServiceImpl.java), [`ThongBaoHeThongService.java`](../backend/src/main/java/com/dev/backend/services/impl/entities/ThongBaoHeThongService.java), [`SanPhamQuanAoController.java`](../backend/src/main/java/com/dev/backend/controller/SanPhamQuanAoController.java), [`SanPhamQuanAoService.java`](../backend/src/main/java/com/dev/backend/services/impl/entities/SanPhamQuanAoService.java), [`GiaBanBienTheService.java`](../backend/src/main/java/com/dev/backend/services/impl/entities/GiaBanBienTheService.java), [`TrangThaiDongBoSanPham.java`](../backend/src/main/java/com/dev/backend/entities/TrangThaiDongBoSanPham.java), [`TonKhoTongHopRepository.java`](../backend/src/main/java/com/dev/backend/repository/TonKhoTongHopRepository.java), [`ShopifyWebhookService.java`](../backend/src/main/java/com/dev/backend/services/shopify/ShopifyWebhookService.java), [`ShopifyWebhookWorker.java`](../backend/src/main/java/com/dev/backend/services/shopify/ShopifyWebhookWorker.java), [`ShopifyRealtimeRegistration.java`](../backend/src/main/java/com/dev/backend/services/shopify/ShopifyRealtimeRegistration.java), [`DonHangRealtime.java`](../backend/src/main/java/com/dev/backend/services/shopify/DonHangRealtime.java), [`ShopeeClient.java`](../backend/src/main/java/com/dev/backend/services/shopee/ShopeeClient.java), [`LazadaClient.java`](../backend/src/main/java/com/dev/backend/services/lazada/LazadaClient.java), [`TikTokShopClient.java`](../backend/src/main/java/com/dev/backend/services/tiktok/TikTokShopClient.java), [`InventoryChannelSyncJob.java`](../backend/src/main/java/com/dev/backend/workers/InventoryChannelSyncJob.java), [`OmnichannelOrderSyncJob.java`](../backend/src/main/java/com/dev/backend/workers/OmnichannelOrderSyncJob.java), [`OmnichannelTokenRefreshJob.java`](../backend/src/main/java/com/dev/backend/workers/OmnichannelTokenRefreshJob.java), [`SchedulingJob.java`](../backend/src/main/java/com/dev/backend/workers/SchedulingJob.java), [`DssSyncJob.java`](../backend/src/main/java/com/dev/backend/workers/DssSyncJob.java), [`AuditLogCleanupJob.java`](../backend/src/main/java/com/dev/backend/workers/AuditLogCleanupJob.java), [`ThongBaoCleanupJob.java`](../backend/src/main/java/com/dev/backend/workers/ThongBaoCleanupJob.java), [`PackingProofCleanupJob.java`](../backend/src/main/java/com/dev/backend/workers/PackingProofCleanupJob.java) |
| **Tệp Frontend đã đối chiếu** | [`BackofficeSidebar.jsx`](../frontend/src/components/backoffice/BackofficeSidebar.jsx), [`sidebar.config.js`](../frontend/src/components/backoffice/sidebar.config.js), [`ChannelMappingsPage.jsx`](../frontend/src/pages/channels/ChannelMappingsPage.jsx), [`ThaoTacDongBo.jsx`](../frontend/src/components/channel/ThaoTacDongBo.jsx), [`NutDongBoNgay.jsx`](../frontend/src/components/channel/NutDongBoNgay.jsx), [`ThanhNhacUyQuyen.jsx`](../frontend/src/components/channel/ThanhNhacUyQuyen.jsx), [`useDongBoNgay.js`](../frontend/src/components/channel/useDongBoNgay.js), [`tienDoDongBo.js`](../frontend/src/components/channel/tienDoDongBo.js), [`nhomLienKet.js`](../frontend/src/components/channel/nhomLienKet.js), [`ketQuaThaoTac.js`](../frontend/src/components/channel/ketQuaThaoTac.js), [`boNhoDongBo.js`](../frontend/src/components/channel/boNhoDongBo.js), [`ketNoiKenh.js`](../frontend/src/components/channel/ketNoiKenh.js), [`kenhDaKetNoi.js`](../frontend/src/components/channel/kenhDaKetNoi.js), [`SyncLogDetailSheet.jsx`](../frontend/src/components/channel/SyncLogDetailSheet.jsx), [`kenhBanHangService.js`](../frontend/src/services/kenhBanHangService.js) |
| **Tài liệu & Lịch sử Git** | Toàn bộ lịch sử Git của các contributor (`nguyendangkhang79`: 1630, `dracoyoungboi`: 822, `ducdm`: 80, `NGUYEN PHAN ANH`: 53, `khangndhe186523`: 32, `Nguyen Dang Khang`: 27, `tam59177`: 8); sổ lịch sử `17f0f971:audit.md` (tới `[AUDIT-142]`, trước commit [`637f60df`](../AGENTS.md) ngày 2026-11-25) |
| **Tài liệu sàn & Pháp chế** | Shopify Admin API (REST product/variant legacy deprecation & GraphQL cost-based leaky bucket), TikTok Shop API `v202309` (`PUT` vs `partial_edit` & kiểm duyệt v1/v2), Shopee Open Platform `v2` (`update_price`, `update_item`, Promotion Lock, Price Ratio, QC Review), Lazada Open Platform (`updatePriceQuantity`, campaign lock `501`, QC Review khi biến động giá mạnh), Nghị định `85/2021/NĐ-CP` |

### Tỷ lệ đóng góp trên 3 tệp trọng tâm & Ghi chú minh bạch về nguồn lịch sử prompt

- Thống kê commit theo tác giả trên 3 tệp lõi được kiểm toán trong Batch 1:
  - `KenhBanHangDongBoServiceImpl.java`: `dracoyoungboi` (171), `nguyendangkhang79` (22), `NGUYEN PHAN ANH` (7), `ducdm` (3).
  - `DongBoNgayService.java`: `nguyendangkhang79` (6), `ducdm` (2), `NGUYEN PHAN ANH` (2).
  - `ChannelMappingsPage.jsx`: `nguyendangkhang79` (26), `dracoyoungboi` (14), `NGUYEN PHAN ANH` (3).

> [!IMPORTANT]
> **Minh bạch về nguồn prompt của contributor:** Các đoạn hội thoại/prompt AI riêng của các thành viên khác (`nguyendangkhang79`, `ducdm`, `tam59177`, v.v.) **không được lưu trong Git** và không có trong workspace. Ý đồ thiết kế của họ trong báo cáo này được đối chiếu **100% từ nguồn xác thực có thật trong repo**: commit message (`git show`), chú thích thiết kế trong mã nguồn (ví dụ: `"PA1 chốt 19/10/2026"`), tài liệu `docs/`, và sổ kiểm toán lịch sử tại `17f0f971:audit.md`.

### Bảng tổng hợp tiến độ 7 Task

| Task | Nội dung phân tích | Trạng thái | Mã Audit |
| :--- | :--- | :--- | :--- |
| **TASK 1** | Vòng lặp thủ công *"Ngừng đồng bộ → Bật lại → Đẩy lên"* khi sửa thông tin sản phẩm trên cả 4 sàn | **Hoàn tất phân tích (Batch 1)** | `AUDIT-143` |
| **TASK 2** | Nút to `[Đồng bộ ngay]`, API liên kết, quan hệ với Cron Job & lý do thiết kế ban đầu | **Hoàn tất phân tích (Batch 1)** | `AUDIT-144` |
| **TASK 3** | Vì sao `[Đưa sản phẩm FCentric lên sàn…]` quét toàn bộ SP/biến thể + Đề xuất thiết kế UX hợp nhất | **Hoàn tất phân tích (Batch 1)** | `AUDIT-145` |
| **TASK 4** | Xử lý sự cố cấp Shop (khóa/mất kết nối/ban/hết hạn) & cấp Sản phẩm (ngừng KD/đóng băng/từ chối/xóa) trên 4 sàn | **Hoàn tất phân tích (Batch 2)** | `AUDIT-146` |
| **TASK 5** | Thiết kế nút đồng bộ tổng cạnh `+` ở Sidebar & 4 nút đồng bộ nhanh cho từng sàn | **Hoàn tất phân tích (Batch 2)** | `AUDIT-147` |
| **TASK 6** | Kiểm toán toàn bộ Cron Job đẩy tồn / lấy đơn / làm mới token / trạng thái sản phẩm trên 4 sàn | **Hoàn tất phân tích (Batch 2)** | `AUDIT-148` |
| **TASK 7** | Kiểm toán nút & API `[Tải sản phẩm từ sàn]` (tạo mới SP/biến thể/thuộc tính/màu sắc & cập nhật SKU đã liên kết) | **Hoàn tất phân tích (Batch 2)** | `AUDIT-149` |
| **FINAL PLAN** | Kế hoạch chỉnh sửa code theo từng phase (BE, DB migration, FE, i18n, Test, Atomic Commits) | Chờ review sau khi xong 7 task | — |

---

## Sổ Audit kiểm toán phân tích (Tiếp nối `[AUDIT-142]`)

> [!WARNING]
> **Ghi chú về tệp `audit.md` gốc:** Commit `637f60dff49d8ee44d4e28e24b9737fcec843191` (`nguyendangkhang79`, 2026-11-25 17:10:35 +07:00) đã xóa `audit.md` khỏi repo (mục cuối là `[AUDIT-142]` tại commit `17f0f971`), gỡ quy định ghi `audit.md` khỏi `AGENTS.md`, và giữ `audit.md` trong [`.gitignore`](../.gitignore#L9) để tránh xung đột số `AUDIT-xxx` khi gộp nhiều nhánh vào `Dev` *(dù [`.agents/rules/coding-standards.md`](../.agents/rules/coding-standards.md#L114-L120) vẫn còn nhắc mục 6)*. Do đó, chuỗi kiểm toán `AUDIT-143+` được ghi **trực tiếp tại đây** trong tài liệu phân tích để vừa lưu vết đầy đủ, vừa không gây xung đột với `.gitignore` hay nhánh `Dev`.

| Mã Audit | Thời gian | Tác giả | Phạm vi tệp kiểm toán | Tóm tắt phát hiện & RCA |
| :--- | :--- | :--- | :--- | :--- |
| **`AUDIT-143`** | `2026-12-07` | PhanAnh & Antigravity AI | `SanPhamQuanAoService`, `GiaBanBienTheService`, `TrangThaiDongBoSanPham`, `KenhBanHangController`, `KenhBanHangDongBoServiceImpl`, `ChannelMappingsPage`, `nhomLienKet.js`, `ShopifyWebhookService`, `ShopeeClient`, `LazadaClient`, `TikTokShopClient` | **TASK 1:** Xác định 3 nguyên nhân gốc gây vòng lặp *"Ngừng → Bật → Đẩy"*: (1) Màn sửa SP/giá không phát event và không có cờ `dirty` cho thông tin/giá/ảnh trong `trang_thai_dong_bo_san_pham`; (2) Bật lại công tắc chỉ đổi `cho_phep_dong_bo = true` + UI đánh dấu giả `vuaBat` (`"→ sẽ đẩy N"`) nhưng không xóa `so_luong_da_day`; (3) Không có API đẩy thông tin/giá theo SKU/SP chọn lọc. Phát hiện 7 bug cụ thể trên 4 sàn: `thuLai` (`7196`) trả `bt.getGiaBan()` làm tắt giả nhãn `Lệch giá`; Shopify `else if` (`3638`) bỏ qua update cha nếu có biến thể mới & `dongBoAnhBienThe` (`7901`) bỏ qua ảnh cũ & dùng REST `2024-01`; TikTok `taoProductSignatureTikTok` (`2162`) thiếu `moTa`/`giaBan`/`thuocTinh`, lưu RAM nên mất khi restart, không gọi `setGiaBanSan`, hardcode rule `(100,0,0)` ở bước 5 (`3260`) và xé đôi SP khi thêm biến thể (`3175`); Lazada piggyback `<Price>` trong stock XML thiếu `setGiaBanSan`; Shopee chưa từng gọi `ShopeeClient.updateItem` (`815`), bỏ sót giá SP đơn phân loại (`12060`), đẩy tồn lặp 2 lần (`12072` + `12156`), chưa lọc `choPhepDongBo = false` khi tạo/cập nhật giá (`12017`), và coi mọi trạng thái `!= NORMAL` là đã xóa (`11972`). |
| **`AUDIT-144`** | `2026-12-07` | PhanAnh & Antigravity AI | `ThaoTacDongBo`, `NutDongBoNgay`, `useDongBoNgay`, `tienDoDongBo`, `DongBoNgayService`, `KenhBanHangController`, `KenhBanHangDongBoServiceImpl`, `InventoryChannelSyncJob`, `OmnichannelOrderSyncJob` | **TASK 2:** Giải mã `POST /{maKenh}/dong-bo-ngay` (`DongBoNgayService`): chạy nền 2 pha (`dayTonTheoQuyTacDaLuu` → `layDonHang` 24h + `doiSoatTaiChinhKenh` 90 ngày). Làm rõ lý do UI trông như *"chỉ quét trạng thái SP và lấy đơn"* (bước 1 đọc danh mục Shopify/tồn rồi Delta Sync bỏ qua hết SKU không đổi). Chứng minh cron job không gọi `/dong-bo-ngay` nhưng **dùng chung hàm service lõi và `ReentrantLock khoaDayTon`**. Truy vết 5 lý do PA1 (`957d2a82`) không gộp đồng bộ thông tin/giá vào nút này (gồm chi phí CDN/MinIO, re-review `v2` TikTok, QC Review & Price Lock Shopee/Lazada, bảo vệ giá riêng từng sàn). |
| **`AUDIT-145`** | `2026-12-07` | PhanAnh & Antigravity AI | `ChannelMappingsPage`, `kenhBanHangService`, `KenhBanHangController`, `KenhBanHangDongBoServiceImpl`, `ThaoTacDongBo`, `NutDongBoNgay` | **TASK 3:** Chứng minh `POST /{maKenh}/tu-dong-lien-ket` không nhận danh sách ID/SKU, luôn gọi `findActiveVariantsWithDetails()` quét 100% sản phẩm cha + biến thể. Phát hiện thêm **lỗi N+1 catalog trên Bulk Bar**: nút `[Đẩy tồn lại]` (`dayTonLai:523`) gọi tuần tự N HTTP `POST /thu-lai`, khiến Shopify bị tải lại full catalog N lần (78 SKU = 78 lần!). Thiết kế **Phương án B (Khuyến nghị)**: gỡ bỏ thanh bulk bar cố định trên bảng, hợp nhất thành **Contextual Split Button đầu trang + Sticky Floating Pill khi cuộn khuất**, tách rõ 3 cấp hành động (`Đẩy tồn` / `Cập nhật giá` / `Cập nhật thông tin & ảnh`), kèm phân tích 9 edge cases & chuẩn bảo mật `@RequireAuth`/chống IDOR. |
| **`AUDIT-146`** | `2026-12-07` | PhanAnh & Antigravity AI | `KenhBanHang`, `KenhBanHangServiceImpl`, `LazadaClient`, `KenhBanHangDongBoServiceImpl`, `ThongBaoHeThongService`, `ThanhNhacUyQuyen`, `ketNoiKenh`, `kenhDaKetNoi`, `ChannelMappingsPage`, `SyncLogDetailSheet` | **TASK 4:** Xác nhận `KenhBanHang` (`1–160`) chưa có cột sức khỏe/trạng thái shop từ sàn và chưa tự ngắt đồng bộ toàn shop khi shop bị ban/đóng băng/hết hạn. Cả 4 `testConnection` (`542`, `1737–1738` còn ghi đè `apiUrl` bằng `shop.getName()`, `2244–2245`, `LazadaClient:153–175`) bỏ qua `FROZEN`/`BANNED`/locked; `phanLoaiLoiShopify` (`9568–9586`) chưa xử lý HTTP `402`/`423` ở mức `loiCaKenh`. Ở UI, `ThanhNhacUyQuyen:21` bỏ qua Shopify, `ketNoiKenh:30–33` + `kenhDaKetNoi:47` ẩn kênh `"loi"` khỏi Sidebar, và `ChannelMappingsPage:720` chỉ hiện `chiTietLoi` khi `trangThaiLienKet === "loi"` nên các SKU bị reset về `"chua_dong_bo"` (`383–385`, `11644–11672`) bị ẩn mất lý do lỗi. Ở cấp SP: Shopee chỉ đọc `NORMAL` (`11468`), Lazada thiếu `GET /product/qc/status/get`, TikTok bỏ qua `audit_failed_reasons` (`607`, `655`). |
| **`AUDIT-147`** | `2026-12-07` | PhanAnh & Antigravity AI | `BackofficeSidebar`, `sidebar.config`, `boNhoDongBo`, `ketQuaThaoTac`, `KenhBanHangController`, `KenhBanHangDongBoServiceImpl`, `DongBoNgayService` | **TASK 5:** Kiểm toán cấu trúc Sidebar (`BackofficeSidebar:883–908,1064–1107`, `sidebar.config:76,338–397`) và `POST /dong-bo-tat-ca` (`dongBoTatCa:7065–7099`). Cảnh báo **KHÔNG được nối thẳng nút đồng bộ tổng vào `dongBoTatCa()`** vì hàm này bọc `@Transactional` qua HTTP I/O cả 4 sàn, chạy tuần tự không `try/catch` từng sàn, bỏ qua kiểm tra kết nối + backoff lỗi, hardcode Shopee `30` phút (`7093`) thiếu đối soát 90 ngày, và trả `soDong(totalSku)` (`7096`) mập mờ. Đề xuất kiến trúc non-blocking theo `DongBoNgayService` + mở rộng `boNhoDongBo` (`19–44`) theo `maKenh` / `all` + nút lồng đúng chuẩn a11y (`<div>` flex anh em với `<button>`). |
| **`AUDIT-148`** | `2026-12-07` | PhanAnh & Antigravity AI | `InventoryChannelSyncJob`, `OmnichannelOrderSyncJob`, `OmnichannelTokenRefreshJob`, `SchedulingJob`, `DssSyncJob`, `AuditLogCleanupJob`, `ThongBaoCleanupJob`, `PackingProofCleanupJob`, `ShopifyWebhookWorker`, `ShopifyRealtimeRegistration`, `DonHangRealtime` | **TASK 6:** Kiểm kê toàn bộ **11 `@Scheduled` tasks** (8 worker + 3 service Shopify). Phát hiện 5 khoảng trống: (1) Thiếu hoàn toàn đồng bộ 2 chiều tên/mô tả/ảnh/giá/trạng thái SP và thiếu `@EventListener` khi sửa master data; (2) `JOB-01` không gọi `doiSoatTaiChinhKenh`; (3) `JOB-03` (`133`) luôn tải toàn bộ catalog Shopify trước khi lọc delta, `JOB-04` (`43–85`) thiếu Shopify và chưa auto-pause kênh khi refresh token fail; (4) Backoff lỗi 60 phút mới có trên TikTok; (5) Giải trình lý do thiết kế ban đầu tránh vòng lặp ping-pong ghi đè giá/nội dung và kiểm duyệt lại sàn. |
| **`AUDIT-149`** | `2026-12-07` | PhanAnh & Antigravity AI | `KenhBanHangDongBoServiceImpl`, `TrangThaiDongBoSanPham` | **TASK 7:** Kiểm toán `taiSanPhamTuKenh` trên 4 sàn (`262–401`, `573–704`, `706–903`, `11442–11621`). Xác nhận **0/4 sàn** tạo mới `SanPhamQuanAo`, `BienTheSanPham`, `MauSac`, `Size`, `ChatLieu` hay cập nhật master data cho SKU đã liên kết. Phát hiện 4 lỗi nghiêm trọng: (1) Crash `NOT NULL` trên `bien_the_san_pham_id` (`TrangThaiDongBoSanPham:24–28`) ở TikTok (`641–666`), Lazada (`812–833`), Shopee (`11536–11593`) khi lưu SKU chưa khớp; (2) Lazada nuốt lỗi (`846`) và tạo liên kết giả khi `soSku == 0` (`845–878`); (3) Ghi đè trạng thái `"ngung_dong_bo"` trên TikTok (`655`), Lazada, Shopee; (4) Shopee thiếu phân trang (`getItemList(0,100,"NORMAL")`), Lazada giới hạn `offset < 500` (`742`), và `@Transactional` (`263`) ôm tối đa 50 trang HTTP. Đề xuất luồng **Staging / Preview Import**. |

---

## TASK 1 — Vòng lặp thủ công *"Ngừng đồng bộ → Bật lại → Đẩy lên"* khi sửa thông tin sản phẩm (Kiểm tra 4 sàn)

### 1.1. Bản đồ API chịu trách nhiệm cho chuỗi thao tác sản phẩm & đồng bộ

| Chức năng | Nút / Màn hình FE | Service FE & Route API | Controller BE | Service BE | Hành động thực chất |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **Sửa thông tin / biến thể / giá SP gốc** | Trang Sản phẩm FCentric | [`SanPhamQuanAoController.java`](../backend/src/main/java/com/dev/backend/controller/SanPhamQuanAoController.java#L87-L132) (`PUT /api/v1/san-pham/update`, `PATCH /basic-info/{id}`, `PATCH /status/{id}`) | `SanPhamQuanAoController` | [`SanPhamQuanAoService.java`](../backend/src/main/java/com/dev/backend/services/impl/entities/SanPhamQuanAoService.java#L634-L840) | Chỉ ghi DB nội bộ (`san_pham_quan_ao`, `bien_the_san_pham`, `anh_*`, `lich_su_thay_doi`). **Hoàn toàn không thông báo cho kênh bán.** |
| **Bật / Ngừng đồng bộ 1 SKU hoặc hàng loạt** | Công tắc hàng / thanh Bulk Bar (`Bật đồng bộ`, `Ngừng đồng bộ`) | [`kenhBanHangService.js`](../frontend/src/services/kenhBanHangService.js#L226-L227) (`PUT /api/v1/kenh-ban-hang/lien-ket/{id}`) | [`KenhBanHangController.java`](../backend/src/main/java/com/dev/backend/controller/KenhBanHangController.java#L724-L737) | [`capNhatLienKet`](../backend/src/main/java/com/dev/backend/services/impl/entities/KenhBanHangDongBoServiceImpl.java#L4156-L4221) | Chỉ đổi `cho_phep_dong_bo` & `trang_thai_dong_bo` trong DB. **Không gọi sàn, không xóa `so_luong_da_day`.** |
| **Hủy liên kết SKU** | Menu `⋯` dòng → `Hủy liên kết` | [`kenhBanHangService.js`](../frontend/src/services/kenhBanHangService.js#L228) (`DELETE /api/v1/kenh-ban-hang/lien-ket/{id}`) | [`KenhBanHangController.java`](../backend/src/main/java/com/dev/backend/controller/KenhBanHangController.java#L739-L750) | [`xoaLienKet`](../backend/src/main/java/com/dev/backend/services/impl/entities/KenhBanHangDongBoServiceImpl.java#L4225-L4235) | Xóa hẳn bản ghi trong `trang_thai_dong_bo_san_pham` (nên mới bị buộc ghép/tạo lại ở bước sau). |
| **Thử lại 1 dòng / Đẩy tồn lại nhiều dòng** | Nút `Thử lại` / Bulk Bar `Đẩy tồn lại` | [`kenhBanHangService.js`](../frontend/src/services/kenhBanHangService.js#L229) (`POST /api/v1/kenh-ban-hang/lien-ket/{id}/thu-lai`) | [`KenhBanHangController.java`](../backend/src/main/java/com/dev/backend/controller/KenhBanHangController.java#L1056-L1067) | [`thuLai`](../backend/src/main/java/com/dev/backend/services/impl/entities/KenhBanHangDongBoServiceImpl.java#L7102-L7218) | Chỉ **đẩy tồn kho** (trừ trường hợp chưa có `maSanPhamKenh` ở 3 sàn nội địa mới gọi lại `tuDongLienKet*`). |
| **Đồng bộ ngay (nút to)** | Nút `[Đồng bộ ngay]` | [`kenhBanHangService.js`](../frontend/src/services/kenhBanHangService.js#L238-L242) (`POST /api/v1/kenh-ban-hang/{maKenh}/dong-bo-ngay`) | [`KenhBanHangController.java`](../backend/src/main/java/com/dev/backend/controller/KenhBanHangController.java#L1002-L1015) | [`DongBoNgayService.java`](../backend/src/main/java/com/dev/backend/services/impl/entities/DongBoNgayService.java#L97-L177) | Chỉ **đẩy tồn** theo quy tắc + **kéo đơn 24h** + đối soát đơn mở. **Không đồng bộ thông tin/giá/ảnh.** |
| **Đẩy tồn đồng bộ HTTP** | (API nội bộ / công cụ / JOB-03 dùng hàm service) | [`kenhBanHangService.js`](../frontend/src/services/kenhBanHangService.js#L234) (`POST /api/v1/kenh-ban-hang/{maKenh}/day-ton`) | [`KenhBanHangController.java`](../backend/src/main/java/com/dev/backend/controller/KenhBanHangController.java#L753-L771) | [`dayTonKhoLenKenh`](../backend/src/main/java/com/dev/backend/services/impl/entities/KenhBanHangDongBoServiceImpl.java#L4242-L4294) | Chỉ đẩy tồn kho (riêng Lazada có piggyback `<Price>` nếu tồn đổi — xem mục 1.3). |
| **Đưa SP FCentric lên sàn** | Menu `⋯` đầu trang → `Đưa sản phẩm FCentric lên <Sàn>…` | [`kenhBanHangService.js`](../frontend/src/services/kenhBanHangService.js#L211) (`POST /api/v1/kenh-ban-hang/{maKenh}/tu-dong-lien-ket`) | [`KenhBanHangController.java`](../backend/src/main/java/com/dev/backend/controller/KenhBanHangController.java#L675-L686) | [`tuDongLienKet`](../backend/src/main/java/com/dev/backend/services/impl/entities/KenhBanHangDongBoServiceImpl.java#L3519-L3773) | **API duy nhất** có thể đẩy tạo mới hoặc cập nhật thông tin/giá/ảnh SP lên sàn, nhưng **luôn quét toàn bộ danh mục**. |

### 1.2. Giải mã cơ chế gây ra thao tác thủ công *"Ngừng đồng bộ → Bật lại → Đẩy lên"*

Qua truy vết toàn bộ Backend và Frontend, chuỗi thao tác rườm rà này xuất phát từ **3 đứt gãy kiến trúc liên kết với nhau**:

```mermaid
flowchart TD
    A["1. Sửa SP / Giá / Ảnh tại FCentric<br/>(PUT /san-pham/update, PATCH /basic-info)"] --> B["Không phát Spring Event,<br/>không ghi cờ dirty vào trang_thai_dong_bo_san_pham"]
    B --> C["2. Người dùng bấm Đồng bộ ngay / Đẩy tồn lại"]
    C --> D["Chỉ chạy đẩy tồn + kéo đơn;<br/>tồn không đổi -> bỏ qua;<br/>thông tin, mô tả, ảnh, giá trên sàn KHÔNG ĐỔI"]
    D --> E["3. Người dùng phải bấm Ngừng đồng bộ -> Bật lại"]
    E --> F["BE capNhatLienKet giữ nguyên bienThe, maSanPhamKenh, soLuongDaDay;<br/>FE setVuaBat -> hiện ảo giác cam '-> sẽ đẩy N'"]
    F --> G["Hoặc phải bấm 'Đưa sản phẩm FCentric lên sàn...'<br/>(POST /tu-dong-lien-ket) -> quét toàn bộ 100% SP & biến thể"]
```

1. **Đứt gãy 1 — Mất kết nối hoàn toàn (Zero Hooks & Zero Dirty Flag) từ màn Sản phẩm sang Kênh bán:**
   - Trong [`SanPhamQuanAoService.java`](../backend/src/main/java/com/dev/backend/services/impl/entities/SanPhamQuanAoService.java#L634-L840) (`update`, `updateBasicInfo`, `changeStatus`) và [`GiaBanBienTheService.java`](../backend/src/main/java/com/dev/backend/services/impl/entities/GiaBanBienTheService.java#L1-L100), **không có bất kỳ lời gọi `eventPublisher.publishEvent(...)` hay `KenhBanHangDongBoService`** nào. Toàn bộ hệ thống chỉ phát sự kiện [`InventoryDeductedEvent` / `InventoryRestockedEvent`](../backend/src/main/java/com/dev/backend/services/impl/entities/KenhBanHangDongBoServiceImpl.java#L9826-L9836) khi biến động **tồn kho** (nhập/xuất/nhặt/chuyển/trả hàng).
   - Ngoại lệ thụ động duy nhất là khi sản phẩm chuyển sang **Ngừng kinh doanh (`trangThai = 2`)**: [`TonKhoTongHopRepository.sumTongFreeToUseToanHeThongByBienTheIds`](../backend/src/main/java/com/dev/backend/repository/TonKhoTongHopRepository.java#L234-L236) trả về `0` qua `veKhongNeuSanPhamNgung(...)`, nên phải đợi tới chu kỳ đẩy tồn tiếp theo mới đẩy tồn `0` lên sàn (không đẩy ngay lập tức và không ẩn/nháp bài đăng).
   - Bảng [`TrangThaiDongBoSanPham`](../backend/src/main/java/com/dev/backend/entities/TrangThaiDongBoSanPham.java) chỉ có các cột phục vụ liên kết & tồn kho (`ma_san_pham_kenh`, `trang_thai_dong_bo`, `cho_phep_dong_bo`, `chi_tiet_loi`, `gia_ban_san`, `ngay_dong_bo_cuoi`, `so_luong_da_day`, `ngay_day_ton_cuoi`, `buffer_percent`, `realtime_threshold`) — **hoàn toàn không có** cột `info_dirty`, `price_dirty`, `image_dirty`, `info_signature` hay `last_info_sync_at`.

2. **Đứt gãy 2 — Ảo giác UX của thao tác Ngừng rồi Bật lại công tắc đồng bộ (`capNhatLienKet` + `vuaBat`):**
   - Khi người dùng bấm **Ngừng đồng bộ**, FE [`doiDongBo`](../frontend/src/pages/channels/ChannelMappingsPage.jsx#L395-L401) gửi `PUT /lien-ket/{id}` với `{ bienTheSanPhamId: null, choPhepDongBo: false }`. BE [`capNhatLienKet`](../backend/src/main/java/com/dev/backend/services/impl/entities/KenhBanHangDongBoServiceImpl.java#L4156-L4221) chuyển `choPhepDongBo = false`, `trangThaiDongBo = "chua_dong_bo"`, nhưng **cố ý giữ nguyên** `bienTheSanPham`, `maSanPhamKenh`, `soLuongDaDay` để lúc bật lại không phải ghép tay.
   - Khi bấm **Bật đồng bộ**, FE gửi lại `{ bienTheSanPhamId: dong.bienTheSanPhamId, choPhepDongBo: true }`: BE đặt `choPhepDongBo = true`, `trangThaiDongBo = "thanh_cong"`, `chiTietLoi = null`, **không xóa `soLuongDaDay`** và **không đẩy bất cứ gì lên sàn**. Tuy nhiên, FE thêm `dong.id` vào state [`vuaBat`](../frontend/src/pages/channels/ChannelMappingsPage.jsx#L417), khiến hàm [`laChoDay`](../frontend/src/components/channel/nhomLienKet.js#L125-L131) ép hiển thị dòng cam **`"→ sẽ đẩy N"`** — đánh lừa người dùng rằng SKU đã vào hàng đợi đẩy, trong khi lần `[Đồng bộ ngay]` sau vẫn **bỏ qua SKU đó** nếu tồn kho không đổi!
   - Mặt khác, do `tuDongLienKet*` bỏ qua dòng có `choPhepDongBo == false` (dòng `3598`, `3163`, `3408`) và màn hình **không có nút cập nhật giá/thông tin cho 1 SKU**, người dùng thường phải loay hoay bật/tắt công tắc hoặc `Hủy liên kết` rồi bấm lại `[Đưa sản phẩm FCentric lên sàn…]`.

3. **Đứt gãy 3 — Không có nút/API đồng bộ thông tin/giá theo SKU + Bug `thuLai()` ẩn giả nhãn `Lệch giá`:**
   - Nút `[Đồng bộ ngay]` chỉ chạy tồn + đơn.
   - Nút `[Thử lại]` / `[Đẩy tồn lại]` (`POST /lien-ket/{id}/thu-lai`) gọi [`thuLai`](../backend/src/main/java/com/dev/backend/services/impl/entities/KenhBanHangDongBoServiceImpl.java#L7102-L7218) chỉ gọi `dayTonChoDong(..., true)` *(chỉ đẩy tồn, **không gọi** `capNhatGiaBienTheShopify` hay `capNhatSanPhamLen*`)*.
   - **⚠️ BUG NGHIÊM TRỌNG tại [`KenhBanHangDongBoServiceImpl.java:7196`](../backend/src/main/java/com/dev/backend/services/impl/entities/KenhBanHangDongBoServiceImpl.java#L7196):** Trong khi `filterLienKetTheoSanPham` / `toLienKetDto` (`3895-3897`) và `capNhatLienKet` (`4183-4185`) đọc `giaBanSan` từ DB (`tt.getGiaBanSan()`) và trả về cờ `lechGia`, thì `thuLai()` lại hardcode:
     ```java
     .giaBanSan(bt != null ? bt.getGiaBan() : null)
     ```
     và **quên hẳn `.lechGia(...)`**! Khi bấm `Đẩy tồn lại` hoặc `Thử lại`, response gán `giaBanSan == giaBan`, làm `coLechGia(dong)` ([`ChannelMappingsPage.jsx:71-72`](../frontend/src/pages/channels/ChannelMappingsPage.jsx#L71-L72)) biến thành `false` → **nhãn vàng `Lệch giá` tự biến mất giả tạo ngay trên màn hình** dù giá trên sàn **chưa hề được cập nhật**; bấm F5 tải lại trang thì nhãn `Lệch giá` lại xuất hiện!
   - *(Ghi chú thêm về chiều Webhook Shopify)*: [`ShopifyWebhookService.java`](../backend/src/main/java/com/dev/backend/services/shopify/ShopifyWebhookService.java#L26-L29) chỉ đăng ký 15 topic về `orders/*`, `fulfillments/*`, `refunds/*`, `returns/*`, **không có** `products/update` hay `inventory_levels/update`.

### 1.3. Ma trận so sánh khả năng cập nhật sản phẩm đã liên kết trên cả 4 sàn

| Tiêu chí cập nhật khi bấm `Đưa sản phẩm FCentric lên <Sàn>…` (`tuDongLienKet`) | Shopify | Shopee | Lazada | TikTok Shop |
| :--- | :--- | :--- | :--- | :--- |
| **Tên / Tiêu đề (`tenSanPham`)** | **Có** ([`capNhatSanPhamLenShopify:7841`](../backend/src/main/java/com/dev/backend/services/impl/entities/KenhBanHangDongBoServiceImpl.java#L7841)) — nhưng bị **bỏ qua** nếu cùng SP có thêm biến thể mới (`else if` dòng `3638`) | **Không** ([`ShopeeClient.updateItem:815`](../backend/src/main/java/com/dev/backend/services/shopee/ShopeeClient.java#L815) chưa từng được gọi) | **Có** (`<Attributes><name>` tại [`capNhatSanPhamLenLazada:1485`](../backend/src/main/java/com/dev/backend/services/impl/entities/KenhBanHangDongBoServiceImpl.java#L1485)) | **Có** (qua full `PUT /products/{id}`, nhưng tự đệm chuỗi nếu `< 25` ký tự — [`1870-1876`](../backend/src/main/java/com/dev/backend/services/impl/entities/KenhBanHangDongBoServiceImpl.java#L1870-L1876)) |
| **Mô tả (`moTa`)** | **Không** (chỉ gửi lúc tạo mới, không có trong `PUT /products/{id}.json`) | **Không** | **Không** (bỏ qua `<description>`, `<short_description>` khi update) | **Có gửi** trong payload `PUT` (`1892-1894`), nhưng **không nằm trong Product Signature** (`2162`) nên sửa mỗi mô tả sẽ bị bỏ qua! |
| **Thương hiệu / Danh mục / Tags / Thuộc tính** | **Có** (`vendor`, `product_type`, `tags`, trừ khi dính nhánh `else if` dòng `3638`) | **Không** | **Không** (XML update không gửi `brand`, `PrimaryCategory`, hay thuộc tính ngành hàng) | **Có** (`categoryId`, thuộc tính NĐ85), nhưng cứng `brandId = "0"` (`2046`) & `productAttributes` không có trong signature |
| **Giá bán biến thể (`giaBan`)** | **Có** qua `capNhatGiaBienTheShopify` (`PUT /variants/{id}.json`, dòng `3701` & `11081`) — **chỉ** khi lệch `variantInfo.getPrice()` | **Chỉ nửa vời**: cập nhật cho SP nhiều phân loại (`12035`), **BỎ SÓT hoàn toàn SP đơn phân loại** (`models.isEmpty()`, dòng `12060-12067`) | **Không** trong `capNhatSanPhamLenLazada`; lại **cài `<Price>` ăn theo lệnh đẩy tồn** (`buildLazadaBatchXml:9300`, `guiTonLenLazada:8862`) nên chỉ chạy khi tồn thay đổi | **Có trong payload `editProduct`** (`2022-2025`), **nhưng `giaBan` KHÔNG nằm trong signature (`2162`)** → sửa giá đơn thuần bị bỏ qua hoàn toàn! |
| **Ghi nhận lại `gia_ban_san` sau khi đẩy (cờ `Lệch giá`)** | **Có** (`record.setGiaBanSan(...)` dòng `3704, 3707`) | **Không** (`tuDongLienKetShopee` quên gọi `setGiaBanSan`; chỉ `taiSanPhamShopee` mới ghi tại `11552, 11592`) | **Không** (chỉ `taiSanPhamLazada` ghi tại `831`; đẩy tồn kèm `<Price>` xong cũng không cập nhật `gia_ban_san`) | **Không** (0 chỗ gọi `setGiaBanSan` cho TikTok trong toàn bộ service) |
| **Ảnh sản phẩm cha & Ảnh riêng biến thể** | **Rất hạn chế**: chỉ upload ảnh biến thể nếu `imageId == null` (`7901`), **không thay ảnh cũ** & không cập nhật ảnh cha | **Không** | **Có** (`chuanBiVaUploadAnhLazada`, `<Images>` cho Product & từng `<SkuId>`, dòng `1469-1522`) | **Có** (`mainImages` & `skuImg` trong `PUT editProduct`, dòng `1896, 1953-1961`) |
| **Thêm biến thể mới vào SP cha đã có** | **Có** (`themVariantsVaoSanPhamShopify:7759`) | Nằm trong nhánh tạo mới cả bài nếu bất thường; **nếu SP đã có trên sàn thì bỏ qua không tạo SKU con mới** | **Nguy cơ xé đôi SP**: `variantsCanTao` gọi `taoSanPhamLenLazada` (`3424`) tạo SP mới nếu tách biến thể | **Nguy cơ xé đôi SP**: `variantsCanTao` gọi `taoSanPhamLenTikTok` (`3176`) thay vì dùng `editProduct` |
| **Cơ chế chống gửi thừa (Content Hash)** | **Không** (luôn gọi `PUT /products/{id}.json` cho mọi SP đã có) | **Không** (`update_item` chưa viết; `update_price` so sánh giá trả về từ `getModelList`) | **Không** (luôn upload lại & gọi `updateProduct` cho mọi SP) | **Lỗi nghiêm trọng**: dùng `CACHED_TIKTOK_PRODUCT_SIGNATURES` trên **RAM (`ConcurrentHashMap:2536`)** — restart mất cache là `PUT editProduct` toàn bộ; ngược lại sửa mô tả/giá không đổi chữ ký |
| **Tôn trọng khóa `choPhepDongBo = false`** | **Có** (dòng `3598, 3681`) | **Lỗ hổng**: vòng lặp `12017` cập nhật giá/tồn **không kiểm tra `choPhepDongBo`**; nhánh tạo mới `12093` đẩy cả `spVariants` không lọc | **Có** ở tạo mới (`3408`), cập nhật trạng thái (`3451`) | **Có** (dòng `3163, 3216`) |
| **Chuẩn API sàn hiện hành (2025–2026)** | **LỖI THỜI**: đang dùng REST `2024-01` (`DEFAULT_API_VERSION = "2024-01"`, dòng `104`); REST product/variant bị legacy từ 01/10/2024 (giới hạn 100 biến thể thay vì 2.048 của GraphQL) | Mới gọi `updatePrice` + `updateStockBatch`; chưa gọi `updateItem`; coi mọi `item_status != NORMAL` là đã xóa (`11972`) → **rủi ro tạo bài trùng vi phạm chính sách sàn** | Đúng dùng `SkuId` số (tránh lỗi `501 SellerSku`), nhưng chưa dùng API kiểm tra lock chiến dịch trước khi đẩy giá trong XML | Nên tách `partial_edit` / Update Price / Update Inventory khỏi full `editProduct` để tránh trigger re-review không cần thiết |

> [!WARNING]
> **Tổng kết 7 lỗi code nghiêm trọng cần xử lý khi sang bước sửa (ghi từ nguồn trực tiếp TASK 1):**
> 1. [`KenhBanHangDongBoServiceImpl.java:7196`](../backend/src/main/java/com/dev/backend/services/impl/entities/KenhBanHangDongBoServiceImpl.java#L7196): `thuLai()` trả `.giaBanSan(bt.getGiaBan())` làm tắt giả nhãn `Lệch giá`.
> 2. [`KenhBanHangDongBoServiceImpl.java:3638`](../backend/src/main/java/com/dev/backend/services/impl/entities/KenhBanHangDongBoServiceImpl.java#L3638) & [`7901`](../backend/src/main/java/com/dev/backend/services/impl/entities/KenhBanHangDongBoServiceImpl.java#L7901): Shopify bỏ qua `capNhatSanPhamLenShopify` nếu có biến thể mới, không ghi đè ảnh biến thể đã có ảnh, dùng REST `2024-01`, và ở `catch` (`3732-3750`) tạo bản ghi `"thanh_cong"` giả bằng `maSku` khi API lỗi.
> 3. [`KenhBanHangDongBoServiceImpl.java:2162-2181`](../backend/src/main/java/com/dev/backend/services/impl/entities/KenhBanHangDongBoServiceImpl.java#L2162-L2181) & [`2536`](../backend/src/main/java/com/dev/backend/services/impl/entities/KenhBanHangDongBoServiceImpl.java#L2536): `taoProductSignatureTikTok` thiếu `moTa`, `giaBan`, thuộc tính SKU/NĐ85 và chỉ lưu RAM; `tuDongLienKetTikTok` bước 5 (`3260`) hardcode rule tồn `(100, 0, 0)`, không ghi `giaBanSan`, và dễ xé đôi SP ở `3176`.
> 4. [`KenhBanHangDongBoServiceImpl.java:1452-1547`](../backend/src/main/java/com/dev/backend/services/impl/entities/KenhBanHangDongBoServiceImpl.java#L1452-L1547) & [`9290-9307`](../backend/src/main/java/com/dev/backend/services/impl/entities/KenhBanHangDongBoServiceImpl.java#L9290-L9307): `capNhatSanPhamLenLazada` nuốt lỗi (chỉ `log.warn`), không cập nhật mô tả/thuộc tính/giá, còn đẩy tồn lại kèm `<Price>` dễ dính lỗi `501` campaign lock hoặc QC Review nếu giá lệch ≥ 80%.
> 5. [`KenhBanHangDongBoServiceImpl.java:11972-12085`](../backend/src/main/java/com/dev/backend/services/impl/entities/KenhBanHangDongBoServiceImpl.java#L11972-L12085): Shopee chưa gọi `updateItem`, bỏ sót giá SP 1 phân loại (`12060`), không cập nhật `giaBanSan`, đẩy tồn 2 lần (`12072` + `12156`), chưa chặn `choPhepDongBo = false` khi tạo mới/cập nhật, và coi mọi `item_status != NORMAL` (như `REVIEWING`/`UNLIST`) là đã xóa để tạo bài mới.
> 6. **Chính sách Backoff lỗi 60 phút chưa đồng đều:** Trong mã nguồn đẩy tồn hiện tại, kiểm tra backoff 60 phút (`Duration.between(ngayDongBoCuoi, now).toMinutes() < 60`) mới triển khai ở `dayTonTikTokToiUu` (`4381-4385`); `dayTonLazadaToiUu` (`4801-4806`), `dayTonShopeeToiUu` (`13420-13425`) và Shopify (`5134-5162`) chưa có đoạn kiểm tra tương ứng *(sẽ đối chiếu sâu trong TASK 6)*.
> 7. [`ChannelMappingsPage.jsx:417`](../frontend/src/pages/channels/ChannelMappingsPage.jsx#L417) & [`nhomLienKet.js:127`](../frontend/src/components/channel/nhomLienKet.js#L127): state `vuaBat` hiển thị `"→ sẽ đẩy N"` ngay cả khi `soLuongDaDay == soDay`, gây kỳ vọng sai cho người vận hành.

---

## TASK 2 — Nút to `[Đồng bộ ngay]`, quan hệ với Cron Job & lý do thiết kế ban đầu

### 2.1. API nối với `[Đồng bộ ngay]` & luồng thực thi thực tế

Cụm nút đầu trang ([`ThaoTacDongBo.jsx`](../frontend/src/components/channel/ThaoTacDongBo.jsx) + [`NutDongBoNgay.jsx`](../frontend/src/components/channel/NutDongBoNgay.jsx) + [`useDongBoNgay.js`](../frontend/src/components/channel/useDongBoNgay.js)) kết nối với **3 endpoint** trong [`KenhBanHangController.java`](../backend/src/main/java/com/dev/backend/controller/KenhBanHangController.java#L1002-L1041):

- `POST /api/v1/kenh-ban-hang/{maKenh}/dong-bo-ngay?epDayToanBo=false|true` → [`DongBoNgayService.batDau`](../backend/src/main/java/com/dev/backend/services/impl/entities/DongBoNgayService.java#L97-L118)
- `GET /api/v1/kenh-ban-hang/{maKenh}/dong-bo-ngay` → `DongBoNgayService.hienTai` (FE poll mỗi `1.000ms`)
- `POST /api/v1/kenh-ban-hang/{maKenh}/dong-bo-ngay/dung` → `DongBoNgayService.dung` (dừng mềm sau SKU đang đẩy và bỏ pha kéo đơn)

```mermaid
sequenceDiagram
    actor U as "Người dùng"
    participant FE as "NutDongBoNgay + useDongBoNgay (poll 1s)"
    participant DBS as "DongBoNgayService (RAM ConcurrentHashMap + ThreadPool)"
    participant Sync as "KenhBanHangDongBoServiceImpl (Lock khoaDayTon)"
    participant Order as "OmnichannelOrderSyncJob"

    U->>FE: "Bấm 'Đồng bộ ngay' (epDayToanBo=false)"
    FE->>DBS: "POST /{maKenh}/dong-bo-ngay"
    DBS-->>FE: "Trả ngay DTO Phien (maPhien, trangThai=dang_chay)"
    DBS->>Sync: "Pha 1: dayTonTheoQuyTacDaLuu(maKenh, phien)"
    Note over Sync: "Chờ Lock tối đa 5 phút; boQuaBackoffLoi=true"
    Sync->>Sync: "Đọc cấu hình kho/SKU -> Delta Sync lọc SKU đổi tồn -> Đẩy tồn lên sàn"
    DBS->>Sync: "Pha 2: layDonHang(maKenh, now-24h .. now)"
    Sync->>Order: "sync*Orders(kenh, 24h)"
    Sync->>Order: "doiSoatTaiChinhKenh(kenh) [90 ngày, tối đa 50 đơn mở]"
    FE->>DBS: "GET /{maKenh}/dong-bo-ngay (1s/lần)"
    DBS-->>FE: "xong (soThanhCong, soBoQuaKhongDoi, soLoi, soDonMoi)"
```

**Giải đáp trực tiếp cảm nhận của người dùng (*"chỉ thấy quét trạng thái sản phẩm và lấy đơn"*):**
1. Trên giao diện ([`tienDoDongBo.js:127-131`](../frontend/src/components/channel/tienDoDongBo.js#L127-L131)), popover chia thành đúng 3 bước:
   - Bước 1 (`4%`): `Đọc sản phẩm trên <Tên sàn>`
   - Bước 2 (`88%`): `Đẩy tồn kho`
   - Bước 3 (`8%`): `Lấy đơn mới` (`Đơn 24 giờ qua`)
2. Trên **Shopify**, hàm [`moKetNoiDayTon`](../backend/src/main/java/com/dev/backend/services/impl/entities/KenhBanHangDongBoServiceImpl.java#L8027-L8043) gọi `taiDanhSachSkuShopify(domain, token, null)` để đọc toàn bộ danh mục Shopify **trước** khi bộ lọc Delta Sync ([`5134-5162`](../backend/src/main/java/com/dev/backend/services/impl/entities/KenhBanHangDongBoServiceImpl.java#L5134-L5162)) chạy. Khi mọi SKU đều không đổi số tồn (`dirtyList` rỗng), UI vừa thoát bước `Đọc sản phẩm` là chuyển vọt sang `Lấy đơn mới` và báo `"Tồn kho các SKU đã khớp với FCentric, chưa cần đẩy lại"` (`soBoQuaKhongDoi > 0`). Chỉ khi bấm `Đẩy lại toàn bộ tồn` (`?epDayToanBo=true`), nó mới ép đẩy toàn bộ số tồn (chứ vẫn **không** đẩy tên/mô tả/giá/ảnh!).
3. **Tác dụng phụ không đồng nhất giữa 4 sàn** bên trong [`dayTonKhiDaGiuKhoa`](../backend/src/main/java/com/dev/backend/services/impl/entities/KenhBanHangDongBoServiceImpl.java#L5077-L5114):
   - **Lazada** (`5078-5090`): Nếu có **bất kỳ** dòng nào đang bật đồng bộ mà `maSanPhamKenh` không phải chuỗi số, tự động kích hoạt **cả luồng `tuDongLienKet(LAZADA)`** ngầm trong lúc bấm `[Đồng bộ ngay]`!
   - **Shopee** (`5095-5103`) & **Shopify** (`5105-5114`): Chỉ tự gọi `tuDongLienKet` khi kênh chưa có bất kỳ SKU nào được đẩy (`dongCanDay.isEmpty()` / `count == 0`).
   - **TikTok Shop** (`5092-5093`): **Không bao giờ** tự gọi `tuDongLienKetTikTok`.

### 2.2. Quan hệ giữa nút `[Đồng bộ ngay]` và các Cron Job

| Tiêu chí | Nút `[Đồng bộ ngay]` (`DongBoNgayService`) | Cron đẩy tồn `InventoryChannelSyncJob` (JOB-03) | Cron lấy đơn `OmnichannelOrderSyncJob` (JOB-01) |
| :--- | :--- | :--- | :--- |
| **Lịch / Kích hoạt** | Thủ công qua HTTP `POST /{maKenh}/dong-bo-ngay` | `@Scheduled(fixedDelay = 60_000)`, kiểm tra `OMNI_SYNC_INTERVAL_MINS` (mặc định 10p) + `@EventListener(InventoryDeductedEvent)` | `@Scheduled(fixedDelay = 60_000)`, kiểm tra chu kỳ `OMNI_SYNC_INTERVAL_MINS` |
| **Có gọi chung `/dong-bo-ngay` không?** | Có (`DongBoNgayService.batDau`) | **Không** — không qua `DongBoNgayService`, nên Popover không hiển thị tiến độ của Cron | **Không** |
| **Có gọi chung hàm Service lõi không?** | Có (`dayTonTheoQuyTacDaLuu`, `layDonHang`, `doiSoatTaiChinhKenh`) | **Có** — gọi thẳng [`dayTonKhoLenKenh`](../backend/src/main/java/com/dev/backend/workers/InventoryChannelSyncJob.java#L104) & `dayTonKhoKhanCap` (`185`) | **Có** — gọi thẳng `sync*Orders` & `doiSoatDonMo*` |
| **Khóa chống xung đột (`ReentrantLock khoaDayTon`)** | Chung khóa theo `kenhId`; **chờ tối đa 5 phút** (`67, 286`) nếu JOB-03 đang chạy | Chung khóa theo `kenhId`; không chờ (`0s`), trả `LOI_KENH_DANG_DAY_TON` nếu tay đang chạy | Không giữ `khoaDayTon` khi quét đơn (trừ khi hủy đơn hoàn tồn gọi `dayTonKhoKhanCap`) |
| **Bỏ qua backoff 60p SKU lỗi** | **Có** (`boQuaBackoffLoi = true`, dòng `292-294`) | **Không** (chờ đủ 60 phút trên nhánh TikTok) | Không áp dụng |
| **Ép đẩy toàn bộ tồn (`epDayToanBo`)** | Tùy chọn qua menu (`epDayToanBo = true/false`) | Luôn `false` (Delta Sync thuần) | Không áp dụng |
| **Đồng bộ thông tin / mô tả / ảnh / giá SP** | **Không** | **Không** | **Không** |

### 2.3. Vì sao ngay từ đầu không tích hợp đồng bộ thông tin/giá/ảnh vào `[Đồng bộ ngay]`?

Dựa trên lịch sử commit, sổ `audit.md` và quy định chính thức của 4 sàn, quyết định tách riêng này không phải "thiếu sót ngẫu nhiên" mà bắt nguồn từ **5 lý do có chủ đích**:

1. **Quyết định kiến trúc PA1 (18–19/10/2026 — `nguyendangkhang79`, commits [`cd8d6ac5`](../backend/src/main/java/com/dev/backend/services/impl/entities/DongBoNgayService.java) & [`957d2a82`](../frontend/src/components/channel/ThaoTacDongBo.jsx#L12-L14)):**
   - Gộp 2 nút vận hành thường nhật cũ (*"Đẩy tồn ngay"* và *"Lấy đơn mới"*) thành **1 nút `[Đồng bộ ngay]` chung cho 3 màn (`Tổng quan`, `Sản phẩm`, `Đơn hàng`)** để người vận hành kho bấm nhanh hàng ngày.
   - Đẩy các thao tác cấu trúc nặng (*Tải sản phẩm*, *Đưa sản phẩm FCentric lên sàn…*) vào menu `[⋯]` kèm hộp xác nhận (`ConfirmModal`), vì nó tạo/sửa bài đăng thật trên gian hàng.
2. **Chi phí I/O, thời gian phản hồi và giới hạn Quota API:**
   - Đẩy tồn + kéo đơn 24h là tác vụ nhẹ (chỉ gửi `sku` + `int quantity` cho những SKU có biến động tồn).
   - Đồng bộ thông tin/ảnh cần tải nhị phân từ MinIO, mã hóa Base64 hoặc upload CDN sàn, gọi AI gợi ý danh mục (`recommendCategoryV2`), nạp thuộc tính bắt buộc/size chart — rất nặng, dễ chạm Leaky Bucket / rate limit của sàn.
3. **Ràng buộc kiểm duyệt (QC Review / Moderation) & Pháp chế chính thức của các sàn:**
   - **TikTok Shop (`v202309`):** Theo tài liệu chính thức TikTok Shop, mọi lời gọi `PUT /product/202309/products/{product_id}` sửa tiêu đề, mô tả, ảnh, danh mục hoặc thuộc tính đều tạo phiên bản nháp **v2 đưa vào hàng đợi kiểm duyệt lại (auto + manual re-review)** (bản v1 giữ live chờ duyệt; nếu fail v2 bị từ chối). Ngược lại, **cập nhật giá/tồn qua endpoint riêng được miễn re-review**. Đồng thời Việt Nam áp dụng **Nghị định 85/2021/NĐ-CP** (bắt buộc thuộc tính tổ chức chịu trách nhiệm `101489`, xuất xứ `100149`).
   - **Shopee (`v2`):** Theo tài liệu Shopee Open Platform `v2`, `update_item` khi sửa danh mục, thương hiệu hoặc từ khóa nhạy cảm đẩy bài đăng vào **QC Review**; còn `update_price` bị khóa nếu SKU đang chạy **Flash Sale / Seller Discount Promotion** và bị kiểm soát **Price Ratio** (chống thổi giá/phá giá ảo dưới giám sát bảo vệ người tiêu dùng tại VN).
   - **Lazada Open Platform:** Sửa thông tin/giá SKU đang nằm trong chiến dịch khuyến mãi sẽ gặp lỗi **`501` (`THD_IC_ERR_F_IC_ABILITY_PG_004`)**; thay đổi giá đột ngột (ví dụ biến động **≥ 80%** so với giá cũ) tự động đẩy sản phẩm vào **QC Review / tạm ẩn**. Ngoài ra Lazada đã bỏ `SellerSku` trong API update (`AUDIT-098`), bắt buộc dùng `SkuId` số.
   - **Shopify:** REST Admin API `products/*.json` & `variants/*.json` đã chuyển trạng thái **legacy từ 01/10/2024** (public app bắt buộc GraphQL từ `01/02/2025`; REST bị giới hạn 100 biến thể thay vì 2.048 của GraphQL); GraphQL áp dụng **cost-based leaky bucket** (`100`–`1.000 pts/s`).
4. **Nghiệp vụ tự chủ giá đa sàn:** Mỗi sàn có cấu trúc phí sàn, trợ giá, Freeship Extra, voucher khác nhau; người bán thường chủ động giữ giá niêm yết trên Shopee/TikTok/Lazada khác với giá tại quầy FCentric (`giaBan` ≠ `giaBanSan` chính là lý do `e9801852` chỉ gắn badge cảnh báo **`Lệch giá`** chứ chưa tự động ghi đè).
5. **Phân mảnh giữa hai luồng phát triển:** `DongBoNgayService` tập trung tối ưu trải nghiệm tồn/đơn realtime/batch; còn logic đẩy thông tin/ảnh/thuộc tính đa sàn được bổ sung dần vào `tuDongLienKet*` (`AUDIT-023, 024, 026, 056, 061, 088, 095, 098`) mà chưa tách API cập nhật theo sản phẩm/SKU và chưa có cột đánh dấu `dirty` dưới DB.

---

## TASK 3 — Vì sao `[Đưa sản phẩm FCentric lên sàn…]` quét toàn bộ SP/biến thể + Đề xuất thiết kế UX hợp nhất

### 3.1. Vì sao chọn 1 SKU vừa sửa vẫn quét toàn bộ sản phẩm và biến thể trên sàn?

1. **Hợp đồng API không nhận bất kỳ bộ lọc nào:**
   - FE [`ChannelMappingsPage.jsx:381`](../frontend/src/pages/channels/ChannelMappingsPage.jsx#L381) gọi `kenhBanHangService.dayVaLienKetSanPham(SAN.maKenh)` và hoàn toàn không đọc state `chon` (dòng `227`).
   - [`kenhBanHangService.js:211`](../frontend/src/services/kenhBanHangService.js#L211) chỉ gọi `POST /api/v1/kenh-ban-hang/${ma}/tu-dong-lien-ket` với body rỗng.
   - [`KenhBanHangController.java:675-678`](../backend/src/main/java/com/dev/backend/controller/KenhBanHangController.java#L675-L678) chỉ nhận `@PathVariable String maKenh`.
   - Tại BE, cả 4 nhánh [`tuDongLienKet`](../backend/src/main/java/com/dev/backend/services/impl/entities/KenhBanHangDongBoServiceImpl.java#L3548) (Shopify `3548`, TikTok `3122`, Lazada `3311`, Shopee `11836`) đều bắt đầu bằng:
     ```java
     List<BienTheSanPham> activeVariants = bienTheSanPhamRepository.findActiveVariantsWithDetails();
     ```
     tức **nạp 100% biến thể đang hoạt động trong toàn hệ thống FCentric**, tải lại toàn bộ catalog sàn, rồi chạy vòng lặp qua từng sản phẩm cha.
2. **Thiếu cờ dirty & chữ ký bền vững trong DB:** Không biết sản phẩm nào vừa sửa tên/mô tả/giá/ảnh, nên buộc phải duyệt toàn bộ danh mục.
3. **Chạy đồng bộ trong 1 HTTP request duy nhất:** Khác với `DongBoNgayService`, `tuDongLienKet` chạy trực tiếp trên luồng HTTP request, không có `Phien` theo dõi %, không có nút Dừng.
4. **Ràng buộc độ mịn API sàn (phân biệt cấp SKU vs cấp Sản phẩm cha):**
   - **Thao tác cấp SKU** *(cập nhật được cho đúng 1 biến thể chọn lọc)*: Đẩy tồn kho, Cập nhật giá bán, Ảnh riêng biến thể (trên sàn hỗ trợ).
   - **Thao tác cấp Sản phẩm cha** *(tên, mô tả, thương hiệu, danh mục, ảnh chính, size chart)*: API sàn đều gắn vào Product ID cha. Đặc biệt trên **TikTok Shop**, `PUT /product/202309/products/{product_id}` **bắt buộc gửi danh sách đầy đủ `skus` của sản phẩm cha đó** (nếu gửi thiếu SKU con đang tồn tại, sàn có thể hiểu nhầm là xóa SKU!). Tuy nhiên, điều đó **chỉ đòi hỏi nạp đúng 1 sản phẩm cha chứa SKU được chọn (cùng các SKU anh em của riêng sản phẩm đó)**, chứ tuyệt đối **không** cần quét toàn bộ 70+ sản phẩm còn lại trong hệ thống!

### 3.2. ⚠️ Lỗi nghiêm trọng phát hiện ngay trên thanh Bulk Bar hiện tại (`[Đẩy tồn lại]`)

Ngoài nút `[Đưa sản phẩm FCentric lên sàn…]`, thanh Bulk Bar hiện tại trong [`ChannelMappingsPage.jsx:523-556`](../frontend/src/pages/channels/ChannelMappingsPage.jsx#L523-L556) đang tồn tại nút **`[Đẩy tồn lại]`** với một lỗi hiệu năng cực nghiêm trọng:

- Hàm `dayTonLai` chạy vòng `for (const dong of canDay)` và gọi tuần tự **N HTTP requests** tới `POST /api/v1/kenh-ban-hang/lien-ket/{id}/thu-lai`.
- Bên BE, hàm [`thuLai(lienKetId)`](../backend/src/main/java/com/dev/backend/services/impl/entities/KenhBanHangDongBoServiceImpl.java#L7145) gọi `moKetNoiDayTon(kenhCuaDong)` ([`7994-8043`](../backend/src/main/java/com/dev/backend/services/impl/entities/KenhBanHangDongBoServiceImpl.java#L7994-L8043)). Riêng trên **Shopify**, `moKetNoiDayTon` luôn gọi **`taiDanhSachSkuShopify(domain, token, null)` (`8038`)**.
- **Hậu quả thực tế:** Khi người dùng chọn tất cả **78 SKU** trên trang Sản phẩm Shopify *(đúng như ảnh chụp màn hình người dùng đã cung cấp)* rồi bấm `[Đẩy tồn lại]`, trình duyệt gửi **78 HTTP request nối đuôi nhau**, và Backend **tải lại toàn bộ danh mục sản phẩm Shopify 78 lần liên tiếp** — gây nghẽn khóa, lãng phí băng thông/quota gấp nhiều lần so với bấm `[Đồng bộ ngay]`!
- Tương tự, [`doiNhieu`](../frontend/src/pages/channels/ChannelMappingsPage.jsx#L475-L499) (`Bật đồng bộ` / `Ngừng đồng bộ`) cũng đang gọi tuần tự N lần `PUT /api/v1/kenh-ban-hang/lien-ket/{id}` thay vì 1 batch API.

### 3.3. Đánh giá thiết kế mới & Đề xuất UX hợp nhất cho người dùng cuối

#### Nhận xét thẳng thắn về định hướng của người dùng
- **Điểm rất hợp lý:** Thanh bulk bar xám hiện tại (`Bật đồng bộ`, `Ngừng đồng bộ`, `Đẩy tồn lại`) vừa chiếm chiều cao bảng, vừa **trùng chức năng** và **gây phân mảnh tư duy** với cụm `[⋯]` + `[Đồng bộ ngay]` ở góc trên bên phải (*đặc biệt ở nút `Đẩy tồn lại` vs `Đẩy lại toàn bộ tồn`*). Hợp nhất điểm điều khiển về cụm thao tác chính giúp bảng dữ liệu thoáng hơn và thống nhất một đầu mối hành động.
- **2 rủi ro UX cần giải quyết nếu chỉ giữ nút ở đầu trang:**
  1. **Rủi ro mất tầm nhìn (Scroll-away):** Khi người dùng cuộn xuống giữa hoặc cuối danh sách 20–50 sản phẩm để tick chọn 1 vài SKU ở dưới, `ListPageHeader` ở đầu trang bị cuộn khuất khỏi màn hình (đặc biệt trên điện thoại 390px và máy tính bảng dọc).
  2. **Rủi ro bấm nhầm phạm vi (Scope confusion):** Nếu người dùng vô tình đang tick 1 SKU ở đầu trang rồi quên, sau đó bấm nút chính để *"đồng bộ toàn gian hàng"*, mà nút đó đã đổi sang *"Chỉ đồng bộ 1 SKU"*, họ dễ hiểu nhầm là đã đồng bộ cả sàn.

#### So sánh 3 phương án thiết kế giao diện hợp nhất

| Phương án | Mô tả cơ chế | Ưu điểm | Nhược điểm | Kết luận |
| :--- | :--- | :--- | :--- | :--- |
| **PA-A: Dynamic Contextual Header** | Xóa hoàn toàn thanh bulk bar trên bảng. Khi `chon.size === 0`, đầu trang là `[⋯]` + `[Đồng bộ ngay]`. Khi `chon.size > 0`, chính cụm nút đầu trang biến đổi thành `[N SKU đã chọn ×]` + `[Đồng bộ N SKU ▾]` + `[⋯]`. | Sạch 100% phía trên bảng; 0 vùng dư thừa; đúng nguyên tắc hợp nhất một đầu mối. | Khi cuộn sâu xuống danh sách hoặc ở màn hình mobile, người dùng phải cuộn ngược lên đầu trang để bấm nút. | Tốt cho desktop màn cao, chưa tối ưu khi cuộn danh sách dài. |
| **PA-B *(Khuyến nghị mạnh nhất)*: Contextual Split Button đầu trang + Sticky Floating Pill thông minh** | **Xóa sạch thanh bulk bar xám trên bảng**. Khi `chon.size > 0`, đầu trang đổi sang cụm ngữ cảnh (`[N SKU đã chọn ×]` + `[Thao tác chọn lọc ▾]` / `[Đồng bộ N SKU]`). Chỉ **khi đầu trang bị cuộn khuất khỏi viewport** (dùng `IntersectionObserver`) hoặc trên mobile, mới nổi lên một **pill nhỏ gọn ở mép dưới màn hình** chứa đúng các nút hành động đã hợp nhất (dùng chung 1 component thao tác). | Giữ bảng sạch 100% như người dùng muốn; **không trùng lặp với header** khi đang nhìn thấy header; vẫn **bấm được ngay tại chỗ** kể cả khi đang cuộn ở dòng thứ 50 hay trên mobile. | Cần thêm ~30 dòng CSS/observer nhẹ để theo dõi vùng hiển thị header. | **Tối ưu nhất về cả thẩm mỹ lẫn trải nghiệm vận hành thực tế.** |
| **PA-C: Slim Chip Bar gắn trên `thead`** | Thu gọn thanh bulk bar thành 1 dải pill mỏng sticky ngay dưới `ListToolbar`. | Luôn ở trong tầm mắt khi cuộn. | Vẫn giữ 2 thanh điều khiển tách rời (1 ở header, 1 ở bảng) — chưa giải quyết triệt để cảm giác trùng lặp như PA-A/B. | Dự phòng nếu không muốn dùng floating pill. |

#### Minh họa hành vi cụm nút theo ngữ cảnh (PA-B)

**Trạng thái 1 — Không chọn SKU nào (`chon.size === 0`):**
```text
[ Sản phẩm Shopify ]                     [ ⋯ ]   [ 🔄 Đồng bộ ngay ]
                                            │
  Menu [⋯] khi chưa chọn:                   ├── Tải sản phẩm từ Shopify (kéo & ghép SKU từ sàn)
                                            ├── Đưa sản phẩm chưa liên kết / có thay đổi lên Shopify…
                                            ├── Cập nhật giá cho các SKU đang "Lệch giá" (N SKU)
                                            └── Đẩy lại toàn bộ tồn (ép đẩy tất cả, bỏ qua Delta)
```

**Trạng thái 2 — Đang chọn `K` SKU (`chon.size > 0`, ví dụ `1 SKU` ở ảnh chụp màn hình):**
```text
[ Sản phẩm Shopify ]   [ 1 SKU đã chọn · Bỏ chọn × ]   [ ⋯ ]   [ 🔄 Đồng bộ 1 SKU ▾ ]
                                                          │              │
  Menu [⋯] cho nhóm SKU đang chọn:                        │              ├── ⚡ Đẩy tồn ngay (1 SKU)
  ├── Bật đồng bộ (cho SKU đang ngừng)                    │              ├── 🏷️ Cập nhật giá bán (1 SKU)
  ├── Ngừng đồng bộ (xác nhận nếu > 1 SKU đang bật)      │              ├── 📦 Cập nhật thông tin & ảnh (theo 1 SP cha)
  ├── Hủy liên kết (nếu cần gỡ ghép)                     │              └── 🚀 Đồng bộ trọn bộ (Thông tin + Giá + Tồn)
  └── ── Ngữ cảnh toàn gian hàng ──                       │
      └── Chuyển sang Đồng bộ toàn gian hàng             └── (Giữ lối thoát rõ ràng tránh quên đang tick)
```

#### Đề xuất tách rõ 3 cấp hành động đồng bộ (cả Chọn lọc lẫn Toàn sàn)

Thay vì nhồi mọi thứ vào một nút `"Đưa sản phẩm FCentric lên sàn…"` chạy 100% danh mục hay ép người dùng gạt công tắc:
1. **Mức 1 — `Đẩy tồn` *(Mặc định nhanh, an toàn tuyệt đối)*:** Chỉ gửi số tồn kho tính theo quy tắc. Không bao giờ kích hoạt kiểm duyệt sàn hay lỗi khóa giá campaign. Với chọn lọc > 1 SKU, gọi **1 API batch duy nhất** (`POST /api/v1/kenh-ban-hang/{maKenh}/day-ton-chon`), tải catalog/token đúng **1 lần**, áp dụng `khoaDayTon`.
2. **Mức 2 — `Cập nhật giá bán` *(Tách riêng)*:** Chỉ gọi API cập nhật giá (`PUT variants/{id}.json` / GraphQL `productVariantsBulkUpdate` trên Shopify, `update_price` cho cả đơn & đa phân loại trên Shopee, `updatePriceQuantity` tách khỏi stock hoặc chỉ SKU đổi giá trên Lazada, API Update Price riêng của TikTok Shop — **không gọi full `editProduct`**!). Sau khi sàn nhận thành công, cập nhật ngay `gia_ban_san` và xóa nhãn `Lệch giá`. Nếu sàn từ chối vì SKU đang khóa chiến dịch khuyến mãi, báo lỗi rõ ở SKU đó chứ **không làm gián đoạn đẩy tồn**.
3. **Mức 3 — `Cập nhật thông tin & ảnh` *(Theo đúng sản phẩm cha của SKU được chọn)*:** Chỉ nạp các `SanPhamQuanAo` cha tương ứng với danh sách `lienKetIds` (hoặc danh sách `spIds` được chọn / có cờ `info_dirty = true`).
   - So sánh với chữ ký nội dung **lưu trong DB** (`info_signature` gồm tên + mô tả + danh mục + thương hiệu + ảnh cha + thuộc tính bắt buộc) chứ không chỉ giữ trên RAM.
   - Hiển thị ghi chú ngắn gọn, trung thực trên hộp xác nhận cho Shopee / Lazada / TikTok Shop: *"Thay đổi tên, ảnh hoặc thuộc tính có thể đưa sản phẩm qua bước kiểm duyệt lại của sàn (bản đang bán vẫn hiển thị trong lúc chờ)."*

#### 9 Edge Cases bắt buộc phải xử lý khi thiết kế luồng mới

1. **Chọn hỗn hợp nhiều trạng thái** *(ví dụ chọn 5 SKU: 2 đang bật, 2 đang ngừng đồng bộ, 1 chưa có mã sàn / bị lỗi)*:
   - Với `Đẩy tồn`: tự lọc chỉ đẩy 2 bật + 1 lỗi; 2 SKU đang ngừng tự động bỏ qua và thông báo rõ (*"Đã đẩy 3 SKU, bỏ qua 2 SKU đang ngừng đồng bộ"*). Không âm thầm bật lại SKU mà người dùng chủ động tắt!
   - Với `Bật đồng bộ` / `Ngừng đồng bộ` trong `[⋯]`: chỉ bật/ẩn hoặc kích hoạt tương ứng số SKU hợp lệ (ví dụ nếu toàn bộ đều đang bật thì vô hiệu hóa mục `Bật đồng bộ` và ghi rõ trạng thái).
2. **Chọn 1 biến thể nhưng cập nhật thuộc tính cấp Sản phẩm cha** *(tên sản phẩm, mô tả, thương hiệu, ảnh chung)*:
   - Đặc biệt với **TikTok Shop (`PUT editProduct`)**: phải nạp toàn bộ biến thể anh em đang hoạt động của sản phẩm cha đó để tránh mất SKU trên sàn, rồi chỉ **gửi đúng 1 request** cho 1 sản phẩm cha đó — kèm hiển thị rõ dòng giải thích cho người dùng: *"Thông tin chung & ảnh chính sẽ áp dụng cho sản phẩm '<Tên SP>' (4 phân loại)"*.
3. **Chọn nhiều qua checkbox tiêu đề trang (`78 SKU`) vs chọn nhiều sản phẩm ở nhiều trang:**
   - Giữ rõ ngữ nghĩa *"78 SKU trên trang này"* (vì phân trang theo sản phẩm), không giữ ngầm checkbox sang trang khác gây xóa/đẩy nhầm SKU ngoài tầm mắt.
   - Bổ sung nhanh tab/chip lọc **`Có thay đổi / Lệch giá`** để người dùng không phải lật từng trang tick tay 78 dòng khi vừa sửa giá hàng loạt.
4. **Chạy nền + Lock chống đụng độ khi chọn số lượng lớn:**
   - Nếu chọn `≤ 5` SKU đẩy tồn: có thể thực thi nhanh trong 1 API batch (< 2–3 giây).
   - Nếu chọn nhiều (`> 5` SKU) hoặc có `Cập nhật thông tin & ảnh` (upload MinIO/CDN): chạy qua **phiên nền dùng chung `DongBoNgayService` (hoặc job nền chọn lọc cùng `khoaDayTon`)**, nút chuyển thành vòng tiến độ `%` và khóa thao tác xung đột trên bảng đúng như PA1.
5. **Tách biệt lỗi giá chiến dịch vs lỗi tồn kho:**
   - Khi người dùng chọn *"Đồng bộ trọn bộ (Thông tin + Giá + Tồn)"*, nếu sàn từ chối cập nhật giá do campaign lock (Shopee promotion lock / Lazada `501`), hệ thống **vẫn phải đẩy tồn thành công** và ghi cảnh báo rõ tại cột trạng thái lý do không cập nhật được giá (không đánh mất trạng thái đồng bộ tồn).
6. **Gắn cờ Dirty bền vững từ màn Sản phẩm gốc (chấm dứt vòng lặp thủ công):**
   - Bổ sung listener `@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)` khi lưu `SanPhamQuanAoService.update` / `updateBasicInfo` / `changeStatus` để tự đánh dấu `info_dirty` / `price_dirty` / `image_dirty` cho các liên kết đang bật trên `trang_thai_dong_bo_san_pham` — hoặc thậm chí có tùy chọn đẩy tự động/hiện thanh nhắc ngay tại trang Sản phẩm kênh: *"Có 3 SKU vừa thay đổi thông tin/giá trên FCentric → [Đẩy cập nhật 3 SKU]"*.
7. **Trạng thái hết hạn ủy quyền / chưa tải xong gian hàng & Mobile `44px`:**
   - Khi `hetHanUyQuyen = true`, các thao tác gọi sàn (`Đẩy tồn`, `Cập nhật giá`, `Cập nhật thông tin`, `Đồng bộ ngay`) phải giữ `aria-disabled` + tooltip + `toast.info` giải thích lý do; riêng thao tác nội bộ thuần DB (`Ngừng đồng bộ`, `Hủy liên kết`, `Bỏ chọn`) vẫn dùng được bình thường. Mọi nút trong floating pill và header giữ chiều cao chạm tối thiểu `44px` trên mobile (`max-sm:h-11`).
8. **Lối thoát khi đang chọn SKU nhưng muốn đồng bộ cả sàn:**
   - Trong dropdown khi `chon.size > 0`, luôn giữ 1 tùy chọn rõ ràng ở cuối hoặc nút `× Bỏ chọn` ngay cạnh badge đếm SKU để người dùng không bị kẹt trong chế độ chọn lọc.
9. **Kiểm soát phân quyền & phòng chống IDOR/Quá tải (`hunt-springboot` & `api-security`):**
   - Mọi endpoint batch mới (VD: `POST /api/v1/kenh-ban-hang/{maKenh}/lien-ket/day-chon`, `PUT /api/v1/kenh-ban-hang/{maKenh}/lien-ket/trang-thai-hang-loat`) BẮT BUỘC gắn `@RequireAuth(roles = {IRoleType.quan_tri_vien})`.
   - BẮT BUỘC kiểm tra mọi `lienKetId` gửi lên đều thuộc đúng `kenh.getId()` của `{maKenh}` trên URL (chống IDOR truyền ID của kênh khác) và giới hạn kích thước danh sách (VD: `@Size(min = 1, max = 200)` trong Request DTO) để chống payload quá tải hoặc DoS làm kiệt quệ quota sàn.

---

## TASK 4 — Xử lý sự cố cấp Shop & cấp Sản phẩm trên 4 sàn (`AUDIT-146`)

> **Tình trạng hiện tại:** Hệ thống **chưa phát hiện và chưa khóa đồng bộ tự động ở cấp Shop** khi gian hàng bị đóng băng/cấm/mất kết nối ở phía sàn; ở cấp Sản phẩm, cả backend và frontend **đang vô tình che mất lý do lỗi** khi sản phẩm bị sàn ngừng bán/từ chối/xóa.

### 4.1. Thực trạng xử lý sự cố cấp Shop (Bị khóa / Đóng băng / Banned / Mất kết nối API / Hết hạn)

1. **Tầng Database ([`KenhBanHang.java`](../backend/src/main/java/com/dev/backend/entities/KenhBanHang.java#L1-L160)) thiếu trường sức khỏe gian hàng:**
   - Thực thể hiện chỉ có `apiUrl` (`L46–48`), `shopCipher` (`L66–68`), `tokenExpiresAt` (`L70–71`) và `trangThai` mặc định `1` (`L74–76`).
   - **Hoàn toàn chưa có cột** lưu trạng thái sức khỏe thực tế từ sàn (ví dụ: bình thường, đóng băng, bị khóa, hết hạn ủy quyền, tạm ngưng bởi hệ thống), lý do chi tiết và thời điểm phát hiện.
2. **4 hàm kiểm tra kết nối bỏ qua trạng thái bị khóa/cấm từ API sàn:**
   - **Shopify ([`KenhBanHangServiceImpl.java`](../backend/src/main/java/com/dev/backend/services/impl/entities/KenhBanHangServiceImpl.java#L542)):** `testShopifyConnection` chỉ bắt `HttpClientErrorException.Unauthorized | Forbidden` (`401`/`403`). Trong `phanLoaiLoiShopify` ([`KenhBanHangDongBoServiceImpl.java`](../backend/src/main/java/com/dev/backend/services/impl/entities/KenhBanHangDongBoServiceImpl.java#L9568-L9586)), mã chuẩn Shopify cho **store bị đóng băng (`402 Payment Required`)** và **store bị khóa (`423 Locked`)** chưa được xử lý nên rơi xuống nhánh `default` → trả `KetQuaGuiTon.loiSku(...)` thay vì `loiCaKenh`! Hậu quả là hệ thống tưởng lỗi từng SKU chứ không biết cả gian hàng Shopify đã ngưng hoạt động.
   - **Shopee ([`KenhBanHangServiceImpl.java`](../backend/src/main/java/com/dev/backend/services/impl/entities/KenhBanHangServiceImpl.java#L2244-L2245)):** `testShopeeConnection` gọi `client.getShopInfo()` nhưng chỉ kiểm tra `res != null && res.path("error").asText("").isEmpty()`, **bỏ qua hoàn toàn trường `status`** của Shopee `v2.shop.get_shop_info` (`NORMAL` / `FROZEN` / `BANNED`). Trong `phanLoaiLoiShopee` ([`KenhBanHangDongBoServiceImpl.java`](../backend/src/main/java/com/dev/backend/services/impl/entities/KenhBanHangDongBoServiceImpl.java#L12477)), hàm chỉ trả về `String` chung chứ chưa tách ranh giới `loiCaKenh` và `loiSku`.
   - **Lazada ([`LazadaClient.java`](../backend/src/main/java/com/dev/backend/services/lazada/LazadaClient.java#L153-L175)):** `testConnection()` gọi `/seller/get` nhưng chỉ đọc `seller_id`, `name`, `short_code`, `location`, không đọc cờ trạng thái hoạt động của nhà bán hàng.
   - **TikTok Shop ([`KenhBanHangServiceImpl.java`](../backend/src/main/java/com/dev/backend/services/impl/entities/KenhBanHangServiceImpl.java#L1737-L1738)):** `testTikTokConnection` chỉ kiểm tra danh sách từ `getAuthorizedShops` mà bỏ qua trạng thái shop bị khóa/đình chỉ; đáng chú ý hơn, dòng `1738` còn **ghi đè `kenhDb.setApiUrl(shop.getName())`** nếu tên gian hàng khác `apiUrl`. Ở chiều đẩy tồn, `phanLoaiLoiTikTok` ([`KenhBanHangDongBoServiceImpl.java`](../backend/src/main/java/com/dev/backend/services/impl/entities/KenhBanHangDongBoServiceImpl.java#L9623-L9691)) đã nhận diện được `105001`, `105002`, `401`, `403`, `429`, `105003` ở mức `loiCaKenh`, nhưng mới dừng ở bước trả kết quả về luồng đẩy chứ chưa tự khóa/đánh dấu ngưng đồng bộ shop trong DB.
3. **Cảnh báo hệ thống ([`ThongBaoHeThongService.java`](../backend/src/main/java/com/dev/backend/services/impl/entities/ThongBaoHeThongService.java#L1-L310)) mới đếm trên RAM, không tự ngắt Shop:**
   - Bộ đếm `soLuotLoiDayTon` và `phanLoaiLoiDayTon` (các rule H1–H5) chỉ phát thông báo nội bộ cho người dùng sau khi lỗi lặp lại; khi khởi động lại server sẽ mất bộ đếm và **không tự chuyển shop sang trạng thái tạm ngưng đồng bộ** (như tắt/chặn đẩy tồn toàn shop hoặc ngừng cron cho kênh đó).
4. **Hiệu ứng ẩn kênh & thiếu cảnh báo trên giao diện Frontend:**
   - [`ThanhNhacUyQuyen.jsx`](../frontend/src/components/channel/ThanhNhacUyQuyen.jsx#L21) kiểm tra `if (san?.kieuKetNoi !== "uy_quyen") return null;` → **bỏ qua Shopify** (vốn kết nối bằng khóa API / token cấu hình thủ công), khiến người dùng Shopify không thấy thanh nhắc khi mất kết nối.
   - `ketNoiKenh.js` (`L30–33`) và `kenhDaKetNoi.js` (`L47`) lọc danh sách kênh hiển thị bằng hàm `daKetNoi(dto)` vốn chỉ chấp nhận `trangThai === "dang_hoat_dong" || trangThai === "het_han"`. Nếu kênh rơi vào trạng thái `"loi"` (lỗi kết nối/bị khóa), **Sidebar lập tức ẩn luôn kênh đó**, khiến người dùng không thể bấm vào kênh để xem thông báo lỗi hoặc kết nối lại!

### 4.2. Thực trạng xử lý sự cố cấp Sản phẩm (Ngừng bán / Đóng băng / Từ chối duyệt / Xóa)

| Sàn | Tình trạng phát hiện ở Backend | Vấn đề khi hiển thị dưới SKU ở Frontend |
| :--- | :--- | :--- |
| **Shopify** | Luồng tải sản phẩm ([`KenhBanHangDongBoServiceImpl.java`](../backend/src/main/java/com/dev/backend/services/impl/entities/KenhBanHangDongBoServiceImpl.java#L383-L385)) dọn các bản ghi không còn thấy trên sàn bằng cách xóa `maSanPhamKenh = null` và chuyển `trangThaiDongBo = "chua_dong_bo"`. Chưa tách rõ sản phẩm bị chuyển `DRAFT` / `ARCHIVED` với sản phẩm bị xóa hẳn. | Tại [`ChannelMappingsPage.jsx`](../frontend/src/pages/channels/ChannelMappingsPage.jsx#L720) (và [`SyncLogDetailSheet.jsx`](../frontend/src/components/channel/SyncLogDetailSheet.jsx#L62)), giao diện chỉ render `chiTietLoi` khi `{dong.trangThaiLienKet === "loi"}`. Vì backend đặt về `"chua_dong_bo"`, lý do ngưng đồng bộ bị ẩn sạch dưới dòng SKU. |
| **Shopee** | `taiSanPhamTuKenh` gọi `client.getItemList(0, 100, "NORMAL")` (`L11468`), chỉ lấy tối đa 100 sản phẩm trạng thái `NORMAL`. Mọi `oldItemId` không có trong `aliveItemIds` (`L11610–11611`) bị đẩy vào `xuLySanPhamBiXoaHoacBatThuongShopee` (`L11644–11672`) → xóa `maSanPhamKenh = null`, gán `"chua_dong_bo"`. Không kéo sản phẩm `BANNED` / `UNLIST` để ghi rõ lý do sàn khóa hay tạm ẩn. | Hậu quả kép: (1) Nếu shop có >100 SP, SP từ thứ 101 bị xóa nhầm liên kết; (2) SP bị sàn cấm/ngừng bán bị đổi sang `"chua_dong_bo"` nên UI ẩn hoàn toàn `chiTietLoi` dưới SKU. |
| **Lazada** | Chưa gọi endpoint kiểm duyệt `GET /product/qc/status/get` (`status` + `reason`) để lấy lý do sản phẩm bị từ chối hoặc khóa bài; chưa tách lỗi SellerSKU cũ (`L9356`: `501` / `use skuid`) thành hướng dẫn ánh xạ lại rõ ràng. | Không có thông tin từ chối kiểm duyệt (`QC reason`) từ sàn để hiển thị dưới SKU; người dùng không biết phải sửa nội dung hay ảnh trước khi đẩy lại. |
| **TikTok Shop** | `taiSanPhamTuKenh` chỉ bỏ qua `DELETED` (`L607`), không đọc trường `audit_failed_reasons` cho sản phẩm đang bị từ chối/đóng băng mà gán thẳng `"thanh_cong"` (`L655`). Chiều đẩy tồn mới xử lý mã `12052528` và `12052901` thành `loiSku` (`L9684–9691`). | Khi sản phẩm bị đóng băng/từ chối kiểm duyệt trên Seller Center nhưng chưa đẩy tồn lỗi, bảng ánh xạ vẫn báo xanh (`"thanh_cong"`) và chỉ đến khi đẩy tồn fail mới hiện lỗi. |

### 4.3. Thiết kế xử lý chuẩn đề xuất cho Cấp Shop & Cấp Sản phẩm

1. **Phân tách rạch ròi 2 tầng trạng thái & tự động ngắt đồng bộ cấp Shop:**
   - Thêm trạng thái sức khỏe shop vào `KenhBanHang` (`NORMAL`, `DISCONNECTED`, `TOKEN_EXPIRED`, `SHOP_FROZEN`, `SHOP_BANNED`, `BILLING_HOLD`) kèm `lyDoLoiKenh` và `tamNgungTuDong` (khi có lỗi cấp shop, đánh dấu tạm ngưng cron đẩy tồn để không spam quota, đồng thời vô hiệu hóa công tắc từng SP hoặc hiển thị banner khóa ở đầu trang Sản phẩm/Tổng quan).
   - Bắt buộc phân loại lỗi mức `loiCaKenh` cho cả 4 sàn:
     - **Shopify:** bổ sung HTTP `402` (`BILLING_HOLD`) và `423` (`SHOP_FROZEN`) vào `phanLoaiLoiShopify` → `loiCaKenh`.
     - **Shopee:** đọc trường `status` của `getShopInfo()` (`FROZEN` / `BANNED`); nâng cấp `phanLoaiLoiShopee` trả về phân loại có cấu trúc (`loiCaKenh` vs `loiSku`).
     - **Lazada:** đọc trạng thái tài khoản seller từ `/seller/get` và lỗi token/khóa shop.
     - **TikTok Shop:** giữ nguyên `apiUrl` đúng bản chất, không ghi đè bằng `shop.getName()`, đọc trạng thái từ `getAuthorizedShops` và gắn trực tiếp `loiCaKenh` (`105001`, `105002`, `401`, `403`) vào trạng thái shop.
   - **Sửa rule hiển thị Sidebar & Thanh nhắc kết nối:** Cập nhật `ketNoiKenh.js` (`daKetNoi`) giữ lại các kênh ở trạng thái `"loi"` / `"tam_ngung"` trên Sidebar (hiển thị chấm cảnh báo đỏ/vàng); sửa `ThanhNhacUyQuyen.jsx` hỗ trợ hiển thị cảnh báo mất kết nối/bị khóa cho cả Shopify (không lọc cứng `kieuKetNoi !== "uy_quyen"`).
2. **Hiển thị minh bạch lý do ngừng bán / lỗi dưới từng SKU ở cấp Sản phẩm:**
   - Không xóa trắng trạng thái lỗi thành `"chua_dong_bo"` khi sản phẩm bị sàn từ chối/đóng băng/ngừng bán; thay vào đó giữ mã liên kết tham chiếu (nếu SP vẫn tồn tại trên sàn ở trạng thái `BANNED` / `UNLIST` / `DRAFT` / `ARCHIVED` / `QC_FAILED`), chuyển `trangThaiDongBo = "loi"` (hoặc `"ngung_ban_tren_san"`), tắt `choPhepDongBo = false` để cron không cố đẩy lại gây lỗi liên tiếp, và ghi hướng dẫn sửa trực tiếp vào `chiTietLoi`.
   - Kéo lý do kiểm duyệt thực tế: đọc `audit_failed_reasons` (TikTok), `GET /product/qc/status/get` (Lazada), trạng thái `BANNED` / `UNLIST` qua phân trang đầy đủ của Shopee (`getItemList`), và `status` (`DRAFT`/`ARCHIVED`) của Shopify.
   - Sửa [`ChannelMappingsPage.jsx`](../frontend/src/pages/channels/ChannelMappingsPage.jsx#L720): thay điều kiện hiển thị cứng `{dong.trangThaiLienKet === "loi"}` bằng hiển thị callout lỗi bất cứ khi nào `dong.chiTietLoi` có giá trị (kèm phân biệt màu cảnh báo mức **Lỗi chặn đẩy** vs **Cảnh báo từ sàn**), giúp người dùng nhận diện ngay SKU nào bị sàn khóa/ngừng bán và cần sửa gì ở FCentric trước khi bật lại đồng bộ.

---

## TASK 5 — Nút đồng bộ tổng cạnh `+` trên Sidebar & 4 nút đồng bộ nhanh cho từng sàn (`AUDIT-147`)

> **Cảnh báo kỹ thuật quan trọng:** Backend **đã có** endpoint `POST /api/v1/kenh-ban-hang/dong-bo-tat-ca` gọi [`dongBoTatCa()`](../backend/src/main/java/com/dev/backend/services/impl/entities/KenhBanHangDongBoServiceImpl.java#L7065-L7099), nhưng **TUYỆT ĐỐI KHÔNG ĐƯỢC** gắn thẳng nút đồng bộ tổng ngoài Sidebar vào hàm này vì 5 lỗi kiến trúc nghiêm trọng.

### 5.1. Kiểm toán API & giao diện hiện tại

1. **Cấu trúc Sidebar hiện hành ([`BackofficeSidebar.jsx`](../frontend/src/components/backoffice/BackofficeSidebar.jsx#L883-L908), [`L1064-L1107`](../frontend/src/components/backoffice/BackofficeSidebar.jsx#L1064-L1107) & [`sidebar.config.js`](../frontend/src/components/backoffice/sidebar.config.js#L76), [`L338-L397`](../frontend/src/components/backoffice/sidebar.config.js#L338-L397)):**
   - Tiêu đề nhóm `KÊNH BÁN HÀNG` hiện mới bố trí 1 nút `+` (thêm/kết nối kênh). Chưa có nút đồng bộ tổng ở bên cạnh.
   - Bên dưới, mỗi sàn đã kết nối (Shopify, Lazada, TikTok Shop, Shopee) là một hàng nút accordion dùng để mở/gập 4 mục con (`Tổng quan`, `Sản phẩm`, `Đơn hàng`, `Cấu hình`). Hiện chưa có nút đồng bộ nhanh cho từng sàn.
   - State tiến độ & kết quả đồng bộ trên Frontend (`boNhoDongBo.js` `L19–44`, `ketQuaThaoTac.js` `L10–20`) chưa làm hub chia sẻ trạng thái giữa Sidebar với nút `[Đồng bộ ngay]` bên trong từng trang sàn, nên nếu bấm ở Sidebar sẽ không phản ánh vòng quay loading/lock vào trong trang và ngược lại.
2. **5 lỗi của `dongBoTatCa()` (`KenhBanHangDongBoServiceImpl.java:7065–7099`) khiến không thể dùng trực tiếp:**
   - **Lỗi 1 — `@Transactional(rollbackFor = Exception.class)` (`L7065`) ôm toàn bộ HTTP I/O cả 4 sàn:** Toàn bộ thời gian chờ phản hồi mạng từ Shopify, Lazada, TikTok, Shopee đều giữ một kết nối Database mở; tệ hơn, chỉ cần sàn cuối cùng văng lỗi, **toàn bộ dữ liệu DB đã cập nhật cho 3 sàn đầu bị rollback sạch**, gây lệch trạng thái giữa sàn (đã nhận tồn) và DB (tưởng chưa đẩy).
   - **Lỗi 2 — Chạy đồng bộ tuần tự (blocking HTTP):** 1 kênh mất 15–30 giây → 4 kênh dễ vượt timeout HTTP của trình duyệt/proxy.
   - **Lỗi 3 — Thiếu `try/catch` cô lập từng sàn:** Lỗi ở 1 sàn có thể làm đổ cả yêu cầu đồng bộ tổng.
   - **Lỗi 4 — Bỏ qua `kiemTraDaKetNoi` và `boQuaBackoffLoi`:** Gọi bừa lên cả kênh đã mất kết nối, hết hạn token hoặc đang trong thời gian chờ 60 phút, làm lãng phí quota.
   - **Lỗi 5 — Kéo đơn lệch chuẩn & trả kết quả mập mờ:** Dòng `7093` hardcode `syncShopeeOrders(kenh, 30)` phút, không gọi `doiSoatTaiChinhKenh` (90 ngày như `DongBoNgayService`), và dòng `7096` chỉ trả `.soDong(totalSku)` không phân tách được sàn nào thành công, sàn nào lỗi hay đang bị khóa.

### 5.2. Đề xuất thiết kế Sidebar & kiến trúc đồng bộ chuẩn xác

```text
KÊNH BÁN HÀNG                       [↻]  [+]     <- (1) Nút đồng bộ tổng cạnh dấu "+"
 ├── ⊞ Bán hàng tại quầy
 ├── 🛍️ Shopify                    [↻]  [⌄]     <- (2) 4 nút đồng bộ nhanh anh em cạnh mũi tên xổ
 │     ├── Tổng quan / Sản phẩm / Đơn hàng / Cấu hình
 ├── 🧡 Lazada                     [↻]  [⌄]
 ├── 🎵 TikTok Shop                [↻]  [⌄]
 └── 🧺 Shopee                     [↻]  [⌄]
```

1. **Quy chuẩn HTML / Accessibility & Trạng thái UI trên Sidebar:**
   - **Tuyệt đối không lồng `<button>` trong `<button>`:** Mỗi hàng kênh đổi thành container `<div className="flex items-center ...">`: phần bên trái là `<button type="button">` mở/thu gọn cây menu con; phần bên phải là `<button type="button">` kích hoạt đồng bộ riêng kênh đó (ngăn nổi bọt click, có `aria-label` rõ ràng).
   - Khi một kênh đang đồng bộ → icon `↻` của kênh đó xoay (`animate-spin`) và disable nút bấm trùng; khi bấm **nút đồng bộ tổng cạnh `+`**, cả icon tổng lẫn icon các kênh đủ điều kiện đồng bộ cùng xoay độc lập cho tới khi từng kênh báo xong.
   - Nếu kênh đang lỗi cấp Shop (`tamNgungTuDong` / hết hạn / bị khóa): nút `↻` của kênh đó hiện cảnh báo màu cam/đỏ + tooltip lý do hoặc dẫn tới cấu hình thay vì bấm vô ích.
2. **Quyền hạn (RBAC) & Tầng API đề xuất:**
   - Kiểm tra đúng phân quyền theo chuẩn `@RequireAuth` cho cả 5 nút (ẩn nút trên Sidebar nếu user không có quyền thao tác đồng bộ kênh bán hàng).
   - **4 nút đồng bộ nhanh từng sàn:** Gọi thẳng API nền `POST /api/v1/kenh-ban-hang/{maKenh}/dong-bo-ngay` của [`DongBoNgayService.java`](../backend/src/main/java/com/dev/backend/services/impl/entities/DongBoNgayService.java) (đang thực thi 2 pha `dayTonTheoQuyTacDaLuu` → `layDonHang` 24h + `doiSoatTaiChinhKenh` 90 ngày + khóa `ReentrantLock`).
   - **Nút đồng bộ tổng cạnh `+`:** Refactor `POST /api/v1/kenh-ban-hang/dong-bo-tat-ca` thành điều phối nền **không gắn `@Transactional` ở hàm tổng**: kiểm tra danh sách kênh đang kết nối và không bị khóa shop → kích hoạt song song `DongBoNgayService` theo từng kênh độc lập (mỗi kênh tự giữ `ReentrantLock` và transaction ngắn riêng) → trả ngay HTTP `202 Accepted` kèm trạng thái từng kênh (kênh nào bắt đầu chạy, kênh nào bị bỏ qua vì shop lỗi hoặc đang chạy sẵn).
   - Mở rộng `boNhoDongBo.js` làm kho trạng thái dùng chung theo key `maKenh` (và trạng thái tổng hợp) để Sidebar và nút `[Đồng bộ ngay]` bên trong trang từng sàn chia sẻ cùng một trạng thái chạy/kết quả/lock, chống bấm chồng ở 2 vị trí.

---

## TASK 6 — Kiểm toán toàn bộ Cron Job trên 4 sàn (`AUDIT-148`)

> **Tóm tắt kiểm toán:** Hệ thống đã tách được luồng chạy định kỳ đẩy tồn, kéo đơn, làm mới token, nhận webhook Shopify và dọn dẹp dữ liệu; tuy nhiên **chưa có đồng bộ trạng thái kiểm duyệt/thông tin/giá sản phẩm tự động**, thiếu `@EventListener` nội bộ, và nhiều cơ chế bảo vệ quota mới chỉ áp dụng cục bộ trên 1 sàn.

### 6.1. Bảng kiểm kê toàn bộ `@Scheduled` trong 8 tệp `workers/` & 3 lớp `services/shopify/`

| STT | Lớp / Tệp nguồn | Vị trí dòng đã kiểm tra | Nhiệm vụ hiện tại | Ghi nhận vấn đề |
| :--- | :--- | :--- | :--- | :--- |
| 1 | [`InventoryChannelSyncJob.java`](../backend/src/main/java/com/dev/backend/workers/InventoryChannelSyncJob.java#L63) (`JOB-01`) | Dòng `63` | Đẩy tồn định kỳ các sàn theo rule/delta (`dayTonTheoQuyTacDaLuu`) | Chỉ đẩy tồn; **không tự chạy `doiSoatTaiChinhKenh`** như nút `[Đồng bộ ngay]`; backoff lỗi 60 phút chưa phủ đủ ngoài TikTok. |
| 2 | [`InventoryChannelSyncJob.java`](../backend/src/main/java/com/dev/backend/workers/InventoryChannelSyncJob.java#L133) (`JOB-03`) | Dòng `133` | Quét đồng bộ tồn riêng cho **Shopify** | **Luôn tải toàn bộ catalog Shopify trước khi lọc delta**, gây lãng phí quota và chậm khi ít biến thể đổi tồn. |
| 3 | [`OmnichannelOrderSyncJob.java`](../backend/src/main/java/com/dev/backend/workers/OmnichannelOrderSyncJob.java#L304) | Dòng `304`, `2889–3025`, `3482` | Kéo đơn hàng định kỳ đa sàn về FCentric | Thiếu đồng bộ chủ động trạng thái sản phẩm/kiểm duyệt/lý do khóa bài kèm theo; chưa tự động dừng kênh khi gặp lỗi khóa shop. |
| 4 | [`OmnichannelTokenRefreshJob.java`](../backend/src/main/java/com/dev/backend/workers/OmnichannelTokenRefreshJob.java#L43) (`JOB-04`) | Dòng `43`, `47–85` | Tự động làm mới OAuth token định kỳ trước khi hết hạn | **Bỏ qua Shopify**; khi làm mới token thất bại (bị thu hồi/cấm shop) **chưa auto-pause kênh** để chặn các cron đẩy tồn/đơn chạy tiếp. |
| 5 | [`ShopifyWebhookWorker.java`](../backend/src/main/java/com/dev/backend/services/shopify/ShopifyWebhookWorker.java#L40) | Dòng `40`, `92` | Xử lý & retry hàng đợi webhook từ Shopify | Hoạt động ở mức xử lý sự kiện Shopify (đơn/tồn), chưa chuẩn hóa đồng bộ ngược thay đổi sản phẩm/trạng thái `DRAFT`/`ARCHIVED` về bảng đồng bộ. |
| 6 | [`ShopifyRealtimeRegistration.java`](../backend/src/main/java/com/dev/backend/services/shopify/ShopifyRealtimeRegistration.java#L32) | Dòng `32` | Đăng ký/duy trì webhook Shopify | Chỉ chạy cho Shopify; không áp dụng cho mô hình polling/push của 3 sàn còn lại. |
| 7 | [`DonHangRealtime.java`](../backend/src/main/java/com/dev/backend/services/shopify/DonHangRealtime.java#L27) | Dòng `27` | Đồng bộ nhanh đơn hàng realtime Shopify | Phạm vi đơn hàng Shopify. |
| 8 | [`DssSyncJob.java`](../backend/src/main/java/com/dev/backend/workers/DssSyncJob.java#L23) | Dòng `23` | Tác vụ đồng bộ cho module DSS (quyết định/báo cáo) | Ngoài phạm vi đẩy/kéo sản phẩm đa sàn. |
| 9 | [`SchedulingJob.java`](../backend/src/main/java/com/dev/backend/workers/SchedulingJob.java#L37) | Dòng `37`, `59`, `82`, `88`, `94` | 5 tác vụ lập lịch nghiệp vụ hệ thống nội bộ | Không thực hiện đồng bộ thông tin/giá/trạng thái sản phẩm đa sàn. |
| 10 | [`AuditLogCleanupJob.java`](../backend/src/main/java/com/dev/backend/workers/AuditLogCleanupJob.java#L34) | Dòng `34` | Dọn dẹp nhật ký audit định kỳ | Tác vụ bảo trì hệ thống. |
| 11 | [`ThongBaoCleanupJob.java`](../backend/src/main/java/com/dev/backend/workers/ThongBaoCleanupJob.java#L33) & [`PackingProofCleanupJob.java`](../backend/src/main/java/com/dev/backend/workers/PackingProofCleanupJob.java#L38) | Dòng `33` & dòng `38` | Dọn thông báo cũ & ảnh bằng chứng đóng gói hết hạn | Tác vụ bảo trì hệ thống. |

### 6.2. Các khoảng trống chức năng & lý do thiết kế ban đầu

1. **5 điểm còn thiếu trọng yếu trên hệ thống Cron Job:**
   - **Thiếu đồng bộ 2 chiều sản phẩm, giá, ảnh & trạng thái kiểm duyệt:** Không có cron nào phát hiện sản phẩm mới tạo/cập nhật/bị khóa ở FCentric để đẩy lên sàn hoặc kéo trạng thái kiểm duyệt/ngừng bán của sản phẩm từ sàn về.
   - **Thiếu `@EventListener` trên thay đổi Master Data:** Khi sửa `SanPhamQuanAo` hoặc `GiaBanBienThe`, hệ thống không bắn sự kiện nội bộ để đánh dấu `dirty` trên `TrangThaiDongBoSanPham`, dẫn tới cron `JOB-01`/`JOB-03` hoàn toàn mù trước thay đổi tên/giá/ảnh (gốc rễ TASK 1).
   - **`JOB-01` không gọi `doiSoatTaiChinhKenh`:** Doanh thu thực nhận/phí sàn không được tự đối soát định kỳ cùng nhịp quét đơn/tồn như khi bấm `[Đồng bộ ngay]`.
   - **`JOB-03` Shopify tốn API (`L133`) & `JOB-04` thiếu auto-pause (`L43–85`):** `JOB-03` luôn tải nguyên catalog Shopify trước khi check delta; `JOB-04` chưa xử lý lỗi cấp shop cho Shopify và chưa tự tắt nhịp đẩy khi token chết.
   - **Backoff lỗi 60 phút chưa nhất quán 4 sàn:** `boQuaBackoffLoi` hiện mới triển khai chặt ở TikTok Shop; Shopee, Lazada, Shopify chưa có cùng cơ chế backoff lỗi chuẩn theo [`AGENTS.md`](../AGENTS.md).
2. **Vì sao ban đầu hệ thống không làm Cron đồng bộ ngược/xuôi thông tin & giá từ đầu?**
   - **Nguy cơ vòng lặp Ping-Pong:** Nếu có cả cron tự đẩy thông tin/giá từ FCentric lên sàn lẫn cron tự kéo thông tin/giá từ sàn ghi đè về FCentric, bất kỳ sửa đổi nào (như tên SEO trên sàn hoặc chiến dịch Flash Sale) sẽ bị hai cron ghi đè qua lại vô tận.
   - **Bảo vệ chiến lược giá riêng từng sàn:** Giá trên Shopee/TikTok/Lazada thường cộng thêm chi phí hoa hồng/vận chuyển khác với giá kho/Shopify; auto-overwrite 2 chiều sẽ phá vỡ bảng giá kênh.
   - **Tránh kích hoạt kiểm duyệt lại (`v2` / QC Review) & khóa giá (`Price Lock`):** Đẩy nhầm bản sửa nháp thông tin sản phẩm theo lịch có thể làm bài đang bán chạy trên TikTok/Shopee/Lazada bị rớt sang trạng thái chờ duyệt.
   - **Khác biệt tải API:** API đẩy tồn hàng loạt (`updateStockBatch`) nhẹ và ưu tiên tốc độ chính xác kho để chống bán lố (oversell), còn đẩy thông tin/upload ảnh qua CDN nặng hơn nhiều. Vì vậy kiến trúc ban đầu tách riêng cron cho **Tồn kho + Đơn hàng + Token** là hợp lý ở bước MVP, nhưng hiện tại đang thiếu mảnh ghép **Cron kiểm tra sức khỏe Shop/Trạng thái kiểm duyệt SP (chỉ đọc về)** + **Cờ `dirty` qua `@EventListener` để user đẩy chủ động (hoặc theo rule giá kênh)**.

---

## TASK 7 — Kiểm toán nút & API `[Tải sản phẩm từ sàn]` (`taiSanPhamTuKenh`) (`AUDIT-149`)

> **Kết luận thẳng cho 4 tình huống người dùng hỏi:** Luồng [`POST /{maKenh}/tai-san-pham`](../backend/src/main/java/com/dev/backend/controller/KenhBanHangController.java) → [`taiSanPhamTuKenh(String maKenh)`](../backend/src/main/java/com/dev/backend/services/impl/entities/KenhBanHangDongBoServiceImpl.java#L263) hiện tại **KHÔNG (0/4 sàn)** tự tạo sản phẩm mới (`SanPhamQuanAo`), biến thể mới (`BienTheSanPham`), thuộc tính/màu sắc mới (`MauSac`, `Size`, `ChatLieu`), và **KHÔNG** cập nhật tên/mô tả/ảnh/thuộc tính vào dữ liệu gốc FCentric cho các SKU đã liên kết. Nghiêm trọng hơn, code đang chứa **bug `NOT NULL` crash DB** khi gặp SKU mới trên TikTok/Lazada/Shopee!

### 7.1. Ma trận kiểm toán chi tiết theo 4 sàn

| Tiêu chí kiểm tra | Shopify (`L262–401`) | TikTok Shop (`L573–704`) | Lazada (`L706–903`) | Shopee (`L11442–11621`) |
| :--- | :--- | :--- | :--- | :--- |
| **Tạo mới `SanPhamQuanAo` / `BienTheSanPham` nếu SP chỉ có trên sàn?** | **Không.** Bỏ qua nếu không tìm thấy `BienTheSanPham` khớp SKU. | **Không** — và **CRASH / LỖI!** Vẫn tạo `TrangThaiDongBoSanPham` với `bienTheSanPham = null` rồi gọi `save(tt)` (`L641–666`). | **Không** — và **CRASH bị nuốt lỗi!** Gọi `save()` với `bt == null` (`L812–833`), khối `catch` (`L846`) nuốt mất exception. | **Không** — và **CRASH / LỖI!** Nhánh lưu `bienTheSanPham == null` (`L11536–11593`). |
| **Tạo mới `MauSac` / `Size` / `ChatLieu` nếu có thuộc tính mới?** | **Không.** | **Không.** | **Không.** | **Không.** |
| **Cập nhật thông tin/giá/ảnh vào FCentric khi sửa trên sàn (SKU đã liên kết)?** | Chỉ cập nhật giá tham chiếu kênh `giaBanSan` (`L348`), **không** sửa tên/mô tả/ảnh/giá gốc FCentric. | **Không** sửa master data FCentric. | **Không** sửa master data FCentric. | **Không** sửa master data FCentric. |
| **Xử lý liên kết đang `"ngung_dong_bo"`** | **An toàn:** Kiểm tra `!TRANG_THAI_NGUNG.equals(record.getTrangThaiDongBo())` (`L350`) trước khi đổi trạng thái. | **Lỗi ghi đè:** Gán vô điều kiện `tt.setTrangThaiDongBo("thanh_cong")` (`L655`). | **Lỗi ghi đè:** Ghi đè trạng thái liên kết đang ngừng. | **Lỗi ghi đè:** Ghi đè trạng thái liên kết đang ngừng. |
| **Phân trang & Đầy đủ dữ liệu (`taiDuHet`)** | Không trả cờ `taiDuHet`; SP không còn trên sàn bị reset `maSanPhamKenh = null`, `"chua_dong_bo"` (`L383–385`). | Bỏ qua `DELETED` (`L607`); không đọc `audit_failed_reasons`. | Giới hạn cứng `offset < 500` (`L742`); đặt `taiDuHet = !hasMore` (`L882–889`). Khi `soSku == 0` thì **tạo liên kết giả** theo `bt.getMaSku().trim()` (`L845–878`). | **Thiếu phân trang nghiêm trọng:** `client.getItemList(0, 100, "NORMAL")` (`L11468`) chỉ lấy 100 SP đầu trạng thái `NORMAL` và gọi `getItemBaseInfo(itemIds)` (`L11484`). SP từ vị trí 101+ hoặc đang `UNLIST`/`BANNED` bị xem là xóa và bị `xuLySanPhamBiXoaHoacBatThuongShopee` (`L11644–11672`) gỡ sạch liên kết! |

### 7.2. Nguyên nhân kỹ thuật khiến phát sinh crash & hỏng dữ liệu

1. **Xung đột ràng buộc `NOT NULL` trên `TrangThaiDongBoSanPham.bienTheSanPham` ([`TrangThaiDongBoSanPham.java`](../backend/src/main/java/com/dev/backend/entities/TrangThaiDongBoSanPham.java#L24-L28)):**
   - Cột `bien_the_san_pham_id` được gắn `@NotNull` và `nullable = false` ở tầng JPA/DB, nghĩa là bảng trạng thái đồng bộ chỉ được phép lưu cho biến thể **đã có sẵn** trong FCentric.
   - Khi khách tạo sản phẩm/biến thể mới trực tiếp trên TikTok Shop, Lazada hoặc Shopee rồi bấm `[Tải sản phẩm từ sàn]`, nhánh xử lý `SKU chưa có trong hệ thống` vẫn cố tạo thực thể `TrangThaiDongBoSanPham` với `bienTheSanPham = null` và lưu vào DB → nổ exception ràng buộc dữ liệu (trên Lazada bị `catch` ở `L846` che mất).
2. **`@Transactional(rollbackFor = Exception.class)` (`L263`) ôm tối đa 50 trang HTTP I/O:**
   - Khóa transaction DB xuyên suốt toàn bộ quá trình gọi API phân trang trên cả 4 sàn, rất dễ gây nghẽn connection pool hoặc rollback toàn bộ lô nếu một bản ghi cuối gặp lỗi `bienTheSanPham == null`.
3. **Shopee `L11468` & Lazada `L845–878` gây mất/sai dữ liệu liên kết:**
   - Shopee chỉ lấy đúng 100 SP `NORMAL` đầu tiên rồi dùng danh sách đó làm tập `aliveItemIds` (`L11610–11611`) để kết luận các SP khác đã bị xóa/bất thường (`L11644–11672`).
   - Lazada khi gặp sản phẩm không bóc được biến thể (`soSku == 0`) lại tự ghép nhầm theo `bt.getMaSku().trim()` (`L845–878`).

### 7.3. Đề xuất thiết kế cho trường hợp khách hàng quen thao tác trên sàn trước rồi kéo về FCentric

- **Không nên tự động tạo thô vào master data ngay khi vừa bấm kéo**, vì dữ liệu từ sàn thường mang chuỗi SEO (ví dụ tên dài >25 ký tự để đáp ứng luật TikTok theo [`AGENTS.md`](../AGENTS.md)), tên màu/size không đồng nhất (`"Xanh dương - Cotton"`, `"size l"` vs `"L"`), và thiếu thông tin bắt buộc nội bộ (giá vốn, kho mặc định, chất liệu, quy tắc SKU).
- **Thiết kế khuyến nghị — Luồng Staging / Preview 2 bước:**
  1. **Bước 1 — Tải & Đối chiếu an toàn (ngoài `@Transactional` mạng):**
     - Sửa triệt để phân trang trên Shopee (lặp qua mọi `offset`, quét đủ `NORMAL`/`UNLIST`/`BANNED`) và Lazada; bỏ toàn bộ nhánh lưu `TrangThaiDongBoSanPham` khi `bienTheSanPham == null`; bỏ fallback `soSku == 0` của Lazada; không ghi đè trạng thái `"ngung_dong_bo"`.
     - Kết quả tải về phân nhóm rõ cho người dùng trong một **Modal/Drawer Đối chiếu dữ liệu từ sàn**:
       - **Nhóm 1 — Đã liên kết / Khớp SKU FCentric:** Cho phép cập nhật `giaBanSan`, hiển thị so sánh nếu **tên / giá / ảnh trên sàn khác FCentric** để user tự tick chọn *"Cập nhật lại thông tin về FCentric"* cho từng dòng (an toàn, không ghi đè ngầm).
       - **Nhóm 2 — Sản phẩm/Biến thể mới trên sàn (chưa có trên FCentric):** Lưu tạm danh sách JSON vào cấu trúc preview (không chèn lỗi vào `trang_thai_dong_bo_san_pham`), hiển thị nút **[Nhập thành sản phẩm FCentric]**.
       - **Nhóm 3 — Bị ẩn / Khóa / Xóa trên sàn:** Ghi nhận rõ trạng thái & lý do vào `chiTietLoi`, giữ `choPhepDongBo = false` để hiển thị dưới SKU.
  2. **Bước 2 — Nhập sản phẩm mới & tự chuẩn hóa thuộc tính (`MauSac`, `Size`, `ChatLieu`):**
     - Trong màn xem trước nhập hàng từ sàn, backend gợi ý khớp tự động theo tên chuẩn hóa (trim, bỏ dấu/case-insensitive) vào các `MauSac`, `Size`, `ChatLieu` đang có.
     - Nếu thuộc tính/màu mới chưa tồn tại trong danh mục FCentric, hiển thị nhãn **"Sẽ tạo mới màu / size"** (cho phép người dùng chỉnh tên chuẩn hoặc gộp vào màu/size sẵn có nếu chỉ khác cách viết như `"Xanh da trời"` vs `"Xanh dương"`).
     - Khi người dùng xác nhận **[Tạo & Liên kết ngay]**, backend chạy transaction ngắn gọn tạo theo đúng thứ tự: `MauSac` / `Size` / `ChatLieu` mới (nếu thiếu) → `SanPhamQuanAo` → `BienTheSanPham` (sinh SKU chuẩn nếu sàn không có SKU) → `TrangThaiDongBoSanPham` (liên kết sẵn `thanh_cong` với mã sản phẩm/SKU sàn).

---

## [Final Plan — Chờ review sau khi hoàn tất cả 7 Task]
*(Toàn bộ 7 Task phân tích & kiểm toán [`AUDIT-143`..`AUDIT-149`] đã hoàn tất. Đang chờ người dùng rà soát toàn bộ nội dung trong tệp này trước khi chốt các phương án thiết kế cho TASK 3, TASK 4, TASK 5, TASK 7 và lập kế hoạch sửa code theo từng bước Atomic Commits.)*
