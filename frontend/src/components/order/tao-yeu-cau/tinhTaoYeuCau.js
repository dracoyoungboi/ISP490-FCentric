/*
 * Hàm thuần của màn Tạo yêu cầu nhập hàng (/purchase-requests/create): chỉ mục danh mục hàng Kho tổng, tìm / quét,
 * thêm – cộng – thay – bỏ dòng, lưới màu × kích cỡ, ngày giao, cảnh báo, tóm tắt theo nhóm
 * hàng, lý do khóa nút Gửi duyệt và thân yêu cầu POST. Không gọi API, không phụ thuộc React (chạy bằng node --test).
 *
 * Danh mục hàng: `bienThe[]` của GET /nghiep-vu/yeu-cau-mua-hang/hang-kho-tong (HangNhapKhoTongResponse.BienThe):
 *   { bienTheId, maSku, maVach, sanPhamId, maSanPham, tenSanPham, nhomHang, tenMau, maMauHex, tenSize, tenChatLieu, anh,
 *     khaDung, dangVe, nguong, daTungNhap, soLuongDeXuat, du, yeuCauMo: { id, ma, soYeuCau } | null,
 *     tonAnToan, tonDuXaHang, goiYXaHang, tonCham, khoaTaoYeuCau, phanLoaiAbc, mucDoKhanCap, kichBanApDung,
 *     soNgayTonKho, banTrungBinhNgay }
 * Dòng yêu cầu trong màn: `{ bienTheId, soLuong }` — `soLuong` là số, hoặc "" khi đang xóa trống ô (rời ô thì về 1).
 */
import { docSo, khopTuKhoa, tachTuKhoa } from "../../chung-tu/bangChungTu.js";
import { SO_GOI_Y_SAN_PHAM } from "../../../config/bangChungTu.js";
import { t } from "../../../i18n/t.js";

export const SO_LUONG_TOI_DA = 99999;

/**
 * Ô số lượng: chỉ nhận số nguyên dương. Có ký tự khác chữ số ("3.5", "-2", "2a") thì trả `undefined` để màn GIỮ giá trị
 * cũ — không lặng lẽ đọc "3.5" thành 35. Trống → "" (rời ô thì màn trả về 1). Quá SO_LUONG_TOI_DA thì kẹp lại.
 */
export function docOSoLuong(chu) {
  const tho = String(chu ?? "").trim();
  if (tho === "") return "";
  if (/\D/.test(tho)) return undefined;
  return Math.min(Number(tho), SO_LUONG_TOI_DA);
}

/** Khớp máy chủ (YeuCauMuaHangService): ghi chú tối đa, số dòng tối đa mỗi yêu cầu. */
export const GHI_CHU_TOI_DA = 500;
export const SO_DONG_TOI_DA = 1000;
/** Nút chọn nhanh ngày giao: sau n ngày. */
export const MOC_NGAY_GIAO = Object.freeze([7, 14, 30]);
/** Tóm tắt theo nhóm hàng: số nhóm hiện, còn lại gom "Nhóm khác". */
export const SO_NHOM_HANG_HIEN = 5;

const THU = [t("Chủ nhật"), t("Thứ Hai"), t("Thứ Ba"), t("Thứ Tư"), t("Thứ Năm"), t("Thứ Sáu"), t("Thứ Bảy")];
const CO_CHU = ["XXS", "XS", "S", "M", "L", "XL", "XXL", "2XL", "XXXL", "3XL", "4XL", "5XL"];
const giongId = (a, b) => a != null && b != null && String(a) === String(b);

/* ------------------------------------------------------------------ danh mục */

/** Thứ tự kích cỡ: cỡ chữ theo bảng cỡ quen dùng, rồi cỡ số theo giá trị, còn lại theo chữ cái. */
export function soSanhKichCo(a, b) {
  const doc = (x) => {
    const chu = String(x ?? "").trim().toUpperCase();
    const viTri = CO_CHU.indexOf(chu);
    const so = Number(chu);
    if (viTri >= 0) return { nhom: 0, khoa: viTri, chu };
    if (chu !== "" && Number.isFinite(so)) return { nhom: 1, khoa: so, chu };
    return { nhom: 2, khoa: 0, chu };
  };
  const x = doc(a);
  const y = doc(b);
  if (x.nhom !== y.nhom) return x.nhom - y.nhom;
  if (x.nhom < 2) return x.khoa - y.khoa;
  return x.chu.localeCompare(y.chu, "vi");
}

/**
 * Chỉ mục của danh mục hàng: `theoId` (bienTheId → biến thể), `theoMa` (SKU / mã vạch chữ thường → biến thể),
 * `theoSanPham` (sanPhamId → biến thể xếp theo màu rồi kích cỡ), `thuTu` (bienTheId → vị trí trong danh mục).
 */
