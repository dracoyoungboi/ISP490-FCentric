// Logic thuần của màn Gợi ý nhập hàng (/purchase-requests/dss): phân loại tình trạng, tab, hạn đặt, chọn hàng,
// các dòng số trong hộp giải thích. Số liệu lấy nguyên từ máy chủ (DssPolicyEngine) hoặc từ simulateDssItem khi xem
// trước cách tính; tệp này KHÔNG tính lại SS / ROP / Q, chỉ diễn giải. Trả mã và số, chữ hiện ra do giao diện dịch.
// Không dùng alias "@/..." để chạy trực tiếp bằng `node --test`.

export const PRESET = {
  STANDARD: "PRESET_01_STANDARD",
  PEAK: "PRESET_02_PEAK",
  LEAN: "PRESET_03_LEAN",
  PHASE_OUT: "PRESET_04_PHASE_OUT",
};

export const TAB = { CAN_DAT: "CAN_DAT", CHUA_CAN: "CHUA_CAN", XA: "XA" };

/** Mã tình trạng ở cột Còn bán được, xếp theo mức gấp. */
export const TINH_TRANG = {
  HET_HANG: "hetHang", // đỏ: kho đã hết, đang bán được
  THIEU_HANG: "thieuHang", // hồng: còn hàng nhưng hết trước khi lô mới kịp về
  SAP_HET: "sapHet", // vàng: đã xuống điểm đặt hàng lại
  DANG_VE: "dangVe", // xanh dương: hết tại kho, hàng đang về đủ bán
  CON_HANG: "conHang", // xanh lá
  HET_KHONG_BAN: "hetKhongBan", // xám: hết tại kho nhưng không bán được cái nào trong N ngày qua
  TON_LAU: "tonLau", // xám: còn tồn mà bán chậm (quá 60 ngày hoặc 30 ngày không bán)
  NGUNG_NHAP: "ngungNhap", // xám: kịch bản Ngừng nhập
};

const THU_TU_TINH_TRANG = {
  hetHang: 0,
  thieuHang: 1,
  sapHet: 2,
  dangVe: 3,
  conHang: 4,
  hetKhongBan: 5,
  tonLau: 6,
  ngungNhap: 7,
};

const MOT_NGAY_MS = 86400000;

function so(v, macDinh = 0) {
  const n = Number(v);
  return Number.isFinite(n) ? n : macDinh;
}

/** Thời gian giao hàng của một mã: L trung bình và L chậm nhất (≥ 1 ngày), như DssPolicyEngine. */
export function leadTime(it, cauHinh) {
  const lAvg = Math.max(1, so(it?.leadTimeAvg) || so(cauHinh?.defaultLeadTimeAvg, 5) || 5);
  const lMax = Math.max(lAvg, so(it?.leadTimeMax) || so(cauHinh?.defaultLeadTimeMax, 7) || 7);
  return { lAvg, lMax };
}

export function laNgungNhap(it) {
  return Boolean(it?.prCreationLocked) || it?.appliedPreset === PRESET.PHASE_OUT;
}

/** Tồn tại kho bán được (đã trừ hàng giữ cho đơn chưa xuất), không âm. */
export function tonBanDuoc(it) {
  if (it?.availableOnHand != null) return Math.max(0, so(it.availableOnHand));
  return Math.max(0, so(it?.onHand) - Math.max(0, so(it?.outgoing)));
}

/** Số ngày còn bán được (DOI) hoặc null khi N ngày qua không bán được cái nào. */
export function soNgayConBan(it) {
  const d = it?.daysOfInventory;
  if (d === null || d === undefined || d === "") return null;
  const n = Number(d);
  return Number.isFinite(n) ? n : null;
}

