/*
 * Hàm thuần của màn Chi tiết đơn bán hàng (`/sales-orders/:id`): loại đơn, dòng hàng, tiền, quyền của nút, lý do khóa
 * hủy, tiến trình, dòng thông báo, hệ quả khi hủy, thanh toán. Không React, không alias "@/…" để chạy `node --test`.
 *
 * Dữ liệu vào là DonBanHangDetailResponse của GET /don-ban-hang/{id}/detail:
 *   `{ donBanHang, chiTiet, phieuXuatKhoList, phieuNhatHangId, maPickList, trangThaiPhieuNhat, thanhToanTaiQuay }`.
 * Quy tắc khớp backend (DonBanHangController, DonBanHangService.cancel, OmnichannelOrderSyncJob) — xem từng hàm.
 */
import { TRANG_THAI_DON, TRANG_THAI_PHIEU_XUAT } from "../../../constants/trangThaiXuatBan.js";
import { docSo, nhanMauKichCo, soVN } from "../../chung-tu/bangChungTu.js";
import { laDaXuat } from "../../outbound/phieu-xuat/phieuXuat.js";
import { t } from "../../../i18n/t.js";

const TT = TRANG_THAI_DON;

/** Phiếu nhặt còn khóa đơn (khớp PHIEU_NHAT_DANG_HOAT_DONG của DonBanHangService). */
export const PHIEU_NHAT_KHOA_DON = Object.freeze(["cho_nhat", "dang_nhat", "da_nhat"]);

/** Phương thức thu tiền tại quầy (thanhToanTaiQuay.phuongThuc) → tên hiển thị. */
const PHUONG_THUC_TAI_QUAY = Object.freeze({
  CASH: t("Tiền mặt"),
  PAYOS: t("Chuyển khoản qua PayOS"),
});

export const PHUONG_THUC_HUY = "huy"; // chỉ để giữ nhất quán cấu trúc

/**
 * Hiển thị cột/dòng "Thực nhận":
 * - Đơn thường / POS: luôn hiển thị tongCong.
 * - Đơn sàn đã hủy (trangThai = 4 hoặc DA_HUY): hiển thị 0 đ.
 * - Đơn sàn đã quyết toán (DA_QUYET_TOAN): hiển thị tongCong.
 * - Đơn sàn chưa chốt quyết toán (TAM_TINH / UOC_TINH_SAN / null): hiển thị "—".
 */
export function hienThiThucNhanDon(don, formatMoney, { taiChinhSan } = {}) {
  if (!don) return "—";
  if (!laDonSan(don)) {
    return formatMoney(don.tongCong);
  }
  if (Number(don.trangThai) === TT.DA_HUY || don.trangThaiQuyetToanSan === "DA_HUY") {
    return formatMoney(0);
  }
  const trangThaiSan = don.trangThaiQuyetToanSan ?? taiChinhSan?.trangThaiQuyetToan ?? null;
  if (trangThaiSan === "DA_QUYET_TOAN") {
    return formatMoney(don.tongCong);
  }
  return "—";
}

/** Mã lý do Shopify hủy đơn (cancel_reason) → tiếng Việt. */
export const LY_DO_SAN_HUY = Object.freeze({
  customer: t("khách hủy"),
  fraud: t("nghi gian lận"),
  inventory: t("hết hàng"),
  declined: t("thanh toán bị từ chối"),
  staff: t("nhân viên Shopify hủy"),
  other: t("lý do khác"),
});

// Đơn sàn bị sàn hủy: OmnichannelOrderSyncJob ghi lyDoTuChoi = "Hủy từ sàn Shopify: <cancel_reason>"
const MAU_SAN_HUY = /^Hủy từ sàn\s+([^:]+):\s*(.*)$/i;
// Thẻ siêu dữ liệu nội bộ lưu trong ghi chú đơn hàng từ backend (không hiển thị nguyên văn ra ô Ghi chú)
const MAU_THE_NOI_BO_DON_SAN = /\[(?:VẬN ĐƠN|ĐƠN VỊ|TUYẾN|TRẠM|PTTT|COD|KHO SÀN|KIỆN|PDF_AWB|TAI_CHINH_SAN):[^\]]*\]|\[SHOPEE_CHO_XAC_NHAN\]/gi;
// Câu tự sinh của job đồng bộ đơn sàn (trùng thông tin đã hiện ở khối nguồn đơn)
const MAU_CAU_DONG_BO_TU_DONG = /(?:^|\|\s*)Đơn hàng đồng bộ (?:tự động )?từ\s+[^|\n]+/gi;

const coChu = (x) => x != null && String(x).trim() !== "";
const pad2 = (n) => String(n).padStart(2, "0");

/** Giá trị ẩn danh PII từ Shopee (`****`) hoặc chuỗi toàn dấu sao/trống: không hiện nút sao chép giả. */
export function laGiaTriAnPii(value) {
  const chu = String(value ?? "").trim();
  return !chu || chu === "—" || /^\*+$/.test(chu);
}

/** Mã vận đơn giả dạng `SPXVN<maDonHangKenh>` do bản cũ tự sinh fallback: không coi là mã vận đơn thật. */
export function laMaVanDonGiaShopee(maVanDon, maDonHangKenh) {
  const vd = String(maVanDon ?? "").trim();
  if (!vd) return true;
  const maSan = String(maDonHangKenh ?? "").trim().replace(/^SHP-/i, "").trim();
  if (!maSan) return false;
  return vd.toUpperCase() === `SPXVN${maSan}`.toUpperCase();
}

