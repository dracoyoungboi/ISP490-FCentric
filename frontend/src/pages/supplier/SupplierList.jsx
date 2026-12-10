// src/pages/supplier/SupplierList.jsx
import { useState, useEffect, useCallback, useMemo, useRef } from 'react';
import { Link, useLocation, useNavigate, useSearchParams } from 'react-router-dom';
import {
    Plus, SquarePen, Trash2, Eye, Users, CirclePause, RotateCcw,
    Phone, Mail, User2, SearchX,
} from 'lucide-react';
import { toast } from "@/lib/thongBaoNhanh";

import PageContainer from "@/components/backoffice/PageContainer";
import EmptyState from "@/components/shared/EmptyState";
import ErrorState from "@/components/shared/ErrorState";
import ListPageHeader from "@/components/shared/ListPageHeader";
import ListToolbar from "@/components/shared/ListToolbar";
import LoadingState from "@/components/shared/LoadingState";
import { RowActionButton, RowActionMenu, RowActions } from "@/components/shared/RowActions";
import SearchInput from "@/components/shared/SearchInput";
import StatusBadge from "@/components/shared/StatusBadge";
import StatusTabs from "@/components/shared/StatusTabs";
import TablePagination from "@/components/shared/TablePagination";
import TableShell from "@/components/shared/TableShell";
import SupplierDeleteDialog from "@/components/supplier/SupplierDeleteDialog";
import SupplierStatusDialog from "@/components/supplier/SupplierStatusDialog";
import SupplierFormDialog from "@/components/supplier/SupplierFormDialog";
import { laHoatDong } from "@/components/supplier/quyTacNhaCungCap";
import { Button } from "@/components/ui/button";
import { SO_DONG_MAC_DINH } from "@/constants/phanTrang";
import useTaiLaiKhiQuayLai from "@/hooks/useTaiLaiKhiQuayLai";
import useTuKhoaTuUrl, { docTuKhoaUrl } from "@/hooks/useTuKhoaTuUrl";
import { getAllSupplier } from "@/services/supplierService";
import { getApiErrorMessage } from "@/utils/apiError";
import { ROLES, hasAnyRole } from "@/utils/roles";
import { t } from "@/i18n";

// Thêm / sửa / xóa / ngừng hoạt động: khớp quyền ở backend (NhaCungCapController).
// Quản lý kho vẫn xem được danh sách và chi tiết nhưng không thấy các nút này.
const QUYEN_QUAN_LY_NCC = [ROLES.QUAN_TRI_VIEN, ROLES.NHAN_VIEN_MUA_HANG];
// Dòng vừa thêm được tô nền vài giây để dễ thấy.
const NEW_ROW_HIGHLIGHT_MS = 4000;

// ── Tab trạng thái (bố cục A+G) — giữ trên URL ?trangThai= ───────────────
const STATUS_TABS = [
    { value: "tat-ca",          label: t("Tất cả") },
    { value: "hoat-dong",       label: t("Hoạt động") },
    { value: "ngung-hoat-dong", label: t("Ngừng hoạt động") },
];
const STATUS_TAB_VALUES = STATUS_TABS.map((tab) => tab.value);
const EMPTY_TAB_TITLE = {
    "hoat-dong":       t("Không có nhà cung cấp nào đang hoạt động"),
    "ngung-hoat-dong": t("Không có nhà cung cấp nào ngừng hoạt động"),
};

// Máy tính bảng dọc (cảm ứng): ẩn cột STT, Mã NCC, SĐT, Email (đưa thành dòng phụ dưới tên / người liên hệ)
const COT_AN_TREN_TABLET = new Set([0, 1, 4, 5]);

// Khớp badge trong bảng: trangThai = 1 là "Hoạt động", còn lại là "Ngừng hoạt động".
const matchTab = (item, tab) =>
    tab === "tat-ca" || (tab === "hoat-dong" ? laHoatDong(item) : !laHoatDong(item));

