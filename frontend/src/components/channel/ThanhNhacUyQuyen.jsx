import { useRef, useState } from "react";
import { useNavigate } from "react-router-dom";
import { toast } from "@/lib/thongBaoNhanh";
import { xinRoiTrang } from "@/lib/chanRoiTrang";
import { getApiErrorMessage } from "@/utils/apiError";
import { kenhBanHangService } from "@/services/kenhBanHangService";
import { taiLaiKenhDaKetNoi } from "@/components/channel/kenhDaKetNoi";
import AttentionBar from "@/components/shared/AttentionBar";
import { ngayThang } from "@/components/channel/ngay";
import { hanUyQuyen, sucKhoeKenh, trangThaiKetNoi } from "@/components/channel/ketNoiKenh";
import { cauLoiUyQuyen, moTrangUyQuyen } from "@/components/channel/uyQuyen";
import { t, tDuLieu } from "@/i18n";

/**
 * Thanh nhắc sức khỏe & ủy quyền cho cả 4 sàn (Shopify, Lazada, TikTok Shop, Shopee):
 * - Gian hàng bị khóa / tạm ngưng hoặc mất ủy quyền ở máy chủ (sucKhoeKenh.coSuCo) -> đỏ, kèm nút "Kiểm tra lại kết nối".
 * - Ủy quyền hết hạn -> đỏ; còn ≤ 7 ngày -> vàng ("Ủy quyền lại").
 */
export default function ThanhNhacUyQuyen({ san, ketNoi, onKhoiPhuc }) {
  const navigate = useNavigate();
  const [dangMo, setDangMo] = useState(false);
  const [dangKiemTra, setDangKiemTra] = useState(false);
  const dangMoRef = useRef(false);

  const sucKhoe = sucKhoeKenh(ketNoi);
  const ttKetNoi = trangThaiKetNoi(ketNoi);
  const hetHan = ttKetNoi === "het_han";
  const han = hanUyQuyen(ketNoi);
  const laSanUyQuyen = san?.kieuKetNoi === "uy_quyen";

  const kiemTraLaiKetNoi = async () => {
    if (dangKiemTra || !san?.ma) return;
    setDangKiemTra(true);
    try {
      const kq = await kenhBanHangService.kiemTraSucKhoeKenh(san.ma);
      await taiLaiKenhDaKetNoi();
      const sau = sucKhoeKenh(kq);
      if (!sau.coSuCo) {
        toast.success(t("Kết nối {{ten}} đã hoạt động lại, đồng bộ tự động đã được khôi phục.", { ten: san.ten }));
        onKhoiPhuc?.(kq);
      } else {
        toast.warning(tDuLieu(sau.lyDoLoiKenh) || t("Gian hàng {{ten}} vẫn đang gặp sự cố kết nối.", { ten: san.ten }));
        onKhoiPhuc?.(kq);
      }
    } catch (error) {
      toast.error(getApiErrorMessage(error, t("Không kiểm tra được sức khỏe kênh {{ten}}", { ten: san.ten })));
    } finally {
      setDangKiemTra(false);
    }
  };

  if (sucKhoe.coSuCo) {
    const laBiKhoa = sucKhoe.trangThaiSucKhoe === "bi_khoa";
    const tone = laBiKhoa || sucKhoe.trangThaiSucKhoe === "loi_uy_quyen" || ttKetNoi === "loi" ? "danger" : "warning";
    const noiDungMacDinh = laBiKhoa
      ? t("Gian hàng {{ten}} đang tạm khóa hoặc hạn chế trên sàn.", { ten: san?.ten ?? "" })
      : t("Kết nối {{ten}} đang gặp sự cố.", { ten: san?.ten ?? "" });
    const chiTiet = sucKhoe.lyDoLoiKenh ? tDuLieu(sucKhoe.lyDoLoiKenh) : noiDungMacDinh;
    return (
      <AttentionBar
        count={1}
        tone={tone}
        actionLabel={dangKiemTra ? t("Đang kiểm tra…") : t("Kiểm tra lại kết nối")}
        onAction={kiemTraLaiKetNoi}
      >
        <span>{chiTiet}</span>
        {sucKhoe.tamNgungTuDong ? (
          <span className="ml-1.5 font-medium">
            {t("Đồng bộ tự động đang tạm ngưng để tránh lỗi lặp lại.")}
          </span>
        ) : null}
      </AttentionBar>
    );
  }

  if (!laSanUyQuyen) return null;
  if (!hetHan && !han?.sapHet) return null;

  // Mục nhập mã tay chỉ có ở khối "Ủy quyền đã hết hạn" của bước 1: sắp hết hạn thì mở thẳng trang của sàn
  const coMaThuCong = hetHan && Boolean(san.maThuCong) && ketNoi?.choPhepMaThuCong !== false;
  const uyQuyenLai = async () => {
    if (coMaThuCong) {
      // Qua lớp chặn rời trang: trang Cấu hình còn thay đổi chưa lưu thì hỏi trước
      xinRoiTrang(() => navigate(`${san.duongDan}/setup?buoc=1`));
      return;
    }
    if (dangMoRef.current) return;
    dangMoRef.current = true;
    setDangMo(true);
    try {
      await moTrangUyQuyen(san, { uyQuyenLai: true });
      // Trang đang chuyển sang sàn; người dùng ở lại / quay lại bằng Back thì nhả sau một lúc
      window.setTimeout(() => {
        dangMoRef.current = false;
        setDangMo(false);
      }, 4000);
    } catch (error) {
      toast.error(cauLoiUyQuyen(error, t("Không mở được trang ủy quyền của {{ten}}", { ten: san.ten })));
      dangMoRef.current = false;
      setDangMo(false);
    }
  };
  const nhanNut = dangMo ? t("Đang mở trang {{ten}}…", { ten: san.ten }) : t("Ủy quyền lại");

  if (hetHan) {
    return (
      <AttentionBar count={1} tone="danger" actionLabel={nhanNut} onAction={uyQuyenLai}>
        {t("Ủy quyền {{ten}} đã hết hạn: hệ thống không gọi được {{ten}}, tồn kho và đơn hàng đang dừng đồng bộ.", { ten: san.ten })}
      </AttentionBar>
    );
  }
  return (
    <AttentionBar count={1} actionLabel={nhanNut} onAction={uyQuyenLai}>
      {han.soNgay > 0
        ? t("Ủy quyền {{ten}} hết hạn sau {{count}} ngày ({{han}}). Ủy quyền lại trước ngày đó để đồng bộ không bị gián đoạn.", { ten: san.ten, count: han.soNgay, han: ngayThang(han.han, { coNam: true }) })
        : t("Ủy quyền {{ten}} hết hạn trong hôm nay ({{han}}). Ủy quyền lại ngay để đồng bộ không bị gián đoạn.", { ten: san.ten, han: ngayThang(han.han, { coNam: true }) })}
    </AttentionBar>
  );
}
