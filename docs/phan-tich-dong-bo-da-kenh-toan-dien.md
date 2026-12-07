# Phân tích chuyên sâu & Kiểm toán toàn diện hệ thống đồng bộ sản phẩm đa kênh (FCentric Omnichannel)

> [!NOTE]
> **Phạm vi tài liệu:** Báo cáo phân tích kỹ thuật, nghiệp vụ, UX, lịch sử phát triển và chính sách nền tảng cho **7 nhóm vấn đề đồng bộ đa kênh** trên cả 4 sàn (**Shopify, Shopee, Lazada, TikTok Shop**). Tài liệu được chia theo đợt (**Batch 1: TASK 1–3**, **Batch 2: TASK 4–7**, **Final Plan: sau khi người dùng duyệt toàn bộ 7 task**) để đảm bảo độ sâu, chính xác và **chưa thay đổi bất kỳ mã nguồn ứng dụng nào**.

---

## 0. Thông tin chung, Nguồn đối chiếu & Bảng tiến độ

| Thuộc tính | Giá trị xác minh |
| :--- | :--- |
| **Ngày phân tích (Batch 1)** | `2026-12-07` |
| **Nhánh & Commit nền** | `PhanAnh` @ `9ea1a621` *(nhánh `origin/Dev` tại thời điểm `git fetch` có 24 commit mới hơn tới `3a38469a`, hoàn toàn thuộc module báo cáo/kế toán/người dùng/deploy, **không chạm** các tệp omnichannel được phân tích)* |
| **Quy chuẩn & Skill áp dụng** | [`AGENTS.md`](../AGENTS.md), [`.agents/rules/coding-standards.md`](../.agents/rules/coding-standards.md), [`.agents/rules/omnichannel-standards.md`](../.agents/rules/omnichannel-standards.md), `java-pro`, `api-design-principles`, `systematic-debugging`, `hunt-springboot` |
| **Tệp Backend đã đối chiếu** | [`KenhBanHangController.java`](../backend/src/main/java/com/dev/backend/controller/KenhBanHangController.java), [`DongBoNgayService.java`](../backend/src/main/java/com/dev/backend/services/impl/entities/DongBoNgayService.java), [`KenhBanHangDongBoServiceImpl.java`](../backend/src/main/java/com/dev/backend/services/impl/entities/KenhBanHangDongBoServiceImpl.java), [`SanPhamQuanAoController.java`](../backend/src/main/java/com/dev/backend/controller/SanPhamQuanAoController.java), [`SanPhamQuanAoService.java`](../backend/src/main/java/com/dev/backend/services/impl/entities/SanPhamQuanAoService.java), [`GiaBanBienTheService.java`](../backend/src/main/java/com/dev/backend/services/impl/entities/GiaBanBienTheService.java), [`TrangThaiDongBoSanPham.java`](../backend/src/main/java/com/dev/backend/entities/TrangThaiDongBoSanPham.java), [`TonKhoTongHopRepository.java`](../backend/src/main/java/com/dev/backend/repository/TonKhoTongHopRepository.java), [`ShopifyWebhookService.java`](../backend/src/main/java/com/dev/backend/services/shopify/ShopifyWebhookService.java), [`ShopeeClient.java`](../backend/src/main/java/com/dev/backend/services/shopee/ShopeeClient.java), [`LazadaClient.java`](../backend/src/main/java/com/dev/backend/services/lazada/LazadaClient.java), [`TikTokShopClient.java`](../backend/src/main/java/com/dev/backend/services/tiktok/TikTokShopClient.java), [`InventoryChannelSyncJob.java`](../backend/src/main/java/com/dev/backend/workers/InventoryChannelSyncJob.java), [`OmnichannelOrderSyncJob.java`](../backend/src/main/java/com/dev/backend/workers/OmnichannelOrderSyncJob.java) |
| **Tệp Frontend đã đối chiếu** | [`ChannelMappingsPage.jsx`](../frontend/src/pages/channels/ChannelMappingsPage.jsx), [`ThaoTacDongBo.jsx`](../frontend/src/components/channel/ThaoTacDongBo.jsx), [`NutDongBoNgay.jsx`](../frontend/src/components/channel/NutDongBoNgay.jsx), [`useDongBoNgay.js`](../frontend/src/components/channel/useDongBoNgay.js), [`tienDoDongBo.js`](../frontend/src/components/channel/tienDoDongBo.js), [`nhomLienKet.js`](../frontend/src/components/channel/nhomLienKet.js), [`ketQuaThaoTac.js`](../frontend/src/components/channel/ketQuaThaoTac.js), [`SyncLogDetailSheet.jsx`](../frontend/src/components/channel/SyncLogDetailSheet.jsx), [`kenhBanHangService.js`](../frontend/src/services/kenhBanHangService.js) |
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
| **TASK 4** | Xử lý sự cố cấp Shop (khóa/mất kết nối/ban/hết hạn) & cấp Sản phẩm (ngừng KD/đóng băng/từ chối/xóa) trên 4 sàn | Chờ lượt tiếp theo (Batch 2) | `AUDIT-146` *(dự kiến)* |
| **TASK 5** | Thiết kế nút đồng bộ tổng cạnh `+` ở Sidebar & 4 nút đồng bộ nhanh cho từng sàn | Chờ lượt tiếp theo (Batch 2) | `AUDIT-147` *(dự kiến)* |
| **TASK 6** | Kiểm toán toàn bộ Cron Job đẩy tồn / lấy đơn / làm mới token / trạng thái sản phẩm trên 4 sàn | Chờ lượt tiếp theo (Batch 2) | `AUDIT-148` *(dự kiến)* |
| **TASK 7** | Kiểm toán nút & API `[Tải sản phẩm từ sàn]` (tạo mới SP/biến thể/thuộc tính/màu sắc & cập nhật SKU đã liên kết) | Chờ lượt tiếp theo (Batch 2) | `AUDIT-149` *(dự kiến)* |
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

