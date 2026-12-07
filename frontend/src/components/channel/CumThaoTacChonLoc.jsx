import { useId } from "react";
import { ChevronDown, Ellipsis, Globe, Layers, Loader2, PackageCheck, Power, PowerOff, RefreshCw, Tag, Trash2, X } from "lucide-react";
import { Button } from "@/components/ui/button";
import { DropdownMenu, DropdownMenuContent, DropdownMenuItem, DropdownMenuSeparator, DropdownMenuTrigger } from "@/components/ui/dropdown-menu";
import { toast } from "@/lib/thongBaoNhanh";
import { cn } from "@/lib/utils";
import { formatNumberOrDash } from "@/utils/formatters";
import { t } from "@/i18n";

const MUC_MENU = "cursor-pointer items-start gap-2.5 rounded-md px-2.5 py-2 text-sm text-slate-700 focus:bg-slate-100 focus:text-slate-900";
const NUT_VIEN = "h-9 gap-1.5 rounded-lg border-bo-border bg-white px-2.5 text-bo-foreground shadow-none hover:bg-bo-surface-subtle max-sm:h-11";
const NUT_CHINH_CONG = "h-9 gap-2 rounded-lg bg-bo-primary px-3.5 text-white shadow-none hover:bg-bo-primary-hover max-sm:h-11";

/**
 * Cụm thao tác ngữ cảnh dùng chung cho Header đầu trang và Sticky Floating Pill ở đáy màn hình
 * khi người dùng đã tick chọn từ 1 SKU trở lên (PA-B: thay thế thanh bulk bar xám cũ trên bảng).
 *
 * - Khi `lyDoKhoaSan` khác null (hết hạn ủy quyền / shop bị khóa): các thao tác gọi API sàn nhận
 *   `aria-disabled` + mô tả lý do, trong khi thao tác nội bộ thuần DB (Ngừng đồng bộ, Hủy liên kết, Bỏ chọn)
 *   vẫn hoạt động bình thường.
 */
