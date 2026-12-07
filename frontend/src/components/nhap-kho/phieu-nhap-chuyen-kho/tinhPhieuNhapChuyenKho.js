/*
 * Logic thuần của Chi tiết phiếu nhập kho NHÁNH CŨ (/goods-receipts/:id khi không có `soDonMua`): phiếu nhập chuyển kho
 * (PN-TRF), phiếu nhập hoàn trả do hủy chuyển kho (PN-RET) và phiếu nhập khách trả hàng (PN-RET từ đơn bán).
 * Loại phiếu, nút, câu chữ, dòng bảng và lô kế thừa. Không gọi API, không phụ thuộc React, chạy được bằng `node --test`.
 */
import { docSo, soVN } from "../../chung-tu/bangChungTu.js";
import { t } from "../../../i18n/t.js";

export const LOAI_PHIEU_NHAP = Object.freeze({ CHUYEN_KHO: "chuyenKho", HOAN_TRA: "hoanTraChuyenKho", KHACH_TRA: "khachTra" });
const TT = Object.freeze({ CHO_NHAP: 0, DA_NHAP: 3, DA_HUY: 4 });

/**
 * Cùng quy tắc màn cũ: có `phieuXuatGocId` (id phiếu chuyển kho) là phiếu chuyển kho, trong đó phiếu hoàn trả khi
 * `loaiNhap` có "hoàn trả" hoặc mã có "-RET-"; không có là phiếu khách trả hàng.
 */
export function loaiPhieuNhap(data) {
  if (!data?.phieuXuatGocId) return LOAI_PHIEU_NHAP.KHACH_TRA;
  const hoanTra = String(data.loaiNhap ?? "").toLowerCase().includes("hoàn trả") || String(data.soPhieuNhap ?? "").includes("-RET-");
  return hoanTra ? LOAI_PHIEU_NHAP.HOAN_TRA : LOAI_PHIEU_NHAP.CHUYEN_KHO;
}

/**
 * Nút và câu chữ theo loại phiếu. Phiếu nhập của phiếu chuyển kho (PN-TRF, PN-RET hủy chuyển) do máy chủ lập khi nhận
 * hàng / nhập hoàn trả ở màn phiếu chuyển (đặc tả BA) nên ở đây chỉ xem: không nhận, không hủy (phiếu nháp lập theo cách
 * cũ được máy chủ tự hủy khi nhận hàng ở phiếu chuyển). Chỉ phiếu khách trả hàng xác nhận nhập (PUT …/complete).
 * `moPhieuChuyen`: phiếu chuyển kho còn chờ nhập theo cách cũ → nút mở phiếu chuyển.
 */
export function quyTacPhieuNhap(data) {
  const loai = loaiPhieuNhap(data);
  const tt = data?.trangThai;
  const khachTra = loai === LOAI_PHIEU_NHAP.KHACH_TRA;
  const choNhap = tt === TT.CHO_NHAP;
  return {
    loai,
    apiNhan: khachTra ? "complete" : null,
    choNhap,
    daNhap: tt === TT.DA_NHAP,
    daHuy: tt === TT.DA_HUY,
    inDuoc: tt !== TT.DA_HUY,
    huyDuoc: false,
    moPhieuChuyen: !khachTra && choNhap && data?.phieuXuatGocId != null,
    nhanNut: khachTra ? t("Xác nhận nhập trả") : null,
    tieuDeHop: t("Xác nhận nhập trả kho"),
    cauThanhCong: t("Đã nhập kho hoàn trả"),
  };
}

/** Dòng thông báo khi phiếu đang chờ nhập: hàng kế thừa lô nào, bấm nút gì (phiếu chuyển kho: làm ở đâu). */
export function cauChoNhap(data) {
  const loai = loaiPhieuNhap(data);
  if (loai === LOAI_PHIEU_NHAP.CHUYEN_KHO) {
    return t("Phiếu nhập này lập theo cách cũ. Nhận hàng ở màn phiếu chuyển kho: hệ thống tự lập phiếu nhập mới, trừ kho trung chuyển và hủy phiếu này.");
  }
  if (loai === LOAI_PHIEU_NHAP.HOAN_TRA) {
    return t("Phiếu nhập hoàn trả này lập theo cách cũ. Nhập hàng hoàn trả về {{tenKho}} ở màn phiếu chuyển kho: hệ thống tự lập phiếu nhập mới và hủy phiếu này.", { tenKho: data?.tenKho || t("kho nguồn") });
  }
  return t("Hàng khách trả nhập lại đúng lô đã bán. Kiểm hàng thực tế rồi bấm Xác nhận nhập trả để cộng lại tồn.");
}

/**
 * Câu của hộp xác nhận nhập trả (chỉ phiếu khách trả hàng). `tong`: `{ soSanPham, soDong, soLuong }` của cả phiếu,
 * `soLo`: số mã lô (null khi chưa biết). Kho nhận có kệ (`data.khoCoKe`): hàng chờ xếp kệ, chưa bán được; kho không có
 * kệ nào: bán được ngay. Máy chủ cũ không gửi `khoCoKe` thì không nói thêm.
 */
