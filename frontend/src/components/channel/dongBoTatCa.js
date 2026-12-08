import { toast } from "@/lib/thongBaoNhanh";
import { kenhBanHangService } from "@/services/kenhBanHangService";
import { getApiErrorMessage } from "@/utils/apiError";
import { formatNumber } from "@/utils/formatters";
import { SAN_BAN_HANG } from "@/constants/channel";
import { docBoNho, ghiBoNho, maBoNhoKenh, ngheBoNho } from "./boNhoDongBo";
import { DB_TRANG_THAI } from "./tienDoDongBo";
import { taiLaiKenhDaKetNoi } from "./kenhDaKetNoi";
import { t } from "@/i18n";

/**
 * Đợt "Đồng bộ tất cả" dùng chung cho cả khung quản trị: nút ở trang Kênh bán hàng, nút ⟳ trên menu trái và khối tiến độ
 * góc dưới phải cùng đọc một đợt. Chỉ một vòng hỏi máy chủ và chỉ báo kết quả một lần, dù bao nhiêu chỗ đang hiện.
 *
 * - Bắt đầu: POST /dong-bo-tat-ca (máy chủ chạy nền từng sàn, bỏ qua sàn đang tạm ngưng tự động, sàn đang chạy thì
 *   dùng lại đợt đó). Đợt của từng sàn ghi vào `boNhoDongBo` để dòng sàn ở trang Kênh bán hàng tự hỏi tiến độ riêng.
 * - Trong lúc chạy: hỏi GET /dong-bo-ngay/tat-ca mỗi 1,5 giây. Mọi con số trên khối tiến độ lấy từ ảnh chụp máy chủ trả
 *   về (bước, số đã xử lý / tổng, SKU lỗi, đơn mới), không tự suy ra.
 * - Đếm số sàn đã xong chỉ theo các đợt của lần bấm này (mã đợt máy chủ trả về), không lẫn đợt cũ hay đợt một sàn tự
 *   chạy từ trang của sàn đó.
 * - Tải lại trang giữa chừng: đọc lại đợt đã lưu trong tab, hỏi máy chủ một lần để bắt nhịp.
 * - Nút ⟳ trên menu: đếm ngược 3 giây (bấm Hủy được) rồi mới gửi lệnh, nên bấm nhầm không đẩy tồn.
 */

// Đợt đang theo dõi, giữ trong tab để tải lại trang giữa chừng vẫn đếm tiếp được
const KHOA_LUU = "fc-dong-bo-tat-ca";
// Đợt lưu quá lâu (rời trang rồi quay lại sau) thì thôi, không báo kết quả muộn
const HAN_LUU_MS = 30 * 60 * 1000;
const CHU_KY_HOI_MS = 1500;
export const GIAY_CHO = 3;
// Cùng câu với useDongBoNgay khi máy chủ khởi động lại giữa đợt
const LY_DO_MAT_THEO_DOI =
  t("Không còn theo dõi được đợt này vì máy chủ vừa khởi động lại. SKU đã đẩy vẫn được lưu, bấm Đồng bộ lại để chạy tiếp.");

const maKenh = (ma) => String(ma || "").trim().toUpperCase();

/** Sàn theo mã kênh ("SHOPEE_OFFICIAL" → Shopee): tên để ghi trong thông báo, đường dẫn trang của sàn. */
const SAN_THEO_MA = Object.fromEntries(SAN_BAN_HANG.map((san) => [maKenh(san.maKenh), san]));
export const sanTheoMa = (ma) => SAN_THEO_MA[maKenh(ma)] ?? null;
export const tenKenh = (ma) => sanTheoMa(ma)?.ten ?? maKenh(ma);

const tongLoiSku = (p) => (Number(p?.soLoi) || 0) + (Number(p?.soLoiCapNhat) || 0);

/**
 * Ảnh chụp mới hơn trong hai ảnh của cùng một đợt: đợt đã kết thúc thắng đợt đang chạy, còn lại lấy ảnh có thời gian đã
 * chạy (đồng hồ máy chủ) lớn hơn. Ảnh của đợt khác `maPhien` thì bỏ.
 */
