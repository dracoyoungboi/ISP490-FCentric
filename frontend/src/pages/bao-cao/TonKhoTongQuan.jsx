/**
 * TonKhoTongQuan — Router Page (không phải component)
 *
 * Tự xử lý:
 * - Đọc JWT → lấy userId
 * - Gọi /api/v1/nguoi-dung/get-by-id/{id} → lấy vaiTro + khoPhuTrach
 * - Nếu vai trò đặc quyền (admin/quan_ly_kho/...) → gọi /api/v1/kho/all
 * - Gọi thongKeHeThongService.getTonKhoTongQuan({ khoId?, keyword? })
 */

import { Fragment, useState, useEffect, useCallback, useRef, useSyncExternalStore } from "react";
import { useNavigate, useSearchParams } from "react-router-dom";
import { getKhoLamViecId } from "@/utils/khoLamViec";
import { toast } from "@/lib/thongBaoNhanh";
import { Button } from "@/components/ui/button";
import { Tooltip, TooltipContent, TooltipTrigger } from "@/components/ui/tooltip";
import {
    DropdownMenu, DropdownMenuContent,
    DropdownMenuItem, DropdownMenuTrigger,
} from "@/components/ui/dropdown-menu";
import {
    PackagePlus, Warehouse, ShieldAlert,
    ChevronDown, ChevronRight, Check, SearchX, Layers, ClipboardCheck,
} from "lucide-react";

import PageContainer from "@/components/backoffice/PageContainer";
import TableShell from "@/components/shared/TableShell";
import TablePagination from "@/components/shared/TablePagination";
import { RowActionButton, RowActions } from "@/components/shared/RowActions";
import StatusBadge from "@/components/shared/StatusBadge";
import StatusTabs from "@/components/shared/StatusTabs";
import ListPageHeader from "@/components/shared/ListPageHeader";
import ListToolbar from "@/components/shared/ListToolbar";
import EmptyState from "@/components/shared/EmptyState";
import LoadingState from "@/components/shared/LoadingState";
import ErrorState from "@/components/shared/ErrorState";
import SearchInput from "@/components/shared/SearchInput";
import NutXuatExcel from "@/components/shared/NutXuatExcel";
import useCoQuyenXuatBaoCao from "@/hooks/useCoQuyenXuatBaoCao";
import BangLoTonKho from "./BangLoTonKho";

import useTabTrenUrl from "@/hooks/useTabTrenUrl";
import useTaiLaiDanhSach from "@/hooks/useTaiLaiDanhSach";
import apiClient from "@/services/apiClient";
import { thongKeHeThongService } from "@/services/thongKeHeThongService";
import { laKhoAo, laKhoGiaoDich, laKhoHoatDong } from "@/utils/kho";
import { tinhCoMan } from "@/hooks/useCoMan";
import { SO_DONG_MAC_DINH } from "@/constants/phanTrang";
import { formatCurrency, formatNumber } from "@/utils/formatters";
import { VAI_TRO_CANH_BAO_TON, VAI_TRO_TAO_YEU_CAU_NHAP, VAI_TRO_XEM_GIA_VON } from "@/constants/vaiTroTheoNghiepVu";
import { hasAnyRole } from "@/utils/roles";
import { t, tDuLieu } from "@/i18n";

// ─── Constants ────────────────────────────────────────────────────────────────
const ROLE = {
    QUAN_TRI_VIEN: "quan_tri_vien",
    QUAN_LY_KHO: "quan_ly_kho",
    NHAN_VIEN_KHO: "nhan_vien_kho",
    NHAN_VIEN_MUA_HANG: "nhan_vien_mua_hang",
    NHAN_VIEN_BAN_HANG: "nhan_vien_ban_hang",
};

const ROLES_ALL_KHO = [
    ROLE.QUAN_TRI_VIEN,
    ROLE.QUAN_LY_KHO,
    ROLE.NHAN_VIEN_MUA_HANG,
    ROLE.NHAN_VIEN_BAN_HANG,
];

// Chọn riêng Kho Trung Chuyển (hàng đang đi đường khi chuyển kho) để theo dõi tồn: quản trị viên + quản lý kho
const ROLES_XEM_KHO_TRUNG_CHUYEN = [
    ROLE.QUAN_TRI_VIEN,
    ROLE.QUAN_LY_KHO,
];

const ALLOWED_ROLES = Object.values(ROLE);

const DROPDOWN_CONTENT_CLASS =
    "z-50 rounded-lg border border-bo-border bg-white p-1 shadow-lg";
const DROPDOWN_ITEM_CLASS =
    "cursor-pointer rounded-md px-2.5 py-1.5 text-sm text-slate-700 focus:bg-slate-100 focus:text-slate-900";
const TH_CLASS =
    "h-10 px-3 text-[11px] font-semibold uppercase tracking-wide text-bo-muted whitespace-nowrap cam-ung:max-lg:whitespace-normal";

// ─── Helpers ─────────────────────────────────────────────────────────────────

function parseJwt(token) {
    try {
        const b64 = token.split(".")[1];
        return JSON.parse(atob(b64.replace(/-/g, "+").replace(/_/g, "/")));
    } catch { return null; }
}

function parseRoles(vaiTro) {
    if (!vaiTro) return [];
    return vaiTro.includes(" ") ? vaiTro.split(" ") : [vaiTro];
}

