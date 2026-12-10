/*
 * Hàm thuần cho màn Chi tiết yêu cầu nhập hàng và Chi tiết yêu cầu báo giá (cùng bản ghi yeu_cau_mua_hang,
 * cùng API GET /api/v1/yeu-cau-mua-hang/get-by-id/{id}): dòng bảng, các báo giá còn hiệu lực, tóm tắt báo giá
 * (đã gửi / đã báo giá / đã chốt / không chấp nhận, giá trị đã chốt), 5 bước tiến trình, quyền Phê duyệt / Từ chối
 * theo kho nhận.
 * Không gọi API, không phụ thuộc React, chạy được bằng `node --test`.
 *
 * Trạng thái yêu cầu (constants/yeuCauNhapHang.js): 0 Nháp (dữ liệu cũ) · 1 Chờ duyệt · 2 Đã duyệt ·
 * 3 Đã gửi yêu cầu báo giá · 4 Từ chối · 5 Đã chuyển thành đơn mua hàng.
 * `donMuaHangs[]`: mỗi nhà cung cấp được gửi yêu cầu là một báo giá (don_mua_hang), xem chi-tiet-bao-gia/tinhBaoGia.js.
 */
import { docSo, soVN, tuBienThe } from "../../chung-tu/bangChungTu.js";
import {
  daCoBaoGia,
  laConChoGia,
  laDaChot,
  laHetHan,
  ngayGuiYeuCau,
  tongTienBaoGia,
  TRANG_THAI_BAO_GIA,
} from "../chi-tiet-bao-gia/tinhBaoGia.js";
import { ROLES } from "../../../utils/roles.js";
import { t } from "../../../i18n/t.js";
import { cauGocMayChu } from "../../../i18n/cauGoc.js";

export const TRANG_THAI_YEU_CAU = Object.freeze({
  NHAP: 0,
  CHO_DUYET: 1,
  DA_DUYET: 2,
  DA_GUI_BAO_GIA: 3,
  TU_CHOI: 4,
  DA_CHUYEN_DON_MUA: 5,
});

/** Số ký tự tối đa của lý do từ chối (backend YeuCauMuaHangService.LY_DO_TU_CHOI_MAX). */
export const LY_DO_TU_CHOI_TOI_DA = 500;

/**
 * Vai trò mở được Chi tiết báo giá / Chi tiết đơn mua hàng (khớp @RequireAuth của GET /don-mua-hang/get-by-id).
 * Nhân viên bán hàng xem được yêu cầu nhưng không xem được báo giá, đơn mua: tên / mã hiện chữ thường, không phải link.
 */
export const VAI_TRO_XEM_DON_MUA = Object.freeze([
  ROLES.QUAN_TRI_VIEN,
  ROLES.QUAN_LY_KHO,
  ROLES.NHAN_VIEN_MUA_HANG,
  ROLES.NHAN_VIEN_KHO,
]);

function docNgay(value) {
  if (!value) return null;
  const d = value instanceof Date ? value : new Date(value);
  return Number.isNaN(d.getTime()) ? null : d;
}

/**
 * Đổi `chiTietYeuCauMuaHangs` sang dòng của bảng chứng từ (xem đầu chung-tu/bangChungTu.js).
 * `bienTheId` để ghép với dòng báo giá; `chatLieu` hiện ở dòng nhóm và cũng được tìm.
 */
export function dongYeuCau(yc) {
  return (Array.isArray(yc?.chiTietYeuCauMuaHangs) ? yc.chiTietYeuCauMuaHangs : []).map((ct, viTri) => {
    const chatLieu = ct?.bienTheSanPham?.chatLieu?.tenChatLieu || "";
    return {
      id: ct?.id ?? `dong-${viTri}`,
      ...tuBienThe(ct?.bienTheSanPham),
      bienTheId: ct?.bienTheSanPham?.id ?? null,
      chatLieu,
      chuTimThem: chatLieu,
      soLuong: docSo(ct?.soLuongDat),
    };
  });
}