export function moTaXacNhan(data, tong, soLo = null) {
  const tg = tong ?? {};
  const tomTat = t("{{soSanPham}} sản phẩm, {{soDong}} biến thể (tổng số lượng {{soLuong}}{{phanLo}})", { count: Number(tg.soSanPham) || 0, soSanPham: soVN(tg.soSanPham), soDong: soVN(tg.soDong), soLuong: soVN(tg.soLuong), phanLo: soLo != null ? t(", {{soLo}} lô", { count: Number(soLo) || 0, soLo: soVN(soLo) }) : "" });
  const cau = t("Cộng lại {{tomTat}} vào tồn {{tenKho}} theo đúng lô đã bán.", { tomTat, tenKho: data?.tenKho || t("kho nhận") });
  if (data?.khoCoKe === true) return `${cau} ${t("Hàng chưa bán được cho tới khi xếp lên kệ (màn Hàng chưa có kệ).")}`;
  if (data?.khoCoKe === false) return `${cau} ${t("Kho không dùng kệ nên hàng bán được ngay.")}`;
  return cau;
}

/**
 * Thẻ lô của một dòng từ GET …/{id}/bien-the/{bienTheId}/lo-hang (gộp mã lô trùng, cộng số).
 * `soLuongNhap` ở API đó là số trên DÒNG phiếu nhập này của lô (số vào tồn khi nhập kho, LoHangKhaiBaoDto), không phải
 * số nhập ban đầu của lô. Một lô: ghi số của dòng. Nhiều lô: ghi "× số" từng lô khi các số cộng lại đúng số của dòng;
 * lệch (dữ liệu cũ) thì chỉ ghi mã lô, không ghi số sai.
 */
export function loCuaDong(lots, soLuongDong) {
  const theoMa = new Map();
  for (const l of Array.isArray(lots) ? lots : []) {
    const ma = String(l?.maLo ?? "").trim();
    if (ma) theoMa.set(ma, (theoMa.get(ma) ?? 0) + docSo(l?.soLuongNhap));
  }
  const tongDong = docSo(soLuongDong);
  if (theoMa.size === 1) return [{ maLo: [...theoMa.keys()][0], soLuong: tongDong }];
  const tongLo = [...theoMa.values()].reduce((tong, so) => tong + so, 0);
  const khopDong = Math.abs(tongLo - tongDong) < 1e-9;
  return [...theoMa].map(([maLo, so]) => (khopDong ? { maLo, soLuong: so } : { maLo }));
}

/** Nguồn kệ của hàng khách trả (LoHangKhaiBaoDto.nguonKeKhiNhap) sau khi có bước xếp kệ. */
export const NGUON_KE = Object.freeze({ GIU_CHO_XEP_KE: "GIU_CHO_XEP_KE", KHO_KHONG_KE: "KHO_KHONG_KE" });

/**
 * Hàng của dòng lên kệ nào lúc nhập kho (phiếu khách trả đã nhập; LoHangKhaiBaoDto.keKhiNhap), mỗi mã lô một mục
 * `{ maLo, ke: ["A-01-01"], nguon, choXepKe, xepKeLuc }`; `ke` rỗng = hàng vào phần chưa có kệ. `nguon`: "KE_DA_CHON"
 * (trả tại quầy) · "GIU_CHO_XEP_KE" (giữ chờ xếp kệ; `choXepKe` số còn chờ, `xepKeLuc` lúc xếp hết) · "KHO_KHONG_KE".
 * null khi không áp dụng hoặc không biết (phiếu chuyển kho, phiếu chưa nhập, phiếu hoàn trả nhập trước khi có bước xếp kệ
 * không lưu kệ lúc nhập: máy chủ không gửi `keKhiNhap`).
 */
export function keKhiNhapCuaDong(lots) {
  const ds = (Array.isArray(lots) ? lots : []).filter((l) => Array.isArray(l?.keKhiNhap));
  if (!ds.length) return null;
  const theoMa = new Map();
  for (const l of ds) {
    const maLo = String(l.maLo ?? "").trim();
    const muc = theoMa.get(maLo)
      ?? { maLo, ke: [], nguon: l.nguonKeKhiNhap ?? null, choXepKe: 0, xepKeLuc: null };
    for (const k of l.keKhiNhap) {
      if (k?.maViTri && !muc.ke.includes(k.maViTri)) muc.ke.push(k.maViTri);
    }
    // Mỗi lô một lệnh giữ: các dòng cùng lô mang cùng số, không cộng dồn
    muc.choXepKe = Math.max(muc.choXepKe, docSo(l.choXepKe));
    muc.xepKeLuc = muc.xepKeLuc ?? l.xepKeLuc ?? null;
    theoMa.set(maLo, muc);
  }
  return [...theoMa.values()];
}