// Số điện thoại bỏ khoảng trắng, dấu chấm, gạch, ngoặc; "+84" / "84" (11 số) đầu số thành "0" — như ô tìm kiếm toàn hệ thống
const chuanHoaSdt = (value) => {
    const gon = String(value ?? "").replace(/[\s.()-]/g, "").replace(/^\+84/, "0");
    return /^84\d{9}$/.test(gon) ? `0${gon.slice(2)}` : gon;
};

// Danh sách nhà cung cấp nhỏ: tải một lần, lọc ngay trên máy (không gọi lại API mỗi lần gõ).
// Cùng các trường với nhóm Nhà cung cấp của ô tìm kiếm toàn hệ thống, để "Xem tất cả" ra đúng các dòng đã thấy.
const matchSearch = (item, search) => {
    const keyword = search.trim().toLowerCase();
    if (!keyword) return true;
    const sdt = chuanHoaSdt(keyword);
    if (/^\d{4,}$/.test(sdt) && chuanHoaSdt(item.soDienThoai).includes(sdt)) return true;
    return [item.maNhaCungCap, item.tenNhaCungCap, item.maSoThue, item.nguoiLienHe, item.soDienThoai, item.email]
        .some((value) => value?.toLowerCase().includes(keyword));
};

// ── Main component ────────────────────────────────────────────────────────
export default function SupplierList() {
    const location = useLocation();
    const navigate = useNavigate();
    const coTheQuanLy = hasAnyRole(QUYEN_QUAN_LY_NCC);

    const [suppliers,    setSuppliers]    = useState([]);
    // ?q= từ "Xem tất cả" của ô tìm kiếm toàn hệ thống: vào thẳng ô tìm của trang
    const [search,       setSearch]       = useState(() => docTuKhoaUrl(window.location.search));
    useTuKhoaTuUrl(setSearch);
    const [loading,      setLoading]      = useState(true);
    const [loadError,    setLoadError]    = useState(null);
    const [searchParams, setSearchParams] = useSearchParams();
    const tabParam     = searchParams.get("trangThai");
    const filterStatus = STATUS_TAB_VALUES.includes(tabParam) ? tabParam : "tat-ca";

    // Popup Thêm / Sửa: supplier null = thêm mới. Đóng popup chỉ đổi `open`, giữ `supplier`
    // để nội dung không đổi giữa chừng khi hiệu ứng đóng còn chạy.
    // /supplier/new (đường dẫn cũ) chuyển về đây kèm state để mở sẵn popup thêm mới.
    const [formDialog, setFormDialog] = useState(() => ({
        open: Boolean(location.state?.openCreateSupplier) && coTheQuanLy,
        supplier: null,
    }));
    const [deleteDialog, setDeleteDialog] = useState({ open: false, supplier: null });
    const [statusDialog, setStatusDialog] = useState({ open: false, supplier: null });
    const openForm = (supplier = null) => setFormDialog({ open: true, supplier });
    const [highlightId, setHighlightId] = useState(null);

    // Pagination
    const [pageNumber,  setPageNumber]  = useState(0);
    const [pageSize,    setPageSize]    = useState(SO_DONG_MAC_DINH);

    // Chỉ nhận kết quả của lần tải mới nhất: lần tải ngầm về chậm không đè dữ liệu tải sau một thao tác
    const requestIdRef = useRef(0);
    // ── Fetch ──────────────────────────────────────────────────────────
    // silent: tải lại ngầm khi quay lại tab — giữ bảng đang xem, lỗi chỉ ghi log
    const fetchSuppliers = useCallback(async ({ silent = false } = {}) => {
        const requestId = ++requestIdRef.current;
        if (!silent) {
            setLoading(true);
            setLoadError(null);
        }
        try {
            const data = await getAllSupplier();
            if (requestId !== requestIdRef.current) return;
            setSuppliers(Array.isArray(data) ? data : []);
            setLoadError(null);
        } catch (error) {
            if (requestId !== requestIdRef.current) return;
            if (silent) {
                console.error(error);
                return;
            }
            // Giữ lỗi gốc để ô lỗi phân biệt 403 (không có quyền: ổ khóa, không "Thử lại")
            setLoadError({ moTa: getApiErrorMessage(error, t("Không thể tải danh sách nhà cung cấp")), goc: error });
        } finally {
            if (requestId === requestIdRef.current) setLoading(false);
        }
    }, []);

    // Hoãn qua microtask để tránh setState đồng bộ trong effect
    // (react-hooks/set-state-in-effect); request vẫn chạy ngay khi mount.
    useEffect(() => { queueMicrotask(() => fetchSuppliers()); }, [fetchSuppliers]);

    // Quay lại tab thì tải lại ngầm (không tải khi đang mở hộp thêm / sửa / xóa)
    useTaiLaiKhiQuayLai(() => fetchSuppliers({ silent: true }), { bat: !loading });

    // /supplier/new đã mở sẵn popup: xóa state để F5 / quay lại không tự mở lại.
    useEffect(() => {
        if (!location.state?.openCreateSupplier) return;
        navigate({ pathname: location.pathname, search: location.search }, { replace: true, state: null });
    }, [location, navigate]);

    // Bỏ tô nền dòng vừa thêm sau vài giây.
    useEffect(() => {
        if (highlightId == null) return undefined;
        const timer = setTimeout(() => setHighlightId(null), NEW_ROW_HIGHLIGHT_MS);
        return () => clearTimeout(timer);
    }, [highlightId]);

    // Đổi tab: ghi lên URL (F5 / quay lại vẫn đúng tab) và về trang đầu
    const changeTab = (value) => {
        setSearchParams((prev) => {
            const next = new URLSearchParams(prev);
            if (value === "tat-ca") next.delete("trangThai");
            else next.set("trangThai", value);
            return next;
        }, { replace: true });
        setPageNumber(0);
    };

    const changeSearch = (value) => {
        setSearch(value);
        setPageNumber(0);
    };

    // ── Client-side filter ─────────────────────────────────────────────
    const searched = useMemo(
        () => suppliers.filter((item) => matchSearch(item, search)),
        [suppliers, search]
    );
    const filtered = useMemo(
        () => searched.filter((item) => matchTab(item, filterStatus)),
        [searched, filterStatus]
    );

    // Số trên tab = số dòng sẽ thấy khi bấm tab, theo từ khóa đang tìm (R1); đang tải thì không hiện (R9)
    const statusTabs = useMemo(
        () => STATUS_TABS.map((tab) => ({
            ...tab,
            count: loading || loadError ? null : searched.filter((item) => matchTab(item, tab.value)).length,
        })),
        [searched, loading, loadError]
    );

    // ── Pagination ─────────────────────────────────────────────────────
    const totalElements = filtered.length;
    const totalPages    = Math.max(1, Math.ceil(totalElements / pageSize));
    const safePage      = Math.min(pageNumber, totalPages - 1);
    const pageItems     = filtered.slice(safePage * pageSize, (safePage + 1) * pageSize);

    const handlePageChange = (p) => {
        if (p >= 0 && p < totalPages) setPageNumber(p);
    };

    // "Xóa lọc" chỉ xóa từ khóa, giữ tab đang chọn
    const handleClearSearch = () => changeSearch("");

    // ── Kết quả từ các popup: cập nhật ngay trên bảng, giữ nguyên tab / trang / từ khóa ──
    const handleSaved = (saved, { laSua }) => {
        if (laSua) {
            setSuppliers((prev) => prev.map((item) => (item.id === saved.id ? { ...item, ...saved } : item)));
            toast.success(t("Đã lưu thay đổi của nhà cung cấp \"{{tenNhaCungCap}}\"", { tenNhaCungCap: saved.tenNhaCungCap }));
            return;
        }
        // Danh sách xếp mới nhất lên đầu: thêm vào đầu, về trang 1 và tô nền dòng mới.
        setSuppliers((prev) => [saved, ...prev.filter((item) => item.id !== saved.id)]);
        setHighlightId(saved.id);
        setPageNumber(0);
        toast.success(t("Đã thêm nhà cung cấp \"{{tenNhaCungCap}}\"", { tenNhaCungCap: saved.tenNhaCungCap }), {
            description: filterStatus === "ngung-hoat-dong"
                ? t("Nhà cung cấp mới ở tab Hoạt động.")
                : undefined,
        });
    };

    const handleDeleted = (deleted) => {
        setSuppliers((prev) => prev.filter((item) => item.id !== deleted.id));
        toast.success(t("Đã xóa nhà cung cấp \"{{tenNhaCungCap}}\"", { tenNhaCungCap: deleted.tenNhaCungCap }));
    };

    const handleStatusChanged = (updated) => {
        setSuppliers((prev) => prev.map((item) => (item.id === updated.id ? { ...item, ...updated } : item)));
        toast.success(laHoatDong(updated)
            ? t("Đã cho phép \"{{tenNhaCungCap}}\" hoạt động lại", { tenNhaCungCap: updated.tenNhaCungCap })
            : t("Đã ngừng hoạt động \"{{tenNhaCungCap}}\"", { tenNhaCungCap: updated.tenNhaCungCap }));
    };

    return (
        <>
            <PageContainer fill className="space-y-4">
                <ListPageHeader
                    actions={
                        coTheQuanLy ? (
                            <Button
                                onClick={() => openForm()}
                                className="gap-1.5 bg-bo-primary text-white hover:bg-bo-primary-hover"
                            >
                                <Plus className="size-4" />
                                {t("Thêm nhà cung cấp")}
                            </Button>
                        ) : null
                    }
                />

                {/* ── Table ── */}
                <TableShell
                    fill
                    toolbar={
                        <ListToolbar
                            tabs={
                                <StatusTabs
                                    label={t("Lọc nhà cung cấp theo trạng thái")}
                                    tabs={statusTabs}
                                    value={filterStatus}
                                    onChange={changeTab}
                                />
                            }
                            // Chỉ có ô tìm: dấu × trong ô đã xóa từ khóa, không thêm nút "Xóa lọc" trùng việc
                        >
                            <SearchInput
                                label={t("Tìm nhà cung cấp")}
                                placeholder={t("Mã, tên, MST, SĐT")}
                                value={search}
                                onChange={(e) => changeSearch(e.target.value)}
                                onClear={handleClearSearch}
                                className="sm:w-[300px]"
                            />
                        </ListToolbar>
                    }
                    footer={
                        !loading && !loadError && pageItems.length > 0 ? (
                            <TablePagination
                                page={safePage}
                                size={pageSize}
                                total={totalElements}
                                onPageChange={handlePageChange}
                                onSizeChange={(size) => { setPageSize(size); setPageNumber(0); }}
                            />
                        ) : null
                    }
                >
                    {loading ? (
                        <LoadingState rows={5} label={t("Đang tải danh sách nhà cung cấp")} />
                    ) : loadError ? (
                        <ErrorState
                            title={t("Không thể tải danh sách nhà cung cấp")}
                            description={loadError.moTa}
                            error={loadError.goc}
                            onRetry={() => fetchSuppliers()}
                        />
                    ) : pageItems.length === 0 ? (
                        search.trim() ? (
                            <EmptyState
                                icon={SearchX}
                                title={t("Không tìm thấy nhà cung cấp phù hợp")}
                                description={t("Thử đổi từ khóa tìm kiếm.")}
                                action={
                                    <Button
                                        variant="outline"
                                        onClick={handleClearSearch}
                                        className="border-bo-border bg-bo-surface text-bo-foreground hover:bg-bo-surface-subtle"
                                    >
                                        {t("Xóa lọc")}
                                    </Button>
                                }
                            />
                        ) : filterStatus !== "tat-ca" ? (
                            <EmptyState
                                icon={Users}
                                title={EMPTY_TAB_TITLE[filterStatus]}
                                description={t("Chọn tab Tất cả để xem mọi nhà cung cấp.")}
                                action={
                                    <Button
                                        variant="outline"
                                        onClick={() => changeTab("tat-ca")}
                                        className="border-bo-border bg-bo-surface text-bo-foreground hover:bg-bo-surface-subtle"
                                    >
                                        {t("Xem tất cả")}
                                    </Button>
                                }
                            />
                        ) : (
                            <EmptyState
                                icon={Users}
                                title={t("Chưa có nhà cung cấp")}
                                description={t("Thêm nhà cung cấp để gửi yêu cầu báo giá và lập đơn mua hàng.")}
                                action={
                                    coTheQuanLy ? (
                                        <Button
                                            onClick={() => openForm()}
                                            className="gap-1.5 bg-bo-primary text-white hover:bg-bo-primary-hover"
                                        >
                                            <Plus className="size-4" />
                                            {t("Thêm nhà cung cấp")}
                                        </Button>
                                    ) : null
                                }
                            />
                        )
                    ) : (
                        <>
                        {/* Điện thoại: mỗi nhà cung cấp một thẻ — tên + trạng thái, mã NCC · người liên hệ, email; chạm thẻ mở chi tiết.
                            Chân thẻ: số điện thoại bấm gọi được, Sửa / Xóa (người có quyền quản lý nhà cung cấp) */}
                        <ul className="divide-y divide-bo-border md:hidden">
                            {pageItems.map((item) => {
                                const coChan = Boolean(item.soDienThoai) || coTheQuanLy;
                                return (
                                    <li key={item.id} className={item.id === highlightId ? "bg-bo-primary-soft" : undefined}>
                                        <Link
                                            to={`/supplier/${item.id}`}
                                            className={`grid grid-cols-1 gap-1 px-4 active:bg-bo-surface-subtle ${coChan ? "pb-1 pt-3" : "py-3"}`}
                                        >
                                            {/* Tên dài xuống dòng (không cắt), thẻ trạng thái luôn ở góc phải */}
                                            <span className="flex items-start justify-between gap-3">
                                                <span className="min-w-0 text-[15px] font-semibold leading-snug text-bo-foreground">{item.tenNhaCungCap}</span>
                                                <StatusBadge /* i18n-giu-nguyen: StatusBadge tự dịch */ doiTuong="nguoi" label={laHoatDong(item) ? "Hoạt động" : "Ngừng hoạt động"} className="mt-0.5" />
                                            </span>
                                            <span className="flex min-w-0 items-center gap-2 text-sm text-slate-600">
                                                <span className="shrink-0 font-mono text-xs font-semibold text-bo-foreground">{item.maNhaCungCap || "—"}</span>
                                                {item.nguoiLienHe ? <span className="min-w-0 truncate">· {item.nguoiLienHe}</span> : null}
                                            </span>
                                            {item.email ? (
                                                <span className="min-w-0 truncate text-[13px] text-bo-muted">{item.email}</span>
                                            ) : null}
                                        </Link>
                                        {coChan ? (
                                            <div className="flex min-h-9 items-center justify-between gap-2 px-4 pb-2">
                                                {item.soDienThoai ? (
                                                    <a
                                                        href={`tel:${item.soDienThoai.replace(/\s/g, "")}`}
                                                        aria-label={t("Gọi {{tenNhaCungCap}}: {{soDienThoai}}", { tenNhaCungCap: item.tenNhaCungCap, soDienThoai: item.soDienThoai })}
                                                        className="inline-flex h-9 min-w-0 items-center gap-1.5 text-sm font-medium text-bo-primary"
                                                    >
                                                        <Phone className="size-4 shrink-0" aria-hidden="true" />
                                                        <span className="truncate tabular-nums">{item.soDienThoai}</span>
                                                    </a>
                                                ) : <span />}
                                                {coTheQuanLy ? (
                                                    <span className="flex shrink-0 gap-2">
                                                        <Button
                                                            type="button"
                                                            variant="outline"
                                                            onClick={() => openForm(item)}
                                                            className="h-9 gap-1.5 border-bo-input-border bg-bo-surface px-3 text-sm font-medium text-bo-foreground"
                                                        >
                                                            <SquarePen className="size-4" aria-hidden="true" />
                                                            {t("Sửa")}
                                                        </Button>
                                                        <Button
                                                            type="button"
                                                            variant="outline"
                                                            onClick={() => setDeleteDialog({ open: true, supplier: item })}
                                                            className="h-9 gap-1.5 border-bo-input-border bg-bo-surface px-3 text-sm font-medium text-bo-danger"
                                                        >
                                                            <Trash2 className="size-4" aria-hidden="true" />
                                                            {t("Xóa")}
                                                        </Button>
                                                    </span>
                                                ) : null}
                                            </div>
                                        ) : null}
                                    </li>
                                );
                            })}
                        </ul>
                        {/* Bảng: khung giãn hết màn, thân bảng tự cuộn, tiêu đề cột đứng yên.
                            Máy tính bảng dọc (cảm ứng): bỏ cột STT, Mã NCC, SĐT, Email (thành dòng phụ) để không vuốt ngang;
                            Sửa và ⋯ như máy tính (vùng chạm 44px theo luật cam-ung chung), xem chi tiết = chạm dòng
                            (không có quyền quản lý thì không có cột Thao tác) */}
                        <table className="w-full min-w-[960px] text-sm max-md:hidden cam-ung:max-lg:min-w-0">
                            <thead className="sticky top-0 z-10">
                                <tr className="border-b border-bo-border bg-bo-surface-subtle">
                                    {/* Không có quyền quản lý thì chỉ còn xem (bấm dòng), nên không có cột Thao tác */}
                                    {[t("STT"), t("Mã NCC"), t("Tên nhà cung cấp"), t("Người liên hệ"), t("SĐT"), "Email", t("Trạng thái"), ...(coTheQuanLy ? [t("Thao tác")] : [])].map((h, i) => (
                                        <th
                                            key={h}
                                            className={`h-10 whitespace-nowrap px-3 text-[11px] font-semibold uppercase tracking-wide text-bo-muted ${i === 7 ? "w-28 text-center" : "text-left"}${COT_AN_TREN_TABLET.has(i) ? " cam-ung:max-lg:hidden" : ""}`}
                                        >
                                            {h}
                                        </th>
                                    ))}
                                </tr>
                            </thead>
                            <tbody className="divide-y divide-bo-border">
                                {pageItems.map((item, index) => (
                                    <tr
                                        key={item.id}
                                        onClick={() => navigate(`/supplier/${item.id}`)}
                                        className={`cursor-pointer transition-colors hover:bg-bo-surface-subtle ${item.id === highlightId ? "bg-bo-primary-soft" : ""}`}
                                    >
                                        {/* STT */}
                                        <td className="px-3 py-3 text-xs text-bo-muted cam-ung:max-lg:hidden">
                                            {safePage * pageSize + index + 1}
                                        </td>

                                        {/* Mã NCC */}
                                        <td className="px-3 py-3 cam-ung:max-lg:hidden">
                                            <span className="font-mono text-xs font-semibold text-bo-foreground">
                                                {item.maNhaCungCap || "—"}
                                            </span>
                                        </td>

                                        {/* Tên (máy tính bảng dọc: mã NCC thành dòng phụ) */}
                                        <td className="max-w-[220px] px-3 py-3">
                                            <span className="font-semibold leading-snug text-bo-foreground">
                                                {item.tenNhaCungCap}
                                            </span>
                                            <span className="mt-0.5 hidden font-mono text-xs text-bo-muted cam-ung:max-lg:block">
                                                {item.maNhaCungCap || "—"}
                                            </span>
                                        </td>

                                        {/* Người liên hệ (máy tính bảng dọc: SĐT + email thành dòng phụ) */}
                                        <td className="px-3 py-3">
                                            <div className="flex items-center gap-1.5 text-slate-600">
                                                <User2 className="size-3.5 shrink-0 text-slate-400" />
                                                <span>{item.nguoiLienHe || "—"}</span>
                                            </div>
                                            {item.soDienThoai ? (
                                                <div className="mt-1 hidden items-center gap-1.5 text-xs text-slate-600 cam-ung:max-lg:flex">
                                                    <Phone className="size-3.5 shrink-0 text-slate-400" />
                                                    <span className="tabular-nums">{item.soDienThoai}</span>
                                                </div>
                                            ) : null}
                                            {item.email ? (
                                                <div className="mt-1 hidden min-w-0 max-w-[240px] items-center gap-1.5 text-xs text-slate-600 cam-ung:max-lg:flex">
                                                    <Mail className="size-3.5 shrink-0 text-slate-400" />
                                                    <span className="truncate">{item.email}</span>
                                                </div>
                                            ) : null}
                                        </td>

                                        {/* SĐT */}
                                        <td className="px-3 py-3 cam-ung:max-lg:hidden">
                                            <div className="flex items-center gap-1.5 text-slate-600">
                                                <Phone className="size-3.5 shrink-0 text-slate-400" />
                                                <span>{item.soDienThoai || "—"}</span>
                                            </div>
                                        </td>

                                        {/* Email */}
                                        <td className="px-3 py-3 cam-ung:max-lg:hidden">
                                            <div className="flex items-center gap-1.5 text-xs text-slate-600">
                                                <Mail className="size-3.5 shrink-0 text-slate-400" />
                                                <span>{item.email || "—"}</span>
                                            </div>
                                        </td>

                                        {/* Trạng thái */}
                                        <td className="whitespace-nowrap px-3 py-3">
                                            <StatusBadge /* i18n-giu-nguyen: StatusBadge tự dịch */ doiTuong="nguoi" label={laHoatDong(item) ? "Hoạt động" : "Ngừng hoạt động"} />
                                        </td>

                                        {/* Thao tác: Sửa + ⋯ (Xem chi tiết, Ngừng / Cho phép hoạt động, Xóa) */}
                                        {coTheQuanLy ? (
                                            <td className="px-3 py-3">
                                                <RowActions>
                                                    <RowActionButton
                                                        icon={SquarePen}
                                                        label={t("Chỉnh sửa")}
                                                        onClick={() => openForm(item)}
                                                    />
                                                    <RowActionMenu
                                                        label={t("Thao tác khác với {{ten}}", { ten: item.tenNhaCungCap })}
                                                        items={[
                                                            {
                                                                icon: Eye,
                                                                label: t("Xem chi tiết"),
                                                                onSelect: () => navigate(`/supplier/${item.id}`),
                                                            },
                                                            "separator",
                                                            laHoatDong(item)
                                                                ? {
                                                                      icon: CirclePause,
                                                                      label: t("Ngừng hoạt động", { context: "nut" }),
                                                                      description: t("Không được chọn khi gửi yêu cầu báo giá mới"),
                                                                      onSelect: () => setStatusDialog({ open: true, supplier: item }),
                                                                  }
                                                                : {
                                                                      icon: RotateCcw,
                                                                      label: t("Cho phép hoạt động"),
                                                                      description: t("Được chọn lại khi gửi yêu cầu báo giá"),
                                                                      onSelect: () => setStatusDialog({ open: true, supplier: item }),
                                                                  },
                                                            {
                                                                icon: Trash2,
                                                                label: t("Xóa nhà cung cấp"),
                                                                description: t("Chỉ xóa được khi chưa có giao dịch"),
                                                                tone: "danger",
                                                                onSelect: () => setDeleteDialog({ open: true, supplier: item }),
                                                            },
                                                        ]}
                                                    />
                                                </RowActions>
                                            </td>
                                        ) : null}
                                    </tr>
                                ))}
                            </tbody>
                        </table>
                        </>
                    )}
                </TableShell>
            </PageContainer>

            <SupplierFormDialog
                open={formDialog.open}
                supplier={formDialog.supplier}
                onOpenChange={(open) => setFormDialog((prev) => ({ ...prev, open }))}
                onSaved={handleSaved}
            />

            <SupplierDeleteDialog
                supplier={deleteDialog.supplier}
                open={deleteDialog.open}
                onOpenChange={(open) => setDeleteDialog((prev) => ({ ...prev, open }))}
                onDeleted={handleDeleted}
                onStatusChanged={handleStatusChanged}
            />

            <SupplierStatusDialog
                supplier={statusDialog.supplier}
                open={statusDialog.open}
                onOpenChange={(open) => setStatusDialog((prev) => ({ ...prev, open }))}
                onChanged={handleStatusChanged}
            />
        </>
    );
}