export function taoChiMuc(dsHang) {
  const ds = Array.isArray(dsHang) ? dsHang : [];
  const theoId = new Map();
  const theoMa = new Map();
  const theoSanPham = new Map();
  ds.forEach((bt) => {
    if (bt?.bienTheId == null) return;
    theoId.set(String(bt.bienTheId), bt);
    if (bt.maSku) theoMa.set(String(bt.maSku).trim().toLowerCase(), bt);
    if (bt.maVach && !theoMa.has(String(bt.maVach).trim().toLowerCase())) {
      theoMa.set(String(bt.maVach).trim().toLowerCase(), bt);
    }
    const khoa = String(bt.sanPhamId ?? `ten-${bt.tenSanPham}`);
    if (!theoSanPham.has(khoa)) theoSanPham.set(khoa, []);
    theoSanPham.get(khoa).push(bt);
  });
  const thuTu = new Map();
  let i = 0;
  for (const [, dsBt] of theoSanPham) {
    // Màu theo thứ tự xuất hiện, trong cùng màu xếp theo kích cỡ
    const mau = [];
    dsBt.forEach((bt) => { if (!mau.includes(bt.tenMau ?? "")) mau.push(bt.tenMau ?? ""); });
    dsBt.sort((a, b) => mau.indexOf(a.tenMau ?? "") - mau.indexOf(b.tenMau ?? "") || soSanhKichCo(a.tenSize, b.tenSize));
    dsBt.forEach((bt) => { thuTu.set(String(bt.bienTheId), i++); });
  }
  return { theoId, theoMa, theoSanPham, thuTu };
}

/** Khóa sản phẩm của một biến thể trong chỉ mục `theoSanPham`. */
export const khoaSanPham = (bt) => String(bt?.sanPhamId ?? `ten-${bt?.tenSanPham}`);

/** Mã cần chú ý: đang nằm trong yêu cầu nhập khác chưa xong, bị khóa ngừng nhập hoặc bán chậm / tồn dư theo DSS. */
export const canChuY = (bt) => Boolean(bt?.yeuCauMo)
  || Boolean(bt?.khoaTaoYeuCau)
  || docSo(bt?.tonDuXaHang) > 0
  || Boolean(bt?.tonCham)
  || Boolean(bt?.du);

/** Lọc nhanh của bảng hàng (useBangChungTu → boLoc): mặc định "Tất cả", "Cần chú ý" theo canChuY. */
export const BO_LOC_BANG = Object.freeze({ tatCa: null, chuY: canChuY });

/** Mã Kho tổng cần bổ sung theo DSS (có số đề xuất đặt Q và chưa bị khóa ngừng nhập). */
export const laGoiY = (bt) => !bt?.khoaTaoYeuCau && docSo(bt?.soLuongDeXuat) > 0;

/**
 * Đổi một mã của danh mục Kho tổng sang dạng dòng của màn Gợi ý nhập hàng (DssRecommendationItemDto) để dùng chung luật
 * tình trạng / sắp xếp ở goi-y-nhap/goiYNhap.js. Số đề xuất chỉ > 0 khi máy chủ báo cần đặt (needsReorder).
 */
export function mucDssCua(bt) {
  return {
    bienTheSanPhamId: bt?.bienTheId,
    tenSanPham: bt?.tenSanPham,
    maSku: bt?.maSku,
    tenMau: bt?.tenMau,
    tenSize: bt?.tenSize,
    prCreationLocked: Boolean(bt?.khoaTaoYeuCau),
    appliedPreset: bt?.kichBanApDung || null,
    urgencyLevel: bt?.mucDoKhanCap || null,
    needsReorder: docSo(bt?.soLuongDeXuat) > 0,
    suggestedOrderQty: docSo(bt?.soLuongDeXuat),
    onHand: docSo(bt?.tonThuc),
    outgoing: docSo(bt?.dangXuat),
    availableOnHand: docSo(bt?.khaDungTaiKho),
    incoming: docSo(bt?.dangVe),
    ftu: docSo(bt?.khaDung),
    daysOfInventory: bt?.soNgayTonKho ?? null,
    leadTimeAvg: bt?.leadTimeAvg,
    leadTimeMax: bt?.leadTimeMax,
    excessStock: docSo(bt?.tonDuXaHang),
    deadStock: Boolean(bt?.tonCham),
  };
}

const THU_TU_KHAN_CAP = Object.freeze({ CRITICAL: 0, HIGH: 1, NORMAL: 2, EXCESS_OR_PHASE_OUT: 3 });

/** Thứ tự ưu tiên theo mức độ khẩn cấp DSS (Cần nhập gấp → Chạm ngưỡng ROP → An toàn → Ngừng nhập / Xả tồn). */
export function thuTuMucDoKhanCap(mucDo) {
  return THU_TU_KHAN_CAP[mucDo] ?? 4;
}

/** Sắp xếp gợi ý theo ưu tiên DSS: mức độ khẩn cấp → số ngày tồn kho tăng dần → đề xuất giảm dần → hạng ABC. */
export function soSanhUuTienDss(a, b) {
  const u = thuTuMucDoKhanCap(a?.mucDoKhanCap) - thuTuMucDoKhanCap(b?.mucDoKhanCap);
  if (u !== 0) return u;
  const doiA = a?.soNgayTonKho ?? Number.MAX_SAFE_INTEGER;
  const doiB = b?.soNgayTonKho ?? Number.MAX_SAFE_INTEGER;
  if (doiA !== doiB) return doiA - doiB;
  const q = docSo(b?.soLuongDeXuat) - docSo(a?.soLuongDeXuat);
  if (q !== 0) return q;
  return String(a?.phanLoaiAbc || "C").localeCompare(String(b?.phanLoaiAbc || "C"));
}

