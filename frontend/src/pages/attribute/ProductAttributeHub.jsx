import { useCallback, useEffect, useRef, useState } from 'react';
import {
    AlignLeft, Edit, Eye, SquarePen,
    Hash, History, Layers, Palette, Pipette, Plus, RotateCcw, Ruler,
    Save, SearchX, SortAsc, Tag, Trash2, Upload, X,
} from 'lucide-react';
import { useForm, Controller } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import * as z from 'zod';
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Button } from "@/components/ui/button";
import { Textarea } from "@/components/ui/textarea";
import { Select, SelectTrigger, SelectValue, SelectContent, SelectItem } from "@/components/ui/select";
import ConfirmModal from "@/components/ui/confirm-modal";
import PageContainer from "@/components/backoffice/PageContainer";
import TableShell from "@/components/shared/TableShell";
import StatusBadge from "@/components/shared/StatusBadge";
import EmptyState from "@/components/shared/EmptyState";
import ErrorState from "@/components/shared/ErrorState";
import FilterSelect from "@/components/shared/FilterSelect";
import ListPageHeader from "@/components/shared/ListPageHeader";
import ListToolbar from "@/components/shared/ListToolbar";
import LoadingState from "@/components/shared/LoadingState";
import SearchInput from "@/components/shared/SearchInput";
import StatusTabs from "@/components/shared/StatusTabs";
import TablePagination from "@/components/shared/TablePagination";
import { RowActionButton, RowActionMenu, RowActions } from "@/components/shared/RowActions";
import SheetThaoTac, { NutThaoTac } from "@/components/san-pham/SheetThaoTac";
import { SO_DONG_MAC_DINH } from "@/constants/phanTrang";
import { toast } from "@/lib/thongBaoNhanh";
import { mauSacService, sizeService } from "@/services/attributeService";
import { getAllChatLieu, deleteChatLieu, createChatLieu, updateChatLieu } from "@/services/chatLieuService";
import { thuongHieuService } from "@/services/thuongHieuService";
import { formatDate } from "@/utils/formatters";
import { getApiErrorMessage } from "@/utils/apiError";
import { trangCuoiNeuVuot } from "@/lib/tinhTaiLai";
import useTabTrenUrl from "@/hooks/useTabTrenUrl";
import useTaiLaiKhiQuayLai from "@/hooks/useTaiLaiKhiQuayLai";
import NganKeoLichSu from "@/components/nhat-ky/NganKeoLichSu";
import { layLichSuDanhMuc } from "@/services/nhatKyService";
import { ROLES, hasAnyRole } from "@/utils/roles";
import { t } from "@/i18n";
import { VAI_TRO_DANH_MUC } from "@/constants/vaiTroTheoNghiepVu";

// loai_tham_chieu của nhật ký theo tab (khớp ITable ở máy chủ)
const LOAI_NHAT_KY = { color: "mau_sac", size: "size", material: "chat_lieu", brand: "thuong_hieu" };