/**
 * Loại bỏ các thẻ hệ thống nội bộ (`[VẬN ĐƠN:...]`, `[ĐƠN VỊ: ]`, `[TUYẾN:...]`, `[TRẠM:...]`, `[PTTT:...]`,
 * `[COD:...]`, `[KHO SÀN:...]`, `[KIỆN:...]`, `[PDF_AWB:...]`, `[SHOPEE_CHO_XAC_NHAN]`) và câu tự sinh đồng bộ;
 * giữ nguyên cảnh báo (`[KHÁCH YÊU CẦU HỦY]`, `[CẢNH BÁO LỆCH SÀN: ...]`) và ghi chú thật của khách/nhân viên.
 */
export function lamSachGhiChuDonSan(ghiChu) {
  const raw = String(ghiChu ?? "").trim();
  if (!raw) return "";
  return raw
    .replace(MAU_THE_NOI_BO_DON_SAN, "")
    .replace(MAU_CAU_DONG_BO_TU_DONG, "")
    .replace(/\s*\|\s*(?:\|\s*)+/g, " | ")
    .replace(/^\s*\|\s*|\s*\|\s*$/g, "")
    .replace(/\s{2,}/g, " ")
    .trim();
}

/** Mốc giờ ngắn "16:21 · 17/10" (theo giờ máy, cùng kiểu mốc của tiến trình); trống hoặc sai → "". */
export function gioNgay(value) {
  if (value == null || value === "") return "";
  const d = value instanceof Date ? value : new Date(value);
  if (Number.isNaN(d.getTime())) return "";
  return `${pad2(d.getHours())}:${pad2(d.getMinutes())} · ${pad2(d.getDate())}/${pad2(d.getMonth() + 1)}`;
}

/** Đơn bán tại quầy: có lần thu tiền tại quầy (đơn POS không có kênh bán). */
export const laDonTaiQuay = (ct) => ct?.thanhToanTaiQuay != null;

/** Đơn đồng bộ từ sàn (Shopify, Lazada): có kênh bán hoặc mã đơn bên sàn. */
export const laDonSan = (don) => Boolean(don?.kenhBanHang) || coChu(don?.maDonHangKenh);

/** Mã kênh của đơn viết hoa ("LAZADA"); đơn không có kênh bán → "". */
const maKenhCua = (don) => String(don?.kenhBanHang?.maKenh ?? "").trim().toUpperCase();

/**
 * Đơn sàn Lazada: định tuyến theo bảng cấu hình kho (khớp OmnichannelOrderSyncJob.isLazada). Nhận theo mã
 * kênh; chỉ đơn cũ không có kênh bán mới đoán theo số đơn "LZD-".
 */
export const laDonLazada = (don) => {
  if (don?.kenhBanHang) return ["LAZADA"].includes(maKenhCua(don));
  return [don?.soDonHang, don?.maDonHangKenh].some((so) => String(so ?? "").startsWith("LZD-"));
};

/**
 * Đơn sàn Shopee: định tuyến theo bảng cấu hình kho (khớp OmnichannelOrderSyncJob.isShopee). Chỉ nhận theo
 * mã kênh: Shopify và Shopee cùng tiền tố số đơn "SHP-", đoán theo số đơn sẽ khóa đơn Shopify vào kho Shopee.
 */
export const laDonShopee = (don) => ["SHOPEE", "SHOPEE_OFFICIAL"].includes(maKenhCua(don));

/** Đơn sàn Shopify: không có tem vận đơn sàn (người bán tự giao hoặc dùng đơn vị vận chuyển ngoài). */
export const laDonShopify = (don) => maKenhCua(don) === "SHOPIFY";

/** Đơn sàn TikTok Shop / TikTok (hỗ trợ dự phòng tiền tố TTS- cho đơn cũ thiếu thông tin kênh). */
export const laDonTikTok = (don) => {
  if (don?.kenhBanHang) return ["TIKTOK", "TIKTOK_SHOP"].includes(maKenhCua(don));
  return [don?.soDonHang, don?.maDonHangKenh].some((so) => String(so ?? "").startsWith("TTS-"));
};

/** Đơn thuộc 3 sàn Shopee, Lazada, TikTok Shop: gửi sang kho đi thẳng kho hiện tại của đơn, chỉ mở popup khi lỗi. */
export const laDonBaSan = (don) => laDonShopee(don) || laDonLazada(don) || laDonTikTok(don);

/**
 * Luật chặn hiển thị hộp chọn kho thủ công khi bấm Gửi sang kho:
 * Đơn thuộc 3 sàn (Shopee, Lazada, TikTok) đã có `don.khoXuat.id` bị chặn mở popup trừ khi vào luồng lỗi thủ công (`batBuocThuCong = true`).
 */
export const coTheMoHopGuiSangKho = (don, batBuocThuCong = false) => {
  if (!don) return false;
  if (laDonBaSan(don) && Boolean(don?.khoXuat?.id) && !batBuocThuCong) return false;
  return true;
};

/**
 * Chỉ mở popup chọn kho thủ công khi API gửi tự động gặp lỗi:
 * - Mã lỗi DON_SAN_CAN_CHON_KHO_THU_CONG (thiếu hoặc kho xuất ngừng hoạt động)
 * - Lỗi mạng/kết nối hoặc phản hồi lỗi API hệ thống (status null/0, 404, 5xx)
 * Các lỗi nghiệp vụ khác (400, 401, 403, 409 khác...) chỉ báo toast, không mở popup chọn kho.
 */
