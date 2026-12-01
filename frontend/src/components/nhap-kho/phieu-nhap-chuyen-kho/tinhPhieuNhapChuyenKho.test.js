// Chạy: node --test src/components/nhap-kho/phieu-nhap-chuyen-kho/tinhPhieuNhapChuyenKho.test.js
import { test } from "node:test";
import assert from "node:assert/strict";
import { dungBangChungTu } from "../../chung-tu/bangChungTu.js";
import {
  LOAI_PHIEU_NHAP,
  cauChoNhap,
  cauKeKhiNhap,
  demLo,
  dongPhieuNhap,
  keKhiNhapCuaDong,
  loCuaDong,
  loaiPhieuNhap,
  moTaXacNhan,
  oKeKhiNhap,
  quyTacPhieuNhap,
  tieuDeCotKe,
} from "./tinhPhieuNhapChuyenKho.js";

const chuyenKho = (trangThai = 0) => ({
  id: 211, soPhieuNhap: "PN-TRF-202610211", phieuXuatGocId: 201, loaiNhap: "Chuyển kho nội bộ",
  tenKho: "Cửa hàng Hà Nội", tenKhoChuyenTu: "Kho tổng", trangThai,
});
const hoanTra = (trangThai = 0) => ({
  id: 212, soPhieuNhap: "PN-RET-202610212", phieuXuatGocId: 201, loaiNhap: "Nhập hoàn trả (Hủy chuyển kho)", tenKho: "Kho tổng", trangThai,
});
const khachTra = (trangThai = 0) => ({ id: 215, soPhieuNhap: "PN-RET-202610215", loaiNhap: "Chuyển kho nội bộ", tenKho: "Cửa hàng Hà Nội", trangThai });

test("loaiPhieuNhap giữ quy tắc màn cũ", () => {
  assert.equal(loaiPhieuNhap(chuyenKho()), LOAI_PHIEU_NHAP.CHUYEN_KHO);
  assert.equal(loaiPhieuNhap(hoanTra()), LOAI_PHIEU_NHAP.HOAN_TRA);
  assert.equal(loaiPhieuNhap({ ...hoanTra(), loaiNhap: null }), LOAI_PHIEU_NHAP.HOAN_TRA);
  assert.equal(loaiPhieuNhap({ ...chuyenKho(), soPhieuNhap: "PN-TRF-1", loaiNhap: "Nhập Hoàn Trả" }), LOAI_PHIEU_NHAP.HOAN_TRA);
  // Backend trả nhầm "Chuyển kho nội bộ" cho phiếu khách trả: nhận theo việc không có phiếu chuyển gốc
  assert.equal(loaiPhieuNhap(khachTra()), LOAI_PHIEU_NHAP.KHACH_TRA);
  assert.equal(loaiPhieuNhap(null), LOAI_PHIEU_NHAP.KHACH_TRA);
});

test("quyTacPhieuNhap: phiếu của phiếu chuyển kho chỉ xem, khách trả xác nhận nhập", () => {
  // Máy chủ lập PN-TRF / PN-RET khi nhận hàng ở phiếu chuyển: không nhận, không hủy ở đây
  const ck = quyTacPhieuNhap(chuyenKho());
  assert.equal(ck.apiNhan, null);
  assert.equal(ck.huyDuoc, false);
  assert.equal(ck.nhanNut, null);
  assert.equal(ck.moPhieuChuyen, true);
  const ht = quyTacPhieuNhap(hoanTra());
  assert.equal(ht.apiNhan, null);
  assert.equal(ht.moPhieuChuyen, true);
  const kh = quyTacPhieuNhap(khachTra());
  assert.equal(kh.apiNhan, "complete");
  assert.equal(kh.huyDuoc, false);
  assert.equal(kh.moPhieuChuyen, false);
  assert.equal(kh.nhanNut, "Xác nhận nhập trả");
  assert.equal(kh.tieuDeHop, "Xác nhận nhập trả kho");
  assert.equal(kh.cauThanhCong, "Đã nhập kho hoàn trả");
  assert.equal(quyTacPhieuNhap(chuyenKho(3)).choNhap, false);
  assert.equal(quyTacPhieuNhap(chuyenKho(3)).moPhieuChuyen, false);
  assert.equal(quyTacPhieuNhap(chuyenKho(3)).inDuoc, true);
  assert.equal(quyTacPhieuNhap(chuyenKho(4)).inDuoc, false);
  assert.equal(quyTacPhieuNhap(chuyenKho(4)).daHuy, true);
});