export function anhMoiHon(a, b, maPhien) {
  const hopA = a?.maPhien === maPhien ? a : null;
  const hopB = b?.maPhien === maPhien ? b : null;
  if (!hopA) return hopB;
  if (!hopB) return hopA;
  const xongA = hopA.trangThai !== DB_TRANG_THAI.DANG_CHAY;
  const xongB = hopB.trangThai !== DB_TRANG_THAI.DANG_CHAY;
  if (xongA !== xongB) return xongA ? hopA : hopB;
  return (Number(hopB.daChayMs) || 0) > (Number(hopA.daChayMs) || 0) ? hopB : hopA;
}

/**
 * Tóm tắt kết quả một đợt đã xong, chỉ từ ảnh chụp máy chủ.
 * `dsKetQua`: [[maKenh, phien]]; `loiNgay`: { maKenh: lyDo } các sàn máy chủ không khởi chạy được; `boQua`: mã sàn tạm ngưng.
 * Trả { loai: ok | canh | loi | dung, tieuDe, moTa, cau } — `cau` là một câu gộp cho thông báo nhanh.
 */
export function tomTatKetQua(dsKetQua, loiNgay = {}, boQua = []) {
  const tong = dsKetQua.length;
  const khongBatDau = dsKetQua.filter(([ma]) => ma in loiNgay).map(([ma]) => tenKenh(ma));
  const loi = dsKetQua.filter(([ma, p]) => !(ma in loiNgay) && p?.trangThai === DB_TRANG_THAI.LOI).map(([ma]) => tenKenh(ma));
  const daDung = dsKetQua.filter(([, p]) => p?.trangThai === DB_TRANG_THAI.DA_DUNG).map(([ma]) => tenKenh(ma));
  const coLoiSku = dsKetQua
    .filter(([, p]) => p?.trangThai === DB_TRANG_THAI.XONG && tongLoiSku(p) > 0)
    .map(([ma, p]) => t("{{ten}} có {{soLoi}} SKU lỗi", { ten: tenKenh(ma), soLoi: formatNumber(tongLoiSku(p)), count: tongLoiSku(p) }));
  const chiTiet = [
    khongBatDau.length ? t("{{dsTen}} không bắt đầu được", { dsTen: khongBatDau.join(", ") }) : null,
    loi.length ? t("{{dsTen}} dừng giữa chừng", { dsTen: loi.join(", ") }) : null,
    daDung.length ? t("{{dsTen}} đã dừng", { dsTen: daDung.join(", ") }) : null,
    ...coLoiSku,
  ]
    .filter(Boolean)
    .join("; ");
  const hong = khongBatDau.length + loi.length + daDung.length;

  if (loi.length || khongBatDau.length) {
    const tieuDe = t("Đồng bộ xong {{xong}}/{{tong}} kênh", { xong: tong - hong, tong });
    return { loai: "loi", tieuDe, moTa: `${chiTiet}.`, cau: t("Đồng bộ xong {{xong}}/{{tong}} kênh. {{chiTiet}}.", { xong: tong - hong, tong, chiTiet }) };
  }
  if (daDung.length) {
    // Người dùng tự bấm Dừng: không phải lỗi; sàn đã xong mà còn SKU lỗi thì vẫn là việc cần xử lý (màu vàng, có chấm nhắc)
    const xong = tong - daDung.length;
    return {
      loai: coLoiSku.length ? "canh" : "dung",
      tieuDe: t("Đã dừng đồng bộ"),
      moTa: coLoiSku.length
        ? `${chiTiet}.`
        : xong > 0
          ? t("{{xong}}/{{tong}} kênh đã xong trước khi dừng. SKU đã đẩy vẫn giữ trên sàn.", { xong, tong })
          : t("SKU đã đẩy vẫn giữ trên sàn."),
      cau: t("Đồng bộ xong {{xong}}/{{tong}} kênh. {{chiTiet}}.", { xong, tong, chiTiet }),
    };
  }
  if (coLoiSku.length) {
    return {
      loai: "canh",
      tieuDe: t("Đã đồng bộ xong {{count}} kênh", { count: tong }),
      moTa: `${chiTiet}.`,
      cau: t("Đã đồng bộ xong {{count}} kênh. {{chiTiet}}.", { count: tong, chiTiet }),
    };
  }
  // Đơn mới: chỉ cộng các sàn máy chủ có báo số (null = chưa lấy đơn / bỏ bước lấy đơn)
  const dsDon = dsKetQua.map(([, p]) => p?.soDonMoi).filter((so) => so != null);
  const donMoi = dsDon.reduce((s, so) => s + (Number(so) || 0), 0);
  const phan = [
    dsDon.length ? (donMoi > 0 ? t("{{so}} đơn mới", { count: donMoi, so: formatNumber(donMoi) }) : t("Không có đơn mới")) : null,
    boQua.length ? t("Bỏ qua {{dsTen}} đang tạm ngưng tự động", { dsTen: boQua.map(tenKenh).join(", ") }) : null,
  ].filter(Boolean);
  return {
    loai: "ok",
    tieuDe: t("Đã đồng bộ xong {{count}} kênh bán hàng", { count: tong }),
    moTa: phan.join(" · "),
    cau: t("Đã đồng bộ xong tất cả {{count}} kênh bán hàng.", { count: tong }),
  };
}

