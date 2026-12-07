// Chạy: node --test src/components/channel/tienDoDongBo.test.js
import { test } from "node:test";
import assert from "node:assert/strict";
import { cacBuocDongBo, DB_TRANG_THAI, ketQuaDongBo, phanTramDongBo } from "./tienDoDongBo.js";

test("ketQuaDongBo va cacBuocDongBo: hien thi ro so SKU khong doi thay vi 0/0", () => {
  const phienKhongDoi = {
    maPhien: "p-1",
    trangThai: DB_TRANG_THAI.XONG,
    giaiDoan: "lay_don",
    tongSku: 0,
    daXuLy: 0,
    soThanhCong: 0,
    soLoi: 0,
    soBoQuaKhongDoi: 14,
    soDonMoi: 0,
  };

  const kq = ketQuaDongBo(phienKhongDoi);
  assert.equal(kq.tone, "ok");
  assert.equal(kq.nhan, "Không có biến động");

  const buoc = cacBuocDongBo(phienKhongDoi, "TikTok Shop");
  assert.deepEqual(
    buoc.map((b) => b.ma),
    ["doc-san-pham", "cap-nhat-san-pham", "day-ton", "lay-don"],
  );
  assert.equal(buoc.find((b) => b.ma === "cap-nhat-san-pham").phu, "Không có thay đổi");
  const buocDayTon = buoc.find((b) => b.ma === "day-ton");
  assert.equal(buocDayTon.tt, "xong");
  assert.equal(buocDayTon.phu, "14 SKU không đổi");
});

test("cacBuocDongBo: ket hop so SKU da day va so SKU khong doi khi co bien dong mot phan", () => {
  const phienMotPhan = {
    maPhien: "p-2",
    trangThai: DB_TRANG_THAI.XONG,
    giaiDoan: "lay_don",
    tongSku: 3,
    daXuLy: 3,
    soThanhCong: 3,
    soLoi: 0,
    soBoQuaKhongDoi: 7,
    soDonMoi: 2,
  };

  const kq = ketQuaDongBo(phienMotPhan);
  assert.equal(kq.nhan, "Đã đồng bộ");

  const buoc = cacBuocDongBo(phienMotPhan, "Lazada");
  const buocDayTon = buoc.find((b) => b.ma === "day-ton");
  assert.equal(buocDayTon.tt, "xong");
  assert.equal(buocDayTon.phu, "3/3 SKU · 7 không đổi");
});

test("phanTramDongBo: tinh phan tram qua ca 4 giai doan", () => {
  assert.equal(phanTramDongBo({ trangThai: DB_TRANG_THAI.DANG_CHAY, giaiDoan: "doc_san_pham" }), 2);
  assert.equal(
    phanTramDongBo({ trangThai: DB_TRANG_THAI.DANG_CHAY, giaiDoan: "cap_nhat_san_pham", tongSpCapNhat: 10, daXuLyCapNhat: 5 }),
    14,
  );
  assert.equal(
    phanTramDongBo({ trangThai: DB_TRANG_THAI.DANG_CHAY, giaiDoan: "day_ton", tongSku: 10, daXuLy: 5 }),
    58,
  );
  assert.equal(phanTramDongBo({ trangThai: DB_TRANG_THAI.DANG_CHAY, giaiDoan: "lay_don" }), 96);
  assert.equal(phanTramDongBo({ trangThai: DB_TRANG_THAI.XONG, giaiDoan: "lay_don" }), 100);
});

test("ketQuaDongBo va cacBuocDongBo: co cap nhat SP khi ton khong doi khong bao Khong co bien dong", () => {
  const phien = {
    maPhien: "p-3",
    trangThai: DB_TRANG_THAI.XONG,
    giaiDoan: "lay_don",
    tongSpCapNhat: 2,
    daXuLyCapNhat: 2,
    soCapNhatThongTin: 1,
    soCapNhatGia: 2,
    soLoiCapNhat: 0,
    tongSku: 0,
    daXuLy: 0,
    soThanhCong: 0,
    soLoi: 0,
    soBoQuaKhongDoi: 5,
    soDonMoi: 0,
  };

  const kq = ketQuaDongBo(phien);
  assert.equal(kq.tone, "ok");
  assert.equal(kq.nhan, "Đã đồng bộ");

  const buoc = cacBuocDongBo(phien, "Shopee");
  assert.equal(buoc[1].tt, "xong");
  assert.equal(buoc[1].phu, "1 thông tin · 2 giá bán");
});

test("ketQuaDongBo va cacBuocDongBo: loi o buoc cap nhat SP khong chan day ton xanh", () => {
  const phien = {
    maPhien: "p-4",
    trangThai: DB_TRANG_THAI.XONG,
    giaiDoan: "lay_don",
    tongSpCapNhat: 1,
    daXuLyCapNhat: 1,
    soCapNhatThongTin: 0,
    soCapNhatGia: 0,
    soLoiCapNhat: 1,
    tongSku: 2,
    daXuLy: 2,
    soThanhCong: 2,
    soLoi: 0,
    soDonMoi: 1,
  };

  const kq = ketQuaDongBo(phien);
  assert.equal(kq.tone, "canh");
  assert.equal(kq.nhan, "Xong · 1 SKU lỗi");

  const buoc = cacBuocDongBo(phien, "Lazada");
  assert.equal(buoc[1].tt, "canh");
  assert.equal(buoc[1].phu, "1 lỗi");
  assert.equal(buoc[2].tt, "xong");
});

test("cacBuocDongBo: trang thai dang_chay, da_dung, loi o giai doan cap_nhat_san_pham", () => {
  const dangChay = cacBuocDongBo({
    trangThai: DB_TRANG_THAI.DANG_CHAY,
    giaiDoan: "cap_nhat_san_pham",
    tongSpCapNhat: 2,
    daXuLyCapNhat: 1,
    soLoiCapNhat: 1,
  });
  assert.equal(dangChay[0].tt, "xong");
  assert.equal(dangChay[0].phu, "Đã sẵn sàng");
  assert.equal(dangChay[1].tt, "dang");
  assert.equal(dangChay[1].phu, "1/2 sản phẩm · 1 lỗi");

  const daDung = cacBuocDongBo({
    trangThai: DB_TRANG_THAI.DA_DUNG,
    giaiDoan: "cap_nhat_san_pham",
    tongSpCapNhat: 2,
    daXuLyCapNhat: 1,
  });
  assert.equal(daDung[1].tt, "dung");
  assert.equal(daDung[1].phu, "Đã cập nhật 1/2 sản phẩm");

  const biLoi = cacBuocDongBo({
    trangThai: DB_TRANG_THAI.LOI,
    giaiDoan: "cap_nhat_san_pham",
    tongSpCapNhat: 2,
    daXuLyCapNhat: 1,
  });
  assert.equal(biLoi[1].tt, "loi");
  assert.equal(biLoi[1].phu, "Dừng ở sản phẩm 2/2");
});