/** Ngày hôm nay theo giờ máy, dạng yyyy-MM-dd (tên tệp Excel). */
function ngayHomNay() {
    const d = new Date();
    return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`;
}

function canSeeAllKho(roles) {
    return roles.some(r => ROLES_ALL_KHO.includes(r));
}

function canSeeKhoTrungChuyen(roles) {
    return roles.some(r => ROLES_XEM_KHO_TRUNG_CHUYEN.includes(r));
}

// Nút "Nhập kho" mở màn Tạo yêu cầu nhập hàng: cùng danh sách vai trò với màn đó (quản lý kho, nhân viên kho)
function canNhapKho(roles) {
    return roles.some(r => VAI_TRO_TAO_YEU_CAU_NHAP.includes(r));
}

// Tình trạng tồn do máy chủ tính (luật chung với Tổng quan, Chi tiết kho, Báo cáo sản phẩm, tệp Excel): so số có thể bán
// của mã ở kho với tồn tối thiểu. null: không xét (kho chưa từng nhập mã, mã ngừng kinh doanh, Kho Trung Chuyển đã hết)
// — không vào tab Hết hàng / Sắp hết hàng / Còn hàng và ô Cảnh báo.
const trangThaiTon = (item) => item.tinhTrang ?? null;

// Tên tình trạng tồn; màu thẻ tra theo tên ở constants/trangThai ("Còn hàng": biểu tượng xanh lá + chữ, viền mảnh).
// "Sắp hết hàng" (trước là "Thiếu hàng") để không trùng tên cờ "Thiếu hàng" của đơn kênh (đơn không giao được).
// i18n-giu-nguyen: nhãn đưa vào StatusBadge (badge tự dịch lúc vẽ, tra màu theo tên Việt)
const STATUS_CFG = {
    het_hang: { label: "Hết hàng" }, // i18n-giu-nguyen: nhãn StatusBadge
    thieu_hang: { label: "Sắp hết hàng" }, // i18n-giu-nguyen: nhãn StatusBadge
    con_hang: { label: "Còn hàng" }, // i18n-giu-nguyen: nhãn StatusBadge
    dang_van_chuyen: { label: "Đang vận chuyển" }, // i18n-giu-nguyen: nhãn StatusBadge
};

// Tab tình trạng tồn (bố cục A+G) — mã tab trên URL ?tinhTrang=, `key` là tinhTrang máy chủ gửi
const TRANG_THAI_FILTERS = [
    { value: "tat-ca", key: "tat_ca", label: t("Tất cả") },
    { value: "het-hang", key: "het_hang", label: t("Hết hàng") },
    { value: "thieu-hang", key: "thieu_hang", label: t("Sắp hết hàng") },
    { value: "con-hang", key: "con_hang", label: t("Còn hàng") },
];
// Đường dẫn cũ (đã lưu, chia sẻ) trước khi gộp Bình thường và Dư hàng vào Còn hàng
const TAB_CU = { "binh-thuong": "con-hang", "du-hang": "con-hang" };
const TAB_VALUES = TRANG_THAI_FILTERS.map(tt => tt.value);
// Hết hàng / Sắp hết hàng là cảnh báo tồn thấp (SRS 4.4 "Low Stock"): chỉ quản trị viên, quản lý kho, nhân viên kho.
// Nhân viên mua hàng, bán hàng vẫn xem tồn và cột Tình trạng, không có thẻ lọc và ô cảnh báo.
const TAB_CANH_BAO = ["het-hang", "thieu-hang"];
const TAB_VALUES_KHONG_CANH_BAO = TAB_VALUES.filter(v => !TAB_CANH_BAO.includes(v));
const TAB_MAC_DINH = "tat-ca";

// Dòng thuộc tab nào: cùng một hàm cho bảng và số trên tab (R1)
const khopTab = (item, tab) => {
    const cfg = TRANG_THAI_FILTERS.find(tt => tt.value === tab);
    return !cfg || cfg.key === "tat_ca" || trangThaiTon(item) === cfg.key;
};

/** Chú thích khi rê chuột vào thẻ tình trạng: số đem so với tồn tối thiểu. */
function chuThichTinhTrang(item) {
    if (item.coTheBan == null || item.tonToiThieu == null) return undefined;
    return t("Có thể bán {{so}} · tồn tối thiểu {{min}}", {
        so: formatNumber(item.coTheBan),
        min: formatNumber(item.tonToiThieu),
    });
}

// Khổ điện thoại (< 768px, như lớp md: của Tailwind): thẻ thay cho bảng. Phần lô chỉ vẽ ở một trong hai kiểu để
// không tải lô hai lần (thẻ và bảng cùng nằm trong trang, CSS ẩn một bên).
const MQ_DIEN_THOAI = "(max-width: 767.98px)";
function useLaDienThoai() {
    return useSyncExternalStore(
        (baoDoi) => {
            const mq = window.matchMedia(MQ_DIEN_THOAI);
            mq.addEventListener("change", baoDoi);
            return () => mq.removeEventListener("change", baoDoi);
        },
        () => window.matchMedia(MQ_DIEN_THOAI).matches,
    );
}

// Bề rộng cột của bảng (máy tính, chuột hoặc cảm ứng từ 1024px). Mỗi cột có bề rộng chuẩn vừa khít tiêu đề và số ở khổ
// nhỏ nhất của bậc (tổng = bề rộng tối thiểu của bảng); khung rộng hơn thì mọi cột giãn cùng tỉ lệ (đổi ra % trong
// <colgroup>), phần dư chia đều cho các cột thay vì dồn vào một cột. Ba bậc theo bề rộng KHUNG bảng (mở / thu menu trái
// cũng đổi): rộng → vừa (tiêu đề cột số 2 dòng, SKU một dòng riêng) → hẹp (bỏ cột STT và cột Kho, tên kho xuống ô sản
// phẩm); khung hẹp hơn bậc hẹp thì kéo ngang. Cột Tình trạng có lề trái 40px để thẻ không dính số tiền ở cột trước.
const BE_RONG_COT = {
    rong: { lo: 40, stt: 48, sanPham: 330, sanPhamMotKho: 400, kho: 176, onHand: 80, incoming: 98, outgoing: 100, freeToUse: 108, toiThieu: 108, giaTri: 128, tinhTrang: 184, thaoTac: 84 },
    vua: { lo: 40, stt: 40, sanPham: 276, sanPhamMotKho: 340, kho: 176, onHand: 64, incoming: 86, outgoing: 88, freeToUse: 72, toiThieu: 76, giaTri: 124, tinhTrang: 180, thaoTac: 64 },
    hep: { lo: 40, stt: 0, sanPham: 320, sanPhamMotKho: 320, kho: 0, onHand: 64, incoming: 86, outgoing: 88, freeToUse: 72, toiThieu: 76, giaTri: 124, tinhTrang: 180, thaoTac: 64 },
};
const BAC_COT = ["rong", "vua", "hep"];

/** Các cột đang vẽ của một bậc, theo thứ tự trên bảng: [mã cột, bề rộng chuẩn]. motKho: cột Kho bỏ (tên kho đã ở ô chọn kho). */
function cotCuaBang(bac, { motKho, xemGiaVon }) {
    const w = BE_RONG_COT[bac];
    return [
        ["lo", w.lo], ["stt", w.stt], ["sanPham", motKho ? w.sanPhamMotKho : w.sanPham], ["kho", motKho ? 0 : w.kho],
        ["onHand", w.onHand], ["incoming", w.incoming], ["outgoing", w.outgoing], ["freeToUse", w.freeToUse],
        ["toiThieu", w.toiThieu], ["giaTri", xemGiaVon ? w.giaTri : 0], ["tinhTrang", w.tinhTrang], ["thaoTac", w.thaoTac],
    ].filter(([, rong]) => rong > 0);
}
const tongRong = (cot) => cot.reduce((tong, [, rong]) => tong + rong, 0);

// Lên bậc rộng hơn chỉ khi khung dư hơn mức của bậc đó chừng này: thanh cuộn (trang hay thân bảng) hiện / ẩn khi đổi bậc
// làm khung xê dịch ~15px, có vùng đệm thì không nhảy qua lại giữa hai bậc
const DEM_LEN_BAC = 24;

/** Bậc rộng nhất còn vừa khung; chưa đo được khung (0) thì coi như rộng. bacTruoc: bậc đang vẽ, để giữ vùng đệm khi lên bậc. */
function chonBacCot(rongKhung, tuyChon, bacTruoc) {
    if (!rongKhung) return "rong";
    const bac = BAC_COT.find((b) => tongRong(cotCuaBang(b, tuyChon)) <= rongKhung) ?? "hep";
    const lenBac = bacTruoc && BAC_COT.includes(bacTruoc) && BAC_COT.indexOf(bac) < BAC_COT.indexOf(bacTruoc);
    return lenBac && rongKhung < tongRong(cotCuaBang(bac, tuyChon)) + DEM_LEN_BAC ? bacTruoc : bac;
}

// Chỗ chừa cho thanh cuộn dọc của thân bảng khi đo bề rộng (thanh cuộn Windows ~15px)
const CHO_THANH_CUON = 16;

/**
 * Bậc cột của bảng: "camUng" (máy tính bảng cảm ứng dọc, bố cục riêng) hoặc rong / vua / hep theo bề rộng thân bảng.
 * Đo offsetWidth của thân bảng (gồm cả thanh cuộn dọc) rồi trừ chỗ cho thanh cuộn: số đo không đổi khi thanh cuộn
 * hiện / ẩn (bảng đổi bậc thì cao thấp khác nhau), nên không nhảy qua lại giữa hai bậc. Trả về bậc chứ không trả số đo:
 * kéo giãn cửa sổ chỉ vẽ lại trang khi bậc đổi. Gắn ref trả về vào phần tử con trực tiếp của thân bảng.
 */
function useBacCot({ motKho, xemGiaVon }) {
    const [phanTu, setPhanTu] = useState(null);
    const bacTruoc = useRef(null);
    const than = phanTu?.parentElement ?? null;
    const theoDoi = useCallback((baoDoi) => {
        const huy = [];
        if (than && typeof ResizeObserver !== "undefined") {
            const quanSat = new ResizeObserver(baoDoi);
            quanSat.observe(than);
            huy.push(() => quanSat.disconnect());
        }
        window.addEventListener("resize", baoDoi);
        huy.push(() => window.removeEventListener("resize", baoDoi));
        // Máy 2-trong-1 chuyển chế độ máy tính bảng: thuộc tính data-cam-ung đổi mà bề rộng không đổi
        const doiCamUng = new MutationObserver(baoDoi);
        doiCamUng.observe(document.documentElement, { attributes: true, attributeFilter: ["data-cam-ung"] });
        huy.push(() => doiCamUng.disconnect());
        return () => huy.forEach((ham) => ham());
    }, [than]);
    const bac = useSyncExternalStore(theoDoi, () => {
        if (tinhCoMan() === "mtbDoc") return "camUng";
        return chonBacCot(than ? than.offsetWidth - CHO_THANH_CUON : 0, { motKho, xemGiaVon }, bacTruoc.current);
    });
    useEffect(() => {
        bacTruoc.current = bac;
    }, [bac]);
    return [setPhanTu, bac];
}

// ─── PAGE COMPONENT ───────────────────────────────────────────────────────────
export default function TonKhoTongQuan() {
    const coQuyenXuat = useCoQuyenXuatBaoCao();
    const navigate = useNavigate();
    // Kho đang xem là BỘ LỌC của báo cáo, tách khỏi nơi làm việc (selected_kho_id, header kho_id):
    // chọn kho ở đây chỉ ghi lên đường dẫn (?kho=<id> hoặc ?kho=tat-ca) để tải lại / chia sẻ vẫn giữ kho đang xem,
    // không đổi nơi làm việc. Vào trang lần đầu: theo ?kho= (vd. bấm từ Tổng quan), không có thì mở ở nơi làm việc.
    const [searchParams, setSearchParams] = useSearchParams();
    const khoTuDuongDan = useRef(searchParams.get("kho"));

    // ── Auth state ──────────────────────────────────────────────────────────
    const [userId, setUserId] = useState(null);
    const [userRoles, setUserRoles] = useState([]);
    const [khoList, setKhoList] = useState([]);
    const [khoAoIds, setKhoAoIds] = useState(() => new Set());
    const [loadingAuth, setLoadingAuth] = useState(true);
    const [authError, setAuthError] = useState(null);

    // ── Filter state ────────────────────────────────────────────────────────
    const [selectedKhoId, setSelectedKhoId] = useState(null);
    const [keyword, setKeyword] = useState("");
    // Từ khóa của dữ liệu đang hiện (ô tìm kiếm chỉ áp dụng khi bấm Enter, như cũ)
    const [tuKhoaDaApDung, setTuKhoaDaApDung] = useState("");
    const xemCanhBao = hasAnyRole(VAI_TRO_CANH_BAO_TON);
    // Giá trị tồn tính theo giá vốn lô: nhân viên bán hàng không thấy (máy chủ cũng không gửi, SRS 2.4.1)
    const xemGiaVon = hasAnyRole(VAI_TRO_XEM_GIA_VON);
    // Tab tình trạng trên URL (?tinhTrang=); giữ nguyên ?kho= từ Tổng quan
    const [trangThaiFilter, setTrangThaiFilter] = useTabTrenUrl(
        xemCanhBao ? TAB_VALUES : TAB_VALUES_KHONG_CANH_BAO, TAB_MAC_DINH, { ten: "tinhTrang" });
    // Liên kết cũ ?tinhTrang=binh-thuong | du-hang: mở tab Còn hàng thay vì rơi về Tất cả
    const tabCu = TAB_CU[searchParams.get("tinhTrang")];
    useEffect(() => {
        if (tabCu) setTrangThaiFilter(tabCu);
    }, [tabCu, setTrangThaiFilter]);

    // ── Data state ──────────────────────────────────────────────────────────
    const [data, setData] = useState([]);
    const [loading, setLoading] = useState(false);
    const [hasLoaded, setHasLoaded] = useState(false);
    const [loadError, setLoadError] = useState(null);
    const requestIdRef = useRef(0);

    // Phân trang tại chỗ (API trả hết các dòng của kho + từ khóa)
    const [page, setPage] = useState(0);
    const [pageSize, setPageSize] = useState(SO_DONG_MAC_DINH);

    // Dòng đang mở xem lô (khóa "khoId-bienTheId", mở được nhiều dòng). Đổi kho, tab, trang, số dòng hay từ khóa thì
    // thu gọn hết; bấm ⟳ / quay lại tab thì giữ nguyên.
    const [dongMo, setDongMo] = useState([]);
    // Lô đã tải của từng dòng: { khóa: { lanTai, ds } }. lanTaiLo tăng mỗi lần bảng tải xong: dòng đang mở tải lại lô,
    // dòng đang đóng tải lại khi mở ra.
    const [loNho, setLoNho] = useState({});
    const [lanTaiLo, setLanTaiLo] = useState(0);
    const nhoLo = useCallback((khoa, giaTri) => setLoNho((cu) => ({ ...cu, [khoa]: giaTri })), []);
    const batTatLo = (khoa) => setDongMo((cu) => (cu.includes(khoa) ? cu.filter((k) => k !== khoa) : [...cu, khoa]));
    const thuGonLo = () => setDongMo([]);
    const laDienThoai = useLaDienThoai();

    const initDone = useRef(false);

    // STEP 0 — đọc userId từ JWT
    useEffect(() => {
        const token = localStorage.getItem("access_token");
        if (!token) { setAuthError(t("Chưa đăng nhập.")); setLoadingAuth(false); return; }
        const claims = parseJwt(token);
        if (claims?.id) setUserId(claims.id);
        else { setAuthError(t("Phiên đăng nhập không hợp lệ, vui lòng đăng nhập lại.")); setLoadingAuth(false); }
    }, []);

    // STEP 1 — lấy thông tin user + danh sách kho
    useEffect(() => {
        if (!userId || initDone.current) return;
        initDone.current = true;

        setLoadingAuth(true);
        apiClient.get(`/api/v1/nguoi-dung/get-by-id/${userId}`)
            .then(async (res) => {
                const nd = res.data?.data;
                const roles = parseRoles(nd?.vaiTro);
                setUserRoles(roles);

                const xemMoiKho = canSeeAllKho(roles);
                let khos = [];
                if (xemMoiKho) {
                    const r = await apiClient.get("/api/v1/kho/all");
                    khos = r.data?.data ?? [];
                } else {
                    khos = (nd?.khoPhuTrach ?? [])
                        .filter(p => p.trangThai === 1)
                        .map(p => p.kho)
                        .filter(Boolean);
                }
                // Dòng của Kho Trung Chuyển không tạo yêu cầu nhập được (kho ảo)
                setKhoAoIds(new Set(khos.filter(laKhoAo).map(k => k.id)));
                // Bỏ kho ngừng hoạt động; Kho Trung Chuyển chỉ quản trị viên + quản lý kho chọn được, xếp cuối danh sách
                const xemTrungChuyen = canSeeKhoTrungChuyen(roles);
                khos = [
                    ...khos.filter(laKhoGiaoDich),
                    ...(xemTrungChuyen ? khos.filter(k => laKhoAo(k) && laKhoHoatDong(k)) : []),
                ];
                setKhoList(khos);

                const khoUrl = khoTuDuongDan.current;
                const khoUrlId = Number(khoUrl);
                if (khoUrl === "tat-ca" && xemMoiKho) {
                    setSelectedKhoId(null);
                } else if (khoUrlId && khos.some(k => k.id === khoUrlId)) {
                    setSelectedKhoId(khoUrlId);
                } else if (khos.length === 1) {
                    setSelectedKhoId(khos[0].id);
                } else {
                    const savedId = getKhoLamViecId();
                    if (savedId && khos.some(k => k.id === savedId)) {
                        setSelectedKhoId(savedId);
                    } else if (!xemMoiKho && khos.length > 0) {
                        // Nhân viên kho bắt buộc chọn một kho (API không có "Tất cả kho")
                        setSelectedKhoId(khos[0].id);
                    }
                }
            })
            .catch(() => setAuthError(t("Không thể tải thông tin tài khoản.")))
            .finally(() => setLoadingAuth(false));
    }, [userId]);

    // STEP 2 — gọi API getTonKhoTongQuan
    // silent: tải lại ngầm (nút ⟳ / quay lại tab) — giữ bảng đang xem; lỗi thì ném ra cho chân bảng báo
    const loadTonKho = useCallback(async ({ khoId, kw, silent = false } = {}) => {
        // Đổi kho liên tiếp có thể chạy 2 yêu cầu cùng lúc: chỉ nhận kết quả của yêu cầu mới nhất
        const requestId = ++requestIdRef.current;
        if (!silent) setLoading(true);
        try {
            const params = {};
            if (khoId) params.khoId = khoId;
            if (kw) params.keyword = kw;

            // Phần đang kiểm kê (nhãn phụ, không đổi số tồn) tải song song, không bắt bảng chờ; lỗi thì bỏ qua
            const hoiKiemKe = thongKeHeThongService.getDangKiemKe(khoId ? { khoId } : {}).catch(() => null);
            const res = await thongKeHeThongService.getTonKhoTongQuan(params);
            if (requestId !== requestIdRef.current) return;
            const rows = res.data?.data ?? [];
            setData(rows);
            setLanTaiLo((n) => n + 1);
            hoiKiemKe.then((kiem) => {
                const ds = kiem?.data?.data ?? [];
                if (requestId !== requestIdRef.current || ds.length === 0) return;
                const theoMa = new Map(ds.map((d) => [`${d.khoId}-${d.bienTheId}`, d]));
                setData((cu) => cu.map((r) => {
                    const d = theoMa.get(`${r.khoId}-${r.bienTheId}`);
                    return d ? { ...r, dangKiemKe: d } : r;
                }));
            });
            setTuKhoaDaApDung(kw ?? "");
            setLoadError(null);
            setHasLoaded(true);
        } catch (err) {
            if (requestId !== requestIdRef.current) return;
            if (silent) throw err;
            // Không giữ dòng + tổng của lần tải trước (R9). Giữ lỗi để ô lỗi phân biệt 403 (không có quyền: không
            // "Thử lại", không thông báo nhanh)
            setData([]);
            setLoadError(err);
            if (err?.response?.status !== 403) toast.error(err?.response?.data?.message ?? t("Không thể tải dữ liệu tồn kho"));
        } finally {
            if (requestId === requestIdRef.current) setLoading(false);
        }
    }, []);

    const autoLoaded = useRef(false);

    // Auto-load khi auth xong — chỉ chạy một lần duy nhất như hành vi cũ
    // (đổi kho ở dropdown đã tự gọi loadTonKho).
    useEffect(() => {
        if (loadingAuth || authError || autoLoaded.current) return;
        autoLoaded.current = true;
        const khoId = selectedKhoId ?? (khoList.length === 1 ? khoList[0].id : undefined);
        // Hoãn qua microtask để tránh setState đồng bộ trong effect
        // (react-hooks/set-state-in-effect); dữ liệu vẫn tải ngay sau khi xác thực.
        queueMicrotask(() => loadTonKho({ khoId }));
    }, [loadingAuth, authError, selectedKhoId, khoList, loadTonKho]);

    // Bấm nút Lọc
    const handleFilter = () => {
        setPage(0);
        thuGonLo();
        const khoId = selectedKhoId ?? (khoList.length === 1 ? khoList[0].id : undefined);
        loadTonKho({ khoId, kw: keyword.trim() || undefined });
    };

    // Gõ là lọc: ngừng gõ 350 ms thì tải lại với từ khóa mới (Enter vẫn lọc ngay); chưa tải xong lần đầu thì chờ
    useEffect(() => {
        if (!hasLoaded) return undefined;
        const kw = keyword.trim();
        if (kw === tuKhoaDaApDung) return undefined;
        const hen = setTimeout(() => {
            setPage(0);
            setDongMo([]);
            loadTonKho({ khoId: selectedKhoId ?? (khoList.length === 1 ? khoList[0].id : undefined), kw: kw || undefined });
        }, 350);
        return () => clearTimeout(hen);
    }, [keyword, tuKhoaDaApDung, hasLoaded, selectedKhoId, khoList, loadTonKho]);

    // Chọn kho
    const handleSelectKho = (id) => {
        const numId = id ? Number(id) : null;
        setSelectedKhoId(numId);
        // Chỉ là bộ lọc: ghi lên đường dẫn, KHÔNG đổi nơi làm việc (Đơn chờ nhặt hàng, Phiếu nhặt hàng, Chuyển kho
        // và các thao tác tạo chứng từ vẫn theo nơi làm việc). API báo cáo nhận kho qua tham số khoId.
        setSearchParams((truoc) => {
            const tiep = new URLSearchParams(truoc);
            tiep.set("kho", numId ? String(numId) : "tat-ca");
            return tiep;
        }, { replace: true });

        setHasLoaded(false);
        setPage(0);
        thuGonLo();
        loadTonKho({ khoId: numId ?? undefined, kw: keyword.trim() || undefined });
    };

    // Nút Thử lại: tải lại đúng kho + từ khóa đang chọn
    const handleRefresh = () => {
        loadTonKho({ khoId: selectedKhoId ?? undefined, kw: keyword.trim() || undefined });
    };

    // Nút ⟳ ở chân bảng + tự tải lại khi quay lại tab: tồn đổi theo từng lần bán POS, nhập, xuất.
    // Tải lại đúng kho đang xem + từ khóa đã áp dụng (không lấy chữ đang gõ dở trong ô tìm).
    const capNhat = useTaiLaiDanhSach({
        duLieu: data,
        taiNgam: () => loadTonKho({
            khoId: selectedKhoId ?? (khoList.length === 1 ? khoList[0].id : undefined),
            kw: tuKhoaDaApDung || undefined,
            silent: true,
        }),
        bat: !loading && hasLoaded,
    });

    // "Xóa lọc": bỏ từ khóa, giữ kho và tab tình trạng đang chọn
    const handleClearFilters = () => {
        setKeyword("");
        if (tuKhoaDaApDung) {
            setPage(0);
            thuGonLo();
            const khoId = selectedKhoId ?? (khoList.length === 1 ? khoList[0].id : undefined);
            loadTonKho({ khoId });
        }
    };

    // Filter phía client
    const laTrungChuyen = (item) => khoAoIds.has(item.khoId);
    const filteredData = data.filter(item => khopTab(item, trangThaiFilter));

    // Cắt trang tại chỗ; trang đang xem vượt quá số trang (đổi tab qua đường dẫn, tải lại ít dòng hơn) thì về trang cuối
    const totalPages = Math.max(1, Math.ceil(filteredData.length / pageSize));
    const safePage = Math.min(page, totalPages - 1);
    const pageItems = filteredData.slice(safePage * pageSize, (safePage + 1) * pageSize);

    // Đổi tab tình trạng: về trang đầu
    const changeTab = (value) => {
        setTrangThaiFilter(value);
        setPage(0);
        thuGonLo();
    };

    // Số trên tab = số dòng thấy khi bấm tab, trên dữ liệu đã lọc kho + từ khóa (R1);
    // đang tải / lỗi / chưa tải thì không hiện số (R9)
    const statusTabs = TRANG_THAI_FILTERS.filter(tt => xemCanhBao || !TAB_CANH_BAO.includes(tt.value)).map(tt => ({
        value: tt.value,
        label: tt.label,
        count: loading || loadError || !hasLoaded ? null : data.filter(item => khopTab(item, tt.value)).length,
    }));
    const tabLabel = TRANG_THAI_FILTERS.find(tt => tt.value === trangThaiFilter)?.label;
    const hasFilter = Boolean(keyword.trim() || tuKhoaDaApDung);

    // Computed flags
    const hasAccess = userRoles.some(r => ALLOWED_ROLES.includes(r));
    const showNhapKho = canNhapKho(userRoles);
    const multiKho = khoList.length > 1;
    const activeKhoLabel = selectedKhoId
        ? khoList.find(k => k.id === selectedKhoId)?.tenKho ?? t("Chọn kho")
        : t("Tất cả kho");

    // Nhân viên kho chỉ xem được kho của mình (R3). Chỉ một kho: không vẽ nhãn phạm vi lẫn ô chọn kho bị khóa — đáy menu
    // đã ghi "Nơi làm việc", cột Kho ghi ở từng dòng (PQ-17). Nhiều kho: ô chọn kho đã liệt kê các kho, không cần nhãn.
    const chonKhoTrongTrang = canSeeAllKho(userRoles) || multiKho;
    const noiLamViec = chonKhoTrongTrang ? null : khoList;

    // Cột của bảng. Máy tính bảng cảm ứng dọc (768–1023px) giữ bố cục riêng: cột ẩn bằng lớp cam-ung:max-lg, không chia cột.
    // Bỏ cột Kho khi đang xem một kho qua ô chọn kho (tên kho đã ở đó); nhân viên chỉ có một kho thì vẫn giữ (PQ-17).
    const motKho = chonKhoTrongTrang && Boolean(selectedKhoId);
    const [datKhungBang, bacBang] = useBacCot({ motKho, xemGiaVon });
    const bangCamUng = bacBang === "camUng";
    const bacCot = bangCamUng ? "rong" : bacBang;
    const cotBang = cotCuaBang(bacCot, { motKho, xemGiaVon });
    const tongRongCot = tongRong(cotBang);
    const coCot = bangCamUng
        ? { stt: true, kho: true }
        : { stt: cotBang.some(([ma]) => ma === "stt"), kho: cotBang.some(([ma]) => ma === "kho") };
    const haiDong = !bangCamUng && bacCot !== "rong";
    // Lớp ẩn cột của máy tính bảng dọc: chỉ gắn ở bố cục đó — bảng máy tính có <col> cố định, ẩn ô bằng CSS sẽ lệch cột
    const anCamUng = bangCamUng ? "cam-ung:max-lg:hidden" : "";
    const thCot = haiDong ? `${TH_CLASS} whitespace-normal! py-2 align-bottom leading-4` : TH_CLASS;
    // Số cột đang vẽ (cả cột ẩn bằng CSS ở máy tính bảng): dòng lô trải hết bảng
    const soCotBang = 1 + Number(coCot.stt) + 1 + Number(coCot.kho) + 5 + Number(xemGiaVon) + 2;

    // RENDER: Loading Auth
    if (loadingAuth) {
        return (
            <PageContainer className="space-y-5">
                <section className="overflow-hidden rounded-lg border border-bo-border bg-bo-surface shadow-sm">
                    <LoadingState rows={6} label={t("Đang tải dữ liệu")} />
                </section>
            </PageContainer>
        );
    }

    // RENDER: Auth error
    if (authError) {
        return (
            <PageContainer className="space-y-5">
                <section className="overflow-hidden rounded-lg border border-bo-border bg-bo-surface shadow-sm">
                    <ErrorState
                        title={authError}
                        description={t("Vui lòng tải lại trang hoặc đăng nhập lại để tiếp tục.")}
                        onRetry={() => window.location.reload()}
                    />
                </section>
            </PageContainer>
        );
    }

    // RENDER: No access
    if (!hasAccess) {
        return (
            <PageContainer className="space-y-5">
                <section className="overflow-hidden rounded-lg border border-bo-border bg-bo-surface shadow-sm">
                    <EmptyState
                        icon={ShieldAlert}
                        title={t("Không có quyền truy cập")}
                        description={t("Bạn không có quyền truy cập trang này.")}
                    />
                </section>
            </PageContainer>
        );
    }

    return (
        <PageContainer fill className="space-y-4">
            <ListPageHeader
                noiLamViec={noiLamViec}
                actions={coQuyenXuat ? (
                    // Tệp đúng số đang xem: kho + từ khóa đã áp dụng + tab tình trạng
                    <NutXuatExcel
                        taiTep={() => thongKeHeThongService.xuatExcelTonKho({
                            khoId: selectedKhoId ?? (khoList.length === 1 ? khoList[0].id : undefined),
                            keyword: tuKhoaDaApDung || undefined,
                            tinhTrang: trangThaiFilter === TAB_MAC_DINH ? undefined : trangThaiFilter,
                        })}
                        tenTep={() => `Bao-cao-ton-kho_${ngayHomNay()}.xlsx`}
                        disabled={loading || Boolean(loadError) || !hasLoaded}
                    />
                ) : null}
            />

            {/* ── Bảng dữ liệu: tab tình trạng + kho + tìm kiếm cùng một hàng ── */}
            <TableShell
                fill
                toolbar={
                    <ListToolbar
                        tabs={
                            <StatusTabs
                                label={t("Lọc tồn kho theo tình trạng")}
                                tabs={statusTabs}
                                value={trangThaiFilter}
                                onChange={changeTab}
                            />
                        }
                        hasFilter={hasFilter}
                        onClear={handleClearFilters}
                    >
                        {/* Bộ lọc kho của báo cáo (không đổi nơi làm việc) */}
                        {chonKhoTrongTrang ? (
                            <DropdownMenu modal={false}>
                                <DropdownMenuTrigger asChild>
                                    <Button
                                        variant="outline"
                                        aria-label={t("Chọn kho")}
                                        disabled={!multiKho}
                                        className="h-9 w-full justify-between gap-2 border-bo-border bg-bo-surface px-3 text-sm font-normal text-bo-foreground hover:bg-bo-surface-subtle disabled:opacity-50 sm:w-[200px]"
                                    >
                                        <span className="flex min-w-0 items-center gap-2">
                                            <Warehouse className="size-4 shrink-0 text-slate-400" />
                                            <span className="truncate">{activeKhoLabel}</span>
                                        </span>
                                        <ChevronDown className="size-4 shrink-0 opacity-70" />
                                    </Button>
                                </DropdownMenuTrigger>
                                <DropdownMenuContent align="end" className={`${DROPDOWN_CONTENT_CLASS} min-w-[var(--radix-dropdown-menu-trigger-width)]`}>
                                    {multiKho && canSeeAllKho(userRoles) && (
                                        <DropdownMenuItem
                                            onClick={() => handleSelectKho(null)}
                                            className={`${DROPDOWN_ITEM_CLASS} flex items-center justify-between gap-2`}
                                        >
                                            {t("Tất cả kho")}
                                            {!selectedKhoId && <Check className="size-4 shrink-0 text-bo-primary" />}
                                        </DropdownMenuItem>
                                    )}
                                    {khoList.map(kho => (
                                        <DropdownMenuItem
                                            key={kho.id}
                                            onClick={() => handleSelectKho(kho.id)}
                                            className={`${DROPDOWN_ITEM_CLASS} flex items-center justify-between gap-2`}
                                        >
                                            <span className="truncate">{kho.tenKho}</span>
                                            {selectedKhoId === kho.id && (
                                                <Check className="size-4 shrink-0 text-bo-primary" />
                                            )}
                                        </DropdownMenuItem>
                                    ))}
                                </DropdownMenuContent>
                            </DropdownMenu>
                        ) : null}

                        {/* Tìm kiếm: ngừng gõ là lọc, Enter lọc ngay (gọi lại API với từ khóa) */}
                        <SearchInput
                            label={t("Tìm kiếm tồn kho")}
                            placeholder={t("Tên, mã SP, SKU")}
                            value={keyword}
                            onChange={e => setKeyword(e.target.value)}
                            onClear={() => setKeyword("")}
                            onKeyDown={e => e.key === "Enter" && handleFilter()}
                            className="sm:w-[300px]"
                        />
                    </ListToolbar>
                }
                footer={!loading && !loadError && hasLoaded ? (
                    <div className="flex flex-col gap-3">
                        {/* Dòng tổng: cộng mọi dòng của tab đang chọn (không chỉ trang đang xem) */}
                        {filteredData.length > 0 ? (
                            // Điện thoại: mỗi chỉ số một dòng (nhãn trái, số phải), bỏ vạch ngăn — hàng ngang xuống dòng lộn xộn ở 390px
                            <div className="flex flex-wrap items-center gap-x-5 gap-y-2 max-md:grid max-md:gap-y-1 max-md:[&>span[aria-hidden=true]]:hidden">
                                <SummaryItem
                                    label={t("Tổng tồn kho")}
                                    value={formatNumber(filteredData.reduce((s, i) => s + Number(i.onHand ?? i.tongSoLuongKhaDung ?? 0), 0))}
                                />
                                <Divider />
                                <SummaryItem
                                    label={t("Đang về")}
                                    value={formatNumber(filteredData.reduce((s, i) => s + Number(i.incoming ?? i.tongSoLuongChoNhan ?? 0), 0))}
                                    valueClass="text-bo-primary"
                                />
                                <Divider />
                                <SummaryItem
                                    label={t("Đang xuất")}
                                    value={formatNumber(filteredData.reduce((s, i) => s + Number(i.outgoing ?? i.tongSoLuongChoDuaHang ?? 0), 0))}
                                    valueClass="text-bo-warning"
                                />
                                {xemGiaVon ? (
                                    <>
                                        <Divider />
                                        <SummaryItem
                                            label={t("Tổng giá trị tồn")}
                                            value={formatCurrency(filteredData.reduce((s, i) => s + Number(i.tongGiaTri ?? i.giaTriTonKho ?? 0), 0))}
                                            valueClass="text-bo-success"
                                        />
                                    </>
                                ) : null}
                                {xemCanhBao ? (
                                    <>
                                        <Divider />
                                        <SummaryItem
                                            label={t("Cảnh báo (hết / sắp hết)")}
                                            value={`${filteredData.filter(i => ["het_hang", "thieu_hang"].includes(trangThaiTon(i))).length} SKU`}
                                            valueClass="text-bo-danger"
                                        />
                                    </>
                                ) : null}
                                {/* Hàng đang đi đường (Kho Trung Chuyển) khi xem Tất cả kho; chọn riêng kho này thì đã bằng Tổng tồn kho */}
                                {!selectedKhoId && canSeeKhoTrungChuyen(userRoles) && filteredData.some(laTrungChuyen) && (
                                    <>
                                        <Divider />
                                        <SummaryItem
                                            label={t("Đang vận chuyển")}
                                            value={formatNumber(filteredData.filter(laTrungChuyen).reduce((s, i) => s + Number(i.onHand ?? i.tongSoLuongKhaDung ?? 0), 0))}
                                        />
                                    </>
                                )}
                                {multiKho && (
                                    <>
                                        <Divider />
                                        <SummaryItem
                                            label={t("Số lượng kho")}
                                            value={t("{{count}} kho", { count: new Set(filteredData.map(i => i.khoId)).size })}
                                        />
                                    </>
                                )}
                            </div>
                        ) : null}

                        <TablePagination
                            page={safePage}
                            size={pageSize}
                            total={filteredData.length}
                            onPageChange={(p) => { setPage(p); thuGonLo(); }}
                            onSizeChange={(size) => { setPageSize(size); setPage(0); thuGonLo(); }}
                            capNhat={capNhat}
                        />
                    </div>
                ) : null}
            >
                {loading ? (
                    <LoadingState rows={6} label={t("Đang tải bảng tồn kho")} />
                ) : loadError ? (
                    <ErrorState
                        description={loadError?.response?.data?.message ?? t("Không thể tải dữ liệu tồn kho")}
                        error={loadError}
                        onRetry={handleRefresh}
                    />
                ) : !hasLoaded ? (
                    <EmptyState
                        icon={Warehouse}
                        title={t("Chưa có dữ liệu tồn kho")}
                        description={t("Chọn kho hoặc bấm Tải dữ liệu để xem tồn kho.")}
                        action={
                            <Button
                                variant="outline"
                                onClick={handleRefresh}
                                className="border-bo-border bg-bo-surface text-bo-foreground hover:bg-bo-surface-subtle"
                            >
                                {t("Tải dữ liệu")}
                            </Button>
                        }
                    />
                ) : filteredData.length === 0 ? (
                    tuKhoaDaApDung ? (
                        <EmptyState
                            icon={SearchX}
                            title={t("Không tìm thấy mã hàng phù hợp")}
                            description={t("Thử đổi từ khóa tìm kiếm hoặc chọn kho khác.")}
                            action={
                                <Button
                                    variant="outline"
                                    onClick={handleClearFilters}
                                    className="border-bo-border bg-bo-surface text-bo-foreground hover:bg-bo-surface-subtle"
                                >
                                    {t("Xóa lọc")}
                                </Button>
                            }
                        />
                    ) : trangThaiFilter !== TAB_MAC_DINH ? (
                        <EmptyState
                            icon={Warehouse}
                            title={t("Không có mã hàng nào ở tình trạng \"{{tabLabel}}\"", { tabLabel })}
                            description={t("Chọn tab Tất cả để xem mọi mã hàng của kho đang chọn.")}
                            action={
                                <Button
                                    variant="outline"
                                    onClick={() => changeTab(TAB_MAC_DINH)}
                                    className="border-bo-border bg-bo-surface text-bo-foreground hover:bg-bo-surface-subtle"
                                >
                                    {t("Xem tất cả")}
                                </Button>
                            }
                        />
                    ) : (
                        <EmptyState
                            icon={Warehouse}
                            title={t("Chưa có dữ liệu tồn kho")}
                            description={t("Kho đang chọn chưa có mã hàng nào.")}
                        />
                    )
                ) : (
                    <>
                    {/* Điện thoại: mỗi mã hàng một thẻ — tên + tình trạng, màu / cỡ · SKU (· kho khi xem tất cả kho),
                        bốn số tồn như các cột của bảng, tồn tối thiểu · giá trị tồn, Yêu cầu nhập */}
                    <ul className="divide-y divide-bo-border md:hidden">
                        {pageItems.map((item, idx) => {
                            // Kho Trung Chuyển: như bảng — không tồn tối thiểu, hết hàng thì không có tình trạng, không Yêu cầu nhập
                            const trungChuyen = laTrungChuyen(item);
                            const statusKey = trangThaiTon(item);
                            const statusCfg = statusKey ? STATUS_CFG[statusKey] ?? null : null;
                            const coNutNhap = showNhapKho && !trungChuyen;
                            const { onHand, incoming, outgoing, freeToUse, giaTri } = soTon(item);
                            const mauCo = [item.tenMau, item.tenSize ?? item.maSize].filter(Boolean).join(" / ");
                            const khoaLo = `${item.khoId}-${item.bienTheId}`;
                            const moLo = dongMo.includes(khoaLo);
                            return (
                                <li key={`${item.bienTheId}-${item.khoId}-${idx}`} className="px-4 py-3">
                                    <div className="flex items-start justify-between gap-3">
                                        <p className="line-clamp-2 min-w-0 font-semibold leading-5 text-bo-foreground">{item.tenSanPham}</p>
                                        {statusCfg ? <span className="shrink-0" title={chuThichTinhTrang(item)}><StatusBadge label={statusCfg.label} /></span> : null}
                                    </div>
                                    <p className="mt-1 flex min-w-0 flex-wrap items-center gap-x-1.5 gap-y-0.5 text-[13px] text-slate-600">
                                        {item.maMauHex && (
                                            <svg className="size-3 shrink-0" viewBox="0 0 12 12" aria-hidden="true">
                                                <circle cx="6" cy="6" r="6" fill={item.maMauHex} />
                                            </svg>
                                        )}
                                        {mauCo ? <span className="font-medium">{mauCo}</span> : null}
                                        {mauCo ? <span className="text-slate-300" aria-hidden="true">·</span> : null}
                                        <span className="font-mono text-xs font-semibold text-slate-700">{item.maSku}</span>
                                    </p>
                                    {multiKho && !selectedKhoId ? <p className="mt-0.5 text-[13px] text-bo-muted">{item.tenKho}</p> : null}
                                    <dl className="mt-2.5 grid grid-cols-4 gap-2 rounded-lg bg-bo-surface-subtle px-2 py-2 text-center">
                                        {[
                                            ["On Hand", onHand, "font-semibold text-bo-foreground"],
                                            ["↓ Incoming", incoming],
                                            ["↑ Outgoing", outgoing],
                                            ["Free to Use", freeToUse, "font-semibold text-bo-foreground"],
                                        ].map(([nhan, so, kieu]) => (
                                            <div key={nhan} className="min-w-0">
                                                <dt className="truncate text-[11px] leading-4 text-bo-muted">{nhan}</dt>
                                                <dd className="text-[15px] leading-6 tabular-nums"><SoLuong value={so} className={kieu} /></dd>
                                            </div>
                                        ))}
                                    </dl>
                                    {item.dangKiemKe ? (
                                        <p className="mt-1.5 text-[13px] font-medium text-amber-700">{nhanDangKiemKe(item.dangKiemKe)}</p>
                                    ) : null}
                                    <div className={`mt-2 flex items-center justify-between gap-3 ${coNutNhap ? "min-h-9" : ""}`}>
                                        <span className="min-w-0 text-[13px] text-bo-muted">
                                            {t("Tối thiểu")} {trungChuyen || item.tonToiThieu == null ? "—" : formatNumber(item.tonToiThieu)}
                                            {!trungChuyen && item.tonToiThieuMacDinh ? ` (${t("mặc định")})` : ""}
                                            {xemGiaVon ? (
                                                <>
                                                    {" · "}
                                                    <b className="font-semibold tabular-nums text-bo-foreground">{formatCurrency(giaTri)}</b>
                                                </>
                                            ) : null}
                                        </span>
                                        {coNutNhap ? (
                                            <Button
                                                type="button"
                                                variant="outline"
                                                onClick={() => navigate(`/purchase-requests/create?bienTheId=${item.bienTheId}&khoId=${item.khoId}`)}
                                                className="h-9 shrink-0 gap-1.5 border-bo-input-border bg-bo-surface px-3 text-sm font-medium text-bo-foreground"
                                            >
                                                <PackagePlus className="size-4" aria-hidden="true" />
                                                {t("Yêu cầu nhập")}
                                            </Button>
                                        ) : null}
                                    </div>
                                    {/* Các lô đang tồn của mã ở kho: mở ngay trong thẻ; mã hết hàng không có lô nên không có nút */}
                                    {onHand > 0 ? (
                                        <button
                                            type="button"
                                            onClick={() => batTatLo(khoaLo)}
                                            aria-expanded={moLo}
                                            aria-controls={`lo-${khoaLo}`}
                                            className={`mt-2 flex h-9 w-full items-center justify-center gap-1.5 rounded-md border border-bo-border bg-bo-surface text-sm font-medium ${moLo ? "text-bo-primary" : "text-bo-foreground"}`}
                                        >
                                            <Layers className="size-4" aria-hidden="true" />
                                            {moLo ? t("Thu gọn lô") : t("Xem lô")}
                                            <ChevronDown className={`size-4 transition-transform motion-reduce:transition-none ${moLo ? "rotate-180" : ""}`} aria-hidden="true" />
                                        </button>
                                    ) : null}
                                    {moLo && onHand > 0 && laDienThoai ? (
                                        <BangLoTonKho
                                            item={item}
                                            so={soTon(item)}
                                            trungChuyen={trungChuyen}
                                            dienThoai
                                            nho={loNho[khoaLo]}
                                            onNho={nhoLo}
                                            lanTai={lanTaiLo}
                                        />
                                    ) : null}
                                </li>
                            );
                        })}
                    </ul>
                    {/* Máy tính bảng dọc (cảm ứng): bỏ cột STT, Kho, Tồn tối thiểu, Tình trạng, Thao tác — SKU · kho,
                        tình trạng và Yêu cầu nhập xuống dưới tên sản phẩm — để không vuốt ngang (bố cục riêng, không chia cột).
                        Máy tính: cột có bề rộng theo BE_RONG_COT, giãn cùng tỉ lệ; bậc theo bề rộng khung bảng */}
                    {/* Lớp @container: bề rộng khung bảng đang thấy (100cqw), để phần lô đứng yên khi cuộn ngang bảng */}
                    <div ref={datKhungBang} className="@container shrink-0 max-md:hidden">
                    <table
                        className={bangCamUng ? "w-full min-w-0 text-sm" : "w-full table-fixed text-sm"}
                        style={bangCamUng ? undefined : { minWidth: tongRongCot }}
                    >
                        {bangCamUng ? null : (
                            <colgroup>
                                {cotBang.map(([ma, rong]) => (
                                    <col key={ma} style={{ width: `${((rong / tongRongCot) * 100).toFixed(3)}%` }} />
                                ))}
                            </colgroup>
                        )}
                        <thead className="sticky top-0 z-10 bg-bo-surface-subtle">
                            <tr className="border-b border-bo-border">
                                <th className={`${thCot} w-10 px-0!`}><span className="sr-only">{t("Xem lô")}</span></th>
                                {coCot.stt ? <th className={`${thCot} text-center ${anCamUng}`}>{t("STT")}</th> : null}
                                <th className={`${thCot} text-left ${bangCamUng ? "min-w-[200px]" : ""}`}>{t("Sản phẩm & biến thể")}</th>
                                {coCot.kho ? <th className={`${thCot} text-left ${anCamUng}`}>{t("Kho")}</th> : null}
                                <th className={`${thCot} text-right tabular-nums`}><ChuThichCot cot="onHand">On Hand</ChuThichCot></th>
                                {/* Tiêu đề 2 dòng (bảng hẹp): bỏ mũi tên để chữ không tách mũi tên một dòng riêng */}
                                <th className={`${thCot} text-right tabular-nums`}><ChuThichCot cot="incoming">{haiDong ? "Incoming" : "↓ Incoming"}</ChuThichCot></th>
                                <th className={`${thCot} text-right tabular-nums`}><ChuThichCot cot="outgoing">{haiDong ? "Outgoing" : "↑ Outgoing"}</ChuThichCot></th>
                                <th className={`${thCot} text-right tabular-nums`}><ChuThichCot cot="freeToUse">Free to Use</ChuThichCot></th>
                                <th className={`${thCot} text-right tabular-nums ${anCamUng}`}>{t("Tồn tối thiểu")}</th>
                                {xemGiaVon ? <th className={`${thCot} text-right tabular-nums`}>{t("Giá trị tồn")}</th> : null}
                                {/* Lề trái rộng: tách thẻ tình trạng (canh trái) khỏi số tiền canh phải ở cột trước */}
                                <th className={`${thCot} pl-10 text-left ${anCamUng}`}>{t("Tình trạng")}</th>
                                <th className={`${thCot} text-center ${anCamUng}`}>{t("Thao tác")}</th>
                            </tr>
                        </thead>
                        <tbody className="divide-y divide-bo-border">
                            {pageItems.map((item, idx) => {
                                const trungChuyen = laTrungChuyen(item);
                                const statusKey = trangThaiTon(item);
                                const statusCfg = statusKey ? STATUS_CFG[statusKey] ?? null : null;

                                const so = soTon(item);
                                const { onHand, incoming, outgoing, freeToUse, giaTri } = so;
                                const khoaLo = `${item.khoId}-${item.bienTheId}`;
                                const moLo = dongMo.includes(khoaLo);

                                return (
                                    <Fragment key={`${item.bienTheId}-${item.khoId}-${idx}`}>
                                    {/* Bấm cả dòng (hoặc mũi tên) để mở / thu gọn các lô; nút trong dòng không mở */}
                                    <tr
                                        onClick={() => batTatLo(khoaLo)}
                                        className={`cursor-pointer transition-colors hover:bg-bo-surface-subtle ${moLo ? "border-b-0! bg-bo-surface-subtle" : "bg-bo-surface"}`}
                                    >
                                        <td className="w-10 px-0 py-3 text-center">
                                            <button
                                                type="button"
                                                onClick={(e) => { e.stopPropagation(); batTatLo(khoaLo); }}
                                                aria-expanded={moLo}
                                                aria-controls={`lo-${khoaLo}`}
                                                aria-label={moLo
                                                    ? t("Thu gọn các lô của {{sku}}", { sku: item.maSku })
                                                    : t("Xem các lô của {{sku}}", { sku: item.maSku })}
                                                title={moLo ? t("Thu gọn lô") : t("Xem lô")}
                                                className="inline-grid size-7 place-items-center rounded-md text-bo-muted hover:bg-slate-200/70 hover:text-bo-foreground cam-ung:size-9"
                                            >
                                                <ChevronRight
                                                    className={`size-4 transition-transform motion-reduce:transition-none ${moLo ? "rotate-90 text-bo-primary" : ""}`}
                                                    aria-hidden="true"
                                                />
                                            </button>
                                        </td>
                                        {coCot.stt ? (
                                            <td className={`px-3 py-3 text-center text-xs tabular-nums text-bo-muted ${anCamUng}`}>{safePage * pageSize + idx + 1}</td>
                                        ) : null}

                                        {bangCamUng ? (
                                            <td className="max-w-[250px] px-3 py-3">
                                                <p className="mb-1 truncate font-semibold text-bo-foreground">{item.tenSanPham}</p>
                                                <div className="flex flex-wrap items-center gap-1.5 text-[11px] text-slate-600">
                                                    {item.maMauHex && (
                                                        <svg className="size-3 shrink-0" viewBox="0 0 12 12" aria-hidden="true">
                                                            <circle cx="6" cy="6" r="6" fill={item.maMauHex} />
                                                        </svg>
                                                    )}
                                                    <span className="font-medium">{item.tenMau}</span>
                                                    <span className="text-slate-300">|</span>
                                                    <span className="font-medium">{item.tenSize ?? item.maSize}</span>
                                                    <span className="text-slate-300">|</span>
                                                    <span>{item.tenChatLieu}</span>
                                                </div>
                                                <p className="mt-1 hidden truncate text-xs text-bo-muted cam-ung:max-lg:block">
                                                    <span className="font-mono font-semibold text-slate-700">{item.maSku}</span>
                                                    {item.tenKho ? ` · ${item.tenKho}` : ""}
                                                </p>
                                                <div className="mt-1.5 hidden flex-wrap items-center gap-2 cam-ung:max-lg:flex">
                                                    {statusCfg ? <span title={chuThichTinhTrang(item)}><StatusBadge label={statusCfg.label} /></span> : null}
                                                    {showNhapKho && !trungChuyen ? (
                                                        <Button
                                                            type="button"
                                                            variant="outline"
                                                            onClick={(e) => {
                                                                e.stopPropagation();
                                                                navigate(`/purchase-requests/create?bienTheId=${item.bienTheId}&khoId=${item.khoId}`);
                                                            }}
                                                            className="h-9 gap-1.5 border-bo-input-border bg-bo-surface px-3 text-sm font-medium text-bo-foreground"
                                                        >
                                                            <PackagePlus className="size-4" aria-hidden="true" />
                                                            {t("Yêu cầu nhập")}
                                                        </Button>
                                                    ) : null}
                                                </div>
                                            </td>
                                        ) : (
                                            <td className="px-3 py-3">
                                                <OSanPhamBang
                                                    item={item}
                                                    skuRieng={haiDong}
                                                    tenKho={coCot.kho || motKho ? null : tDuLieu(item.tenKho)}
                                                />
                                            </td>
                                        )}

                                        {coCot.kho ? (
                                            <td className={`px-3 py-3 ${anCamUng}`}>
                                                {bangCamUng ? (
                                                    <span className="whitespace-nowrap text-slate-700">{item.tenKho}</span>
                                                ) : (
                                                    <span className="block truncate text-slate-700" title={tDuLieu(item.tenKho)}>{tDuLieu(item.tenKho)}</span>
                                                )}
                                            </td>
                                        ) : null}

                                        <td className="px-3 py-3 text-right tabular-nums">
                                            <SoLuong value={onHand} className="font-semibold text-bo-foreground" />
                                        </td>

                                        <td className="px-3 py-3 text-right tabular-nums">
                                            <SoLuong value={incoming} />
                                        </td>

                                        <td className="px-3 py-3 text-right tabular-nums">
                                            <SoLuong value={outgoing} />
                                        </td>

                                        <td className="px-3 py-3 text-right tabular-nums">
                                            <SoLuong value={freeToUse} className="font-semibold text-bo-foreground" />
                                            {item.dangKiemKe && haiDong ? (
                                                // Bảng hẹp: cột không đủ chỗ cho chữ "Đang kiểm kê N" — biểu tượng kiểm kê + số, rê chuột xem đủ
                                                <span
                                                    className="mt-0.5 flex items-center justify-end gap-1 whitespace-nowrap text-[11px] font-medium text-amber-700"
                                                    title={nhanDangKiemKe(item.dangKiemKe)}
                                                >
                                                    <ClipboardCheck className="size-3 shrink-0" aria-hidden="true" />
                                                    <span aria-hidden="true">{formatNumber(item.dangKiemKe.soLuong)}</span>
                                                    <span className="sr-only">{t("Đang kiểm kê {{so}}", { so: formatNumber(item.dangKiemKe.soLuong) })}</span>
                                                </span>
                                            ) : item.dangKiemKe ? (
                                                <span className="block whitespace-nowrap text-[11px] font-medium text-amber-700" title={nhanDangKiemKe(item.dangKiemKe)}>
                                                    {t("Đang kiểm kê {{so}}", { so: formatNumber(item.dangKiemKe.soLuong) })}
                                                </span>
                                            ) : null}
                                        </td>

                                        <td className={`px-3 py-3 text-right tabular-nums ${anCamUng}`}>
                                            {trungChuyen || item.tonToiThieu == null ? (
                                                <span className="text-bo-muted">—</span>
                                            ) : (
                                                <>
                                                    <span className="text-slate-600">{formatNumber(item.tonToiThieu)}</span>
                                                    {/* Sản phẩm để trống tồn tối thiểu: đang dùng ngưỡng mặc định ở Cấu hình */}
                                                    {item.tonToiThieuMacDinh ? (
                                                        <span className="block whitespace-nowrap text-[11px] font-normal text-bo-muted" title={t("Sản phẩm chưa đặt tồn tối thiểu: dùng ngưỡng mặc định ở Cấu hình")}>
                                                            {t("mặc định")}
                                                        </span>
                                                    ) : null}
                                                </>
                                            )}
                                        </td>
                                        {xemGiaVon ? (
                                            // Giá trị 0 chữ xám thường: dòng kho chưa có hàng nhạt đi, mắt dồn vào dòng có hàng
                                            <td className={bangCamUng
                                                ? "whitespace-nowrap px-3 py-3 text-right text-xs font-bold tabular-nums text-bo-foreground"
                                                : `whitespace-nowrap px-3 py-3 text-right text-[13px] tabular-nums ${giaTri ? "font-semibold text-bo-foreground" : "text-bo-muted"}`}
                                            >
                                                {formatCurrency(giaTri)}
                                            </td>
                                        ) : null}

                                        <td className={`py-3 pl-10 pr-3 ${anCamUng}`}>
                                            {statusCfg ? (
                                                <span title={chuThichTinhTrang(item)}><StatusBadge label={statusCfg.label} /></span>
                                            ) : (
                                                <span className="text-bo-muted">—</span>
                                            )}
                                        </td>

                                        <td className={`px-3 py-3 text-center ${anCamUng}`}>
                                            {showNhapKho && !trungChuyen && (
                                                <RowActions>
                                                    <RowActionButton
                                                        icon={PackagePlus}
                                                        label={t("Tạo yêu cầu nhập kho")}
                                                        onClick={() => navigate(`/purchase-requests/create?bienTheId=${item.bienTheId}&khoId=${item.khoId}`)}
                                                    />
                                                </RowActions>
                                            )}
                                        </td>
                                    </tr>
                                    {moLo && !laDienThoai ? (
                                        <tr className="bg-bo-surface-subtle">
                                            <td colSpan={soCotBang} className="px-3 pb-3.5 pt-0.5 cam-ung:max-lg:px-2">
                                                <BangLoTonKho
                                                    item={item}
                                                    so={so}
                                                    trungChuyen={trungChuyen}
                                                    nho={loNho[khoaLo]}
                                                    onNho={nhoLo}
                                                    lanTai={lanTaiLo}
                                                />
                                            </td>
                                        </tr>
                                    ) : null}
                                    </Fragment>
                                );
                            })}
                        </tbody>
                    </table>
                    </div>
                    </>
                )}
            </TableShell>
        </PageContainer>
    );
}

// ─── Sub-components ───────────────────────────────────────────────────────────
/**
 * Ô Sản phẩm & biến thể của bảng máy tính: tên tối đa 2 dòng (rê chuột xem đủ), màu | cỡ | chất liệu (bỏ phần trống),
 * SKU ở cuối dòng đó; skuRieng (bảng hẹp): SKU một dòng riêng, kèm tên kho khi cột Kho đã bỏ.
 */
function OSanPhamBang({ item, skuRieng, tenKho }) {
    const bienThe = [
        [item.tenMau, "font-medium"],
        [item.tenSize ?? item.maSize, "font-medium"],
        [item.tenChatLieu, ""],
    ].filter(([giaTri]) => giaTri);
    const skuCuoiDong = !skuRieng && item.maSku;
    return (
        <div className="min-w-0" title={item.tenSanPham}>
            <p className="line-clamp-2 font-semibold leading-5 text-bo-foreground">{item.tenSanPham}</p>
            {bienThe.length || skuCuoiDong ? (
                <p className="mt-1 flex flex-wrap items-center gap-x-1.5 gap-y-0.5 text-xs text-slate-600">
                    {bienThe.map(([giaTri, kieu], i) => (
                        <Fragment key={i}>
                            {i > 0 ? <span className="text-slate-300" aria-hidden="true">|</span> : null}
                            <span className={kieu}>{giaTri}</span>
                        </Fragment>
                    ))}
                    {skuCuoiDong ? (
                        <span className="whitespace-nowrap">
                            {bienThe.length ? <span className="mr-1.5 text-slate-300" aria-hidden="true">·</span> : null}
                            <span className="font-mono text-[11.5px] font-medium text-slate-500">{item.maSku}</span>
                        </span>
                    ) : null}
                </p>
            ) : null}
            {skuRieng ? (
                <p className="mt-0.5 truncate text-xs text-bo-muted" title={tenKho ? `${item.maSku} · ${tenKho}` : item.maSku}>
                    <span className="font-mono text-[11.5px] font-medium text-slate-500">{item.maSku}</span>
                    {tenKho ? <> · <span className="text-slate-700">{tenKho}</span></> : null}
                </p>
            ) : null}
        </div>
    );
}

/** Bốn số tồn + giá trị của một dòng (máy chủ cũ trả tên trường khác nên đọc cả hai). */
function soTon(item) {
    const onHand = Number(item.onHand ?? item.tongSoLuongKhaDung ?? 0);
    const incoming = Number(item.incoming ?? item.tongSoLuongChoNhan ?? 0);
    const outgoing = Number(item.outgoing ?? item.tongSoLuongChoDuaHang ?? 0);
    const freeToUse = item.freeToUse != null ? Number(item.freeToUse) : (onHand + incoming - outgoing);
    const giaTri = Number(item.tongGiaTri ?? item.giaTriTonKho ?? 0);
    return { onHand, incoming, outgoing, freeToUse, giaTri };
}

/** "Đang kiểm kê 12 (đợt KK-…)": phần của mã ở kho thuộc đợt kiểm kê đang mở, tạm không bán / xuất được. */
function nhanDangKiemKe(d) {
    return t("Đang kiểm kê {{so}} (đợt {{ma}}): tạm không bán, xuất hay chuyển được tới khi đợt kết thúc.", {
        so: formatNumber(d.soLuong),
        ma: d.maDotKiemKe ?? "—",
    });
}

/** Số lượng trong bảng: chữ thường (không ô màu); 0 hiện xám, số âm hiện đỏ để nổi lên. */
// Chú thích tiêu đề cột số tồn: giữ tên tiếng Anh trên bảng, di chuột (hoặc Tab, chạm) hiện tên tiếng Việt và cách hiểu.
const CHU_THICH_COT = {
    onHand: [t("Tồn thực tế"), t("Số hàng đang nằm trong kho, kể cả phần đã giữ cho đơn chưa xuất.")],
    incoming: [t("Đang về"), t("Hàng đã đặt hoặc đang chuyển tới kho, chưa nhập kho.")],
    outgoing: [t("Đang chờ xuất"), t("Hàng đã giữ cho đơn bán hoặc phiếu xuất, chưa rời kho.")],
    freeToUse: [t("Tồn khả dụng"), t("Số còn bán được: Tồn thực tế + Đang về − Đang chờ xuất.")],
};

function ChuThichCot({ cot, children }) {
    const [mo, setMo] = useState(false);
    const chamRef = useRef(false);
    const [ten, giai] = CHU_THICH_COT[cot];
    return (
        <Tooltip open={mo} onOpenChange={setMo}>
            <TooltipTrigger asChild>
                <span
                    tabIndex={0}
                    onPointerDown={(e) => { chamRef.current = e.pointerType === "touch"; }}
                    onClick={(e) => {
                        // Chặn Radix đóng hộp khi bấm; chạm trên máy tính bảng thì bật / tắt
                        e.preventDefault();
                        setMo((x) => (chamRef.current ? !x : true));
                    }}
                    className="cursor-pointer rounded-sm focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-bo-primary/30"
                >
                    {children}
                </span>
            </TooltipTrigger>
            <TooltipContent
                side="bottom"
                sideOffset={6}
                collisionPadding={16}
                // Mũi tên của TooltipContent dùng màu foreground không có trong bộ bo-*, nên tô lại cùng màu hộp
                className="max-w-[280px] bg-bo-foreground py-2 text-left normal-case tracking-normal text-white shadow-lg [&_svg]:bg-bo-foreground [&_svg]:fill-bo-foreground"
            >
                <p className="font-semibold">{ten}</p>
                <p className="mt-0.5 font-normal leading-relaxed text-slate-300">{giai}</p>
            </TooltipContent>
        </Tooltip>
    );
}

function SoLuong({ value, className = "text-slate-700" }) {
    const so = Number(value);
    const mau = so < 0 ? "font-semibold text-bo-danger" : so === 0 ? "text-bo-muted" : className;
    return <span className={mau}>{formatNumber(so)}</span>;
}

function SummaryItem({ label, value, valueClass = "text-bo-foreground" }) {
    return (
        <div className="flex items-baseline gap-2 max-md:justify-between">
            <span className="text-[10px] font-bold uppercase tracking-wide text-bo-muted">{label}:</span>
            <span className={`text-sm font-bold ${valueClass}`}>{value}</span>
        </div>
    );
}

function Divider() {
    return <span className="h-4 w-px bg-bo-border" aria-hidden="true" />;
}
