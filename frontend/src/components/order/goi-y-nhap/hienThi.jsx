import { Ban, Clock, PackageCheck, PackageMinus, PackageOpen, PackageX, TrendingDown, Truck } from "lucide-react";
import { t } from "@/i18n";
import { cn } from "@/lib/utils";
import { TINH_TRANG, soNgayConBan, tinhTrang } from "./goiYNhap";
import { TEN_TINH_TRANG } from "@/constants/goiYNhapHang";
import { cauPhuTinhTrang, soNgay } from "./dinhDang";

/* Màu từng tình trạng: chốt 09/12 — Hết hàng đỏ, Thiếu hàng hồng, Sắp hết hàng vàng; màu nằm ở biểu tượng và chữ, không khung. */
const KIEU = {
  [TINH_TRANG.HET_HANG]: { icon: PackageX, mauIcon: "text-[#dc2626]", mauChu: "font-semibold text-[#b91c1c]" },
  [TINH_TRANG.THIEU_HANG]: { icon: PackageMinus, mauIcon: "text-[#db2777]", mauChu: "font-semibold text-[#be185d]" },
  [TINH_TRANG.SAP_HET]: { icon: TrendingDown, mauIcon: "text-[#ca8a04]", mauChu: "font-semibold text-[#a16207]" },
  [TINH_TRANG.DANG_VE]: { icon: Truck, mauIcon: "text-[#2563eb]", mauChu: "font-semibold text-bo-foreground" },
  [TINH_TRANG.CON_HANG]: { icon: PackageCheck, mauIcon: "text-[#16a34a]", mauChu: "font-semibold text-bo-foreground" },
  [TINH_TRANG.HET_KHONG_BAN]: { icon: PackageOpen, mauIcon: "text-slate-400", mauChu: "font-semibold text-bo-muted" },
  [TINH_TRANG.TON_LAU]: { icon: Clock, mauIcon: "text-slate-400", mauChu: "font-semibold text-bo-muted" },
  [TINH_TRANG.NGUNG_NHAP]: { icon: Ban, mauIcon: "text-slate-400", mauChu: "font-semibold text-bo-muted" },
};

/**
 * Ô Tình trạng: biểu tượng + tên tình trạng, dòng phụ số ngày còn bán được. `gon` (hộp Gợi ý cần nhập ở màn Tạo yêu cầu): dòng phụ
 * chỉ còn "đủ ~N ngày" khi kho còn hàng, bỏ thời gian giao.
 */
export function OTinhTrang({ item, soNgayQuanSat, gon = false, className }) {
  const ma = tinhTrang(item);
  const kieu = KIEU[ma];
  const Icon = kieu.icon;
  const conNgay = soNgayConBan(item);
  const phu = !gon
    ? cauPhuTinhTrang(item, soNgayQuanSat)
    : (ma === TINH_TRANG.THIEU_HANG || ma === TINH_TRANG.SAP_HET) && conNgay !== null
      ? t("đủ ~{{n}} ngày", { n: soNgay(conNgay) })
      : "";
  return (
    <span className={cn("flex flex-col items-start gap-0.5", className)}>
      <span className={cn("inline-flex items-center gap-[7px] whitespace-nowrap text-[13px] leading-5", kieu.mauChu)}>
        <Icon className={cn("size-[15px] shrink-0", kieu.mauIcon)} aria-hidden="true" />
        {t(TEN_TINH_TRANG[ma])}
      </span>
      {phu ? <span className="pl-[22px] text-[11px] leading-4 tabular-nums text-bo-muted">{phu}</span> : null}
    </span>
  );
}

/** Màu | cỡ · SKU của một mã, cùng kiểu ô Sản phẩm của Báo cáo tồn kho: "Đen | M · PL2610-DEN-M". */
export function MauCo({ item }) {
  const phan = [item.tenMau, item.tenSize].filter(Boolean);
  return (
    <>
      {phan.map((x, i) => (
        <span key={x + i}>
          {i > 0 ? <span className="mx-1.5 text-slate-300" aria-hidden="true">|</span> : null}
          <span className="font-medium">{x}</span>
        </span>
      ))}
      {phan.length ? <span className="mx-1.5 text-slate-300" aria-hidden="true">·</span> : null}
      <span className="font-mono text-[11.5px] font-medium text-slate-500">{item.maSku}</span>
    </>
  );
}