export const nenMoHopGuiKhoThuCongKhiLoi = ({ maLoi, status } = {}) => {
  if (maLoi === "DON_SAN_CAN_CHON_KHO_THU_CONG") return true;
  if (status == null || status === 0) return true;
  if (status === 404 || status >= 500) return true;
  return false;
};

/** Tên sàn để ghép câu ("Shopify"); thiếu thì "sàn". */
export const tenKenhCua = (don) => String(don?.kenhBanHang?.tenKenh ?? "").trim() || t("sàn");

/** Ghi chú tự sinh khi đồng bộ đơn sàn ("Đơn hàng đồng bộ tự động từ Shopify #…") — trùng mã đơn nên ẩn. */
export const laGhiChuTuSinh = (ghiChu) => lamSachGhiChuDonSan(ghiChu) === "";

/** Đơn Shopee đang ở trạng thái Chờ xác nhận (UNPAID): chỉ xem, chưa gửi sang kho / hủy / in vận đơn. */
export function laChoXacNhanSan(ct) {
  const don = ct?.donBanHang ?? ct;
  const dangNhap = don?.trangThai == null || Number(don.trangThai) === TT.NHAP;
  return dangNhap && Boolean(
    ct?.choXacNhanSan
    || don?.choXacNhanSan
    || (typeof don?.ghiChu === "string" && don.ghiChu.includes("[SHOPEE_CHO_XAC_NHAN]")),
  );
}

/**
 * Lý do sàn hủy đơn, đọc từ `lyDoTuChoi` ("Hủy từ sàn Shopify: customer"). Không phải sàn hủy → null.
 * @returns {{ tenSan: string, ma: string, chu: string } | null} `chu`: lý do tiếng Việt.
 */
export function lyDoSanHuy(lyDoTuChoi) {
  const khop = MAU_SAN_HUY.exec(String(lyDoTuChoi ?? "").trim());
  if (!khop) return null;
  const ma = khop[2].trim().toLowerCase();
  return { tenSan: khop[1].trim(), ma, chu: LY_DO_SAN_HUY[ma] ?? LY_DO_SAN_HUY.other };
}

/**
 * Tách tên dòng của máy chủ "Tên sản phẩm / Màu / Cỡ" (ChiTietDonBanHangMapper.tenHienThi: thiếu phần nào bỏ phần đó).
 * Tách từ phải để tên sản phẩm có " / " vẫn giữ nguyên. Chỉ có một phần sau tên thì không biết là màu hay cỡ:
 * xếp vào màu (dòng hàng không có mã màu nên không vẽ chấm màu).
 */
export function tachTenDong(ten) {
  const phan = String(ten ?? "").split(" / ").map((p) => p.trim());
  if (phan.length >= 3) return { tenSanPham: phan.slice(0, -2).join(" / "), tenMau: phan.at(-2), kichCo: phan.at(-1) };
  if (phan.length === 2) return { tenSanPham: phan[0], tenMau: phan[1], kichCo: "" };
  return { tenSanPham: phan[0] ?? "", tenMau: "", kichCo: "" };
}

/**
 * Dòng chứng từ (bangChungTu.js) từ `chiTiet` của đơn bán: gom theo id sản phẩm khi máy chủ trả `sanPhamId`
 * (máy chủ cũ: theo tên), màu / mã màu / cỡ / ảnh, `nhanBienThe` "Màu / Cỡ", số lượng đặt, đơn giá và thành tiền.
 */
export function dongHangBan(chiTiet, thieuTheoBienThe = null) {
  return (Array.isArray(chiTiet) ? chiTiet : []).filter(Boolean).map((ct, i) => {
    // Máy chủ mới trả sẵn tên gốc, màu, mã màu, cỡ, ảnh; máy chủ cũ chỉ có "Tên / Màu / Cỡ" → tách như trước
    const coTruong = Boolean(ct.tenSanPhamGoc || ct.tenMau || ct.kichCo);
    const ten = coTruong
      ? { tenSanPham: ct.tenSanPhamGoc || tachTenDong(ct.tenSanPham).tenSanPham, tenMau: ct.tenMau || "", kichCo: ct.kichCo || "" }
      : tachTenDong(ct.tenSanPham);
    const soLuong = docSo(ct.soLuongDat);
    const donGia = docSo(ct.donGia);
    return {
      id: ct.id ?? `dong-${i}`,
      khoaNhom: ct.sanPhamId ?? null,
      tenSanPham: ten.tenSanPham || ct.sku || "",
      tenMau: ten.tenMau,
      maMauHex: ct.maMauHex || "",
      kichCo: ten.kichCo,
      anh: ct.anh || null,
      nhanBienThe: nhanMauKichCo(ten),
      sku: ct.sku || "",
      bienTheId: ct.bienTheSanPhamId ?? null,
      // Số còn thiếu của biến thể tại kho xuất (dải cảnh báo thiếu hàng); 0 khi đủ hoặc không có dữ liệu
      thieuTaiKho: (ct.bienTheSanPhamId != null && thieuTheoBienThe?.get(Number(ct.bienTheSanPhamId))) || 0,
      soLuong,
      // Số khách đã trả lại qua các phiếu trả (máy chủ điền ở chi tiết đơn); 0 khi chưa trả
      daTra: ct.soLuongDaTra != null ? docSo(ct.soLuongDaTra) : 0,
      donGia,
      thanhTien: ct.thanhTien != null ? docSo(ct.thanhTien) : soLuong * donGia,
    };
  });
}

/**
 * Tóm tắt khách trả hàng của đơn (`ct`: DonBanHangDetailResponse): các phiếu trả (cũ trước), số đã trả trên tổng số
 * mua, tiền đã hoàn. `null` khi đơn chưa có phiếu trả nào.
 */