/**
 * Số biến thể trên dòng nhóm sản phẩm: đang tìm mà chỉ một phần biến thể khớp thì "3/10 biến thể" (tổng phụ của dòng
 * nhóm lúc đó chỉ cộng biến thể khớp), còn lại "10 biến thể". `nhom`: một nhóm của useBangChungTu.
 */
export function chuSoBienThe(nhom, dangTim = false) {
  const so = docSo(nhom?.soBienThe);
  const caNhom = docSo(nhom?.soBienTheCaNhom) || so;
  return dangTim && so < caNhom ? t("{{so}}/{{caNhom}} biến thể", { count: caNhom, so: soVN(so), caNhom: soVN(caNhom) }) : t("{{so}} biến thể", { count: so, so: soVN(so) });
}

/**
 * Chất liệu trên dòng nhóm sản phẩm: các chất liệu khác nhau của các dòng trong nhóm (bỏ rỗng, bỏ trùng, giữ thứ tự),
 * nối bằng ", ". Biến thể cùng sản phẩm có thể khác chất liệu nên không lấy riêng dòng đầu. `dongs`: `nhom.dong`.
 */
export function chuChatLieu(dongs) {
  const ds = (Array.isArray(dongs) ? dongs : []).map((d) => String(d?.chatLieu ?? "").trim()).filter(Boolean);
  return [...new Set(ds)].join(", ");
}

/**
 * Lọc câu máy chủ trước khi hiện ở màn "Không tìm thấy" (KhungLoiChungTu → locCauMayChu): câu "Không tìm thấy yêu cầu
 * mua hàng id: 19" / "Không tìm thấy đơn mua hàng id: 58" chỉ lặp ý của tiêu đề (lại gọi bằng tên bảng) nên bỏ; câu khác giữ.
 */
export function locCauMayChuMuaHang(cau) {
  const chu = String(cau ?? "").trim();
  if (!chu || /^không tìm thấy\b/i.test(cauGocMayChu(chu))) return null;
  return chu;
}

/** Các báo giá còn hiệu lực của yêu cầu: bỏ báo giá đã xóa (trạng thái 0), như bản in yêu cầu báo giá. */
export function baoGiaHieuLuc(yc) {
  return (Array.isArray(yc?.donMuaHangs) ? yc.donMuaHangs : []).filter(
    (don) => don && docSo(don.trangThai) !== TRANG_THAI_BAO_GIA.DA_XOA,
  );
}

/** Báo giá đã chấp nhận (đã thành đơn mua hàng, xem tinhBaoGia.laDaChot). Backend cho chấp nhận nhiều báo giá. */
export function baoGiaDaChot(yc) {
  return baoGiaHieuLuc(yc).filter((don) => laDaChot(don.trangThai));
}

/**
 * Lúc gửi yêu cầu báo giá: ngày gửi sớm nhất trong các báo giá — lúc email gửi được (`ngayGuiYeuCau`), dữ liệu cũ
 * thì ngày tạo đơn (`ngayDatHang`).
 */
export function ngayGuiBaoGia(yc) {
  const ngays = baoGiaHieuLuc(yc)
    .map((don) => docNgay(ngayGuiYeuCau(don)))
    .filter(Boolean)
    .map((d) => d.getTime());
  return ngays.length ? new Date(Math.min(...ngays)) : null;
}

/** Số nhà cung cấp đã gửi báo giá (có `ngayBaoGia`) trên tổng số nhà cung cấp được gửi yêu cầu. */
export function demNccDaGuiGia(yc) {
  const ds = baoGiaHieuLuc(yc);
  return { daGui: ds.filter(daCoBaoGia).length, tong: ds.length };
}

/** Tên nhà cung cấp của một báo giá (thiếu thì mã nhà cung cấp, rồi số báo giá). */
const tenNccCua = (don) => don?.nhaCungCap?.tenNhaCungCap || don?.nhaCungCap?.maNhaCungCap || don?.soDonMua || "";

