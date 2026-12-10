import { Link } from "react-router-dom";
import { cn } from "@/lib/utils";
import NutSaoChep from "@/components/shared/NutSaoChep";
import { NhanTrangThaiTraHang } from "@/components/nhap-kho/tra-hang/NhanTraHang";
import { formatCurrency, formatDate } from "@/utils/formatters";
import { t } from "@/i18n";
import { hasAnyRole } from "@/utils/roles";
import { VAI_TRO_NHA_CUNG_CAP } from "@/constants/vaiTroTheoNghiepVu";
import { tomTatPhuongAn } from "./tinhNhanHang";

function NhanNhom({ children }) {
  return <div className="text-xs font-medium leading-4 text-bo-muted">{children}</div>;
}

/** Một dòng liên hệ có nút sao chép (số điện thoại, email): bấm xong nút hiện dấu tích "Đã chép" tại chỗ. */
function DongSaoChep({ giaTri, nhanSaoChep, kieu }) {
  if (!giaTri) return null;
  return (
    <div className="mt-0.5 flex min-w-0 items-center gap-1">
      <span className={cn("min-w-0 flex-1 truncate text-[13px] text-slate-700", kieu)} title={giaTri}>
        {giaTri}
      </span>
      <NutSaoChep giaTri={giaTri} nhan={nhanSaoChep} />
    </div>
  );
}

function HanGiao({ giao }) {
  if (giao.loai === "quaHan") return <span className="whitespace-nowrap font-medium text-bo-danger"> {t("· quá hạn {{count}} ngày", { count: giao.soNgay })}</span>;
  if (giao.loai === "homNay") return <span className="whitespace-nowrap font-medium text-bo-warning"> {t("· đến hạn hôm nay")}</span>;
  if (giao.loai === "conLai") return <span className="whitespace-nowrap text-bo-muted"> {t("· còn {{count}} ngày", { count: giao.soNgay })}</span>;
  return null;
}

/**
 * Một biên bản trả hàng trong khối "Hàng lỗi trả nhà cung cấp": số biên bản (mở hộp xem), trạng thái, dòng phụ
 * "phiếu nhập · số lỗi · phương án" (nhà cung cấp trả lời trên Cổng nhà cung cấp, không ai chốt thay).
 */
function TheBienBan({ bb, onMo }) {
  const soLoi = Number(bb.tongSoLuongLoi) || 0;
  const phu = [
    bb.soPhieuNhap,
    t("{{count}} sản phẩm lỗi", { count: soLoi }),
    tomTatPhuongAn(bb, formatCurrency),
  ].filter(Boolean).join(" · ");
  const soBienBan = bb.soBienBan || `#${bb.id}`;
  return (
    <li className="rounded-md border border-bo-border bg-bo-surface px-3 py-2.5">
      <div className="flex min-w-0 flex-wrap items-center justify-between gap-x-2 gap-y-1">
        <button
          type="button"
          onClick={onMo}
          title={t("Xem biên bản {{soBienBan}}", { soBienBan })}
          className="min-w-0 truncate rounded text-[13px] font-semibold text-bo-primary hover:text-bo-primary-hover hover:underline focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-bo-primary/30"
        >
          {soBienBan}
        </button>
        <NhanTrangThaiTraHang ma={bb.trangThaiHienThi} />
      </div>
      {phu ? <div className="mt-0.5 text-xs leading-4 text-bo-muted">{phu}</div> : null}
    </li>
  );
}

/**
 * Cột thuộc tính bên phải (kiểu Linear): nhà cung cấp, kho nhận, yêu cầu gốc, người tạo, hạn giao, và khối "Hàng lỗi trả
 * nhà cung cấp" khi đơn có biên bản trả hàng còn hiệu lực (`bienBans`; `onMoBienBan(id)` mở hộp xem biên bản).
 * Dưới 1280px: xuống dưới bảng, các nhóm xếp 2 cột (từ 640px).
 */
