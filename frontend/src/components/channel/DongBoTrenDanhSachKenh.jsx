import { useState } from "react";
import { ChevronDown, ChevronUp, Loader2, RefreshCw } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Popover, PopoverContent, PopoverTrigger } from "@/components/ui/popover";
import { toast } from "@/lib/thongBaoNhanh";
import { cn } from "@/lib/utils";
import { formatDateTime } from "@/utils/dateTime";
import { BangTienDo, VongTienDo } from "./NutDongBoNgay";
import { MAU_CHAM, buocDangChay, dangChayDongBo, dongHoDaChay, ketQuaDongBo, phanTramDongBo } from "./tienDoDongBo";
import { t } from "@/i18n";

/** Cùng kiểu nút Đồng bộ ngay ở trang của sàn; điện thoại cao 44 px. */
const NUT = "h-9 gap-2 rounded-lg border-bo-border bg-white px-3.5 text-bo-foreground hover:bg-bo-surface-subtle max-sm:h-11";
const CHUA_SAN_SANG = t("Chưa tải xong thông tin gian hàng, bấm lại sau giây lát.");

/** Nút "Đồng bộ tất cả" ở góc phải tiêu đề trang Kênh bán hàng; `dongBo` là kết quả của useDongBoTatCa. */
export function NutDongBoTatCa({ dongBo }) {
  const { dangGui, dangChay, soXong, tong, batDau } = dongBo;
  return (
    <Button
      type="button"
      variant="outline"
      aria-busy={dangGui || dangChay || undefined}
      title={dangChay ? t("Đồng bộ vẫn chạy nếu bạn rời trang") : undefined}
      onClick={() => {
        if (!dangGui && !dangChay) void batDau();
      }}
      className={cn(NUT, dangChay && "border-[#b9d5ff] text-bo-primary-strong hover:bg-bo-primary-soft")}
    >
      {dangGui ? (
        <>
          <Loader2 className="size-4 animate-spin" />
          {t("Đang bắt đầu…")}
        </>
      ) : dangChay ? (
        <>
          <Loader2 className="size-4 animate-spin" />
          <span>
            {t("Đang đồng bộ · {{xong}}/{{tong}} kênh", { xong: soXong, tong })}
          </span>
        </>
      ) : (
        <>
          <RefreshCw className="size-4" />
          {t("Đồng bộ tất cả")}
        </>
      )}
    </Button>
  );
}

/**
 * Ô "Lần chạy gần nhất" của một sàn ở trang Kênh bán hàng.
 * - Sàn bị bỏ qua trong đợt Đồng bộ tất cả (đang tạm ngưng tự động): ghi "Đã bỏ qua".
 * - Đợt đang chạy, hoặc đợt tab này đã theo dõi (bấm ở đây hay ở trang của sàn) đã xong: nút nhỏ hiện phần trăm / kết quả;
 *   bấm mở bảng tiến độ của nút Đồng bộ ngay (4 bước, SKU lỗi, Dừng, Đồng bộ lại).
 * - Còn lại: `macDinh` (giờ chạy gần nhất từ số liệu tổng quan).
 * Ô nằm trong dòng bấm được (mở trang của sàn) nên nút và bảng chặn sự kiện bấm lan lên dòng.
 * Điện thoại (thẻ dưới 640 px): nút cao 44 px, không ghi giờ dưới kết quả cho gọn dòng.
 */
