import { Undo2 } from "lucide-react";
import { soVN } from "@/components/chung-tu/bangChungTu";
import { t } from "@/i18n";

/**
 * Nhãn cạnh trạng thái ở đầu Chi tiết đơn bán hàng khi khách đã trả hàng: "Đã trả hết" hoặc "Trả một phần · 2/4".
 * Trạng thái đơn giữ nguyên (Hoàn thành), nhãn chỉ báo thêm. Cùng cỡ khung với thẻ trạng thái lớn (StatusBadge lg),
 * màu xám của nhóm "Đã đóng". `traHang`: kết quả tinhDonBan.traHangCuaDon.
 */
export default function NhanTraHang({ traHang }) {
  if (!traHang) return null;
  return (
    <span className="inline-flex h-[26px] shrink-0 items-center gap-1.5 whitespace-nowrap rounded-md bg-bo-tt-dong pl-2 pr-2.5 text-[13px] font-semibold leading-4 text-bo-tt-dong-chu">
      <Undo2 className="size-3.5 shrink-0" strokeWidth={2.1} aria-hidden="true" />
      {traHang.traHet
        ? t("Đã trả hết")
        : t("Trả một phần · {{daTra}}/{{tong}}", { daTra: soVN(traHang.soLuongTra), tong: soVN(traHang.soLuongMua) })}
    </span>
  );
}
