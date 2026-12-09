import { useEffect, useRef, useState } from "react";
import { Ban, ChevronDown, ChevronRight, Flame, Leaf, Lock, ShieldCheck, Sparkles } from "lucide-react";
import { Dialog, DialogContent, DialogDescription, DialogTitle } from "@/components/ui/dialog";
import { Button } from "@/components/ui/button";
import { t } from "@/i18n";
import { cn } from "@/lib/utils";
import { ANH_XA_MUC_BAN, LUA_CHON_KICH_BAN, MUC_PHUC_VU, O_SO_NGAY_CACH_TINH } from "@/constants/goiYNhapHang";
import CongThucTinh from "./CongThuc";
import { khacCauHinh } from "./goiYNhap";

const BIEU_TUONG = { BY_ABC_CLASS: Sparkles, PRESET_02_PEAK: Flame, PRESET_01_STANDARD: ShieldCheck, PRESET_03_LEAN: Leaf, PRESET_04_PHASE_OUT: Ban };
const MAU_CHAM = Object.fromEntries(LUA_CHON_KICH_BAN.filter((x) => x.preset).map((x) => [x.preset, x.mau]));

function docSoNguyen(chuoi, min, max) {
  const s = String(chuoi ?? "").trim();
  if (!/^-?\d+$/.test(s)) return null;
  const n = Number(s);
  return n < min || n > max ? null : n;
}

/**
 * Hộp Cách tính gợi ý: chọn kịch bản, mức độ phục vụ, các số ngày. Đổi ở đây thì bảng xem trước ngay (tính trên trình
 * duyệt, chưa gọi máy chủ); bấm "Lưu và tính lại" mới lưu và tính lại toàn hệ thống. Công thức gấp sẵn ở cuối hộp.
 * Nhân viên kho chỉ xem.
 */