export function traHangCuaDon(ct) {
  const phieu = Array.isArray(ct?.phieuTraHangList) ? ct.phieuTraHangList.filter(Boolean) : [];
  if (!phieu.length) return null;
  const dong = Array.isArray(ct?.chiTiet) ? ct.chiTiet.filter(Boolean) : [];
  const soLuongMua = dong.reduce((s, d) => s + docSo(d.soLuongDat), 0);
  const soLuongTra = dong.reduce((s, d) => s + docSo(d.soLuongDaTra), 0);
  return {
    phieu,
    soLuongMua,
    soLuongTra,
    traHet: soLuongMua > 0 && soLuongTra >= soLuongMua,
    daHoan: phieu.reduce((s, p) => s + docSo(p.tongTienHoan), 0),
  };
}

// Câu hệ thống tự ghi vào ghi chú phiếu xuất (NhatHangServiceImpl, PhieuXuatKhoService.taoLaiPhieuXuat), có thể nối
// " - <ghi chú của kho>" phía sau khi xác nhận xuất: bỏ phần câu hệ thống, giữ ghi chú của người
const DAU_GHI_CHU_PHIEU_TU_SINH = [
  /^Phiếu xuất tự động từ đợt nhặt hàng\s+\S+\s*(?:-\s*)?/i,
  /^Tạo lại sau khi phiếu xuất trước bị hủy\s*(?:-\s*)?/i,
];

/**
 * Ghi chú của kho lúc xuất (phần còn lại sau tachGhiChuPhieuXuat, `conLai`), đã bỏ câu hệ thống tự sinh; không còn gì → null.
 */
export function ghiChuKhiXuat(conLai) {
  const dong = String(conLai ?? "")
    .split("\n")
    .map((d) => DAU_GHI_CHU_PHIEU_TU_SINH.reduce((s, mau) => s.replace(mau, ""), d.trim()).trim())
    .filter(Boolean);
  return dong.length ? dong.join("\n") : null;
}

/** Phiếu xuất của đơn, mới nhất trước (id lớn hơn là phiếu tạo sau). */
export function dsPhieuXuat(ct) {
  return [...(Array.isArray(ct?.phieuXuatKhoList) ? ct.phieuXuatKhoList : [])]
    .filter(Boolean)
    .sort((a, b) => docSo(b.id) - docSo(a.id));
}

/** Phiếu xuất còn đang mở của đơn (Nháp = đang đóng gói, Chờ xuất = đã đóng gói), mới nhất. */
export function phieuXuatDangMo(ct) {
  return dsPhieuXuat(ct).find((p) => [TRANG_THAI_PHIEU_XUAT.NHAP, TRANG_THAI_PHIEU_XUAT.CHO_XUAT].includes(Number(p.trangThai))) ?? null;
}

/** Phiếu xuất đã xuất kho gần nhất (theo ngày xuất, không có thì theo id). */
export function phieuDaXuatCuoi(ct) {
  const daXuat = dsPhieuXuat(ct).filter(laDaXuat);
  const moc = (p) => (p.ngayXuat ? new Date(p.ngayXuat).getTime() || 0 : 0);
  return daXuat.sort((a, b) => moc(b) - moc(a) || docSo(b.id) - docSo(a.id))[0] ?? null;
}

/**
 * Tiền của đơn: hiện NGUYÊN 3 số máy chủ trả (không tự cộng). `lechTong` khi tiền hàng + phí ≠ tổng cộng: đơn sàn (tổng
 * theo sàn gồm thuế, phí), hoặc đơn cũ mà xác nhận xuất kho từng ghi đè phí bằng cước thực tế (trước 25/10/2026; nay cước
 * lưu trên phiếu xuất, migration-2026-10-25 khôi phục phí của các đơn tạo tay trước đây).
 * Đơn sàn: tiền hàng = current_subtotal_price của Shopify, có thể khác tổng các dòng
 * (giảm giá, dòng chưa liên kết SKU bị bỏ qua) → `lechDong`, `chenhDong` (số dương).
 */
export function tienDonBan(don, dong, { laSan = false } = {}) {
  const tienHang = docSo(don?.tienHang);
  const phi = docSo(don?.phiVanChuyen);
  const tongCong = docSo(don?.tongCong);
  const tongDong = (Array.isArray(dong) ? dong : []).reduce((s, d) => s + docSo(d?.thanhTien), 0);
  const chenh = tongDong - tienHang;
  return {
    tienHang,
    phi,
    tongCong,
    lechTong: Math.abs(tienHang + phi - tongCong) >= 0.5,
    lechDong: laSan && Array.isArray(dong) && dong.length > 0 && Math.abs(chenh) >= 0.5,
    chenhDong: Math.abs(chenh),
  };
}

/** Câu chú thích dưới Tổng cộng khi tiền hàng + phí ≠ tổng cộng. */
export function cauLechTong({ laSan, tenKenh = t("sàn") }) {
  return laSan
    ? t("Tổng cộng theo {{tenKenh}} (gồm thuế, phí nếu có).", { tenKenh })
    : t("Phí vận chuyển của đơn cũ này từng bị thay bằng cước thực tế lúc xuất kho; tổng cộng là số đã chốt với khách.");
}

/**
 * Lý do khóa "Hủy đơn" theo ĐÚNG thứ tự backend kiểm (DonBanHangService.cancel); hủy được thì "".
 * 1. Đã xuất kho / hoàn thành / hoàn trả. 2. Có phiếu xuất đã xuất. 3. Đơn trong phiếu nhặt còn hoạt động.
 * 4. Chờ đóng gói / chờ xuất kho (phiếu xuất tạo tay, không qua phiếu nhặt).
 */