test("cauChoNhap và moTaXacNhan theo loại", () => {
  assert.match(cauChoNhap(chuyenKho()), /cách cũ\. Nhận hàng ở màn phiếu chuyển kho/);
  assert.match(cauChoNhap(hoanTra()), /hoàn trả về Kho tổng ở màn phiếu chuyển kho/);
  assert.match(cauChoNhap(khachTra()), /đúng lô đã bán/);
  const tong = { soSanPham: 2, soDong: 3, soLuong: 1240 };
  assert.equal(
    moTaXacNhan(khachTra(), tong, 4),
    "Cộng lại 2 sản phẩm, 3 biến thể (tổng số lượng 1.240, 4 lô) vào tồn Cửa hàng Hà Nội theo đúng lô đã bán.",
  );
  assert.equal(moTaXacNhan({}, tong), "Cộng lại 2 sản phẩm, 3 biến thể (tổng số lượng 1.240) vào tồn kho nhận theo đúng lô đã bán.");
  assert.match(moTaXacNhan({ ...khachTra(), khoCoKe: true }, tong), /chưa bán được cho tới khi xếp lên kệ \(màn Hàng chưa có kệ\)\.$/);
  assert.match(moTaXacNhan({ ...khachTra(), khoCoKe: false }, tong), /Kho không dùng kệ nên hàng bán được ngay\.$/);
});

test("hàng khách trả giữ chờ xếp kệ: chờ / đã xếp / kho không dùng kệ, tên cột", () => {
  const ds = keKhiNhapCuaDong([
    { maLo: "LO-A", maViTri: "A-01-04", nguonKeKhiNhap: "GIU_CHO_XEP_KE", keKhiNhap: [], choXepKe: 2 },
    // Cùng lô ở dòng thứ hai: một lệnh giữ cho cả lô, không cộng dồn
    { maLo: "LO-A", maViTri: "A-01-04", nguonKeKhiNhap: "GIU_CHO_XEP_KE", keKhiNhap: [], choXepKe: 2 },
    { maLo: "LO-B", nguonKeKhiNhap: "GIU_CHO_XEP_KE", keKhiNhap: [], choXepKe: 0, xepKeLuc: "2026-11-28T03:00:00Z" },
  ]);
  assert.equal(ds[0].choXepKe, 2);
  assert.deepEqual(oKeKhiNhap(ds[0]), { chu: "Chờ xếp kệ", kieu: "cho" });
  assert.equal(cauKeKhiNhap(ds[0]), "Còn 2 sản phẩm chưa bán được cho tới khi xếp");
  assert.deepEqual(oKeKhiNhap(ds[1]), { chu: "Đã xếp kệ", kieu: "xong" });
  assert.equal(cauKeKhiNhap(ds[1]), "");
  const [khongKe] = keKhiNhapCuaDong([{ maLo: "LO-C", nguonKeKhiNhap: "KHO_KHONG_KE", keKhiNhap: [] }]);
  assert.deepEqual(oKeKhiNhap(khongKe), { chu: "Kho không dùng kệ", kieu: "mo" });
  assert.equal(cauKeKhiNhap(khongKe), "Nhập là bán được ngay");

  assert.equal(tieuDeCotKe([{ keNhap: ds }]), "Xếp kệ");
  // Trả tại quầy vẫn là kệ lúc nhập
  const quay = keKhiNhapCuaDong([{ maLo: "L1", nguonKeKhiNhap: "KE_DA_CHON", keKhiNhap: [{ maViTri: "A-01-01" }] }]);
  assert.equal(tieuDeCotKe([{ keNhap: quay }]), "Kệ khi nhập");
  assert.deepEqual(oKeKhiNhap(quay[0]), { chu: "A-01-01", kieu: "ke" });
});

test("loCuaDong: một lô ghi số của dòng, nhiều lô ghi số từng lô (số trên dòng phiếu nhập của lô)", () => {
  assert.deepEqual(loCuaDong([{ maLo: "L1", soLuongNhap: 100 }], "6.00"), [{ maLo: "L1", soLuong: 6 }]);
  assert.deepEqual(loCuaDong([{ maLo: "L1", soLuongNhap: 100 }, { maLo: "L1", soLuongNhap: 100 }], 6), [{ maLo: "L1", soLuong: 6 }]);
  assert.deepEqual(loCuaDong([{ maLo: "L1", soLuongNhap: 4 }, { maLo: "L2", soLuongNhap: 2 }], 6), [{ maLo: "L1", soLuong: 4 }, { maLo: "L2", soLuong: 2 }]);
  assert.deepEqual(loCuaDong([{ maLo: " " }, null], 6), []);
  assert.deepEqual(loCuaDong(null, 6), []);
});

test("dongPhieuNhap: mã màu, ảnh và id sản phẩm của máy chủ mới", () => {
  const [d] = dongPhieuNhap([{ bienTheSanPhamId: 3, sanPhamId: 51, tenBienThe: "Áo Khoác", mauSac: "Đen", maMauHex: "#111111", kichCo: "S", anh: "a.jpg", sku: "AK-S", soLuongCanNhap: 2 }]);
  assert.equal(d.khoaNhom, 51);
  assert.equal(d.maMauHex, "#111111");
  assert.equal(d.kichCo, "S");
  assert.equal(d.anh, "a.jpg");
  const [cu] = dongPhieuNhap([{ bienTheSanPhamId: 3, tenBienThe: "Áo Khoác", mauSac: "Đen" }]);
  assert.equal(cu.khoaNhom, null);
  assert.equal(cu.maMauHex, "");
  assert.equal(cu.anh, null);
});

