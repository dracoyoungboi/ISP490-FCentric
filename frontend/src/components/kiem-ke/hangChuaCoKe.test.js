import test from "node:test";
import assert from "node:assert/strict";
import {
  KHOA_HOAN_KE,
  KHONG_RO_NGUON,
  cauHoanKe,
  duongDanHoanKe,
  khoaNhom,
  lenhHoanKe,
  locHangChuaCoKe,
  nhomTheoNguon,
  soXepDuoc,
  tongChoHoanKe,
} from "./hangChuaCoKe.js";

const lenhDon = { lenhId: 7, soLuong: 2, lyDo: "DON_HUY", soChungTu: "SHP-1", chungTuId: 285, maPhieuNhat: "PL-1" };
const lenhChuyen = { lenhId: 8, soLuong: 1, lyDo: "CHUYEN_KHO_HUY", soChungTu: "PCK-9", chungTuId: 12, maPhieuNhat: "PL-2" };
const nguonNhap = (id) => ({ phieuNhapId: id, soPhieuNhap: `PN-${id}`, loai: "CHUYEN_KHO", phieuChuyenId: 40 + id });

test("khoaNhom: lô có hàng chờ hoàn kệ vào nhóm Chờ hoàn kệ, còn lại theo phiếu nhập / không rõ", () => {
  assert.equal(khoaNhom({ choHoanKe: 2, nguon: nguonNhap(1) }), KHOA_HOAN_KE);
  assert.equal(khoaNhom({ choHoanKe: 0, nguon: nguonNhap(1) }), "1");
  assert.equal(khoaNhom({ nguon: null }), KHONG_RO_NGUON);
});

test("nhomTheoNguon: nhóm Chờ hoàn kệ luôn ở đầu (nguon null, hoanKe true), không rõ chứng từ ở cuối", () => {
  const ds = [
    { loHangId: 1, nguon: null, chuaCoKe: 1 },
    { loHangId: 2, nguon: nguonNhap(5), chuaCoKe: 3 },
    { loHangId: 3, nguon: nguonNhap(5), chuaCoKe: 4, choHoanKe: 2, hoanKe: [lenhDon] },
  ];
  const nhom = nhomTheoNguon(ds);
  assert.deepEqual(nhom.map((n) => n.khoa), [KHOA_HOAN_KE, "5", KHONG_RO_NGUON]);
  assert.equal(nhom[0].hoanKe, true);
  assert.equal(nhom[0].nguon, null);
  assert.deepEqual(nhom[0].ds.map((h) => h.loHangId), [3]);
  assert.equal(nhom[1].hoanKe, false);
});

test("lenhHoanKe: lệnh mới nhất và số lệnh còn lại; lô không chờ hoàn kệ thì null", () => {
  assert.deepEqual(lenhHoanKe({ choHoanKe: 3, hoanKe: [lenhDon, lenhChuyen] }), { lenh: lenhDon, them: 1 });
  assert.equal(lenhHoanKe({ choHoanKe: 0, hoanKe: [lenhDon] }), null);
  assert.equal(lenhHoanKe({ choHoanKe: 2 }), null);
});

test("cauHoanKe / duongDanHoanKe: đơn bán mở /sales-orders, phiếu chuyển mở /transfer-tickets", () => {
  assert.match(cauHoanKe(lenhDon), /SHP-1/);
  assert.match(cauHoanKe(lenhChuyen), /PCK-9/);
  assert.equal(duongDanHoanKe(lenhDon), "/sales-orders/285");
  assert.equal(duongDanHoanKe(lenhChuyen), "/transfer-tickets/12");
  assert.equal(duongDanHoanKe({ ...lenhDon, chungTuId: null }), null);
  assert.equal(cauHoanKe(null), "");
});

test("tongChoHoanKe: số lô và sản phẩm chờ hoàn kệ", () => {
  assert.deepEqual(tongChoHoanKe([{ choHoanKe: 2 }, { choHoanKe: 0 }, { choHoanKe: 3 }, {}]), { soLo: 2, soLuong: 5 });
  assert.deepEqual(tongChoHoanKe(null), { soLo: 0, soLuong: 0 });
});

test("locHangChuaCoKe theo chứng từ: chỉ phần của phiếu nhập, dòng thu về không còn hàng chờ hoàn kệ", () => {
  // Lô 5 chưa có kệ: 2 chờ hoàn kệ (không chia cho phiếu nào) + 3 của phiếu nhập 5 (phiếu chuyển 45)
  const h = {
    loHangId: 9,
    maLo: "L9",
    chuaCoKe: 5,
    dangGiuNhat: 0,
    choHoanKe: 2,
    hoanKe: [lenhDon],
    nguon: nguonNhap(5),
    phanTheoChungTu: [{ phieuNhapId: 5, phieuChuyenId: 45, soLuong: 3, chungTu: nguonNhap(5) }],
  };
  const [dong] = locHangChuaCoKe([h], { phieuChuyen: 45 });
  assert.equal(dong.chuaCoKe, 3);
  assert.equal(dong.choHoanKe, 0);
  assert.deepEqual(dong.hoanKe, []);
  assert.equal(soXepDuoc(dong), 3);
  assert.equal(khoaNhom(dong), "5", "không vào nhóm Chờ hoàn kệ");
  // Không lọc: giữ nguyên, cả lô xếp được (gồm hàng chờ hoàn kệ)
  const [ca] = locHangChuaCoKe([h]);
  assert.equal(soXepDuoc(ca), 5);
  assert.equal(khoaNhom(ca), KHOA_HOAN_KE);
});

