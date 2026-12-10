import { getApiErrorMessage } from "@/utils/apiError";
import { useCallback, useEffect, useRef, useState } from 'react';
import { CirclePause, Eye, Package, SquarePen, Plus, RotateCcw, SearchX } from 'lucide-react';

import PageContainer from '@/components/backoffice/PageContainer';
import EmptyState from '@/components/shared/EmptyState';
import ErrorState from '@/components/shared/ErrorState';
import ListPageHeader from '@/components/shared/ListPageHeader';
import ListToolbar from '@/components/shared/ListToolbar';
import LoadingState from '@/components/shared/LoadingState';
import SearchInput from '@/components/shared/SearchInput';
import StatusBadge from '@/components/shared/StatusBadge';
import StatusTabs from '@/components/shared/StatusTabs';
import TableShell from '@/components/shared/TableShell';
import TablePagination from '@/components/shared/TablePagination';
import { RowActionButton, RowActionMenu, RowActions } from '@/components/shared/RowActions';
import { Button } from '@/components/ui/button';
import { SO_DONG_MAC_DINH } from '@/constants/phanTrang';
import { formatNumber } from '@/utils/formatters';
import { toast } from '@/lib/thongBaoNhanh';
import { khoService } from '@/services/khoService';
import { trangCuoiNeuVuot } from '@/lib/tinhTaiLai';
import useDemTheoTrangThai from '@/hooks/useDemTheoTrangThai';
import useTabTrenUrl from '@/hooks/useTabTrenUrl';
import useTaiLaiKhiQuayLai from '@/hooks/useTaiLaiKhiQuayLai';
import { hasAnyRole, ROLES } from '@/utils/roles';
import {
    WarehouseDialog
} from '.';
import ChiTietKhoDialog from './ChiTietKhoDialog';
import NganKeoLichSu from '@/components/nhat-ky/NganKeoLichSu';
import { layLichSuDanhMuc } from '@/services/nhatKyService';
import HopTrangThaiKho from './HopTrangThaiKho';
import { laKhoAo, nhanLoaiKho } from './loaiKho';
import { laKhoHoatDong } from '@/utils/kho';
import { t } from "@/i18n";

/* ── Tab trạng thái (bố cục A+G) — giữ trên URL ?trangThai= ── */
const STATUS_TABS = [
    { value: 'tat-ca', label: t("Tất cả") },
    { value: 'hoat-dong', label: t("Hoạt động") },
    { value: 'ngung-hoat-dong', label: t("Ngừng hoạt động") },
];
const STATUS_TAB_VALUES = STATUS_TABS.map((tab) => tab.value);
const TAB_MAC_DINH = 'tat-ca';
const EMPTY_TAB_TITLE = {
    'hoat-dong': t("Không có kho nào đang hoạt động"),
    'ngung-hoat-dong': t("Không có kho nào ngừng hoạt động"),
};

/* ── Filter payload builder ── */
function buildPayload(filters) {
    const list = [];
    if (filters.searchTerm?.trim()) {
        ["tenKho", "maKho", "diaChi"].forEach(f =>
            list.push({ fieldName: f, operation: "ILIKE", value: filters.searchTerm.trim(), logicType: "OR" })
        );
    }
    // Khớp badge trong bảng: trangThai = 1 là "Hoạt động", còn lại là "Ngừng hoạt động"
    if (filters.trangThai === 'hoat-dong')
        list.push({ fieldName: "trangThai", operation: "EQUALS", value: 1, logicType: "AND" });
    else if (filters.trangThai === 'ngung-hoat-dong')
        list.push({ fieldName: "trangThai", operation: "NOT_IN", value: [1], logicType: "AND" });

    return {
        filters: list,
        sorts: [{ fieldName: "ngayTao", direction: "DESC" }],
        page: filters.pageNumber,
        size: filters.pageSize,
    };
}