/**
 * Tóm tắt báo giá của yêu cầu cho màn Yêu cầu báo giá (dòng phụ đầu khối, nhóm "Báo giá" ở cột phải), tính trên các
 * báo giá còn hiệu lực (bỏ báo giá đã xóa).
 * @returns `{ daGui, daBaoGia, daChot, khongChapNhan, conCho, tongDaChot, nccChot, ngayGui }`
 *   - `daGui`: số nhà cung cấp được gửi yêu cầu · `daBaoGia`: đã gửi báo giá (`ngayBaoGia`) · `daChot`: đã chấp nhận (3, 5, 6, 7)
 *   - `khongChapNhan`: đã không chấp nhận (4, kể cả báo giá tự chuyển 4 khi chấp nhận báo giá khác — K1)
 *   - `hetHan`: tới hạn mà nhà cung cấp chưa báo giá (8, hoặc 2 có cờ quaHanBaoGia — tinhBaoGia.laHetHan)
 *   - `conCho`: còn chờ giá / chờ chốt (1, 2 còn hạn — còn chấp nhận được)
 *   - `tongDaChot`: cộng tổng tiền các báo giá đã chấp nhận (tinhBaoGia.tongTienBaoGia) · `nccChot`: tên nhà cung cấp của chúng
 *   - `ngayGui`: lúc gửi yêu cầu sớm nhất (ngayGuiBaoGia), chưa gửi thì null
 */
export function tomTatBaoGia(yc) {
  const ds = baoGiaHieuLuc(yc);
  const chot = ds.filter((don) => laDaChot(don.trangThai));
  return {
    daGui: ds.length,
    daBaoGia: ds.filter(daCoBaoGia).length,
    daChot: chot.length,
    khongChapNhan: ds.filter((don) => docSo(don.trangThai) === TRANG_THAI_BAO_GIA.TU_CHOI).length,
    hetHan: ds.filter(laHetHan).length,
    conCho: ds.filter((don) => laConChoGia(don.trangThai) && !laHetHan(don)).length,
    tongDaChot: chot.reduce((tong, don) => tong + tongTienBaoGia(don), 0),
    nccChot: chot.map(tenNccCua).filter(Boolean),
    ngayGui: ngayGuiBaoGia(yc),
  };
}

/**
 * Đã gửi yêu cầu và mọi báo giá đều đã không chấp nhận: không còn báo giá nào để chờ hay chốt (yêu cầu dừng ở
 * "Đã gửi yêu cầu báo giá"). `tomTat`: tomTatBaoGia.
 */
export function daKhongChapNhanHet(tomTat) {
  const daGui = docSo(tomTat?.daGui);
  return daGui > 0 && docSo(tomTat?.khongChapNhan) + docSo(tomTat?.hetHan) >= daGui;
}

/**
 * Yêu cầu đã về Đã duyệt sau một vòng hỏi giá không chọn được nhà cung cấp (mọi báo giá không chấp nhận / hết hạn, máy
 * chủ tự đưa về): có báo giá cũ mà yêu cầu đang ở Đã duyệt. Màn hiện dòng giải thích và tiến trình chờ gửi lại.
 */
export function daVeDaDuyetSauHoiGia(yc) {
  return docSo(yc?.trangThai) === TRANG_THAI_YEU_CAU.DA_DUYET && baoGiaHieuLuc(yc).length > 0;
}

/**
 * Các phần của dòng phụ đầu khối (nối bằng " · "): "đã gửi 3 nhà cung cấp", "2 đã báo giá", "1 đã chốt",
 * "không chấp nhận 1". Phần không chấp nhận để động từ trước (cùng chữ với nút và tiến trình) để đọc là việc của bên
 * mình nối tiếp "đã gửi …", không hiểu nhầm thành nhà cung cấp từ chối; mọi báo giá (từ 2) đều không chấp nhận thì
 * "không chấp nhận cả n". Chưa ai báo giá thì "chưa có báo giá" (trừ khi mọi báo giá đã không chấp nhận: không còn gì
 * để chờ); chưa chốt / chưa không chấp nhận thì bỏ phần đó; chưa gửi thì chỉ "chưa gửi nhà cung cấp nào".
 * `tomTat`: tomTatBaoGia.
 */