// ── Trạng thái dùng chung ──

const BAN_DAU = Object.freeze({
  userId: null,
  /** { userId, phienTheoKenh: { MA: maPhien }, loiNgay: { MA: lyDo }, boQua: [MA], batDauLuc, nguon, batLai? } */
  dot: null,
  /** Ảnh chụp mới nhất máy chủ trả về cho từng sàn của đợt */
  anh: {},
  dangGui: false,
  /** Đếm ngược trước khi gửi lệnh: { batDau, het } (mốc giờ máy) */
  cho: null,
  /** Khối góc dưới phải: null (ẩn) | { thuGon } */
  khoi: null,
  /** Đang hỏi lại "Dừng các kênh đang chạy?" trong khối */
  hoiDung: false,
  dangDung: false,
  /** Đợt vừa xong: { dsKenh: [{ ma, phien, loiNgay }], boQua, tom } */
  ketQua: null,
  /** Kết quả có lỗi mà người dùng chưa xem (đã đóng khối): "loi" | "canh" */
  chuaXem: null,
});

let trangThai = BAN_DAU;
const nguoiNghe = new Set();
let henHoi = null;
let henCho = null;
let thoiNgheKenh = [];
let dangHoi = false;

const boNhoCua = (ma) => maBoNhoKenh(ma, trangThai.userId);

function docDotDaLuu(userId) {
  try {
    const dot = JSON.parse(sessionStorage.getItem(KHOA_LUU) || "null");
    const conHan = Date.now() - Number(dot?.batDauLuc || 0) < HAN_LUU_MS;
    return dot && dot.userId === userId && dot.phienTheoKenh && conHan ? dot : null;
  } catch {
    return null;
  }
}

function luuDot(dot) {
  try {
    if (dot) {
      const { batLai: _bo, ...luu } = dot;
      sessionStorage.setItem(KHOA_LUU, JSON.stringify(luu));
    } else sessionStorage.removeItem(KHOA_LUU);
  } catch {
    // Trình duyệt chặn bộ nhớ phiên: vẫn chạy, chỉ là tải lại trang thì không đếm tiếp
  }
}

function bao() {
  nguoiNghe.forEach((nghe) => nghe());
}

function dat(thayDoi) {
  const truoc = trangThai;
  trangThai = { ...trangThai, ...thayDoi };
  if ("dot" in thayDoi && thayDoi.dot !== truoc.dot) {
    luuDot(trangThai.dot);
    ganVongHoi();
  }
  bao();
}