export function lyDoKhoaHuy(ct) {
  const tt = Number(ct?.donBanHang?.trangThai);
  if ([TT.DA_XUAT_KHO, TT.HOAN_THANH, TT.BI_HOAN_TRA].includes(tt)) {
    return t("Đơn đã xuất kho, hoàn thành hoặc đã hoàn trả, không thể hủy");
  }
  // Backend chỉ kiểm phiếu xuất ở mã 3 (existsByDonBanHangIdAndTrangThai(id, DA_XUAT))
  if (dsPhieuXuat(ct).some((p) => Number(p.trangThai) === TRANG_THAI_PHIEU_XUAT.DA_XUAT)) {
    return t("Đơn đã có phiếu xuất hoàn thành, không thể hủy");
  }
  const pl = String(ct?.maPickList ?? "").trim();
  const coPhieuNhat = ct?.phieuNhatHangId != null || Boolean(pl);
  if (coPhieuNhat && (ct?.trangThaiPhieuNhat == null || PHIEU_NHAT_KHOA_DON.includes(ct.trangThaiPhieuNhat))) {
    return t("Đơn đang nằm trong phiếu nhặt hàng{{maPhieu}} nên không thể hủy.", { maPhieu: pl ? ` ${pl}` : "" });
  }
  if (tt === TT.CHO_DONG_GOI || tt === TT.DA_DONG_GOI) {
    return t("Đơn đang ở khâu {{khau}} nên không thể hủy. Vui lòng liên hệ kho.", { khau: tt === TT.CHO_DONG_GOI ? t("chờ đóng gói") : t("chờ xuất kho") });
  }
  return "";
}

/**
 * Nút và mục menu theo vai trò × trạng thái (khớp @RequireAuth của DonBanHangController và PhieuXuatKhoController):
 * - `laBan` (quản trị viên, nhân viên bán hàng): in hóa đơn (ẩn khi Đã hủy), gửi sang kho (Nháp), hủy (⋯), đã giao
 *   (Đã xuất kho), ghi nhận hoàn trả (⋯, Đã xuất một phần / Đã xuất kho).
 * - `laKho` (quản trị viên, quản lý kho, nhân viên kho): đóng gói (Chờ đóng gói), xuất kho (Chờ xuất kho, có phiếu
 *   chờ xuất), tạo lại phiếu xuất (Chờ nhặt hàng / Đã xuất một phần, phiếu nhặt Đã nhặt, không còn phiếu xuất mở).
 * Đơn tại quầy (tạo thẳng ở Hoàn thành) không có hủy.
 */
export function thaoTacDonBan(ct, { laBan = false, laKho = false, laQuanLyKhoTong = false } = {}) {
  const tt = Number(ct?.donBanHang?.trangThai);
  const laPos = laDonTaiQuay(ct);
  const laShopify = laDonShopify(ct?.donBanHang);
  const coTheGuiKhoShopify = laShopify && (laQuanLyKhoTong || Boolean(ct?.coTheGuiSangKho));
  const choXacNhanSan = laChoXacNhanSan(ct);
  const pxMo = phieuXuatDangMo(ct);
  const daNhat = ct?.trangThaiPhieuNhat === "da_nhat";
  const menuHuy = laBan && !laPos && !choXacNhanSan && [TT.NHAP, TT.CHO_NHAT_HANG, TT.CHO_DONG_GOI, TT.DA_DONG_GOI, TT.DA_XUAT_MOT_PHAN].includes(tt);
  return {
    coIn: laBan && tt !== TT.DA_HUY,
    menuHoanTra: laBan && (tt === TT.DA_XUAT_MOT_PHAN || tt === TT.DA_XUAT_KHO),
    menuHuy,
    lyDoKhoaHuy: menuHuy ? lyDoKhoaHuy(ct) : "",
    nutGuiKho: tt === TT.NHAP && !choXacNhanSan && (laBan || coTheGuiKhoShopify),
    nutDaGiao: laBan && tt === TT.DA_XUAT_KHO,
    nutDongGoi: laKho && tt === TT.CHO_DONG_GOI,
    nutXuat: laKho && tt === TT.DA_DONG_GOI && Boolean(pxMo),
    nutTaoLai: laKho && (tt === TT.CHO_NHAT_HANG || tt === TT.DA_XUAT_MOT_PHAN) && daNhat && !pxMo,
    pxMo,
  };
}

const NHAN_BUOC = [t("Tạo đơn"), t("Gửi kho"), t("Nhặt hàng"), t("Đóng gói"), t("Xuất kho"), t("Giao hàng")];
// Bước đang làm theo trạng thái đơn (chỉ số trong NHAN_BUOC); Hoàn thành = mọi bước xong
const BUOC_DANG = { [TT.NHAP]: 1, [TT.CHO_NHAT_HANG]: 2, [TT.CHO_DONG_GOI]: 3, [TT.DA_DONG_GOI]: 4, [TT.DA_XUAT_MOT_PHAN]: 4, [TT.DA_XUAT_KHO]: 5, [TT.HOAN_THANH]: 6 };
const BUOC_DONG_GOI = 3;
const BUOC_NHAT = 2;
const BUOC_XUAT = 4;
const BUOC_GIAO = 5;