/* ════════════════════════════════════════════════════════════════
   COMPONENT
════════════════════════════════════════════════════════════════ */
export default function WarehouseManagement() {
    const [warehouses, setWarehouses] = useState([]);
    // Quản lý kho chọn được của kho đang sửa: { khoId, ds (null = đang tải), loi }
    const [ungVien, setUngVien] = useState({ khoId: null, ds: null, loi: false });
    const ungVienReqRef = useRef(0);
    const [isLoading, setIsLoading] = useState(false);
    const [loadError, setLoadError] = useState(false);
    const requestIdRef = useRef(0);

    const [searchInput, setSearchInput] = useState('');
    const [searchTerm, setSearchTerm] = useState('');
    const [tab, setTab] = useTabTrenUrl(STATUS_TAB_VALUES, TAB_MAC_DINH);
    const [pagination, setPagination] = useState({
        pageNumber: 0, pageSize: SO_DONG_MAC_DINH, totalElements: 0, totalPages: 0,
    });

    const [showDialog, setShowDialog] = useState(false);
    const [dialogMode, setDialogMode] = useState('create');
    const [selectedWarehouse, setSelectedWarehouse] = useState(null);
    // Popup Chi tiết kho (PA2) và hộp Ngừng / Cho phép hoạt động (thay cho nút "Xóa kho" cũ)
    const [chiTiet, setChiTiet] = useState({ open: false, kho: null });
    const [doiTrangThai, setDoiTrangThai] = useState({ open: false, kho: null });
    const [lichSuKho, setLichSuKho] = useState({ open: false, kho: null });
    // Thêm / sửa / đổi trạng thái kho là quyền của quản trị viên (API create, update, trang-thai)
    const laQuanTriVien = hasAnyRole([ROLES.QUAN_TRI_VIEN]);

    const [formData, setFormData] = useState({
        maKho: '', tenKho: '', diaChi: '', quanLyId: '', trangThai: 1, loaiKho: 'cua_hang',
    });
    const [errors, setErrors] = useState({});

    // Từ khóa áp dụng sau khi ngừng gõ; đổi từ khóa thì về trang đầu
    useEffect(() => {
        const timeoutId = setTimeout(() => {
            setSearchTerm(searchInput);
            setPagination(prev => (prev.pageNumber === 0 ? prev : { ...prev, pageNumber: 0 }));
        }, 250);

        return () => clearTimeout(timeoutId);
    }, [searchInput]);

    /* ── Fetch warehouses ── */
    // silent: tải lại ngầm khi quay lại tab — giữ bảng đang xem, lỗi chỉ ghi log
    const fetchWarehouses = useCallback(async (
        page = pagination.pageNumber,
        size = pagination.pageSize,
        { silent = false } = {},
    ) => {
        // Đổi tab / từ khóa liên tiếp có thể chạy 2 yêu cầu cùng lúc: chỉ nhận kết quả của yêu cầu mới nhất
        const requestId = ++requestIdRef.current;
        try {
            if (!silent) setIsLoading(true);
            const res = await khoService.filter(
                buildPayload({ searchTerm, trangThai: tab, pageNumber: page, pageSize: size })
            );
            if (requestId !== requestIdRef.current) return;
            const d = res?.data?.data ?? res?.data;
            if (d) {
                const content = d.content || [];
                const totalElements = d.totalElements || 0;
                // Trang đang xem vượt quá số trang (vd. vừa xóa kho cuối của trang cuối) → lùi về trang cuối có dữ liệu
                const trangCuoi = trangCuoiNeuVuot({ trang: page, kichThuoc: size, soDong: content.length, tong: totalElements });
                if (trangCuoi != null) {
                    setPagination(prev => ({ ...prev, pageNumber: trangCuoi }));
                    return;
                }
                setWarehouses(content);
                setPagination(prev => ({
                    ...prev,
                    pageNumber: d.number || 0,
                    pageSize: Math.max(d.size, 1),
                    totalElements,
                    totalPages: d.totalPages || 0,
                }));
            } else {
                setWarehouses([]);
            }
            setLoadError(false);
        } catch (err) {
            if (requestId !== requestIdRef.current) return;
            console.error("Lỗi khi tải danh sách kho:", err);
            if (silent) return;
            if (err?.response?.status !== 403) toast.error(t("Không thể tải danh sách kho"));
            // Không giữ dòng + tổng số của lần tải trước (R9). Giữ lỗi để ô lỗi phân biệt 403 (không có quyền: không
            // "Thử lại", không thông báo nhanh)
            setWarehouses([]);
            setPagination(prev => ({ ...prev, totalElements: 0, totalPages: 0 }));
            setLoadError(err);
        } finally {
            if (requestId === requestIdRef.current) setIsLoading(false);
        }
    }, [searchTerm, tab, pagination.pageNumber, pagination.pageSize]);

    /* ── Người quản lý chọn được: quản lý kho đang làm việc tại chính kho đang sửa ──
     * Kết quả gắn với id kho: mở kho khác trong lúc kho trước còn đang tải thì bỏ kết quả cũ (lần gọi sau thắng). */
    const fetchManagers = useCallback(async (khoId) => {
        const lan = ++ungVienReqRef.current;
        setUngVien({ khoId, ds: null, loi: false });
        try {
            const res = await khoService.getUngVienQuanLy(khoId);
            if (lan !== ungVienReqRef.current) return;
            if (res.data?.status !== 200) throw new Error(res.data?.message);
            const ds = (res.data.data || []).map(u => ({ id: u.id, name: u.hoTen || u.tenDangNhap }));
            setUngVien({ khoId, ds, loi: false });
            // Kho chưa có người đứng tên mà chỉ có một quản lý kho: người đó đứng tên khi lưu (form ghi rõ)
            if (ds.length === 1) {
                setFormData(prev => (!prev.quanLyId && !prev.quanLyIdBanDau ? { ...prev, quanLyId: String(ds[0].id) } : prev));
            }
        } catch (err) {
            if (lan !== ungVienReqRef.current) return;
            console.error("Lỗi khi tải danh sách quản lý:", err);
            setUngVien({ khoId, ds: [], loi: true });
        }
    }, []);

    // Hoãn qua microtask để tránh setState đồng bộ trong effect
    // (react-hooks/set-state-in-effect); vẫn fetch lại ngay mỗi khi bộ lọc/trang đổi.
    useEffect(() => {
        queueMicrotask(() => fetchWarehouses());
    }, [fetchWarehouses]);

    // Kho mới chưa ai làm việc, kho ảo không có người quản lý: không cần danh sách
    const khoCanDanhSachQuanLy = showDialog && dialogMode === 'edit' && selectedWarehouse && !laKhoAo(selectedWarehouse)
        ? selectedWarehouse.id : null;
    useEffect(() => {
        if (khoCanDanhSachQuanLy) queueMicrotask(() => fetchManagers(khoCanDanhSachQuanLy));
    }, [khoCanDanhSachQuanLy, fetchManagers]);
    const ungVienCuaKho = khoCanDanhSachQuanLy != null && ungVien.khoId === khoCanDanhSachQuanLy ? ungVien : null;
    const managers = ungVienCuaKho?.ds ?? [];
    // Chưa có kết quả cho đúng kho đang mở (kể cả lần vẽ đầu trước khi effect chạy) là đang tải
    const isLoadingManagers = khoCanDanhSachQuanLy != null && !ungVienCuaKho?.ds;
    const loiManagers = Boolean(ungVienCuaKho?.loi);

    /* ── Số trên tab: cùng từ khóa đang tìm, chỉ thay trạng thái (R1) ── */
    const { counts: tabCounts, reload: reloadCounts } = useDemTheoTrangThai(
        STATUS_TAB_VALUES,
        async (trangThai) => {
            const res = await khoService.filter(
                buildPayload({ searchTerm, trangThai, pageNumber: 0, pageSize: 1 })
            );
            const d = res?.data?.data ?? res?.data;
            return d?.totalElements ?? 0;
        },
        searchTerm
    );

    /* ── Pagination ── */
    const handlePageChange = p => { if (p >= 0 && p < pagination.totalPages) setPagination(prev => ({ ...prev, pageNumber: p })); };
    const handlePageSizeChange = sz => setPagination(prev => ({ ...prev, pageSize: sz, pageNumber: 0 }));

    // Đổi tab: ghi lên URL và về trang đầu
    const changeTab = (value) => {
        setTab(value);
        setPagination(prev => (prev.pageNumber === 0 ? prev : { ...prev, pageNumber: 0 }));
    };

    const hasActiveFilters = Boolean(searchInput.trim());

    // "Xóa lọc": bỏ từ khóa, giữ tab đang chọn
    const clearFilters = () => {
        setSearchInput('');
        setSearchTerm('');
        setPagination(prev => (prev.pageNumber === 0 ? prev : { ...prev, pageNumber: 0 }));
    };

    const handleRetry = () => {
        fetchWarehouses();
        reloadCounts();
    };

    // Quay lại tab thì tải lại ngầm danh sách + số trên tab (không tải khi đang mở popup)
    useTaiLaiKhiQuayLai(() => {
        reloadCounts();
        fetchWarehouses(pagination.pageNumber, pagination.pageSize, { silent: true });
    }, { bat: !isLoading });

    /* ── Validation ── */
    const validateForm = () => {
        const e = {};
        if (!formData.maKho) e.maKho = t("Vui lòng nhập mã kho");
        if (!formData.tenKho) e.tenKho = t("Vui lòng nhập tên kho");
        else if (formData.tenKho.length < 5) e.tenKho = t("Tên kho phải có ít nhất 5 ký tự");
        if (!formData.diaChi) e.diaChi = t("Vui lòng nhập địa chỉ");
        if (formData.loaiKho === 'kho_tong' && Number(formData.trangThai) === 1) {
            const khoTongKhac = warehouses.find(w => w.loaiKho === 'kho_tong' && w.trangThai === 1 && !laKhoAo(w) && w.id !== selectedWarehouse?.id);
            if (khoTongKhac) e.loaiKho = t("Đã có Kho tổng đang hoạt động: {{tenKho}}. Hãy đổi kho đó thành Kho bán hàng trước.", { tenKho: khoTongKhac.tenKho });
        }
        setErrors(e);
        return Object.keys(e).length === 0;
    };

    /* ── Dialog ── */
    const moChiTiet = (wh) => setChiTiet({ open: true, kho: wh });

    const handleOpenDialog = (mode, wh = null) => {
        setDialogMode(mode);
        setSelectedWarehouse(wh);
        if (mode === 'create')
            setFormData({ maKho: '', tenKho: '', diaChi: '', quanLyId: '', trangThai: 1, loaiKho: 'cua_hang' });
        else if (mode === 'edit' && wh) {
            // quanLyIdBanDau: người quản lý lúc mở form, để máy chủ chỉ đổi khi ô này thật sự đổi
            // quanLyTenBanDau: nhãn khi người đó không còn trong danh sách chọn được (danh sách kho đã cũ)
            const quanLyId = wh.quanLy?.id?.toString() || '';
            setFormData({ maKho: wh.maKho, tenKho: wh.tenKho, diaChi: wh.diaChi, quanLyId, quanLyIdBanDau: quanLyId, quanLyTenBanDau: wh.quanLy?.hoTen || wh.quanLy?.tenDangNhap || '', trangThai: wh.trangThai ?? 1, loaiKho: wh.loaiKho || 'cua_hang' });
        }
        setErrors({});
        setShowDialog(true);
    };

    const handleCloseDialog = () => { setShowDialog(false); setSelectedWarehouse(null); setErrors({}); };

    const handleSubmit = async () => {
        if (!validateForm()) return;
        try {
            const data = { maKho: formData.maKho, tenKho: formData.tenKho, diaChi: formData.diaChi, trangThai: Number(formData.trangThai), loaiKho: formData.loaiKho };
            const soHoacNull = (v) => (v ? Number(v) : null);
            let res;
            // Kho mới không gửi người quản lý: chưa ai làm việc tại kho
            if (dialogMode === 'create') res = await khoService.create(data);
            else if (dialogMode === 'edit') res = await khoService.update({
                id: selectedWarehouse.id, ...data,
                quanLyId: soHoacNull(formData.quanLyId), quanLyIdBanDau: soHoacNull(formData.quanLyIdBanDau),
            });
            if (res?.data?.status >= 400) { toast.error(res.data.message || t("Có lỗi xảy ra")); return; }
            toast.success(dialogMode === 'create' ? t("Thêm kho mới thành công.") : t("Cập nhật thông tin kho thành công."));
            setShowDialog(false); setErrors({}); fetchWarehouses(); reloadCounts();
        } catch (err) {
            console.error('Chi tiết lỗi:', err);
            console.error('Error response:', err.response);
            console.error('Error response data:', err.response?.data);
            toast.error(getApiErrorMessage(err, t("Có lỗi xảy ra khi xử lý kho")));
            // 409: người khác vừa đổi người quản lý; đóng form và tải lại danh sách để mở lại với dữ liệu mới
            if (err.response?.status === 409) {
                handleCloseDialog();
                fetchWarehouses();
            }
        }
    };

    // Sau khi đổi trạng thái: cập nhật ngay dòng và popup đang mở, rồi tải lại danh sách + số trên tab
    const handleTrangThaiDaDoi = (khoMoi) => {
        const hoatDong = Number(khoMoi?.trangThai) === 1;
        toast.success(hoatDong ? t("Đã cho phép {{tenKho}} hoạt động lại.", { tenKho: khoMoi.tenKho }) : t("Đã ngừng hoạt động {{tenKho}}.", { tenKho: khoMoi.tenKho }));
        setWarehouses(prev => prev.map(w => (w.id === khoMoi.id ? { ...w, ...khoMoi } : w)));
        setChiTiet(prev => (prev.kho?.id === khoMoi.id ? { ...prev, kho: { ...prev.kho, ...khoMoi } } : prev));
        fetchWarehouses();
        reloadCounts();
    };

    // Số chỉ hiện khi đã đếm xong và danh sách không lỗi (R9); số 0 tự ẩn trong StatusTabs
    const statusTabs = STATUS_TABS.map((tg) => ({
        ...tg,
        count: loadError ? null : tabCounts[tg.value],
    }));

    /* ══════════════
       RENDER
    ══════════════ */
    return (
        <PageContainer fill className="space-y-4">
            <ListPageHeader
                actions={
                    laQuanTriVien ? (
                        <Button
                            onClick={() => handleOpenDialog('create')}
                            className="gap-2 bg-bo-primary text-white hover:bg-bo-primary-hover"
                        >
                            <Plus className="size-4" />
                            {t("Thêm kho")}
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
                                label={t("Lọc kho theo trạng thái")}
                                tabs={statusTabs}
                                value={tab}
                                onChange={changeTab}
                            />
                        }
                        hasFilter={hasActiveFilters}
                        onClear={clearFilters}
                    >
                        <SearchInput
                            label={t("Tìm kho")}
                            placeholder={t("Tên kho, mã kho, địa chỉ")}
                            value={searchInput}
                            onChange={(e) => setSearchInput(e.target.value)}
                            onClear={() => setSearchInput('')}
                            className="sm:w-[320px]"
                        />
                    </ListToolbar>
                }
                footer={
                    !isLoading && !loadError && warehouses.length > 0 ? (
                        <TablePagination
                            page={pagination.pageNumber}
                            size={pagination.pageSize}
                            total={pagination.totalElements}
                            onPageChange={handlePageChange}
                            onSizeChange={handlePageSizeChange}
                        />
                    ) : null
                }
            >
                {isLoading ? (
                    <LoadingState rows={5} label={t("Đang tải danh sách kho")} />
                ) : loadError ? (
                    <ErrorState
                        description={t("Không thể tải danh sách kho. Vui lòng thử lại.")}
                        error={loadError}
                        onRetry={handleRetry}
                    />
                ) : warehouses.length === 0 ? (
                    hasActiveFilters ? (
                        <EmptyState
                            icon={SearchX}
                            title={t("Không tìm thấy kho phù hợp")}
                            description={t("Thử đổi từ khóa tìm kiếm.")}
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
                            title={EMPTY_TAB_TITLE[tab]}
                            description={t("Chọn tab Tất cả để xem mọi kho.")}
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
                            title={t("Chưa có kho")}
                            description={t("Thêm kho để quản lý tồn kho và người phụ trách từng kho.")}
                            action={
                                laQuanTriVien ? (
                                    <Button
                                        onClick={() => handleOpenDialog('create')}
                                        className="gap-2 bg-bo-primary text-white hover:bg-bo-primary-hover"
                                    >
                                        <Plus className="size-4" />
                                        {t("Thêm kho")}
                                    </Button>
                                ) : null
                            }
                        />
                    )
                ) : (
                    <>
                    {/* Điện thoại: mỗi kho một thẻ, chạm thẻ mở popup Chi tiết kho (trong đó có Chỉnh sửa, Ngừng hoạt động):
                        tên kho + trạng thái, mã kho · loại kho, địa chỉ, người quản lý + tồn kho */}
                    <ul className="divide-y divide-bo-border md:hidden">
                        {warehouses.map((wh) => (
                            <li key={wh.id}>
                                <button
                                    type="button"
                                    onClick={() => moChiTiet(wh)}
                                    className={`grid w-full gap-0.5 px-4 py-3 text-left active:bg-bo-surface-subtle ${chiTiet.open && chiTiet.kho?.id === wh.id ? 'bg-bo-primary-soft' : ''}`}
                                >
                                    <span className="flex items-center justify-between gap-3">
                                        <span className="min-w-0 truncate text-[15px] font-semibold text-bo-foreground">{wh.tenKho}</span>
                                        {/* i18n-giu-nguyen: nhãn StatusBadge tự dịch */}
                                        <StatusBadge doiTuong="kho" label={wh.trangThai === 1 ? "Hoạt động" : "Ngừng hoạt động"} />
                                    </span>
                                    <span className="flex min-w-0 items-center gap-2 text-[13px]">
                                        <span className="shrink-0 font-mono font-semibold text-bo-primary">{wh.maKho || '—'}</span>
                                        <span className="min-w-0 truncate text-slate-700">· {nhanLoaiKho(wh).label}</span>
                                    </span>
                                    {wh.diaChi ? <span className="truncate text-[13px] text-bo-muted">{wh.diaChi}</span> : null}
                                    <span className="mt-1 flex items-baseline justify-between gap-3 text-[13px] text-bo-muted">
                                        <span className="min-w-0 truncate">
                                            {t("Quản lý:")} <span className="text-bo-foreground">{wh.quanLy?.hoTen || '—'}</span>
                                        </span>
                                        <span className="shrink-0 tabular-nums">
                                            {t("Tồn")}{' '}
                                            <span className="font-semibold text-bo-foreground">
                                                {wh.soLuongTon == null ? '—' : formatNumber(wh.soLuongTon)}
                                            </span>
                                        </span>
                                    </span>
                                </button>
                            </li>
                        ))}
                    </ul>
                    {/* Máy tính bảng dọc (cảm ứng): bỏ cột STT, Loại kho, Người quản lý, Thao tác để bảng vừa khung;
                        loại kho + người quản lý thành dòng phụ dưới tên kho (Xem chi tiết / Chỉnh sửa = chạm dòng) */}
                    <table className="w-full min-w-[1020px] text-sm max-md:hidden cam-ung:max-lg:min-w-0">
                        <thead className="sticky top-0 z-10">
                            <tr className="border-b border-bo-border bg-bo-surface-subtle">
                                <th className="h-10 w-14 px-3 text-center whitespace-nowrap text-[11px] font-semibold uppercase tracking-wide text-bo-muted cam-ung:max-lg:hidden">
                                    {t("STT")}
                                </th>
                                <th className="h-10 px-3 text-left whitespace-nowrap text-[11px] font-semibold uppercase tracking-wide text-bo-muted">
                                    {t("Mã kho")}
                                </th>
                                <th className="h-10 px-3 text-left whitespace-nowrap text-[11px] font-semibold uppercase tracking-wide text-bo-muted">
                                    {t("Tên kho")}
                                </th>
                                <th className="h-10 px-3 text-left whitespace-nowrap text-[11px] font-semibold uppercase tracking-wide text-bo-muted cam-ung:max-lg:hidden">
                                    {t("Loại kho")}
                                </th>
                                <th className="h-10 px-3 text-left whitespace-nowrap text-[11px] font-semibold uppercase tracking-wide text-bo-muted cam-ung:max-lg:hidden">
                                    {t("Người quản lý")}
                                </th>
                                <th className="h-10 px-3 text-left whitespace-nowrap text-[11px] font-semibold uppercase tracking-wide text-bo-muted">
                                    {t("Trạng thái")}
                                </th>
                                <th className="h-10 px-3 text-right tabular-nums whitespace-nowrap text-[11px] font-semibold uppercase tracking-wide text-bo-muted">
                                    {t("Tồn kho")}
                                </th>
                                {/* Chỉ quản trị viên sửa / đổi trạng thái kho; người khác chỉ xem (bấm dòng) nên không có cột */}
                                {laQuanTriVien ? (
                                    <th className="h-10 w-28 px-3 text-center whitespace-nowrap text-[11px] font-semibold uppercase tracking-wide text-bo-muted cam-ung:max-lg:hidden">
                                        {t("Thao tác")}
                                    </th>
                                ) : null}
                            </tr>
                        </thead>
                        <tbody className="divide-y divide-bo-border">
                            {warehouses.map((wh, idx) => (
                                <tr
                                    key={wh.id}
                                    onClick={() => moChiTiet(wh)}
                                    className={`cursor-pointer transition-colors hover:bg-bo-surface-subtle ${chiTiet.open && chiTiet.kho?.id === wh.id ? 'bg-bo-primary-soft' : ''}`}
                                >
                                    <td className="px-3 py-3 text-center text-xs text-bo-muted cam-ung:max-lg:hidden">
                                        {pagination.pageNumber * pagination.pageSize + idx + 1}
                                    </td>
                                    <td className="px-3 py-3 font-mono text-sm font-semibold text-bo-primary">
                                        {wh.maKho || '—'}
                                    </td>
                                    <td className="px-3 py-3">
                                        <p className="font-semibold text-bo-foreground">{wh.tenKho}</p>
                                        {wh.diaChi && (
                                            <p className="mt-0.5 max-w-[260px] truncate text-xs text-bo-muted">
                                                {wh.diaChi}
                                            </p>
                                        )}
                                        <p className="mt-0.5 hidden max-w-[260px] truncate text-xs text-slate-600 cam-ung:max-lg:block">
                                            {t("{{loaiKho}} · Quản lý:", { loaiKho: nhanLoaiKho(wh).label })} {wh.quanLy?.hoTen || '—'}
                                        </p>
                                    </td>
                                    <td className="px-3 py-3 cam-ung:max-lg:hidden">
                                        <span title={nhanLoaiKho(wh).moTa} className="whitespace-nowrap text-slate-700">
                                            {nhanLoaiKho(wh).label}
                                        </span>
                                    </td>
                                    <td className="px-3 py-3 text-sm text-bo-foreground cam-ung:max-lg:hidden">
                                        {wh.quanLy?.hoTen || '—'}
                                    </td>
                                    <td className="px-3 py-3">
                                        {/* i18n-giu-nguyen: nhãn StatusBadge tự dịch */}
                                        <StatusBadge doiTuong="kho" label={wh.trangThai === 1 ? "Hoạt động" : "Ngừng hoạt động"} />
                                    </td>
                                    <td className="px-3 py-3 text-right tabular-nums">
                                        {wh.soLuongTon == null ? (
                                            <span className="text-bo-muted">—</span>
                                        ) : (
                                            <span className="font-semibold text-bo-foreground">{formatNumber(wh.soLuongTon)}</span>
                                        )}
                                    </td>
                                    {laQuanTriVien ? (
                                        <td className="px-3 py-3 cam-ung:max-lg:hidden">
                                            <RowActions>
                                                <RowActionButton
                                                    icon={SquarePen}
                                                    label={t("Chỉnh sửa")}
                                                    onClick={() => handleOpenDialog('edit', wh)}
                                                />
                                                <RowActionMenu
                                                    label={t("Thao tác khác với {{ten}}", { ten: wh.tenKho })}
                                                    items={[
                                                        { icon: Eye, label: t("Xem chi tiết"), onSelect: () => moChiTiet(wh) },
                                                        "separator",
                                                        laKhoHoatDong(wh)
                                                            ? {
                                                                  icon: CirclePause,
                                                                  label: t("Ngừng hoạt động", { context: "nut" }),
                                                                  // Kho Trung Chuyển là kho ảo giữ hàng đang chuyển: máy chủ không cho ngừng
                                                                  description: laKhoAo(wh)
                                                                      ? t("Kho ảo giữ hàng đang chuyển giữa các kho, không ngừng hoạt động được.")
                                                                      : t("Không chọn được khi tạo chứng từ mới. Tồn kho và lịch sử giữ nguyên."),
                                                                  disabled: laKhoAo(wh),
                                                                  onSelect: () => setDoiTrangThai({ open: true, kho: wh }),
                                                              }
                                                            : {
                                                                  icon: RotateCcw,
                                                                  label: t("Cho phép hoạt động"),
                                                                  description: t("Dùng lại được cho chứng từ mới."),
                                                                  onSelect: () => setDoiTrangThai({ open: true, kho: wh }),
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

            {/* ── Modals ── */}
            <WarehouseDialog
                showDialog={showDialog}
                setShowDialog={setShowDialog}
                dialogMode={dialogMode}
                formData={formData}
                setFormData={setFormData}
                errors={errors}
                managers={managers}
                isLoadingManagers={isLoadingManagers}
                loiManagers={loiManagers}
                onTaiLaiManagers={() => khoCanDanhSachQuanLy && fetchManagers(khoCanDanhSachQuanLy)}
                onSubmit={handleSubmit}
                onClose={handleCloseDialog}
            />

            <ChiTietKhoDialog
                kho={chiTiet.kho}
                open={chiTiet.open}
                onOpenChange={(open) => setChiTiet(prev => ({ ...prev, open }))}
                coTheQuanLy={laQuanTriVien}
                onChinhSua={(wh) => {
                    setChiTiet(prev => ({ ...prev, open: false }));
                    handleOpenDialog('edit', wh);
                }}
                onDoiTrangThai={(wh) => setDoiTrangThai({ open: true, kho: wh })}
                onLichSu={laQuanTriVien ? (wh) => {
                    setChiTiet(prev => ({ ...prev, open: false }));
                    setLichSuKho({ open: true, kho: wh });
                } : undefined}
            />

            {/* Lịch sử thay đổi kho: chỉ quản trị viên (máy chủ cũng chỉ cho quản trị viên) */}
            {laQuanTriVien ? (
                <NganKeoLichSu
                    open={lichSuKho.open}
                    onOpenChange={(open) => setLichSuKho(prev => ({ ...prev, open }))}
                    tieuDe={t("Lịch sử {{tenKho}}", { tenKho: lichSuKho.kho?.tenKho || t("kho") })}
                    moTa={t("Tạo, sửa, đổi trạng thái kho: ai làm, lúc nào, đổi gì.")}
                    tai={() => layLichSuDanhMuc("kho", lichSuKho.kho?.id)}
                />
            ) : null}

            <HopTrangThaiKho
                kho={doiTrangThai.kho}
                open={doiTrangThai.open}
                onOpenChange={(open) => setDoiTrangThai(prev => ({ ...prev, open }))}
                onChanged={handleTrangThaiDaDoi}
            />
        </PageContainer>
    );
}