export function OTienDoDongBoKenh({ tienDo, tenSan, boQua = false, macDinh, lyDoKhoa = null, onDen }) {
  const { phien, dangChay, dangGui, conLaiMs, cuaTrangNay, danhDauDaXem, sanSang = true, batDau, dung } = tienDo;
  const [mo, setMo] = useState(false);

  if (boQua && !dangChay) {
    return (
      <span className="inline-block text-left">
        <span className="block whitespace-nowrap text-bo-foreground">
          <span aria-hidden="true" className="mr-1.5 inline-block size-2 rounded-full bg-slate-400 align-middle" />
          {t("Đã bỏ qua")}
        </span>
        <span className="block whitespace-nowrap text-[13px] text-bo-muted">{t("Đang tạm ngưng tự động")}</span>
      </span>
    );
  }

  const coKetQua = Boolean(phien?.maPhien) && !dangChayDongBo(phien) && cuaTrangNay;
  if (!dangChay && !coKetQua) return macDinh;

  const pct = phanTramDongBo(phien);
  const buoc = dangChay ? buocDangChay(phien, tenSan) : null;
  const kq = dangChay ? null : ketQuaDongBo(phien);
  const doiMo = (moMoi) => {
    setMo(moMoi);
    if (!moMoi && coKetQua) danhDauDaXem(phien.maPhien);
  };
  const batDauLai = (tuyChon) => {
    if (lyDoKhoa) return;
    if (!sanSang) {
      toast.info(CHUA_SAN_SANG);
      return;
    }
    void batDau(tuyChon);
  };
  const chanLan = (event) => event.stopPropagation();
  const Mui = mo ? ChevronUp : ChevronDown;

  return (
    <Popover open={mo} onOpenChange={doiMo}>
      <PopoverTrigger asChild>
        <button
          type="button"
          onClick={chanLan}
          aria-haspopup="dialog"
          aria-label={dangChay ? (pct == null ? t("Đang đồng bộ, xem tiến độ") : t("Đang đồng bộ {{pct}}%, xem tiến độ", { pct })) : t("Kết quả đồng bộ")}
          className={cn(
            "-mx-1.5 inline-flex max-w-[calc(100%+12px)] gap-1 rounded-md px-1.5 text-left transition-colors hover:bg-[#eef1f5] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-bo-primary/30",
            mo && "bg-[#eef1f5]",
            "-my-1 items-start py-1 max-sm:my-0 max-sm:min-h-11 max-sm:items-center max-sm:py-0",
          )}
        >
          {dangChay ? (
            // Dòng 1: bước máy chủ đang chạy. Dòng 2: số đếm thật của bước (kèm % tính từ chính số đó); bước không có số
            // đếm thì ghi thời gian đã chạy, không tự đặt phần trăm
            <span className="min-w-0">
              <span className="flex min-w-0 items-center gap-1.5 font-medium text-bo-primary-strong">
                <VongTienDo pct={pct} />
                <span className="truncate" title={buoc.ten}>
                  {buoc.ten}
                </span>
              </span>
              <span className="block whitespace-nowrap pl-[22px] text-[13px] tabular-nums text-bo-muted">
                {buoc.dem && pct != null
                  ? t("{{dem}} · {{pct}}%", { dem: buoc.dem, pct })
                  : t("Đã chạy {{thoiGian}}", { thoiGian: dongHoDaChay(phien.daChayMs) })}
              </span>
            </span>
          ) : (
            <span className="min-w-0">
              <span className="block whitespace-nowrap text-bo-foreground">
                <span aria-hidden="true" className={cn("mr-1.5 inline-block size-2 rounded-full align-middle", MAU_CHAM[kq.tone])} />
                {kq.nhan}
              </span>
              <span className="block whitespace-nowrap text-[13px] tabular-nums text-bo-muted max-sm:hidden">
                {formatDateTime(phien.ketThuc, { withYear: false })}
              </span>
            </span>
          )}
          <Mui aria-hidden="true" className="mt-[3px] size-3.5 shrink-0 text-bo-muted max-sm:mt-0" />
        </button>
      </PopoverTrigger>
      <PopoverContent
        align="end"
        sideOffset={6}
        aria-label={t("Tiến độ đồng bộ")}
        onOpenAutoFocus={(e) => e.preventDefault()}
        onClick={chanLan}
        className="w-[376px] max-w-[calc(100vw-32px)] cursor-default rounded-[10px] border-bo-border bg-bo-surface p-0 text-left text-bo-foreground shadow-[0_16px_40px_-12px_rgba(16,24,40,0.28),0_2px_6px_rgba(16,24,40,0.06)]"
      >
        <BangTienDo
          phien={phien}
          pct={pct}
          conLaiMs={conLaiMs}
          tenSan={tenSan}
          onDong={() => doiMo(false)}
          onDung={dung}
          onBatDauLai={() => batDauLai()}
          onEpDayToanBo={() => batDauLai({ epDayToanBo: true })}
          lyDoKhoa={lyDoKhoa}
          dangGui={dangGui}
          onDen={(duongDan) => {
            doiMo(false);
            onDen(duongDan);
          }}
        />
      </PopoverContent>
    </Popover>
  );
}
