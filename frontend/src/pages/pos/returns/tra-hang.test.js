// Chạy: node --test src/pages/pos/returns/tra-hang.test.js
import { test } from "node:test";
import assert from "node:assert/strict";
import { QC_DAT, QC_LOI, loiTheoDong } from "./tra-hang.js";

const dong = (chiTietId, dangKiemKe = false) => ({ chiTietId, soLuongConTra: 2, dangKiemKe });
const chonDat = (chiTietId, viTriKhoId = 10) => ({
  chiTietId, chon: true, soLuong: 1, tinhTrang: QC_DAT, viTriKhoId, lyDo: "doi_y", nhomLoi: "", ghiChu: "",
});
const chonLoi = (chiTietId) => ({
  chiTietId, chon: true, soLuong: 1, tinhTrang: QC_LOI, viTriKhoId: null, lyDo: "", nhomLoi: "rach_vai", ghiChu: "",
});
const ke = [{ id: 10, ma: "A-01", conCho: null, dangKiemKe: false }, { id: 11, ma: "A-02", conCho: null, dangKiemKe: true }];

test("không có đợt kiểm kê: món Đạt đủ ô thì không lỗi", () => {
  assert.deepEqual(loiTheoDong([dong(1)], [chonDat(1)], true, ke, false), {});
});

test("kiểm toàn kho: món Đạt bị chặn, không báo thêm lỗi kệ", () => {
  const loi = loiTheoDong([dong(1)], [chonDat(1, null)], true, ke, true);
  assert.deepEqual(loi, { 1: { kiemKe: "dat" } });
});

test("kiểm toàn kho: món Lỗi vẫn trả được", () => {
  assert.deepEqual(loiTheoDong([dong(1)], [chonLoi(1)], true, ke, true), {});
});

test("kiểm một phần: chỉ mã thuộc danh mục đang kiểm bị chặn", () => {
  const loi = loiTheoDong([dong(1, true), dong(2)], [chonDat(1), chonDat(2)], true, ke, false);
  assert.deepEqual(loi, { 1: { kiemKe: "dat" } });
});

test("kệ đang kiểm kê: báo chọn kệ khác", () => {
  const loi = loiTheoDong([dong(1)], [chonDat(1, 11)], true, ke, false);
  assert.deepEqual(loi, { 1: { ke: "dang-kiem" } });
});

test("món chưa chọn thì không xét kiểm kê", () => {
  assert.deepEqual(loiTheoDong([dong(1, true)], [{ ...chonDat(1), chon: false }], true, ke, true), {});
});
