import { NutChu } from "@/components/chung-tu/DongThongBao";
import { t } from "@/i18n";

/** Nhận diện vướng mắc của máy chủ cũ (chưa trả `loai`): theo câu gốc tiếng Việt. */
// i18n-giu-nguyen: so khớp với câu gốc tiếng Việt máy chủ trả về (noiDungGoc), không hiện ra giao diện
const loaiTheoCau = (v) => (/hàng chưa có kệ/i.test(v?.noiDungGoc ?? v?.noiDung ?? "") ? "CHUA_CO_KE" : null);

/**
 * Đường dẫn gỡ một vướng mắc ở khung Xem trước phạm vi kiểm kê (KiemKeDto.VanDe: `loai`, `thamChieuId` = id chứng từ
 * khi vướng đúng một chứng từ). `khoId`, `dotId`: màn Hàng chưa có kệ mở đúng kho, có nút quay lại đợt. null: không có nút.
 */
function duongDanGoVanDe(v, { khoId, dotId } = {}) {
  const id = v?.thamChieuId;
  switch (v?.loai ?? loaiTheoCau(v)) {
    case "CHUA_CO_KE":
    case "HOAN_KE":
      return `/warehouse/unshelved?khoId=${khoId}${dotId ? `&tuDot=${dotId}` : ""}`;
    case "PHIEU_XUAT":
      return id != null ? `/goods-issues/${id}` : "/goods-issues";
    case "PHIEU_NHAT":
      return id != null ? `/goods-issues/pick-lists/${id}` : "/goods-issues/pick-lists";
    case "DON_DA_NHAT":
      return id != null ? `/sales-orders/${id}` : "/sales-orders";
    default:
      return null;
  }
}

/** Nhãn nút theo loại: [mở ở thẻ mới, mở tại chỗ]. */
const NHAN = {
  CHUA_CO_KE: [t("Xếp kệ ở thẻ mới"), t("Xếp kệ")],
  HOAN_KE: [t("Cất hàng ở thẻ mới"), t("Cất hàng")],
  PHIEU_XUAT: [t("Mở phiếu xuất ở thẻ mới"), t("Mở phiếu xuất")],
  PHIEU_NHAT: [t("Mở phiếu nhặt ở thẻ mới"), t("Mở phiếu nhặt")],
  DON_DA_NHAT: [t("Mở đơn bán ở thẻ mới"), t("Mở đơn bán")],
};

/**
 * Nút gỡ vướng mắc đặt sau câu ở khung Xem trước. `theMoi`: mở ở thẻ mới (màn tạo đợt: biểu mẫu đang điền không mất,
 * quay lại thì xem trước tự tính lại); không thì gọi `onMo(duongDan)` (màn chi tiết đợt điều hướng tại chỗ).
 */
export default function NutGoVanDe({ v, khoId, dotId, theMoi = false, onMo }) {
  const duongDan = duongDanGoVanDe(v, { khoId, dotId });
  const nhan = NHAN[v?.loai ?? loaiTheoCau(v)];
  if (!duongDan || !nhan) return null;
  const mo = () => (theMoi || !onMo ? window.open(duongDan, "_blank", "noopener") : onMo(duongDan));
  return <NutChu onClick={mo}>{theMoi ? nhan[0] : nhan[1]}</NutChu>;
}
