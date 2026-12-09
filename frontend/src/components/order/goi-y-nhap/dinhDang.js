// Định dạng số, ngày và câu hiện ra ở màn Gợi ý nhập hàng.
import { t } from "@/i18n";
import { TEN_TINH_TRANG } from "@/constants/goiYNhapHang";
import { TINH_TRANG, leadTime, soNgayConBan, tinhTrang, tonBanDuoc } from "./goiYNhap";

const SO = new Intl.NumberFormat("vi-VN");
const SO_1 = new Intl.NumberFormat("vi-VN", { maximumFractionDigits: 1 });
const SO_2 = new Intl.NumberFormat("vi-VN", { maximumFractionDigits: 2 });

/** "1.234" */
/** Số âm dùng dấu trừ "−" (U+2212) như quy ước tiền và số của hệ thống. */
export const soVN = (n) => SO.format(Math.round(Number(n) || 0)).replace("-", "−");
/** "6,2" — tối đa một chữ số lẻ */
export const so1 = (n) => SO_1.format(Number(n) || 0);
/** "0,57" — tối đa hai chữ số lẻ, như máy chủ trả số bán mỗi ngày */
export const so2 = (n) => SO_2.format(Number(n) || 0);
/** Số bán mỗi ngày: dưới 1 cái giữ hai số lẻ (0,03 không thành 0), còn lại một số lẻ. */
export const soBan = (n) => (Math.abs(Number(n) || 0) < 1 ? so2(n) : so1(n));
/** Số ngày: dưới 10 ngày giữ một số lẻ ("2,9"), từ 10 làm tròn ("16"). */
export const soNgay = (d) => (Number(d) < 10 ? so1(d) : soVN(d));
/** yyyy-MM-dd → dd/MM/yyyy (không qua Date để khỏi lệch múi giờ). */
export function ngayVN(iso) {
  const m = /^(\d{4})-(\d{2})-(\d{2})/.exec(String(iso ?? ""));
  return m ? `${m[3]}/${m[2]}/${m[1]}` : "—";
}
/** yyyy-MM-dd → dd/MM, cho các mốc gần trong hộp giải thích. */
export function ngayNgan(iso) {
  const m = /^(\d{4})-(\d{2})-(\d{2})/.exec(String(iso ?? ""));
  return m ? `${m[3]}/${m[2]}` : "—";
}

/** Giờ tính số liệu (HH:mm theo giờ Việt Nam) từ chuỗi Instant của máy chủ. */
export function gioTinh(instant) {
  const d = instant ? new Date(instant) : null;
  if (!d || Number.isNaN(d.getTime())) return "";
  return new Intl.DateTimeFormat("vi-VN", { timeZone: "Asia/Ho_Chi_Minh", hour: "2-digit", minute: "2-digit", hour12: false }).format(d);
}

/** Dòng phụ dưới tên tình trạng. */
export function cauPhuTinhTrang(it, soNgayQuanSat) {
  const ma = tinhTrang(it);
  const d = soNgayConBan(it);
  const khongBan = t("không bán {{n}} ngày qua", { n: soNgayQuanSat });
  switch (ma) {
    case TINH_TRANG.HET_HANG:
      // Chưa có đơn nào đang giao: đây là thời gian giao nếu đặt, không phải hàng đang trên đường
      return t("giao hàng ~{{n}} ngày", { n: so1(leadTime(it).lAvg) });
    case TINH_TRANG.THIEU_HANG:
      return t("đủ ~{{n}} ngày, giao hàng ~{{l}} ngày", { n: soNgay(d), l: so1(leadTime(it).lAvg) });
    case TINH_TRANG.SAP_HET:
      return d === null ? "" : t("đủ ~{{n}} ngày", { n: soNgay(d) });
    case TINH_TRANG.DANG_VE:
      return t("hết tại kho, {{n}} cái đang về", { n: soVN(it.incoming) });
    case TINH_TRANG.HET_KHONG_BAN:
      return khongBan;
    case TINH_TRANG.TON_LAU:
      // Tồn lâu mà không có sức bán: máy chủ xếp tồn lâu khi 30 ngày không bán (DssPolicyEngine deadStock), nên ghi
      // số ngày lớn hơn trong hai mốc (số ngày tính sức bán có thể ngắn hơn 30)
      if (d === null) return t("không bán {{n}} ngày qua", { n: Math.max(Number(soNgayQuanSat) || 0, 30) });
      // Xếp tồn lâu vì 30 ngày không bán (số ngày còn bán chưa tới 60) thì nói đúng lý do đó
      if (it.deadStock && d <= 60) return t("không bán {{n}} ngày qua", { n: 30 });
      return t("đủ ~{{n}} ngày", { n: soNgay(d) });
    case TINH_TRANG.NGUNG_NHAP:
      if (Number(it.excessStock) > 0) return t("dư ~{{n}} cái, nên xả bớt", { n: soVN(it.excessStock) });
      if (tonBanDuoc(it) <= 0) return t("hết tại kho");
      return d === null ? khongBan : t("đủ ~{{n}} ngày", { n: soNgay(d) });
    default:
      if (d === null) return khongBan;
      return d >= 60 ? t("đủ trên 60 ngày") : t("đủ ~{{n}} ngày", { n: soNgay(d) });
  }
}

export function tenTinhTrang(it) {
  return t(TEN_TINH_TRANG[tinhTrang(it)]);
}

/** Câu lỗi của ô Số đặt theo mã lỗi của docSoDat. */
export function cauLoiSoDat(loi) {
  if (!loi) return "";
  if (loi === "trong") return t("Nhập số đặt");
  if (loi === "quaLon") return t("Tối đa 99.999 cái");
  return t("Nhập số nguyên từ 1");
}
