import { useCallback, useEffect, useRef, useState } from "react";
import { Link, useNavigate } from "react-router-dom";
import { PackageSearch, Plus, SearchX, UserPlus } from "lucide-react";
import { toast } from "@/lib/thongBaoNhanh";

import PageContainer from "@/components/backoffice/PageContainer";
import KhoLamViecSelect from "@/components/shared/KhoLamViecSelect";
import ListPageHeader from "@/components/shared/ListPageHeader";
import ListToolbar from "@/components/shared/ListToolbar";
import SearchInput from "@/components/shared/SearchInput";
import StatusTabs from "@/components/shared/StatusTabs";
import TableShell from "@/components/shared/TableShell";
import TablePagination from "@/components/shared/TablePagination";
import { RowActionButton, RowActionSlot, RowActions } from "@/components/shared/RowActions";
import StatusBadge from "@/components/shared/StatusBadge";
import EmptyState from "@/components/shared/EmptyState";
import ErrorState from "@/components/shared/ErrorState";
import LoadingState from "@/components/shared/LoadingState";
import MockModeNotice from "@/components/shared/MockModeNotice";
import PickProgress from "@/components/outbound/PickProgress";
import AssignPickerDialog from "@/components/outbound/AssignPickerDialog";
import { LOC_LOAI_PHIEU_NHAT, nguonPhieuNhat } from "@/components/outbound/phieu-nhat/tinhPhieuNhat";
import FilterSelect from "@/components/shared/FilterSelect";
import { Button } from "@/components/ui/button";
import useDemTheoTrangThai from "@/hooks/useDemTheoTrangThai";
import useTabTrenUrl from "@/hooks/useTabTrenUrl";
import useTaiLaiDanhSach from "@/hooks/useTaiLaiDanhSach";
import { trangCuoiNeuVuot } from "@/lib/tinhTaiLai";
import { nhatHangService, isPickListMock } from "@/services/nhatHangService";
import {
    PICK_LIST_EDITABLE, PICK_LIST_TABS, getPickListStatus,
} from "@/constants/outbound";
import { SO_DONG_MAC_DINH } from "@/constants/phanTrang";
import { formatDateTime, formatNumber } from "@/utils/formatters";
import { getApiErrorMessage } from "@/utils/apiError";
import { hasAnyRole, ROLES } from "@/utils/roles";
import { t } from "@/i18n";

const TH_CLASS = "h-10 px-3 text-[11px] font-semibold uppercase tracking-wide text-bo-muted whitespace-nowrap";
// loai: "" (tất cả) | BAN_HANG | CHUYEN_KHO — phiếu nhặt của phiếu chuyển kho vào danh sách khi duyệt phiếu chuyển
const DEFAULT_FILTERS = { keyword: "", loai: "", page: 0, size: SO_DONG_MAC_DINH };

// Tab trạng thái (bố cục A+G) — mã tab nằm trên URL ?trangThai=
const TAB_MAS = PICK_LIST_TABS.map((tab) => tab.ma);
const TAB_MAC_DINH = "tat-ca";

/** Kho làm việc hiện tại (KhoLamViecSelect ghi vào localStorage, apiClient gửi kèm header kho_id). */
const docKhoLamViec = () => Number(window.localStorage.getItem("selected_kho_id")) || undefined;

/** Tham số gửi API dùng chung cho danh sách và số trên tab (R1, R2): chỉ khác trạng thái và trang. */
const buildParams = ({ khoId, keyword, loai, trangThai, page, size }) => ({
    khoId,
    trangThai: trangThai || undefined,
    loai: loai || undefined,
    searchText: keyword.trim() || undefined,
    page,
    size,
});