export default function HopCachTinh({ open, onOpenChange, cauHinhLuu, nhap, onDoiNhap, coTheSua, dangLuu, onLuu, moCongThuc }) {
  const [chuoi, setChuoi] = useState({});
  const [xemCongThuc, setXemCongThuc] = useState(false);
  const congThucRef = useRef(null);

  useEffect(() => {
    if (!open) return;
    setChuoi(Object.fromEntries(O_SO_NGAY_CACH_TINH.map(({ khoa: k }) => [k, String(nhap?.[k] ?? "")])));
    setXemCongThuc(Boolean(moCongThuc));
    // chỉ chạy lúc mở hộp: các lần gõ sau không ghi đè chữ đang nhập
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [open]);

  useEffect(() => {
    if (open && moCongThuc && xemCongThuc) {
      const id = setTimeout(() => congThucRef.current?.scrollIntoView({ block: "start", behavior: "smooth" }), 120);
      return () => clearTimeout(id);
    }
    return undefined;
  }, [open, moCongThuc, xemCongThuc]);

  if (!nhap) return null;
  const loi = Object.fromEntries(
    O_SO_NGAY_CACH_TINH.map(({ khoa: k, min, max }) => [k, chuoi[k] !== undefined && docSoNguyen(chuoi[k], min, max) === null]),
  );
  const coLoi = Object.values(loi).some(Boolean);
  const doi = khacCauHinh(nhap, cauHinhLuu);
  const doiSoNgayQuanSat = String(nhap.observationDaysN) !== String(cauHinhLuu?.observationDaysN);
  const dangChon = (mode, preset) => nhap.mode === mode && (mode === "BY_ABC_CLASS" || nhap.globalPresetCode === preset);
  const mucDangChon = MUC_PHUC_VU.find((m) => Math.abs(m.z - Number(nhap.serviceLevelZ)) < 1e-6);
  const khoa = !coTheSua || dangLuu;

  const doiSo = (k, min, max, giaTri) => {
    setChuoi((c) => ({ ...c, [k]: giaTri }));
    const n = docSoNguyen(giaTri, min, max);
    if (n !== null) onDoiNhap({ ...nhap, [k]: n });
  };
  const hoanTac = () => {
    onDoiNhap({ ...cauHinhLuu });
    setChuoi(Object.fromEntries(O_SO_NGAY_CACH_TINH.map(({ khoa: k }) => [k, String(cauHinhLuu?.[k] ?? "")])));
  };

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="flex max-h-[calc(100dvh-48px)] w-[880px] max-w-[calc(100%-32px)] flex-col gap-0 overflow-hidden rounded-xl p-0 sm:max-w-[880px]">
        <div className="border-b border-bo-border px-5 py-3.5 pr-12">
          <DialogTitle className="text-base font-semibold text-bo-heading">{t("Cách tính gợi ý")}</DialogTitle>
          <DialogDescription className="text-xs text-bo-muted">
            {coTheSua
              ? t("Áp cho mọi mã khi tính lại. Đổi ở đây thì bảng xem trước ngay, bấm Lưu mới áp dụng.")
              : t("Cách hệ thống đang tính số gợi ý cho mọi mã.")}
          </DialogDescription>
        </div>

        <div className="min-h-0 flex-1 overflow-y-auto">
          <div className="grid items-stretch gap-5 p-5 md:grid-cols-2">
            <section className="flex flex-col">
              <div className="mb-2 flex h-5 items-center justify-between">
                <h3 className="text-sm font-semibold text-bo-heading">{t("Kịch bản nhập hàng")}</h3>
                {coTheSua ? <span className="text-xs text-bo-muted">{t("Chọn một")}</span> : null}
              </div>
              <div role="radiogroup" aria-label={t("Kịch bản nhập hàng")} className="flex flex-1 flex-col divide-y divide-bo-border overflow-hidden rounded-lg border border-bo-border">
                {LUA_CHON_KICH_BAN.map(({ mode, preset, ten, moTa, mau }) => {
                  const Icon = BIEU_TUONG[preset ?? mode];
                  const on = dangChon(mode, preset);
                  return (
                    <button
                      key={ten}
                      type="button"
                      role="radio"
                      aria-checked={on}
                      aria-label={t(ten)}
                      disabled={khoa}
                      onClick={() => onDoiNhap({ ...nhap, mode, ...(preset ? { globalPresetCode: preset } : {}) })}
                      className={cn(
                        "flex flex-1 items-center gap-3 px-3.5 py-2.5 text-left transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-inset focus-visible:ring-bo-primary/30 disabled:cursor-default",
                        on ? "bg-bo-primary-soft/60" : !khoa && "cursor-pointer hover:bg-slate-50",
                        khoa && !on && "opacity-70",
                      )}
                    >
                      <span className={cn("size-4 shrink-0 rounded-full border", on ? "border-[5px] border-bo-primary" : "border-slate-300 bg-white")} />
                      <span className={cn("grid size-8 shrink-0 place-items-center rounded-md border border-bo-border bg-white", on ? "text-bo-primary" : "text-slate-500")}>
                        <Icon className="size-[17px]" aria-hidden="true" />
                      </span>
                      <span className="min-w-0 flex-1">
                        <span className="flex items-center gap-2 text-sm font-medium text-bo-heading">
                          {t(ten)}
                          {mau ? <span className="inline-block size-1.5 rounded-full" style={{ background: mau }} /> : null}
                        </span>
                        <span className="block text-xs text-bo-muted">{t(moTa)}</span>
                        {mode === "BY_ABC_CLASS" ? (
                          <span className="mt-1 flex flex-wrap items-center gap-x-2.5 gap-y-0.5">
                            {ANH_XA_MUC_BAN.map(({ preset: p, label: chu }) => (
                              <span key={p} className="inline-flex items-center gap-1.5 whitespace-nowrap text-xs text-bo-foreground">
                                <span className="inline-block size-2 shrink-0 rounded-full" style={{ background: MAU_CHAM[p] }} />
                                {t(chu)}
                              </span>
                            ))}
                          </span>
                        ) : null}
                      </span>
                    </button>
                  );
                })}
              </div>
            </section>

            <section className="flex flex-col">
              <div className="mb-2 flex h-5 items-center">
                <h3 className="text-sm font-semibold text-bo-heading">{t("Mức độ phục vụ")}</h3>
              </div>
              <div role="radiogroup" aria-label={t("Mức độ phục vụ")} className="grid grid-cols-4 gap-1 rounded-lg border border-bo-border bg-bo-surface-subtle p-1">
                {MUC_PHUC_VU.map((m) => {
                  const on = mucDangChon?.z === m.z;
                  return (
                    <button
                      key={m.z}
                      type="button"
                      role="radio"
                      aria-checked={on}
                      aria-label={`${t(m.ten)} ${m.pt}`}
                      disabled={khoa}
                      onClick={() => onDoiNhap({ ...nhap, serviceLevelZ: m.z })}
                      className={cn(
                        "flex h-11 flex-col items-center justify-center rounded-md leading-tight focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-bo-primary/30 disabled:cursor-default",
                        on ? "bg-white text-bo-heading shadow-xs ring-1 ring-bo-border" : "text-bo-muted",
                        !khoa && !on && "cursor-pointer hover:text-bo-heading",
                      )}
                    >
                      <span className={cn("text-sm", on && "font-semibold")}>{t(m.ten)}</span>
                      <span className="text-[11px] tabular-nums">{m.pt}</span>
                    </button>
                  );
                })}
              </div>
              <p className="mb-4 mt-1.5 text-xs text-bo-muted">
                {t("Khả năng không hết hàng trong lúc chờ hàng về.")} {mucDangChon ? t(mucDangChon.phu) : ""} {t("Áp cho kịch bản Bình thường.")}
              </p>

              <div className="mb-2 flex h-5 items-center">
                <h3 className="text-sm font-semibold text-bo-heading">{t("Số ngày")}</h3>
              </div>
              <div className="flex flex-1 flex-col divide-y divide-bo-border overflow-hidden rounded-lg border border-bo-border">
                {O_SO_NGAY_CACH_TINH.map(({ khoa: k, nhan, donVi, moTa, min, max }) => {
                  const id = `cach-tinh-${k}`;
                  const coLoiO = loi[k];
                  const daDoi = String(nhap[k]) !== String(cauHinhLuu?.[k]);
                  return (
                    <div key={k} className="flex flex-1 items-center gap-3 px-3.5 py-2">
                      <label htmlFor={id} className="min-w-0 flex-1">
                        <span className="block text-sm text-bo-heading">{t(nhan)}</span>
                        <span className={cn("block text-xs", coLoiO ? "text-red-600" : "text-bo-muted")}>
                          {coLoiO
                            ? t("Nhập số nguyên từ {{min}} đến {{max}}", { min, max })
                            : k === "observationDaysN" && doiSoNgayQuanSat
                              ? t("Sức bán theo số ngày mới chỉ thấy sau khi lưu.")
                              : t(moTa)}
                        </span>
                      </label>
                      <input
                        id={id}
                        inputMode="numeric"
                        value={chuoi[k] ?? ""}
                        disabled={khoa}
                        onChange={(e) => doiSo(k, min, max, e.target.value)}
                        aria-invalid={coLoiO || undefined}
                        className={cn(
                          "h-8 w-14 rounded-md border bg-white px-2 text-right text-sm tabular-nums focus:outline-none focus:ring-2 disabled:bg-bo-surface-subtle disabled:text-bo-muted",
                          coLoiO ? "border-red-500 focus:ring-red-500/25" : daDoi ? "border-bo-primary focus:ring-bo-primary/30" : "border-bo-input-border focus:ring-bo-primary/30",
                        )}
                      />
                      <span className="w-14 text-xs text-bo-muted">{t(donVi)}</span>
                    </div>
                  );
                })}
              </div>
            </section>
          </div>

          <div ref={congThucRef} className="border-t border-bo-border px-5 py-3">
            <button
              type="button"
              aria-expanded={xemCongThuc}
              onClick={() => setXemCongThuc((x) => !x)}
              className="inline-flex cursor-pointer items-center gap-1 rounded-sm text-sm font-medium text-bo-muted hover:text-bo-heading focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-bo-primary/30"
            >
              {xemCongThuc ? <ChevronDown className="size-4" aria-hidden="true" /> : <ChevronRight className="size-4" aria-hidden="true" />}
              {t("Công thức tính")}
            </button>
            {xemCongThuc ? (
              <div className="mt-3">
                <CongThucTinh />
              </div>
            ) : null}
          </div>
        </div>

        <div className={cn("flex flex-wrap items-center justify-between gap-2 border-t border-bo-border px-5 py-3", doi && coTheSua ? "bg-amber-50" : "bg-bo-surface-subtle")}>
          {coTheSua ? (
            <>
              <span className={cn("text-xs", coLoi ? "text-red-700" : doi ? "text-amber-900" : "text-bo-muted")}>
                {coLoi ? t("Sửa các ô báo đỏ trước khi lưu") : doi ? t("Bảng đang xem trước, chưa lưu") : t("Chưa có thay đổi")}
              </span>
              <div className="flex gap-2">
                <Button type="button" variant="outline" onClick={hoanTac} disabled={(!doi && !coLoi) || dangLuu} className="border-bo-border bg-white text-bo-heading">
                  {t("Hoàn tác")}
                </Button>
                <Button
                  type="button"
                  onClick={onLuu}
                  disabled={!doi || coLoi || dangLuu}
                  className="bg-bo-primary text-white hover:bg-bo-primary-hover"
                >
                  {dangLuu ? t("Đang lưu…") : t("Lưu và tính lại")}
                </Button>
              </div>
            </>
          ) : (
            <>
              <span className="flex items-center gap-1.5 text-xs text-bo-muted">
                <Lock className="size-3.5" aria-hidden="true" />
                {t("Bạn chỉ xem được. Quản trị viên, quản lý kho hoặc nhân viên mua hàng mới đổi được cách tính.")}
              </span>
              <Button type="button" variant="outline" onClick={() => onOpenChange(false)} className="border-bo-border bg-white text-bo-heading">
                {t("Đóng")}
              </Button>
            </>
          )}
        </div>
      </DialogContent>
    </Dialog>
  );
}