/** Tên cột kệ: phiếu hàng giữ chờ xếp kệ / kho không dùng kệ nói việc xếp kệ, trả tại quầy nói kệ lúc nhập. */
export function tieuDeCotKe(dongs) {
  const moi = (Array.isArray(dongs) ? dongs : []).some((d) => (d?.keNhap ?? []).some((m) => m.nguon === NGUON_KE.GIU_CHO_XEP_KE || m.nguon === NGUON_KE.KHO_KHONG_KE));
  // Ngữ cảnh "cot": tiêu đề cột ("Shelving"), khác nút Xếp kệ ("Shelve")
  return moi ? t("Xếp kệ", { context: "cot" }) : t("Kệ khi nhập");
}

/**
 * Chữ chính của ô kệ khi nhập: `{ chu, kieu }` — `kieu` "ke" (mã kệ), "cho" (còn việc phải làm), "xong", "mo" (không
 * áp dụng). Hàng giữ chờ xếp kệ: "Chờ xếp kệ" / "Đã xếp kệ"; kho không dùng kệ; trả tại quầy theo mã kệ hoặc "Chưa có kệ".
 */
export function oKeKhiNhap(muc) {
  if (!muc) return { chu: "—", kieu: "mo" };
  if (muc.nguon === NGUON_KE.KHO_KHONG_KE) return { chu: t("Kho không dùng kệ"), kieu: "mo" };
  if (muc.nguon === NGUON_KE.GIU_CHO_XEP_KE) {
    if (docSo(muc.choXepKe) > 0) return { chu: t("Chờ xếp kệ"), kieu: "cho" };
    return muc.xepKeLuc ? { chu: t("Đã xếp kệ"), kieu: "xong" } : { chu: "—", kieu: "mo" };
  }
  if (muc.ke.length) return { chu: muc.ke.join(", "), kieu: "ke" };
  return { chu: t("Chưa có kệ"), kieu: "cho" };
}

/**
 * Câu phụ dưới kệ khi nhập, nói thẳng còn phải làm gì: hàng lên kệ chọn ở quầy thì không cần xếp, quầy không chọn kệ thì
 * cần xếp kệ; hàng giữ chờ xếp kệ thì còn bao nhiêu chưa bán được. Đã xếp kệ: "" (ô hiện lúc xếp). "" khi không có gì để
 * nói thêm.
 */
export function cauKeKhiNhap(muc) {
  if (!muc) return "";
  if (muc.nguon === NGUON_KE.KHO_KHONG_KE) return t("Nhập là bán được ngay");
  if (muc.nguon === NGUON_KE.GIU_CHO_XEP_KE) {
    const con = docSo(muc.choXepKe);
    return con > 0 ? t("Còn {{soLuong}} sản phẩm chưa bán được cho tới khi xếp", { count: con, soLuong: soVN(con) }) : "";
  }
  if (muc.nguon !== "KE_DA_CHON") return "";
  return muc.ke.length ? t("Đã lên kệ chọn lúc nhận hàng trả") : t("Không chọn kệ lúc nhận hàng trả nên cần xếp kệ");
}

/**
 * Dòng chứng từ (bangChungTu.js) từ `items[]` của GET …/{id}/detail; gom theo tên sản phẩm (`tenBienThe` là tên sản
 * phẩm). `loTheoBienThe`: `{ [bienTheSanPhamId]: lots[] | null }` (null = tải lô lỗi); chưa có (đang tải) → undefined.
 * `trangThaiLo`: "dangTai" | "loi" | "co". `keNhap`: kệ khi nhập (keKhiNhapCuaDong), null khi không áp dụng.
 */
export function dongPhieuNhap(items, loTheoBienThe) {
  return (Array.isArray(items) ? items : []).map((it, i) => {
    const soLuong = docSo(it?.soLuongCanNhap);
    const lots = loTheoBienThe ? loTheoBienThe[it?.bienTheSanPhamId] : undefined;
    return {
      id: `${it?.bienTheSanPhamId ?? "dong"}-${i}`,
      bienTheSanPhamId: it?.bienTheSanPhamId ?? null,
      khoaNhom: it?.sanPhamId ?? null,
      tenSanPham: it?.tenBienThe || it?.sku || "",
      tenMau: it?.mauSac || "",
      maMauHex: it?.maMauHex || "",
      kichCo: it?.kichCo || "",
      anh: it?.anh || null,
      sku: it?.sku || "",
      maVach: it?.maVachSku || undefined,
      soLuong,
      lo: lots ? loCuaDong(lots, soLuong) : [],
      trangThaiLo: lots === undefined ? "dangTai" : lots === null ? "loi" : "co",
      keNhap: lots ? keKhiNhapCuaDong(lots) : null,
    };
  });
}

/** Số mã lô khác nhau của cả phiếu; null khi còn dòng đang tải hoặc tải lỗi (không ghi số sai). */
export function demLo(dongs) {
  const ds = Array.isArray(dongs) ? dongs : [];
  if (ds.some((d) => d.trangThaiLo !== "co")) return null;
  return new Set(ds.flatMap((d) => d.lo.map((l) => l.maLo))).size;
}