// Chuẩn hoá mã màu về dạng #RRGGBB (chấp nhận thiếu '#', viết thường, dạng rút gọn #RGB).
// Trả về null nếu không hợp lệ — <input type="color"> chỉ nhận đúng #rrggbb.
const normalizeHex = (value) => {
    if (typeof value !== 'string') return null;
    let hex = value.trim().replace(/^#/, '');
    if (/^[0-9a-f]{3}$/i.test(hex)) hex = hex.split('').map(c => c + c).join('');
    return /^[0-9a-f]{6}$/i.test(hex) ? `#${hex.toUpperCase()}` : null;
};

const DEFAULT_HEX = "#000000";

const EMPTY_FORM = { ten: "", ma: "", maMauHex: DEFAULT_HEX, loaiSize: "", thuTuSapXep: 0, moTa: "", trangThai: 1 };

const formSchema = z.object({
    ten: z.string().min(1, t("Tên không được để trống")),
    ma: z.string().min(1, t("Mã không được để trống")),
    maMauHex: z.string()
        .refine(v => normalizeHex(v) !== null, t("Mã màu phải có dạng #RRGGBB"))
        .transform(normalizeHex),
    loaiSize: z.string().optional(),
    thuTuSapXep: z.coerce.number().optional(),
    moTa: z.string().optional(),
    trangThai: z.coerce.number().optional(),
});

const TAB_ICONS = { color: Palette, size: Ruler, material: Layers, brand: Tag };
const TAB_LABELS = { color: t("màu sắc"), size: t("kích cỡ"), material: t("chất liệu"), brand: t("thương hiệu") };
const TAB_NAMES = { color: t("Màu sắc"), size: t("Kích cỡ"), material: t("Chất liệu"), brand: t("Thương hiệu") };
const BRAND_STATUS_OPTIONS = [
    { value: "ALL", label: t("Tất cả trạng thái") },
    { value: "1", label: t("Hoạt động") },
    { value: "0", label: t("Ngừng hoạt động") },
];
const DEFAULT_FILTERS = { keyword: "", page: 0, size: SO_DONG_MAC_DINH, trangThai: "ALL" };
// Vai trò được thêm / sửa / xóa theo từng loại, khớp @RequireAuth của API ghi: SRS 4.4 "Color / Size / Material" chỉ
// quản trị viên, thương hiệu cũng vậy. Vai trò khác chỉ xem (bấm dòng mở hộp Xem).
const VAI_TRO_SUA = {
    color: VAI_TRO_DANH_MUC,
    size: VAI_TRO_DANH_MUC,
    material: VAI_TRO_DANH_MUC,
    brand: VAI_TRO_DANH_MUC,
};

// Hàng tab loại thuộc tính (bố cục A+G) — giữ trên URL ?loai= bằng mã không dấu;
// Màu sắc là tab mặc định nên không ghi lên URL.
const TAB_KEYS = ['color', 'size', 'material', 'brand'];
const TAB_URL_CODES = { color: 'mau-sac', size: 'kich-co', material: 'chat-lieu', brand: 'thuong-hieu' };
const TAB_URL_VALUES = TAB_KEYS.map((tab) => TAB_URL_CODES[tab]);
const LOAI_TABS = TAB_KEYS.map((tab) => {
    const Icon = TAB_ICONS[tab];
    return {
        value: TAB_URL_CODES[tab],
        label: (
            <>
                <Icon className="size-3.5" aria-hidden="true" />
                {TAB_NAMES[tab]}
            </>
        ),
    };
});

/* ══════════════════════════════════════════════════════
   VIEW MODAL — Chi tiết thuộc tính
══════════════════════════════════════════════════════ */
const ViewModal = ({ viewItem, activeTab, onClose, onEdit, onLichSu }) => {
    if (!viewItem) return null;

    const TabIcon = TAB_ICONS[activeTab];
    const tabLabel = TAB_NAMES[activeTab];

    const getCode = (item) => item.maMau || item.maSize || item.maChatLieu || item.maThuongHieu || '—';
    const getName = (item) => item.tenMau || item.tenSize || item.tenChatLieu || item.tenThuongHieu || '—';

    return (
        <Dialog open={!!viewItem} onOpenChange={o => !o && onClose()}>
            <DialogContent className="rounded-lg border border-bo-border bg-bo-surface text-bo-foreground shadow-lg sm:max-w-md">
                {/* ── Header ── */}
                <DialogHeader>
                    <div className="flex items-center gap-3">
                        <span className="flex size-10 shrink-0 items-center justify-center rounded-lg bg-bo-primary-soft text-bo-primary">
                            <TabIcon className="size-5" />
                        </span>
                        <div className="min-w-0">
                            <p className="text-[10px] font-semibold uppercase tracking-wide text-bo-muted">
                                {t("Chi tiết thuộc tính")}
                            </p>
                            <DialogTitle className="text-base font-semibold text-bo-foreground">
                                {tabLabel}
                            </DialogTitle>
                        </div>
                    </div>
                    <DialogDescription className="sr-only">{t("Hồ sơ dữ liệu thuộc tính {{tabLabel}}", { tabLabel })}</DialogDescription>
                </DialogHeader>

                {/* ── Body ── */}
                <div className="space-y-3">
                    <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
                        <InfoTile icon={<Hash className="size-3.5" />} label={t("Mã định danh")} value={getCode(viewItem)} mono />
                        <InfoTile icon={<Tag className="size-3.5" />} label={t("Tên hiển thị")} value={getName(viewItem)} />
                    </div>

                    {/* ── COLOR specific ── */}
                    {activeTab === 'color' && (
                        <div className="rounded-lg border border-bo-border bg-bo-surface-subtle p-3">
                            <TileLabel icon={<Pipette className="size-3.5" />} label={t("Mã màu HEX")} />
                            <div className="mt-1.5 flex items-center gap-2.5">
                                <ColorSwatch hex={viewItem.maMauHex} className="size-8" />
                                <p className="font-mono text-sm font-semibold text-bo-foreground">
                                    {viewItem.maMauHex || '—'}
                                </p>
                            </div>
                        </div>
                    )}

                    {/* ── SIZE specific ── */}
                    {activeTab === 'size' && (
                        <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
                            <div className="rounded-lg border border-bo-border bg-bo-surface-subtle p-3">
                                <TileLabel icon={<Ruler className="size-3.5" />} label={t("Loại kích cỡ")} />
                                {viewItem.loaiSize ? (
                                    <p className="mt-1.5 text-sm font-medium uppercase text-bo-foreground">{viewItem.loaiSize}</p>
                                ) : (
                                    <p className="mt-1.5 text-sm italic text-bo-muted">—</p>
                                )}
                            </div>
                            <InfoTile
                                icon={<SortAsc className="size-3.5" />}
                                label={t("Thứ tự ưu tiên")}
                                value={viewItem.thuTuSapXep ?? '—'}
                                mono
                            />
                        </div>
                    )}

                    {/* ── BRAND specific ── */}
                    {activeTab === 'brand' && (
                        <>
                            <div className="rounded-lg border border-bo-border bg-bo-surface-subtle p-3">
                                <TileLabel icon={<Tag className="size-3.5" />} label="Logo" />
                                {viewItem.logoUrl ? (
                                    <img
                                        src={viewItem.logoUrl}
                                        alt={`Logo ${viewItem.tenThuongHieu}`}
                                        className="mt-1.5 h-14 w-14 rounded-md border border-bo-border bg-bo-surface object-contain p-1"
                                    />
                                ) : (
                                    <p className="mt-1.5 text-sm italic text-bo-muted">{t("Chưa có logo")}</p>
                                )}
                            </div>
                            <InfoTile
                                icon={<AlignLeft className="size-3.5" />}
                                label={t("Trạng thái")}
                                value={Number(viewItem.trangThai) === 1 ? t("Hoạt động") : t("Ngừng hoạt động")}
                            />
                        </>
                    )}

                    {/* ── Description (material & size) ── */}
                    {(activeTab === 'material' || activeTab === 'size' || activeTab === 'brand') && (
                        <div className="rounded-lg border border-bo-border bg-bo-surface-subtle p-3">
                            <TileLabel icon={<AlignLeft className="size-3.5" />} label={t("Mô tả chi tiết")} />
                            {viewItem.moTa ? (
                                <p className="mt-1.5 text-sm leading-6 text-bo-foreground">{viewItem.moTa}</p>
                            ) : (
                                <p className="mt-1.5 border-l-2 border-bo-border pl-2.5 text-sm italic text-bo-muted">
                                    {t("Không có mô tả chi tiết cho thuộc tính này.")}
                                </p>
                            )}
                        </div>
                    )}
                </div>

                {/* ── Footer ── */}
                <DialogFooter>
                    {/* Lịch sử thay đổi: chỉ quản trị viên (trang chỉ truyền onLichSu cho quản trị viên) */}
                    {onLichSu ? (
                        <Button
                            variant="outline"
                            onClick={() => { onLichSu(viewItem); onClose(); }}
                            className="gap-1.5 border-bo-border bg-bo-surface text-bo-foreground hover:bg-bo-surface-subtle sm:mr-auto"
                        >
                            <History className="size-4" aria-hidden="true" />
                            {t("Lịch sử thay đổi")}
                        </Button>
                    ) : null}
                    <Button
                        variant="outline"
                        onClick={onClose}
                        className="border-bo-border bg-bo-surface text-bo-foreground hover:bg-bo-surface-subtle"
                    >
                        {t("Đóng")}
                    </Button>
                    {/* Chỉ vai trò được sửa loại thuộc tính này (trang chỉ truyền onEdit khi được sửa) */}
                    {onEdit ? (
                        <Button
                            onClick={() => { onEdit(viewItem); onClose(); }}
                            className="gap-1.5 bg-bo-primary text-white hover:bg-bo-primary-hover"
                        >
                            <Edit className="size-4" />
                            {t("Chỉnh sửa")}
                        </Button>
                    ) : null}
                </DialogFooter>
            </DialogContent>
        </Dialog>
    );
};

const tenThuocTinh = (item) => item?.tenMau || item?.tenSize || item?.tenChatLieu || item?.tenThuongHieu || "";

const ProductAttributeHub = () => {
    const [tabLoai, setTabLoai] = useTabTrenUrl(TAB_URL_VALUES, TAB_URL_CODES.color, { ten: 'loai' });
    const laQuanTriVien = hasAnyRole([ROLES.QUAN_TRI_VIEN]);
    // Thuộc tính đang xem Lịch sử thay đổi: { tab, item }; null = đóng ngăn
    const [lichSu, setLichSu] = useState(null);
    const activeTab = TAB_KEYS.find((tab) => TAB_URL_CODES[tab] === tabLoai) ?? 'color';
    const coTheSua = hasAnyRole(VAI_TRO_SUA[activeTab]);
    const [data, setData] = useState([]);
    const [loading, setLoading] = useState(true);
    const [loadError, setLoadError] = useState(null);
    const [total, setTotal] = useState(0);
    const [filters, setFilters] = useState(DEFAULT_FILTERS);
    // Chữ đang gõ trong ô tìm; ngừng gõ 300 ms mới đưa vào filters.keyword (không gọi API ở mỗi phím)
    const [tuKhoaGo, setTuKhoaGo] = useState("");
    const requestIdRef = useRef(0);
    const [modalConfig, setModalConfig] = useState({ open: false, mode: 'add', item: null });
    const [deleteConfig, setDeleteConfig] = useState({ open: false, item: null });
    const [isDeleting, setIsDeleting] = useState(false);
    const [viewItem, setViewItem] = useState(null);
    const [logoFile, setLogoFile] = useState(null);
    const [logoPreview, setLogoPreview] = useState(null);
    // Nút ⋯ của thẻ (điện thoại) / dòng (máy tính bảng dọc) mở sheet Xem / Sửa / Xóa của mục này
    const [mucThaoTac, setMucThaoTac] = useState(null);
    const [moThaoTac, setMoThaoTac] = useState(false);

    // Đổi tab loại (bấm tab, quay lại, mở đường dẫn có ?loai=): về bộ lọc mặc định như trước,
    // và hiện vòng tải ngay để không lộ dòng của loại cũ dưới cột của loại mới.
    const [filtersTab, setFiltersTab] = useState(activeTab);
    if (filtersTab !== activeTab) {
        setFiltersTab(activeTab);
        setFilters(DEFAULT_FILTERS);
        setTuKhoaGo("");
        setLoading(true);
    }

    useEffect(() => {
        if (tuKhoaGo === filters.keyword) return undefined;
        const hen = setTimeout(() => setFilters((p) => ({ ...p, keyword: tuKhoaGo, page: 0 })), 300);
        return () => clearTimeout(hen);
    }, [tuKhoaGo, filters.keyword]);

    const form = useForm({
        resolver: zodResolver(formSchema),
        defaultValues: EMPTY_FORM,
    });
    const { errors } = form.formState;

    // Luôn trộn với EMPTY_FORM để reset() không để lại field undefined (VD: maMauHex ở tab khác)
    const mapToForm = (item) => {
        if (activeTab === 'color') return { ...EMPTY_FORM, ma: item.maMau, ten: item.tenMau, maMauHex: normalizeHex(item.maMauHex) || DEFAULT_HEX };
        if (activeTab === 'size') return { ...EMPTY_FORM, ma: item.maSize, ten: item.tenSize, loaiSize: item.loaiSize ?? "", thuTuSapXep: item.thuTuSapXep ?? 0, moTa: item.moTa ?? "" };
        if (activeTab === 'material') return { ...EMPTY_FORM, ma: item.maChatLieu, ten: item.tenChatLieu, moTa: item.moTa ?? "" };
        if (activeTab === 'brand') return { ...EMPTY_FORM, ma: item.maThuongHieu, ten: item.tenThuongHieu, moTa: item.moTa ?? "", trangThai: item.trangThai ?? 1 };
    };

    const mapToPayload = (values) => {
        if (activeTab === 'color') return { maMau: values.ma, tenMau: values.ten, maMauHex: values.maMauHex };
        if (activeTab === 'size') return { maSize: values.ma, tenSize: values.ten, loaiSize: values.loaiSize, thuTuSapXep: values.thuTuSapXep, moTa: values.moTa };
        if (activeTab === 'material') return { maChatLieu: values.ma, tenChatLieu: values.ten, moTa: values.moTa };
        if (activeTab === 'brand') return { maThuongHieu: values.ma, tenThuongHieu: values.ten, moTa: values.moTa, trangThai: values.trangThai };
    };

    // silent: tải lại ngầm khi quay lại tab — giữ bảng đang xem, lỗi chỉ ghi log
    const fetchData = useCallback(async ({ silent = false } = {}) => {
        const requestId = ++requestIdRef.current;
        if (!silent) {
            setLoading(true);
            setLoadError(null);
        }
        try {
            const filterList = [];
            if (filters.keyword?.trim()) {
                const kw = filters.keyword.trim();
                const fields =
                    activeTab === 'color' ? ['tenMau', 'maMau'] :
                    activeTab === 'size' ? ['tenSize', 'maSize'] :
                    activeTab === 'brand' ? ['tenThuongHieu', 'maThuongHieu'] :
                    ['tenChatLieu', 'maChatLieu'];
                fields.forEach(f => filterList.push({ fieldName: f, operation: "LIKE", value: kw, logicType: "OR" }));
            }
            // Lọc trạng thái chỉ áp dụng cho tab thương hiệu
            if (activeTab === 'brand' && filters.trangThai !== "ALL") {
                filterList.push({ fieldName: "trangThai", operation: "EQUALS", value: Number(filters.trangThai), logicType: "AND" });
            }
            const payload = { page: filters.page, size: filters.size, filters: filterList, sorts: [{ fieldName: "id", direction: "DESC" }] };
            let content = [];
            let totalElements = 0;
            if (activeTab === 'color') {
                const res = await mauSacService.filter(payload);
                content = res.data.content || []; totalElements = res.data.totalElements || 0;
            } else if (activeTab === 'size') {
                const res = await sizeService.filter(payload);
                content = res.data.content || []; totalElements = res.data.totalElements || 0;
            } else if (activeTab === 'brand') {
                const res = await thuongHieuService.filter(payload);
                content = res.data.content || []; totalElements = res.data.totalElements || 0;
            } else {
                // Chất liệu: API trả toàn bộ danh sách (lọc theo từ khóa), không phân trang máy chủ
                // → giữ cả danh sách, cắt trang tại chỗ khi vẽ bảng (xem `rows` bên dưới).
                const res = await getAllChatLieu(filters.keyword);
                content = res || []; totalElements = res?.length || 0;
            }
            // Bỏ qua kết quả cũ về muộn (đã đổi tab / từ khóa / trang trong lúc chờ)
            if (requestId !== requestIdRef.current) return;

            // Trang đang xem vượt quá số trang thực tế (vd. vừa xóa dòng cuối) → lùi về trang cuối có dữ liệu
            // (tab Chất liệu phân trang tại chỗ: tự lùi trang ở `currentPage`)
            const trangCuoi = trangCuoiNeuVuot({
                trang: filters.page, kichThuoc: filters.size, soDong: content.length, tong: totalElements,
            });
            if (trangCuoi != null) {
                setFilters((p) => ({ ...p, page: trangCuoi }));
                return; // vẫn đang tải: lần gọi cho trang cuối sẽ tắt vòng tải
            }

            setData(content); setTotal(totalElements);
            setLoadError(null);
            setLoading(false);
        } catch (err) {
            if (requestId !== requestIdRef.current) return;
            if (silent) {
                // Giữ bảng; tắt vòng tải phòng khi lần tải ngầm này đã thay một lần tải thường đang chạy
                console.error(err);
                setLoading(false);
                return;
            }
            // Lỗi: hiện khung báo lỗi trong bảng, không giữ dòng/tổng số cũ (R9)
            setData([]); setTotal(0);
            // Giữ lỗi gốc để ô lỗi phân biệt 403 (không có quyền: ổ khóa, không "Thử lại")
            setLoadError({ moTa: getApiErrorMessage(err, t("Không thể tải danh sách {{loai}}", { loai: TAB_LABELS[activeTab] })), goc: err });
            setLoading(false);
        }
    }, [activeTab, filters]);

    // Hoãn qua microtask để tránh setState đồng bộ trong effect
    // (react-hooks/set-state-in-effect); vẫn tải lại ngay mỗi khi tab/bộ lọc đổi.
    useEffect(() => { queueMicrotask(() => fetchData()); }, [fetchData]);

    // Quay lại tab thì tải lại ngầm (không tải khi đang mở hộp thêm / sửa / xóa — xem useTaiLaiKhiQuayLai)
    useTaiLaiKhiQuayLai(() => fetchData({ silent: true }), { bat: !loading });

    // Bộ lọc ngoài tab loại; "Xóa lọc" bỏ từ khóa + trạng thái thương hiệu, giữ tab loại và số dòng mỗi trang
    const hasActiveFilters = Boolean(tuKhoaGo.trim() || filters.keyword.trim()) || (activeTab === 'brand' && filters.trangThai !== "ALL");
    const clearFilters = () => {
        setTuKhoaGo("");
        setFilters((p) => ({ ...DEFAULT_FILTERS, size: p.size }));
    };
    const generateAutoCode = () => {
        const r = Math.floor(Math.random() * 10000).toString().padStart(4, '0');
        if (activeTab === 'color') return `MS-${r}`;
        if (activeTab === 'material') return `CL-${r}`;
        if (activeTab === 'brand') return `TH-${r}`;
        return '';
    };

    const handleOpenModal = (mode, item = null) => {
        if (mode === 'view') { setViewItem(item); return; }
        setModalConfig({ open: true, mode, item });
        // Reset logo: edit hiển thị logo hiện tại, add thì trống
        if (mode === 'edit' && item?.logoUrl) {
            setLogoFile(null);
            setLogoPreview(item.logoUrl);
        } else {
            setLogoFile(null);
            setLogoPreview(null);
        }
        if (item) form.reset(mapToForm(item));
        else {
            const autoCode = mode === 'add' && (activeTab === 'color' || activeTab === 'material' || activeTab === 'brand') ? generateAutoCode() : '';
            form.reset({ ...EMPTY_FORM, ma: autoCode });
        }
    };

    const onSubmit = async (values) => {
        try {
            if (activeTab === 'brand') {
                // Luồng thương hiệu: lưu JSON trước, upload logo (nếu chọn file mới) sau.
                // Lỗi upload logo không làm mất thương hiệu vừa lưu.
                let saved = null;
                if (modalConfig.mode === 'add') {
                    const res = await thuongHieuService.create(mapToPayload(values));
                    saved = res?.data;
                    toast.success(t("Thêm mới thành công"));
                } else {
                    const res = await thuongHieuService.update(modalConfig.item.id, mapToPayload(values));
                    saved = res?.data;
                    toast.success(t("Cập nhật thành công"));
                }
                if (logoFile && saved?.id) {
                    try {
                        await thuongHieuService.uploadLogo(saved.id, logoFile);
                    } catch {
                        toast.warning(t("Đã lưu thương hiệu nhưng logo chưa được tải lên"));
                    }
                }
                setModalConfig({ open: false, mode: 'add', item: null });
                setLogoFile(null);
                setLogoPreview(null);
                fetchData();
                return;
            }

            const payload = mapToPayload(values);
            if (modalConfig.mode === 'add') {
                activeTab === 'color' ? await mauSacService.create(payload) : activeTab === 'size' ? await sizeService.create(payload) : await createChatLieu(payload);
                toast.success(t("Thêm mới thành công"));
            } else {
                const id = modalConfig.item.id;
                activeTab === 'color' ? await mauSacService.update({ id, ...payload }) : activeTab === 'size' ? await sizeService.update({ id, ...payload }) : await updateChatLieu(id, payload);
                toast.success(t("Cập nhật thành công"));
            }
            setModalConfig({ open: false, mode: 'add', item: null });
            fetchData();
        } catch (err) {
            toast.error(err?.response?.data?.message || t("Thao tác thất bại"));
        }
    };

    const confirmDelete = async () => {
        if (!deleteConfig.item) return;
        setIsDeleting(true);
        try {
            if (activeTab === 'brand') {
                // Thương hiệu KHÔNG có luồng xóa — quản lý vòng đời qua trạng thái.
                toast.error(t("Thương hiệu không hỗ trợ xóa, hãy chuyển trạng thái Ngừng hoạt động"));
                setDeleteConfig({ open: false, item: null });
                return;
            }
            activeTab === 'color' ? await mauSacService.delete(deleteConfig.item.id) : activeTab === 'size' ? await sizeService.delete(deleteConfig.item.id) : await deleteChatLieu(deleteConfig.item.id);
            toast.success(t("Xóa thành công"));
            setDeleteConfig({ open: false, item: null });
            fetchData();
        } catch { toast.error(t("Xóa thất bại")); }
        finally { setIsDeleting(false); }
    };

    // Màu sắc / Kích cỡ / Thương hiệu: phân trang máy chủ (`data` là đúng một trang).
    // Chất liệu: `data` là toàn bộ danh sách → cắt trang tại chỗ; trang vượt quá (vừa xóa dòng cuối) lùi về trang cuối.
    const phanTrangTaiCho = activeTab === 'material';
    const totalPages = Math.max(1, Math.ceil(total / filters.size));
    const currentPage = phanTrangTaiCho ? Math.min(filters.page, totalPages - 1) : filters.page;
    const rows = phanTrangTaiCho
        ? data.slice(currentPage * filters.size, (currentPage + 1) * filters.size)
        : data;
    const TabIcon = TAB_ICONS[activeTab];
    const maCua = (item) => item.maMau || item.maSize || item.maChatLieu || item.maThuongHieu;
    const tenCua = (item) => item.tenMau || item.tenSize || item.tenChatLieu || item.tenThuongHieu;
    const moSheetThaoTac = (item) => {
        setMucThaoTac(item);
        setMoThaoTac(true);
    };

    return (
        <PageContainer fill className="space-y-4">
            <ListPageHeader
                actions={
                    coTheSua ? (
                        <Button
                            onClick={() => handleOpenModal('add')}
                            className="h-9 gap-1.5 bg-bo-primary text-white hover:bg-bo-primary-hover"
                        >
                            <Plus className="size-4" />
                            {t("Thêm {{loai}}", { loai: TAB_LABELS[activeTab] })}
                        </Button>
                    ) : null
                }
            />

            {/* ── BẢNG: tab loại thuộc tính + tìm kiếm (+ trạng thái thương hiệu) cùng một hàng ── */}
            <TableShell
                fill
                toolbar={
                    <ListToolbar
                        tabs={
                            <StatusTabs
                                label={t("Chọn loại thuộc tính")}
                                tabs={LOAI_TABS}
                                value={tabLoai}
                                onChange={(value) => setTabLoai(value)}
                            />
                        }
                        hasFilter={hasActiveFilters}
                        onClear={clearFilters}
                    >
                        <SearchInput
                            label={t("Tìm {{loai}}", { loai: TAB_LABELS[activeTab] })}
                            value={tuKhoaGo}
                            onChange={e => setTuKhoaGo(e.target.value)}
                            onKeyDown={e => { if (e.key === "Enter") setFilters(p => ({ ...p, keyword: tuKhoaGo, page: 0 })); }}
                            onClear={() => { setTuKhoaGo(""); setFilters(p => ({ ...p, keyword: "", page: 0 })); }}
                            placeholder={t("Mã hoặc tên")}
                            className="sm:w-[300px]"
                        />
                        {/* Lọc trạng thái chỉ có ở tab thương hiệu */}
                        {activeTab === 'brand' && (
                            <FilterSelect
                                label={t("Lọc thương hiệu theo trạng thái")}
                                value={filters.trangThai}
                                options={BRAND_STATUS_OPTIONS}
                                onChange={(value) => setFilters(p => ({ ...p, trangThai: value, page: 0 }))}
                                align="end"
                            />
                        )}
                    </ListToolbar>
                }
                footer={
                    !loading && !loadError && data.length > 0 ? (
                        <TablePagination
                            page={currentPage}
                            size={filters.size}
                            total={total}
                            onPageChange={(page) => setFilters((p) => ({ ...p, page }))}
                            onSizeChange={(size) => setFilters((p) => ({ ...p, size, page: 0 }))}
                        />
                    ) : null
                }
            >
                {loading ? (
                    <LoadingState label={t("Đang tải danh sách {{loai}}", { loai: TAB_LABELS[activeTab] })} />
                ) : loadError ? (
                    <ErrorState description={loadError.moTa} error={loadError.goc} onRetry={() => fetchData()} />
                ) : data.length === 0 ? (
                    hasActiveFilters ? (
                        <EmptyState
                            icon={SearchX}
                            title={t("Không tìm thấy {{loai}} phù hợp", { loai: TAB_LABELS[activeTab] })}
                            description={t("Thử đổi từ khóa hoặc bỏ bớt bộ lọc.")}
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
                    ) : (
                        <EmptyState
                            icon={TabIcon}
                            title={t("Chưa có {{loai}}", { loai: TAB_LABELS[activeTab] })}
                            description={coTheSua
                                ? t("Danh mục này hiện đang trống. Hãy bắt đầu bằng cách thêm mới một mục.")
                                : t("Danh mục này hiện đang trống.")}
                        />
                    )
                ) : (
                    <>
                    {/* Điện thoại: mỗi mục một thẻ — ô màu / cỡ / logo, tên (+ trạng thái thương hiệu), mã · thông tin phụ, mô tả;
                        chạm thẻ mở hộp sửa như bấm dòng (vai trò chỉ xem: hộp Xem), nút ⋯ (44px) mở sheet Xem / Sửa / Xóa */}
                    <ul className="divide-y divide-bo-border md:hidden">
                        {rows.map((item) => (
                            <li key={item.id} className="relative">
                                <button
                                    type="button"
                                    onClick={() => handleOpenModal(coTheSua ? 'edit' : 'view', item)}
                                    className="flex w-full min-w-0 items-start gap-3 py-3 pl-4 pr-14 text-left active:bg-bo-surface-subtle"
                                >
                                    {activeTab === 'color' ? (
                                        <ColorSwatch hex={item.maMauHex} className="size-10" />
                                    ) : activeTab === 'size' ? (
                                        <span className="grid size-10 shrink-0 place-items-center rounded-lg border border-bo-border bg-bo-surface-subtle font-mono text-[13px] font-semibold text-bo-foreground">
                                            {item.maSize}
                                        </span>
                                    ) : activeTab === 'brand' && item.logoUrl ? (
                                        <img src={item.logoUrl} alt="" className="size-10 shrink-0 rounded-lg border border-bo-border bg-bo-surface object-contain p-0.5" />
                                    ) : (
                                        <span className="grid size-10 shrink-0 place-items-center rounded-lg border border-bo-border bg-bo-surface-subtle text-bo-muted">
                                            <TabIcon className="size-4" aria-hidden="true" />
                                        </span>
                                    )}
                                    <span className="grid min-w-0 flex-1 gap-0.5">
                                        <span className="flex min-w-0 items-center justify-between gap-2">
                                            <span className="truncate font-semibold text-bo-foreground">{tenCua(item)}</span>
                                            {activeTab === 'brand' ? (
                                                <StatusBadge /* i18n-giu-nguyen: StatusBadge tự dịch */ label={Number(item.trangThai) === 1 ? 'Hoạt động' : 'Ngừng hoạt động'} />
                                            ) : null}
                                        </span>
                                        <span className="truncate text-[13px] text-bo-muted">
                                            <span className="font-mono font-semibold tracking-wide text-bo-primary">{maCua(item)}</span>
                                            {activeTab === 'color' ? <span className="font-mono uppercase"> · {item.maMauHex || '—'}</span> : null}
                                            {activeTab === 'size' ? t(" · {{loaiSize}} · Thứ tự {{thuTu}}", { loaiSize: item.loaiSize || '—', thuTu: item.thuTuSapXep ?? '—' }) : null}
                                            {activeTab === 'brand' ? ` · ${formatDate(item.ngayTao)}` : null}
                                        </span>
                                        {activeTab !== 'color' && item.moTa ? (
                                            <span className="line-clamp-2 text-[13px] italic text-bo-muted">{item.moTa}</span>
                                        ) : null}
                                    </span>
                                </button>
                                <NutThaoTac nhan={tenCua(item)} onClick={() => moSheetThaoTac(item)} className="absolute right-1 top-1.5" />
                            </li>
                        ))}
                    </ul>
                    {/* Bảng dữ liệu: khung giãn hết màn, thân bảng tự cuộn, tiêu đề cột đứng yên.
                        Máy tính bảng dọc (cảm ứng): bỏ cột STT (thương hiệu bỏ thêm Mô tả, Ngày tạo — đưa thành dòng phụ),
                        ba nút thao tác 32px thay bằng một nút ⋯ 44px — để không vuốt ngang */}
                        <table className="w-full min-w-[880px] text-sm max-md:hidden cam-ung:max-lg:min-w-0">
                            <thead className="sticky top-0 z-10">
                                <tr className="border-b border-bo-border bg-bo-surface-subtle">
                                    <th className="h-11 w-14 px-3 text-center whitespace-nowrap text-[11px] font-semibold uppercase tracking-wide text-bo-muted cam-ung:max-lg:hidden">{t("STT")}</th>
                                    <th className="h-11 px-3 text-left whitespace-nowrap text-[11px] font-semibold uppercase tracking-wide text-bo-muted">{t("Mã")}</th>
                                    <th className="h-11 px-3 text-left whitespace-nowrap text-[11px] font-semibold uppercase tracking-wide text-bo-muted">{t("Tên hiển thị")}</th>
                                    {activeTab === 'color' && <th className="h-11 px-3 text-left whitespace-nowrap text-[11px] font-semibold uppercase tracking-wide text-bo-muted">{t("Màu sắc")}</th>}
                                    {activeTab === 'size' && <th className="h-11 px-3 text-left whitespace-nowrap text-[11px] font-semibold uppercase tracking-wide text-bo-muted">{t("Phân loại")}</th>}
                                    {activeTab === 'material' && <th className="h-11 px-3 text-left whitespace-nowrap text-[11px] font-semibold uppercase tracking-wide text-bo-muted">{t("Mô tả")}</th>}
                                    {activeTab === 'brand' && <th className="h-11 px-3 text-left whitespace-nowrap text-[11px] font-semibold uppercase tracking-wide text-bo-muted">Logo</th>}
                                    {activeTab === 'brand' && <th className="h-11 px-3 text-left whitespace-nowrap text-[11px] font-semibold uppercase tracking-wide text-bo-muted cam-ung:max-lg:hidden">{t("Mô tả")}</th>}
                                    {activeTab === 'brand' && <th className="h-11 px-3 text-left whitespace-nowrap text-[11px] font-semibold uppercase tracking-wide text-bo-muted">{t("Trạng thái")}</th>}
                                    {activeTab === 'brand' && <th className="h-11 px-3 text-left whitespace-nowrap text-[11px] font-semibold uppercase tracking-wide text-bo-muted cam-ung:max-lg:hidden">{t("Ngày tạo")}</th>}
                                    <th className={`h-11 px-3 text-center whitespace-nowrap text-[11px] font-semibold uppercase tracking-wide text-bo-muted ${coTheSua ? "w-28" : "hidden cam-ung:max-lg:table-cell"}`}>{t("Thao tác")}</th>
                                </tr>
                            </thead>
                            <tbody className="divide-y divide-bo-border">
                                {rows.map((item, index) => (
                                    <tr
                                        key={item.id}
                                        className="cursor-pointer transition-colors hover:bg-bo-surface-subtle"
                                        onClick={() => handleOpenModal(coTheSua ? 'edit' : 'view', item)}
                                    >
                                        <td className="w-14 px-3 py-3 text-center font-mono text-xs text-bo-muted cam-ung:max-lg:hidden">
                                            {currentPage * filters.size + index + 1}
                                        </td>
                                        <td className="px-3 py-3 cam-ung:max-lg:whitespace-nowrap">
                                            <span className="font-mono font-semibold tracking-wide text-bo-primary">
                                                {item.maMau || item.maSize || item.maChatLieu || item.maThuongHieu}
                                            </span>
                                            {activeTab === 'brand' ? (
                                                <span className="mt-0.5 hidden whitespace-nowrap text-xs text-bo-muted cam-ung:max-lg:block">{formatDate(item.ngayTao)}</span>
                                            ) : null}
                                        </td>
                                        <td className="px-3 py-3 font-semibold text-bo-foreground">
                                            {item.tenMau || item.tenSize || item.tenChatLieu || item.tenThuongHieu}
                                            {/* Máy tính bảng dọc: mô tả thương hiệu thay cho cột đã ẩn */}
                                            {activeTab === 'brand' && item.moTa ? (
                                                <span className="mt-0.5 hidden text-xs font-normal italic text-bo-muted cam-ung:max-lg:line-clamp-2">{item.moTa}</span>
                                            ) : null}
                                        </td>
                                        {activeTab === 'color' && (
                                            <td className="px-3 py-3">
                                                <div className="flex items-center gap-2">
                                                    <ColorSwatch hex={item.maMauHex} className="size-6" />
                                                    <span className="font-mono text-xs uppercase text-slate-600">
                                                        {item.maMauHex || '—'}
                                                    </span>
                                                </div>
                                            </td>
                                        )}
                                        {activeTab === 'size' && (
                                            <td className="px-3 py-3">
                                                <span className="whitespace-nowrap uppercase text-slate-700">{item.loaiSize || '—'}</span>
                                            </td>
                                        )}
                                        {activeTab === 'material' && (
                                            <td className="min-w-[320px] max-w-[520px] whitespace-normal break-words px-3 py-3 italic text-bo-muted cam-ung:max-lg:min-w-0">
                                                {item.moTa || '—'}
                                            </td>
                                        )}
                                        {activeTab === 'brand' && (
                                            <td className="px-3 py-3">
                                                {item.logoUrl ? (
                                                    <img
                                                        src={item.logoUrl}
                                                        alt=""
                                                        className="size-9 rounded-md border border-bo-border bg-bo-surface object-contain p-0.5"
                                                    />
                                                ) : (
                                                    <span className="inline-flex size-9 items-center justify-center rounded-md border border-bo-border bg-bo-surface-subtle text-bo-muted">
                                                        <Tag className="size-4" />
                                                    </span>
                                                )}
                                            </td>
                                        )}
                                        {activeTab === 'brand' && (
                                            <td className="min-w-[220px] max-w-[420px] whitespace-normal break-words px-3 py-3 italic text-bo-muted cam-ung:max-lg:hidden">
                                                {item.moTa || '—'}
                                            </td>
                                        )}
                                        {activeTab === 'brand' && (
                                            <td className="px-3 py-3">
                                                <StatusBadge /* i18n-giu-nguyen: StatusBadge tự dịch */ label={Number(item.trangThai) === 1 ? 'Hoạt động' : 'Ngừng hoạt động'} />
                                            </td>
                                        )}
                                        {activeTab === 'brand' && (
                                            <td className="whitespace-nowrap px-3 py-3 text-bo-muted cam-ung:max-lg:hidden">
                                                {formatDate(item.ngayTao)}
                                            </td>
                                        )}
                                        <td className={`px-3 py-3 ${coTheSua ? "" : "hidden cam-ung:max-lg:table-cell"}`} onClick={(e) => e.stopPropagation()}>
                                            {/* Bấm dòng để mở; máy tính: Sửa + ⋯ (Xem chi tiết, Xóa). Không có quyền sửa thì trên máy tính
                                                không còn việc gì nên ẩn cột, chỉ giữ nút ⋯ mở sheet cho máy tính bảng */}
                                            {coTheSua ? (
                                                <RowActions className="cam-ung:max-lg:hidden">
                                                    <RowActionButton
                                                        icon={SquarePen}
                                                        label={t("Chỉnh sửa")}
                                                        onClick={() => handleOpenModal('edit', item)}
                                                    />
                                                    <RowActionMenu
                                                        label={t("Thao tác khác với {{ten}}", { ten: tenCua(item) })}
                                                        items={[
                                                            { icon: Eye, label: t("Xem chi tiết"), onSelect: () => handleOpenModal('view', item) },
                                                            ...(activeTab !== 'brand'
                                                                ? [
                                                                      "separator",
                                                                      {
                                                                          icon: Trash2,
                                                                          label: t("Xóa {{loai}}", { loai: TAB_LABELS[activeTab] }),
                                                                          tone: "danger",
                                                                          onSelect: () => setDeleteConfig({ open: true, item }),
                                                                      },
                                                                  ]
                                                                : []),
                                                        ]}
                                                    />
                                                </RowActions>
                                            ) : null}
                                            <NutThaoTac
                                                nhan={tenCua(item)}
                                                vien
                                                onClick={() => moSheetThaoTac(item)}
                                                className="mx-auto hidden cam-ung:max-lg:flex"
                                            />
                                        </td>
                                    </tr>
                                ))}
                            </tbody>
                        </table>
                    </>
                )}
            </TableShell>

            {/* Sheet thao tác của một mục (nút ⋯ trên thẻ điện thoại / dòng máy tính bảng dọc); thương hiệu không có Xóa;
                vai trò chỉ xem chỉ có Xem chi tiết */}
            <SheetThaoTac
                mo={moThaoTac}
                onDoiMo={setMoThaoTac}
                tieuDe={mucThaoTac ? tenCua(mucThaoTac) : ""}
                moTa={t("Thao tác với {{loai}}", { loai: TAB_LABELS[activeTab] })}
                thaoTac={[
                    { khoa: "xem", icon: Eye, nhan: t("Xem chi tiết"), onChon: () => handleOpenModal('view', mucThaoTac) },
                    ...(coTheSua
                        ? [{ khoa: "sua", icon: SquarePen, nhan: t("Chỉnh sửa"), onChon: () => handleOpenModal('edit', mucThaoTac) }]
                        : []),
                    ...(coTheSua && activeTab !== 'brand'
                        ? [{ khoa: "xoa", icon: Trash2, nhan: t("Xóa {{loai}}", { loai: TAB_LABELS[activeTab] }), nguyHiem: true, onChon: () => setDeleteConfig({ open: true, item: mucThaoTac }) }]
                        : []),
                ]}
            />

            {/* ── Form Modal ── */}
            <Dialog open={modalConfig.open} onOpenChange={o => setModalConfig({ ...modalConfig, open: o })}>
                <DialogContent className="rounded-lg border border-bo-border bg-bo-surface text-bo-foreground shadow-lg sm:max-w-xl">
                    <DialogHeader>
                        <div className="flex items-center gap-3">
                            <span className="flex size-10 shrink-0 items-center justify-center rounded-lg bg-bo-primary-soft text-bo-primary">
                                <Edit className="size-5" />
                            </span>
                            <div className="min-w-0">
                                <p className="text-[10px] font-semibold uppercase tracking-wide text-bo-muted">
                                    {modalConfig.mode === 'add' ? t("Khởi tạo thuộc tính") : t("Chỉnh sửa thuộc tính")}
                                </p>
                                <DialogTitle className="text-base font-semibold text-bo-foreground">
                                    {modalConfig.mode === 'add' ? t("Thêm mới {{loai}}", { loai: TAB_NAMES[activeTab] }) : t("Chỉnh sửa {{loai}}", { loai: TAB_NAMES[activeTab] })}
                                </DialogTitle>
                            </div>
                        </div>
                        <DialogDescription className="sr-only">{t("Biểu mẫu cập nhật thuộc tính")}</DialogDescription>
                    </DialogHeader>

                    <form onSubmit={form.handleSubmit(onSubmit)} className="space-y-4">
                        <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
                            <div className="space-y-1.5">
                                <Label className="text-[10px] font-semibold uppercase tracking-wide text-bo-muted">{t("Mã định danh *")}</Label>
                                <div className="flex gap-2">
                                    <Input
                                        {...form.register("ma")}
                                        className="h-9 border-bo-border bg-bo-surface font-mono font-semibold text-bo-primary focus-visible:border-bo-primary focus-visible:ring-bo-primary/20"
                                        placeholder={t("VD: 42")}
                                    />
                                    {(activeTab === 'color' || activeTab === 'material') && (
                                        <button
                                            type="button"
                                            className="inline-flex size-9 shrink-0 items-center justify-center rounded-md border border-bo-border bg-bo-surface text-bo-muted transition-colors hover:border-bo-primary hover:text-bo-primary"
                                            onClick={() => form.setValue('ma', generateAutoCode())}
                                            title={t("Tạo mã tự động")}
                                        >
                                            <RotateCcw className="size-4" />
                                        </button>
                                    )}
                                </div>
                                <FieldError message={errors.ma?.message} />
                            </div>

                            <div className="space-y-1.5">
                                <Label className="text-[10px] font-semibold uppercase tracking-wide text-bo-muted">{t("Tên hiển thị *")}</Label>
                                <Input
                                    {...form.register("ten")}
                                    className="h-9 border-bo-border bg-bo-surface font-semibold text-bo-foreground focus-visible:border-bo-primary focus-visible:ring-bo-primary/20"
                                    placeholder={t("Nhập tên hiển thị")}
                                />
                                <FieldError message={errors.ten?.message} />
                            </div>
                        </div>

                        {activeTab === 'color' && (
                            <div className="space-y-1.5">
                                <Label className="text-[10px] font-semibold uppercase tracking-wide text-bo-muted">{t("Mã màu HEX *")}</Label>
                                {/* Một field duy nhất cho cả ô chọn màu và ô nhập — hai ô luôn đồng bộ */}
                                <Controller
                                    name="maMauHex"
                                    control={form.control}
                                    render={({ field }) => {
                                        const validHex = normalizeHex(field.value);
                                        return (
                                            <div className="flex items-center gap-3">
                                                <input
                                                    type="color"
                                                    aria-label={t("Chọn màu")}
                                                    value={(validHex || DEFAULT_HEX).toLowerCase()}
                                                    onChange={(e) => field.onChange(e.target.value.toUpperCase())}
                                                    onBlur={field.onBlur}
                                                    className="h-9 w-16 cursor-pointer rounded-md border border-bo-border bg-bo-surface p-1"
                                                />
                                                <Input
                                                    ref={field.ref}
                                                    name={field.name}
                                                    value={field.value ?? ""}
                                                    onChange={(e) => field.onChange(e.target.value)}
                                                    onBlur={() => {
                                                        // Tự chuẩn hoá khi rời ô (VD: "fff" → "#FFFFFF")
                                                        if (validHex && validHex !== field.value) field.onChange(validHex);
                                                        field.onBlur();
                                                    }}
                                                    maxLength={7}
                                                    aria-invalid={!!errors.maMauHex}
                                                    className="h-9 flex-1 border-bo-border bg-bo-surface font-mono uppercase text-bo-foreground focus-visible:border-bo-primary focus-visible:ring-bo-primary/20 aria-invalid:border-bo-danger"
                                                    placeholder="#000000"
                                                />
                                            </div>
                                        );
                                    }}
                                />
                                <FieldError message={errors.maMauHex?.message} />
                            </div>
                        )}

                        {activeTab === 'size' && (
                            <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
                                <div className="space-y-1.5">
                                    <Label className="text-[10px] font-semibold uppercase tracking-wide text-bo-muted">{t("Loại kích cỡ")}</Label>
                                    <Input
                                        {...form.register("loaiSize")}
                                        className="h-9 border-bo-border bg-bo-surface text-bo-foreground focus-visible:border-bo-primary focus-visible:ring-bo-primary/20"
                                        placeholder={t("VD: Số, Chữ")}
                                    />
                                </div>
                                <div className="space-y-1.5">
                                    <Label className="text-[10px] font-semibold uppercase tracking-wide text-bo-muted">{t("Thứ tự ưu tiên")}</Label>
                                    <Input
                                        type="number"
                                        {...form.register("thuTuSapXep")}
                                        className="h-9 border-bo-border bg-bo-surface font-mono text-bo-foreground focus-visible:border-bo-primary focus-visible:ring-bo-primary/20"
                                    />
                                </div>
                            </div>
                        )}

                        {activeTab === 'brand' && (
                            <div className="space-y-1.5">
                                <Label className="text-[10px] font-semibold uppercase tracking-wide text-bo-muted">{t("Trạng thái")}</Label>
                                <Controller
                                    name="trangThai"
                                    control={form.control}
                                    render={({ field }) => (
                                        <Select
                                            value={field.value?.toString()}
                                            onValueChange={(value) => field.onChange(Number(value))}
                                        >
                                            <SelectTrigger className="h-9 w-full border-bo-border bg-bo-surface text-bo-foreground">
                                                <SelectValue placeholder={t("Chọn trạng thái")} />
                                            </SelectTrigger>
                                            <SelectContent position="popper" side="bottom" className="z-50 rounded-lg border border-bo-border bg-bo-surface p-1 shadow-lg">
                                                <SelectItem value="1" className="rounded-md text-sm text-slate-700 focus:bg-slate-100 focus:text-slate-900">{t("Hoạt động")}</SelectItem>
                                                <SelectItem value="0" className="rounded-md text-sm text-slate-700 focus:bg-slate-100 focus:text-slate-900">{t("Ngừng hoạt động")}</SelectItem>
                                            </SelectContent>
                                        </Select>
                                    )}
                                />
                            </div>
                        )}

                        {activeTab === 'brand' && (
                            <div className="space-y-1.5">
                                <Label className="text-[10px] font-semibold uppercase tracking-wide text-bo-muted">{t("Logo (tùy chọn)")}</Label>
                                <div className="rounded-lg border-2 border-dashed border-bo-border bg-bo-surface-subtle p-3">
                                    <input
                                        type="file"
                                        accept="image/*"
                                        onChange={(e) => {
                                            const file = e.target.files?.[0];
                                            if (file) {
                                                setLogoFile(file);
                                                setLogoPreview(URL.createObjectURL(file));
                                            }
                                        }}
                                        className="hidden"
                                        id="brand-logo-input"
                                    />
                                    <label
                                        htmlFor="brand-logo-input"
                                        className="flex cursor-pointer items-center justify-center gap-2 rounded-md border border-bo-border bg-bo-surface p-2 text-sm font-medium text-bo-foreground transition-colors hover:bg-bo-primary-soft hover:text-bo-primary cam-ung:min-h-11"
                                    >
                                        <Upload className="size-4" />
                                        <span>{logoPreview ? t("Đổi logo khác") : t("Chọn ảnh logo")}</span>
                                    </label>
                                    {logoPreview && (
                                        <div className="relative mt-3 inline-block">
                                            <img
                                                src={logoPreview}
                                                alt={t("Xem trước logo")}
                                                className="h-16 w-16 rounded-md border border-bo-border bg-bo-surface object-contain"
                                            />
                                            <button
                                                type="button"
                                                onClick={() => { setLogoFile(null); setLogoPreview(null); }}
                                                aria-label={t("Xóa logo đã chọn")}
                                                className="absolute -right-2 -top-2 rounded-full bg-bo-danger p-1 text-white transition-opacity hover:opacity-90"
                                            >
                                                <X className="size-3" />
                                            </button>
                                        </div>
                                    )}
                                </div>
                            </div>
                        )}

                        {(activeTab === 'material' || activeTab === 'size' || activeTab === 'brand') && (
                            <div className="space-y-1.5">
                                <Label className="text-[10px] font-semibold uppercase tracking-wide text-bo-muted">{t("Mô tả chi tiết")}</Label>
                                <Textarea
                                    {...form.register("moTa")}
                                    rows={3}
                                    className="min-h-[88px] resize-none border-bo-border bg-bo-surface text-bo-foreground focus-visible:border-bo-primary focus-visible:ring-bo-primary/20"
                                    placeholder={t("Nhập mô tả ngắn")}
                                />
                            </div>
                        )}

                        <DialogFooter className="border-t border-bo-border pt-4">
                            <Button
                                type="button"
                                variant="outline"
                                onClick={() => setModalConfig({ ...modalConfig, open: false })}
                                className="border-bo-border bg-bo-surface text-bo-foreground hover:bg-bo-surface-subtle"
                            >
                                {t("Đóng")}
                            </Button>
                            <Button
                                type="submit"
                                className="gap-1.5 bg-bo-primary text-white hover:bg-bo-primary-hover"
                            >
                                <Save className="size-4" />
                                {modalConfig.mode === 'add' ? t("Khởi tạo") : t("Lưu")}
                            </Button>
                        </DialogFooter>
                    </form>
                </DialogContent>
            </Dialog>

            {/* ── View Modal ── */}
            <ViewModal
                viewItem={viewItem}
                activeTab={activeTab}
                onClose={() => setViewItem(null)}
                onEdit={coTheSua ? (item) => handleOpenModal('edit', item) : undefined}
                onLichSu={laQuanTriVien ? (item) => setLichSu({ tab: activeTab, item }) : undefined}
            />

            {/* ── Lịch sử thay đổi một thuộc tính (chỉ quản trị viên) ── */}
            {laQuanTriVien ? (
                <NganKeoLichSu
                    open={Boolean(lichSu)}
                    onOpenChange={(mo) => !mo && setLichSu(null)}
                    tieuDe={lichSu ? t("Lịch sử {{loai}} {{ten}}", { loai: TAB_NAMES[lichSu.tab].toLocaleLowerCase("vi-VN"), ten: tenThuocTinh(lichSu.item) }) : t("Lịch sử thuộc tính")}
                    moTa={t("Thêm, sửa, ngừng / xóa thuộc tính. Mới nhất ở trên.")}
                    tai={() => (lichSu ? layLichSuDanhMuc(LOAI_NHAT_KY[lichSu.tab], lichSu.item.id) : Promise.resolve([]))}
                />
            ) : null}

            {/* ── Delete Modal ── */}
            <ConfirmModal
                isOpen={deleteConfig.open}
                onClose={() => !isDeleting && setDeleteConfig({ open: false, item: null })}
                onConfirm={confirmDelete}
                title={t("Xác nhận xóa")}
                description={
                    <>
                        {t("Bạn có chắc chắn muốn xóa vĩnh viễn {{loai}}", { loai: TAB_LABELS[activeTab] })}{" "}
                        <strong className="font-semibold text-bo-foreground">
                            "{deleteConfig.item?.tenMau || deleteConfig.item?.tenSize || deleteConfig.item?.tenChatLieu || deleteConfig.item?.tenThuongHieu}"
                        </strong>?
                        <span className="mt-1 block text-xs font-medium text-bo-muted">
                            {t("Cẩn trọng: Thao tác này không thể hoàn tác")}
                        </span>
                    </>
                }
                confirmText={t("Xóa dữ liệu")}
                cancelText={t("Hủy bỏ")}
                variant="danger"
                isLoading={isDeleting}
            />
        </PageContainer>
    );
};

/* ══════════════════════════════════════════════════
   SUB-COMPONENTS
══════════════════════════════════════════════════ */
function TileLabel({ icon, label }) {
    return (
        <div className="flex items-center gap-1.5">
            <span className="text-bo-muted">{icon}</span>
            <span className="text-[10px] font-semibold uppercase tracking-wide text-bo-muted">{label}</span>
        </div>
    );
}

function FieldError({ message }) {
    if (!message) return null;
    return <p className="text-xs font-medium text-bo-danger">{message}</p>;
}

function ColorSwatch({ hex, className = "" }) {
    const validHex = normalizeHex(hex);
    if (!validHex) {
        return (
            <span
                title={t("Chưa có mã màu hợp lệ")}
                className={`inline-block shrink-0 rounded-md border border-dashed border-bo-border bg-bo-surface-subtle ${className}`}
            />
        );
    }
    return (
        // data-viz: màu động theo maMauHex
        <span
            title={validHex}
            className={`inline-block shrink-0 rounded-md border border-bo-border ${className}`}
            style={{ backgroundColor: validHex }}
        />
    );
}

function InfoTile({ icon, label, value, mono = false }) {
    return (
        <div className="rounded-lg border border-bo-border bg-bo-surface-subtle p-3">
            <TileLabel icon={icon} label={label} />
            <p className={`mt-1.5 break-words text-sm font-semibold text-bo-foreground ${mono ? 'font-mono' : ''}`}>
                {value}
            </p>
        </div>
    );
}

export default ProductAttributeHub;