/** Nghe bộ nhớ của từng sàn trong đợt: dòng sàn ở trang Kênh bán hàng nhận tiến độ mới thì đếm lại ngay. */
function ganVongHoi() {
  thoiNgheKenh.forEach((thoi) => thoi());
  thoiNgheKenh = [];
  clearInterval(henHoi);
  henHoi = null;
  const dot = trangThai.dot;
  if (!dot) return;
  thoiNgheKenh = Object.keys(dot.phienTheoKenh).map((ma) =>
    ngheBoNho(boNhoCua(ma), () => {
      // Đổi đối tượng trạng thái để React vẽ lại: số mới nằm trong bộ nhớ sàn, không nằm trong trạng thái đợt
      trangThai = { ...trangThai };
      bao();
      kiemXong();
    }),
  );
  if (dot.batLai) void hoi();
  henHoi = setInterval(() => void hoi(), CHU_KY_HOI_MS);
}

/** Ghi ảnh chụp vào bộ nhớ sàn khi nó mới hơn ảnh đang có (để mở trang của sàn giữa chừng thấy ngay tiến độ). */
function ghiNeuMoiHon(ma, p) {
  const muc = docBoNho(boNhoCua(ma));
  const daCo = muc.phien;
  if (daCo?.maPhien === p.maPhien && anhMoiHon(daCo, p, p.maPhien) === daCo) return;
  ghiBoNho(boNhoCua(ma), p.trangThai === DB_TRANG_THAI.DANG_CHAY && muc.theoDoi !== p.maPhien ? { phien: p, theoDoi: p.maPhien } : { phien: p });
}

/** Ảnh chụp mới nhất của sàn trong đợt (từ vòng hỏi chung hoặc từ dòng sàn tự hỏi); null khi chưa có. */
export function anhCuaKenh(ma, s = trangThai) {
  const maPhien = s.dot?.phienTheoKenh?.[ma];
  if (!maPhien) return null;
  return anhMoiHon(s.anh[ma], docBoNho(maBoNhoKenh(ma, s.userId)).phien, maPhien);
}

/**
 * Hỏi GET /dong-bo-ngay/tat-ca:
 * - Tải lại trang giữa chừng (`batLai`): đợt nào máy chủ không còn giữ thì bỏ khỏi đợt; hỏi lỗi thì thôi theo dõi để nút
 *   không kẹt ở "Đang đồng bộ".
 * - Sau đó mỗi 1,5 giây: lưu ảnh chụp từng sàn; đợt máy chủ không còn giữ (khởi động lại) ghi là lỗi để đợt kết thúc được.
 */
async function hoi() {
  const dot = trangThai.dot;
  if (!dot || dangHoi) return;
  // Đã đăng xuất (khung quản trị không còn): thôi hỏi, không gọi API không có phiên đăng nhập
  if (!localStorage.getItem("access_token")) {
    trangThai = { ...BAN_DAU };
    ganVongHoi();
    bao();
    return;
  }
  dangHoi = true;
  let snap;
  try {
    snap = await kenhBanHangService.layTrangThaiDongBoTatCa();
  } catch {
    dangHoi = false;
    if (trangThai.dot === dot && dot.batLai) dat({ dot: null, khoi: null, anh: {} });
    return;
  }
  dangHoi = false;
  if (trangThai.dot !== dot) return;
  const theoKenh = Object.fromEntries(Object.entries(snap?.phienTheoKenh ?? {}).map(([ma, p]) => [maKenh(ma), p]));

  if (dot.batLai) {
    const conGiu = {};
    const anh = {};
    for (const [ma, maPhien] of Object.entries(dot.phienTheoKenh)) {
      const p = theoKenh[ma];
      if (p?.maPhien !== maPhien) continue;
      conGiu[ma] = maPhien;
      anh[ma] = p;
      ghiNeuMoiHon(ma, p);
    }
    const conGi = Object.keys(conGiu).length + Object.keys(dot.loiNgay ?? {}).length;
    dat(conGi ? { dot: { ...dot, phienTheoKenh: conGiu, batLai: false }, anh } : { dot: null, khoi: null, anh: {} });
    kiemXong();
    return;
  }

  const anh = { ...trangThai.anh };
  const biThay = [];
  for (const [ma, maPhien] of Object.entries(dot.phienTheoKenh)) {
    const p = theoKenh[ma];
    if (p?.maPhien === maPhien) {
      anh[ma] = p;
      ghiNeuMoiHon(ma, p);
    } else if (p) {
      // Máy chủ chỉ giữ đợt gần nhất của mỗi sàn: đã có đợt mới hơn thì đợt của lần bấm này đã xong mà không còn xem
      // được kết quả; bỏ sàn đó khỏi phần đếm, không ghi nhầm là lỗi
      if (anhCuaKenh(ma)?.trangThai === DB_TRANG_THAI.DANG_CHAY || !anhCuaKenh(ma)) biThay.push(ma);
    } else {
      // Máy chủ không còn đợt nào của sàn (vừa khởi động lại): đợt kết thúc, ghi lỗi như nút Đồng bộ ngay
      const daCo = anhCuaKenh(ma);
      if (daCo?.trangThai !== DB_TRANG_THAI.DANG_CHAY && daCo) continue;
      const loi = { ...(daCo ?? { maKenh: ma, maPhien }), trangThai: DB_TRANG_THAI.LOI, loi: LY_DO_MAT_THEO_DOI, skuDangDay: null };
      anh[ma] = loi;
      ghiBoNho(boNhoCua(ma), { phien: loi });
    }
  }
  if (biThay.length) {
    const conLai = Object.fromEntries(Object.entries(dot.phienTheoKenh).filter(([ma]) => !biThay.includes(ma)));
    const conGi = Object.keys(conLai).length + Object.keys(dot.loiNgay ?? {}).length;
    dat(conGi ? { dot: { ...dot, phienTheoKenh: conLai }, anh } : { dot: null, khoi: null, anh: {} });
  } else dat({ anh });
  kiemXong();
}

