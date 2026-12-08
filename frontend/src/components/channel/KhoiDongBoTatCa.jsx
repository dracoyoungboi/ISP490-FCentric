import { useEffect, useMemo, useRef, useState } from "react";
import { Link } from "react-router-dom";
import { ChevronUp, CircleCheck, CircleMinus, CirclePause, Loader2, Minus, OctagonX, RefreshCw, TriangleAlert, X } from "lucide-react";
import { toast } from "@/lib/thongBaoNhanh";
import { cn } from "@/lib/utils";
import { formatDateTime } from "@/utils/dateTime";
import { formatNumber } from "@/utils/formatters";
import { ROLES, getCurrentUserId, hasAnyRole } from "@/utils/roles";
import { useKenhDaKetNoi } from "./kenhDaKetNoi";
import ChannelLogo from "./ChannelLogo";
import { VongTienDo } from "./NutDongBoNgay";
import { DB_TRANG_THAI, buocDangChay, ketQuaDongBo, phanTramDongBo, soChuaDay } from "./tienDoDongBo";
import {
  bamNutMenu,
  daXuLyKetQua,
  demDot,
  dongKhoi,
  dsKetQuaDot,
  dungTatCa,
  henDongBo,
  hoiDung,
  huyCho,
  khoiDong,
  sanTheoMa,
  tenKenh,
  thuGonKhoi,
} from "./dongBoTatCa";
import { useTrangThaiDongBoTatCa } from "./useDongBoTatCa";
import { t, tDuLieu } from "@/i18n";

/** Mỗi lần khối hiện lại sau khi đã ẩn dùng mã mới: sonner giữ cờ "đang xóa" của mã cũ nếu tạo lại trước khi gỡ xong. */
let lanHienKhoi = 0;
/** Kết quả không lỗi tự tắt sau 5 giây (rê chuột hoặc đưa tiêu điểm vào khối thì giữ lại). */
const TU_TAT_MS = 5000;
const MAU_KET_QUA = { ok: "text-bo-success", canh: "text-amber-600", loi: "text-bo-danger", dung: "text-bo-muted" };
const ICON_KET_QUA = { ok: CircleCheck, canh: TriangleAlert, loi: OctagonX, dung: CirclePause };
// Khối tùy biến của sonner không được đặt bề rộng: lấy đúng bề rộng thông báo của app (--width, 360px)
const RONG = "w-[var(--width)] max-w-full";
const THE =
  "relative w-[var(--width)] max-w-full rounded-[10px] border border-bo-border bg-bo-surface px-3.5 pt-3 pb-3 text-[13px] text-bo-foreground shadow-[0_1px_2px_rgba(16,24,40,0.06),0_8px_24px_rgba(16,24,40,0.12)]";
const NUT_CHU = "h-7 shrink-0 rounded-md px-2 text-[12.5px] font-semibold outline-none focus-visible:ring-2 focus-visible:ring-bo-primary/30";

/**
 * Gắn trong khung quản trị (BackofficeLayout): gắn đợt Đồng bộ tất cả với người đang đăng nhập và hiện khối tiến độ
 * ở góc thông báo (góc dưới phải; trang POS là dưới trái) khi đợt được bấm từ menu hoặc người dùng mở khối.
 * Khối nằm trong khung thông báo của app (sonner) nên xếp cùng các thông báo khác, không đè lên nhau.
 */
export function DongBoTatCaToanCuc() {
  const laQuanTriVien = hasAnyRole([ROLES.QUAN_TRI_VIEN]);
  const userId = useMemo(() => getCurrentUserId(), []);
  useEffect(() => {
    khoiDong(userId, laQuanTriVien);
  }, [userId, laQuanTriVien]);
  const s = useTrangThaiDongBoTatCa();
  const hien = laQuanTriVien && Boolean(s.khoi);
  // Mã của khối đang hiện; null khi đang ẩn
  const maKhoi = useRef(null);
  useEffect(() => {
    if (hien) {
      maKhoi.current ??= `dong-bo-tat-ca-${++lanHienKhoi}`;
      // Gọi lại với cùng mã mỗi lần đợt đổi: sonner đo lại chiều cao khối (thu gọn, thêm dòng, hỏi dừng…)
      toast.custom(() => <KhoiDongBoTatCa />, { id: maKhoi.current, duration: Infinity, dismissible: false, unstyled: true });
    } else if (maKhoi.current) {
      toast.dismiss(maKhoi.current);
      maKhoi.current = null;
    }
  }, [hien, s]);
  useEffect(
    () => () => {
      if (maKhoi.current) toast.dismiss(maKhoi.current);
      maKhoi.current = null;
    },
    [],
  );
  return null;
}