// Dạng "dòng chứng từ" của biến thể để tìm bằng khopTuKhoa (nhớ theo đối tượng: chữ tìm chỉ tính một lần)
const DONG_TIM = new WeakMap();
export function dongTimCua(bt) {
  if (!bt || typeof bt !== "object") return {};
  if (!DONG_TIM.has(bt)) {
    DONG_TIM.set(bt, {
      tenSanPham: bt.tenSanPham, sku: bt.maSku, maVach: bt.maVach, tenMau: bt.tenMau, kichCo: bt.tenSize,
      chuTimThem: [bt.maSanPham, bt.tenChatLieu, bt.nhomHang].filter(Boolean),
    });
  }
  return DONG_TIM.get(bt);
}

/** Tìm biến thể theo tên, SKU, mã vạch, mã sản phẩm, màu, cỡ, chất liệu, nhóm hàng (không dấu, mọi từ phải có). */
export function timHang(dsHang, tuKhoa, gioiHan = SO_GOI_Y_SAN_PHAM) {
  const ds = Array.isArray(dsHang) ? dsHang : [];
  const tu = tachTuKhoa(tuKhoa);
  const khop = tu.length ? ds.filter((bt) => khopTuKhoa(dongTimCua(bt), tu)) : ds;
  return { ds: khop.slice(0, gioiHan), tong: khop.length };
}

/**
 * Enter ở ô tìm / máy quét: trùng đúng SKU hoặc mã vạch thì lấy mã đó; không thì chỉ lấy khi còn đúng một kết quả.
 * Trả `{ bienThe }`, `{ loi: "nhieu" | "khong" }`, hoặc null khi trống.
 */
export function chonKhiEnter(dsHang, chiMuc, tuKhoa) {
  const tho = String(tuKhoa ?? "").trim();
  if (!tho) return null;
  const trung = chiMuc?.theoMa?.get(tho.toLowerCase());
  if (trung) return { bienThe: trung };
  const { ds, tong } = timHang(dsHang, tho, 1);
  if (tong === 1) return { bienThe: ds[0] };
  return { loi: tong > 1 ? "nhieu" : "khong" };
}

/* ------------------------------------------------------------------ dòng yêu cầu */

/** Thêm một mã: đã có thì cộng `soLuong` (quét lại cộng 1), chưa có thì thêm cuối. */
export function themDong(dong, bienTheId, soLuong = 1) {
  const ds = Array.isArray(dong) ? dong : [];
  const them = Math.max(1, Math.floor(docSo(soLuong)) || 1);
  if (ds.some((d) => giongId(d.bienTheId, bienTheId))) {
    return ds.map((d) => (giongId(d.bienTheId, bienTheId)
      ? { ...d, soLuong: Math.min(SO_LUONG_TOI_DA, docSo(d.soLuong) + them) }
      : d));
  }
  return [...ds, { bienTheId, soLuong: Math.min(SO_LUONG_TOI_DA, them) }];
}

/**
 * Thêm nhiều mã một lần (Gợi ý cần nhập, Thêm cả n biến thể, điền sẵn từ Tổng quan). `cach`: mã đã có thì "cong" (cộng thêm),
 * "thay" (thay bằng số mới) hoặc "giu" (giữ nguyên). Trả `{ dong, moi, capNhat }` (số mã mới, số mã đã có bị đổi).
 */
export function themNhieu(dong, dsThem, cach = "cong") {
  const kq = Array.isArray(dong) ? dong.map((d) => ({ ...d })) : [];
  let moi = 0;
  let capNhat = 0;
  for (const x of Array.isArray(dsThem) ? dsThem : []) {
    if (x?.bienTheId == null) continue;
    const sl = Math.min(SO_LUONG_TOI_DA, Math.max(1, Math.floor(docSo(x.soLuong)) || 1));
    const cu = kq.find((d) => giongId(d.bienTheId, x.bienTheId));
    if (!cu) {
      kq.push({ bienTheId: x.bienTheId, soLuong: sl });
      moi += 1;
    } else if (cach === "cong") {
      cu.soLuong = Math.min(SO_LUONG_TOI_DA, docSo(cu.soLuong) + sl);
      capNhat += 1;
    } else if (cach === "thay") {
      cu.soLuong = sl;
      capNhat += 1;
    }
  }
  return { dong: kq, moi, capNhat };
}

/** Đặt cùng một số lượng cho các mã `ids`. */
export function datSoLuong(dong, ids, soLuong) {
  const chon = new Set((ids ?? []).map(String));
  const sl = Math.min(SO_LUONG_TOI_DA, Math.max(1, Math.floor(docSo(soLuong)) || 1));
  return (dong ?? []).map((d) => (chon.has(String(d.bienTheId)) ? { ...d, soLuong: sl } : d));
}

