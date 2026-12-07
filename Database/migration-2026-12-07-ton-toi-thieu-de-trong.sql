-- =====================================================================
-- Migration 07/12/2026 — Mức tồn tối thiểu của sản phẩm: 0 cũ thành để trống (dùng ngưỡng mặc định ở Cấu hình)
-- MẶC ĐỊNH CHỈ XEM TRƯỚC: tệp chỉ báo hiện trạng. Đổi @chay_that = 1 để chạy thật.
--
-- Căn cứ: từ bản này tồn tối thiểu có ba nghĩa — nhập số N (báo Sắp hết hàng khi còn bán được ≤ N), nhập 0 (không báo
-- sắp hết), để trống (dùng ngưỡng mặc định DEFAULT_MIN_STOCK_ALERT ở Cấu hình). Trước đây form sản phẩm tự điền 0 khi
-- không ai nhập và máy chủ coi 0 như để trống, nên các số 0 đang lưu là "chưa đặt" chứ không phải ai chủ động tắt
-- cảnh báo. Không đổi thì các sản phẩm đó sẽ không bao giờ báo Sắp hết hàng nữa.
--
-- Làm:
--   a. san_pham_quan_ao.muc_ton_toi_thieu = 0 → NULL.
--   b. Giá trị mặc định của cột đổi từ 0 sang NULL (dòng thêm thẳng bằng SQL không ghi cột này cũng là "để trống").
-- Không làm gì khác. Chạy lại bao nhiêu lần cũng được.
--
-- Thứ tự triển khai: chạy tệp này (thật) cùng lúc lên backend + frontend mới. Sau đó xem lại ô "Ngưỡng cảnh báo mặc định"
-- ở Cấu hình (giá trị khởi tạo là 100 cái — với mỗi size ở mỗi kho là cao, gần như mọi mã sẽ thành Sắp hết hàng).
-- Sao lưu trước khi chạy thật: mysqldump fashion_system san_pham_quan_ao > bk_san_pham_20261207.sql
-- =====================================================================

SET NAMES utf8mb4;           -- mysql CLI mặc định latin1 thì chữ tiếng Việt bị lỗi mã
USE fashion_system;          -- đổi nếu CSDL của bạn tên khác

SET @chay_that = 0;          -- 0 = CHỈ XEM TRƯỚC, không đổi gì · 1 = CHẠY THẬT

-- Tệp bị đổi mã chữ thì chữ "ư" không còn là 2 byte C6 B0: dừng, không đổi gì
SET @ma_ok = IF(HEX('ư') = 'C6B0', 1, 0);
SET @lam = IF(@chay_that = 1 AND @ma_ok = 1, 1, 0);

-- MySQL Workbench bật sẵn "safe update" (lỗi 1175 ở câu UPDATE): tắt trong phiên này, cuối tệp trả lại như cũ
SET @safe_cu = @@SESSION.sql_safe_updates;
SET SESSION sql_safe_updates = 0;

-- ---------------------------------------------------------------------
-- Hiện trạng
-- ---------------------------------------------------------------------
SET @so_bang_0 = (SELECT COUNT(*) FROM san_pham_quan_ao WHERE muc_ton_toi_thieu = 0);
SET @so_trong = (SELECT COUNT(*) FROM san_pham_quan_ao WHERE muc_ton_toi_thieu IS NULL);
SET @so_da_dat = (SELECT COUNT(*) FROM san_pham_quan_ao WHERE muc_ton_toi_thieu > 0);
SET @mac_dinh_cot = (SELECT COLUMN_DEFAULT FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'san_pham_quan_ao' AND COLUMN_NAME = 'muc_ton_toi_thieu');
SET @nguong_mac_dinh = (SELECT gia_tri FROM cau_hinh_he_thong WHERE ma_cau_hinh = 'DEFAULT_MIN_STOCK_ALERT');

SELECT IF(@ma_ok = 1, 'Mã chữ đúng', 'TỆP BỊ ĐỔI MÃ CHỮ — dừng, không đổi gì') AS kiem_ma_chu,
       IF(@lam = 1, 'CHẠY THẬT', 'CHỈ XEM TRƯỚC') AS che_do,
       @so_bang_0 AS sp_dang_la_0_se_thanh_trong,
       @so_trong AS sp_dang_de_trong,
       @so_da_dat AS sp_da_dat_so,
       @mac_dinh_cot AS mac_dinh_cot_hien_tai,
       @nguong_mac_dinh AS nguong_mac_dinh_cau_hinh;

-- ---------------------------------------------------------------------
-- a. 0 → NULL
-- ---------------------------------------------------------------------
UPDATE san_pham_quan_ao SET muc_ton_toi_thieu = NULL WHERE @lam = 1 AND id > 0 AND muc_ton_toi_thieu = 0;
SELECT ROW_COUNT() AS so_dong_da_doi;

-- ---------------------------------------------------------------------
-- b. Mặc định của cột: NULL
-- ---------------------------------------------------------------------
SET @sql = IF(@lam = 1,
  'ALTER TABLE san_pham_quan_ao ALTER COLUMN muc_ton_toi_thieu SET DEFAULT NULL',
  'SELECT ''Xem trước: chưa đổi mặc định của cột'' AS ghi_chu');
PREPARE lenh FROM @sql;
EXECUTE lenh;
DEALLOCATE PREPARE lenh;

-- ---------------------------------------------------------------------
-- Kết quả
-- ---------------------------------------------------------------------
SELECT (SELECT COUNT(*) FROM san_pham_quan_ao WHERE muc_ton_toi_thieu = 0) AS con_la_0,
       (SELECT COUNT(*) FROM san_pham_quan_ao WHERE muc_ton_toi_thieu IS NULL) AS de_trong,
       (SELECT COLUMN_DEFAULT FROM information_schema.COLUMNS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'san_pham_quan_ao'
           AND COLUMN_NAME = 'muc_ton_toi_thieu') AS mac_dinh_cot;

SET SESSION sql_safe_updates = @safe_cu;