/**
 * Các bước tiến trình (TienTrinhChungTu): Tạo đơn → Gửi kho → Nhặt hàng → Đóng gói → Xuất kho → Giao hàng.
 * - Đơn tại quầy: không có tiến trình.
 * - Đã hủy: không có lịch sử thao tác nên chỉ đặt bước dừng khi dữ liệu cho biết — sàn hủy lúc đã có phiếu xuất (bị
 *   thu hồi) → Đóng gói; sàn hủy lúc đơn trong phiếu nhặt → Nhặt hàng; còn lại (hủy lúc Nháp / Chờ nhặt) ẩn tiến trình.
 * - Bị hoàn trả: mọi bước xong, bước cuối "Bị hoàn trả". Trạng thái lạ: không có tiến trình.
 */
export function buocDonBan(ct) {
  const don = ct?.donBanHang;
  if (!don || laDonTaiQuay(ct)) return [];
  const tt = Number(don.trangThai);
  const tenKenh = tenKenhCua(don);
  const pxXuat = phieuDaXuatCuoi(ct);

  let dung = -1;
  if (tt === TT.DA_HUY) {
    const sanHuy = lyDoSanHuy(don.lyDoTuChoi);
    if (sanHuy && dsPhieuXuat(ct).some((p) => Number(p.trangThai) === TRANG_THAI_PHIEU_XUAT.DA_HUY)) dung = BUOC_DONG_GOI;
    else if (sanHuy && coChu(ct.maPickList)) dung = BUOC_NHAT;
    else return [];
  } else if (tt !== TT.BI_HOAN_TRA && BUOC_DANG[tt] == null) {
    return [];
  }

  return NHAN_BUOC.map((nhan, i) => {
    const b = { ma: `b${i}`, nhan, trangThai: "chua" };
    if (tt === TT.DA_HUY) {
      b.trangThai = i < dung ? "xong" : i === dung ? "dung" : "chua";
      if (i === dung) {
        b.nhan = t("Đã hủy");
        b.phu = t("{{tenKenh}} hủy đơn", { tenKenh });
      }
    } else if (tt === TT.BI_HOAN_TRA) {
      b.trangThai = i < BUOC_GIAO ? "xong" : "dung";
      if (i === BUOC_GIAO) {
        b.nhan = t("Bị hoàn trả");
        b.phu = t("Khách trả lại");
      }
    } else {
      const d = BUOC_DANG[tt];
      b.trangThai = i < d ? "xong" : i === d ? "dangLam" : "chua";
    }
    if (i === 0) {
      b.ngay = don.ngayTao ?? don.ngayDatHang ?? null;
      b.coGio = true;
    }
    if (i === BUOC_XUAT && tt === TT.DA_XUAT_MOT_PHAN) b.phu = t("Còn phần chưa xuất");
    else if (i === BUOC_XUAT && b.trangThai === "xong" && pxXuat?.ngayXuat) {
      b.ngay = pxXuat.ngayXuat;
      b.coGio = true;
    }
    if (i === BUOC_GIAO && tt === TT.HOAN_THANH) b.phu = t("Khách đã nhận");
    return b;
  });
}

/**
 * Kho xuất đang thiếu hàng cho đơn Chờ nhặt hàng (máy chủ tính lúc tải chi tiết, `ct.thieuTonKhoXuat`); null khi kho đủ.
 * `{ khoId, tenKho, dotKiemKe, dong: [{ bienTheId, tenSanPham, nhanBienThe, sku, can, con, thieu }], thieuTheoBienThe }`
 * — tên, biến thể lấy từ dòng hàng của đơn (cộng các dòng trùng biến thể như máy chủ). `thieuTheoBienThe`: Map bienTheId → số thiếu.
 */
export function thieuTonDonBan(ct) {
  const tt = ct?.thieuTonKhoXuat;
  if (!tt || Number(ct?.donBanHang?.trangThai) !== TT.CHO_NHAT_HANG) return null;
  const dotKiemKe = String(tt.dotKiemKeToanKho ?? "").trim() || null;
  const dongDon = dongHangBan(ct?.chiTiet);
  const dong = (Array.isArray(tt.dong) ? tt.dong : [])
    .filter((d) => d && docSo(d.soLuongThieu) > 0)
    .map((d) => {
      const goc = dongDon.find((x) => x.bienTheId != null && Number(x.bienTheId) === Number(d.bienTheId));
      return {
        bienTheId: Number(d.bienTheId),
        tenSanPham: goc?.tenSanPham || d.maSku || "",
        nhanBienThe: goc?.nhanBienThe || "",
        sku: d.maSku || goc?.sku || "",
        can: docSo(d.soLuongCan),
        con: docSo(d.tonKhaDung),
        thieu: docSo(d.soLuongThieu),
      };
    });
  if (!dotKiemKe && !dong.length) return null;
  return {
    khoId: tt.khoId ?? null,
    tenKho: tt.tenKho || ct?.donBanHang?.khoXuat?.tenKho || t("kho xuất"),
    dotKiemKe,
    dong,
    thieuTheoBienThe: new Map(dong.map((d) => [d.bienTheId, d.thieu])),
  };
}

/**
 * Đường dẫn Lập phiếu chuyển kho điền sẵn kho nhận là kho xuất của đơn; thiếu đúng một biến thể thì điền luôn
 * sản phẩm và số thiếu (màn Lập phiếu chỉ nhận một dòng đề xuất qua đường dẫn). Kho xuất để màn Lập phiếu tự chọn.
 */
