import { useState } from "react";
import { Info, RefreshCw } from "lucide-react";
import { Popover, PopoverContent, PopoverTrigger } from "@/components/ui/popover";
import { formatCurrency } from "@/utils/formatters";
import { t } from "@/i18n";
import { cn } from "@/lib/utils";

function DongChiTiet({ nhan, soTien, nhanManh = false, mauTien, hienKhiKhong = false }) {
  if (soTien == null || (!hienKhiKhong && Number(soTien) === 0)) return null;
  const giaTri = Number(soTien);
  const chu = giaTri < 0 ? `-${formatCurrency(Math.abs(giaTri))}` : formatCurrency(giaTri);
  return (
    <div className={cn("flex items-baseline justify-between gap-3 py-0.5", nhanManh && "font-semibold text-bo-heading")}>
      <span className={cn("text-bo-muted", nhanManh && "text-bo-heading")}>{nhan}</span>
      <span className={cn("tabular-nums", mauTien || (giaTri < 0 ? "text-bo-danger" : "text-bo-foreground"))}>{chu}</span>
    </div>
  );
}

/**
 * Nút biểu tượng (i) và popover giải thích chi tiết doanh thu thực nhận của đơn hàng từ sàn TMĐT.
 * Không render cho vai trò kho (được kiểm soát ở nơi gọi và ở backend).
 */