export default function PickListList() {
    const navigate = useNavigate();
    // Quản lý kho / quản trị viên phân công (lại) được; nhân viên kho chỉ tự nhận phiếu chưa có người nhặt
    const laQuanLy = hasAnyRole([ROLES.QUAN_TRI_VIEN, ROLES.QUAN_LY_KHO]);
    const [tab, setTab] = useTabTrenUrl(TAB_MAS, TAB_MAC_DINH);
    const tabTrangThai = PICK_LIST_TABS.find((muc) => muc.ma === tab)?.trangThai ?? null;
    const [khoId, setKhoId] = useState(docKhoLamViec);
    const [filters, setFilters] = useState(DEFAULT_FILTERS);
    const [searchText, setSearchText] = useState("");
    const [data, setData] = useState([]);
    const [total, setTotal] = useState(0);
    const [loading, setLoading] = useState(true);
    const [loadError, setLoadError] = useState(false);
    const requestIdRef = useRef(0);
    const [assignTarget, setAssignTarget] = useState(null);

    useEffect(() => {
        const timer = window.setTimeout(() => {
            setFilters((prev) => (prev.keyword === searchText ? prev : { ...prev, keyword: searchText, page: 0 }));
        }, 300);
        return () => window.clearTimeout(timer);
    }, [searchText]);

    // silent: tải lại ngầm (nút ⟳ / quay lại tab) — giữ bảng đang xem; lỗi thì ném ra cho chân bảng báo
    const fetchData = useCallback(async ({ silent = false } = {}) => {
        // Đổi tab / kho / từ khóa liên tiếp: chỉ nhận kết quả của yêu cầu mới nhất
        const requestId = ++requestIdRef.current;
        if (!silent) {
            setLoading(true);
            setLoadError(false);
        }
        try {
            const res = await nhatHangService.getPickLists(buildParams({
                khoId,
                keyword: filters.keyword,
                loai: filters.loai,
                trangThai: tabTrangThai,
                page: filters.page,
                size: filters.size,
            }));
            if (requestId !== requestIdRef.current) return;
            // Trang đang xem vượt số trang thật (vd. dòng cuối vừa được xử lý ở nơi khác) → lùi về trang cuối còn dữ liệu
            const trangCuoi = trangCuoiNeuVuot({ trang: filters.page, kichThuoc: filters.size, soDong: res?.content?.length ?? 0, tong: res?.totalElements });
            if (trangCuoi != null) {
                setFilters((p) => ({ ...p, page: trangCuoi }));
                return;
            }
            setData(res?.content ?? []);
            setTotal(res?.totalElements ?? 0);
            setLoadError(false);
        } catch (error) {
            if (requestId !== requestIdRef.current) return;
            if (silent) throw error;
            // Không giữ dòng + tổng số của lần tải trước (R9). Giữ lỗi để ô lỗi phân biệt 403 (không có quyền: không
            // "Thử lại", không thông báo nhanh)
            setData([]);
            setTotal(0);
            setLoadError(error);
            if (error?.response?.status !== 403) toast.error(getApiErrorMessage(error, t("Không tải được danh sách phiếu nhặt hàng")));
        } finally {
            if (requestId === requestIdRef.current) setLoading(false);
        }
    }, [khoId, filters, tabTrangThai]);

    useEffect(() => {
        queueMicrotask(() => fetchData());
    }, [fetchData]);

    // ── Số trên tab: cùng kho làm việc + từ khóa, chỉ thay trạng thái (R1) ──
    const tabCounts = useDemTheoTrangThai(
        TAB_MAS,
        async (ma) => {
            const res = await nhatHangService.getPickLists(buildParams({
                khoId,
                keyword: filters.keyword,
                loai: filters.loai,
                trangThai: PICK_LIST_TABS.find((muc) => muc.ma === ma)?.trangThai,
                page: 0,
                size: 1,
            }));
            return res?.totalElements ?? 0;
        },
        `${khoId ?? ""}|${filters.keyword.trim()}|${filters.loai}`
    );

    // Đổi tab: ghi lên URL và về trang đầu
    const changeTab = (value) => {
        setTab(value);
        setFilters((prev) => (prev.page === 0 ? prev : { ...prev, page: 0 }));
    };

    // Đổi kho làm việc: danh sách + số trên tab tải lại theo kho mới, về trang đầu
    const handleDoiKho = (id) => {
        setKhoId(id || undefined);
        setFilters((prev) => ({ ...prev, page: 0 }));
    };

    // "Xóa lọc": bỏ từ khóa và loại phiếu, giữ tab và kho làm việc
    const clearFilters = () => {
        setSearchText("");
        setFilters((prev) => ({ ...prev, keyword: "", loai: "", page: 0 }));
    };

    const doiLoai = (loai) => setFilters((prev) => (prev.loai === loai ? prev : { ...prev, loai, page: 0 }));

    const handleRefresh = () => {
        fetchData();
        tabCounts.reload();
    };

    // Nút ⟳ ở chân bảng + tự tải lại khi quay lại tab: phân công và tiến độ nhặt do nhân viên kho khác cập nhật
    const capNhat = useTaiLaiDanhSach({
        duLieu: data,
        taiNgam: () => {
            tabCounts.reload();
            return fetchData({ silent: true });
        },
        bat: !loading,
    });

    const handleAssigned = (dto) => {
        if (!dto) return;
        setData((prev) => prev.map((row) => (row.id === dto.id ? { ...row, ...dto } : row)));
        tabCounts.reload();
    };

    const hasFilter = Boolean(searchText.trim() || filters.keyword.trim() || filters.loai);
    const dangTimKiem = Boolean(filters.keyword.trim() || filters.loai);

    // Số chỉ hiện khi đếm xong và danh sách không lỗi (R9); số 0 tự ẩn trong StatusTabs
    const statusTabs = PICK_LIST_TABS.map((muc) => ({
        value: muc.ma,
        label: t(muc.label),
        count: loadError ? null : tabCounts.counts[muc.ma],
    }));
    const emptyTabLabel = t(PICK_LIST_TABS.find((muc) => muc.ma === tab)?.label);

    return (
        <PageContainer fill className="space-y-4">
            <ListPageHeader
                actions={
                    <Link to="/goods-issues/pending-orders">
                        <Button className="h-9 gap-2 bg-bo-primary text-white hover:bg-bo-primary-hover">
                            <Plus className="size-4" />
                            {t("Tạo phiếu nhặt hàng")}
                        </Button>
                    </Link>
                }
            />

            <MockModeNotice show={isPickListMock} />

            {/* ══ BẢNG ══ */}
            <TableShell
                fill
                toolbar={
                    <ListToolbar
                        tabs={
                            <StatusTabs
                                label={t("Lọc phiếu nhặt hàng theo trạng thái")}
                                tabs={statusTabs}
                                value={tab}
                                onChange={changeTab}
                            />
                        }
                        hasFilter={hasFilter}
                        onClear={clearFilters}
                    >
                        <KhoLamViecSelect onChange={handleDoiKho} />
                        {/* Thứ tự chung: kho đang xem → ô tìm → ô lọc khác; dấu × chỉ xóa chữ tìm, giữ loại phiếu */}
                        <SearchInput
                            placeholder={t("Mã phiếu, người nhặt")}
                            label={t("Tìm phiếu nhặt hàng")}
                            value={searchText}
                            onChange={(event) => setSearchText(event.target.value)}
                            onClear={() => setSearchText("")}
                            className="sm:w-[300px]"
                        />
                        <FilterSelect
                            label={t("Loại phiếu nhặt")}
                            value={filters.loai}
                            options={LOC_LOAI_PHIEU_NHAT}
                            onChange={doiLoai}
                            onClear={() => doiLoai("")}
                            clearLabel={t("Bỏ lọc loại phiếu")}
                            className="sm:w-[180px]"
                        />
                    </ListToolbar>
                }
                footer={
                    !loading && !loadError ? (
                        <TablePagination
                            page={filters.page}
                            size={filters.size}
                            total={total}
                            onPageChange={(page) => setFilters((prev) => ({ ...prev, page }))}
                            onSizeChange={(size) => setFilters((prev) => ({ ...prev, size, page: 0 }))}
                            capNhat={capNhat}
                        />
                    ) : null
                }
            >
                {loading ? (
                    <LoadingState className="min-h-64" label={t("Đang tải danh sách phiếu nhặt hàng")} />
                ) : loadError ? (
                    <ErrorState
                        description={t("Không thể tải danh sách phiếu nhặt hàng. Vui lòng thử lại.")}
                        error={loadError}
                        onRetry={handleRefresh}
                    />
                ) : data.length === 0 ? (
                    dangTimKiem ? (
                        <EmptyState
                            icon={SearchX}
                            title={t("Không tìm thấy phiếu nhặt hàng phù hợp")}
                            description={filters.loai ? t("Thử đổi từ khóa hoặc loại phiếu.") : t("Thử đổi từ khóa tìm kiếm.")}
                            action={
                                <Button variant="outline" onClick={clearFilters} className="border-bo-border bg-bo-surface text-bo-foreground hover:bg-bo-surface-subtle">
                                    {t("Xóa lọc")}
                                </Button>
                            }
                        />
                    ) : tab !== TAB_MAC_DINH ? (
                        <EmptyState
                            icon={PackageSearch}
                            title={t("Không có phiếu nhặt hàng nào ở trạng thái \"{{emptyTabLabel}}\"", { emptyTabLabel })}
                            description={t("Chọn tab Tất cả để xem mọi phiếu nhặt hàng của kho đang chọn.")}
                            action={
                                <Button variant="outline" onClick={() => changeTab(TAB_MAC_DINH)} className="border-bo-border bg-bo-surface text-bo-foreground hover:bg-bo-surface-subtle">
                                    {t("Xem tất cả")}
                                </Button>
                            }
                        />
                    ) : (
                        <EmptyState
                            icon={PackageSearch}
                            title={t("Chưa có phiếu nhặt hàng")}
                            description={t("Chọn đơn ở màn Đơn chờ nhặt hàng để gom thành phiếu nhặt hàng đầu tiên.")}
                            action={
                                <Link to="/goods-issues/pending-orders" className="text-sm font-medium text-bo-primary hover:underline">
                                    {t("Đến Đơn chờ nhặt hàng")}
                                </Link>
                            }
                        />
                    )
                ) : (
                    <>
                    {/* Điện thoại: mỗi phiếu một thẻ, chạm thẻ mở phiếu; Nhận việc / Phân công ở chân thẻ */}
                    <ul className="divide-y divide-bo-border md:hidden">
                        {data.map((row) => {
                            const status = getPickListStatus(row.trangThai);
                            const canAssign = PICK_LIST_EDITABLE.includes(row.trangThai) && (laQuanLy || !row.nguoiNhatId);
                            const nguon = nguonPhieuNhat(row);
                            return (
                                <li key={row.id}>
                                    <Link to={`/goods-issues/pick-lists/${row.id}`} className="block px-4 pb-2 pt-3 active:bg-bo-surface-subtle">
                                        <span className="flex items-center justify-between gap-3">
                                            <span className="min-w-0 truncate font-mono text-[15px] font-semibold text-bo-primary">{row.maPickList}</span>
                                            <StatusBadge quyTrinh="phieuNhat" label={status.label} />
                                        </span>
                                        <span className="mt-1 flex min-w-0 items-center gap-2 text-sm text-bo-foreground">
                                            {nguon.chuyenKho ? (
                                                <span className="inline-flex shrink-0 rounded-md bg-bo-surface-subtle px-1.5 py-0.5 text-xs font-semibold ring-1 ring-inset ring-bo-border">
                                                    {nguon.nhan}
                                                </span>
                                            ) : (
                                                <span className="shrink-0 font-semibold">{nguon.nhan}</span>
                                            )}
                                            {nguon.phu ? <span className="min-w-0 truncate text-bo-muted">{nguon.phu}</span> : null}
                                        </span>
                                        {row.tongSoLuongCanNhat ? (
                                            <span className="mt-2 block">
                                                <PickProgress
                                                    compact
                                                    daQuet={row.tongSoLuongDaQuet}
                                                    canNhat={row.tongSoLuongCanNhat}
                                                    percent={row.phanTramHoanThanh}
                                                />
                                            </span>
                                        ) : null}
                                    </Link>
                                    {/* Người nhặt và ngày tạo hai dòng (36px, vừa nút 44px bên cạnh): một dòng bị nút Nhận việc cắt mất ngày */}
                                    <div className="flex min-h-9 items-center justify-between gap-3 px-4 pb-2.5">
                                        <span className="min-w-0 text-[13px] leading-[18px] text-bo-muted">
                                            {row.tenNguoiNhat ? (
                                                <span className="block truncate font-medium text-bo-foreground">{row.tenNguoiNhat}</span>
                                            ) : (
                                                <span className="block truncate font-medium text-bo-warning">{t("Chưa phân công")}</span>
                                            )}
                                            <span className="block truncate">{formatDateTime(row.ngayTao)}</span>
                                        </span>
                                        {canAssign ? (
                                            <Button
                                                type="button"
                                                variant="outline"
                                                onClick={() => setAssignTarget(row)}
                                                className="h-9 shrink-0 gap-1.5 border-bo-input-border bg-bo-surface px-3 text-sm font-medium text-bo-foreground"
                                            >
                                                <UserPlus className="size-4" aria-hidden="true" />
                                                {!laQuanLy ? t("Nhận việc") : row.nguoiNhatId ? t("Phân công lại") : t("Phân công")}
                                            </Button>
                                        ) : null}
                                    </div>
                                </li>
                            );
                        })}
                    </ul>
                    {/* Máy tính bảng dọc (cảm ứng): bỏ cột SKU, Ngày tạo, Thao tác để bảng vừa khung, không vuốt ngang;
                        Nhận việc / Phân công chuyển xuống dưới tên người nhặt (Xem chi tiết = chạm dòng) */}
                    <table className="w-full min-w-[1040px] text-sm max-md:hidden cam-ung:max-lg:min-w-0">
                        <thead className="sticky top-0 z-10">
                            <tr className="border-b border-bo-border bg-bo-surface-subtle">
                                <th className={`${TH_CLASS} text-left`}>{t("Mã phiếu nhặt hàng")}</th>
                                <th className={`${TH_CLASS} text-left`}>{t("Đơn / phiếu chuyển")}</th>
                                <th className={`${TH_CLASS} text-right tabular-nums cam-ung:max-lg:hidden`}>SKU</th>
                                <th className={`${TH_CLASS} w-[220px] text-left cam-ung:max-lg:w-[150px]`}>{t("Tiến độ")}</th>
                                <th className={`${TH_CLASS} text-left`}>{t("Người nhặt")}</th>
                                <th className={`${TH_CLASS} text-left cam-ung:max-lg:hidden`}>{t("Ngày tạo")}</th>
                                <th className={`${TH_CLASS} text-left`}>{t("Trạng thái")}</th>
                                <th className={`${TH_CLASS} w-20 text-center cam-ung:max-lg:hidden`}>{t("Thao tác")}</th>
                            </tr>
                        </thead>
                        <tbody className="divide-y divide-bo-border">
                            {data.map((row) => {
                                const status = getPickListStatus(row.trangThai);
                                const canAssign = PICK_LIST_EDITABLE.includes(row.trangThai) && (laQuanLy || !row.nguoiNhatId);
                                const nguon = nguonPhieuNhat(row);
                                return (
                                    <tr
                                        key={row.id}
                                        onClick={() => navigate(`/goods-issues/pick-lists/${row.id}`)}
                                        className="cursor-pointer transition-colors hover:bg-bo-surface-subtle"
                                    >
                                        <td className="px-3 py-3">
                                            <Link
                                                to={`/goods-issues/pick-lists/${row.id}`}
                                                onClick={(event) => event.stopPropagation()}
                                                className="font-mono font-semibold text-bo-primary hover:underline"
                                            >
                                                {row.maPickList}
                                            </Link>
                                            {row.ghiChu ? (
                                                <span className="mt-0.5 block max-w-[220px] truncate text-xs text-bo-muted cam-ung:max-lg:max-w-[150px]">{row.ghiChu}</span>
                                            ) : null}
                                            <span className="mt-0.5 hidden text-xs text-bo-muted cam-ung:max-lg:block">{formatDateTime(row.ngayTao)}</span>
                                        </td>
                                        <td className="px-3 py-3">
                                            {nguon.chuyenKho ? (
                                                <span className="inline-flex rounded-md bg-bo-surface-subtle px-1.5 py-0.5 text-xs font-semibold text-bo-foreground ring-1 ring-inset ring-bo-border">
                                                    {nguon.nhan}
                                                </span>
                                            ) : (
                                                <span className="font-semibold text-bo-foreground">{nguon.nhan}</span>
                                            )}
                                            {nguon.phu ? (
                                                <span className="mt-0.5 block max-w-[240px] truncate text-xs text-bo-muted cam-ung:max-lg:max-w-[160px]" title={nguon.title}>
                                                    {nguon.phu}
                                                </span>
                                            ) : null}
                                        </td>
                                        <td className="px-3 py-3 text-right tabular-nums cam-ung:max-lg:hidden">
                                            {row.tongSku == null ? (
                                                <span className="text-bo-muted">—</span>
                                            ) : (
                                                <span className="font-semibold text-bo-foreground">{formatNumber(row.tongSku)}</span>
                                            )}
                                        </td>
                                        <td className="px-3 py-3">
                                            <PickProgress
                                                compact
                                                daQuet={row.tongSoLuongDaQuet}
                                                canNhat={row.tongSoLuongCanNhat}
                                                percent={row.phanTramHoanThanh}
                                            />
                                        </td>
                                        <td className="px-3 py-3">
                                            {row.tenNguoiNhat ? (
                                                <span className="font-semibold text-bo-foreground">{row.tenNguoiNhat}</span>
                                            ) : (
                                                <span className="text-xs italic text-bo-muted">{t("Chưa phân công")}</span>
                                            )}
                                            {canAssign ? (
                                                <Button
                                                    type="button"
                                                    variant="outline"
                                                    onClick={(e) => {
                                                        e.stopPropagation();
                                                        setAssignTarget(row);
                                                    }}
                                                    className="mt-1.5 hidden h-9 gap-1.5 border-bo-input-border bg-bo-surface px-3 text-sm font-medium text-bo-foreground cam-ung:max-lg:inline-flex"
                                                >
                                                    <UserPlus className="size-4" aria-hidden="true" />
                                                    {!laQuanLy ? t("Nhận việc") : row.nguoiNhatId ? t("Phân công lại") : t("Phân công")}
                                                </Button>
                                            ) : null}
                                        </td>
                                        <td className="whitespace-nowrap px-3 py-3 text-xs text-bo-muted cam-ung:max-lg:hidden">
                                            {formatDateTime(row.ngayTao)}
                                        </td>
                                        <td className="px-3 py-3">
                                            <StatusBadge quyTrinh="phieuNhat" label={status.label} />
                                        </td>
                                        <td className="px-3 py-3 text-center cam-ung:max-lg:hidden">
                                            <RowActions>
                                                {/* Bấm dòng hoặc mã phiếu để xem; phiếu không phân công được thì giữ ô trống cho thẳng hàng */}
                                                {canAssign ? (
                                                    <RowActionButton
                                                        icon={UserPlus}
                                                        label={!laQuanLy ? t("Nhận việc") : row.nguoiNhatId ? t("Phân công lại") : t("Phân công")}
                                                        onClick={() => setAssignTarget(row)}
                                                    />
                                                ) : (
                                                    <RowActionSlot />
                                                )}
                                            </RowActions>
                                        </td>
                                    </tr>
                                );
                            })}
                        </tbody>
                    </table>
                    </>
                )}
            </TableShell>

            <AssignPickerDialog
                open={Boolean(assignTarget)}
                onOpenChange={(open) => !open && setAssignTarget(null)}
                pickList={assignTarget}
                onAssigned={handleAssigned}
            />
        </PageContainer>
    );
}