/** Đưa các mã `ids` về số đề xuất; mã không có đề xuất giữ nguyên. Trả `{ dong, dat, khong }`. */
export function theoSoDeXuat(dong, ids, theoId) {
  const chon = new Set((ids ?? []).map(String));
  let dat = 0;
  let khong = 0;
  const kq = (dong ?? []).map((d) => {
    if (!chon.has(String(d.bienTheId))) return d;
    const deXuat = docSo(theoId?.get(String(d.bienTheId))?.soLuongDeXuat);
    if (deXuat > 0) { dat += 1; return { ...d, soLuong: Math.min(SO_LUONG_TOI_DA, deXuat) }; }
    khong += 1;
    return d;
  });
  return { dong: kq, dat, khong };
}

/**
 * Áp dụng hoặc cập nhật phần bù do chọn ngày giao xa hơn thời gian giao hàng dự kiến.
 * Luôn trừ `buTruocTheoId` (lần bù trước nếu có) trước khi cộng phần bù mới để bấm lặp lại không bị cộng dồn sai.
 */
export function apDungBuNgayGiao(dong, chiTietTheoId, buTruocTheoId = {}) {
  const buMoiTheoId = {};
  let daCapNhat = 0;
  let tongThayDoi = 0;
  const kq = (dong ?? []).map((d) => {
    const key = String(d.bienTheId);
    const buCu = Math.max(0, Math.floor(docSo(buTruocTheoId?.[key])));
    const buMoi = Math.max(0, Math.floor(docSo(chiTietTheoId?.get(key)?.soLuongThem)));
    if (buMoi > 0) {
      buMoiTheoId[key] = buMoi;
    }
    if (buCu === buMoi) return d;
    const slHienTai = Math.max(1, Math.floor(docSo(d.soLuong)) || 1);
    const slMoi = Math.min(SO_LUONG_TOI_DA, Math.max(1, slHienTai - buCu + buMoi));
    if (slMoi !== slHienTai) {
      daCapNhat += 1;
      tongThayDoi += slMoi - slHienTai;
      return { ...d, soLuong: slMoi };
    }
    return d;
  });
  return { dong: kq, daCapNhat, tongThayDoi, buMoiTheoId };
}

/** Bỏ các mã `ids` khỏi yêu cầu. */
export function boDong(dong, ids) {
  const bo = new Set((ids ?? []).map(String));
  return (dong ?? []).filter((d) => !bo.has(String(d.bienTheId)));
}

/**
 * Hoàn tác một lần bỏ dòng: chèn lại các dòng đã bỏ (`daBo`, giữ nguyên số lượng lúc bỏ) mà hiện chưa có — không ghi
 * đè cả danh sách, nên số đã sửa và mã thêm sau lần bỏ vẫn còn.
 */
export function chenLaiDong(dong, daBo) {
  const co = new Set((dong ?? []).map((d) => String(d.bienTheId)));
  return [...(dong ?? []), ...(daBo ?? []).filter((d) => !co.has(String(d.bienTheId)))];
}

/** Ô số lượng của một dòng: chữ không hợp lệ thì giữ số cũ, trống giữ "" (rời ô về 1). */
export function doiSoLuongDong(dong, bienTheId, chu) {
  const v = docOSoLuong(chu);
  if (v === undefined) return dong;
  return (dong ?? []).map((d) => (giongId(d.bienTheId, bienTheId) ? { ...d, soLuong: v === "" ? "" : Math.max(1, v) } : d));
}

/** Rời ô số lượng: ô đang trống hoặc 0 thì về 1. */
export function roiOSoLuong(dong, bienTheId) {
  return (dong ?? []).map((d) => (giongId(d.bienTheId, bienTheId) && !(docSo(d.soLuong) >= 1) ? { ...d, soLuong: 1 } : d));
}

/**
 * Ô của lưới màu × kích cỡ: trống hoặc 0 là bỏ mã khỏi yêu cầu (sản phẩm vẫn ở lại lưới); số thì đặt số đó (chưa có
 * thì thêm); chữ không hợp lệ thì giữ nguyên.
 */
export function doiOLuoi(dong, bienTheId, chu) {
  const v = docOSoLuong(chu);
  if (v === undefined) return dong;
  if (v === "" || v === 0) return boDong(dong, [bienTheId]);
  if ((dong ?? []).some((d) => giongId(d.bienTheId, bienTheId))) {
    return dong.map((d) => (giongId(d.bienTheId, bienTheId) ? { ...d, soLuong: v } : d));
  }
  return [...(dong ?? []), { bienTheId, soLuong: v }];
}

/**
 * Ghi thêm vào thứ tự sản phẩm (chỉ nối thêm, không xóa): sản phẩm của các mã `ids` chưa có thì thêm cuối. Giữ thứ tự
 * hiển thị ổn định — bỏ dòng đầu của một sản phẩm (hay xóa ô trên lưới) không làm sản phẩm đó nhảy chỗ.
 * Trả nguyên mảng cũ khi không có gì mới.
 */
export function noiThuTuSanPham(thuTu, ids, chiMuc) {
  const kq = Array.isArray(thuTu) ? [...thuTu] : [];
  (ids ?? []).forEach((id) => {
    const bt = chiMuc?.theoId?.get(String(id));
    if (bt && !kq.includes(khoaSanPham(bt))) kq.push(khoaSanPham(bt));
  });
  return kq.length === (thuTu?.length ?? 0) ? thuTu ?? [] : kq;
}