export default function ThuocTinhDonMua({ don, giao, soDonCuaNcc, bienBans = [], onMoBienBan }) {
  const ncc = don.nhaCungCap;
  const kho = don.khoNhap;
  const yeuCau = don.yeuCauMuaHang;

  return (
    <aside
      aria-label={t("Thông tin đơn mua hàng")}
      className="grid min-w-0 content-start gap-x-8 border-t border-bo-border bg-bo-surface-subtle px-4 pb-5 sm:grid-cols-2 sm:px-6 xl:block xl:border-l xl:border-t-0"
    >
      <section className="border-b border-slate-200/70 py-4 sm:col-span-1">
        <NhanNhom>{t("Nhà cung cấp")}</NhanNhom>
        {ncc ? (
          <>
            {hasAnyRole(VAI_TRO_NHA_CUNG_CAP) ? (
              <Link
                to={`/supplier/${ncc.id}`}
                className="mt-2 inline-block font-semibold text-bo-primary hover:text-bo-primary-hover hover:underline"
              >
                {ncc.tenNhaCungCap || "—"}
              </Link>
            ) : (
              <div className="mt-2 font-semibold text-bo-foreground">{ncc.tenNhaCungCap || "—"}</div>
            )}
            <div className="mt-0.5 text-[13px] text-bo-muted">
              {ncc.maNhaCungCap ? <span className="font-mono">{ncc.maNhaCungCap}</span> : null}
              {soDonCuaNcc != null ? `${ncc.maNhaCungCap ? " · " : ""}${t("{{count}} đơn mua", { count: soDonCuaNcc })}` : null}
            </div>
            {ncc.nguoiLienHe ? <div className="mt-3 text-sm text-bo-foreground">{ncc.nguoiLienHe}</div> : null}
            <DongSaoChep giaTri={ncc.soDienThoai} nhanSaoChep={t("Sao chép số điện thoại")} kieu="tabular-nums" />
            <DongSaoChep giaTri={ncc.email} nhanSaoChep={t("Sao chép email")} />
          </>
        ) : (
          <div className="mt-2 text-sm text-bo-muted">{t("Đơn chưa gắn nhà cung cấp.")}</div>
        )}
      </section>

      <section className="border-b border-slate-200/70 py-4">
        <NhanNhom>{t("Kho nhận")}</NhanNhom>
        <div className="mt-2 text-sm font-medium text-bo-foreground">
          {kho?.tenKho || "—"}
          {kho?.maKho ? <span className="ml-1.5 font-mono font-normal text-bo-muted">{kho.maKho}</span> : null}
        </div>
        {kho?.diaChi ? <div className="mt-0.5 text-[13px] leading-5 text-bo-muted">{kho.diaChi}</div> : null}
      </section>

      <dl className="grid grid-cols-[104px_minmax(0,1fr)] gap-x-3 gap-y-2.5 pt-4 text-[13px] leading-5 sm:col-span-2 xl:col-span-1">
        <dt className="text-bo-muted">{t("Yêu cầu gốc")}</dt>
        <dd className="m-0 min-w-0">
          {yeuCau?.id ? (
            <Link to={`/purchase-requests/${yeuCau.id}`} className="font-medium text-bo-primary hover:text-bo-primary-hover hover:underline">
              {yeuCau.soYeuCauMuaHang || `#${yeuCau.id}`}
            </Link>
          ) : (
            <span className="text-bo-muted">—</span>
          )}
        </dd>
        <dt className="text-bo-muted">{t("Người tạo")}</dt>
        <dd className="m-0 min-w-0 break-words text-bo-foreground">{don.nguoiTao?.hoTen || "—"}</dd>
        <dt className="text-bo-muted">{t("Hạn giao")}</dt>
        <dd className="m-0 min-w-0 tabular-nums text-bo-foreground">
          {don.ngayGiaoDuKien ? (
            <>
              {t("Hết ngày {{ngay}}", { ngay: formatDate(don.ngayGiaoDuKien) })}
              <HanGiao giao={giao} />
            </>
          ) : (
            <span className="text-bo-muted">—</span>
          )}
        </dd>
      </dl>

      {bienBans.length > 0 ? (
        <section className="mt-4 border-t border-slate-200/70 pt-4 sm:col-span-2 xl:col-span-1">
          <NhanNhom>{t("Hàng lỗi trả nhà cung cấp")}</NhanNhom>
          <ul className="mt-2 grid gap-2">
            {bienBans.map((bb) => (
              <TheBienBan key={bb.id} bb={bb} onMo={() => onMoBienBan?.(bb.id)} />
            ))}
          </ul>
        </section>
      ) : null}
    </aside>
  );
}
