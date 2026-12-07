import { test } from "node:test";
import assert from "node:assert/strict";
import { daKetNoi, sucKhoeKenh, trangThaiKetNoi } from "./ketNoiKenh.js";

test("daKetNoi giữ kênh đang lỗi hoặc tạm dừng trong điều hướng", () => {
  assert.equal(daKetNoi({ trangThaiKetNoi: "dang_hoat_dong", trangThai: 1 }), true);
  assert.equal(daKetNoi({ trangThaiKetNoi: "het_han", trangThai: 1 }), true);
  assert.equal(daKetNoi({ trangThaiKetNoi: "loi", trangThai: 1, trangThaiSucKhoe: "bi_khoa" }), true);
  assert.equal(daKetNoi({ trangThaiKetNoi: "tam_dung", trangThai: 0 }), true);
  assert.equal(daKetNoi({ trangThaiKetNoi: "chua_ket_noi" }), false);
});

test("trangThaiKetNoi ưu tiên trạng thái lỗi khi máy chủ báo lỗi sức khỏe", () => {
  const dto = {
    maKenh: "SHOPIFY",
    trangThaiKetNoi: "loi",
    trangThaiSucKhoe: "bi_khoa",
    lyDoLoiKenh: "Gian hàng Shopify đang tạm khóa",
    tamNgungTuDong: true,
    trangThai: 1,
  };
  assert.equal(trangThaiKetNoi(dto), "loi");
  const sk = sucKhoeKenh(dto);
  assert.equal(sk.coSuCo, true);
  assert.equal(sk.trangThaiSucKhoe, "bi_khoa");
  assert.equal(sk.tamNgungTuDong, true);
  assert.equal(sk.lyDoLoiKenh, "Gian hàng Shopify đang tạm khóa");
});

test("sucKhoeKenh trả coSuCo=false khi gian hàng bình thường", () => {
  const sk = sucKhoeKenh({
    maKenh: "TIKTOK",
    trangThaiKetNoi: "dang_hoat_dong",
    trangThaiSucKhoe: "binh_thuong",
    tamNgungTuDong: false,
  });
  assert.equal(sk.coSuCo, false);
});