/**
 * Dòng của bảng chứng từ (useBangChungTu) từ các dòng yêu cầu: gom theo sản phẩm theo `thuTuSp` (thứ tự thêm, xem
 * noiThuTuSanPham; sản phẩm chưa có trong đó xếp sau, theo lần xuất hiện), biến thể trong một sản phẩm theo màu rồi
 * kích cỡ. Dòng không còn trong danh mục (mã vừa ngừng) vẫn hiện bằng id để người dùng bỏ đi.
 */
export function dongBang(dong, chiMuc, thuTuSp = []) {
  const ds = Array.isArray(dong) ? dong : [];
  const thuTuSpMap = new Map((thuTuSp ?? []).map((k, i) => [k, i]));
  const coSan = thuTuSpMap.size;
  ds.forEach((d, i) => {
    const bt = chiMuc?.theoId?.get(String(d.bienTheId));
    const khoa = bt ? khoaSanPham(bt) : `id-${d.bienTheId}`;
    if (!thuTuSpMap.has(khoa)) thuTuSpMap.set(khoa, coSan + i);
  });
  return ds
    .map((d) => {
      const bt = chiMuc?.theoId?.get(String(d.bienTheId));
      const khoa = bt ? khoaSanPham(bt) : `id-${d.bienTheId}`;
      return {
        id: d.bienTheId,
        khoaNhom: bt?.sanPhamId ?? `id-${d.bienTheId}`,
        tenSanPham: bt?.tenSanPham || t("Mã id {{bienTheId}}", { bienTheId: d.bienTheId }),
        sku: bt?.maSku || "",
        maVach: bt?.maVach || "",
        tenMau: bt?.tenMau || "",
        maMauHex: bt?.maMauHex || "",
        kichCo: bt?.tenSize || "",
        anh: bt?.anh || null,
        chuTimThem: [bt?.maSanPham, bt?.tenChatLieu, bt?.nhomHang].filter(Boolean),
        soLuong: docSo(d.soLuong),
        oNhap: d.soLuong,
        khaDung: docSo(bt?.khaDung),
        dangVe: docSo(bt?.dangVe),
        deXuat: docSo(bt?.soLuongDeXuat),
        nguong: docSo(bt?.nguong),
        daTungNhap: Boolean(bt?.daTungNhap),
        du: Boolean(bt?.du),
        tonAnToan: docSo(bt?.tonAnToan),
        tonDuXaHang: docSo(bt?.tonDuXaHang),
        goiYXaHang: Boolean(bt?.goiYXaHang),
        tonCham: Boolean(bt?.tonCham),
        khoaTaoYeuCau: Boolean(bt?.khoaTaoYeuCau),
        phanLoaiAbc: bt?.phanLoaiAbc || "",
        mucDoKhanCap: bt?.mucDoKhanCap || "",
        kichBanApDung: bt?.kichBanApDung || "",
        soNgayTonKho: bt?.soNgayTonKho ?? null,
        banTrungBinhNgay: Number(bt?.banTrungBinhNgay || 0),
        tonThuc: docSo(bt?.tonThuc),
        dangXuat: docSo(bt?.dangXuat),
        khaDungTaiKho: docSo(bt?.khaDungTaiKho),
        leadTimeAvg: Number(bt?.leadTimeAvg || 0),
        leadTimeMax: Number(bt?.leadTimeMax || 0),
        ngayDuKienHetHang: bt?.ngayDuKienHetHang || null,
        yeuCauMo: bt?.yeuCauMo ?? null,
        khongConBan: !bt,
        _thuTuSp: thuTuSpMap.get(khoa),
        _thuTu: chiMuc?.thuTu?.get(String(d.bienTheId)) ?? Number.MAX_SAFE_INTEGER,
      };
    })
    .sort((a, b) => a._thuTuSp - b._thuTuSp || a._thuTu - b._thuTu);
}

/* ------------------------------------------------------------------ lưới màu × kích cỡ */

/**
 * Lưới nhập của một sản phẩm: mọi biến thể trong danh mục (kể cả chưa có trong yêu cầu), một hàng mỗi màu, một cột
 * mỗi kích cỡ. Ô: `{ kichCo, bienThe | null, soLuong: số | "" }`; `cong` của hàng / cột / cả lưới.
 * Hai biến thể trùng màu và cỡ (khác chất liệu — DB cho phép) thì tách hàng theo "Màu · Chất liệu"; vẫn trùng nữa thì
 * mỗi biến thể một hàng kèm SKU, để không ô nào gộp mất một mã.
 */