/** Danh sách sàn của đợt kèm ảnh chụp: [[ma, phien | null]]; sàn không khởi chạy được có phien { trangThai: loi }. */
export function dsKetQuaDot(s = trangThai) {
  const dot = s.dot;
  if (!dot) return [];
  const ds = Object.keys(dot.phienTheoKenh).map((ma) => [ma, anhCuaKenh(ma, s)]);
  for (const [ma, loi] of Object.entries(dot.loiNgay ?? {})) ds.push([ma, { maKenh: ma, trangThai: DB_TRANG_THAI.LOI, loi }]);
  return ds;
}

/** Số sàn đã xong / tổng sàn của đợt đang chạy (sàn không khởi chạy được tính là đã xong). */
export function demDot(s = trangThai) {
  const ds = dsKetQuaDot(s);
  const soXong = ds.filter(([, p]) => p && p.trangThai !== DB_TRANG_THAI.DANG_CHAY).length;
  return { soXong, tong: ds.length };
}

function kiemXong() {
  const dot = trangThai.dot;
  if (!dot || dot.batLai) return;
  const ds = dsKetQuaDot();
  const { soXong, tong } = demDot();
  if (!tong || soXong < tong) return;
  const loiNgay = dot.loiNgay ?? {};
  const tom = tomTatKetQua(ds, loiNgay, dot.boQua ?? []);
  const ketQua = { dsKenh: ds.map(([ma, phien]) => ({ ma, phien, loiNgay: ma in loiNgay })), boQua: dot.boQua ?? [], tom };
  const conLoi = tom.loai === "loi" || tom.loai === "canh";
  if (trangThai.khoi) {
    // Khối đang hiện (bấm từ menu, hoặc mở khối giữa chừng): khối thành kết quả, kể cả khi đang thu gọn
    dat({ dot: null, anh: {}, ketQua, khoi: { thuGon: false }, hoiDung: false, chuaXem: null });
  } else {
    // Bấm ở trang Kênh bán hàng và không mở khối: báo một câu như trước
    if (tom.loai === "loi") toast.error(tom.cau);
    else if (tom.loai === "canh" || tom.loai === "dung") toast.warning(tom.cau);
    else toast.success(tom.cau);
    dat({ dot: null, anh: {}, ketQua, hoiDung: false, chuaXem: conLoi ? tom.loai : null });
  }
  // Sàn dừng vì lỗi (ủy quyền hết hạn, mất kết nối…): đọc lại sức khỏe gian hàng để menu trái hiện chấm báo sự cố
  if (ds.some(([, p]) => p?.trangThai === DB_TRANG_THAI.LOI)) void taiLaiKenhDaKetNoi();
}