test("hàng khách trả đang giữ: câu và liên kết theo phiếu nhập", () => {
  const lenhTra = { lenhId: 9, soLuong: 1, lyDo: "KHACH_TRA", soChungTu: "PN-RET-202611281", chungTuId: 249, maPhieuNhat: null };
  assert.equal(cauHoanKe(lenhTra), "Khách trả PN-RET-202611281");
  assert.equal(cauHoanKe({ ...lenhTra, soChungTu: null }), "Hàng khách trả");
  assert.equal(duongDanHoanKe(lenhTra), "/goods-receipts/249");
});

test("locHangChuaCoKe theo phiếu khách trả: giữ phần chờ hoàn kệ của chính phiếu, bỏ lệnh của chứng từ khác", () => {
  const lenhTra = { lenhId: 9, soLuong: 1, lyDo: "KHACH_TRA", soChungTu: "PN-RET-249", chungTuId: 249 };
  const nguonTra = { phieuNhapId: 249, soPhieuNhap: "PN-RET-249", loai: "KHACH_TRA", phieuChuyenId: null };
  // Lô 4 chưa có kệ: 1 khách trả của phiếu 249 (đang giữ), 2 đơn hủy, 1 hàng thường của phiếu nhập 5
  const h = {
    loHangId: 9,
    maLo: "L9",
    chuaCoKe: 4,
    dangGiuNhat: 0,
    choHoanKe: 3,
    hoanKe: [lenhTra, lenhDon],
    nguon: nguonTra,
    phanTheoChungTu: [
      { phieuNhapId: 5, phieuChuyenId: 45, soLuong: 1, chungTu: nguonNhap(5) },
      { phieuNhapId: 249, phieuChuyenId: null, soLuong: 1, chungTu: nguonTra },
    ],
  };
  const [dong] = locHangChuaCoKe([h], { phieuNhap: 249 });
  assert.equal(dong.chuaCoKe, 1);
  assert.equal(dong.choHoanKe, 1);
  assert.deepEqual(dong.hoanKe, [lenhTra]);
  assert.equal(khoaNhom(dong), KHOA_HOAN_KE, "vẫn là hàng chờ hoàn kệ: xếp thì đóng lệnh, nhả phần giữ");
  // Lọc theo phiếu nhập 5: phần hàng thường, không còn hàng chờ hoàn kệ
  const [thuong] = locHangChuaCoKe([h], { phieuNhap: 5 });
  assert.equal(thuong.chuaCoKe, 1);
  assert.equal(thuong.choHoanKe, 0);
  assert.deepEqual(thuong.hoanKe, []);
});

test("locHangChuaCoKe: phần phiếu nhặt giữ chỉ trừ vào hàng thường, không vào hàng khách trả đang giữ", () => {
  const lenhTra = { lenhId: 9, soLuong: 3, lyDo: "KHACH_TRA", soChungTu: "PN-RET-7", chungTuId: 7 };
  const nguonTra = { phieuNhapId: 7, soPhieuNhap: "PN-RET-7", loai: "KHACH_TRA", phieuChuyenId: null };
  // Lô 13 chưa có kệ: 10 của phiếu nhập 5 (hàng thường) + 3 khách trả đang giữ của phiếu 7; phiếu nhặt giữ 4 hàng thường
  const h = {
    loHangId: 9,
    maLo: "L9",
    chuaCoKe: 13,
    dangGiuNhat: 4,
    choHoanKe: 3,
    hoanKe: [lenhTra],
    nguon: nguonTra,
    phanTheoChungTu: [
      { phieuNhapId: 5, phieuChuyenId: null, soLuong: 10, chungTu: nguonNhap(5) },
      { phieuNhapId: 7, phieuChuyenId: null, soLuong: 3, chungTu: nguonTra },
    ],
  };
  const [thuong] = locHangChuaCoKe([h], { phieuNhap: 5 });
  assert.equal(thuong.dangGiuNhat, 4);
  assert.equal(soXepDuoc(thuong), 6, "10 hàng thường − 4 phiếu nhặt giữ; không tính 3 hàng đang giữ");
  const [tra] = locHangChuaCoKe([h], { phieuNhap: 7 });
  assert.equal(tra.dangGiuNhat, 0);
  assert.equal(soXepDuoc(tra), 3);
});

test("locHangChuaCoKe theo phiếu khách trả: lô còn lệnh đơn hủy thì dòng chỉ nêu lệnh của phiếu, kể cả khi phần phiếu phủ cả lô", () => {
  const lenhTra = { lenhId: 9, soLuong: 2, lyDo: "KHACH_TRA", soChungTu: "PN-RET-7", chungTuId: 7 };
  const nguonTra = { phieuNhapId: 7, soPhieuNhap: "PN-RET-7", loai: "KHACH_TRA", phieuChuyenId: null };
  const h = {
    loHangId: 9,
    maLo: "L9",
    chuaCoKe: 2,
    dangGiuNhat: 0,
    choHoanKe: 2,
    hoanKe: [lenhDon, lenhTra],
    nguon: nguonTra,
    phanTheoChungTu: [{ phieuNhapId: 7, phieuChuyenId: null, soLuong: 2, chungTu: nguonTra }],
  };
  const [dong] = locHangChuaCoKe([h], { phieuNhap: 7 });
  assert.deepEqual(dong.hoanKe, [lenhTra]);
  assert.equal(cauHoanKe(lenhHoanKe(dong).lenh), "Khách trả PN-RET-7");
  assert.equal(lenhHoanKe(dong).them, 0, "không nêu \"và 1 chứng từ khác\" trong màn lọc theo phiếu");
});
