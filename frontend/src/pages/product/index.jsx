import { Fragment, useEffect, useState, useRef, useCallback } from "react";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { productService } from "@/services/productService.js";
import { thuongHieuService } from "@/services/thuongHieuService.js";
import { useLocation, useNavigate, Link } from "react-router-dom";
import { toast } from "@/lib/thongBaoNhanh";
import { Eye, Package, SquarePen, Plus, ChevronDown, Check, CircleCheck, CirclePause, SearchX, RotateCcw, X } from "lucide-react";
import { useToggle } from "@/hooks/useToggle";
import { useIsMobile } from "@/hooks/use-mobile";
import AddProductModal from "@/pages/product/components/product/AddProductModal";
import EditProductModal from "@/pages/product/components/product/EditProductModal";
import HopXacNhanChungTu from "@/components/chung-tu/HopXacNhanChungTu";
import { formatDate, formatNumber } from "@/utils/formatters";
import { getApiErrorMessage, getApiErrorStatus } from "@/utils/apiError";
import { hasAnyRole } from "@/utils/roles";
import { dinhDangKhoangGia } from "@/pages/product/components/product/khoangGiaBienThe";

import PageContainer from "@/components/backoffice/PageContainer";
import AttentionBar from "@/components/shared/AttentionBar";
import EmptyState from "@/components/shared/EmptyState";
import ErrorState from "@/components/shared/ErrorState";
import FilterSelect from "@/components/shared/FilterSelect";
import ListPageHeader from "@/components/shared/ListPageHeader";
import ListToolbar from "@/components/shared/ListToolbar";
import LoadingState from "@/components/shared/LoadingState";
import SearchInput from "@/components/shared/SearchInput";
import StatusBadge from "@/components/shared/StatusBadge";
import StatusTabs from "@/components/shared/StatusTabs";
import NutGiaiThich from "@/components/shared/NutGiaiThich";
import TableShell from "@/components/shared/TableShell";
import TablePagination from "@/components/shared/TablePagination";
import { RowActionButton, RowActionMenu, RowActions } from "@/components/shared/RowActions";
import SheetThaoTac, { NutThaoTac } from "@/components/san-pham/SheetThaoTac";
import NutLocGiaBan from "@/components/san-pham/NutLocGiaBan";
import { SO_DONG_MAC_DINH } from "@/constants/phanTrang";
import { trangCuoiNeuVuot } from "@/lib/tinhTaiLai";
import useDemTheoTrangThai from "@/hooks/useDemTheoTrangThai";
import useTabTrenUrl from "@/hooks/useTabTrenUrl";
import useTaiLaiKhiQuayLai from "@/hooks/useTaiLaiKhiQuayLai";
import useTuKhoaTuUrl, { docTuKhoaUrl } from "@/hooks/useTuKhoaTuUrl";

import {
    DropdownMenu,
    DropdownMenuContent,
    DropdownMenuItem,
    DropdownMenuTrigger,
} from "@/components/ui/dropdown-menu";
import { t } from "@/i18n";
import { VAI_TRO_SUA_SAN_PHAM } from "@/constants/vaiTroTheoNghiepVu";

// Tab trạng thái (bố cục A+G): mã tab nằm trên URL ?trangThai=, `trangThai` là giá trị gửi API.
// "Hết hàng" ở đây = hết trên mọi kho (backend tự tính lại 1/0 theo tồn kho các biến thể),
// khác "Hết hàng" theo từng kho ở Báo cáo tồn kho → có nút "i" giải thích cạnh tab.
const STATUS_TABS = [
    { value: "tat-ca", label: t("Tất cả"), trangThai: "ALL" },
    { value: "con-hang", label: t("Còn hàng"), trangThai: "1" },
    {
        value: "het-hang",
        label: t("Hết hàng"),
        trangThai: "0",
        hint: t("Hết hàng ở mọi kho"),
        hintChiTiet: t("Sản phẩm còn hàng ở ít nhất một kho vẫn nằm ở tab Còn hàng. Xem số tồn theo từng kho ở Báo cáo tồn kho."),
    },
    { value: "ngung-hoat-dong", label: t("Ngừng hoạt động"), trangThai: "2" },
];
const STATUS_TAB_VALUES = STATUS_TABS.map((tab) => tab.value);
const TAB_MAC_DINH = "tat-ca";
const trangThaiCuaTab = (ma) => STATUS_TABS.find((tab) => tab.value === ma)?.trangThai ?? "ALL";

const SEARCH_DEBOUNCE_MS = 500;
const LOAD_ERROR_MESSAGE = t("Không thể tải danh sách sản phẩm. Vui lòng thử lại.");

// Thêm / sửa / ngừng kinh doanh sản phẩm (SRS 4.4 "Product – Create / Edit / Activate / Deactivate"): khớp
// @RequireAuth của POST /create, PUT /update, DELETE /soft-delete — chỉ quản trị viên; vai trò khác chỉ xem

// Bộ lọc ngoài tab trạng thái (trạng thái lấy từ URL).
const DEFAULT_FILTERS = {
    keyword: "",
    danhMuc: "ALL",
    thuongHieu: "ALL",
    giaTu: "",
    giaDen: "",
    // Chỉ sản phẩm có SKU đang hoạt động chưa có giá bán / bán thấp hơn giá vốn (thanh Cần xử lý giá, quản trị viên)
    canXuLyGia: false,
    page: 0,
    size: SO_DONG_MAC_DINH,
};
const EMPTY_DRAFT = { keyword: "", giaTu: "", giaDen: "" };