// ── Thao tác ──

/**
 * Gắn đợt với người đang đăng nhập; gọi khi vào khung quản trị. Người khác đăng nhập cùng tab thì bỏ đợt cũ.
 * `enabled` (quản trị viên): đọc lại đợt đã lưu trong tab để tải lại trang giữa chừng vẫn đếm tiếp.
 */
export function khoiDong(userId, enabled) {
  if (trangThai.userId !== userId) {
    clearTimeout(henCho);
    trangThai = { ...BAN_DAU, userId };
    ganVongHoi();
    bao();
  }
  if (!enabled || trangThai.dot) return;
  const daLuu = docDotDaLuu(userId);
  // Đợt bấm từ menu: hiện lại khối ở dạng thu gọn để vẫn thấy tiến độ sau khi tải lại trang
  if (daLuu) dat({ dot: { ...daLuu, batLai: true }, khoi: daLuu.nguon === "menu" ? { thuGon: true } : null });
}

/** Gửi lệnh đồng bộ tất cả ngay. `nguon`: "trang" (nút ở trang Kênh bán hàng) | "menu" (hết đếm ngược). */
export async function batDau({ nguon = "trang" } = {}) {
  if (trangThai.dangGui || trangThai.dot) return;
  clearTimeout(henCho);
  dat({ dangGui: true, cho: null, ketQua: null, chuaXem: null, hoiDung: false });
  try {
    const kq = await kenhBanHangService.dongBoTatCaKenh();
    const phienTheoKenh = {};
    const loiNgay = {};
    const anh = {};
    for (const [ma, p] of Object.entries(kq?.phienTheoKenh ?? {})) {
      const m = maKenh(ma);
      if (p?.maPhien) {
        phienTheoKenh[m] = p.maPhien;
        anh[m] = p;
        // Dòng sàn đang nghe bộ nhớ: nhận đợt đang chạy là tự hỏi tiến độ mỗi giây
        ghiBoNho(boNhoCua(m), p.trangThai === DB_TRANG_THAI.DANG_CHAY ? { phien: p, theoDoi: p.maPhien } : { phien: p });
      } else {
        loiNgay[m] = p?.loi ?? null;
      }
    }
    const soChay = Object.keys(phienTheoKenh).length + Object.keys(loiNgay).length;
    if (!soChay) {
      dat({ dangGui: false, khoi: null });
      toast.warning(t("Không có gian hàng nào đang sẵn sàng để đồng bộ."));
      return;
    }
    const boQua = (kq?.kenhBoQuaTamNgung ?? []).map(maKenh);
    if (nguon === "trang") {
      if (boQua.length) {
        toast.info(t("Đã bắt đầu đồng bộ {{chay}} kênh (bỏ qua {{boQua}} kênh đang tạm ngưng tự động).", { chay: soChay, boQua: boQua.length }));
      } else {
        toast.info(t("Đã bắt đầu đồng bộ tất cả {{count}} kênh bán hàng.", { count: soChay }));
      }
    }
    dat({
      dangGui: false,
      anh,
      dot: { userId: trangThai.userId, phienTheoKenh, loiNgay, boQua, batDauLuc: Date.now(), nguon },
      khoi: nguon === "menu" ? { thuGon: false } : trangThai.khoi,
    });
    kiemXong();
  } catch (error) {
    dat({ dangGui: false, khoi: null });
    toast.error(getApiErrorMessage(error, t("Không bắt đầu được đồng bộ")));
  }
}

/**
 * Bấm nút ⟳ trên menu trái:
 * - đang chạy: mở khối tiến độ (không chạy chồng);
 * - lần trước có lỗi mà người dùng đã đóng khối: mở lại kết quả lần đó, chưa chạy;
 * - còn lại: đếm ngược 3 giây kèm nút Hủy rồi mới gửi lệnh.
 */