export function luoiNhap(dsBienThe, dong) {
  const ds = Array.isArray(dsBienThe) ? dsBienThe : [];
  const slTheoId = new Map((dong ?? []).map((d) => [String(d.bienTheId), d.soLuong]));
  const ten = (x) => (x != null && String(x).trim() !== "" ? String(x).trim() : "—");
  const coTrungO = (nhanHang) => {
    const gap = new Set();
    return ds.some((bt) => {
      const k = `${nhanHang(bt)}|${ten(bt.tenSize)}`;
      if (gap.has(k)) return true;
      gap.add(k);
      return false;
    });
  };
  let nhanHang = (bt) => ten(bt.tenMau);
  if (coTrungO(nhanHang)) nhanHang = (bt) => `${ten(bt.tenMau)} · ${ten(bt.tenChatLieu)}`;
  if (coTrungO(nhanHang)) nhanHang = (bt) => `${ten(bt.tenMau)} · ${ten(bt.tenChatLieu)} · ${bt.maSku || bt.bienTheId}`;
  const maus = [];
  ds.forEach((bt) => { if (!maus.includes(nhanHang(bt))) maus.push(nhanHang(bt)); });
  const cotKichCo = [...new Set(ds.map((bt) => ten(bt.tenSize)))].sort(soSanhKichCo);
  const hang = maus.map((mau) => {
    const cuaMau = ds.filter((bt) => nhanHang(bt) === mau);
    const o = cotKichCo.map((kichCo) => {
      const bt = cuaMau.find((x) => ten(x.tenSize) === kichCo) ?? null;
      const sl = bt ? slTheoId.get(String(bt.bienTheId)) : undefined;
      return { kichCo, bienThe: bt, soLuong: sl == null ? "" : sl };
    });
    return {
      tenMau: mau,
      maMauHex: cuaMau.find((x) => x.maMauHex)?.maMauHex || "",
      o,
      cong: o.reduce((s, x) => s + docSo(x.soLuong), 0),
    };
  });
  const congCot = cotKichCo.map((_, i) => hang.reduce((s, h) => s + docSo(h.o[i].soLuong), 0));
  return { cotKichCo, hang, congCot, cong: hang.reduce((s, h) => s + h.cong, 0) };
}

/* ------------------------------------------------------------------ ngày giao */

const pad2 = (n) => String(n).padStart(2, "0");

/** Ngày (theo giờ máy) dạng yyyy-MM-dd. */
export const isoNgay = (d) => `${d.getFullYear()}-${pad2(d.getMonth() + 1)}-${pad2(d.getDate())}`;

/** Đọc "yyyy-MM-dd" thành Date 00:00 giờ máy; sai thì null. */
export function docNgay(iso) {
  const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(String(iso ?? ""));
  if (!m) return null;
  const d = new Date(Number(m[1]), Number(m[2]) - 1, Number(m[3]));
  return d.getMonth() === Number(m[2]) - 1 && d.getDate() === Number(m[3]) ? d : null;
}

const DINH_DANG_NGAY_VN = new Intl.DateTimeFormat("en-CA", {
  timeZone: "Asia/Ho_Chi_Minh", year: "numeric", month: "2-digit", day: "2-digit",
});

/**
 * Hôm nay theo giờ Việt Nam (Date 00:00 giờ máy của ngày đó): máy chủ so ngày giao theo ngày Việt Nam, nên máy đặt
 * múi giờ khác (vd. UTC, 00:00–07:00) vẫn không chọn được "hôm qua".
 */
export function homNayVN(bayGio = new Date()) {
  return docNgay(DINH_DANG_NGAY_VN.format(bayGio));
}

/** Ngày sau `n` ngày kể từ `homNay` (yyyy-MM-dd). */
export function sauNgay(n, homNay = homNayVN()) {
  const d = new Date(homNay.getFullYear(), homNay.getMonth(), homNay.getDate() + n);
  return isoNgay(d);
}

/** Số ngày từ hôm nay tới ngày giao (âm: đã qua); ngày sai thì null. */
export function soNgayToi(iso, homNay = homNayVN()) {
  const d = docNgay(iso);
  if (!d) return null;
  const goc = new Date(homNay.getFullYear(), homNay.getMonth(), homNay.getDate());
  return Math.round((d - goc) / 86400000);
}

/** "yyyy-MM-dd" → "dd/MM/yyyy" (chuỗi sai giữ nguyên). */
export function ngayVnTuIso(iso) {
  const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(String(iso ?? ""));
  return m ? `${m[3]}/${m[2]}/${m[1]}` : String(iso ?? "");
}

/**
 * Dòng dưới ô hạn giao: `{ trai, phai, loi }` — "Thứ Hai, 03/11/2026" · "còn 9 ngày"; trống: "Bắt buộc".
 * `han`: `{ minIso, hanBaoGiaIso }` từ máy chủ (hạn giao sớm nhất, hạn báo giá nếu gửi hôm nay): hạn giao phải sau hạn
 * báo giá, chọn sớm hơn `minIso` thì báo lỗi cùng câu với máy chủ.
 */