function buildProductFilterPayload(filters) {
    // Chuan hoa bo loc tu UI -> payload backend filter API.
    // Payload nay duoc ProductController.filter nhan vao de xu ly phan trang + dieu kien tim kiem.
    const filterList = [];

    // Trường lọc ảo của backend, chung với ô tìm kiếm toàn hệ thống: tên, mã sản phẩm, mã vạch, SKU, mã vạch biến thể,
    // mã vạch nhà cung cấp — "Xem tất cả" từ ô tìm ra đúng các sản phẩm đã thấy ở đó
    if (filters.keyword?.trim()) {
        filterList.push({
            fieldName: "tuKhoa",
            operation: "LIKE",
            value: filters.keyword.trim(),
            logicType: "AND",
        });
    }

    if (filters.danhMuc && filters.danhMuc !== "ALL") {
        filterList.push({
            fieldName: "danhMuc.id",
            operation: "EQUALS",
            value: Number(filters.danhMuc),
            logicType: "AND",
        });
    }

    if (filters.thuongHieu && filters.thuongHieu !== "ALL") {
        filterList.push({
            fieldName: "thuongHieu.id",
            operation: "EQUALS",
            value: Number(filters.thuongHieu),
            logicType: "AND",
        });
    }

    if (filters.trangThai && filters.trangThai !== "ALL") {
        filterList.push({
            fieldName: "trangThai",
            operation: "EQUALS",
            value: Number(filters.trangThai),
            logicType: "AND",
        });
    }

    // Khoảng giá: trường lọc ảo của backend — sản phẩm có ít nhất một biến thể đang bán
    // (trangThai = 1) có giá bán thỏa điều kiện. Không dùng giaBanMacDinh (sản phẩm hết hàng = 0).
    if (filters.giaTu && filters.giaTu !== "") {
        filterList.push({
            fieldName: "giaBanBienThe",
            operation: "GREATER_THAN_OR_EQUAL",
            value: Number(filters.giaTu),
            logicType: "AND",
        });
    }

    if (filters.giaDen && filters.giaDen !== "") {
        filterList.push({
            fieldName: "giaBanBienThe",
            operation: "LESS_THAN_OR_EQUAL",
            value: Number(filters.giaDen),
            logicType: "AND",
        });
    }

    // Trường lọc ảo của backend: có SKU đang hoạt động chưa có giá / dưới giá vốn (người không xem giá vốn gửi thì bỏ qua)
    if (filters.canXuLyGia) {
        filterList.push({ fieldName: "canXuLyGia", operation: "EQUALS", value: true, logicType: "AND" });
    }

    return {
        page: filters.page,
        size: filters.size,
        filters: filterList,
        // Máy chủ sắp Còn hàng → Hết hàng → Ngừng hoạt động trên toàn danh sách rồi mới chia trang (trường ảo
        // nhomTrangThai), cùng nhóm thì mới tạo trước; không sắp lại ở trình duyệt vì chỉ đúng trong một trang
        sorts: [
            { fieldName: "nhomTrangThai", direction: "ASC" },
            { fieldName: "ngayTao", direction: "DESC" },
        ],
    };
}

// Nhãn trạng thái sản phẩm: cùng nhãn với cột Trạng thái của bảng
const nhanTrangThai = (trangThai) =>
    trangThai === 1 ? "Còn hàng" : trangThai === 0 ? "Hết hàng" : "Ngừng hoạt động"; // i18n-giu-nguyen: StatusBadge tự dịch, tra màu theo tên Việt

// Sản phẩm đã ngừng kinh doanh (trạng thái 2): không ngừng lần nữa
const daNgungKinhDoanh = (product) => Number(product?.trangThai) === 2;

// Sản phẩm đã ngừng nhưng hàng quay về kho (khách trả, nhập trễ): máy chủ gắn tonKhoKhiNgung ở danh sách
function TonKhiNgung({ product, className = "" }) {
    const ton = Number(product?.tonKhoKhiNgung);
    if (!daNgungKinhDoanh(product) || !(ton > 0)) return null;
    return (
        <span
            className={`block text-xs font-medium text-amber-700 ${className}`}
            title={t("Hàng quay về sau khi ngừng kinh doanh. Cho kinh doanh lại để bán, hoặc chuyển trả số hàng này.")}
        >
            {t("Còn {{soLuong}} trong kho", { soLuong: formatNumber(ton) })}
        </span>
    );
}

// Ô khoảng giá trong sheet "Bộ lọc" (điện thoại): nhãn nằm trong khung như ô ngày của các màn danh sách khác
const O_GIA_DIEN_THOAI =
    "flex h-9 w-full items-center gap-2 rounded-md border border-bo-border bg-bo-surface pl-3 pr-3 text-sm focus-within:border-bo-primary focus-within:ring-2 focus-within:ring-bo-primary/15";

// Nút "i" cạnh tab có chú thích: bấm (cả trên điện thoại) mới mở hộp giải thích, không đổi tab.
function GiaiThichTab({ tab }) {
    if (!tab.hint) return null;
    return (
        <NutGiaiThich
            label={t("Giải thích tab {{tab}}", { tab: tab.label })}
            tieuDe={tab.hint}
            className="size-6 [&>svg]:size-3.5"
            classNameHop="w-72"
        >
            {tab.hintChiTiet}
        </NutGiaiThich>
    );
}