/** Phân loại một mã vào một trong các tình trạng của cột Còn bán được. */
export function tinhTrang(it) {
  if (laNgungNhap(it)) return TINH_TRANG.NGUNG_NHAP;
  const ton = tonBanDuoc(it);
  const dangVe = Math.max(0, so(it?.incoming));
  // Máy chủ có thể báo CRITICAL / HIGH mà không cần đặt (số đặt làm tròn ra 0, hàng đang về đã đủ): khi đó không tô gấp
  const mucGap = it?.urgencyLevel === "CRITICAL" || it?.urgencyLevel === "HIGH";
  if (mucGap && !it?.needsReorder) {
    if (ton <= 0) return dangVe > 0 ? TINH_TRANG.DANG_VE : TINH_TRANG.HET_KHONG_BAN;
    return TINH_TRANG.CON_HANG;
  }
  switch (it?.urgencyLevel) {
    case "CRITICAL":
      return ton <= 0 ? TINH_TRANG.HET_HANG : TINH_TRANG.THIEU_HANG;
    case "HIGH":
      // Chạm điểm đặt mà kho đã hết (chỉ xảy ra khi chưa có sức bán nhưng đơn giữ nhiều hơn tồn): vẫn là hết hàng
      return ton <= 0 ? TINH_TRANG.HET_HANG : TINH_TRANG.SAP_HET;
    case "EXCESS_OR_PHASE_OUT":
      return TINH_TRANG.TON_LAU;
    default:
      if (ton <= 0) return dangVe > 0 ? TINH_TRANG.DANG_VE : TINH_TRANG.HET_KHONG_BAN;
      return TINH_TRANG.CON_HANG;
  }
}

/** Tab của một mã: Cần đặt / Chưa cần / Nên xả bớt. */
export function tabCua(it) {
  if (laNgungNhap(it) || it?.urgencyLevel === "EXCESS_OR_PHASE_OUT") return TAB.XA;
  return it?.needsReorder ? TAB.CAN_DAT : TAB.CHUA_CAN;
}

export function demTheoTab(items) {
  const dem = { [TAB.CAN_DAT]: 0, [TAB.CHUA_CAN]: 0, [TAB.XA]: 0 };
  for (const it of items ?? []) dem[tabCua(it)] += 1;
  return dem;
}

/** Ngày hôm nay (yyyy-MM-dd) theo giờ Việt Nam. */
export function homNayVn(bayGio = new Date()) {
  return new Intl.DateTimeFormat("en-CA", {
    timeZone: "Asia/Ho_Chi_Minh",
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
  }).format(bayGio);
}

function isoSangUtc(iso) {
  const m = /^(\d{4})-(\d{2})-(\d{2})/.exec(String(iso ?? ""));
  if (!m) return null;
  return Date.UTC(Number(m[1]), Number(m[2]) - 1, Number(m[3]));
}

/** Số ngày từ `tuIso` tới `denIso` (cả hai dạng yyyy-MM-dd); sai định dạng trả null. */
export function soNgayGiua(tuIso, denIso) {
  const a = isoSangUtc(tuIso);
  const b = isoSangUtc(denIso);
  if (a === null || b === null) return null;
  return Math.round((b - a) / MOT_NGAY_MS);
}

/** Cộng `n` ngày vào yyyy-MM-dd. */
export function congNgay(iso, n) {
  const a = isoSangUtc(iso);
  if (a === null) return "";
  const d = new Date(a + Math.trunc(so(n)) * MOT_NGAY_MS);
  return `${d.getUTCFullYear()}-${String(d.getUTCMonth() + 1).padStart(2, "0")}-${String(d.getUTCDate()).padStart(2, "0")}`;
}

/**
 * Hạn đặt của một mã cần đặt: ngày muộn nhất nên đặt để hàng về kịp trước khi kho hết (máy chủ tính
 * latestOrderDate = hôm nay + ⌊DOI − L⌋). Trả { iso, conNgay } — conNgay ≤ 0 là phải đặt ngay; null khi không
 * cần đặt hoặc không ước được (chưa có sức bán).
 */
