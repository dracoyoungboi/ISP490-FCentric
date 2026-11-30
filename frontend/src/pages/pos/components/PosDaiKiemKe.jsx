import DongThongBao from '@/components/nhap-kho/DongThongBao';
import { t } from "@/i18n";

/**
 * Dải báo ở quầy khi kho đang bán có đợt kiểm kê giữ khóa (đặc tả kiểm kê khoanh vùng 8.2: quầy chỉ bán hàng ở kệ
 * tự do). Kiểm toàn kho: không bán được mã nào. Kiểm một phần: ô cỡ của mã đang kiểm ghi "Kiểm", mã khác bán bình thường.
 * {@code cheDo="tra"} (màn Trả hàng): hàng Đạt nhập lại kho nên bị chặn như bán; hàng Lỗi để riêng, không vào tồn nên
 * vẫn trả được.
 */
export default function PosDaiKiemKe({ kiemKe, cheDo = 'ban' }) {
  if (!kiemKe?.dangKiemKe) return null;
  const ma = kiemKe.dots.map((d) => d.maDot).filter(Boolean).join(', ');
  const choDuyet = kiemKe.dots.length > 0 && kiemKe.dots.every((d) => d.trangThai === 2);
  return (
    <DongThongBao tone="warn">
      {kiemKe.toanKho ? (
        <>
          <strong className="font-semibold">{t("Kho này đang kiểm kê toàn bộ (đợt {{ma}}).", { ma })}</strong>{' '}
          {cheDo === 'tra'
            ? t("Tạm chưa nhận lại hàng Đạt vào kho tới khi đợt được duyệt hoặc hủy. Hàng Lỗi vẫn trả được.")
            : t("Tạm dừng bán tại quầy tới khi đợt được duyệt hoặc hủy.")}
        </>
      ) : (
        <>
          <strong className="font-semibold">{t("Kho này đang kiểm kê một phần (đợt {{ma}}).", { ma })}</strong>{' '}
          {cheDo === 'tra'
            ? t("Mã hoặc kệ đang kiểm kê tạm chưa nhận lại hàng Đạt, các mã khác trả bình thường.")
            : t("Mã đang kiểm kê tạm chưa bán được, các mã khác bán bình thường.")}
        </>
      )}
      {choDuyet ? <> {t("Đợt đã đếm xong, đang chờ duyệt.")}</> : null}
    </DongThongBao>
  );
}