## [Batch 2 — Chờ thực hiện ở lượt tiếp theo]

### TASK 4 — Xử lý sự cố cấp Shop & cấp Sản phẩm trên 4 sàn
*(Đang chờ phân tích chi tiết: kiểm tra cơ chế phát hiện & lưu trạng thái khi shop bị khóa / banned / mất kết nối API / hết hạn token, hiển thị cảnh báo dưới SKU, tự ngừng đồng bộ cả shop; và xử lý khi 1 sản phẩm bị sàn ngừng bán / đóng băng / kiểm duyệt / từ chối).*

### TASK 5 — Nút đồng bộ tổng cạnh `+` trên Sidebar & 4 nút đồng bộ nhanh cho 4 sàn
*(Đang chờ phân tích chi tiết: kiểm tra `sidebar.config.js`, Sidebar component, API `POST /api/v1/kenh-ban-hang/dong-bo-tat-ca`, RBAC, trạng thái tiến độ/spinning, lock chống spam quota cho từng sàn & tổng 4 sàn).*

### TASK 6 — Kiểm toán toàn bộ Cron Job trên 4 sàn
*(Đang chờ phân tích chi tiết: `InventoryChannelSyncJob`, `OmnichannelOrderSyncJob`, `OmnichannelTokenRefreshJob`, `SchedulingJob`, `DssSyncJob`; những gì đã làm được, những gì còn thiếu ở đồng bộ 2 chiều sản phẩm/trạng thái/giá/backoff và nguyên nhân thiết kế).*

### TASK 7 — Kiểm toán nút & API `[Tải sản phẩm từ sàn]` trên 4 sàn
*(Đang chờ phân tích chi tiết: `POST /{maKenh}/tai-san-pham` — trường hợp tạo mới sản phẩm trên sàn rồi kéo về hệ thống có tự tạo `SanPhamQuanAo`, biến thể, `MauSac`, `Size`, `ChatLieu` không; và có cập nhật thông tin/giá cho SKU đã liên kết khi sửa từ sàn về hay không).*

---

## [Final Plan — Chờ review sau khi hoàn tất cả 7 Task]
*(Sẽ được lập thành lộ trình triển khai nguyên tử chi tiết sau khi người dùng rà soát toàn bộ nội dung Batch 1 & Batch 2.)*
