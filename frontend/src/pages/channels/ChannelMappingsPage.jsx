import { Fragment, useEffect, useId, useRef, useState } from "react";
import { Navigate, useNavigate } from "react-router-dom";
import { ChevronRight, ChevronsDownUp, ChevronsUpDown, CloudDownload, CloudUpload, Loader2, MoreHorizontal, PackageSearch, RefreshCw, SearchX } from "lucide-react";
import { toast } from "@/lib/thongBaoNhanh";
import { trangCuoiNeuVuot } from "@/lib/tinhTaiLai";
import { Button } from "@/components/ui/button";
import { Checkbox } from "@/components/ui/checkbox";
import { Switch } from "@/components/ui/switch";
import ConfirmModal from "@/components/ui/confirm-modal";
import { DropdownMenu, DropdownMenuContent, DropdownMenuItem, DropdownMenuSeparator, DropdownMenuTrigger } from "@/components/ui/dropdown-menu";
import { Popover, PopoverAnchor, PopoverContent } from "@/components/ui/popover";
import PageContainer from "@/components/backoffice/PageContainer";
import ListPageHeader from "@/components/shared/ListPageHeader";
import ListToolbar from "@/components/shared/ListToolbar";
import StatusTabs from "@/components/shared/StatusTabs";
import SearchInput from "@/components/shared/SearchInput";
import TableShell from "@/components/shared/TableShell";
import TablePagination from "@/components/shared/TablePagination";
import EmptyState from "@/components/shared/EmptyState";
import ErrorState from "@/components/shared/ErrorState";
import LoadingState from "@/components/shared/LoadingState";
import AttentionBar from "@/components/shared/AttentionBar";
import MockModeNotice from "@/components/shared/MockModeNotice";
import SyncLogDetailSheet from "@/components/channel/SyncLogDetailSheet";
import GhepBienThe from "@/components/channel/GhepBienThe";
import { AnhSanPham } from "@/components/channel/HienThiKenh";
import StatusBadge from "@/components/shared/StatusBadge";
import ToKhop from "@/components/shared/ToKhop";
import { SWITCH_CLASS } from "@/components/channel/SettingsCard";
import { NUT_CHINH, NUT_PHU } from "@/components/channel/BottomActionBar";
import { daKetNoi, trangThaiKetNoi } from "@/components/channel/ketNoiKenh";
import { taiLaiKenhDaKetNoi } from "@/components/channel/kenhDaKetNoi";
import { VUNG_CHAM_CONG_TAC } from "@/components/channel/KhuonCaiDat";
import ThaoTacDongBo from "@/components/channel/ThaoTacDongBo";
import CumThaoTacChonLoc from "@/components/channel/CumThaoTacChonLoc";
import HopDoiChieuTaiSanPham from "@/components/channel/HopDoiChieuTaiSanPham";
import ThanhNhacUyQuyen from "@/components/channel/ThanhNhacUyQuyen";
import useDongBoNgay from "@/components/channel/useDongBoNgay";
import useSanHienTai from "@/components/channel/useSanHienTai";
import {
  capNhatDongTrongTrang,
  conDongBo,
  coThayDoiChoDay,
  dongCuaTrang,
  gioChungCuaNhom,
  laChoDay,
  laMotPhanLoai,
  nhanSoPhanLoai,
  nhomDangMo,
  tinhSoSeDay,
} from "@/components/channel/nhomLienKet";
import { quyTacTonKho } from "@/components/channel/cauHinhDongBo";
import { ketQuaDayLenSan, ketQuaTaiSanPham } from "@/components/channel/ketQuaThaoTac";
import { LIEN_KET_STATUS, LIEN_KET_TABS } from "@/constants/channel";
import { SO_DONG_MAC_DINH } from "@/constants/phanTrang";
import { GHI_CHU_DU_LIEU_MAU_KENH, isChannelMock, kenhBanHangService } from "@/services/kenhBanHangService";
import useTaiDuLieu from "@/hooks/useTaiDuLieu";
import { useIsMobile } from "@/hooks/use-mobile";
import useTabTrenUrl from "@/hooks/useTabTrenUrl";
import useTaiLaiKhiQuayLai from "@/hooks/useTaiLaiKhiQuayLai";
import { getApiErrorCode, getApiErrorMessage } from "@/utils/apiError";
import { cn } from "@/lib/utils";
import { formatNumberOrDash } from "@/utils/formatters";
import { t, tDuLieu } from "@/i18n";

const TAB_MAS = LIEN_KET_TABS.map((tab) => tab.ma);
const TAB_MAC_DINH = "tat-ca";
const SEARCH_DEBOUNCE_MS = 350;
const TH = "h-10 whitespace-nowrap px-3 text-[11px] font-semibold uppercase tracking-wide text-bo-muted";
const CHECKBOX_CLASS =
  "border-slate-300 bg-white data-[state=checked]:border-bo-primary data-[state=checked]:bg-bo-primary data-[state=indeterminate]:border-bo-primary data-[state=indeterminate]:bg-bo-primary data-[state=indeterminate]:text-white";
const dangDongBo = (dong) => conDongBo(dong);
// Giá bán FCentric khác giá trên sàn (máy chủ đánh dấu lechGia, hoặc hai giá đều có mà khác nhau)
const coLechGia = (dong) =>
  Boolean(dong.lechGia || (dong.giaBanSan != null && dong.giaBan != null && Number(dong.giaBanSan) !== Number(dong.giaBan)));

/** Nhãn "Lệch giá" cạnh SKU sàn: cùng một nhãn cho dòng bảng, dòng phụ máy tính bảng dọc và thẻ điện thoại. */
function NhanLechGia({ dong, tenSan, className }) {
  return (
    <span
      // Nối chuỗi thay vì cn(): dòng bảng trên máy tính giữ đúng chuỗi lớp như trước
      className={`inline-flex items-center rounded bg-amber-50 px-1 py-0.2 text-[10.5px] font-medium text-amber-700 border border-amber-200${className ? ` ${className}` : ""}`}
      title={t("Lệch giá: FCentric {{giaBan}}đ vs {{tenSan}} {{giaBanSan}}đ", { giaBan: formatNumberOrDash(dong.giaBan), tenSan, giaBanSan: formatNumberOrDash(dong.giaBanSan) })}
    >
      {t("Lệch giá")}
    </span>
  );
}

/** Nhãn "Chờ đồng bộ" khi thay đổi thông tin / giá / ảnh ở FCentric chưa đẩy xong lên sàn. */
function NhanChoDongBo({ dong, className }) {
  const loai = [
    dong?.infoDirty ? t("thông tin") : null,
    dong?.priceDirty ? t("giá bán") : null,
    dong?.imageDirty ? t("hình ảnh") : null,
  ].filter(Boolean).join(", ");
  return (
    <span
      className={`inline-flex items-center rounded bg-sky-50 px-1 py-0.2 text-[10.5px] font-medium text-sky-700 border border-sky-200${className ? ` ${className}` : ""}`}
      title={t("Có thay đổi chưa đẩy: {{loai}}", { loai })}
    >
      {t("Chờ đồng bộ")}
    </span>
  );
}
const coSo = (n) => n !== null && n !== undefined;
/**
 * Lỗi do sàn tạm giữ tồn (Lazada giữ cho đơn chờ thanh toán / chiến dịch), không phải lỗi thật. Máy chủ dịch lý do lúc
 * đọc theo ngôn ngữ giao diện: câu tiếng Anh tương ứng có "holding stock".
 */
const laLoiTamGiu = (chiTiet) => Boolean(chiTiet) && (
  chiTiet.includes("tạm giữ tồn") ||
  chiTiet.includes("negative sellable") ||
  chiTiet.includes("mở khóa") ||
  chiTiet.includes("holding stock")
);

/**
 * Số sản phẩm mỗi trang của màn này: mỗi sản phẩm kéo theo đủ SKU, nên không cho 100 (Mở tất cả có thể ra hàng nghìn dòng).
 * Lựa chọn số dòng và chế độ "Mở tất cả" được nhớ trong trình duyệt, theo từng sàn.
 */
const SO_SAN_PHAM_MOI_TRANG = [10, 20, 50];
const nhoSoDong = (maKenh) => `fc:san-pham-kenh:${maKenh}:so-dong`;
const nhoMoTatCa = (maKenh) => `fc:san-pham-kenh:${maKenh}:mo-tat-ca`;
function docNho(khoa) {
  try {
    return window.localStorage.getItem(khoa);
  } catch {
    return null;
  }
}
function ghiNho(khoa, giaTri) {
  try {
    window.localStorage.setItem(khoa, String(giaTri));
  } catch {
    // Trình duyệt chặn lưu (cửa sổ riêng tư…): vẫn dùng được, chỉ không nhớ cho lần sau
  }
}
function soDongDaNho(maKenh) {
  const so = Number(docNho(nhoSoDong(maKenh)));
  return SO_SAN_PHAM_MOI_TRANG.includes(so) ? so : SO_DONG_MAC_DINH;
}

/** Giờ đẩy ngắn gọn: hôm nay chỉ ghi giờ, ngày khác ghi thêm ngày/tháng. */
function gioDayTon(iso) {
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return null;
  const gio = d.toLocaleTimeString("vi-VN", { hour: "2-digit", minute: "2-digit" });
  return d.toDateString() === new Date().toDateString() ? gio : `${gio} ${d.toLocaleDateString("vi-VN", { day: "2-digit", month: "2-digit" })}`;
}

/**
 * Ô "Đã đẩy lên sàn": số sàn đã nhận ở lần đẩy thành công gần nhất. Dòng dưới: "→ sẽ đẩy N" (cam) khi đang chờ đẩy,
 * nếu không thì giờ đẩy — trong nhóm chỉ ghi khi khác giờ chung đã ghi ở hàng sản phẩm (`gioNhom`).
 */
function OTonDaDay({ dong, seDay, gioNhom = null }) {
  const SAN = useSanHienTai();
  if (!dangDongBo(dong)) return <span className="text-bo-muted">—</span>;
  const daDay = dong.soLuongDaDay;
  const choDay = laChoDay(dong, seDay);
  const gioRieng = coSo(daDay) && dong.ngayDayTonCuoi ? gioDayTon(dong.ngayDayTonCuoi) : null;
  const gio = gioRieng && gioRieng !== gioNhom ? gioRieng : null;
  const laShopify = String(SAN?.maKenh ?? "").toUpperCase() === "SHOPIFY";
  const lechKhaDungShopify = laShopify && coSo(seDay) && coSo(dong.soLuongKhaDung) && Number(seDay) < Number(dong.soLuongKhaDung);
  const tooltipDaDay = [
    gioRieng ? t("{{ten}} đã nhận lúc {{gioRieng}}", { ten: SAN.ten, gioRieng }) : null,
    lechKhaDungShopify ? t("Shopify chỉ đẩy tồn từ các kho đã bật ánh xạ trên kênh.") : null,
  ].filter(Boolean).join(" · ");
  return (
    <div className="flex flex-col items-end">
      {coSo(daDay) ? (
        <span className="tabular-nums text-bo-foreground" title={tooltipDaDay || undefined}>
          {formatNumberOrDash(daDay)}
        </span>
      ) : (
        <span className="text-[13px] text-bo-muted">{t("Chưa đẩy")}</span>
      )}
      {choDay ? (
        <span className="text-[12px] font-medium tabular-nums text-amber-600">{coSo(seDay) ? t("→ sẽ đẩy {{seDay}}", { seDay: formatNumberOrDash(seDay) }) : t("Chờ đẩy")}</span>
      ) : gio ? (
        <span className="text-[12px] tabular-nums text-slate-400">{gio}</span>
      ) : null}
    </div>
  );
}

/** Một mục đếm ở hàng sản phẩm: chấm màu + "N trạng thái". */
function DemTrangThai({ so, nhan, mau, className, truoc }) {
  return (
    <span className={cn("inline-flex items-center gap-1.5 whitespace-nowrap", className)}>
      <span className={cn("size-1.5 shrink-0 rounded-full", mau)} aria-hidden="true" />
      <span>
        {truoc ? `${truoc} ` : null}
        <span className="tabular-nums">{formatNumberOrDash(so)}</span> {nhan}
      </span>
    </span>
  );
}