export function duongDanChuyenKhoBu(thieu) {
  if (!thieu?.khoId) return "/transfer-tickets/create";
  const ts = new URLSearchParams({ khoNhapId: String(thieu.khoId) });
  if (thieu.dong.length === 1) {
    ts.set("bienTheId", String(thieu.dong[0].bienTheId));
    ts.set("soLuong", String(Math.ceil(thieu.dong[0].thieu)));
  }
  return `/transfer-tickets/create?${ts.toString()}`;
}

/**
 * Các dòng thông báo trong khối (chỉ khi có việc phải biết) `{ ma, tone, chu, lienKet? }`; `lienKet: "donChoXuat"` →
 * nút "Mở Đơn chờ nhặt hàng" (chỉ vai trò kho). `tenKho`: kho xuất của đơn. Câu theo bản demo đã chốt.
 */
export function thongBaoDonBan(ct, { laBan = false, laKho = false, laQuanLyKhoTong = false } = {}) {
  const don = ct?.donBanHang;
  if (!don) return [];
  const tt = Number(don.trangThai);
  const ds = [];
  const them = (ma, tone, chu, lienKet) => ds.push({ ma, tone, chu, lienKet: lienKet ?? null });
  const tenKho = don.khoXuat?.tenKho || t("kho xuất");
  const laSan = laDonSan(don);
  const laShopify = laDonShopify(don);
  const coTheDieuTiet = laBan || (laShopify && (laQuanLyKhoTong || Boolean(ct?.coTheGuiSangKho)));
  const tenKenh = tenKenhCua(don);
  const pl = String(ct.maPickList ?? "").trim();
  const daNhat = ct.trangThaiPhieuNhat === "da_nhat";

  if (laDonTaiQuay(ct)) {
    them("taiQuay", "neutral", t("Đã thu tiền và trừ tồn ở {{tenKho}} ngay lúc bán.", { tenKho }));
  } else if (tt === TT.NHAP) {
    if (laChoXacNhanSan(ct)) {
      them(
        "choXacNhanSan",
        "warn",
        t("Đơn {{tenKenh}} đang ở trạng thái Chờ xác nhận nên chỉ xem được. Hệ thống sẽ mở Gửi sang kho khi sàn chuyển Chờ lấy hàng (Chưa xử lý).", { tenKenh }),
      );
    } else if (!coTheDieuTiet) them("nhap", "neutral", t("Đơn nháp, bán hàng chưa gửi sang kho."));
    else if (laDonBaSan(don)) them("nhap", "info", t("Đơn {{tenKenh}} được định tuyến về {{tenKho}}. Bấm Gửi sang kho để chuyển thẳng sang kho này.", { tenKenh, tenKho }));
    else if (laSan) them("nhap", "info", t("Đơn {{tenKenh}} tự về {{tenKho}}. Chọn kho gần khách rồi gửi sang kho.", { tenKenh, tenKho }));
    else them("nhap", "info", t("Đơn nháp đã trừ vào tồn có thể bán của {{tenKho}}, chưa giữ lô. Gửi sang kho để kho bắt đầu nhặt hàng.", { tenKho }));

    if (coTheDieuTiet && laShopify) {
      if (ct?.tenKhoDeXuat) {
        const laPickup = ["PICK_UP", "PICKUP"].includes(String(ct?.phuongThucGiaoSan ?? "").toUpperCase());
        const phuongThuc = laPickup ? t(" · Khách chọn nhận tại cửa hàng") : "";
        them("shopifyGoiY", "info", t("Shopify gợi ý xuất từ {{tenKho}}{{phuongThuc}}.", { tenKho: ct.tenKhoDeXuat, phuongThuc }));
      }
      if (ct?.tachNhieuKhoSan) {
        them("shopifyTachKho", "warn", t("Đơn Shopify đang tách từ nhiều điểm giao nhận trên sàn. Khi điều tiết về một kho, hệ thống tự chuyển vị trí xử lý trên Shopify."));
      }
    }
  } else if (tt === TT.CHO_NHAT_HANG && !pl) {
    // Kho xuất đang thiếu hàng: dải thiếu hàng (DaiThieuTonKhoXuat) thay cho dòng "chờ kho gom", có sẵn nút mở Đơn chờ nhặt hàng
    if (!thieuTonDonBan(ct)) {
      them("choGom", "neutral", t("Đơn đang ở Đơn chờ nhặt hàng của {{tenKho}}, chờ kho gom vào phiếu nhặt hàng.", { tenKho }), laKho ? "donChoXuat" : null);
    }
  } else if (tt === TT.CHO_NHAT_HANG && daNhat) {
    const px = dsPhieuXuat(ct).find((p) => Number(p.trangThai) === TRANG_THAI_PHIEU_XUAT.DA_HUY);
    const soPx = px?.soPhieuXuat ? t("Phiếu xuất {{soPhieuXuat}}", { soPhieuXuat: px.soPhieuXuat }) : t("Phiếu xuất");
    them(
      "pxHuy",
      "warn",
      laKho
        ? t("{{soPx}} đã bị hủy sau khi nhặt xong. Tạo lại phiếu xuất để dùng lại lô đã nhặt rồi đóng gói lại.", { soPx })
        : t("{{soPx}} đã bị hủy sau khi nhặt xong. Kho cần tạo lại phiếu xuất để giao tiếp đơn.", { soPx }),
    );
  } else if (tt === TT.DA_XUAT_MOT_PHAN) {
    if (daNhat) {
      them(
        "conLai",
        "warn",
        laKho
          ? t("Đơn còn phần chưa xuất. Tạo lại phiếu xuất để xuất nốt bằng lô đã nhặt.")
          : t("Đơn còn phần chưa xuất. Kho cần tạo lại phiếu xuất cho phần còn lại."),
      );
    } else {
      them("conLai", "neutral", t("Đơn còn phần chưa xuất, đang ở Đơn chờ nhặt hàng của {{tenKho}}.", { tenKho }));
    }
  } else if (tt === TT.DA_HUY) {
    const sanHuy = lyDoSanHuy(don.lyDoTuChoi);
    if (sanHuy) {
      const pxThuHoi = dsPhieuXuat(ct).find((p) => Number(p.trangThai) === TRANG_THAI_PHIEU_XUAT.DA_HUY);
      const thuHoi = pxThuHoi?.soPhieuXuat ? t(" Phiếu xuất {{soPhieuXuat}} đã được thu hồi.", { soPhieuXuat: pxThuHoi.soPhieuXuat }) : "";
      them("sanHuy", "neutral", t("{{tenSan}} đã hủy đơn, lý do: {{chu}}.{{thuHoi}}", { tenSan: sanHuy.tenSan, chu: sanHuy.chu, thuHoi }));
      // Phiếu nhặt chỉ còn đơn bị hủy thì máy chủ chuyển phiếu sang da_huy nhưng vẫn sinh lệnh cất hàng về kệ
      if (laKho && pl && ["dang_nhat", "da_nhat", "da_huy"].includes(ct.trangThaiPhieuNhat)) {
        them("hoanKe", "warn", t("Hàng đã lấy cho đơn này cần cất về khu hoàn kệ theo phiếu nhặt {{pl}}.", { pl }));
      }
    } else {
      them("daHuy", "neutral", t("Đơn đã hủy. Số hàng của đơn đã trả về tồn có thể bán."));
    }
  } else if (tt === TT.BI_HOAN_TRA) {
    them("hoanTra", "warn", t("Khách đã trả lại hàng. Hàng chưa vào lại tồn kho."));
  }
  return ds;
}

