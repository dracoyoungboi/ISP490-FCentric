import { test } from "node:test";
import assert from "node:assert/strict";
import { duongDanChungTu } from "./tinhKeToan.js";

test("duongDanChungTu: đơn bán và đơn hoàn trả mở chi tiết đơn bán", () => {
  assert.equal(duongDanChungTu("ban_hang", 163), "/sales-orders/163");
  assert.equal(duongDanChungTu("tra_lai_don", 221), "/sales-orders/221");
});

test("duongDanChungTu: chứng từ theo phiếu xuất kho mở chi tiết phiếu xuất", () => {
  assert.equal(duongDanChungTu("chuyen_kho_xuat", 215), "/goods-issues/215");
  assert.equal(duongDanChungTu("xuat_khac_pxk", 208), "/goods-issues/208");
  assert.equal(duongDanChungTu("nhap_khac_pxk", 230), "/goods-issues/230");
});

test("duongDanChungTu: chứng từ theo phiếu nhập kho mở chi tiết phiếu nhập", () => {
  assert.equal(duongDanChungTu("mua_hang", 108), "/goods-receipts/108");
  assert.equal(duongDanChungTu("chuyen_kho_nhan", 107), "/goods-receipts/107");
  assert.equal(duongDanChungTu("nhap_khac_pnk", 134), "/goods-receipts/134");
  assert.equal(duongDanChungTu("xuat_khac_pnk", 134), "/goods-receipts/134");
});

test("duongDanChungTu: kiểm kê kiểu cũ mở đợt kiểm kê", () => {
  assert.equal(duongDanChungTu("nhap_khac_kk", 32), "/stock-take/32");
  assert.equal(duongDanChungTu("xuat_khac_kk", 32), "/stock-take/32");
});

test("duongDanChungTu: loại chưa có màn mở theo id thì không có đường dẫn", () => {
  assert.equal(duongDanChungTu("xuat_khac_dck", 1), null);
  assert.equal(duongDanChungTu("nhap_khac_dck", 1), null);
  assert.equal(duongDanChungTu("tra_lai_quay", 5), null);
  assert.equal(duongDanChungTu("ton_dau_ky", 0), null);
  assert.equal(duongDanChungTu("loai_moi", 9), null);
});

test("duongDanChungTu: thiếu id hoặc id 0 thì không có đường dẫn", () => {
  assert.equal(duongDanChungTu("ban_hang", null), null);
  assert.equal(duongDanChungTu("chuyen_kho_xuat", undefined), null);
  assert.equal(duongDanChungTu("mua_hang", 0), null);
});

test("duongDanChungTu: biến động kho chưa có chứng từ theo bảng nguồn", () => {
  assert.equal(duongDanChungTu("bien_dong_kho", 7, "phieu_xuat_kho"), "/goods-issues/7");
  assert.equal(duongDanChungTu("bien_dong_kho", 8, "phieu_nhap_kho"), "/goods-receipts/8");
  assert.equal(duongDanChungTu("bien_dong_kho", 32, "kiem_ke"), "/stock-take/32");
  assert.equal(duongDanChungTu("bien_dong_kho", 3, "phieu_dieu_chinh_kho"), null);
});