/**
 * Sản phẩm đã liên kết với gian hàng Shopify, gom theo sản phẩm: ảnh, SKU, tồn khả dụng, số hiện trên Shopify,
 * công tắc đồng bộ từng dòng, chọn nhiều dòng để bật/tắt, ghép biến thể khác ngay tại dòng.
 * Đầu trang (PA1 chốt 19/10/2026): ⋯ (Tải sản phẩm từ sàn, Đưa sản phẩm lên sàn) và "Đồng bộ ngay" kèm tiến độ,
 * chung một đợt với Tổng quan và Đơn hàng; đợt xong thì bảng tự tải lại.
 * Phân trang theo sản phẩm (máy chủ trả mỗi sản phẩm kèm đủ SKU), nên đổi số dòng hay chuyển trang
 * không cắt một sản phẩm ra hai nơi; số ở hàng sản phẩm luôn tính trên đủ các SKU khớp bộ lọc.
 */
export default function ChannelMappingsPage() {
  const navigate = useNavigate();
  const SAN = useSanHienTai();
  // Sàn kết nối bằng khóa (Shopify) vs sàn ủy quyền (Lazada, TikTok Shop)
  const coDuaLen = SAN?.kieuKetNoi === "khoa";
  // Sàn hỗ trợ đưa sản phẩm FCentric lên: Shopify, Lazada, Shopee và TikTok Shop
  const hoTroDuaLen = coDuaLen
    || SAN?.maKenh?.toUpperCase() === "LAZADA"
    || SAN?.maKenh?.toUpperCase() === "SHOPEE"
    || SAN?.maKenh?.toUpperCase() === "SHOPEE_OFFICIAL"
    || SAN?.maKenh?.toUpperCase() === "TIKTOK"
    || SAN?.maKenh?.toUpperCase() === "TIKTOK_SHOP";
  const NHO_SO_DONG = nhoSoDong(SAN.maKenh);
  const NHO_MO_TAT_CA = nhoMoTatCa(SAN.maKenh);
  const [tab, setTab] = useTabTrenUrl(TAB_MAS, TAB_MAC_DINH);
  const tabTrangThai = LIEN_KET_TABS.find((tb) => tb.ma === tab)?.trangThai ?? null;
  const [searchText, setSearchText] = useState("");
  const [tuKhoa, setTuKhoa] = useState("");
  const [trang, setTrang] = useState(() => ({ page: 0, size: soDongDaNho(SAN.maKenh) }));

  // 4 GET khi mở Màn Liên kết sản phẩm & Tồn kho: kiểm tra kết nối -> quy tắc tồn -> số liệu tổng quan -> danh sách sản phẩm phân nhóm kèm SKU
  const cfg = useTaiDuLieu(() => kenhBanHangService.getKetNoi(SAN.maKenh), `ket-noi|${SAN.maKenh}`);
  const ketNoi = daKetNoi(cfg.data);
  const hetHanUyQuyen = !coDuaLen && trangThaiKetNoi(cfg.data) === "het_han";
  const ch = useTaiDuLieu(() => kenhBanHangService.getCauHinhDongBo(SAN.maKenh), `cau-hinh-dong-bo|${SAN.maKenh}`, { enabled: ketNoi });
  const tq = useTaiDuLieu(() => kenhBanHangService.getTongQuan(SAN.maKenh), `tong-quan|${SAN.maKenh}`, { enabled: ketNoi });
  const ds = useTaiDuLieu(
    () =>
      kenhBanHangService.filterLienKetTheoSanPham(SAN.maKenh, { page: trang.page, size: trang.size, search: tuKhoa, trangThai: tabTrangThai }),
    `${SAN.maKenh}|${tab}|${tuKhoa}|${trang.page}|${trang.size}`,
    { enabled: ketNoi },
  );

  const [dangChay, setDangChay] = useState(null); // { ten, id? }
  const dangChayRef = useRef(null);
  const moGhepSauMenuRef = useRef(null); // dòng sẽ mở ô ghép khi menu ⋯ đóng xong
  const [hoiDayLen, setHoiDayLen] = useState(false);
  const [chiTietId, setChiTietId] = useState(null);
  const [ghepId, setGhepId] = useState(null); // dòng đang mở ô ghép biến thể khác
  const [chon, setChon] = useState(() => new Set());
  // Mở/thu gọn (chốt 21/10): mặc định thu gọn. `moTatCa` là chế độ (nhớ trong trình duyệt, giữ khi sang trang);
  // `ngoaiLe` là nhóm người dùng tự lật ngược chế độ. Đổi tab / tìm kiếm thì xóa ngoại lệ, giữ chế độ.
  const [moTatCa, setMoTatCa] = useState(() => docNho(NHO_MO_TAT_CA) === "1");
  const [ngoaiLe, setNgoaiLe] = useState(() => new Set());
  // Đã bấm "Thu gọn tất cả" ở tab / lần tìm này: không tự mở nhóm nữa (kể cả trang sau) tới khi đổi tab hoặc từ khóa
  const [boTuMo, setBoTuMo] = useState(false);
  const [hoiNgung, setHoiNgung] = useState(null); // { tieuDe, dong: [...], xong? }
  const [hoiXoaLienKet, setHoiXoaLienKet] = useState(null); // { dong }
  const [hoiXoaNhieu, setHoiXoaNhieu] = useState(null); // { dsDong }
  const [hoiDayChon, setHoiDayChon] = useState(null); // { phamVi, dsDong, tenSpMau, soSpCha, soNgung }
  const [doiChieuTai, setDoiChieuTai] = useState({
    open: false,
    key: 0,
    sanPhamMoiTrenSan: [],
    saiLechDaLienKet: [],
  });
  const [headerBiAn, setHeaderBiAn] = useState(false);
  const headerAnchorRef = useRef(null);
  const bangRef = useRef(null);
  // Điện thoại (< 768px): danh sách thẻ thay cho bảng
  const laDienThoai = useIsMobile();

  // Theo dõi header đầu trang: chỉ bật Sticky Floating Pill ở đáy màn hình khi người dùng đã cuộn qua header
  useEffect(() => {
    const el = headerAnchorRef.current;
    if (!el || typeof window.IntersectionObserver !== "function") return undefined;
    const obs = new window.IntersectionObserver(
      ([entry]) => setHeaderBiAn(!entry.isIntersecting),
      { threshold: 0.05 },
    );
    obs.observe(el);
    return () => obs.disconnect();
  }, []);

  // Gõ tìm kiếm: chờ người dùng ngừng gõ rồi mới lọc
  useEffect(() => {
    const timer = window.setTimeout(() => {
      const moi = searchText.trim();
      if (moi === tuKhoa) return;
      setTuKhoa(moi);
      setTrang((cu) => ({ ...cu, page: 0 }));
      setChon(new Set());
      setNgoaiLe(new Set());
      setBoTuMo(false);
    }, SEARCH_DEBOUNCE_MS);
    return () => window.clearTimeout(timer);
  }, [searchText, tuKhoa]);

  // Lần tải gần nhất là tự tải ngầm khi quay lại tab: lỗi thì giữ bảng cũ, không thay bằng ô báo lỗi
  const [tuTaiNgam, setTuTaiNgam] = useState(false);
  const taiLai = (ngam) => {
    setTuTaiNgam(ngam);
    ds.reload();
    tq.reload();
  };
  const taiLaiTatCa = () => taiLai(false);
  // Quay lại tab thì tải lại ngầm (đồng bộ chạy nền ở máy chủ); không tải khi đang chạy thao tác
  useTaiLaiKhiQuayLai(() => taiLai(true), { bat: ketNoi && !ds.loading && !dangChay, lanCuoi: ds.capNhatLuc });
  // Đồng bộ ngay chạy nền ở máy chủ, chung cho cả gian hàng: xong (dù bấm ở trang nào) thì tải lại bảng ngầm
  const dongBo = useDongBoNgay(SAN.maKenh, {
    enabled: ketNoi,
    onXong: () => taiLai(true),
    // Bấm Đồng bộ ngay mà máy chủ báo hết hạn ủy quyền / chưa kết nối: đọc lại kết nối (khóa nút và hiện thanh nhắc,
    // hoặc về màn chưa kết nối) và tải lại danh sách sàn của menu bên trái
    onMatKetNoi: () => {
      cfg.reload();
      void taiLaiKenhDaKetNoi();
    },
  });
  const idLyDoHetHan = useId();
  // Thao tác gọi sàn mà máy chủ báo hết hạn ủy quyền / chưa kết nối / Shopify từ chối khóa làm mới: đọc lại kết nối
  // như khi Đồng bộ ngay gặp lỗi đó
  const khiMatKetNoi = (error) => {
    if (!["UY_QUYEN_HET_HAN", "KENH_CHUA_KET_NOI", "LAM_MOI_KHOA_LOI"].includes(getApiErrorCode(error))) return;
    cfg.reload();
    void taiLaiKenhDaKetNoi();
  };

  // Trang đang xem vượt số trang thật sau khi tải lại (sản phẩm cuối vừa đổi trạng thái) → lùi về trang cuối còn dữ liệu
  useEffect(() => {
    if (ds.loading) return;
    const trangCuoi = trangCuoiNeuVuot({
      trang: trang.page,
      kichThuoc: trang.size,
      soDong: ds.data?.content?.length ?? 0,
      tong: ds.data?.totalElements,
    });
    if (trangCuoi != null) queueMicrotask(() => setTrang((cu) => ({ ...cu, page: trangCuoi })));
  }, [ds.loading, ds.data, trang.page, trang.size]);

  // Chưa kết nối: Shopify vào thẳng Thiết lập như trước; sàn ủy quyền về màn giới thiệu 4 bước (KH mục B.5)
  if (cfg.data && !ketNoi) return <Navigate to={coDuaLen ? `${SAN.duongDan}/setup` : SAN.duongDan} replace />;

  const quyTac = ch.data ? quyTacTonKho(ch.data) : null;
  const nhom = ds.data?.content ?? [];
  const rows = dongCuaTrang(nhom);
  const tongSanPham = ds.data?.totalElements ?? 0;
  const loiTaiNgam = tuTaiNgam && ds.loiTaiLai;
  const tongQuan = tq.data;
  const chiTiet = rows.find((r) => r.id === chiTietId) ?? null;
  const dangLoc = Boolean(tuKhoa);
  const daChon = rows.filter((r) => chon.has(r.id));
  const soChonDangBat = daChon.filter(dangDongBo).length;
  const soChonDangNgung = daChon.length - soChonDangBat;
  const coSanCanDuyet = ["SHOPEE", "SHOPEE_OFFICIAL", "LAZADA", "TIKTOK", "TIKTOK_SHOP"].includes(String(SAN?.maKenh ?? "").toUpperCase());
  const khoa = Boolean(dangChay);
  const dongBoDangChay = dongBo.dangChay || dongBo.dangGui;
  // Việc gọi tới gian hàng (tải, đưa lên): không chạy chồng lên nhau, không chạy khi đang đồng bộ
  const khoaViecGianHang = khoa || !ketNoi || dongBoDangChay || hetHanUyQuyen;
  // Công tắc, Thử lại, thao tác hàng loạt: khóa khi đang lưu một thao tác trên bảng hoặc khi đợt Đồng bộ ngay đang chạy
  // (đợt đang đẩy tồn, đổi trạng thái giữa chừng thì kết quả đợt và bảng lệch nhau)
  const khoaBang = khoa || dongBoDangChay;
  const viecPhu = dangChay?.ten === "tai" ? t("Đang tải sản phẩm…") : dangChay?.ten === "day-len" ? t("Đang đưa sản phẩm lên…") : null;
  const baoDangDongBo = () => toast.warning(t("Đang đồng bộ với {{ten}}, chờ đợt này xong rồi chạy", { ten: SAN.ten }));
  // Ủy quyền hết hạn: khóa mọi việc gọi tới sàn (tải sản phẩm, Đồng bộ ngay, đẩy tồn lại, Thử lại). Thanh nhắc ở đầu trang
  // đã ghi hết hạn nên lý do không lặp thành chữ: hiện ở chú thích của nút và đọc qua aria-describedby
  const lyDoHetHan = hetHanUyQuyen ? t("Ủy quyền {{ten}} đã hết hạn, ủy quyền lại trước khi chạy.", { ten: SAN.ten }) : null;
  const moTaHetHan = lyDoHetHan ? idLyDoHetHan : undefined;
  const baoHetHan = () => toast.warning(t("Ủy quyền {{ten}} đã hết hạn, ủy quyền lại trước khi chạy", { ten: SAN.ten }));

  const chay = async (ten, viec, id) => {
    if (dangChayRef.current) return undefined;
    dangChayRef.current = ten;
    setDangChay({ ten, id });
    try {
      return await viec();
    } finally {
      dangChayRef.current = null;
      setDangChay(null);
    }
  };

  const capNhatDong = (dongMoi) => {
    if (!dongMoi?.id) return;
    // Giữ số tồn khả dụng, ảnh và biến thể đang ghép của dòng cũ khi API không trả lại các giá trị này
    // (ngừng đồng bộ chỉ đổi trạng thái, vẫn giữ ghép để bật lại đúng biến thể cũ)
    ds.setData((cu) =>
      capNhatDongTrongTrang(cu, dongMoi.id, (r) => ({
        ...r,
        ...dongMoi,
        soLuongKhaDung: dongMoi.soLuongKhaDung ?? r.soLuongKhaDung,
        soLuongSeDay: dongMoi.soLuongSeDay ?? r.soLuongSeDay,
        anhDaiDien: dongMoi.anhDaiDien ?? r.anhDaiDien,
        bienTheSanPhamId: dongMoi.bienTheSanPhamId ?? r.bienTheSanPhamId,
        maSku: dongMoi.maSku ?? r.maSku,
        tenBienThe: dongMoi.tenBienThe ?? r.tenBienThe,
        tenSanPham: dongMoi.tenSanPham ?? r.tenSanPham,
      })),
    );
  };

  const taiTuSan = () => {
    if (hetHanUyQuyen) return baoHetHan();
    if (dongBoDangChay) return baoDangDongBo();
    return chay("tai", async () => {
      try {
        const res = await kenhBanHangService.taiSanPham(SAN.maKenh);
        const kq = ketQuaTaiSanPham(res, SAN.ten);
        toast.success(kq.title, kq.message ? { description: kq.message } : undefined);
        taiLaiTatCa();
        const coSpMoi = Array.isArray(res?.sanPhamMoiTrenSan) && res.sanPhamMoiTrenSan.length > 0;
        const coSaiLech = Array.isArray(res?.saiLechDaLienKet) && res.saiLechDaLienKet.length > 0;
        if (coSpMoi || coSaiLech) {
          setDoiChieuTai((cu) => ({
            open: true,
            key: cu.key + 1,
            sanPhamMoiTrenSan: res.sanPhamMoiTrenSan || [],
            saiLechDaLienKet: res.saiLechDaLienKet || [],
          }));
        }
      } catch (error) {
        khiMatKetNoi(error);
        toast.error(getApiErrorMessage(error, t("Không tải được sản phẩm từ {{ten}}", { ten: SAN.ten })));
      }
    });
  };

  const dayLenSan = () => {
    // Hộp hỏi lại đang mở thì có thể ai đó vừa bấm Đồng bộ ngay: không chạy chồng
    if (dongBoDangChay) {
      setHoiDayLen(false);
      return baoDangDongBo();
    }
    return chay("day-len", async () => {
      try {
        const res = await kenhBanHangService.dayVaLienKetSanPham(SAN.maKenh, { chiChuaLienKet: true });
        setHoiDayLen(false);
        const kq = ketQuaDayLenSan(res, SAN.ten);
        (kq.ok ? toast.success : toast.warning)(kq.title, { description: kq.message });
        taiLaiTatCa();
      } catch (error) {
        setHoiDayLen(false);
        khiMatKetNoi(error);
        toast.error(getApiErrorMessage(error, t("Không đưa được sản phẩm lên {{ten}}", { ten: SAN.ten })));
      }
    });
  };

  /** Bật/tắt một dòng. Ngừng: bỏ khỏi đợt đẩy tồn (giữ ghép). Bật: ghép lại đúng biến thể cũ. */
  const doiDongBo = async (dong, bat) => {
    const res = await kenhBanHangService.capNhatLienKet(dong.id, {
      bienTheSanPhamId: bat ? dong.bienTheSanPhamId : null,
      choPhepDongBo: bat,
    });
    capNhatDong(res);
    return res;
  };

  /** Bật lại một dòng (cả khi bấm Hoàn tác): chỉ nhắc đẩy tồn ở lần tới khi số tồn thực sự khác sàn. */
  const batLai = (dong, hoanTac = false) => {
    if (dongBoDangChay) return baoDangDongBo();
    return chay(
      "bat-tat",
      async () => {
        try {
          const res = await doiDongBo(dong, true);
          const dongMoi = res || { ...dong, trangThaiLienKet: "da_lien_ket", choPhepDongBo: true };
          const canDayTon = laChoDay(dongMoi, soSeDay(dongMoi));
          tq.reload();
          toast.success(
            hoanTac ? t("Đã bật lại {{maSku}}", { maSku: dong.maSku }) : t("Đã bật đồng bộ {{maSku}}", { maSku: dong.maSku }),
            canDayTon
              ? { description: t("Số tồn sẽ được đẩy lên {{ten}} ở lần đồng bộ tới.", { ten: SAN.ten }) }
              : undefined,
          );
        } catch (error) {
          toast.error(getApiErrorMessage(error, t("Không bật lại được đồng bộ")));
        }
      },
      dong.id,
    );
  };

  /**
   * Công tắc một dòng. Ngừng một SKU: làm ngay, có Hoàn tác (sàn giữ nguyên số cũ nên nhắc số đó).
   * Ngừng nhiều SKU một lúc thì đi qua hộp hỏi lại (hoiNgung).
   */
  const batTat = (dong) => {
    if (dangDongBo(dong) === false) return batLai(dong);
    if (dongBoDangChay) return baoDangDongBo();
    return chay(
      "bat-tat",
      async () => {
        try {
          await doiDongBo(dong, false);
          tq.reload();
          toast.success(t("Đã ngừng đồng bộ {{maSku}}", { maSku: dong.maSku }), {
            description: coSo(dong.soLuongDaDay)
              ? t("{{ten}} giữ nguyên số {{soLuongDaDay}} đang hiện.", { ten: SAN.ten, soLuongDaDay: formatNumberOrDash(dong.soLuongDaDay) })
              : t("{{ten}} giữ nguyên số đang hiện.", { ten: SAN.ten }),
            action: { label: t("Hoàn tác"), onClick: () => batLai(dong, true) },
          });
        } catch (error) {
          toast.error(getApiErrorMessage(error, t("Không đổi được trạng thái đồng bộ")));
        }
      },
      dong.id,
    );
  };

  /** Hủy liên kết một SKU khỏi gian hàng. */
  const xacNhanXoaLienKet = async () => {
    if (!hoiXoaLienKet?.dong) return;
    const dong = hoiXoaLienKet.dong;
    return chay("xoa-lien-ket", async () => {
      try {
        await kenhBanHangService.xoaLienKet(dong.id);
        setHoiXoaLienKet(null);
        toast.success(t("Đã hủy liên kết {{sku}}", { sku: dong.maSku || dong.skuSan }));
        taiLaiTatCa();
      } catch (error) {
        toast.error(getApiErrorMessage(error, t("Không hủy được liên kết")));
      }
    });
  };

  /** Hủy liên kết nhiều SKU đã chọn trong 1 batch API duy nhất. */
  const xacNhanXoaNhieu = async () => {
    if (!hoiXoaNhieu?.dsDong?.length) return;
    const dsIds = hoiXoaNhieu.dsDong.map((d) => d.id);
    return chay("xoa-lien-ket", async () => {
      try {
        const soDaXoa = await kenhBanHangService.xoaLienKetHangLoat(SAN.maKenh, { lienKetIds: dsIds });
        const dem = Number(soDaXoa) || dsIds.length;
        setHoiXoaNhieu(null);
        setChon(new Set());
        toast.success(t("Đã hủy liên kết {{so}} SKU khỏi {{ten}}", { so: formatNumberOrDash(dem), ten: SAN.ten, count: dem }));
        taiLaiTatCa();
      } catch (error) {
        toast.error(getApiErrorMessage(error, t("Không hủy được liên kết")));
      }
    });
  };

  /** Bật hoặc ngừng nhiều dòng qua 1 batch API duy nhất (không gửi N HTTP request lẻ). */
  const doiNhieu = (dsDong, bat, xong) => {
    if (dongBoDangChay) return baoDangDongBo();
    return chay("nhieu", async () => {
      const canDoi = dsDong.filter((dong) => dangDongBo(dong) !== bat && (!bat || dong.bienTheSanPhamId));
      if (!canDoi.length) {
        xong?.();
        return;
      }
      try {
        const res = await kenhBanHangService.capNhatTrangThaiHangLoat(SAN.maKenh, {
          lienKetIds: canDoi.map((d) => d.id),
          choPhepDongBo: bat,
        });
        const capNhat = res?.dongDaCapNhat ?? [];
        capNhat.forEach(capNhatDong);
        const coCanDay = bat && capNhat.some((dongMoi) => laChoDay(dongMoi, soSeDay(dongMoi)));
        const soDoi = Number(res?.soDaDoi ?? capNhat.length);
        const loi = Number(res?.soLoi ?? 0);
        tq.reload();
        xong?.();
        const cau = bat
          ? t("Đã bật đồng bộ {{so}} SKU", { so: formatNumberOrDash(soDoi), count: soDoi })
          : t("Đã ngừng đồng bộ {{so}} SKU", { so: formatNumberOrDash(soDoi), count: soDoi });
        const ghiChu = bat && coCanDay ? t("Số tồn sẽ được đẩy lên {{ten}} ở lần đồng bộ tới.", { ten: SAN.ten }) : undefined;
        if (loi) toast.warning(cau, { description: t("{{loi}} SKU không đổi được, thử lại sau.", { loi: formatNumberOrDash(loi), count: loi }) });
        else toast.success(cau, ghiChu ? { description: ghiChu } : undefined);
      } catch (error) {
        toast.error(getApiErrorMessage(error, t("Không đổi được trạng thái đồng bộ")));
      }
    });
  };

  /** Hỏi lại trước khi ngừng nhiều SKU; chỉ tính dòng đang đồng bộ, không còn dòng nào thì báo luôn. */
  const hoiNgungNhieu = (dsDong, tieuDe, xong) => {
    if (dongBoDangChay) return baoDangDongBo();
    const dangBat = dsDong.filter(dangDongBo);
    if (!dangBat.length) return toast.info(t("Các SKU đã chọn đều đang ngừng đồng bộ"));
    setHoiNgung({ tieuDe: tieuDe(dangBat.length), dong: dangBat, xong });
  };
  const batTatNhieu = (bat) => {
    const boChon = () => setChon(new Set());
    if (bat) {
      if (!daChon.some((dong) => !dangDongBo(dong))) return toast.info(t("Các SKU đã chọn đều đang đồng bộ"));
      return doiNhieu(daChon, true, boChon);
    }
    return hoiNgungNhieu(daChon, (n) => t("Ngừng đồng bộ {{so}} SKU?", { so: formatNumberOrDash(n), count: n }), boChon);
  };
  /** Công tắc hàng sản phẩm: đang bật hết → hỏi rồi ngừng cả nhóm; còn lại (tắt hết / lưng chừng) → bật hết. */
  const batTatNhom = (g) => {
    if (g.dong.every(dangDongBo)) return hoiNgungNhieu(g.dong, (n) => t("Ngừng đồng bộ cả {{ten}} ({{so}} SKU)?", { ten: g.ten, so: formatNumberOrDash(n), count: n }));
    return doiNhieu(g.dong, true);
  };

  /** Chạy API đồng bộ chọn lọc 3 cấp (`TON` | `GIA` | `THONG_TIN_ANH` | `TRON_BO`). */
  const chayDayChonApi = (dsDong, phamVi) => {
    if (hetHanUyQuyen) return baoHetHan();
    if (dongBoDangChay) return baoDangDongBo();
    return chay("day-ton", async () => {
      try {
        const res = await kenhBanHangService.dayChonLienKet(SAN.maKenh, {
          lienKetIds: dsDong.map((d) => d.id),
          phamVi,
        });
        setHoiDayChon(null);
        setChon(new Set());
        if (res?.chayNen && res?.phienNen) {
          dongBo.nhanPhien(res.phienNen);
          toast.info(t("Đang đồng bộ {{so}} SKU với {{ten}} trong nền.", { so: formatNumberOrDash(dsDong.length), ten: SAN.ten, count: dsDong.length }));
          return;
        }
        (res?.dongDaCapNhat ?? []).forEach(capNhatDong);
        tq.reload();
        const ok = Number(res?.soThanhCong ?? 0);
        const conLoi = Number(res?.soLoi ?? 0);
        const boQua = Number(res?.soBoQuaNgung ?? 0);
        const ghiChu = [
          conLoi ? t("{{conLoi}} SKU vẫn lỗi", { conLoi: formatNumberOrDash(conLoi), count: conLoi }) : null,
          boQua ? t("bỏ qua {{boQua}} SKU đang ngừng", { boQua: formatNumberOrDash(boQua), count: boQua }) : null,
        ]
          .filter(Boolean)
          .join(", ");
        if (res?.loiKenh) {
          toast.error(t("Dừng giữa chừng: {{loiKenh}}", { loiKenh: tDuLieu(res.loiKenh) }), {
            description: t("Đã đẩy {{ok}} SKU trước khi dừng.", { ok: formatNumberOrDash(ok), count: ok }),
          });
        } else if (conLoi) {
          toast.warning(t("Đã đồng bộ {{ok}} SKU lên {{ten}}", { ok: formatNumberOrDash(ok), ten: SAN.ten, count: ok }), ghiChu ? { description: ghiChu } : undefined);
        } else {
          toast.success(t("Đã đồng bộ {{ok}} SKU lên {{ten}}", { ok: formatNumberOrDash(ok), ten: SAN.ten, count: ok }), ghiChu ? { description: ghiChu } : undefined);
        }
      } catch (error) {
        setHoiDayChon(null);
        khiMatKetNoi(error);
        toast.error(getApiErrorMessage(error, t("Không đồng bộ được các SKU đã chọn với {{ten}}", { ten: SAN.ten })));
      }
    });
  };

  /** Bắt đầu đồng bộ các SKU đang chọn; hỏi xác nhận khi tác động thông tin/ảnh cấp sản phẩm cha. */
  const batDauDayChon = (phamVi) => {
    if (hetHanUyQuyen) return baoHetHan();
    if (dongBoDangChay) return baoDangDongBo();
    const canDay = daChon.filter(dangDongBo);
    if (!canDay.length) {
      return toast.info(t("Các SKU đã chọn đều đang ngừng đồng bộ, bật lại trước khi đẩy tồn"));
    }
    if (phamVi === "THONG_TIN_ANH" || phamVi === "TRON_BO") {
      const spSet = new Set(canDay.map((d) => d.sanPhamId ?? d.tenSanPham ?? d.id));
      setHoiDayChon({
        phamVi,
        dsDong: daChon,
        canDayCount: canDay.length,
        soNgung: daChon.length - canDay.length,
        soSpCha: spSet.size,
        tenSpMau: canDay[0]?.tenSanPham || canDay[0]?.tenSanPhamSan || "—",
      });
      return undefined;
    }
    return chayDayChonApi(daChon, phamVi);
  };

  const thuLai = (dong) => {
    if (hetHanUyQuyen) return baoHetHan();
    if (dongBoDangChay) return baoDangDongBo();
    return chay(
      "thu-lai",
      async () => {
        try {
          const res = await kenhBanHangService.thuLaiLienKet(dong.id);
          capNhatDong(res);
          tq.reload();
          if (res?.trangThaiLienKet === "loi") toast.error(t("Vẫn lỗi: {{chiTiet}}", { chiTiet: tDuLieu(res.chiTietLoi) || t("không đẩy được tồn kho") }));
          else toast.success(t("Đã đẩy lại tồn {{maSku}}", { maSku: dong.maSku }));
        } catch (error) {
          khiMatKetNoi(error);
          toast.error(getApiErrorMessage(error, t("Không thử lại được")));
        }
      },
      dong.id,
    );
  };

  // Ghép tay 1 dòng sàn với biến thể FCentric (PUT /api/v1/kenh-ban-hang/lien-ket/{id}) -> tải lại trang nếu đổi sản phẩm cha
  const ghep = (dong, bienThe) =>
    chay(
      "ghep",
      async () => {
        try {
          const res = await kenhBanHangService.capNhatLienKet(dong.id, { bienTheSanPhamId: bienThe.id, choPhepDongBo: true });
          const sanPhamCu = nhom.find((g) => g.dong.some((d) => d.id === dong.id))?.sanPhamId ?? null;
          capNhatDong(res);
          // Biến thể của sản phẩm khác: dòng phải sang nhóm (có thể ở trang khác) của sản phẩm đó → tải lại trang
          // (như tải ngầm: lỗi thì giữ bảng đang xem, chân bảng không thay bằng ô báo lỗi)
          if (res?.sanPhamId != null && res.sanPhamId !== sanPhamCu) {
            setTuTaiNgam(true);
            ds.reload();
          }
          tq.reload();
          setGhepId(null);
          toast.success(t("Đã ghép với {{maSku}}", { maSku: bienThe.maSku }));
        } catch (error) {
          toast.error(getApiErrorMessage(error, t("Không ghép được biến thể")));
        }
      },
      dong.id,
    );

  const statusTabs = LIEN_KET_TABS.map((tb) => ({
    value: tb.ma,
    label: t(tb.label),
    tone: tb.ma === "loi" ? "danger" : tb.ma === "ngung-dong-bo" || tb.ma === "co-thay-doi" ? "warning" : undefined,
    count: tongQuan
      ? tb.ma === "tat-ca"
        ? tongQuan.tongSkuSan
        : tb.ma === "dang-dong-bo"
          ? tongQuan.daLienKet
          : tb.ma === "co-thay-doi"
            ? tongQuan.coThayDoi
            : tb.ma === "ngung-dong-bo"
              ? tongQuan.chuaLienKet
              : tongQuan.loiDongBo
      : null,
  }));
  // Chân bảng đếm theo sản phẩm, ghi kèm số SKU khớp bộ lọc đang xem (máy chủ trả `tongSku`, đúng cả khi tìm kiếm).
  // Máy chủ cũ chưa có `tongSku`: dùng số trên tab, riêng lúc tìm kiếm thì bỏ vì số trên tab không còn khớp.
  const soSkuTheoTab = coSo(ds.data?.tongSku)
    ? ds.data.tongSku
    : dangLoc
      ? null
      : (statusTabs.find((tb) => tb.value === tab)?.count ?? null);

  /** Thân bảng về đầu khi đổi trang / số dòng / bộ lọc, để không đứng giữa danh sách mới. */
  const cuonLenDau = () => bangRef.current?.closest(".bo-table-body")?.scrollTo?.({ top: 0 });
  const doiTab = (moi) => {
    setTab(moi);
    setTrang((cu) => ({ ...cu, page: 0 }));
    setChon(new Set());
    setNgoaiLe(new Set());
    setBoTuMo(false);
    cuonLenDau();
  };
  const xoaLoc = () => {
    setSearchText("");
    setTuKhoa("");
    setTrang((cu) => ({ ...cu, page: 0 }));
    setChon(new Set());
    setNgoaiLe(new Set());
    setBoTuMo(false);
    cuonLenDau();
  };
  /**
   * Liên kết trong bảng tiến độ: tab của chính trang này thì bỏ lọc rồi đổi tab tại chỗ (giống mở từ Tổng quan),
   * trang khác của gian hàng thì chuyển trang.
   */
  const den = (duongDan) => {
    const [duong, thamSo = ""] = duongDan.split("?");
    if (duong === "/products") {
      const moi = new URLSearchParams(thamSo).get("trangThai");
      xoaLoc();
      doiTab(TAB_MAS.includes(moi) ? moi : TAB_MAC_DINH);
      return;
    }
    navigate(`${SAN.duongDan}${duongDan}`);
  };
  const doiChon = (ids, them) =>
    setChon((cu) => {
      const moi = new Set(cu);
      ids.forEach((id) => (them ? moi.add(id) : moi.delete(id)));
      return moi;
    });
  const trangThaiChon = (ids) => {
    const so = ids.filter((id) => chon.has(id)).length;
    return so === 0 ? false : so === ids.length ? true : "indeterminate";
  };
  /**
   * Nhóm tự mở: tab Lỗi / Ngừng (để thấy ngay SKU cần xử lý) và khi tìm kiếm chỉ khớp một phần phân loại
   * (khớp tên sản phẩm thì máy chủ trả đủ phân loại → không tự mở).
   */
  const tuMo = (g) => tab === "loi" || tab === "ngung-dong-bo" || (dangLoc && g.dong.length < g.tongPhanLoai);
  const laMo = (g) => nhomDangMo({ moTatCa, tuMo: tuMo(g), boTuMo, laNgoaiLe: ngoaiLe.has(g.khoa) });
  const doiGon = (khoaNhom) =>
    setNgoaiLe((cu) => {
      const moi = new Set(cu);
      if (moi.has(khoaNhom)) moi.delete(khoaNhom);
      else moi.add(khoaNhom);
      return moi;
    });
  const nhomNhieu = nhom.filter((g) => !laMotPhanLoai(g));
  const tatCaDangMo = nhomNhieu.length > 0 && nhomNhieu.every(laMo);
  /** Mở tất cả / Thu gọn tất cả: đổi chế độ cho mọi trang; thu gọn thì gập cả các nhóm đang tự mở. */
  const doiMoTatCa = () => {
    const mo = !tatCaDangMo;
    setMoTatCa(mo);
    ghiNho(NHO_MO_TAT_CA, mo ? "1" : "0");
    setBoTuMo(!mo);
    setNgoaiLe(new Set());
  };

  /** Số tồn sẽ gửi ở lần đẩy tới cho dòng đang đồng bộ; ưu tiên số tính chính xác từ máy chủ (hỗ trợ đa kho Shopify). */
  const soSeDay = (dong) => tinhSoSeDay(dong, quyTac);

  /**
   * Một dòng SKU. `trongNhom`: nằm dưới hàng sản phẩm (chỉ ghi biến thể, thụt vào); `gioNhom`: giờ đẩy chung đã ghi
   * ở hàng sản phẩm. Cột Trạng thái chỉ hiện ngoại lệ (Lỗi, Ngừng đồng bộ): dòng đang đồng bộ bình thường để trống
   * vì công tắc bên cạnh đã cho biết (chốt 21/10, mỗi thông tin chỉ hiện một lần).
   */
  const metaCua = (dong) =>
    LIEN_KET_STATUS[dong.trangThaiLienKet] ?? { label: dong.trangThaiLienKet ? t("Không xác định (mã {{so}})", { so: dong.trangThaiLienKet }) : "Chưa có trạng thái" }; // i18n-giu-nguyen: nhãn đưa vào StatusBadge, thẻ tự dịch

  /** Nội dung ô Trạng thái của một SKU (dùng ở cột Trạng thái, và dưới tên sản phẩm trên máy tính bảng dọc). */
  const oTrangThai = (dong, meta, dangXuLyDong) => {
    const laTamGiu = laLoiTamGiu(dong.chiTietLoi);
    return (
      <>
        {dong.trangThaiLienKet === "da_lien_ket" ? (
          <span className="sr-only">{t(meta.label)}</span>
        ) : laTamGiu ? (
          <span className="inline-flex items-center gap-1 rounded-full bg-amber-50 px-2 py-0.5 text-xs font-medium text-amber-700 ring-1 ring-inset ring-amber-600/20" title={tDuLieu(dong.chiTietLoi)}>
            <span className="size-1.5 rounded-full bg-amber-500" />
            {t("Tạm giữ sàn")}
          </span>
        ) : (
          <StatusBadge label={meta.label} />
        )}
        {dong.trangThaiLienKet === "loi" ? (
          <div className="mt-1 flex max-w-[260px] items-baseline gap-2 text-xs">
            {dong.chiTietLoi ? (
              <span className={cn("min-w-0 truncate", laTamGiu ? "text-amber-700 font-normal" : "text-bo-danger")} title={tDuLieu(dong.chiTietLoi)}>
                {tDuLieu(dong.chiTietLoi)}
              </span>
            ) : null}
            <button
              type="button"
              disabled={khoaBang || hetHanUyQuyen}
              title={lyDoHetHan ?? undefined}
              aria-describedby={moTaHetHan}
              onClick={(event) => {
                event.stopPropagation();
                thuLai(dong);
              }}
              className="shrink-0 font-medium text-bo-primary hover:underline disabled:cursor-not-allowed disabled:opacity-50 disabled:no-underline"
            >
              {dangXuLyDong && dangChay?.ten === "thu-lai" ? t("Đang thử lại…") : t("Thử lại")}
            </button>
          </div>
        ) : dong.chiTietLoi ? (
          <p
            className={cn("mt-1 max-w-[260px] truncate text-xs", laTamGiu ? "text-amber-700 font-normal" : "text-bo-danger")}
            title={tDuLieu(dong.chiTietLoi)}
          >
            {tDuLieu(dong.chiTietLoi)}
          </p>
        ) : null}
      </>
    );
  };

  /** Nút ⋯ của một SKU (Ghép biến thể khác, Xem chi tiết, Thử lại) kèm ô ghép biến thể mở ngay dưới nút. */
  const menuThaoTac = (dong, dangXuLyDong) => (
    <Popover open={ghepId === dong.id} onOpenChange={(mo) => !mo && dangChay?.ten !== "ghep" && setGhepId(null)}>
      <PopoverAnchor asChild>
        <span className="inline-flex">
          <DropdownMenu modal={false}>
            <DropdownMenuTrigger asChild>
              <Button
                type="button"
                variant="ghost"
                disabled={khoa}
                aria-label={t("Thao tác khác cho {{sku}}", { sku: dong.maSku || dong.skuSan })}
                className="size-8 rounded-md p-0 text-bo-muted hover:bg-slate-100 hover:text-bo-foreground"
              >
                {dangXuLyDong && dangChay?.ten !== "bat-tat" ? <Loader2 className="size-4 animate-spin" /> : <MoreHorizontal className="size-4" />}
              </Button>
            </DropdownMenuTrigger>
            <DropdownMenuContent
              align="end"
              className="w-52 z-50 rounded-lg border border-bo-border bg-bo-surface p-1 shadow-lg"
              onCloseAutoFocus={(event) => {
                // Mở ô ghép sau khi menu đóng hẳn, không trả tiêu điểm về nút ⋯ (ô tìm sẽ nhận tiêu điểm)
                if (moGhepSauMenuRef.current !== dong.id) return;
                event.preventDefault();
                moGhepSauMenuRef.current = null;
                setGhepId(dong.id);
              }}
            >
              <DropdownMenuItem
                onSelect={() => {
                  moGhepSauMenuRef.current = dong.id;
                }}
                className="cursor-pointer rounded-md px-2.5 py-2 text-sm text-slate-700 focus:bg-slate-100 focus:text-slate-900"
              >
                {t("Ghép biến thể khác")}
              </DropdownMenuItem>
              <DropdownMenuItem onSelect={() => setChiTietId(dong.id)} className="cursor-pointer rounded-md px-2.5 py-2 text-sm text-slate-700 focus:bg-slate-100 focus:text-slate-900">
                {t("Xem chi tiết")}
              </DropdownMenuItem>
              {dong.trangThaiLienKet === "loi" ? (
                <>
                  <DropdownMenuSeparator className="bg-bo-border" />
                  <DropdownMenuItem disabled={khoaBang || hetHanUyQuyen} onSelect={() => thuLai(dong)} className="cursor-pointer rounded-md px-2.5 py-2 text-sm text-slate-700 focus:bg-slate-100 focus:text-slate-900">
                    {t("Thử lại")}
                  </DropdownMenuItem>
                </>
              ) : null}
              <DropdownMenuSeparator className="bg-bo-border" />
              <DropdownMenuItem
                disabled={khoaBang}
                onSelect={() => setHoiXoaLienKet({ dong })}
                className="cursor-pointer rounded-md px-2.5 py-2 text-sm text-bo-danger hover:bg-red-50 hover:text-red-700 focus:bg-red-50 focus:text-red-700"
              >
                {t("Hủy liên kết")}
              </DropdownMenuItem>
            </DropdownMenuContent>
          </DropdownMenu>
        </span>
      </PopoverAnchor>
      <PopoverContent
        align="end"
        onFocusOutside={(event) => event.preventDefault()}
        className="w-auto rounded-xl border border-bo-border bg-bo-surface p-0 shadow-lg"
      >
        <GhepBienThe
          dong={dong}
          tenSan={SAN.ten}
          dangGhep={dangChay?.ten === "ghep" && dangChay?.id === dong.id}
          onHuy={() => setGhepId(null)}
          onGhep={(bienThe) => ghep(dong, bienThe)}
        />
      </PopoverContent>
    </Popover>
  );

  const dongSku = (dong, trongNhom, gioNhom = null) => {
    const meta = metaCua(dong);
    const dangXuLyDong = dangChay?.id === dong.id;
    const choPhepBat = dangDongBo(dong) || Boolean(dong.bienTheSanPhamId);
    // Máy tính bảng dọc (cảm ứng): cột SKU FCentric, Trạng thái đã ẩn, ghi thành dòng phụ dưới tên
    const dongPhuBang = (
      <div className={cn("hidden min-w-0 cam-ung:max-lg:block", trongNhom && "pl-[30px]")}>
        <div className="flex min-w-0 flex-wrap items-center gap-1.5">
          <p className="truncate text-[12.5px] tabular-nums text-slate-500">
            {dong.maSku || "—"} · {SAN.ten} {dong.skuSan || "—"}
          </p>
          {coLechGia(dong) ? <NhanLechGia dong={dong} tenSan={SAN.ten} className="shrink-0" /> : null}
          {coThayDoiChoDay(dong) ? <NhanChoDongBo dong={dong} className="shrink-0" /> : null}
        </div>
        {dong.trangThaiLienKet !== "da_lien_ket" || Boolean(dong.chiTietLoi) ? <div className="mt-1">{oTrangThai(dong, meta, dangXuLyDong)}</div> : null}
      </div>
    );
    return (
      <tr
        key={dong.id}
        onClick={() => setChiTietId(dong.id)}
        className={cn("cursor-pointer transition-colors hover:bg-bo-surface-subtle", chon.has(dong.id) && "bg-bo-primary-soft/50")}
      >
        <td className="w-10 px-3 py-2.5" onClick={(event) => event.stopPropagation()}>
          <Checkbox
            checked={chon.has(dong.id)}
            onCheckedChange={(v) => doiChon([dong.id], v === true)}
            aria-label={t("Chọn {{sku}}", { sku: dong.maSku || dong.skuSan })}
            className={CHECKBOX_CLASS}
          />
        </td>
        <td className="max-w-[360px] px-3 py-2.5 cam-ung:max-lg:max-w-[290px]">
          {trongNhom ? (
            <>
              <p className="truncate pl-[30px] text-bo-foreground">{dong.tenBienThe || dong.tenBienTheSan || "—"}</p>
              {dongPhuBang}
            </>
          ) : (
            <div className="flex min-w-0 items-center gap-2.5">
              <AnhSanPham src={dong.anhDaiDien} />
              <div className="min-w-0">
                <p className="truncate font-medium text-bo-heading">
                  <ToKhop text={dong.tenSanPham || dong.tenSanPhamSan || "—"} tu={tuKhoa} />
                </p>
                <p className="truncate text-[13px] text-bo-muted">{dong.tenBienThe || dong.tenBienTheSan || "—"}</p>
                {dongPhuBang}
              </div>
            </div>
          )}
        </td>
        <td className="whitespace-nowrap px-3 py-2.5 cam-ung:max-lg:hidden">
          <p className="text-[13.5px] text-bo-foreground">
            <ToKhop text={dong.maSku || "—"} tu={tuKhoa} />
          </p>
          <div className="flex flex-wrap items-center gap-1.5">
            <p className="text-[12.5px] tabular-nums text-slate-400">
              {SAN.ten} <ToKhop text={dong.skuSan || "—"} tu={tuKhoa} />
            </p>
            {coLechGia(dong) ? <NhanLechGia dong={dong} tenSan={SAN.ten} /> : null}
            {coThayDoiChoDay(dong) ? <NhanChoDongBo dong={dong} /> : null}
          </div>
        </td>
        <td className="whitespace-nowrap px-3 py-2.5 text-right tabular-nums text-bo-foreground">{formatNumberOrDash(dong.soLuongKhaDung)}</td>
        <td className="whitespace-nowrap px-3 py-2.5 text-right">
          <OTonDaDay dong={dong} seDay={soSeDay(dong)} gioNhom={gioNhom} />
        </td>
        <td className="px-3 py-2.5 cam-ung:max-lg:hidden">{oTrangThai(dong, meta, dangXuLyDong)}</td>
        <td className="px-3 py-2.5" onClick={(event) => event.stopPropagation()}>
          <Switch
            checked={dangDongBo(dong)}
            disabled={khoaBang || !choPhepBat}
            onCheckedChange={() => batTat(dong)}
            aria-label={t("Đồng bộ {{sku}}", { sku: dong.maSku || dong.skuSan })}
            title={choPhepBat ? undefined : t("Chưa ghép biến thể FCentric")}
            className={cn(SWITCH_CLASS, VUNG_CHAM_CONG_TAC)}
          />
        </td>
        <td className="w-12 px-2 py-2.5 text-right" onClick={(event) => event.stopPropagation()}>
          {menuThaoTac(dong, dangXuLyDong)}
        </td>
      </tr>
    );
  };

  /** Số liệu một nhóm sản phẩm, tính trên đủ SKU của nhóm (hàng sản phẩm của bảng và thẻ nhóm trên điện thoại). */
  const soLieuNhom = (g) => {
    const soNgung = g.dong.filter((d) => d.trangThaiLienKet === "chua_lien_ket").length;
    const dongLoi = g.dong.filter((d) => d.trangThaiLienKet === "loi");
    const soTamGiu = dongLoi.filter((d) => laLoiTamGiu(d.chiTietLoi)).length;
    const soLoiThat = dongLoi.length - soTamGiu;
    return {
      ids: g.dong.map((d) => d.id),
      soLoi: soLoiThat,
      soTamGiu,
      soDangDongBo: g.dong.filter((d) => d.trangThaiLienKet === "da_lien_ket").length,
      soNgung,
      soBat: g.dong.length - soNgung,
      tongKhaDung: g.dong.reduce((s, d) => s + (Number(d.soLuongKhaDung) || 0), 0),
      daDay: g.dong.filter((d) => dangDongBo(d) && coSo(d.soLuongDaDay)).map((d) => Number(d.soLuongDaDay)),
      soChoDay: g.dong.filter((d) => laChoDay(d, soSeDay(d))).length,
      batDuoc: g.dong.some((d) => dangDongBo(d) || d.bienTheSanPhamId),
    };
  };

  /** Tóm tắt cả nhóm: việc cần xử lý (lỗi, ngừng) đứng trước; đủ cả nhóm đang đồng bộ thì ghi gọn một cụm. */
  const tomTatNhom = (g, { soLoi, soTamGiu, soNgung, soDangDongBo }) => (
    <span className="inline-flex flex-wrap items-center gap-x-3 gap-y-1 text-[13px] leading-5 text-bo-foreground">
      {soTamGiu ? <DemTrangThai so={soTamGiu} nhan={t("tạm giữ sàn")} mau="bg-amber-500" className="font-medium text-amber-700" /> : null}
      {soLoi ? <DemTrangThai so={soLoi} nhan={t("lỗi")} mau="bg-bo-danger" className="font-medium text-bo-danger" /> : null}
      {soNgung ? <DemTrangThai so={soNgung} nhan={t("ngừng")} mau="bg-slate-400" /> : null}
      {soDangDongBo === g.dong.length ? (
        <DemTrangThai so={soDangDongBo} nhan={t("đang đồng bộ")} mau="bg-bo-success" truoc={t("Đủ", { context: "tat_ca" })} />
      ) : soDangDongBo ? (
        <DemTrangThai so={soDangDongBo} nhan={t("đang đồng bộ")} mau="bg-bo-success" />
      ) : null}
    </span>
  );

  /** Công tắc cả nhóm: đang bật hết → ngừng cả nhóm (hỏi lại); còn lại → bật hết. Bật một phần thì ghi "3/7". */
  const congTacNhom = (g, { soBat, batDuoc }) => (
    <div className="flex items-center gap-2">
      <Switch
        checked={soBat === g.dong.length}
        disabled={khoaBang || !batDuoc}
        onCheckedChange={() => batTatNhom(g)}
        aria-label={
          soBat === g.dong.length
            ? t("Ngừng đồng bộ cả {{ten}}", { ten: g.ten })
            : t("Bật đồng bộ cả {{ten}} (đang bật {{soBat}}/{{tong}})", { ten: g.ten, soBat, tong: g.dong.length })
        }
        className={cn(SWITCH_CLASS, VUNG_CHAM_CONG_TAC)}
      />
      {soBat > 0 && soBat < g.dong.length ? (
        <span className="text-xs tabular-nums text-bo-muted" title={t("{{soBat}} trên {{tong}} phân loại đang đồng bộ", { soBat, tong: g.dong.length, count: g.dong.length })}>
          {soBat}/{g.dong.length}
        </span>
      ) : null}
    </div>
  );

  /**
   * Hàng sản phẩm (sản phẩm nhiều phân loại): bấm cả hàng để mở/đóng, chọn cả nhóm, tổng tồn, công tắc cả nhóm.
   * Số liệu tính trên đủ SKU của nhóm. Đang mở thì hàng dính dưới tiêu đề cột khi cuộn qua các phân loại.
   * Máy tính bảng dọc (cảm ứng): ô SKU trống và ô tóm tắt trạng thái ẩn, tóm tắt ghi dưới số phân loại.
   */
  const hangNhom = (g, mo, gioNhom) => {
    const st = soLieuNhom(g);
    const { ids, tongKhaDung, daDay, soChoDay } = st;
    const dinh = mo && "sticky top-10 z-[5] shadow-[inset_0_-1px_0_var(--color-bo-border)]";
    return (
      <tr key={g.khoa} onClick={() => doiGon(g.khoa)} className="group/nhom cursor-pointer">
        <td className={cn("w-10 bg-bo-row-group px-3 py-2.5 group-hover/nhom:bg-bo-row-group-hover", dinh)} onClick={(event) => event.stopPropagation()}>
          <Checkbox checked={trangThaiChon(ids)} onCheckedChange={(v) => doiChon(ids, v === true)} aria-label={t("Chọn cả {{ten}}", { ten: g.ten })} className={CHECKBOX_CLASS} />
        </td>
        <td className={cn("max-w-[360px] bg-bo-row-group px-3 py-2.5 group-hover/nhom:bg-bo-row-group-hover cam-ung:max-lg:max-w-[290px]", dinh)}>
          <div className="flex min-w-0 items-center gap-2">
            <button
              type="button"
              onClick={(event) => {
                event.stopPropagation();
                doiGon(g.khoa);
              }}
              aria-expanded={mo}
              aria-label={mo ? t("Thu gọn các phân loại của {{ten}}", { ten: g.ten }) : t("Mở các phân loại của {{ten}}", { ten: g.ten })}
              className="grid size-[22px] shrink-0 place-items-center rounded text-bo-muted hover:bg-slate-200/70 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-bo-primary/30"
            >
              <ChevronRight className={cn("size-3.5 transition-transform duration-150 motion-reduce:transition-none", mo && "rotate-90")} />
            </button>
            <AnhSanPham src={g.anh} />
            <div className="min-w-0">
              <p className="truncate font-medium text-bo-heading">
                <ToKhop text={g.ten} tu={tuKhoa} />
              </p>
              <p className="text-[13px] text-bo-muted">
                {nhanSoPhanLoai(g, formatNumberOrDash)}
                {dangLoc && g.dong.length < g.tongPhanLoai ? t(" khớp") : ""}
              </p>
              <div className="mt-0.5 hidden cam-ung:max-lg:block">{tomTatNhom(g, st)}</div>
            </div>
          </div>
        </td>
        <td className={cn("bg-bo-row-group px-3 py-2.5 group-hover/nhom:bg-bo-row-group-hover cam-ung:max-lg:hidden", dinh)} />
        <td className={cn("whitespace-nowrap bg-bo-row-group px-3 py-2.5 text-right font-medium tabular-nums text-bo-heading group-hover/nhom:bg-bo-row-group-hover", dinh)}>
          {formatNumberOrDash(tongKhaDung)}
        </td>
        <td className={cn("whitespace-nowrap bg-bo-row-group px-3 py-2.5 text-right group-hover/nhom:bg-bo-row-group-hover", dinh)}>
          <div className="flex flex-col items-end">
            <span className="font-medium tabular-nums text-bo-heading">{daDay.length ? formatNumberOrDash(daDay.reduce((s, v) => s + v, 0)) : "—"}</span>
            {soChoDay ? (
              <span className="text-[12px] font-medium tabular-nums text-amber-600">{formatNumberOrDash(soChoDay)} {t("SKU chờ đẩy", { count: soChoDay })}</span>
            ) : gioNhom ? (
              <span className="text-[12px] tabular-nums text-slate-400" title={t("Lần đẩy tồn gần nhất của sản phẩm")}>
                {gioNhom}
              </span>
            ) : null}
          </div>
        </td>
        <td className={cn("bg-bo-row-group px-3 py-2.5 group-hover/nhom:bg-bo-row-group-hover cam-ung:max-lg:hidden", dinh)}>
          {tomTatNhom(g, st)}
        </td>
        <td className={cn("bg-bo-row-group px-3 py-2.5 group-hover/nhom:bg-bo-row-group-hover", dinh)} onClick={(event) => event.stopPropagation()}>
          {congTacNhom(g, st)}
        </td>
        <td className={cn("bg-bo-row-group px-2 py-2.5 group-hover/nhom:bg-bo-row-group-hover", dinh)} />
      </tr>
    );
  };

  /**
   * Điện thoại: thẻ một SKU — ô chọn bên trái, chạm thẻ mở chi tiết đồng bộ; tên (hoặc phân loại khi nằm trong nhóm),
   * SKU FCentric · SKU sàn, khả dụng · số đã đẩy, trạng thái khi là ngoại lệ (Lỗi, Ngừng); công tắc + ⋯ bên phải.
   */
  const theSku = (dong, trongNhom) => {
    const meta = metaCua(dong);
    const dangXuLyDong = dangChay?.id === dong.id;
    const choPhepBat = dangDongBo(dong) || Boolean(dong.bienTheSanPhamId);
    const seDay = soSeDay(dong);
    const choDay = laChoDay(dong, seDay);
    return (
      <li key={dong.id} className={cn("flex items-start", chon.has(dong.id) && "bg-bo-primary-soft/50", trongNhom && "pl-6")}>
        <label className="grid h-[52px] w-11 shrink-0 cursor-pointer place-items-center">
          <Checkbox
            checked={chon.has(dong.id)}
            onCheckedChange={(v) => doiChon([dong.id], v === true)}
            aria-label={t("Chọn {{sku}}", { sku: dong.maSku || dong.skuSan })}
            className={cn("size-5", CHECKBOX_CLASS)}
          />
        </label>
        <button type="button" onClick={() => setChiTietId(dong.id)} className="grid min-w-0 flex-1 gap-0.5 py-3 text-left active:bg-bo-surface-subtle">
          {trongNhom ? (
            <span className="truncate font-medium text-bo-foreground">{dong.tenBienThe || dong.tenBienTheSan || "—"}</span>
          ) : (
            <span className="flex min-w-0 items-center gap-2.5">
              <AnhSanPham src={dong.anhDaiDien} />
              <span className="min-w-0">
                <span className="block truncate font-medium text-bo-heading">
                  <ToKhop text={dong.tenSanPham || dong.tenSanPhamSan || "—"} tu={tuKhoa} />
                </span>
                <span className="block truncate text-[13px] text-bo-muted">{dong.tenBienThe || dong.tenBienTheSan || "—"}</span>
              </span>
            </span>
          )}
          <span className="flex min-w-0 flex-wrap items-center gap-1.5">
            <span className="truncate text-[12.5px] tabular-nums text-slate-500">
              <ToKhop text={dong.maSku || "—"} tu={tuKhoa} /> · {SAN.ten} <ToKhop text={dong.skuSan || "—"} tu={tuKhoa} />
            </span>
            {coLechGia(dong) ? <NhanLechGia dong={dong} tenSan={SAN.ten} className="shrink-0" /> : null}
            {coThayDoiChoDay(dong) ? <NhanChoDongBo dong={dong} className="shrink-0" /> : null}
          </span>
          <span className="flex flex-wrap items-baseline gap-x-1.5 text-[13px] tabular-nums text-bo-muted">
            <span>
              {t("Khả dụng")} <span className="font-medium text-bo-foreground">{formatNumberOrDash(dong.soLuongKhaDung)}</span>
            </span>
            {dangDongBo(dong) ? (
              <span>
                · {coSo(dong.soLuongDaDay) ? (
                  <>
                    {t("Đã đẩy")} <span className="font-medium text-bo-foreground">{formatNumberOrDash(dong.soLuongDaDay)}</span>
                  </>
                ) : (
                  t("Chưa đẩy")
                )}
              </span>
            ) : null}
            {choDay ? <span className="font-medium text-amber-600">{coSo(seDay) ? t("→ sẽ đẩy {{seDay}}", { seDay: formatNumberOrDash(seDay) }) : t("Chờ đẩy")}</span> : null}
          </span>
          {dong.trangThaiLienKet !== "da_lien_ket" || Boolean(dong.chiTietLoi) ? (
            <span className="mt-1 flex min-w-0 flex-wrap items-center gap-x-2 gap-y-0.5">
              {laLoiTamGiu(dong.chiTietLoi) ? (
                <span className="inline-flex items-center gap-1 rounded-full bg-amber-50 px-2 py-0.5 text-xs font-medium text-amber-700 ring-1 ring-inset ring-amber-600/20">
                  <span className="size-1.5 rounded-full bg-amber-500" />
                  {t("Tạm giữ sàn")}
                </span>
              ) : (
                <StatusBadge label={meta.label} />
              )}
              {dong.chiTietLoi ? (
                <span className={cn("w-full text-xs leading-4", laLoiTamGiu(dong.chiTietLoi) ? "text-amber-700 font-normal" : "text-bo-danger")}>{tDuLieu(dong.chiTietLoi)}</span>
              ) : null}
            </span>
          ) : null}
        </button>
        <div className="flex shrink-0 items-center gap-0.5 pl-1 pr-1 pt-1">
          <span className="grid h-11 w-12 place-items-center">
            <Switch
              checked={dangDongBo(dong)}
              disabled={khoaBang || !choPhepBat}
              onCheckedChange={() => batTat(dong)}
              aria-label={t("Đồng bộ {{sku}}", { sku: dong.maSku || dong.skuSan })}
              className={cn(SWITCH_CLASS, VUNG_CHAM_CONG_TAC)}
            />
          </span>
          {menuThaoTac(dong, dangXuLyDong)}
        </div>
      </li>
    );
  };

  /** Điện thoại: thẻ một sản phẩm nhiều phân loại — chạm để mở/thu gọn các phân loại, chọn cả nhóm, công tắc cả nhóm. */
  const theNhom = (g, mo) => {
    const st = soLieuNhom(g);
    return (
      <li key={g.khoa} className="bg-bo-row-group">
        <div className="flex items-start">
          <label className="grid h-[60px] w-11 shrink-0 cursor-pointer place-items-center">
            <Checkbox
              checked={trangThaiChon(st.ids)}
              onCheckedChange={(v) => doiChon(st.ids, v === true)}
              aria-label={t("Chọn cả {{ten}}", { ten: g.ten })}
              className={cn("size-5", CHECKBOX_CLASS)}
            />
          </label>
          <button
            type="button"
            onClick={() => doiGon(g.khoa)}
            aria-expanded={mo}
            aria-label={mo ? t("Thu gọn các phân loại của {{ten}}", { ten: g.ten }) : t("Mở các phân loại của {{ten}}", { ten: g.ten })}
            className="flex min-w-0 flex-1 items-start gap-2 py-3 text-left"
          >
            <ChevronRight className={cn("mt-2.5 size-4 shrink-0 text-bo-muted transition-transform duration-150 motion-reduce:transition-none", mo && "rotate-90")} />
            <AnhSanPham src={g.anh} />
            <span className="grid min-w-0 gap-0.5">
              <span className="truncate font-medium text-bo-heading">
                <ToKhop text={g.ten} tu={tuKhoa} />
              </span>
              <span className="text-[13px] tabular-nums text-bo-muted">
                {nhanSoPhanLoai(g, formatNumberOrDash)}
                {dangLoc && g.dong.length < g.tongPhanLoai ? t(" khớp") : ""} {t("· Khả dụng")}{" "}
                <span className="font-medium text-bo-foreground">{formatNumberOrDash(st.tongKhaDung)}</span>
                {st.soChoDay ? <span className="font-medium text-amber-600"> · {formatNumberOrDash(st.soChoDay)} {t("SKU chờ đẩy", { count: st.soChoDay })}</span> : null}
              </span>
              {tomTatNhom(g, st)}
            </span>
          </button>
          <div className="flex shrink-0 items-center pr-2 pt-2">{congTacNhom(g, st)}</div>
        </div>
        {mo ? <ul className="divide-y divide-bo-border border-t border-bo-border bg-bo-surface">{g.dong.map((dong) => theSku(dong, true))}</ul> : null}
      </li>
    );
  };

  const tatCaIds = rows.map((r) => r.id);

  return (
    <PageContainer fill className="space-y-4">
      <div ref={headerAnchorRef}>
        <ListPageHeader
          title={t("Sản phẩm {{ten}}", { ten: SAN.ten })}
          actions={
            daChon.length > 0 ? (
              <CumThaoTacChonLoc
                soDaChon={daChon.length}
                soDangBat={soChonDangBat}
                soDangNgung={soChonDangNgung}
                tenSan={SAN.ten}
                dangXuLy={dangChay?.ten === "day-ton" || dangChay?.ten === "nhieu"}
                khoaBang={khoaBang}
                lyDoKhoaSan={hetHanUyQuyen ? lyDoHetHan : null}
                onBoChon={() => setChon(new Set())}
                onBatDongBo={() => batTatNhieu(true)}
                onNgungDongBo={() => batTatNhieu(false)}
                onHuyLienKet={() => setHoiXoaNhieu({ dsDong: daChon })}
                onDongBoToanGianHang={() => {
                  setChon(new Set());
                  void dongBo.batDau();
                }}
                onDayChon={batDauDayChon}
              />
            ) : (
              <ThaoTacDongBo
                tienDo={dongBo}
                tenSan={SAN.ten}
                onDen={den}
                viecPhu={viecPhu}
                khoaThaoTac={
                  !ketNoi
                    ? t("Chưa tải xong thông tin gian hàng.")
                    : lyDoHetHan || (khoa ? t("Đang lưu thay đổi trên bảng, chờ xong rồi chạy.") : false)
                }
                lyDoKhoaDongBo={hetHanUyQuyen ? t("Ủy quyền lại trước khi đồng bộ") : null}
                thaoTac={[
                  {
                    ma: "tai-san-pham",
                    nhan: t("Tải sản phẩm từ {{ten}}", { ten: SAN.ten }),
                    // Mô tả mục menu là một câu, có dấu chấm cuối (như menu ⋯ của thẻ Gian hàng)
                    moTa: coDuaLen ? t("Ghép SKU trùng với FCentric, không đổi gì trên {{ten}}.", { ten: SAN.ten }) : t("Ghép SKU trùng mã, không đổi gì trên {{ten}}.", { ten: SAN.ten }),
                    Icon: CloudDownload,
                    onChon: taiTuSan,
                  },
                  ...(hoTroDuaLen
                    ? [
                        {
                          ma: "dua-len",
                          nhan: t("Đưa sản phẩm chưa liên kết lên {{ten}}…", { ten: SAN.ten }),
                          moTa: t("Chỉ tạo mới và cập nhật sản phẩm chưa liên kết đủ, bỏ qua các sản phẩm đã đồng bộ sạch."),
                          Icon: CloudUpload,
                          onChon: () => setHoiDayLen(true),
                        },
                      ]
                    : []),
                ]}
              />
            )
          }
        />
      </div>

      <MockModeNotice show={isChannelMock} note={GHI_CHU_DU_LIEU_MAU_KENH} />
      <ThanhNhacUyQuyen san={SAN} ketNoi={cfg.data} onKhoiPhuc={() => { cfg.reload(); taiLaiTatCa(); }} />
      {/* Lý do khóa các nút gọi sàn cho trình đọc màn hình (aria-describedby); người dùng chuột đọc ở chú thích của nút */}
      {lyDoHetHan ? (
        <span id={idLyDoHetHan} className="sr-only">
          {lyDoHetHan}
        </span>
      ) : null}

      {tab !== "loi" ? (
        <AttentionBar count={tongQuan?.loiDongBo} tone="danger" actionLabel={t("Xem SKU lỗi")} onAction={() => doiTab("loi")}>
          <strong className="font-semibold">{formatNumberOrDash(tongQuan?.loiDongBo)} SKU</strong> {t("đồng bộ lỗi ở lần gần nhất.")}
        </AttentionBar>
      ) : null}

      <TableShell
        fill
        toolbar={
          <>
            <ListToolbar
              tabs={<StatusTabs label={t("Lọc SKU theo trạng thái đồng bộ")} tabs={statusTabs} value={tab} onChange={doiTab} />}
              hasFilter={dangLoc}
              onClear={xoaLoc}
            >
              <Button
                type="button"
                variant="ghost"
                onClick={doiMoTatCa}
                disabled={nhomNhieu.length === 0}
                title={nhomNhieu.length === 0 && rows.length > 0 ? t("Trang này không có sản phẩm nhiều phân loại") : undefined}
                className="h-9 gap-1.5 px-2.5 text-sm font-medium text-slate-600 hover:bg-slate-100 hover:text-bo-foreground max-sm:h-11"
              >
                {tatCaDangMo ? <ChevronsDownUp className="size-4" aria-hidden="true" /> : <ChevronsUpDown className="size-4" aria-hidden="true" />}
                {tatCaDangMo ? t("Thu gọn tất cả") : t("Mở tất cả")}
              </Button>
              <SearchInput
                label={t("Tìm sản phẩm")}
                placeholder={t("Tìm theo tên sản phẩm, SKU hoặc mã {{ten}}", { ten: SAN.ten })}
                value={searchText}
                onChange={(event) => setSearchText(event.target.value)}
                onClear={xoaLoc}
                className="sm:w-[360px]"
              />
            </ListToolbar>
            {dongBoDangChay && rows.length ? (
              <div role="status" className="flex items-center gap-2 border-b border-bo-border bg-bo-surface-subtle px-4 py-2 text-[13px] text-bo-muted">
                <RefreshCw className="size-3.5 shrink-0 animate-spin motion-reduce:animate-none" aria-hidden="true" />
                {t("Đang đồng bộ với {{ten}}: công tắc và thao tác hàng loạt tạm khóa tới khi xong.", { ten: SAN.ten })}
              </div>
            ) : null}
          </>
        }
        footer={
          (!ds.error || loiTaiNgam) && tongSanPham > 0 ? (
            <TablePagination
              page={trang.page}
              size={trang.size}
              total={tongSanPham}
              sizeLabel={t("sản phẩm")}
              totalLabel={t("sản phẩm")}
              sizeOptions={SO_SAN_PHAM_MOI_TRANG}
              sizeMenuTitle={t("Số sản phẩm mỗi trang")}
              sizeMenuNote={t("Đếm theo sản phẩm; mỗi sản phẩm luôn kèm đủ phân loại nên không bị cắt sang trang sau.")}
              totalNote={soSkuTheoTab != null ? `${formatNumberOrDash(soSkuTheoTab)} SKU` : null}
              onPageChange={(page) => {
                if (page < 0 || page === trang.page) return;
                setTrang((cu) => ({ ...cu, page }));
                setChon(new Set());
                cuonLenDau();
              }}
              onSizeChange={(size) => {
                if (size === trang.size) return;
                const boChon = chon.size;
                ghiNho(NHO_SO_DONG, size);
                setTrang({ page: 0, size });
                setChon(new Set());
                cuonLenDau();
                if (boChon) toast.info(t("Đã bỏ chọn {{boChon}} SKU khi đổi số sản phẩm mỗi trang", { boChon: formatNumberOrDash(boChon), count: boChon }));
              }}
            />
          ) : null
        }
      >
        {/* Đang lùi về trang cuối (trang vừa tải rỗng vì vượt số trang) thì hiện đang tải, không hiện ô trống */}
        {cfg.initialLoading || ds.initialLoading || (ds.loading && rows.length === 0 && trang.page > 0) ? (
          <LoadingState label={t("Đang tải sản phẩm")} />
        ) : (ds.error && !loiTaiNgam) || (cfg.error && !cfg.data) ? (
          <ErrorState description={t("Không tải được danh sách sản phẩm. Vui lòng thử lại.")} onRetry={taiLaiTatCa} />
        ) : rows.length === 0 ? (
          dangLoc ? (
            <EmptyState
              icon={SearchX}
              title={t("Không tìm thấy sản phẩm phù hợp")}
              description={t("Thử từ khóa khác hoặc xóa lọc.")}
              action={
                <Button variant="outline" onClick={xoaLoc} className={NUT_PHU}>
                  {t("Xóa lọc")}
                </Button>
              }
            />
          ) : tab !== TAB_MAC_DINH ? (
            <EmptyState
              icon={PackageSearch}
              title={t("Không có SKU nào ở trạng thái \"{{label}}\"", { label: t(LIEN_KET_TABS.find((tb) => tb.ma === tab)?.label) })}
              description={t("Chọn tab Tất cả để xem mọi SKU đã liên kết.")}
              action={
                <Button variant="outline" onClick={() => doiTab(TAB_MAC_DINH)} className={NUT_PHU}>
                  {t("Xem tất cả")}
                </Button>
              }
            />
          ) : (
            <EmptyState
              icon={PackageSearch}
              title={t("Chưa có sản phẩm nào được liên kết")}
              description={
                hoTroDuaLen
                  ? t("Tải sản phẩm từ {{ten}} để ghép theo SKU trùng với FCentric, hoặc đưa sản phẩm FCentric lên {{ten}}.", { ten: SAN.ten })
                  : t("Tải sản phẩm từ {{ten}} để ghép theo SKU trùng với FCentric.", { ten: SAN.ten })
              }
              action={
                <div className="flex flex-wrap justify-center gap-2">
                  {/* Nút bị khóa bỏ qua chuột: chú thích lý do (hết hạn ủy quyền) đặt ở phần tử bọc */}
                  <span title={lyDoHetHan ?? undefined} className="inline-flex">
                    <Button type="button" onClick={taiTuSan} disabled={khoaViecGianHang} aria-describedby={moTaHetHan} className={NUT_CHINH}>
                      {dangChay?.ten === "tai" ? <Loader2 className="size-4 animate-spin" /> : <CloudDownload className="size-4" />}
                      {t("Tải sản phẩm từ {{ten}}", { ten: SAN.ten })}
                    </Button>
                  </span>
                  {hoTroDuaLen ? (
                    <Button type="button" variant="outline" onClick={() => setHoiDayLen(true)} disabled={khoaViecGianHang} className={NUT_PHU}>
                      <CloudUpload className="size-4" />
                      {t("Đưa sản phẩm FCentric lên {{ten}}", { ten: SAN.ten })}
                    </Button>
                  ) : null}
                </div>
              }
            />
          )
        ) : laDienThoai ? (
          // Điện thoại: thẻ thay cho bảng (dựng riêng, không ẩn bằng CSS, để menu ⋯ và ô ghép biến thể không có hai bản)
          <ul ref={bangRef} className="divide-y divide-bo-border">
            <li className="flex items-center">
              <label className="flex h-11 min-w-0 flex-1 cursor-pointer items-center gap-3 pl-3 text-[13px] text-bo-muted">
                <Checkbox
                  checked={trangThaiChon(tatCaIds)}
                  onCheckedChange={(v) => doiChon(tatCaIds, v === true)}
                  aria-label={t("Chọn mọi SKU trên trang này")}
                  className={cn("size-5", CHECKBOX_CLASS)}
                />
                {t("Chọn mọi SKU trên trang")}
              </label>
            </li>
            {nhom.map((g) => (laMotPhanLoai(g) ? theSku(g.dong[0], false) : theNhom(g, laMo(g))))}
          </ul>
        ) : (
          // Máy tính bảng dọc (cảm ứng): bỏ cột SKU FCentric, Trạng thái (thành dòng phụ dưới tên sản phẩm), tiêu đề
          // "Đã đẩy lên …" xuống dòng, để bảng vừa khung không vuốt ngang
          // Viền tách (border-separate), kẻ đường ở từng ô: bảng gộp viền thì Chrome vẽ chữ của dòng đang cuộn lọt lên mép
          // dưới tiêu đề cột khi hàng sản phẩm đang mở dính dưới tiêu đề
          <table ref={bangRef} className="w-full min-w-[1000px] border-separate border-spacing-0 text-sm cam-ung:max-lg:min-w-0">
            <thead className="sticky top-0 z-10">
              <tr className="bg-bo-surface-subtle [&>th]:border-b [&>th]:border-bo-border">
                <th className={`${TH} w-10 text-left`}>
                  <Checkbox
                    checked={trangThaiChon(tatCaIds)}
                    onCheckedChange={(v) => doiChon(tatCaIds, v === true)}
                    aria-label={t("Chọn mọi SKU trên trang này")}
                    className={CHECKBOX_CLASS}
                  />
                </th>
                <th className={`${TH} text-left`}>{t("Sản phẩm")}</th>
                <th className={`${TH} text-left cam-ung:max-lg:hidden`}>SKU FCentric</th>
                <th className={`${TH} text-right`}>{t("Khả dụng")}</th>
                <th className={`${TH} text-right cam-ung:max-lg:whitespace-normal`} title={t("Số {{ten}} đã nhận ở lần đẩy tồn thành công gần nhất", { ten: SAN.ten })}>
                  {t("Đã đẩy lên {{ten}}", { ten: SAN.ten })}
                </th>
                <th className={`${TH} text-left cam-ung:max-lg:hidden`}>{t("Trạng thái")}</th>
                <th className={`${TH} text-left`}>{t("Đồng bộ")}</th>
                <th className={`${TH} w-12`}>
                  <span className="sr-only">{t("Thao tác")}</span>
                </th>
              </tr>
            </thead>
            <tbody className="[&>tr:not(:first-child)>td]:border-t [&>tr>td]:border-[#eef1f5]">
              {nhom.map((g) => {
                if (laMotPhanLoai(g)) return dongSku(g.dong[0], false);
                const mo = laMo(g);
                const gioNhom = gioChungCuaNhom(g.dong, gioDayTon);
                return (
                  <Fragment key={g.khoa}>
                    {hangNhom(g, mo, gioNhom)}
                    {mo ? g.dong.map((dong) => dongSku(dong, true, gioNhom)) : null}
                  </Fragment>
                );
              })}
            </tbody>
          </table>
        )}
      </TableShell>

      <SyncLogDetailSheet
        lienKet={chiTiet}
        open={Boolean(chiTiet)}
        onOpenChange={(mo) => !mo && setChiTietId(null)}
        quyTac={quyTac}
        tenSan={SAN.ten}
        duongDanCauHinh={`${SAN.duongDan}/settings`}
        dangXuLy={dangChay && dangChay.id === chiTiet?.id ? dangChay.ten : null}
        onThuLai={() => chiTiet && thuLai(chiTiet)}
        onBatTat={() => chiTiet && batTat(chiTiet)}
        onDoiBienThe={() => {
          if (!chiTiet) return;
          const id = chiTiet.id;
          setChiTietId(null);
          // Chờ ngăn chi tiết đóng xong (trả tiêu điểm về dòng) rồi mới mở ô ghép
          window.setTimeout(() => setGhepId(id), 350);
        }}
      />

      {/* Ngừng nhiều SKU (cả sản phẩm / chọn nhiều): sàn giữ nguyên số cũ nên vẫn bán được → hỏi lại, nói rõ hệ quả */}
      <ConfirmModal
        isOpen={Boolean(hoiNgung)}
        onClose={() => dangChay?.ten !== "nhieu" && setHoiNgung(null)}
        onConfirm={async () => {
          const hoi = hoiNgung;
          if (!hoi) return;
          await doiNhieu(hoi.dong, false, hoi.xong);
          setHoiNgung(null);
        }}
        isLoading={dangChay?.ten === "nhieu"}
        variant="warning"
        title={hoiNgung?.tieuDe ?? ""}
        description={
          hoiNgung
            ? t("FCentric sẽ không đẩy tồn kho của {{so}} SKU này lên {{ten}} nữa. {{ten}} giữ nguyên số đang hiện (tổng {{tong}}) nên khách vẫn đặt được và có thể bán vượt tồn. Liên kết vẫn giữ, bật lại là đẩy tiếp; muốn dừng bán hẳn, hãy ẩn sản phẩm trên {{ten}}.", {
                so: formatNumberOrDash(hoiNgung.dong.length),
                count: hoiNgung.dong.length,
                ten: SAN.ten,
                tong: formatNumberOrDash(hoiNgung.dong.reduce((s, d) => s + (Number(d.soLuongDaDay) || 0), 0)),
              })
            : ""
        }
        confirmText={hoiNgung ? t("Ngừng {{so}} SKU", { so: formatNumberOrDash(hoiNgung.dong.length), count: hoiNgung.dong.length }) : t("Ngừng đồng bộ", { context: "nut" })}
        cancelText={t("Hủy")}
      />

      <ConfirmModal
        isOpen={hoiDayLen}
        onClose={() => setHoiDayLen(false)}
        onConfirm={dayLenSan}
        isLoading={dangChay?.ten === "day-len"}
        variant="info"
        title={t("Đưa sản phẩm lên {{ten}}?", { ten: SAN.ten })}
        description={t("Các sản phẩm đang bán ở FCentric mà {{ten}} chưa có sẽ được tạo mới trên gian hàng thật, kèm ảnh và số tồn. Sản phẩm đã có được cập nhật thương hiệu, loại và thẻ.", { ten: SAN.ten })}
        confirmText={t("Đưa lên")}
        cancelText={t("Hủy bỏ")}
      />

      <ConfirmModal
        isOpen={Boolean(hoiXoaLienKet)}
        onClose={() => setHoiXoaLienKet(null)}
        onConfirm={xacNhanXoaLienKet}
        isLoading={dangChay?.ten === "xoa-lien-ket"}
        variant="danger"
        title={t("Hủy liên kết SKU khỏi {{ten}}?", { ten: SAN.ten })}
        description={
          hoiXoaLienKet
            ? t("Hệ thống sẽ gỡ thông tin liên kết của SKU {{sku}} khỏi gian hàng {{ten}}. Bạn có thể ghép nối lại sau.", {
                sku: hoiXoaLienKet.dong.maSku || hoiXoaLienKet.dong.skuSan,
                ten: SAN.ten,
              })
            : ""
        }
        confirmText={t("Hủy liên kết")}
        cancelText={t("Giữ lại")}
      />

      <ConfirmModal
        isOpen={Boolean(hoiXoaNhieu)}
        onClose={() => setHoiXoaNhieu(null)}
        onConfirm={xacNhanXoaNhieu}
        isLoading={dangChay?.ten === "xoa-lien-ket"}
        variant="danger"
        title={
          hoiXoaNhieu
            ? t("Hủy liên kết {{so}} SKU khỏi {{ten}}?", {
                so: formatNumberOrDash(hoiXoaNhieu.dsDong.length),
                ten: SAN.ten,
                count: hoiXoaNhieu.dsDong.length,
              })
            : ""
        }
        description={t("Hệ thống sẽ gỡ các liên kết đã chọn khỏi gian hàng này. Sản phẩm gốc trên FCentric và đơn hàng cũ vẫn được giữ nguyên.")}
        confirmText={t("Hủy liên kết")}
        cancelText={t("Giữ lại")}
      />

      <ConfirmModal
        isOpen={Boolean(hoiDayChon)}
        onClose={() => setHoiDayChon(null)}
        onConfirm={() => hoiDayChon && chayDayChonApi(hoiDayChon.dsDong, hoiDayChon.phamVi)}
        isLoading={dangChay?.ten === "day-ton"}
        variant="info"
        title={
          hoiDayChon?.phamVi === "TRON_BO"
            ? t("Đồng bộ trọn bộ lên {{ten}}?", { ten: SAN.ten })
            : t("Cập nhật thông tin và ảnh lên {{ten}}?", { ten: SAN.ten })
        }
        description={
          hoiDayChon
            ? [
                hoiDayChon.soSpCha === 1
                  ? t("Thông tin chung và ảnh chính sẽ áp dụng cho sản phẩm \"{{tenSp}}\" ({{soSku}} phân loại đã chọn).", {
                      tenSp: hoiDayChon.tenSpMau,
                      soSku: formatNumberOrDash(hoiDayChon.canDayCount),
                      count: hoiDayChon.canDayCount,
                    })
                  : t("Thông tin chung và ảnh chính sẽ áp dụng cho {{soSp}} sản phẩm ({{soSku}} phân loại đã chọn).", {
                      soSp: formatNumberOrDash(hoiDayChon.soSpCha),
                      soSku: formatNumberOrDash(hoiDayChon.canDayCount),
                      count: hoiDayChon.soSpCha,
                    }),
                coSanCanDuyet
                  ? t("Thay đổi tên, ảnh hoặc thuộc tính có thể đưa sản phẩm qua bước kiểm duyệt lại của sàn (bản đang bán vẫn hiển thị trong lúc chờ).")
                  : null,
                hoiDayChon.soNgung > 0
                  ? t("Bỏ qua {{boQua}} SKU đang ngừng đồng bộ.", {
                      boQua: formatNumberOrDash(hoiDayChon.soNgung),
                      count: hoiDayChon.soNgung,
                    })
                  : null,
              ]
                .filter(Boolean)
                .join(" ")
            : ""
        }
        confirmText={hoiDayChon?.phamVi === "TRON_BO" ? t("Đồng bộ trọn bộ") : t("Cập nhật ngay")}
        cancelText={t("Hủy bỏ")}
      />

      {doiChieuTai.open ? (
        <HopDoiChieuTaiSanPham
          key={doiChieuTai.key}
          open={doiChieuTai.open}
          onOpenChange={(mo) => setDoiChieuTai((cu) => ({ ...cu, open: mo }))}
          maKenh={SAN.maKenh}
          tenSan={SAN.ten}
          sanPhamMoiTrenSan={doiChieuTai.sanPhamMoiTrenSan}
          saiLechDaLienKet={doiChieuTai.saiLechDaLienKet}
          onHoanTat={taiLaiTatCa}
        />
      ) : null}

      {/* Sticky Floating Pill ở đáy màn hình: chỉ xuất hiện khi đã cuộn khuất Header hoặc trên thiết bị di động */}
      {daChon.length > 0 && (headerBiAn || laDienThoai) ? (
        <div className="pointer-events-none fixed inset-x-0 bottom-4 z-40 flex justify-center px-3">
          <div className="pointer-events-auto max-w-full rounded-xl border border-bo-border bg-bo-surface px-3 py-2 shadow-[0_12px_32px_-8px_rgba(16,24,40,0.22)]">
            <CumThaoTacChonLoc
              gon
              soDaChon={daChon.length}
              soDangBat={soChonDangBat}
              soDangNgung={soChonDangNgung}
              tenSan={SAN.ten}
              dangXuLy={dangChay?.ten === "day-ton" || dangChay?.ten === "nhieu"}
              khoaBang={khoaBang}
              lyDoKhoaSan={hetHanUyQuyen ? lyDoHetHan : null}
              onBoChon={() => setChon(new Set())}
              onBatDongBo={() => batTatNhieu(true)}
              onNgungDongBo={() => batTatNhieu(false)}
              onHuyLienKet={() => setHoiXoaNhieu({ dsDong: daChon })}
              onDongBoToanGianHang={() => {
                setChon(new Set());
                void dongBo.batDau();
              }}
              onDayChon={batDauDayChon}
            />
          </div>
        </div>
      ) : null}
    </PageContainer>
  );
}