export function hanDat(it, homNayIso, cauHinh) {
  if (!it?.needsReorder || laNgungNhap(it)) return null;
  let iso = it.latestOrderDate ? String(it.latestOrderDate).slice(0, 10) : null;
  if (!iso) {
    const doi = soNgayConBan(it);
    if (doi === null) return null;
    iso = congNgay(homNayIso, Math.floor(doi - leadTime(it, cauHinh).lAvg));
  }
  const conNgay = soNgayGiua(homNayIso, iso);
  if (conNgay === null) return null;
  return { iso, conNgay };
}

/** Mã chọn được để tạo yêu cầu nhập (ô chọn từng dòng). */
export function chonDuoc(it) {
  return Boolean(it?.needsReorder) && !laNgungNhap(it) && so(it?.suggestedOrderQty) > 0;
}

/** Chọn hàng loạt (Chọn tất cả, chọn cả sản phẩm, chọn sẵn khi mở trang) bỏ qua mã đã có yêu cầu nhập đang xử lý. */
export function chonHangLoat(it) {
  return chonDuoc(it) && !it?.openPrCode;
}

/** Các mã chọn sẵn khi mở trang hoặc sau khi tính lại. */
export function chonSan(items) {
  const ds = new Set();
  for (const it of items ?? []) if (chonHangLoat(it)) ds.add(it.bienTheSanPhamId);
  return ds;
}

/**
 * Sắp xếp: gấp trước (theo tình trạng), cùng mức thì ít ngày còn bán trước. Hàng tồn lâu / ngừng nhập thì ngược lại:
 * dư nhiều (số cái dư, rồi số ngày còn bán) lên trước để biết nên xả mã nào. Cuối cùng theo tên và SKU.
 */
export function sapXep(items) {
  return [...(items ?? [])].sort((a, b) => {
    const tta = tinhTrang(a);
    const ta = THU_TU_TINH_TRANG[tta] - THU_TU_TINH_TRANG[tinhTrang(b)];
    if (ta) return ta;
    const thua = tta === TINH_TRANG.TON_LAU || tta === TINH_TRANG.NGUNG_NHAP;
    if (thua) {
      const dua = Math.max(0, so(a.excessStock));
      const dub = Math.max(0, so(b.excessStock));
      if (dua !== dub) return dub - dua;
    }
    const vc = thua ? Number.NEGATIVE_INFINITY : Number.POSITIVE_INFINITY;
    const da = soNgayConBan(a) ?? vc;
    const db = soNgayConBan(b) ?? vc;
    if (da !== db) return (da < db ? -1 : 1) * (thua ? -1 : 1);
    return String(a.tenSanPham ?? "").localeCompare(String(b.tenSanPham ?? ""), "vi")
      || String(a.maSku ?? "").localeCompare(String(b.maSku ?? ""), "vi");
  });
}

function boDau(chuoi) {
  return String(chuoi ?? "")
    .normalize("NFD")
    .replace(/[̀-ͯ]/g, "")
    .replace(/đ/g, "d")
    .replace(/Đ/g, "D")
    .toLowerCase();
}

/** Lọc theo tab và từ khóa (tên, mã sản phẩm, SKU, màu, cỡ; không phân biệt dấu). */
export function locMa(items, tab, tuKhoa) {
  const q = boDau(tuKhoa).trim();
  return (items ?? []).filter((it) => {
    if (tab && tabCua(it) !== tab) return false;
    if (!q) return true;
    const chu = boDau(`${it.tenSanPham ?? ""} ${it.maSanPham ?? ""} ${it.maSku ?? ""} ${it.tenMau ?? ""} ${it.tenSize ?? ""}`);
    return q.split(/\s+/).every((tu) => chu.includes(tu));
  });
}