/** Đuôi dòng sàn đang chạy: "67%" kèm vòng; bước không có số đếm thì chỉ vòng quay, không tự đặt phần trăm. */
function PhanTram({ phien }) {
  const pct = phanTramDongBo(phien);
  return (
    <span className="flex shrink-0 items-center gap-1.5 text-[11.5px] tabular-nums text-bo-muted">
      {pct != null ? `${pct}%` : null}
      <VongTienDo pct={pct} className="text-bo-muted" />
    </span>
  );
}

/** Một dòng sàn trong khối: tiến độ lúc chạy, kết quả và nút sửa lúc xong. Mọi chữ số lấy từ ảnh chụp máy chủ. */
function DongKenh({ ma, phien: p, loiNgay = false, daXong }) {
  const san = sanTheoMa(ma);
  const ten = tenKenh(ma);
  let chu;
  let mau = "text-bo-muted";
  let duoi = null;
  // Lý do lỗi của máy chủ là thứ người dùng cần đọc: cho xuống tối đa 2 dòng thay vì cắt "…"
  let haiDong = false;
  if (!p) {
    chu = t("Đang tải tiến độ…");
    duoi = <VongTienDo pct={null} className="text-bo-muted" />;
  } else if (p.trangThai === DB_TRANG_THAI.DANG_CHAY) {
    const buoc = buocDangChay(p, ten);
    chu = p.yeuCauDung ? t("Đang dừng…") : buoc.dem ? `${buoc.ten} · ${buoc.dem}` : buoc.ten;
    duoi = <PhanTram phien={p} />;
  } else {
    const kq = ketQuaDongBo(p);
    mau = kq.tone === "ok" ? "text-bo-muted" : MAU_KET_QUA[kq.tone];
    haiDong = loiNgay || kq.tone === "loi";
    if (loiNgay) chu = p.loi ? tDuLieu(p.loi) : t("Không bắt đầu được");
    else if (kq.tone === "loi") chu = p.loi ? tDuLieu(p.loi) : kq.nhan;
    else if (kq.tone === "dung") {
      const conLai = soChuaDay(p);
      chu = conLai > 0 ? `${kq.nhan} · ${t("còn {{so}} SKU chưa đẩy", { so: formatNumber(conLai), count: conLai })}` : kq.nhan;
    } else if (kq.tone === "ok" && Number(p.soDonMoi) > 0) {
      chu = `${kq.nhan} · ${t("{{so}} đơn mới", { so: formatNumber(p.soDonMoi), count: Number(p.soDonMoi) })}`;
    } else chu = kq.nhan;
    // Nút sửa chỉ hiện khi cả đợt đã xong, mở đúng chỗ cần làm của sàn
    const den = kq.tone === "canh" ? `${san?.duongDan}/products?trangThai=loi` : kq.tone === "loi" ? san?.duongDan : null;
    const Icon = ICON_KET_QUA[kq.tone];
    duoi =
      daXong && den && san ? (
        <Link
          to={den}
          onClick={daXuLyKetQua}
          aria-label={kq.tone === "canh" ? t("Xem SKU lỗi của {{ten}}", { ten }) : t("Mở trang {{ten}}", { ten })}
          className={cn(NUT_CHU, "-mr-2 inline-flex items-center text-bo-primary hover:bg-bo-primary-soft")}
        >
          {kq.tone === "canh" ? t("Xem SKU lỗi") : t("Xem")}
        </Link>
      ) : (
        <Icon aria-hidden="true" className={cn("size-4 shrink-0", MAU_KET_QUA[kq.tone])} />
      );
  }
  return (
    <li className="flex min-h-7 items-center gap-2.5 py-1">
      <ChannelLogo maKenh={ma} size={16} />
      <span className="w-[84px] shrink-0 truncate text-[12.5px] font-medium" title={ten}>
        {ten}
      </span>
      <span className={cn("min-w-0 flex-1 text-[12px]", haiDong ? "line-clamp-2 leading-4" : "truncate", mau)} title={chu}>
        {chu}
      </span>
      {duoi}
    </li>
  );
}

function DongBoQua({ ma }) {
  const ten = tenKenh(ma);
  return (
    <li className="flex min-h-7 items-center gap-2.5 py-1">
      <ChannelLogo maKenh={ma} size={16} />
      <span className="w-[84px] shrink-0 truncate text-[12.5px] font-medium">{ten}</span>
      <span className="min-w-0 flex-1 truncate text-[12px] text-bo-muted">{t("Đã bỏ qua · đang tạm ngưng tự động")}</span>
      <CircleMinus aria-hidden="true" className="size-4 shrink-0 text-slate-400" />
    </li>
  );
}