test("dongPhieuNhap: trạng thái lô, gom theo sản phẩm, tìm theo mã lô, đếm lô", () => {
  const items = [
    { bienTheSanPhamId: 7, sku: "QJ-21", tenBienThe: "Quần Jeans", mauSac: "Xanh Than", kichCo: "21", soLuongCanNhap: "10.00" },
    { bienTheSanPhamId: 8, sku: "QJ-22", tenBienThe: "Quần Jeans", mauSac: "Xanh Than", kichCo: "22", soLuongCanNhap: 8 },
    { bienTheSanPhamId: 9, sku: "AK-M", tenBienThe: "Áo Khoác", mauSac: null, kichCo: null, soLuongCanNhap: 6 },
  ];
  const dangTai = dongPhieuNhap(items);
  assert.deepEqual(dangTai.map((d) => d.trangThaiLo), ["dangTai", "dangTai", "dangTai"]);
  assert.equal(demLo(dangTai), null);

  const lo = { 7: [{ maLo: "L2610170019", soLuongNhap: 50 }, { maLo: "L2610190022", soLuongNhap: 40 }], 8: [{ maLo: "L2610170020" }], 9: null };
  const dong = dongPhieuNhap(items, lo);
  assert.deepEqual(dong.map((d) => d.trangThaiLo), ["co", "co", "loi"]);
  assert.deepEqual(dong[1].lo, [{ maLo: "L2610170020", soLuong: 8 }]);
  assert.equal(dong[2].tenMau, "");
  assert.equal(demLo(dong), null);
  assert.equal(demLo(dongPhieuNhap(items.slice(0, 2), lo)), 3);
  assert.equal(demLo([]), 0);

  const bang = dungBangChungTu(dong, { tuKhoa: "l26101900" });
  assert.equal(bang.ketQua.soDong, 1);
  assert.equal(dungBangChungTu(dong).tong.soSanPham, 2);
  assert.equal(dungBangChungTu(dong).tong.soLuong, 24);
  assert.deepEqual(dongPhieuNhap(undefined), []);
});

test("keKhiNhapCuaDong: phiếu chuyển kho / chưa nhập (máy chủ không gửi keKhiNhap) → null", () => {
  assert.equal(keKhiNhapCuaDong([{ maLo: "L1", soLuongNhap: 2, maViTri: "A-01-01" }]), null);
  assert.equal(keKhiNhapCuaDong(null), null);
  assert.equal(dongPhieuNhap([{ bienTheSanPhamId: 3, soLuongCanNhap: 2 }], { 3: [{ maLo: "L1", soLuongNhap: 2 }] })[0].keNhap, null);
});

test("keKhiNhapCuaDong: kệ chọn ở quầy, gộp mã lô trùng; phiếu hoàn trả cũ không lưu kệ lúc nhập (máy chủ không gửi) → null", () => {
  const ds = keKhiNhapCuaDong([
    { maLo: "LO-1", nguonKeKhiNhap: "KE_DA_CHON", keKhiNhap: [{ maViTri: "A-01-01", soLuong: 1 }] },
    { maLo: "LO-1", nguonKeKhiNhap: "KE_DA_CHON", keKhiNhap: [{ maViTri: "A-01-01", soLuong: 2 }] },
    { maLo: "HJK", nguonKeKhiNhap: "KE_DA_CHON", keKhiNhap: [{ maViTri: "B-01-01" }] },
  ]);
  assert.deepEqual(ds.map((m) => [m.maLo, m.ke]), [["LO-1", ["A-01-01"]], ["HJK", ["B-01-01"]]]);
  // Phiếu hoàn trả nhập trước khi có bước xếp kệ: kệ của lô hiện tại (maViTri) có thể khác kệ lúc nhập, không nêu
  assert.equal(keKhiNhapCuaDong([{ maLo: "L9", maViTri: "A-01-04", keKhiNhap: null, nguonKeKhiNhap: null }]), null);

  const [quay] = keKhiNhapCuaDong([{ maLo: "L2", nguonKeKhiNhap: "KE_DA_CHON", keKhiNhap: [{ maViTri: "B-02-02" }] }]);
  assert.equal(cauKeKhiNhap(quay), "Đã lên kệ chọn lúc nhận hàng trả");
  const [quayKhongKe] = keKhiNhapCuaDong([{ maLo: "L4", maViTri: "A-01-01", nguonKeKhiNhap: "KE_DA_CHON", keKhiNhap: [] }]);
  assert.equal(cauKeKhiNhap(quayKhongKe), "Không chọn kệ lúc nhận hàng trả nên cần xếp kệ");
  assert.equal(cauKeKhiNhap(null), "");
});