/** Tóm tắt dải trên bảng: số mã sẽ hết trước khi hàng về, số mã cần đặt và tổng số gợi ý. */
export function tomTat(items) {
  let gap = 0;
  let canDat = 0;
  let tongGoiY = 0;
  for (const it of items ?? []) {
    if (laNgungNhap(it) || !it.needsReorder) continue;
    if (it.urgencyLevel === "CRITICAL") gap += 1;
    canDat += 1;
    tongGoiY += Math.max(0, so(it.suggestedOrderQty));
  }
  return { gap, canDat, tongGoiY };
}

/** Số đặt người dùng gõ: số nguyên 1..99.999 (giới hạn máy chủ khi tạo yêu cầu nhập). */
export const SO_DAT_TOI_DA = 99999;

/** Đọc chuỗi trong ô Số đặt. Trả { giaTri, loi } — loi: "trong" | "khongPhaiSo" | "nhoHon1" | "quaLon" | null. */
export function docSoDat(chuoi) {
  const s = String(chuoi ?? "").replace(/[.\s]/g, "").trim();
  if (s === "") return { giaTri: null, loi: "trong" };
  if (!/^\d+$/.test(s)) return { giaTri: null, loi: "khongPhaiSo" };
  const n = Number(s);
  if (n < 1) return { giaTri: n, loi: "nhoHon1" };
  if (n > SO_DAT_TOI_DA) return { giaTri: n, loi: "quaLon" };
  return { giaTri: n, loi: null };
}

/**
 * Các dòng của hộp "Vì sao nên đặt Q cái": bán mỗi ngày, cần đủ bán bao nhiêu ngày, tồn an toàn, tồn khả dụng.
 * Khớp công thức máy chủ: Q = ⌈D·(T + L) + SS − TKD⌉ (Mùa sale: D' = D·(1 + g), T_sale, L chậm nhất).
 */
export function tachSoDat(it, cauHinh) {
  const { lAvg, lMax } = leadTime(it, cauHinh);
  const muaSale = it?.appliedPreset === PRESET.PEAK;
  const d = Math.max(0, so(it?.avgDailyDemand));
  const g = so(cauHinh?.peakGrowthPercentG, 30);
  const dBan = muaSale ? d * Math.max(0, 1 + g / 100) : d;
  const l = muaSale ? lMax : lAvg;
  const t = muaSale ? Math.max(1, so(cauHinh?.peakCampaignDays, 14)) : Math.max(1, so(cauHinh?.cycleDaysT, 14));
  const soNgay = t + l;
  // Máy chủ tính Q trên D, L chưa làm tròn (API trả số đã làm tròn 2 chữ số): tính ngược để các dòng luôn cộng ra đúng Q
  const nenDatMayChu = Math.max(0, so(it?.suggestedOrderQty));
  const canBan = nenDatMayChu > 0
    ? nenDatMayChu - Math.max(0, so(it?.safetyStock)) + so(it?.ftu)
    : Math.max(0, Math.ceil(dBan * soNgay - 1e-9));
  return {
    muaSale,
    dBan,
    tangPhanTram: g,
    l,
    t,
    soNgay,
    canBan,
    tonAnToan: Math.max(0, so(it?.safetyStock)),
    tonKhaDung: so(it?.ftu),
    nenDat: Math.max(0, so(it?.suggestedOrderQty)),
  };
}

/**
 * Các mốc "Nếu đặt hôm nay" trong hộp Còn bán được: ngày kho hết hàng, ngày hàng về (L trung bình, làm tròn lên
 * như ngày giao mặc định của hộp tạo yêu cầu) và số ngày không có hàng bán. null khi không ước được.
 * Có `homNayIso` thì ngày kho hết lấy đúng ngày máy chủ tính (estimatedStockoutDate), tránh lệch một ngày khi tự làm
 * tròn lại từ số ngày đã làm tròn.
 * thieu: theo đúng luật máy chủ (DOI < L) để khớp nhãn Thiếu hàng / Hết hàng.
 */