export function moTaNgayGiao(iso, homNay = homNayVN(), han = {}) {
  const d = docNgay(iso);
  if (!d) return { trai: t("Bắt buộc"), phai: "", loi: false };
  const con = soNgayToi(iso, homNay);
  if (han?.minIso && han?.hanBaoGiaIso && iso < han.minIso) {
    return {
      trai: t("Hạn giao phải sau hạn báo giá hết ngày {{han}}. Chọn từ {{tu}} trở đi.", { han: ngayVnTuIso(han.hanBaoGiaIso), tu: ngayVnTuIso(han.minIso) }),
      phai: "",
      loi: true,
    };
  }
  if (con < 0) return { trai: t("Hạn giao phải từ hôm nay trở đi."), phai: "", loi: true };
  return {
    trai: `${THU[d.getDay()]}, ${pad2(d.getDate())}/${pad2(d.getMonth() + 1)}/${d.getFullYear()}`,
    phai: con === 0 ? t("hôm nay") : t("còn {{count}} ngày", { count: con }),
    loi: false,
  };
}

/* ------------------------------------------------------------------ cảnh báo, tóm tắt, gửi */

/**
 * Các dòng cần chú ý theo thứ tự ưu tiên không trùng: `trung` (đang trong yêu cầu nhập khác chưa xong), `khoaNhap`
 * (đang ở kịch bản ngừng nhập theo DSS), `tonDu` (tồn dư cần xả theo DSS), `banCham` (hàng bán chậm theo DSS),
 * `du` (`tonDu` + `banCham`), `maYeuCau` (các mã yêu cầu khác, không lặp).
 */
export function canhBao(dong, chiMuc) {
  const trung = [];
  const khoaNhap = [];
  const tonDu = [];
  const banCham = [];
  const maYeuCau = [];
  (dong ?? []).forEach((d) => {
    const bt = chiMuc?.theoId?.get(String(d.bienTheId));
    if (!bt) return;
    if (bt.yeuCauMo) {
      trung.push(d.bienTheId);
      if (bt.yeuCauMo.ma && !maYeuCau.includes(bt.yeuCauMo.ma)) maYeuCau.push(bt.yeuCauMo.ma);
    } else if (bt.khoaTaoYeuCau) {
      khoaNhap.push(d.bienTheId);
    } else if (docSo(bt.tonDuXaHang) > 0) {
      tonDu.push(d.bienTheId);
    } else if (bt.tonCham || bt.du) {
      banCham.push(d.bienTheId);
    }
  });
  const du = [...tonDu, ...banCham];
  return {
    trung,
    khoaNhap,
    tonDu,
    banCham,
    du,
    maYeuCau,
    soChuY: trung.length + khoaNhap.length + tonDu.length + banCham.length,
  };
}

/** Câu cảnh báo đầu khối / trong hộp xác nhận; không có gì thì "". */
export function cauCanhBao({ trung = [], khoaNhap = [], tonDu = [], banCham = [], maYeuCau = [] } = {}) {
  const ma = maYeuCau.length > 3 ? t("{{dsMa}} và {{count}} yêu cầu khác", { dsMa: maYeuCau.slice(0, 3).join(", "), count: maYeuCau.length - 3 }) : maYeuCau.join(", ");
  const phan = [
    trung.length ? t("{{soMa}} mã đang nằm trong yêu cầu nhập khác chưa xong{{dsMa}}", { count: trung.length, soMa: trung.length.toLocaleString("vi-VN"), dsMa: ma ? ` (${ma})` : "" }) : "",
    khoaNhap.length ? t("{{soMa}} mã đang ở kịch bản ngừng nhập", { count: khoaNhap.length, soMa: khoaNhap.length.toLocaleString("vi-VN") }) : "",
    tonDu.length ? t("{{soMa}} mã đang có tồn dư cần xả", { count: tonDu.length, soMa: tonDu.length.toLocaleString("vi-VN") }) : "",
    banCham.length ? t("{{soMa}} mã bán chậm", { count: banCham.length, soMa: banCham.length.toLocaleString("vi-VN") }) : "",
  ].filter(Boolean);
  return phan.length ? t("{{canhBao}}. Kiểm tra kỹ trước khi gửi để tránh mua trùng hoặc tăng tồn chậm.", { canhBao: phan.join("; ") }) : "";
}

/** Số lượng theo nhóm hàng, nhiều trước; quá SO_NHOM_HANG_HIEN nhóm thì gom phần còn lại vào "Nhóm khác (n)". */
export function theoNhomHang(dong, chiMuc) {
  const tong = new Map();
  (dong ?? []).forEach((d) => {
    const ten = chiMuc?.theoId?.get(String(d.bienTheId))?.nhomHang || t("Chưa phân nhóm");
    tong.set(ten, (tong.get(ten) ?? 0) + docSo(d.soLuong));
  });
  const ds = [...tong.entries()].map(([ten, soLuong]) => ({ ten, soLuong })).sort((a, b) => b.soLuong - a.soLuong);
  if (ds.length <= SO_NHOM_HANG_HIEN) return ds;
  const con = ds.slice(SO_NHOM_HANG_HIEN);
  return [
    ...ds.slice(0, SO_NHOM_HANG_HIEN),
    { ten: t("Nhóm khác ({{soNhom}})", { soNhom: con.length }), soLuong: con.reduce((s, x) => s + x.soLuong, 0) },
  ];
}

