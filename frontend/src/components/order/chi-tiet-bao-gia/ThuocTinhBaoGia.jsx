import { Link } from "react-router-dom";
import CotThuocTinh, {
  BangThuocTinh,
  ChungTuLienQuan,
  GiaTriSaoChep,
  NhomThuocTinh,
} from "@/components/chung-tu/CotThuocTinh";
import { NhomKhoNhan } from "@/components/order/chi-tiet-yeu-cau/ThuocTinhYeuCau";
import { formatDate } from "@/utils/formatters";
import { laHetHan, ngayHan, nguoiChotBaoGia } from "./tinhBaoGia";
import { t } from "@/i18n";
import { hasAnyRole } from "@/utils/roles";
import { VAI_TRO_NHA_CUNG_CAP } from "@/constants/vaiTroTheoNghiepVu";

/**
 * Cột phải của Chi tiết báo giá: nhà cung cấp (mở Chi tiết nhà cung cấp; số điện thoại, email sao chép được),
 * kho nhận, giao dự kiến, người gửi yêu cầu, người chốt (báo giá đã chấp nhận / không chấp nhận, có ghi người) và
 * chứng từ liên quan (yêu cầu nhập hàng, so sánh báo giá). Lúc gửi yêu cầu ở bước đầu của tiến trình.
 * `lienQuan`: các mục của ChungTuLienQuan.
 */
export default function ThuocTinhBaoGia({ don, lienQuan }) {
  const ncc = don?.nhaCungCap;
  const nguoiChot = nguoiChotBaoGia(don);
  const han = ngayHan(don?.hanBaoGia);

  return (
    <CotThuocTinh nhan={t("Thông tin báo giá")}>
      <NhomThuocTinh nhan={t("Nhà cung cấp")}>
        {ncc ? (
          <>
            {/* Trang nhà cung cấp: quản trị viên, nhân viên mua hàng (SRS 4.4); vai trò khác chỉ thấy tên */}
            {ncc.id != null && hasAnyRole(VAI_TRO_NHA_CUNG_CAP) ? (
              <Link
                to={`/supplier/${ncc.id}`}
                className="inline-block text-sm font-semibold text-bo-primary hover:text-bo-primary-hover hover:underline"
              >
                {ncc.tenNhaCungCap || ncc.maNhaCungCap || "—"}
              </Link>
            ) : (
              <div className="text-sm font-semibold text-bo-foreground">{ncc.tenNhaCungCap || "—"}</div>
            )}
            {ncc.maNhaCungCap ? <div className="mt-0.5 font-mono text-[13px] text-bo-muted">{ncc.maNhaCungCap}</div> : null}
            {ncc.nguoiLienHe ? <div className="mt-2.5 text-[13px] leading-5 text-bo-foreground">{ncc.nguoiLienHe}</div> : null}
            {ncc.soDienThoai ? (
              <GiaTriSaoChep giaTri={ncc.soDienThoai} nhanSaoChep={t("Sao chép số điện thoại")} className="text-[13px] tabular-nums text-bo-muted" />
            ) : null}
            {ncc.email ? (
              <GiaTriSaoChep giaTri={ncc.email} nhanSaoChep={t("Sao chép email")} className="text-[13px] text-bo-muted" />
            ) : null}
          </>
        ) : (
          <div className="text-[13px] text-bo-muted">{t("Báo giá chưa gắn nhà cung cấp.")}</div>
        )}
      </NhomThuocTinh>
      <NhomKhoNhan kho={don?.khoNhap} coQuanLy={false} />
      <NhomThuocTinh>
        <BangThuocTinh
          rongNhan={124}
          muc={[
            {
              ma: "han",
              nhan: t("Hạn báo giá"),
              an: !han,
              giaTri: (
                <span className={laHetHan(don) ? "whitespace-nowrap tabular-nums text-bo-muted line-through" : "whitespace-nowrap tabular-nums"}>
                  {t("Hết ngày {{ngay}}", { ngay: han })}
                </span>
              ),
            },
            // Hạn báo giá tới trước nên đứng trước hạn giao
            { ma: "giao", nhan: t("Hạn giao"), giaTri: don?.ngayGiaoDuKien ? <span className="whitespace-nowrap tabular-nums">{t("Hết ngày {{ngay}}", { ngay: formatDate(don.ngayGiaoDuKien) })}</span> : null },
            { ma: "nguoiTao", nhan: t("Người gửi yêu cầu"), giaTri: don?.nguoiTao?.hoTen },
            {
              ma: "nguoiChot",
              nhan: nguoiChot?.nhan,
              an: !nguoiChot,
              giaTri: (
                <>
                  <div>{nguoiChot?.hoTen}</div>
                  {nguoiChot?.email && nguoiChot.email !== nguoiChot.hoTen ? (
                    <div className="truncate text-bo-muted" title={nguoiChot.email}>{nguoiChot.email}</div>
                  ) : null}
                </>
              ),
            },
          ]}
        />
      </NhomThuocTinh>
      <ChungTuLienQuan ds={lienQuan} />
    </CotThuocTinh>
  );
}