/** Số giây còn lại của đếm ngược, đếm lại mỗi 200ms. */
function useGiayConLai(het) {
  const [bayGio, setBayGio] = useState(() => Date.now());
  useEffect(() => {
    if (!het) return undefined;
    const hen = setInterval(() => setBayGio(Date.now()), 200);
    return () => clearInterval(hen);
  }, [het]);
  return het ? Math.max(0, Math.ceil((het - bayGio) / 1000)) : 0;
}

function KhoiDongBoTatCa() {
  const s = useTrangThaiDongBoTatCa();
  const giay = useGiayConLai(s.cho?.het);
  const [giu, setGiu] = useState(false);
  const loaiKetQua = !s.dot && !s.cho && !s.dangGui ? s.ketQua?.tom?.loai : null;
  // Kết quả không lỗi tự tắt; rê chuột hay tiêu điểm trong khối thì giữ, rời ra thì đếm lại từ đầu
  useEffect(() => {
    if (loaiKetQua !== "ok" || giu) return undefined;
    const hen = setTimeout(dongKhoi, TU_TAT_MS);
    return () => clearTimeout(hen);
  }, [loaiKetQua, giu, s.ketQua]);

  if (!s.khoi) return null;
  const giuLai = {
    onMouseEnter: () => setGiu(true),
    onMouseLeave: () => setGiu(false),
    onFocus: () => setGiu(true),
    onBlur: (e) => {
      if (!e.currentTarget.contains(e.relatedTarget)) setGiu(false);
    },
  };

  if (s.cho) {
    return (
      <div className={cn(THE, "overflow-hidden pb-3.5")} {...giuLai}>
        <div className="flex items-start gap-2.5">
          <RefreshCw aria-hidden="true" className="mt-0.5 size-4 shrink-0 text-bo-primary" />
          <div className="min-w-0 flex-1">
            <div className="text-[13.5px] font-semibold leading-5 text-bo-heading">{t("Sắp đồng bộ các kênh bán hàng")}</div>
            <div className="text-[12.5px] leading-[18px] text-bo-muted">
              {t("Đẩy tồn kho lên sàn và lấy đơn mới, bắt đầu sau {{giay}} giây.", { giay, count: giay })}
            </div>
          </div>
          <button
            type="button"
            onClick={huyCho}
            className={cn(NUT_CHU, "border border-bo-border bg-bo-surface px-2.5 text-bo-foreground hover:bg-bo-surface-subtle")}
          >
            {t("Hủy")}
          </button>
        </div>
        <div aria-hidden="true" className="absolute inset-x-0 bottom-0 h-[3px] bg-slate-100">
          <div
            className="h-full origin-left bg-bo-primary"
            style={{ animation: `fc-dem-nguoc ${s.cho.het - s.cho.batDau}ms linear forwards` }}
          />
        </div>
      </div>
    );
  }

  if (s.dangGui && !s.dot) {
    return (
      <div className={THE}>
        <div className="flex items-start gap-2.5">
          <Loader2 aria-hidden="true" className="mt-0.5 size-4 shrink-0 animate-spin text-bo-muted" />
          <div className="text-[13.5px] font-semibold leading-5 text-bo-heading">{t("Đang gửi lệnh tới máy chủ…")}</div>
        </div>
      </div>
    );
  }

  if (s.dot) {
    const { soXong, tong } = demDot(s);
    const ds = dsKetQuaDot(s);
    if (s.khoi.thuGon) {
      return (
        <div className={cn(RONG, "flex justify-end")}>
          <button
            type="button"
            onClick={() => thuGonKhoi(false)}
            aria-label={t("Mở khối tiến độ đồng bộ")}
            className="flex h-10 items-center gap-2.5 rounded-full border border-bo-border bg-bo-surface pr-3 pl-3.5 text-[13px] font-medium text-bo-foreground shadow-[0_8px_24px_rgba(16,24,40,0.12)] outline-none hover:bg-bo-surface-subtle focus-visible:ring-2 focus-visible:ring-bo-primary/30"
          >
            <Loader2 aria-hidden="true" className="size-4 animate-spin text-bo-primary" />
            <span className="tabular-nums">{t("Đang đồng bộ · {{xong}}/{{tong}} kênh", { xong: soXong, tong })}</span>
            <ChevronUp aria-hidden="true" className="size-4 text-bo-muted" />
          </button>
        </div>
      );
    }
    return (
      <div className={THE}>
        <div className="flex items-start gap-2.5">
          <Loader2 aria-hidden="true" className="mt-0.5 size-4 shrink-0 animate-spin text-bo-muted" />
          <div className="min-w-0 flex-1">
            <div className="text-[13.5px] font-semibold leading-5 text-bo-heading">
              {t("Đang đồng bộ {{count}} kênh bán hàng", { count: tong })}
            </div>
            <div className="text-[12.5px] leading-[18px] text-bo-muted tabular-nums">
              {t("{{xong}}/{{tong}} kênh xong · vẫn chạy khi chuyển trang", { xong: soXong, tong })}
            </div>
          </div>
          <button
            type="button"
            onClick={() => thuGonKhoi(true)}
            aria-label={t("Thu gọn")}
            title={t("Thu gọn")}
            className="grid size-6 shrink-0 place-items-center rounded-md text-bo-muted outline-none hover:bg-slate-100 focus-visible:ring-2 focus-visible:ring-bo-primary/30"
          >
            <Minus aria-hidden="true" className="size-3.5" />
          </button>
        </div>
        <div aria-hidden="true" className="mt-2.5 h-1 overflow-hidden rounded bg-slate-100">
          <div className="h-full rounded bg-bo-primary transition-[width] duration-300" style={{ width: `${tong ? (100 * soXong) / tong : 0}%` }} />
        </div>
        <ul aria-hidden="true" className="mt-2 border-t border-bo-border pt-1">
          {ds.map(([ma, p]) => (
            <DongKenh key={ma} ma={ma} phien={p} loiNgay={ma in (s.dot.loiNgay ?? {})} daXong={false} />
          ))}
          {(s.dot.boQua ?? []).map((ma) => (
            <DongBoQua key={ma} ma={ma} />
          ))}
        </ul>
        {s.hoiDung ? (
          <div className="-mx-3.5 mt-2 -mb-3 rounded-b-[10px] border-t border-bo-border bg-red-50/60 px-3.5 py-2.5">
            <div className="text-[12.5px] leading-[18px]">{t("Dừng các kênh đang chạy? SKU đã đẩy vẫn giữ trên sàn.")}</div>
            <div className="mt-2 flex justify-end gap-2">
              <button
                type="button"
                onClick={() => hoiDung(false)}
                className={cn(NUT_CHU, "border border-bo-border bg-bo-surface px-2.5 text-bo-foreground hover:bg-bo-surface-subtle")}
              >
                {t("Tiếp tục chạy")}
              </button>
              <button type="button" onClick={() => void dungTatCa()} className={cn(NUT_CHU, "bg-bo-danger px-2.5 text-white hover:bg-red-700")}>
                {t("Dừng đồng bộ")}
              </button>
            </div>
          </div>
        ) : (
          <div className="mt-1 flex justify-end">
            <button
              type="button"
              disabled={s.dangDung}
              onClick={() => hoiDung(true)}
              className={cn(NUT_CHU, "-mr-2 text-bo-danger hover:bg-red-50 disabled:opacity-60")}
            >
              {s.dangDung ? t("Đang dừng…") : t("Dừng đồng bộ")}
            </button>
          </div>
        )}
      </div>
    );
  }

  const kq = s.ketQua;
  if (!kq) return null;
  const { tom } = kq;
  const Icon = ICON_KET_QUA[tom.loai];
  const ketThuc = kq.dsKenh.map(({ phien }) => phien?.ketThuc).filter(Boolean).sort().pop();
  const phu = tom.loai === "ok" || tom.loai === "dung" ? tom.moTa : ketThuc ? t("Xong lúc {{gio}}", { gio: formatDateTime(ketThuc, { withYear: false }) }) : null;
  const hienDong = tom.loai !== "ok";
  return (
    <div className={THE} {...giuLai}>
      <div className="flex items-start gap-2.5">
        <Icon aria-hidden="true" className={cn("mt-0.5 size-4 shrink-0", MAU_KET_QUA[tom.loai])} />
        <div className="min-w-0 flex-1">
          <div className="text-[13.5px] font-semibold leading-5 text-bo-heading">{tom.tieuDe}</div>
          {phu ? <div className="text-[12.5px] leading-[18px] text-bo-muted">{phu}</div> : null}
        </div>
        <button
          type="button"
          onClick={dongKhoi}
          aria-label={t("Đóng thông báo")}
          className="grid size-6 shrink-0 place-items-center rounded-md text-bo-muted outline-none hover:bg-slate-100 focus-visible:ring-2 focus-visible:ring-bo-primary/30"
        >
          <X aria-hidden="true" className="size-3.5" />
        </button>
      </div>
      {hienDong ? (
        <>
          <ul className="mt-2 border-t border-bo-border pt-1">
            {kq.dsKenh.map(({ ma, phien, loiNgay }) => (
              <DongKenh key={ma} ma={ma} phien={phien} loiNgay={loiNgay} daXong />
            ))}
            {kq.boQua.map((ma) => (
              <DongBoQua key={ma} ma={ma} />
            ))}
          </ul>
          <div className="mt-1 flex justify-end">
            <button type="button" onClick={henDongBo} className={cn(NUT_CHU, "-mr-2 text-bo-primary hover:bg-bo-primary-soft")}>
              {t("Đồng bộ lại")}
            </button>
          </div>
        </>
      ) : giu ? null : (
        <div aria-hidden="true" className="absolute inset-x-3 bottom-1 h-[2px] overflow-hidden rounded bg-slate-100">
          <div className="h-full origin-left bg-bo-success/60" style={{ animation: `fc-dem-nguoc ${TU_TAT_MS}ms linear forwards` }} />
        </div>
      )}
    </div>
  );
}