export function chuDemBaoGia(tomTat) {
  const daGui = docSo(tomTat?.daGui);
  if (!daGui) return [t("chưa gửi nhà cung cấp nào")];
  const daBaoGia = docSo(tomTat?.daBaoGia);
  const daChot = docSo(tomTat?.daChot);
  const khongChapNhan = docSo(tomTat?.khongChapNhan);
  const het = daKhongChapNhanHet(tomTat);
  return [
    t("đã gửi {{daGui}} nhà cung cấp", { count: daGui, daGui: soVN(daGui) }),
    daBaoGia ? t("{{daBaoGia}} đã báo giá", { daBaoGia: soVN(daBaoGia) }) : het ? null : t("chưa có báo giá"),
    daChot ? t("{{daChot}} đã chốt", { daChot: soVN(daChot) }) : null,
    khongChapNhan
      ? het && khongChapNhan > 1 && !docSo(tomTat?.hetHan)
        ? t("không chấp nhận cả {{khongChapNhan}}", { khongChapNhan: soVN(khongChapNhan) })
        : t("không chấp nhận {{khongChapNhan}}", { khongChapNhan: soVN(khongChapNhan) })
      : null,
    docSo(tomTat?.hetHan) ? t("hết hạn {{hetHan}}", { hetHan: soVN(docSo(tomTat.hetHan)) }) : null,
  ].filter(Boolean);
}

/** Danh sách tên nhà cung cấp ngắn gọn: tối đa `toiDa` tên, còn lại "và n nhà cung cấp khác". */
export function chuDsNcc(ten, toiDa = 2) {
  const ds = (Array.isArray(ten) ? ten : []).filter(Boolean);
  if (ds.length <= toiDa) return ds.join(", ");
  const soKhac = ds.length - toiDa;
  return t("{{dsTen}} và {{soKhac}} nhà cung cấp khác", { dsTen: ds.slice(0, toiDa).join(", "), count: soKhac, soKhac: soVN(soKhac) });
}

// ── Hạn giao và ngày gửi yêu cầu báo giá chậm nhất ─────────────────────────────

const NGAY_ISO_VN_YC = new Intl.DateTimeFormat("en-CA", { timeZone: "Asia/Ho_Chi_Minh", year: "numeric", month: "2-digit", day: "2-digit" });
const isoVnYc = (moc) => {
  const d = moc instanceof Date ? moc : moc ? new Date(moc) : null;
  return d && !Number.isNaN(d.getTime()) ? NGAY_ISO_VN_YC.format(d) : "";
};
const hienIso = (iso) => (iso ? iso.split("-").reverse().join("/") : "");

/**
 * Ngày chậm nhất phải gửi yêu cầu báo giá để kịp hạn giao (hạn giao phải sau hạn báo giá): hạn giao − (số ngày hạn
 * báo giá + 1). Chỉ cho yêu cầu Chờ duyệt / Đã duyệt có đủ dữ liệu (API chi tiết trả `soNgayBaoGia`); còn lại null.
 * @returns `{ ngay, hanGiao, loai }` — `loai`: "conLai" (sau hôm nay), "homNay", "qua" (không còn kịp, máy chủ sắp tự từ chối)
 */
export function hanGuiBaoGia(yc, bayGio = new Date()) {
  const tt = docSo(yc?.trangThai);
  if (tt !== TRANG_THAI_YEU_CAU.CHO_DUYET && tt !== TRANG_THAI_YEU_CAU.DA_DUYET) return null;
  if (yc?.soNgayBaoGia == null) return null;
  const han = isoVnYc(yc?.ngayGiaoDuKien);
  if (!han) return null;
  const [y, m, d] = han.split("-").map(Number);
  const iso = new Date(Date.UTC(y, m - 1, d - (docSo(yc.soNgayBaoGia) + 1))).toISOString().slice(0, 10);
  const homNay = isoVnYc(bayGio);
  return { ngay: hienIso(iso), hanGiao: hienIso(han), loai: iso > homNay ? "conLai" : iso === homNay ? "homNay" : "qua" };
}

/** Lý do khi hệ thống tự từ chối (dựng theo ngôn ngữ giao diện, không hiện nguyên câu tiếng Việt đã lưu). */
export function lyDoTuChoiTuDong(yc) {
  return t("Không còn kịp hạn giao hết ngày {{ngay}} (hệ thống tự từ chối).", { ngay: hienIso(isoVnYc(yc?.ngayGiaoDuKien)) });
}