/** Số dòng đang đúng số đề xuất (trên các dòng có đề xuất). */
export function demTheoDeXuat(dong, chiMuc) {
  return (dong ?? []).filter((d) => {
    const deXuat = docSo(chiMuc?.theoId?.get(String(d.bienTheId))?.soLuongDeXuat);
    return deXuat > 0 && docSo(d.soLuong) === deXuat;
  }).length;
}

/**
 * Lý do nút "Gửi duyệt" đang khóa (chuỗi rỗng: gửi được). Ô số lượng đang xóa trống KHÔNG khóa nút (như Tạo báo giá):
 * bấm Gửi duyệt làm ô rời tiêu điểm và màn điền 1 trước khi mở hộp xác nhận; thân yêu cầu cũng tính ô trống là 1.
 */
export function lyDoKhoaGui({ dangTai = false, coKho = true, dong = [], chiMuc = null, ngayGiao = "", homNay = homNayVN(), minIso = "" } = {}) {
  if (dangTai) return t("Đang tải dữ liệu");
  if (!coKho) return t("Chưa có Kho tổng nhận hàng");
  if (!dong.length) return t("Thêm ít nhất một sản phẩm");
  if (dong.length > SO_DONG_TOI_DA) return t("Tối đa {{toiDa}} dòng mỗi yêu cầu", { toiDa: SO_DONG_TOI_DA.toLocaleString("vi-VN") });
  if (chiMuc && dong.some((d) => !chiMuc.theoId.has(String(d.bienTheId)))) return t("Có mã đã ngừng kinh doanh, bỏ trước khi gửi");
  const con = soNgayToi(ngayGiao, homNay);
  if (con == null) return t("Chọn hạn giao");
  if (minIso && ngayGiao < minIso) return t("Chọn hạn giao từ {{tu}} trở đi", { tu: ngayVnTuIso(minIso) });
  if (con < 0) return t("Hạn giao phải từ hôm nay trở đi.");
  return "";
}

/**
 * Thân POST /nghiep-vu/yeu-cau-mua-hang/create. Ngày giao gửi lúc 00:00 giờ Việt Nam của ngày đã chọn (máy chủ so theo
 * ngày Việt Nam). Ô số lượng đang trống tính là 1 (đúng giá trị màn điền khi rời ô).
 */
export function taoBodyYeuCau({ khoNhapId, ngayGiao, ghiChu }, dong) {
  return {
    khoNhapId: Number(khoNhapId),
    ngayGiaoDuKien: `${ngayGiao}T00:00:00+07:00`,
    ghiChu: String(ghiChu ?? "").trim() || null,
    chiTietYeuCauMuaHangs: (Array.isArray(dong) ? dong : []).map((d) => ({
      bienTheSanPhamId: Number(d.bienTheId),
      soLuongDat: docSo(d.soLuong) >= 1 ? Math.floor(docSo(d.soLuong)) : 1,
    })),
  };
}

/** Id yêu cầu vừa tạo trong phản hồi của POST create ({ data: YeuCauMuaHangDto }); không có thì null. */
export function idYeuCauMoi(phanHoi) {
  const id = phanHoi?.data?.id ?? phanHoi?.id;
  return id != null && String(id) !== "" ? id : null;
}

/**
 * Đọc đề xuất trên đường dẫn (nút "Yêu cầu nhập" ở Tổng quan): ?khoId=&bienTheId=&soLuong=&ten=
 * Trả null khi không có tham số; còn lại `{ dong, khoTong, khoDeXuat, khongThay, coSoLuong, ten }`:
 * - `dong`: `{ bienTheId, soLuong }` hoặc null; số lượng thiếu / sai thì 1 (`coSoLuong` = false);
 * - `khoTong`: kho trong đường dẫn khi đó LÀ một Kho tổng (màn chọn đúng kho đó); `khoDeXuat`: khi KHÔNG phải Kho tổng
 *   (kho bán hàng cần bổ sung, hàng nhập về Kho tổng rồi chuyển sang);
 * - `khongThay`: mã trong đề xuất không còn trong danh mục (đã ngừng kinh doanh); `ten`: tên sản phẩm trong đường dẫn.
 */
export function docDeXuatDuongDan(thamSo, chiMuc, dsKhoTong = []) {
  const lay = (k) => (typeof thamSo?.get === "function" ? thamSo.get(k) : thamSo?.[k]) ?? null;
  const khoId = lay("khoId");
  const bienTheId = lay("bienTheId");
  if (!khoId && !bienTheId) return null;
  const bt = bienTheId ? chiMuc?.theoId?.get(String(bienTheId)) : null;
  const so = Math.floor(Number(lay("soLuong")));
  const coSoLuong = Number.isFinite(so) && so >= 1;
  const laKhoTong = khoId != null && (dsKhoTong ?? []).some((k) => giongId(k.id, khoId));
  return {
    dong: bt ? { bienTheId: bt.bienTheId, soLuong: coSoLuong ? Math.min(SO_LUONG_TOI_DA, so) : 1 } : null,
    khoTong: khoId && laKhoTong ? String(khoId) : null,
    khoDeXuat: khoId && !laKhoTong ? String(khoId) : null,
    khongThay: Boolean(bienTheId) && !bt,
    coSoLuong,
    ten: String(lay("ten") ?? "").trim() || null,
  };
}