/** Câu thông báo khi tiền hàng của đơn sàn khác tổng các dòng. */
export function cauLechDong({ tenKenh = t("sàn"), chenh }) {
  return t("Tiền hàng lấy theo {{tenKenh}}, khác tổng các dòng {{chenh}} ₫ (giảm giá trên {{tenKenh}} hoặc dòng chưa liên kết SKU).", { tenKenh, chenh: soVN(chenh) });
}

/**
 * Hệ quả của "Hủy đơn" (hiện trong hộp xác nhận), đúng việc backend làm: trả hàng về tồn có thể bán; đơn sàn: gửi yêu
 * cầu hủy sang sàn sau khi lưu, lỗi thì đơn vẫn hủy ở FCentric, không tự hoàn tiền.
 */
export function hauQuaHuy(ct) {
  const don = ct?.donBanHang;
  const tenKho = don?.khoXuat?.tenKho || t("kho xuất");
  const ds = [t("Trả số hàng của đơn về tồn có thể bán của {{tenKho}}.", { tenKho })];
  if (laDonSan(don)) {
    const tenKenh = tenKenhCua(don);
    ds.push(t("Gửi yêu cầu hủy sang {{tenKenh}} sau khi lưu. Nếu {{tenKenh}} báo lỗi, đơn vẫn hủy ở FCentric.", { tenKenh }));
    if (don?.trangThaiThanhToan === "da_thanh_toan") ds.push(t("Không tự hoàn tiền cho khách: hoàn tiền trên {{tenKenh}}.", { tenKenh }));
  }
  return ds;
}

/**
 * Phần thanh toán cạnh tổng tiền:
 * - Đơn tại quầy: "Đã thanh toán", phương thức (`phuongThuc` đã dịch) và giờ thu (`ngayThu`), `laTienMat` → có Khách đưa /
 *   Tiền thừa. Trả kết hợp (QR payOS kèm tiền mặt khách trả trước): `ketHop` = { tienMat, qr }.
 * - Đơn sàn: trạng thái chụp lúc đồng bộ (`maTrangThai` da_thanh_toan / chua_thanh_toan).
 * - Đơn bán thường (chỉ còn đơn cũ): trạng thái lưu trên đơn; trống là chưa theo dõi, kèm câu trung tính.
 */
export function thanhToanDonBan(ct) {
  const don = ct?.donBanHang;
  const ttq = ct?.thanhToanTaiQuay;
  if (ttq) {
    const ma = String(ttq.phuongThuc ?? "").trim().toUpperCase();
    const tienMat = Number(ttq.tienMatTruoc) > 0 ? Number(ttq.tienMatTruoc) : 0;
    const tong = Number(ttq.soTienThu) || 0;
    return {
      maTrangThai: "da_thanh_toan",
      phuongThuc: tienMat > 0 ? t("Tiền mặt + QR payOS") : PHUONG_THUC_TAI_QUAY[ma] ?? (ttq.phuongThuc || "—"),
      ngayThu: ttq.ngayThu ?? null,
      laTienMat: ma === "CASH",
      ketHop: tienMat > 0 ? { tienMat, qr: Math.max(tong - tienMat, 0) } : null,
      chu: null,
    };
  }
  if (laDonSan(don)) {
    return {
      maTrangThai: don?.trangThaiThanhToan === "da_thanh_toan" ? "da_thanh_toan" : "chua_thanh_toan",
      chu: t("Theo {{tenKenh}} lúc đồng bộ đơn.", { tenKenh: tenKenhCua(don) }),
    };
  }
  const maTrangThai = don?.trangThaiThanhToan || null;
  return { maTrangThai, chu: maTrangThai ? null : t("Hệ thống không theo dõi thanh toán của đơn này.") };
}