/**
 * 5 bước: Tạo yêu cầu → Quản lý kho duyệt → Gửi yêu cầu báo giá → Nhận báo giá (n/N nhà cung cấp) → Chốt đơn mua hàng.
 * Mọi báo giá đã không chấp nhận thì "Nhận báo giá" dừng ("Không chấp nhận cả n báo giá").
 * Mỗi bước `{ ma, nhan, trangThai: "xong" | "dangLam" | "chua" | "dung", phu, ngay, coGio }` (TienTrinhChungTu).
 * Mốc giờ: `ngayTao`, `ngayDuyet` (lần duyệt / từ chối gần nhất), ngày gửi báo giá sớm nhất. Ngày chốt không có ở backend.
 */
export function tinhBuocYeuCau(yc) {
  const tt = docSo(yc?.trangThai);
  const coTrangThai = yc?.trangThai != null && Object.values(TRANG_THAI_YEU_CAU).includes(tt);
  const daDuyet = [TRANG_THAI_YEU_CAU.DA_DUYET, TRANG_THAI_YEU_CAU.DA_GUI_BAO_GIA, TRANG_THAI_YEU_CAU.DA_CHUYEN_DON_MUA].includes(tt);
  const daGui = tt === TRANG_THAI_YEU_CAU.DA_GUI_BAO_GIA || tt === TRANG_THAI_YEU_CAU.DA_CHUYEN_DON_MUA;
  const daChuyen = tt === TRANG_THAI_YEU_CAU.DA_CHUYEN_DON_MUA;
  const { daGui: soDaGuiGia, tong: soNcc } = demNccDaGuiGia(yc);
  const nccChot = baoGiaDaChot(yc).map(tenNccCua).filter(Boolean);

  const tao = coTrangThai && tt === TRANG_THAI_YEU_CAU.NHAP
    ? { trangThai: "dangLam", phu: t("Nháp") }
    : { trangThai: "xong", phu: "" };

  let duyet;
  if (tt === TRANG_THAI_YEU_CAU.CHO_DUYET) {
    // Mọi quản lý kho làm việc tại kho nhận đều duyệt được, không riêng người quản lý ghi trên kho
    duyet = { nhan: t("Quản lý kho duyệt"), trangThai: "dangLam", phu: t("Chờ quản lý kho") };
  } else if (daDuyet) {
    duyet = { nhan: t("Quản lý kho duyệt"), trangThai: "xong", ngay: yc?.ngayDuyet ?? null, coGio: true };
  } else if (tt === TRANG_THAI_YEU_CAU.TU_CHOI && yc?.tuChoiTuDong && yc?.ngayPheDuyet) {
    // Đã duyệt rồi hệ thống mới tự từ chối (không còn kịp hạn giao): giữ bước duyệt, bước gửi báo giá là Đã từ chối
    duyet = { nhan: t("Quản lý kho duyệt"), trangThai: "xong", ngay: yc.ngayPheDuyet, coGio: true };
  } else if (tt === TRANG_THAI_YEU_CAU.TU_CHOI) {
    duyet = { nhan: t("Đã từ chối"), trangThai: "dung", ngay: yc?.ngayDuyet ?? null, coGio: true };
  } else {
    duyet = { nhan: t("Quản lý kho duyệt"), trangThai: "chua" };
  }

  let gui;
  if (tt === TRANG_THAI_YEU_CAU.TU_CHOI && yc?.tuChoiTuDong && yc?.ngayPheDuyet) {
    gui = { nhan: t("Đã từ chối"), trangThai: "dung", ngay: yc?.ngayDuyet ?? null, coGio: true };
  } else if (tt === TRANG_THAI_YEU_CAU.DA_DUYET) {
    // Đã hỏi giá một vòng mà không chọn được ai (máy chủ đưa yêu cầu về Đã duyệt): chờ gửi nhà cung cấp khác
    gui = { trangThai: "dangLam", phu: soNcc ? t("Chờ gửi lại cho nhà cung cấp khác") : t("Chờ nhân viên mua hàng gửi") };
  }
  else if (daGui) {
    gui = { trangThai: "xong", phu: soNcc ? t("{{soNcc}} nhà cung cấp", { count: soNcc, soNcc: soVN(soNcc) }) : "", ngay: ngayGuiBaoGia(yc), coGio: true };
  } else gui = { trangThai: "chua" };

  const chuNhan = soNcc ? t("{{soDaGuiGia}}/{{soNcc}} nhà cung cấp đã gửi giá", { count: soNcc, soDaGuiGia: soVN(soDaGuiGia), soNcc: soVN(soNcc) }) : "";
  // Mọi báo giá đã không chấp nhận: không còn chờ nhận giá nữa nên bước dừng, không "đang làm" mãi
  const tomTat = tomTatBaoGia(yc);
  const khongChapNhanHet = daKhongChapNhanHet(tomTat);
  let nhanGia;
  if (daChuyen) nhanGia = { trangThai: "xong", phu: chuNhan };
  else if (tt === TRANG_THAI_YEU_CAU.DA_GUI_BAO_GIA && khongChapNhanHet) {
    // Có báo giá hết hạn (nhà cung cấp không trả lời): nói chung là không chọn được, không gọi là "không chấp nhận"
    nhanGia = {
      trangThai: "dung",
      phu: docSo(tomTat.hetHan) > 0
        ? t("Không có báo giá nào được chọn")
        : soNcc > 1 ? t("Không chấp nhận cả {{soNcc}} báo giá", { soNcc: soVN(soNcc) }) : t("Không chấp nhận báo giá"),
    };
  } else if (tt === TRANG_THAI_YEU_CAU.DA_GUI_BAO_GIA) nhanGia = { trangThai: "dangLam", phu: chuNhan };
  else nhanGia = { trangThai: "chua" };

  return [
    { ma: "tao", nhan: t("Tạo yêu cầu"), ngay: yc?.ngayTao ?? null, coGio: true, ...tao },
    { ma: "duyet", ...duyet },
    { ma: "gui", nhan: t("Gửi yêu cầu báo giá"), ...gui },
    { ma: "nhan", nhan: t("Nhận báo giá"), ...nhanGia },
    { ma: "chot", nhan: t("Chốt đơn mua hàng"), trangThai: daChuyen ? "xong" : "chua", phu: daChuyen ? nccChot.join(", ") : "" },
  ];
}