export function bamNutMenu() {
  if (trangThai.dot || trangThai.dangGui) {
    dat({ khoi: { thuGon: false } });
    return;
  }
  if (trangThai.cho) return;
  if (trangThai.chuaXem && trangThai.ketQua) {
    dat({ khoi: { thuGon: false }, chuaXem: null });
    return;
  }
  henDongBo();
}

/** Đếm ngược 3 giây rồi gửi lệnh (nút ⟳, nút Đồng bộ lại trong khối kết quả). */
export function henDongBo() {
  if (trangThai.dot || trangThai.dangGui || trangThai.cho) return;
  clearTimeout(henCho);
  henCho = setTimeout(() => void batDau({ nguon: "menu" }), GIAY_CHO * 1000);
  const bayGio = Date.now();
  dat({ cho: { batDau: bayGio, het: bayGio + GIAY_CHO * 1000 }, khoi: { thuGon: false }, ketQua: null, chuaXem: null });
}

/** Hủy trong lúc đếm ngược: chưa gửi gì lên máy chủ. */
export function huyCho() {
  clearTimeout(henCho);
  dat({ cho: null, khoi: null });
}

/** Nút ở trang Kênh bán hàng bấm trong lúc menu đang đếm ngược: chạy ngay, giữ khối vì khối đang hiện. */
export function chayNgay() {
  if (!trangThai.cho) return;
  clearTimeout(henCho);
  void batDau({ nguon: "menu" });
}

export function thuGonKhoi(thuGon) {
  if (trangThai.khoi) dat({ khoi: { thuGon }, hoiDung: false });
}

/** Đóng khối kết quả. Kết quả còn lỗi thì nút ⟳ giữ chấm nhắc tới khi người dùng mở lại. */
export function dongKhoi() {
  const loai = trangThai.ketQua?.tom?.loai;
  dat({ khoi: null, hoiDung: false, chuaXem: !trangThai.dot && (loai === "loi" || loai === "canh") ? loai : null });
}

/** Người dùng bấm nút sửa trên dòng của một sàn (mở trang sàn): coi như đã xem kết quả. */
export function daXuLyKetQua() {
  dat({ khoi: null, hoiDung: false, chuaXem: null });
}

export function hoiDung(co) {
  dat({ hoiDung: Boolean(co) });
}

/** Dừng mọi sàn còn chạy của đợt: POST dừng của từng sàn; máy chủ dừng sau SKU đang đẩy. */
export async function dungTatCa() {
  const dot = trangThai.dot;
  if (!dot || trangThai.dangDung) return;
  const dangChay = Object.keys(dot.phienTheoKenh).filter((ma) => anhCuaKenh(ma)?.trangThai === DB_TRANG_THAI.DANG_CHAY);
  dat({ dangDung: true, hoiDung: false });
  const kq = await Promise.allSettled(dangChay.map((ma) => kenhBanHangService.dungDongBoNgay(ma)));
  const anh = { ...trangThai.anh };
  let loiDau = null;
  kq.forEach((r, i) => {
    const ma = dangChay[i];
    if (r.status === "fulfilled" && r.value?.maPhien === dot.phienTheoKenh[ma]) {
      anh[ma] = r.value;
      ghiNeuMoiHon(ma, r.value);
    } else if (r.status === "rejected") loiDau ??= r.reason;
  });
  if (loiDau) toast.error(getApiErrorMessage(loiDau, t("Không dừng được đồng bộ")));
  if (trangThai.dot === dot) dat({ dangDung: false, anh });
  else dat({ dangDung: false });
  kiemXong();
}

export function dangKy(nghe) {
  nguoiNghe.add(nghe);
  return () => nguoiNghe.delete(nghe);
}

export function docTrangThai() {
  return trangThai;
}

/** Chỉ dùng cho kiểm thử. */
export function datLaiChoKiemThu() {
  clearTimeout(henCho);
  trangThai = BAN_DAU;
  dangHoi = false;
  ganVongHoi();
  try {
    sessionStorage.removeItem(KHOA_LUU);
  } catch {
    // bỏ qua
  }
}