/**
 * Nút ⟳ cạnh dấu "+" ở tiêu đề nhóm KÊNH BÁN HÀNG trên menu trái (chỉ quản trị viên, có ít nhất một sàn đã kết nối).
 * Bấm: đếm ngược 3 giây có Hủy rồi mới chạy; đang chạy thì mở khối tiến độ; lần trước còn lỗi chưa xem thì có chấm màu.
 * `thuGon`: menu đang thu gọn thành dải biểu tượng (nút 36px như mục menu); `onTooltip`: chú thích nổi của dải thu gọn;
 * `onBam`: gọi thêm sau khi bấm (menu trượt trên điện thoại tự đóng để thấy khối ở góc thông báo).
 */
export function NutDongBoMenu({ thuGon = false, onBam, onTooltip, onAnTooltip }) {
  const laQuanTriVien = hasAnyRole([ROLES.QUAN_TRI_VIEN]);
  const kenhDaKetNoi = useKenhDaKetNoi();
  const s = useTrangThaiDongBoTatCa();
  const chay = Boolean(s.dot) || s.dangGui;
  if (!laQuanTriVien || (!kenhDaKetNoi.length && !chay)) return null;
  const { soXong, tong } = demDot(s);
  const nhan = s.dot
    ? t("Đang đồng bộ · {{xong}}/{{tong}} kênh", { xong: soXong, tong })
    : s.dangGui || s.cho
      ? t("Sắp đồng bộ các kênh bán hàng")
      : s.chuaXem
        ? t("Xem kết quả đồng bộ lần trước")
        : t("Đồng bộ tất cả kênh bán hàng");
  const sang = chay || Boolean(s.cho) || Boolean(s.khoi);
  return (
    <button
      type="button"
      data-nut-dong-bo=""
      onClick={() => {
        bamNutMenu();
        onBam?.();
      }}
      aria-label={nhan}
      title={thuGon ? undefined : nhan}
      {...(thuGon
        ? { onPointerOver: (e) => onTooltip?.(e, nhan), onPointerOut: onAnTooltip, onFocus: (e) => onTooltip?.(e, nhan), onBlur: onAnTooltip }
        : {})}
      className={cn(
        "relative grid size-[22px] shrink-0 place-items-center rounded-md outline-hidden transition-colors focus-visible:ring-2 focus-visible:ring-blue-300 group-data-[collapsible=icon]:size-9",
        sang ? "bg-bo-sidebar-active text-bo-sidebar-icon-active" : "text-bo-sidebar-muted hover:bg-bo-sidebar-hover hover:text-white",
      )}
    >
      <RefreshCw
        aria-hidden="true"
        strokeWidth={2.4}
        className={cn("size-3.5 group-data-[collapsible=icon]:size-[18px]", chay && "animate-spin motion-reduce:animate-none")}
      />
      {s.chuaXem && !chay && !s.khoi ? (
        <span
          aria-hidden="true"
          className={cn("absolute -top-0.5 -right-0.5 size-2 rounded-full ring-2 ring-bo-sidebar", s.chuaXem === "loi" ? "bg-bo-danger" : "bg-amber-500")}
        />
      ) : null}
    </button>
  );
}