/**
 * Quyền Phê duyệt / Từ chối, khớp backend YeuCauMuaHangService.coQuyenDuyetKho: quản trị viên mọi kho; quản lý kho
 * chỉ kho nhận của yêu cầu — được phân quyền còn hiệu lực tại kho đó (người quản lý ghi trên kho `khoNhap.quanLy`
 * luôn nằm trong số này, không được thêm quyền gì).
 *
 * @param tuyChon
 *   - `laQuanTriVien`, `laQuanLyKho`: vai trò người đang đăng nhập
 *   - `khoNhap`: kho nhận của yêu cầu (`{ id }`)
 *   - `khoPhuTrachIds`: id các kho được phân quyền còn hiệu lực (đọc từ token như backend)
 * @returns `{ duocDuyet, khacKho }` — `khacKho`: là quản lý kho nhưng không phụ trách kho nhận (hiện câu giải thích)
 */
export function quyenDuyetYeuCau({ laQuanTriVien = false, laQuanLyKho = false, khoNhap = null, khoPhuTrachIds = [] } = {}) {
  if (laQuanTriVien) return { duocDuyet: true, khacKho: false };
  if (!laQuanLyKho) return { duocDuyet: false, khacKho: false };
  const giong = (a, b) => a != null && b != null && String(a) === String(b);
  const duocPhanQuyen = (Array.isArray(khoPhuTrachIds) ? khoPhuTrachIds : []).some((id) => giong(id, khoNhap?.id));
  const duocDuyet = Boolean(khoNhap) && duocPhanQuyen;
  return { duocDuyet, khacKho: !duocDuyet };
}