export default function GoiYThucNhanSan({ tenKenh, taiChinh, daHuy = false, onLamMoi, dangLamMoi = false }) {
  const [mo, setMo] = useState(false);
  const daQuyetToan = !daHuy && taiChinh?.trangThaiQuyetToan === "DA_QUYET_TOAN";
  const laUocTinhSan = !daHuy && taiChinh?.trangThaiQuyetToan === "UOC_TINH_SAN";
  const dsPhuPhi = Array.isArray(taiChinh?.danhSachPhuPhi) ? taiChinh.danhSachPhuPhi : [];
  const dsThue = Array.isArray(taiChinh?.danhSachThue) ? taiChinh.danhSachThue : [];

  return (
    <Popover open={mo} onOpenChange={setMo}>
      <PopoverTrigger asChild>
        <button
          type="button"
          aria-label={t("Xem chi tiết doanh thu thực nhận")}
          className="inline-flex h-5 w-5 items-center justify-center rounded-full text-bo-muted transition-colors hover:bg-bo-surface-muted hover:text-bo-heading focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-bo-primary"
        >
          <Info className="h-3.5 w-3.5" />
        </button>
      </PopoverTrigger>
      <PopoverContent align="end" className="w-80 border-bo-border bg-bo-surface p-3.5 text-xs shadow-lg">
        <div className="flex items-start justify-between gap-2 border-b border-bo-border pb-2.5">
          <p className="m-0 leading-4 text-bo-foreground">
            {t("Doanh thu thực nhận sau khi trừ các chi phí của {{tenKenh}}.", { tenKenh })}
          </p>
          {daHuy ? (
            <span className="shrink-0 rounded bg-bo-surface-muted px-1.5 py-0.5 text-[10px] font-medium text-bo-muted">
              {t("Đã hủy")}
            </span>
          ) : taiChinh ? (
            <span
              className={cn(
                "shrink-0 rounded px-1.5 py-0.5 text-[10px] font-medium",
                daQuyetToan ? "bg-emerald-500/10 text-emerald-700" : "bg-amber-500/10 text-amber-700",
              )}
            >
              {daQuyetToan ? t("Đã quyết toán") : t("Tạm tính")}
            </span>
          ) : null}
        </div>

        {taiChinh ? (
          <div className="mt-2.5 space-y-0.5">
            <DongChiTiet nhan={t("Tiền hàng niêm yết")} soTien={taiChinh.tienHangNiemYet} />
            <DongChiTiet nhan={t("Giảm giá của shop")} soTien={taiChinh.giamGiaShop} />
            <DongChiTiet nhan={t("Trợ giá từ sàn")} soTien={taiChinh.troGiaSan} mauTien="text-emerald-700" />
            <DongChiTiet nhan={t("Phí vận chuyển người mua trả")} soTien={taiChinh.phiVanChuyenNguoiMua} />
            <DongChiTiet nhan={t("Phí vận chuyển thực tế")} soTien={taiChinh.phiVanChuyenThucTe} />
            <DongChiTiet nhan={t("Trợ giá vận chuyển")} soTien={taiChinh.troGiaVanChuyenSan} mauTien="text-emerald-700" />

            {dsPhuPhi.length > 0 ? (
              dsPhuPhi.map((item, idx) => (
                <DongChiTiet key={item.ma ?? idx} nhan={item.nhan || t("Phụ phí sàn")} soTien={item.soTien} />
              ))
            ) : (
              <DongChiTiet nhan={t("Phụ phí sàn")} soTien={taiChinh.tongPhuPhiSan} />
            )}

            {dsThue.length > 0 ? (
              dsThue.map((item, idx) => (
                <DongChiTiet key={item.ma ?? idx} nhan={item.nhan || t("Thuế sàn")} soTien={item.soTien} />
              ))
            ) : (
              <DongChiTiet nhan={t("Thuế sàn")} soTien={taiChinh.tongThueSan} />
            )}

            <DongChiTiet nhan={t("Hoàn trả")} soTien={taiChinh.tienHoanTra} />

            <div className="mt-2 border-t border-bo-border pt-2">
              {daHuy ? (
                <DongChiTiet
                  nhan={t("Doanh thu thực nhận")}
                  soTien={0}
                  hienKhiKhong
                  nhanManh
                  mauTien="text-bo-heading"
                />
              ) : daQuyetToan ? (
                <DongChiTiet
                  nhan={t("Doanh thu thực nhận")}
                  soTien={taiChinh.doanhThuThucNhan}
                  hienKhiKhong
                  nhanManh
                  mauTien="text-bo-heading"
                />
              ) : laUocTinhSan ? (
                <>
                  <DongChiTiet
                    nhan={t("Thực nhận ước tính")}
                    soTien={taiChinh.doanhThuThucNhan}
                    hienKhiKhong
                    nhanManh
                    mauTien="text-bo-heading"
                  />
                  <p className="mt-1 text-[11px] leading-4 text-bo-muted">
                    {t("Ước tính từ {{tenKenh}} trước khi đơn hoàn thành. Số thực nhận chính thức sẽ hiển thị sau khi sàn chốt.", { tenKenh })}
                  </p>
                </>
              ) : (
                <>
                  <div className="flex items-baseline justify-between gap-3 py-0.5 font-semibold text-bo-heading">
                    <span>{t("Doanh thu thực nhận")}</span>
                    <span className="tabular-nums">—</span>
                  </div>
                  <p className="mt-1 text-[11px] leading-4 text-bo-muted">
                    {t("Sàn chưa quyết toán doanh thu thực nhận. Bấm Đồng bộ ngay hoặc Cập nhật đối soát khi sàn đã chốt.")}
                  </p>
                </>
              )}
              {taiChinh.tongKhachTra != null ? (
                <div className="mt-0.5 flex items-baseline justify-between gap-3 text-[11px] text-bo-muted">
                  <span>{t("Khách thanh toán")}</span>
                  <span className="tabular-nums">{formatCurrency(taiChinh.tongKhachTra)}</span>
                </div>
              ) : null}
            </div>
          </div>
        ) : (
          <p className="mt-2.5 text-bo-muted">
            {t("Chưa có dữ liệu đối soát chi tiết từ {{tenKenh}}. Bấm cập nhật để lấy số liệu mới nhất.", { tenKenh })}
          </p>
        )}

        {onLamMoi ? (
          <div className="mt-3 flex justify-end border-t border-bo-border pt-2.5">
            <button
              type="button"
              onClick={onLamMoi}
              disabled={dangLamMoi}
              className="inline-flex items-center gap-1.5 rounded-md border border-bo-border bg-bo-surface px-2.5 py-1 text-[11px] font-medium text-bo-foreground transition-colors hover:bg-bo-surface-muted disabled:opacity-60"
            >
              <RefreshCw className={cn("h-3 w-3", dangLamMoi && "animate-spin")} />
              {dangLamMoi ? t("Đang cập nhật...") : t("Cập nhật đối soát")}
            </button>
          </div>
        ) : null}
      </PopoverContent>
    </Popover>
  );
}