export default function ProductList() {
    // Du lieu danh sach hien thi tren bang Quan ly san pham.
    const [products, setProducts] = useState([]);
    const [total, setTotal] = useState(0);
    const [isLoading, setIsLoading] = useState(true);
    const [loadError, setLoadError] = useState(null);
    const requestIdRef = useRef(0);

    // Từ khóa "Xem tất cả" của ô tìm kiếm toàn hệ thống (?q=) vào thẳng bộ lọc, không tải một lượt không có từ khóa
    const [filters, setFilters] = useState(() => ({ ...DEFAULT_FILTERS, keyword: docTuKhoaUrl(window.location.search) }));
    // Ô từ khóa / khoảng giá đổi ngay khi gõ; chỉ áp vào `filters` (gọi API, đếm tab) khi ngừng gõ.
    const [draft, setDraft] = useState(() => ({ ...EMPTY_DRAFT, keyword: docTuKhoaUrl(window.location.search) }));
    // Đang ở trang mà bấm "Xem tất cả" lần nữa: đặt từ khóa mới, bộ lọc nhận sau khi ngừng gõ như thường
    const nhanTuKhoaUrl = useCallback((q) => setDraft((prev) => ({ ...prev, keyword: q })), []);
    useTuKhoaTuUrl(nhanTuKhoaUrl);

    // Tab trạng thái trên URL ?trangThai= (F5 / quay lại từ trang chi tiết vẫn đúng tab)
    const [tab, setTab] = useTabTrenUrl(STATUS_TAB_VALUES, TAB_MAC_DINH);
    const trangThai = trangThaiCuaTab(tab);

    // Danh sách thương hiệu cho bộ lọc (nạp 1 lần)
    const [brands, setBrands] = useState([]);

    const location = useLocation();
    const toastShownRef = useRef(false);
    const navigate = useNavigate();

    const [isAddModalOpen, openAddModal, closeAddModal] = useToggle(false);
    const [isEditModalOpen, openEditModal, closeEditModal] = useToggle(false);
    const [isConfirmOpen, openConfirm, closeConfirm] = useToggle(false);

    const [productToDelete, setProductToDelete] = useState(null);
    const [selectedProductId, setSelectedProductId] = useState(null);
    const [isDeleting, setIsDeleting] = useState(false);
    // Lý do máy chủ không cho ngừng kinh doanh (409: còn tồn, chứng từ dở dang, đang kiểm kê) hoặc lỗi khác — hiện trong hộp
    const [loiNgung, setLoiNgung] = useState(null);
    const [khoaNgung, setKhoaNgung] = useState(false);
    // Kinh doanh lại sản phẩm đã ngừng (SRS 4.4 "Activate"): máy chủ tự chọn Còn hàng / Hết hàng theo tồn kho
    const [spKinhDoanhLai, setSpKinhDoanhLai] = useState(null);
    const [dangKinhDoanhLai, setDangKinhDoanhLai] = useState(false);
    const [loiKinhDoanhLai, setLoiKinhDoanhLai] = useState(null);
    const coTheSua = hasAnyRole(VAI_TRO_SUA_SAN_PHAM);
    // Số SKU cần xử lý giá (chưa có giá / dưới giá vốn) trên toàn hệ thống: chỉ quản trị viên — người đổi được giá
    const [canXuLyGia, setCanXuLyGia] = useState(null);
    const taiCanXuLyGia = useCallback(() => {
        if (!coTheSua) return;
        productService.demCanXuLyGia()
            .then((dem) => setCanXuLyGia(dem ?? null))
            .catch(() => { /* thanh chú ý không bắt buộc: lỗi thì không hiện */ });
    }, [coTheSua]);
    useEffect(() => {
        queueMicrotask(taiCanXuLyGia);
    }, [taiCanXuLyGia]);

    // Điện thoại: thương hiệu + khoảng giá vào sheet "Bộ lọc"; nút ⋯ của thẻ / dòng (cảm ứng) mở sheet thao tác
    const isMobile = useIsMobile();
    const [spThaoTac, setSpThaoTac] = useState(null);
    const [moThaoTac, setMoThaoTac] = useState(false);

    // Nạp danh sách thương hiệu cho bộ lọc (lỗi thì bỏ qua, không chặn màn danh sách)
    useEffect(() => {
        let cancelled = false;
        thuongHieuService.getAll()
            .then((res) => { if (!cancelled) setBrands(res?.data ?? []); })
            .catch(() => { /* ignore */ });
        return () => { cancelled = true; };
    }, []);

    // silent: tải lại ngầm khi quay lại tab — giữ bảng đang xem, lỗi chỉ ghi log
    const fetchProducts = useCallback(async ({ silent = false } = {}) => {
        // Đổi tab / bộ lọc / trang liên tiếp có thể chạy nhiều yêu cầu cùng lúc: chỉ nhận kết quả của yêu cầu mới nhất
        const requestId = ++requestIdRef.current;
        if (!silent) {
            setIsLoading(true);
            setLoadError(null);
        }
        try {
            // [User thao tac bo loc/tim kiem]
            // -> buildProductFilterPayload
            // -> productService.filterProducts
            // -> ProductController.filter -> ProductService.filter -> ProductRepository
            const payload = buildProductFilterPayload({ ...filters, trangThai });
            const res = await productService.filterProducts(payload);
            if (requestId !== requestIdRef.current) return;
            const serverResponse = res.data;
            if (serverResponse?.status !== 200) {
                throw new Error(serverResponse?.message || LOAD_ERROR_MESSAGE);
            }
            const pageData = serverResponse.data ?? {};
            const content = pageData.content || [];
            const totalElements = pageData.totalElements || 0;

            // Trang đang xem vượt quá số trang (vd. vừa xóa dòng cuối của trang cuối) → lùi về trang cuối có dữ liệu
            const trangCuoi = trangCuoiNeuVuot({
                trang: filters.page, kichThuoc: filters.size, soDong: content.length, tong: totalElements,
            });
            if (trangCuoi != null) {
                setFilters((prev) => ({ ...prev, page: trangCuoi }));
                return; // vẫn đang tải: lần gọi cho trang cuối sẽ tắt loading
            }

            setProducts(content);
            setTotal(totalElements);
            setLoadError(null);
            setIsLoading(false);
        } catch (error) {
            if (requestId !== requestIdRef.current) return;
            console.error("Lỗi khi tải sản phẩm:", error.response?.data || error.message);
            if (silent) {
                // Giữ bảng; tắt vòng tải phòng khi lần tải ngầm này đã thay một lần tải thường đang chạy
                setIsLoading(false);
                return;
            }
            // 403 (không có quyền) đã có ô khóa riêng, không thông báo nhanh
            if (error?.response?.status !== 403) toast.error(t("Không thể tải danh sách sản phẩm"));
            // Không giữ dòng + tổng số của lần tải trước (R9). Giữ lỗi gốc để ô lỗi phân biệt 403
            setProducts([]);
            setTotal(0);
            setLoadError(error);
            setIsLoading(false);
        }
    }, [filters, trangThai]);

    // Hoãn qua microtask để tránh setState đồng bộ trong effect
    // (react-hooks/set-state-in-effect); vẫn tải lại ngay mỗi khi bộ lọc / tab / trang đổi.
    useEffect(() => {
        queueMicrotask(() => fetchProducts());
    }, [fetchProducts]);

    // ── Số trên tab: cùng từ khóa, danh mục, thương hiệu, khoảng giá; chỉ thay trạng thái (R1) ──
    const { counts: soTheoTab, reload: taiLaiSoTab } = useDemTheoTrangThai(
        STATUS_TAB_VALUES,
        async (ma) => {
            const res = await productService.filterProducts(
                buildProductFilterPayload({ ...filters, trangThai: trangThaiCuaTab(ma), page: 0, size: 1 })
            );
            if (res.data?.status !== 200) throw new Error(res.data?.message || LOAD_ERROR_MESSAGE);
            return res.data?.data?.totalElements ?? 0;
        },
        `${filters.keyword.trim()}|${filters.danhMuc}|${filters.thuongHieu}|${filters.giaTu}|${filters.giaDen}|${filters.canXuLyGia}`
    );

    // Quay lại tab thì tải lại ngầm danh sách + số trên tab + số SKU cần xử lý giá
    useTaiLaiKhiQuayLai(() => {
        taiLaiSoTab();
        fetchProducts({ silent: true });
        taiCanXuLyGia();
    }, { bat: !isLoading });

    // ── Debounce ô từ khóa + khoảng giá: không gọi API ở mỗi lần gõ phím ──
    useEffect(() => {
        const timer = setTimeout(() => {
            setFilters((prev) =>
                prev.keyword === draft.keyword && prev.giaTu === draft.giaTu && prev.giaDen === draft.giaDen
                    ? prev
                    : { ...prev, ...draft, page: 0 }
            );
        }, SEARCH_DEBOUNCE_MS);
        return () => clearTimeout(timer);
    }, [draft]);

    useEffect(() => {
        if (!location.state?.success || toastShownRef.current) return;
        toastShownRef.current = true;
        toast.success(location.state.message || t("Thao tác thành công"));
        // Xóa state nhưng giữ tham số URL (tab đang chọn)
        navigate({ pathname: location.pathname, search: location.search }, { replace: true });
    }, [location.state, navigate, location.pathname, location.search]);

    // Bộ lọc ngoài tab trạng thái (nút "Xóa lọc" chỉ xóa các bộ lọc này, giữ tab đang chọn).
    const hasActiveFilters =
        Boolean(draft.keyword.trim() || draft.giaTu || draft.giaDen) ||
        filters.thuongHieu !== "ALL" ||
        filters.danhMuc !== "ALL" ||
        filters.canXuLyGia;

    const clearFilters = useCallback(() => {
        setDraft(EMPTY_DRAFT);
        setFilters((prev) => ({ ...DEFAULT_FILTERS, size: prev.size }));
    }, []);

    // Đổi tab: ghi lên URL và về trang đầu
    const changeTab = useCallback((value) => {
        setTab(value);
        setFilters((prev) => (prev.page === 0 ? prev : { ...prev, page: 0 }));
    }, [setTab]);

    const handleDeleteClick = useCallback((product) => {
        // Mở hộp xác nhận ngừng kinh doanh (xóa mềm: trạng thái 2, không xóa dữ liệu).
        if (!product || daNgungKinhDoanh(product)) return;
        setProductToDelete(product);
        setLoiNgung(null);
        setKhoaNgung(false);
        openConfirm();
    }, [openConfirm]);

    const handleConfirmDelete = useCallback(async () => {
        if (!productToDelete) return;
        try {
            setIsDeleting(true);
            setLoiNgung(null);
            // Frontend -> productService.deleteProduct -> SanPhamQuanAoController.softDelete -> changeStatus(id, 2):
            // máy chủ kiểm tồn, đơn bán / đơn mua / phiếu chuyển dở dang và kiểm kê trước khi ngừng (409 kèm số liệu).
            await productService.deleteProduct(productToDelete.id);
            toast.success(t("Đã ngừng kinh doanh sản phẩm"));
            closeConfirm();
            setProductToDelete(null);
            fetchProducts();
            taiLaiSoTab();
        } catch (error) {
            console.error("Lỗi khi ngừng kinh doanh sản phẩm:", error);
            // Không đóng hộp: hiện lý do ngay trong hộp; 409 thì khóa nút (thử lại vẫn bị chặn tới khi xử lý xong)
            setLoiNgung(getApiErrorMessage(error, t("Không ngừng kinh doanh được sản phẩm. Vui lòng thử lại.")));
            const biChan = getApiErrorStatus(error) === 409;
            setKhoaNgung(biChan);
            // Bị chặn có thể vì danh sách đang xem đã cũ (người khác vừa ngừng, vừa nhập hàng): tải lại ngầm cho đúng trạng thái
            if (biChan) {
                fetchProducts({ silent: true });
                taiLaiSoTab();
            }
        } finally {
            setIsDeleting(false);
        }
    }, [productToDelete, closeConfirm, fetchProducts, taiLaiSoTab]);

    const moKinhDoanhLai = useCallback((product) => {
        if (!product || !daNgungKinhDoanh(product)) return;
        setLoiKinhDoanhLai(null);
        setSpKinhDoanhLai(product);
    }, []);

    const xacNhanKinhDoanhLai = useCallback(async () => {
        if (!spKinhDoanhLai) return;
        try {
            setDangKinhDoanhLai(true);
            setLoiKinhDoanhLai(null);
            // PATCH /status?status=1 → máy chủ tính lại Còn hàng / Hết hàng theo tồn thật, không nhận nguyên số 1
            await productService.updateStatus(spKinhDoanhLai.id, 1);
            toast.success(t("Đã cho kinh doanh lại {{sanPham}}", { sanPham: spKinhDoanhLai.tenSanPham }));
            setSpKinhDoanhLai(null);
            fetchProducts();
            taiLaiSoTab();
        } catch (error) {
            console.error("Lỗi khi cho kinh doanh lại sản phẩm:", error);
            setLoiKinhDoanhLai(getApiErrorMessage(error, t("Không cho kinh doanh lại được sản phẩm. Vui lòng thử lại.")));
        } finally {
            setDangKinhDoanhLai(false);
        }
    }, [spKinhDoanhLai, fetchProducts, taiLaiSoTab]);

    const handleCancelDelete = useCallback(() => {
        if (!isDeleting) { setProductToDelete(null); setLoiNgung(null); setKhoaNgung(false); closeConfirm(); }
    }, [isDeleting, closeConfirm]);

    const updateFilter = useCallback((field, value, resetPage = true) => {
        // Dong bo gia tri bo loc, mac dinh quay ve trang dau khi bo loc thay doi.
        setFilters(prev => ({ ...prev, [field]: value, ...(resetPage && { page: 0 }) }));
    }, []);

    const updateDraft = useCallback((field) => (e) => {
        const value = e.target.value;
        setDraft((prev) => ({ ...prev, [field]: value }));
    }, []);

    // Sau khi Them/Sua thanh cong, refresh lai danh sach va so tren tab de UI phan anh du lieu moi nhat.
    const handleModalSuccess = useCallback(() => { fetchProducts(); taiLaiSoTab(); taiCanXuLyGia(); }, [fetchProducts, taiLaiSoTab, taiCanXuLyGia]);

    /** "Xem các sản phẩm này": số đếm là của cả hệ thống nên bỏ mọi bộ lọc khác, về tab Tất cả. */
    const xemCanXuLyGia = useCallback(() => {
        setDraft(EMPTY_DRAFT);
        setFilters((prev) => ({ ...DEFAULT_FILTERS, size: prev.size, canXuLyGia: true }));
        setTab(TAB_MAC_DINH);
    }, [setTab]);
    const soChuaCoGia = Number(canXuLyGia?.chuaCoGia) || 0;
    const soDuoiGiaVon = Number(canXuLyGia?.duoiGiaVon) || 0;

    // Sheet thao tác (điện thoại, máy tính bảng dọc): Xem / Sửa / Xóa của sản phẩm vừa bấm ⋯
    const moSheetThaoTac = (product) => {
        setSpThaoTac(product);
        setMoThaoTac(true);
    };
    const luaChonThuongHieu = [
        { value: "ALL", label: t("Tất cả thương hiệu") },
        ...brands.map((brand) => ({
            value: String(brand.id),
            label: Number(brand.trangThai) !== 1 ? t("{{tenThuongHieu}} (Ngừng)", { tenThuongHieu: brand.tenThuongHieu }) : brand.tenThuongHieu,
        })),
    ];

    // Số chỉ hiện khi đã đếm xong và danh sách không lỗi (R9); số 0 tự ẩn trong StatusTabs.
    const statusTabs = STATUS_TABS.map((tab0) => ({
        value: tab0.value,
        label: tab0.label,
        giaiThich: <GiaiThichTab tab={tab0} />,
        count: loadError ? null : soTheoTab[tab0.value],
    }));
    const emptyTabLabel = STATUS_TABS.find((tab0) => tab0.value === tab)?.label;

    return (
        <PageContainer fill className="space-y-4">
            <ListPageHeader
                actions={
                    coTheSua ? (
                        <Button
                            onClick={openAddModal}
                            className="bg-bo-primary text-white hover:bg-bo-primary-hover"
                        >
                            <Plus className="h-4 w-4" />
                            {t("Thêm sản phẩm")}
                        </Button>
                    ) : null
                }
            />

            {/* SKU chưa có giá (không bán, không in tem được) hoặc bán thấp hơn giá vốn: quản trị viên sửa ở form Sửa sản phẩm */}
            {coTheSua && !filters.canXuLyGia ? (
                <AttentionBar
                    count={soChuaCoGia + soDuoiGiaVon}
                    tone="warning"
                    actionLabel={t("Xem các sản phẩm này")}
                    onAction={xemCanXuLyGia}
                >
                    {[
                        soChuaCoGia > 0 ? (
                            <Fragment key="chua">
                                <strong className="font-semibold">{formatNumber(soChuaCoGia)} SKU</strong> {t("chưa có giá bán")}
                            </Fragment>
                        ) : null,
                        soDuoiGiaVon > 0 ? (
                            <Fragment key="duoi">
                                <strong className="font-semibold">{formatNumber(soDuoiGiaVon)} SKU</strong> {t("đang bán thấp hơn giá vốn")}
                            </Fragment>
                        ) : null,
                    ]
                        .filter(Boolean)
                        .flatMap((phan, i) => (i ? [<Fragment key={`va-${i}`}> {t("và")} </Fragment>, phan] : [phan]))}
                    .
                </AttentionBar>
            ) : null}

            {/* ══ BẢNG: tab trạng thái + tìm kiếm + thương hiệu + khoảng giá cùng một hàng ══ */}
            <TableShell
                fill
                toolbar={
                    <ListToolbar
                        tabs={
                            <StatusTabs
                                label={t("Lọc sản phẩm theo trạng thái")}
                                tabs={statusTabs}
                                value={tab}
                                onChange={changeTab}
                            />
                        }
                        hasFilter={hasActiveFilters}
                        onClear={clearFilters}
                    >
                        {filters.canXuLyGia ? (
                            <span className="inline-flex h-[30px] shrink-0 items-center gap-1 self-center rounded-full bg-bo-primary-soft pr-1 pl-2.5 text-[13px] font-medium text-bo-primary-strong">
                                {t("Cần xử lý giá")}
                                <button
                                    type="button"
                                    aria-label={t("Bỏ lọc Cần xử lý giá")}
                                    onClick={() => updateFilter("canXuLyGia", false)}
                                    className="grid size-[22px] place-items-center rounded-full hover:bg-white/70 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-bo-primary/30 max-sm:size-11"
                                >
                                    <X className="size-[13px]" aria-hidden="true" />
                                </button>
                            </span>
                        ) : null}
                        <SearchInput
                            label={t("Tìm sản phẩm")}
                            placeholder={t("Tên, mã, mã vạch")}
                            value={draft.keyword}
                            onChange={updateDraft("keyword")}
                            onClear={() => {
                                setDraft((prev) => ({ ...prev, keyword: "" }));
                                updateFilter("keyword", "");
                            }}
                            className="sm:w-[300px]"
                        />

                        {isMobile ? (
                            <>
                                {/* Điện thoại: khoảng giá + thương hiệu thành ô của sheet "Bộ lọc" (có chip bỏ lọc) */}
                                <label className={O_GIA_DIEN_THOAI}>
                                    <span className="w-14 shrink-0 text-xs text-bo-muted">{t("Giá từ")}</span>
                                    <Input
                                        type="number"
                                        inputMode="numeric"
                                        min="0"
                                        aria-label={t("Giá từ")}
                                        value={draft.giaTu}
                                        onChange={updateDraft("giaTu")}
                                        className="h-8 min-w-0 flex-1 border-0 bg-transparent px-0 text-bo-foreground shadow-none focus-visible:ring-0"
                                    />
                                    <span className="shrink-0 text-xs text-bo-muted">₫</span>
                                </label>
                                <label className={O_GIA_DIEN_THOAI}>
                                    <span className="w-14 shrink-0 text-xs text-bo-muted">{t("Giá đến")}</span>
                                    <Input
                                        type="number"
                                        inputMode="numeric"
                                        min="0"
                                        aria-label={t("Giá đến")}
                                        value={draft.giaDen}
                                        onChange={updateDraft("giaDen")}
                                        className="h-8 min-w-0 flex-1 border-0 bg-transparent px-0 text-bo-foreground shadow-none focus-visible:ring-0"
                                    />
                                    <span className="shrink-0 text-xs text-bo-muted">₫</span>
                                </label>
                                <FilterSelect
                                    label={t("Thương hiệu")}
                                    value={filters.thuongHieu}
                                    options={luaChonThuongHieu}
                                    onChange={(value) => updateFilter("thuongHieu", value)}
                                />
                            </>
                        ) : (
                        <>
                        {/* Thương hiệu */}
                        <DropdownMenu modal={false}>
                            <DropdownMenuTrigger asChild>
                                <Button
                                    variant="outline"
                                    aria-label={t("Lọc theo thương hiệu")}
                                    className="h-9 w-full justify-between gap-2 border-bo-border bg-bo-surface px-3 text-sm font-normal text-bo-foreground hover:bg-bo-surface-subtle sm:w-[190px]"
                                >
                                    <span className="truncate">
                                        {filters.thuongHieu === "ALL"
                                            ? t("Tất cả thương hiệu")
                                            : brands.find((b) => b.id === Number(filters.thuongHieu))?.tenThuongHieu ?? t("Thương hiệu")}
                                    </span>
                                    <ChevronDown className="size-4 shrink-0 opacity-60" />
                                </Button>
                            </DropdownMenuTrigger>
                            <DropdownMenuContent
                                align="end"
                                className="z-50 max-h-[400px] min-w-[var(--radix-dropdown-menu-trigger-width)] overflow-y-auto rounded-lg border border-bo-border bg-bo-surface p-1 shadow-lg"
                            >
                                <DropdownMenuItem
                                    onClick={() => updateFilter("thuongHieu", "ALL")}
                                    className="flex cursor-pointer items-center justify-between rounded-md px-2.5 py-1.5 text-sm text-slate-700 focus:bg-slate-100 focus:text-slate-900"
                                >
                                    {t("Tất cả thương hiệu")}
                                    {filters.thuongHieu === "ALL" && <Check className="h-4 w-4" />}
                                </DropdownMenuItem>
                                {brands.map((brand) => (
                                    <DropdownMenuItem
                                        key={brand.id}
                                        onClick={() => updateFilter("thuongHieu", String(brand.id))}
                                        className="flex cursor-pointer items-center justify-between rounded-md px-2.5 py-1.5 text-sm text-slate-700 focus:bg-slate-100 focus:text-slate-900"
                                    >
                                        <span className="min-w-0 truncate">
                                            {brand.tenThuongHieu}
                                            {Number(brand.trangThai) !== 1 && (
                                                <span className="ml-2 text-xs text-bo-muted">{t("(Ngừng)")}</span>
                                            )}
                                        </span>
                                        {filters.thuongHieu === String(brand.id) && <Check className="h-4 w-4 shrink-0" />}
                                    </DropdownMenuItem>
                                ))}
                            </DropdownMenuContent>
                        </DropdownMenu>

                        {/* Khoảng giá bán: một nút mở hộp Từ – Đến, áp khi bấm Áp dụng (không qua debounce) */}
                        <NutLocGiaBan
                            giaTu={draft.giaTu}
                            giaDen={draft.giaDen}
                            onApDung={(giaTu, giaDen) => {
                                setDraft((prev) => ({ ...prev, giaTu, giaDen }));
                                setFilters((prev) => ({ ...prev, giaTu, giaDen, page: 0 }));
                            }}
                        />
                        </>
                        )}
                    </ListToolbar>
                }
                footer={
                    !isLoading && !loadError && total > 0 ? (
                        <TablePagination
                            page={filters.page}
                            size={filters.size}
                            total={total}
                            onPageChange={(page) => updateFilter("page", page, false)}
                            onSizeChange={(size) => updateFilter("size", Number(size))}
                        />
                    ) : null
                }
            >
                {isLoading ? (
                    <LoadingState label={t("Đang tải danh sách sản phẩm")} />
                ) : loadError ? (
                    <ErrorState
                        description={loadError?.response?.data?.message || LOAD_ERROR_MESSAGE}
                        error={loadError}
                        onRetry={() => {
                            fetchProducts();
                            taiLaiSoTab();
                        }}
                    />
                ) : products.length === 0 ? (
                    filters.canXuLyGia && !draft.keyword.trim() && !draft.giaTu && !draft.giaDen && filters.thuongHieu === "ALL" && filters.danhMuc === "ALL" && tab === TAB_MAC_DINH ? (
                        <EmptyState
                            icon={CircleCheck}
                            title={t("Không còn SKU cần xử lý giá")}
                            description={t("Mọi SKU đang hoạt động đã có giá bán và không thấp hơn giá vốn.")}
                            action={
                                <Button
                                    variant="outline"
                                    onClick={() => updateFilter("canXuLyGia", false)}
                                    className="border-bo-border bg-bo-surface text-bo-foreground hover:bg-bo-surface-subtle"
                                >
                                    {t("Bỏ lọc Cần xử lý giá")}
                                </Button>
                            }
                        />
                    ) : hasActiveFilters ? (
                        <EmptyState
                            icon={SearchX}
                            title={t("Không tìm thấy sản phẩm phù hợp")}
                            description={t("Thử đổi từ khóa, thương hiệu hoặc khoảng giá.")}
                            action={
                                <Button
                                    variant="outline"
                                    onClick={clearFilters}
                                    className="border-bo-border bg-bo-surface text-bo-foreground hover:bg-bo-surface-subtle"
                                >
                                    {t("Xóa lọc")}
                                </Button>
                            }
                        />
                    ) : tab !== TAB_MAC_DINH ? (
                        <EmptyState
                            icon={Package}
                            title={t("Không có sản phẩm nào ở trạng thái \"{{trangThai}}\"", { trangThai: emptyTabLabel })}
                            description={t("Chọn tab Tất cả để xem mọi sản phẩm.")}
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
                            icon={Package}
                            title={t("Chưa có sản phẩm")}
                            description={coTheSua
                                ? t("Thêm sản phẩm để quản lý biến thể, giá bán và tồn kho.")
                                : t("Sản phẩm sẽ hiện tại đây khi được thêm.")}
                        />
                    )
                ) : (
                    <>
                    {/* Điện thoại: mỗi sản phẩm một thẻ — ảnh, tên + trạng thái, thương hiệu · số phân loại, ngày tạo + giá bán;
                        chạm thẻ mở chi tiết, nút ⋯ (44px, góc trên phải) mở sheet Xem / Sửa / Xóa */}
                    <ul className="divide-y divide-bo-border md:hidden">
                        {products.map((product) => {
                            const giaBan = dinhDangKhoangGia(product.bienTheSanPhams, "giaBan");
                            const anh = product.anhQuanAos?.[0]?.tepTin?.duongDan;
                            const soPhanLoai = product.bienTheSanPhams?.length ?? 0;
                            return (
                                <li key={product.id} className="relative">
                                    <Link
                                        to={`/products/${product.id}`}
                                        className="flex min-w-0 items-start gap-3 px-4 py-3 active:bg-bo-surface-subtle"
                                    >
                                        <span className="flex size-14 shrink-0 items-center justify-center overflow-hidden rounded-lg border border-bo-border bg-slate-100">
                                            {anh ? (
                                                <img src={anh} alt="" className="h-full w-full object-cover" />
                                            ) : (
                                                <Package className="size-5 text-slate-300" aria-hidden="true" />
                                            )}
                                        </span>
                                        <span className="grid min-w-0 flex-1 gap-0.5">
                                            <span className="flex items-start justify-between gap-2 pr-8">
                                                <span className="line-clamp-2 min-w-0 font-semibold leading-5 text-bo-foreground">{product.tenSanPham}</span>
                                                <StatusBadge label={nhanTrangThai(product.trangThai)} />
                                            </span>
                                            <span className="truncate text-[13px] text-bo-muted">
                                                {product.thuongHieu?.tenThuongHieu || t("Chưa có thương hiệu")} · {t("{{count}} phân loại", { count: soPhanLoai })}
                                            </span>
                                            <TonKhiNgung product={product} />
                                            <span className="flex items-baseline justify-between gap-3 text-[13px] text-bo-muted">
                                                <span className="shrink-0 tabular-nums">{formatDate(product.ngayTao)}</span>
                                                <span className="min-w-0 truncate text-right text-[15px] font-semibold tabular-nums text-bo-foreground">
                                                    {giaBan ?? "—"}
                                                </span>
                                            </span>
                                        </span>
                                    </Link>
                                    <NutThaoTac nhan={product.tenSanPham} onClick={() => moSheetThaoTac(product)} className="absolute right-1 top-1.5" />
                                </li>
                            );
                        })}
                    </ul>
                    {/* Bảng dữ liệu: khung giãn hết màn, thân bảng tự cuộn, tiêu đề cột đứng yên.
                        Máy tính bảng dọc (cảm ứng): bỏ cột STT, Thương hiệu, Ngày tạo (đưa thành dòng phụ dưới tên);
                        ba nút thao tác 32px thay bằng một nút ⋯ 44px mở sheet thao tác — để không vuốt ngang */}
                    <table className="w-full min-w-[1100px] text-sm max-md:hidden cam-ung:max-lg:min-w-0">
                        <thead className="sticky top-0 z-10">
                        <tr className="border-b border-bo-border bg-bo-surface-subtle">
                            <th className="h-10 px-3 text-center whitespace-nowrap text-[11px] font-semibold uppercase tracking-wide text-bo-muted cam-ung:max-lg:hidden">
                                {t("STT")}
                            </th>
                            <th className="h-10 px-3 text-left whitespace-nowrap text-[11px] font-semibold uppercase tracking-wide text-bo-muted">
                                {t("Hình ảnh")}
                            </th>
                            <th className="h-10 px-3 text-left whitespace-nowrap text-[11px] font-semibold uppercase tracking-wide text-bo-muted">
                                {t("Tên sản phẩm")}
                            </th>
                            <th className="h-10 px-3 text-left whitespace-nowrap text-[11px] font-semibold uppercase tracking-wide text-bo-muted cam-ung:max-lg:hidden">
                                {t("Thương hiệu")}
                            </th>
                            <th className="h-10 px-3 text-right whitespace-nowrap text-[11px] font-semibold uppercase tracking-wide text-bo-muted">
                                {t("Giá bán")}
                            </th>
                            <th className="h-10 px-3 text-left whitespace-nowrap text-[11px] font-semibold uppercase tracking-wide text-bo-muted">
                                {t("Trạng thái")}
                            </th>
                            <th className="h-10 px-3 text-left whitespace-nowrap text-[11px] font-semibold uppercase tracking-wide text-bo-muted cam-ung:max-lg:hidden">
                                {t("Ngày tạo")}
                            </th>
                            <th className={`h-10 px-3 text-center whitespace-nowrap text-[11px] font-semibold uppercase tracking-wide text-bo-muted ${coTheSua ? "w-28" : "hidden cam-ung:max-lg:table-cell"}`}>
                                {t("Thao tác")}
                            </th>
                        </tr>
                        </thead>
                        <tbody className="divide-y divide-bo-border">
                        {products.map((product, index) => {
                            // Giá theo biến thể đang bán: một giá "980.000 ₫", khác giá "450.000 ₫ – 980.000 ₫"
                            const giaBan = dinhDangKhoangGia(product.bienTheSanPhams, "giaBan");
                            return (
                            <tr
                                key={product.id}
                                className="transition-colors hover:bg-bo-surface-subtle"
                            >
                                {/* STT */}
                                <td className="px-3 py-3 text-center text-xs text-bo-muted cam-ung:max-lg:hidden">
                                    {filters.page * filters.size + index + 1}
                                </td>

                                {/* Hình ảnh */}
                                <td className="px-3 py-3">
                                    <div className="flex h-12 w-12 items-center justify-center overflow-hidden rounded-lg border border-bo-border bg-slate-100">
                                        {product.anhQuanAos?.[0]?.tepTin?.duongDan ? (
                                            <img
                                                src={product.anhQuanAos[0].tepTin.duongDan}
                                                alt={product.tenSanPham}
                                                className="h-full w-full object-cover"
                                            />
                                        ) : (
                                            <Package className="h-5 w-5 text-slate-300" />
                                        )}
                                    </div>
                                </td>

                                {/* Tên sản phẩm */}
                                <td className="max-w-[260px] px-3 py-3 cam-ung:max-lg:max-w-[220px]">
                                    <Link
                                        to={`/products/${product.id}`}
                                        title={product.tenSanPham}
                                        className="block w-full truncate text-left font-semibold leading-snug text-bo-foreground hover:underline"
                                    >
                                        {product.tenSanPham}
                                    </Link>
                                    {product.moTa && (
                                        <p className="mt-0.5 line-clamp-1 text-xs text-bo-muted">
                                            {product.moTa}
                                        </p>
                                    )}
                                    {/* Máy tính bảng dọc: thương hiệu · ngày tạo thay cho hai cột đã ẩn */}
                                    <p className="mt-0.5 hidden truncate text-xs text-bo-muted cam-ung:max-lg:block">
                                        {product.thuongHieu?.tenThuongHieu || t("Chưa có thương hiệu")} · {formatDate(product.ngayTao)}
                                    </p>
                                </td>

                                {/* Thương hiệu */}
                                <td className="max-w-[180px] px-3 py-3 cam-ung:max-lg:hidden">
                                    {product.thuongHieu?.tenThuongHieu ? (
                                        <span className="block truncate text-slate-700" title={product.thuongHieu.tenThuongHieu}>
                                            {product.thuongHieu.tenThuongHieu}
                                        </span>
                                    ) : (
                                        <span className="text-xs italic text-bo-muted">{t("Chưa xác định")}</span>
                                    )}
                                </td>

                                {/* Giá bán (biến thể đang bán) */}
                                <td className="whitespace-nowrap px-3 py-3 text-right tabular-nums">
                                    {giaBan ? (
                                        <span className="text-bo-foreground">{giaBan}</span>
                                    ) : (
                                        <span className="text-bo-muted">—</span>
                                    )}
                                </td>

                                {/* Trạng thái */}
                                <td className="px-3 py-3">
                                    {product.trangThai === 1 ? (
                                        <StatusBadge /* i18n-giu-nguyen: StatusBadge tự dịch */ label="Còn hàng" />
                                    ) : product.trangThai === 0 ? (
                                        <StatusBadge /* i18n-giu-nguyen: StatusBadge tự dịch */ label="Hết hàng" />
                                    ) : (
                                        <>
                                            <StatusBadge /* i18n-giu-nguyen: StatusBadge tự dịch */ label="Ngừng hoạt động" />
                                            <TonKhiNgung product={product} className="mt-1" />
                                        </>
                                    )}
                                </td>

                                {/* Ngày tạo */}
                                <td className="whitespace-nowrap px-3 py-3 text-sm tabular-nums text-bo-muted cam-ung:max-lg:hidden">
                                    {formatDate(product.ngayTao)}
                                </td>

                                {/* Thao tác: máy tính có Sửa + ⋯ (bấm tên để xem); máy tính bảng dọc có nút ⋯ mở sheet.
                                    Không có quyền sửa thì trên máy tính không còn việc gì nên ẩn cột, chỉ giữ cho máy tính bảng */}
                                <td className={`px-3 py-3 ${coTheSua ? "" : "hidden cam-ung:max-lg:table-cell"}`}>
                                    {coTheSua ? (
                                        <RowActions className="cam-ung:max-lg:hidden">
                                            <RowActionButton
                                                icon={SquarePen}
                                                label={t("Chỉnh sửa")}
                                                onClick={() => { setSelectedProductId(product.id); openEditModal(); }}
                                            />
                                            <RowActionMenu
                                                label={t("Thao tác khác với {{ten}}", { ten: product.tenSanPham })}
                                                items={[
                                                    {
                                                        icon: Eye,
                                                        label: t("Xem chi tiết"),
                                                        onSelect: () => navigate(`/products/${product.id}`),
                                                    },
                                                    "separator",
                                                    // Cùng một chỗ: đang kinh doanh → Ngừng kinh doanh; đã ngừng → Kinh doanh lại
                                                    daNgungKinhDoanh(product)
                                                        ? {
                                                              icon: RotateCcw,
                                                              label: t("Kinh doanh lại"),
                                                              description: t("Bán và nhập hàng như bình thường."),
                                                              onSelect: () => moKinhDoanhLai(product),
                                                          }
                                                        : {
                                                              icon: CirclePause,
                                                              label: t("Ngừng kinh doanh"),
                                                              description: t("Không bán, không nhập thêm. Chỉ ngừng được khi hết tồn, không còn chứng từ dở dang và không đang kiểm kê."),
                                                              onSelect: () => handleDeleteClick(product),
                                                          },
                                                ]}
                                            />
                                        </RowActions>
                                    ) : null}
                                    <NutThaoTac
                                        nhan={product.tenSanPham}
                                        vien
                                        onClick={() => moSheetThaoTac(product)}
                                        className="mx-auto hidden cam-ung:max-lg:flex"
                                    />
                                </td>
                            </tr>
                            );
                        })}
                        </tbody>
                    </table>
                    </>
                )}
            </TableShell>

            {/* Sheet thao tác của một sản phẩm (nút ⋯ trên thẻ điện thoại / dòng máy tính bảng dọc);
                Sửa / Ngừng kinh doanh chỉ cho vai trò được ghi sản phẩm */}
            <SheetThaoTac
                mo={moThaoTac}
                onDoiMo={setMoThaoTac}
                tieuDe={spThaoTac?.tenSanPham}
                moTa={t("Thao tác với sản phẩm")}
                thaoTac={[
                    { khoa: "xem", icon: Eye, nhan: t("Xem chi tiết"), onChon: () => navigate(`/products/${spThaoTac?.id}`) },
                    ...(coTheSua
                        ? [
                            { khoa: "sua", icon: SquarePen, nhan: t("Chỉnh sửa"), onChon: () => { setSelectedProductId(spThaoTac?.id); openEditModal(); } },
                            // Sản phẩm đã ngừng kinh doanh: Kinh doanh lại thay cho Ngừng kinh doanh
                            daNgungKinhDoanh(spThaoTac)
                                ? { khoa: "kinh-doanh-lai", icon: RotateCcw, nhan: t("Kinh doanh lại"), onChon: () => moKinhDoanhLai(spThaoTac) }
                                // Ngừng kinh doanh làm lại được nên không tô đỏ (như menu ⋯ trên máy tính); hộp xác nhận vẫn cảnh báo
                                : { khoa: "ngung", icon: CirclePause, nhan: t("Ngừng kinh doanh"), onChon: () => handleDeleteClick(spThaoTac) },
                        ]
                        : []),
                ]}
            />

            {/* ══ MODALS & DRAWER ══════════════════════════════════════════════════ */}
            <AddProductModal
                isOpen={isAddModalOpen}
                onClose={closeAddModal}
                onSuccess={handleModalSuccess}
            />

            <EditProductModal
                isOpen={isEditModalOpen}
                onClose={() => { setSelectedProductId(null); closeEditModal(); }}
                onSuccess={handleModalSuccess}
                productId={selectedProductId}
            />

            {/* "Xóa" là ngừng kinh doanh (trạng thái Ngừng hoạt động), không xóa dữ liệu; máy chủ chặn khi còn tồn / chứng từ dở dang */}
            <HopXacNhanChungTu
                mo={isConfirmOpen}
                onDoiMo={(mo) => { if (!mo) handleCancelDelete(); }}
                tieuDe={t("Ngừng kinh doanh sản phẩm")}
                moTa={t("{{sanPham}} sẽ chuyển sang Ngừng hoạt động, không bị xóa: thông tin và lịch sử chứng từ vẫn giữ nguyên. Chỉ ngừng được khi đã hết tồn kho và không còn đơn bán chưa giao xong, yêu cầu nhập hàng, đơn mua hay phiếu chuyển kho đang xử lý. Sau khi ngừng, sản phẩm không bán được ở quầy và các sàn nhận số tồn 0.", { sanPham: productToDelete ? `"${productToDelete.tenSanPham}"` : t("Sản phẩm") })}
                nhanXacNhan={t("Ngừng kinh doanh")}
                iconXacNhan={CirclePause}
                kieu="nguyHiem"
                dangChay={isDeleting}
                khoaXacNhan={khoaNgung}
                loi={loiNgung}
                onXacNhan={handleConfirmDelete}
            />

            <HopXacNhanChungTu
                mo={Boolean(spKinhDoanhLai)}
                onDoiMo={(mo) => { if (!mo && !dangKinhDoanhLai) { setSpKinhDoanhLai(null); setLoiKinhDoanhLai(null); } }}
                tieuDe={t("Kinh doanh lại sản phẩm")}
                moTa={t("\"{{sanPham}}\" sẽ được kinh doanh lại. Trạng thái Còn hàng hay Hết hàng tính theo tồn kho hiện tại; các sàn đã liên kết nhận lại số tồn thật ở lượt đồng bộ kế tiếp.", { sanPham: spKinhDoanhLai?.tenSanPham ?? "" })}
                nhanXacNhan={t("Kinh doanh lại")}
                iconXacNhan={RotateCcw}
                dangChay={dangKinhDoanhLai}
                loi={loiKinhDoanhLai}
                onXacNhan={xacNhanKinhDoanhLai}
            />

        </PageContainer>
    );
}
