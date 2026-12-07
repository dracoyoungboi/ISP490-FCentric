import test from "node:test";
import assert from "node:assert/strict";
import {
  dongGoiPayloadCapNhatTuSan,
  dongGoiPayloadNhapTuSan,
  taoTrangThaiNhapTuSan,
  taoTrangThaiSaiLech,
} from "./hopDoiChieuHelper.js";

test("taoTrangThaiNhapTuSan và dongGoiPayloadNhapTuSan giữ id gợi ý khi không sửa tên thuộc tính", () => {
  const rows = taoTrangThaiNhapTuSan([
    {
      maSanPhamChaSan: "9001",
      tenSanPham: "Áo Polo Mới",
      bienThes: [
        {
          maSanPhamKenh: "9001-1",
          maSkuSan: "POLO-NEW-XL",
          mauSac: "Đen",
          kichCo: "XXL",
          chatLieu: "Cotton",
          mauSacGoiYId: 11,
          kichCoGoiYId: null,
          chatLieuGoiYId: 33,
          taoMoiMauSac: false,
          taoMoiKichCo: true,
          taoMoiChatLieu: false,
          giaBanSan: 290000,
        },
      ],
    },
  ]);

  assert.equal(rows.length, 1);
  assert.equal(rows[0].chon, true);
  assert.equal(rows[0].bienThes[0].taoMoiKichCo, true);

  // Giữ nguyên tên => giữ nguyên id gợi ý
  const payload1 = dongGoiPayloadNhapTuSan(rows);
  assert.equal(payload1.sanPhams.length, 1);
  assert.equal(payload1.sanPhams[0].bienThes[0].mauSacId, 11);
  assert.equal(payload1.sanPhams[0].bienThes[0].sizeId, null);

  // Người dùng sửa màu "Đen" -> "Xanh Navy" => xóa mauSacId gợi ý để máy chủ tra lại
  rows[0].bienThes[0].tenMauSac = "Xanh Navy";
  const payload2 = dongGoiPayloadNhapTuSan(rows);
  assert.equal(payload2.sanPhams[0].bienThes[0].mauSacId, null);
  assert.equal(payload2.sanPhams[0].bienThes[0].tenMauSac, "Xanh Navy");
});

test("dongGoiPayloadCapNhatTuSan chỉ gửi các mục sai lệch được chọn", () => {
  const rows = taoTrangThaiSaiLech([
    {
      lienKetId: 10,
      maSku: "SKU-A",
      tenFcentric: "Áo cũ",
      tenTrenSan: "Áo mới",
      giaFcentric: 100000,
      giaTrenSan: 120000,
      lechTen: true,
      lechGia: true,
    },
    {
      lienKetId: 11,
      maSku: "SKU-B",
      tenFcentric: "Quần B",
      tenTrenSan: "Quần B",
      giaFcentric: 200000,
      giaTrenSan: 250000,
      lechTen: false,
      lechGia: true,
    },
  ]);

  rows[0].capNhatTen = false; // Bỏ chọn tên ở SKU-A, giữ chọn giá
  rows[1].capNhatGia = false; // Bỏ chọn SKU-B hoàn toàn

  const payload = dongGoiPayloadCapNhatTuSan(rows);
  assert.deepEqual(payload.mucs, [
    {
      lienKetId: 10,
      capNhatTen: false,
      tenMoi: null,
      capNhatGia: true,
      giaMoi: 120000,
    },
  ]);
});