export function mocNeuDatHomNay(it, cauHinh, homNayIso) {
  if (laNgungNhap(it) || it?.urgencyLevel === "EXCESS_OR_PHASE_OUT") return null;
  const doi = soNgayConBan(it);
  if (doi === null) return null;
  const { lAvg } = leadTime(it, cauHinh);
  const ton = tonBanDuoc(it);
  const ve = Math.max(1, Math.ceil(lAvg - 1e-9));
  // Thiếu hàng theo đúng luật máy chủ (CRITICAL). Hết hoặc sắp hết mà không CRITICAL nghĩa là hàng đang về đã bù:
  // các mốc "nếu đặt hôm nay" không còn đúng nên không vẽ.
  const thieuMayChu = it?.urgencyLevel === "CRITICAL";
  if (!thieuMayChu && (ton <= 0 || doi < lAvg - 1e-9)) return null;
  let het = ton <= 0 ? 0 : Math.floor(doi);
  if (ton > 0 && homNayIso && it?.estimatedStockoutDate) {
    const n = soNgayGiua(homNayIso, String(it.estimatedStockoutDate).slice(0, 10));
    if (n !== null) het = Math.max(0, n);
  }
  if (thieuMayChu) het = Math.min(het, ve - 1);
  // Hàng về tính tròn ngày (lên) như ngày giao mặc định của hộp tạo yêu cầu: kho hết trước ngày đó là có thể thiếu,
  // kể cả khi máy chủ chưa báo gấp (số ngày còn bán chỉ nhỉnh hơn thời gian giao lẻ)
  const thieu = het < ve;
  return { het, ve, soNgayThieu: thieu ? ve - het : 0, duTruoc: thieu ? 0 : het - ve, daHet: ton <= 0 };
}

/** Các khóa cấu hình người dùng chỉnh được ở hộp Cách tính. */
export const KHOA_CAU_HINH_SUA_DUOC = [
  "mode", "globalPresetCode", "serviceLevelZ", "observationDaysN", "cycleDaysT", "peakCampaignDays",
  "peakGrowthPercentG", "leanBufferDaysB", "phaseOutRemainingDays",
];

/** Bản nháp khác cấu hình đã lưu ở các khóa chỉnh được (so dạng chuỗi: 14 và "14" là một). */
export function khacCauHinh(nhap, daLuu) {
  if (!nhap || !daLuu) return false;
  // Chế độ Tự chọn theo mức bán không dùng kịch bản chung: đổi qua lại kịch bản chung rồi quay về không tính là thay đổi
  const boQuaKichBan = nhap.mode === "BY_ABC_CLASS" && daLuu.mode === "BY_ABC_CLASS";
  return KHOA_CAU_HINH_SUA_DUOC.some((k) => !(boQuaKichBan && k === "globalPresetCode") && String(nhap[k]) !== String(daLuu[k]));
}

/** Ghi chú yêu cầu nhập tối đa (máy chủ YeuCauMuaHangService.GHI_CHU_MAX). */
export const GHI_CHU_TOI_DA = 500;

/**
 * Các ô của lịch một tháng (thứ Hai đứng đầu tuần): mảng yyyy-MM-dd, ô trống đầu tháng là null.
 * `thang` dạng yyyy-MM. Trả { o, nam, so } — so là số tháng 1..12.
 */
export function lichThang(thang) {
  const m = /^(\d{4})-(\d{2})/.exec(String(thang ?? ""));
  if (!m) return { o: [], nam: null, so: null };
  const nam = Number(m[1]);
  const so = Number(m[2]);
  const dau = new Date(Date.UTC(nam, so - 1, 1));
  const soNgayTrongThang = new Date(Date.UTC(nam, so, 0)).getUTCDate();
  const lech = (dau.getUTCDay() + 6) % 7;
  const o = Array.from({ length: lech }, () => null);
  for (let d = 1; d <= soNgayTrongThang; d += 1) {
    o.push(`${m[1]}-${m[2]}-${String(d).padStart(2, "0")}`);
  }
  return { o, nam, so };
}