export default function CumThaoTacChonLoc({
  soDaChon = 0,
  soDangBat = 0,
  soDangNgung = 0,
  tenSan,
  dangXuLy = false,
  khoaBang = false,
  lyDoKhoaSan = null,
  onBoChon,
  onBatDongBo,
  onNgungDongBo,
  onHuyLienKet,
  onDongBoToanGianHang,
  onDayChon,
  gon = false,
}) {
  const idLyDo = useId();
  const khoaSan = khoaBang || Boolean(lyDoKhoaSan);
  const coTheBat = !khoaBang && soDangNgung > 0;
  const coTheNgung = !khoaBang && soDangBat > 0;
  const tenPhamViChinh = (
    <span className="truncate">
      {t("Đồng bộ {{so}} SKU", { so: formatNumberOrDash(soDaChon), count: soDaChon })}
    </span>
  );

  const phamViItems = [
    {
      phamVi: "TON",
      nhan: t("Đẩy tồn ngay"),
      moTa: t("Cập nhật nhanh số tồn khả dụng cho các SKU đang bật đồng bộ."),
      Icon: RefreshCw,
    },
    {
      phamVi: "GIA",
      nhan: t("Cập nhật giá bán"),
      moTa: t("Đẩy giá bán FCentric sang {{ten}}, không chạm thông tin mô tả.", { ten: tenSan }),
      Icon: Tag,
    },
    {
      phamVi: "THONG_TIN_ANH",
      nhan: t("Cập nhật thông tin và ảnh"),
      moTa: t("Cập nhật tên, mô tả và hình ảnh sản phẩm cha chứa SKU đã chọn."),
      Icon: PackageCheck,
    },
    {
      phamVi: "TRON_BO",
      nhan: t("Đồng bộ trọn bộ"),
      moTa: t("Đẩy cả thông tin, hình ảnh, giá bán và tồn kho theo thứ tự an toàn."),
      Icon: Layers,
    },
  ];

  return (
    <div className={cn("flex max-w-full flex-wrap items-center gap-2", gon && "justify-center")}>
      {/* Badge đếm số SKU đang chọn trên trang + nút Bỏ chọn nhanh */}
      <div
        title={t("{{so}} SKU đã chọn trên trang này", { so: formatNumberOrDash(soDaChon), count: soDaChon })}
        className="inline-flex h-9 items-center gap-1 rounded-lg border border-blue-200 bg-bo-primary-soft pl-2.5 pr-1 text-sm font-medium text-bo-primary-strong max-sm:h-11"
      >
        <span className="tabular-nums whitespace-nowrap">
          {gon
            ? t("{{so}} đã chọn", { so: formatNumberOrDash(soDaChon) })
            : t("{{so}} SKU đã chọn", { so: formatNumberOrDash(soDaChon), count: soDaChon })}
        </span>
        <button
          type="button"
          disabled={khoaBang}
          onClick={onBoChon}
          aria-label={t("Bỏ chọn")}
          title={t("Bỏ chọn")}
          className="grid size-7 shrink-0 place-items-center rounded-md text-bo-primary-strong/80 transition-colors hover:bg-blue-200/60 hover:text-bo-primary-strong focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-bo-primary/30 max-sm:size-9"
        >
          <X className="size-3.5" aria-hidden="true" />
        </button>
      </div>

      {/* Menu ⋯ ngữ cảnh cho nhóm SKU đã chọn + lối thoát đồng bộ toàn gian hàng */}
      <DropdownMenu modal={false}>
        <DropdownMenuTrigger asChild>
          <Button
            type="button"
            variant="outline"
            size="icon"
            disabled={khoaBang}
            aria-label={t("Thao tác khác")}
            title={t("Thao tác khác")}
            className={cn(NUT_VIEN, "w-9 px-0 max-sm:w-11")}
          >
            <Ellipsis className="size-4" aria-hidden="true" />
          </Button>
        </DropdownMenuTrigger>
        <DropdownMenuContent
          align="end"
          className="z-50 w-[300px] max-w-[calc(100vw-32px)] rounded-lg border border-bo-border bg-bo-surface p-1 shadow-lg"
        >
          <DropdownMenuItem disabled={!coTheBat} onSelect={onBatDongBo} className={MUC_MENU}>
            <Power className="mt-0.5 size-4 text-slate-400" aria-hidden="true" />
            <span className="flex min-w-0 flex-col gap-0.5">
              <span className="font-medium text-bo-foreground">{t("Bật đồng bộ")}</span>
              <span className="text-xs leading-4 text-bo-muted">
                {soDangNgung > 0
                  ? t("Bật lại cho {{so}} SKU đang ngừng.", { so: formatNumberOrDash(soDangNgung), count: soDangNgung })
                  : t("Các SKU đã chọn đều đang bật đồng bộ.")}
              </span>
            </span>
          </DropdownMenuItem>
          <DropdownMenuItem disabled={!coTheNgung} onSelect={onNgungDongBo} className={MUC_MENU}>
            <PowerOff className="mt-0.5 size-4 text-slate-400" aria-hidden="true" />
            <span className="flex min-w-0 flex-col gap-0.5">
              <span className="font-medium text-bo-foreground">{t("Ngừng đồng bộ", { context: "nut" })}</span>
              <span className="text-xs leading-4 text-bo-muted">
                {soDangBat > 0
                  ? t("Tạm dừng đẩy tồn {{so}} SKU đang bật.", { so: formatNumberOrDash(soDangBat), count: soDangBat })
                  : t("Các SKU đã chọn đều đang ngừng đồng bộ.")}
              </span>
            </span>
          </DropdownMenuItem>
          <DropdownMenuItem
            disabled={khoaBang}
            onSelect={onHuyLienKet}
            className="cursor-pointer items-start gap-2.5 rounded-md px-2.5 py-2 text-sm text-bo-danger focus:bg-red-50 focus:text-red-700"
          >
            <Trash2 className="mt-0.5 size-4 shrink-0" aria-hidden="true" />
            <span className="flex min-w-0 flex-col gap-0.5">
              <span className="font-medium">{t("Hủy liên kết")}</span>
              <span className="text-xs leading-4 text-bo-muted">{t("Gỡ các SKU đã chọn khỏi bảng liên kết của gian hàng.")}</span>
            </span>
          </DropdownMenuItem>
          {onDongBoToanGianHang ? (
            <>
              <DropdownMenuSeparator className="bg-bo-border" />
              <DropdownMenuItem
                disabled={khoaSan}
                onSelect={() => {
                  if (lyDoKhoaSan) {
                    toast.info(lyDoKhoaSan);
                    return;
                  }
                  onDongBoToanGianHang();
                }}
                className={MUC_MENU}
              >
                <Globe className="mt-0.5 size-4 text-slate-400" aria-hidden="true" />
                <span className="flex min-w-0 flex-col gap-0.5">
                  <span className="font-medium text-bo-foreground">{t("Đồng bộ toàn gian hàng")}</span>
                  <span className="text-xs leading-4 text-bo-muted">{t("Bỏ chọn SKU và chạy đợt đồng bộ cả {{ten}}.", { ten: tenSan })}</span>
                </span>
              </DropdownMenuItem>
            </>
          ) : null}
        </DropdownMenuContent>
      </DropdownMenu>

      {/* Nút chính chọn phạm vi đồng bộ (3 cấp: Tồn / Giá / Thông tin & ảnh / Trọn bộ) */}
      <DropdownMenu modal={false}>
        <DropdownMenuTrigger asChild>
          <span title={lyDoKhoaSan ?? undefined} className="inline-flex">
            <Button
              type="button"
              disabled={khoaBang}
              aria-disabled={khoaSan || undefined}
              aria-describedby={lyDoKhoaSan ? idLyDo : undefined}
              className={cn(NUT_CHINH_CONG, khoaSan && !khoaBang && "opacity-60 hover:bg-bo-primary")}
            >
              {dangXuLy ? <Loader2 className="size-4 animate-spin" aria-hidden="true" /> : <RefreshCw className="size-4" aria-hidden="true" />}
              {tenPhamViChinh}
              <ChevronDown className="size-3.5 opacity-85" aria-hidden="true" />
            </Button>
          </span>
        </DropdownMenuTrigger>
        <DropdownMenuContent
          align="end"
          aria-describedby={lyDoKhoaSan ? idLyDo : undefined}
          className="z-50 w-[330px] max-w-[calc(100vw-32px)] rounded-lg border border-bo-border bg-bo-surface p-1 shadow-lg"
        >
          {phamViItems.map((muc) => (
            <DropdownMenuItem
              key={muc.phamVi}
              disabled={khoaSan}
              onSelect={() => {
                if (lyDoKhoaSan) {
                  toast.info(lyDoKhoaSan);
                  return;
                }
                onDayChon(muc.phamVi);
              }}
              className={MUC_MENU}
            >
              <muc.Icon className="mt-0.5 size-4 shrink-0 text-slate-500" aria-hidden="true" />
              <span className="flex min-w-0 flex-col gap-0.5">
                <span className="font-medium text-bo-foreground">{muc.nhan}</span>
                <span className="text-xs leading-4 text-bo-muted">{muc.moTa}</span>
              </span>
            </DropdownMenuItem>
          ))}
          {lyDoKhoaSan ? (
            <div id={idLyDo} className="px-2.5 pb-1.5 pt-1 text-xs leading-4 text-bo-warning">
              {lyDoKhoaSan}
            </div>
          ) : null}
        </DropdownMenuContent>
      </DropdownMenu>
    </div>
  );
}
