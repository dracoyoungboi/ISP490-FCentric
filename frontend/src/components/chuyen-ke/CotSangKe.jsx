import { useState } from "react";
import { LayoutGrid, Layers, List, Loader2, MapPin, PackageOpen, Plus, Split, X } from "lucide-react";
import { Button } from "@/components/ui/button";
import { soVN } from "@/components/chung-tu/bangChungTu";
import { cn } from "@/lib/utils";
import { t, tDuLieu } from "@/i18n";
import { PHAN_TRAM_VUOT, conTrongCua, daChiemCua, toiDaVuotCua, tranVuot } from "./chuyenKe";
import { ChamNhan, ThanhSucChua } from "./KeHienThi";
import { viTriKe } from "./nhanKe";

const NUT_CHINH_NHO = "h-8 gap-1.5 bg-bo-primary px-3 text-[13px] text-white hover:bg-bo-primary-hover";
const NUT_PHU_NHO = "h-8 gap-1.5 border-bo-border bg-white text-[13px] text-bo-foreground shadow-xs hover:bg-slate-50";
const NHAN = "text-[11px] font-semibold uppercase tracking-wide text-bo-muted";
const TH = "flex min-h-10 items-center py-1.5 text-[11px] font-semibold uppercase leading-3.5 tracking-wide text-bo-muted";
/** Số kệ gợi ý hiện sẵn; còn lại mở bằng "Xem thêm". */
const GOI_Y_HIEN = 3;
/**
 * Lưới chung của mọi dòng ở cột Kệ đích, cùng nhịp với bảng lô bên trái: # | Kệ · lô đặt lên | Sau khi cất | Cất | ×.
 * Điện thoại bỏ cột "Sau khi cất" (sức chứa ghi dưới mã kệ).
 */
const LUOI = "grid grid-cols-[24px_minmax(0,1fr)_48px_28px] gap-x-3 sm:grid-cols-[24px_minmax(0,1fr)_92px_48px_28px]";
/** Phần dưới dòng (nút xử lý, kệ gợi ý) thụt vào thẳng cột Kệ. */
const THUT = "ml-9";

function OSo({ so, cho }) {
  return cho ? (
    <span className="grid size-6 place-items-center rounded-md border border-dashed border-amber-400 bg-white text-xs font-bold text-bo-warning">{so}</span>
  ) : (
    <span className="grid size-6 place-items-center rounded-md bg-bo-primary-soft text-xs font-bold text-bo-primary-strong">{so}</span>
  );
}

/** Chữ phụ của một lô: lượt chỉ một mã hàng thì màu / cỡ (tên đã có ở bảng trái), nhiều mã thì tên đầy đủ. */
function chuLo(x, motMa) {
  if (!motMa) return x.ten;
  return [x.mau, x.kichCo].filter(Boolean).map((v) => tDuLieu(v)).join(" / ") || x.ten;
}

/**
 * Lô đặt lên một kệ (hoặc lô chưa có kệ): mã lô trước (không bị cắt), chữ phụ sau. Một lô thì không ghi số (cột Cất đã
 * có), nhiều lô thì ghi ×số từng lô.
 */
function DsLo({ ds, motMa, mauSo = "text-bo-heading", luonGhiSo = false }) {
  if (!ds?.length) return null;
  const ghiSo = luonGhiSo || ds.length > 1;
  return (
    <ul className="mt-1.5 space-y-0.5 text-xs">
      {ds.map((x) => (
        <li key={x.loHangId} className="flex items-baseline gap-1.5">
          <span className="shrink-0 font-mono font-semibold text-bo-foreground">{x.maLo}</span>
          <span className="min-w-0 flex-1 truncate text-bo-muted">{chuLo(x, motMa)}</span>
          {ghiSo ? <b className={cn("shrink-0 font-semibold tabular-nums", mauSo)}>×{soVN(x.soLuong)}</b> : null}
        </li>
      ))}
    </ul>
  );
}

/** Sức chứa sau khi cất: số / sức chứa, thanh lấp đầy, nhãn Sẽ đầy / Vượt ngay dưới. */
function SauKhiCat({ ke, them = 0, nhan = true }) {
  if (!ke.sucChua) return <span className="text-xs text-bo-muted">{t("Không giới hạn")}</span>;
  const sau = ke.dangChua + them;
  const vuot = daChiemCua(ke) + them > ke.sucChua;
  const day = daChiemCua(ke) + them >= ke.sucChua;
  return (
    <>
      <p className={cn("text-sm font-medium tabular-nums", vuot && nhan ? "text-bo-danger" : "text-bo-heading")}>
        {soVN(sau)}/{soVN(ke.sucChua)}
      </p>
      <ThanhSucChua dangChua={ke.dangChua} them={them} sucChua={ke.sucChua} maKe={ke.maViTri} className="ml-auto mt-1 w-16" />
      {nhan && them > 0 && (vuot || day) ? (
        <p className={cn("mt-1 whitespace-nowrap text-[11px] font-medium", vuot ? "text-bo-danger" : "text-bo-warning")}>
          {vuot ? t("Vượt {{so}}/{{tran}}", { so: soVN(daChiemCua(ke) + them - ke.sucChua), tran: soVN(tranVuot(ke.sucChua)) }) : t("Sẽ đầy")}
        </p>
      ) : null}
    </>
  );
}

/** Một kệ đích đã chọn: mã, vị trí, lô đặt lên, sức chứa sau khi cất, số cất, nút bỏ. */
function DongKeDich({ p, i, lo, motMa, onBo }) {
  const ke = p.ke;
  return (
    <div className={cn(LUOI, "items-start border-b border-bo-border px-4 py-3")}>
      <OSo so={i + 1} />
      <div className="min-w-0">
        <p className="flex flex-wrap items-center gap-x-2 leading-6">
          <span className="font-mono text-sm font-semibold text-bo-heading">{ke.maViTri}</span>
          {p.vuaDoi ? <ChamNhan tone="warn">{t("Vừa thay đổi")}</ChamNhan> : null}
        </p>
        <p className="truncate text-xs text-bo-muted">{viTriKe(ke)}</p>
        {ke.sucChua ? (
          <p className="text-xs tabular-nums text-bo-muted sm:hidden">
            {t("Sau khi cất {{sau}}/{{suc}}", { sau: soVN(ke.dangChua + p.nhan), suc: soVN(ke.sucChua) })}
          </p>
        ) : null}
        <DsLo ds={lo} motMa={motMa} />
      </div>
      <div className="hidden pt-0.5 text-right sm:block">
        <SauKhiCat ke={ke} them={p.nhan} />
      </div>
      <p className="pt-0.5 text-right text-base font-semibold tabular-nums text-bo-heading">+{soVN(p.nhan)}</p>
      <button
        type="button"
        onClick={() => onBo(ke.id)}
        aria-label={t("Bỏ kệ đích {{ma}}", { ma: ke.maViTri })}
        title={t("Bỏ kệ {{ma}}: số của kệ này quay về phần chưa có kệ", { ma: ke.maViTri })}
        className="grid size-7 place-items-center rounded-md text-slate-400 hover:bg-slate-100 hover:text-slate-700"
      >
        <X className="size-4" aria-hidden="true" />
      </button>
    </div>
  );
}

/** Một kệ gợi ý: mã, vị trí (hoặc "đang chứa cùng mã hàng"), số chỗ còn trống. Bấm = chọn kệ đó như khi quét mã. */
function KeGoiY({ k, can, onChon, ban, tenMa, soMa }) {
  const khop = k.bienTheKhop ?? [];
  // Máy chủ trả danh sách mã khớp: ghi rõ mã nào (một mã) hoặc bao nhiêu mã (nhiều mã); bản cũ chỉ có cờ cungMa
  const chuKhop = khop.length
    ? khop.length === 1 && tenMa?.get(khop[0])
      ? t("Đang chứa: {{ten}}", { ten: tenMa.get(khop[0]) })
      : t("Đang chứa {{so}}/{{tong}} mã đang chuyển", { so: soVN(khop.length), tong: soVN(Math.max(soMa ?? 0, khop.length)) })
    : k.cungMa
      ? t("Đang chứa cùng mã hàng")
      : null;
  const cungMa = Boolean(chuKhop);
  const duCho = k.conTrong == null || k.conTrong >= can;
  return (
    <button
      type="button"
      disabled={ban}
      onClick={() => onChon(k.maViTri)}
      className="flex w-full items-center gap-2.5 border-b border-bo-border px-2.5 py-2 text-left last:border-b-0 hover:bg-bo-surface-subtle focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-bo-primary disabled:opacity-60"
    >
      <span className={cn("grid size-6 shrink-0 place-items-center rounded", cungMa ? "bg-bo-primary-soft text-bo-primary-strong" : "text-bo-muted ring-1 ring-bo-border")}>
        {cungMa ? <Layers className="size-3.5" aria-hidden="true" /> : <MapPin className="size-3.5" aria-hidden="true" />}
      </span>
      <span className="w-[72px] shrink-0 truncate font-mono text-sm font-semibold text-bo-heading">{k.maViTri}</span>
      <span className={cn("min-w-0 flex-1 truncate text-xs", cungMa ? "text-bo-primary-strong" : "text-bo-muted")}>{chuKhop ?? viTriKe(k)}</span>
      <span className={cn("shrink-0 text-sm font-semibold tabular-nums", duCho ? "text-bo-success" : "text-bo-warning")}>
        {k.conTrong == null ? t("Không giới hạn") : soVN(k.conTrong)}
      </span>
    </button>
  );
}

/** Bảng kệ gợi ý cho phần chưa có kệ (đủ chỗ xếp trước, đã sắp ở màn). Hiện {@link GOI_Y_HIEN} kệ đầu. */
function GoiYKeDich({ ds, can, dangTai, ban, onChon, tenMa, soMa }) {
  // "Xem thêm" gắn với đúng danh sách lúc bấm: danh sách đổi (đổi kệ nguồn, hàng, vừa chọn một kệ) thì tự thu gọn
  const khoa = ds.map((k) => k.id).join(",");
  const [moKhoa, setMoKhoa] = useState(null);
  const moHet = moKhoa === khoa;
  const hien = moHet ? ds : ds.slice(0, GOI_Y_HIEN);
  const an = ds.length - hien.length;
  return (
    <div className={cn(THUT, "mt-2.5 overflow-hidden rounded-md border border-bo-border bg-white")}>
      <p className={cn(NHAN, "flex h-8 items-center justify-between gap-2 border-b border-bo-border bg-bo-surface-subtle px-2.5")}>
        <span className="flex items-center gap-2">
          {t("Kệ gợi ý")}
          {dangTai ? <Loader2 className="size-3 animate-spin" aria-hidden="true" /> : null}
        </span>
        {ds.length ? <span>{t("Còn trống")}</span> : null}
      </p>
      {ds.length ? (
        <>
          {hien.map((k) => (
            <KeGoiY key={k.id} k={k} can={can} onChon={onChon} ban={ban} tenMa={tenMa} soMa={soMa} />
          ))}
          {an > 0 || moHet ? (
            <button
              type="button"
              onClick={() => setMoKhoa(moHet ? null : khoa)}
              className="flex h-8 w-full items-center px-2.5 text-xs font-medium text-bo-primary-strong hover:bg-bo-surface-subtle"
            >
              {moHet ? t("Thu gọn") : t("Xem thêm {{so}} kệ", { so: soVN(an), count: an })}
            </button>
          ) : null}
        </>
      ) : !dangTai ? (
        <p className="px-2.5 py-2 text-[13px] text-bo-muted">{t("Không còn kệ nào trống. Quét mã kệ đích để chọn kệ khác.")}</p>
      ) : null}
    </div>
  );
}

/**
 * Dòng "Kệ tiếp theo": phần chưa có kệ (lô nào, bao nhiêu), nút cất thêm vào kệ đã chọn còn chỗ (`catThem`) và kệ gợi ý
 * (khi đang xem Gợi ý).
 */
function DongKeTiep({ soTT, conLai, chuaCo, motMa, catThem, onCatThem, goiY, coGoiY, ban }) {
  return (
    <div className="border-b border-bo-border bg-[#fffbf5] px-4 py-3">
      <div className={cn(LUOI, "items-start")}>
        <OSo so={soTT} cho />
        <div className="min-w-0">
          <p className="text-sm font-semibold leading-6 text-bo-heading">{t("Kệ tiếp theo")}</p>
          <p className="text-xs text-bo-muted">{coGoiY ? t("Quét mã kệ hoặc chọn kệ gợi ý") : t("Quét mã kệ hoặc chọn trên sơ đồ bên dưới")}</p>
          <DsLo ds={chuaCo} motMa={motMa} mauSo="text-bo-warning" luonGhiSo={chuaCo.length > 1} />
        </div>
        <p className="hidden pt-0.5 text-right text-sm text-slate-300 sm:block" aria-hidden="true">
          —
        </p>
        <p className="pt-0.5 text-right text-base font-semibold tabular-nums text-bo-warning" title={t("Chưa có kệ")}>
          {soVN(conLai)}
        </p>
        <span />
      </div>
      {catThem ? (
        <div className={cn(THUT, "mt-2.5")}>
          <Button size="sm" variant="outline" className={NUT_PHU_NHO} disabled={ban} onClick={() => onCatThem(catThem.ke)}>
            <Plus className="size-3.5" aria-hidden="true" />
            {t("Cất thêm vào {{ma}} · còn {{so}} chỗ", { ma: catThem.ke.maViTri, so: soVN(catThem.con) })}
          </Button>
        </div>
      ) : null}
      {coGoiY ? goiY : null}
    </div>
  );
}

/**
 * Kệ đích vừa quét mà thiếu chỗ (BA A3), ở đúng chỗ dòng Kệ tiếp theo: tách cất phần còn trống rồi quét thêm kệ, hoặc
 * chọn kệ khác. Quản lý kho / quản trị viên (`duocVuot`) được cất vượt tối đa 10% sức chứa: bấm "Cất vượt sức chứa" thì
 * hỏi lại ngay trong dòng, kèm số sau khi cất; đồng ý mới thêm kệ (`onVuot(soCat)`). Chỗ trống đã trừ hàng chờ nhập.
 */
function DongThieuCho({ thieuCho, duocVuot, onTach, onDoiKe, onVuot }) {
  const [hoiVuot, setHoiVuot] = useState(false);
  const { ke, can } = thieuCho;
  const conTrong = conTrongCua(ke);
  const choNhap = Math.max(0, ke.choNhap ?? 0);
  const tran = tranVuot(ke.sucChua);
  // Cất vượt được bao nhiêu (gồm cả phần còn trống), không quá số đang cần cất
  const catVuot = Math.min(can, toiDaVuotCua(ke));
  const vuotDuoc = catVuot > conTrong;
  const sau = daChiemCua(ke) + catVuot;
  return (
    <div className="border-b border-bo-border bg-bo-warning-soft px-4 py-3" role="alert">
      <div className={cn(LUOI, "items-start")}>
        <OSo so="!" cho />
        <div className="min-w-0">
          <p className="flex flex-wrap items-center gap-x-2 leading-6">
            <span className="font-mono text-sm font-semibold text-bo-heading">{ke.maViTri}</span>
            <span className="rounded-full bg-amber-100 px-2 py-px text-[11px] font-semibold text-amber-800">{t("Thiếu chỗ")}</span>
          </p>
          <p className="text-xs text-amber-900">
            {t("Còn trống {{conTrong}}, cần {{can}}.", { conTrong: soVN(conTrong), can: soVN(can) })}
            {choNhap > 0 ? ` ${t("Đã giữ {{so}} chỗ cho hàng chờ nhập.", { so: soVN(choNhap), count: choNhap })}` : null}
          </p>
        </div>
        <div className="hidden pt-0.5 text-right sm:block">
          <SauKhiCat ke={ke} nhan={false} />
        </div>
        <p className="pt-0.5 text-right text-base font-semibold text-slate-300" aria-hidden="true">
          —
        </p>
        <button
          type="button"
          onClick={onDoiKe}
          aria-label={t("Bỏ kệ vừa quét")}
          className="grid size-7 place-items-center rounded-md text-slate-400 hover:bg-amber-100 hover:text-slate-700"
        >
          <X className="size-4" aria-hidden="true" />
        </button>
      </div>
      <div className={cn(THUT, "mt-2.5")}>
        {hoiVuot ? (
          <div className="rounded-md border border-amber-300 bg-white p-3">
            <p className="text-[13px] font-medium text-bo-heading">
              {t("Cất {{so}} vào {{ma}}: kệ thành {{sau}}/{{suc}}, vượt {{vuot}} (được vượt tối đa {{tran}}, tức {{pt}}% sức chứa).", {
                so: soVN(catVuot),
                ma: ke.maViTri,
                sau: soVN(sau),
                suc: soVN(ke.sucChua),
                vuot: soVN(Math.max(0, sau - ke.sucChua)),
                tran: soVN(tran),
                pt: PHAN_TRAM_VUOT,
              })}
            </p>
            <p className="mt-1 text-xs text-bo-muted">
              {catVuot < can ? `${t("Còn {{so}} sản phẩm xếp kệ tiếp theo.", { so: soVN(can - catVuot), count: can - catVuot })} ` : null}
              {t("Phiếu cần ghi lý do trước khi xác nhận.")}
            </p>
            <div className="mt-2.5 flex flex-wrap gap-2">
              <Button size="sm" className={NUT_CHINH_NHO} onClick={() => onVuot(catVuot)}>
                {t("Đồng ý cất vượt")}
              </Button>
              <Button size="sm" variant="outline" className={NUT_PHU_NHO} onClick={() => setHoiVuot(false)}>
                {t("Hủy")}
              </Button>
            </div>
          </div>
        ) : (
          <>
            <div className="flex flex-wrap items-center gap-2">
              {conTrong > 0 ? (
                <Button size="sm" className={NUT_CHINH_NHO} onClick={onTach}>
                  <Split className="size-3.5" aria-hidden="true" />
                  {t("Cất {{so}}, quét thêm kệ", { so: soVN(conTrong) })}
                </Button>
              ) : null}
              <Button size="sm" variant="outline" className={NUT_PHU_NHO} onClick={onDoiKe}>
                {t("Chọn kệ khác")}
              </Button>
              {duocVuot && vuotDuoc ? (
                <button type="button" onClick={() => setHoiVuot(true)} className="h-8 px-1 text-[13px] font-medium text-bo-warning underline underline-offset-2 hover:text-amber-800">
                  {t("Cất vượt sức chứa")}
                </button>
              ) : null}
            </div>
            {duocVuot && !vuotDuoc ? (
              <p className="mt-2 text-xs text-amber-900">
                {t("Kệ đã vượt tối đa {{tran}} ({{pt}}% sức chứa), không cất vượt thêm được. Tăng sức chứa kệ ở Vị trí kho nếu kệ chứa được nhiều hơn.", {
                  tran: soVN(tran),
                  pt: PHAN_TRAM_VUOT,
                })}
              </p>
            ) : null}
          </>
        )}
      </div>
    </div>
  );
}

/**
 * Nửa "Kệ đích" của khối lượt chuyển, dạng bảng cùng nhịp với bảng lô bên trái: các kệ đã chọn theo thứ tự cất (mỗi
 * kệ đã chốt lô và số), rồi dòng Kệ tiếp theo cho phần chưa có kệ (hoặc dòng Thiếu chỗ khi vừa quét kệ không đủ chỗ —
 * BA A3, quản lý kho được cất vượt tối đa 10%). Tiến độ "đã có kệ đích" nằm ở chân khối, không lặp ở đây.
 * `tong`: số đang chọn; `conLai`: số chưa có kệ; `chuaCo`: lô chưa có kệ `[{ loHangId, maLo, ten, mau, kichCo, soLuong }]`;
 * `catThem`: `{ ke, con }` kệ đã chọn còn chỗ nhận thêm. `coNguon=false`: chỗ giữ chỗ ở màn mở đầu.
 */
export default function CotSangKe({
  coNguon,
  tong,
  conLai,
  phan,
  loTheoKe,
  chuaCo = [],
  catThem,
  tenMa,
  soMa,
  goiY,
  dangTaiGoiY,
  thieuCho,
  duocVuot,
  ban,
  cheDoXem = "goi-y",
  onCheDoXem,
  onChonGoiY,
  onBoDich,
  onTach,
  onDoiKe,
  onVuot,
  className,
}) {
  const dsGoiY = (goiY ?? []).filter((k) => !phan.some((p) => p.ke.id === k.id) && k.id !== thieuCho?.ke?.id);
  const soKe = phan.length;
  const motMa = (soMa ?? 0) <= 1;
  const khu = [...new Set(phan.map((p) => p.ke.khuVuc).filter(Boolean))].map((x) => tDuLieu(x));
  const coHang = coNguon && tong > 0;
  const huongDan = !coNguon
    ? t("Kệ đích sẽ hiện ở đây sau khi chọn hàng.")
    : tong <= 0
      ? t("Chọn số lượng ở bảng bên trái trước.")
      : soKe
        ? [khu.join(", "), t("cất theo thứ tự từ trên xuống")].filter(Boolean).join(" · ")
        : cheDoXem === "so-do"
          ? t("Quét mã kệ hoặc chọn trên sơ đồ bên dưới")
          : t("Quét mã kệ hoặc chọn kệ gợi ý");
  return (
    <div className={cn("min-w-0", className)} role="group" aria-labelledby="ck-sang-ke">
      <div className="border-b border-bo-border px-4 py-3.5 xl:min-h-[94px]">
        <p id="ck-sang-ke" className={NHAN}>
          {t("Kệ đích")}
        </p>
        <p className={cn("mt-0.5 text-lg font-semibold leading-7", soKe ? "text-bo-heading" : "text-slate-400")}>
          {soKe ? t("{{so}} kệ", { so: soVN(soKe), count: soKe }) : t("Chưa chọn kệ")}
        </p>
        <p className="text-[13px] text-bo-muted">{huongDan}</p>
      </div>

      {coHang ? (
        <>
          <div className="flex min-h-10 items-center justify-between gap-3 border-b border-bo-border bg-bo-surface-subtle px-4 py-1.5 text-[13px] text-bo-muted">
            <span>{t("Chọn kệ bằng")}</span>
            {onCheDoXem ? (
              <div className="flex rounded-md border border-bo-border bg-white p-0.5 text-[12px]" role="group" aria-label={t("Cách chọn kệ đích")}>
                {[
                  ["goi-y", <List key="i" className="size-3.5" aria-hidden="true" />, t("Gợi ý")],
                  ["so-do", <LayoutGrid key="i" className="size-3.5" aria-hidden="true" />, t("Sơ đồ")],
                ].map(([ma, icon, ten]) => (
                  <button
                    key={ma}
                    type="button"
                    aria-pressed={cheDoXem === ma}
                    onMouseDown={(e) => e.preventDefault()}
                    onClick={() => onCheDoXem(ma)}
                    className={cn(
                      "flex h-6 items-center gap-1.5 rounded px-2",
                      cheDoXem === ma ? "bg-bo-primary-soft font-medium text-bo-primary-strong" : "text-slate-600 hover:bg-slate-50",
                    )}
                  >
                    {icon}
                    {ten}
                  </button>
                ))}
              </div>
            ) : null}
          </div>
          <div className={cn(LUOI, "items-center border-b border-bo-border px-4")} role="presentation">
            <span />
            <span className={TH}>{t("Kệ · lô đặt lên")}</span>
            <span className={cn(TH, "hidden justify-end whitespace-nowrap sm:flex")}>{t("Sau khi cất")}</span>
            <span className={cn(TH, "justify-end")}>{t("Cất")}</span>
            <span />
          </div>
          {phan.map((p, i) => (
            <DongKeDich key={p.ke.id} p={p} i={i} lo={loTheoKe?.get(p.ke.id)} motMa={motMa} onBo={onBoDich} />
          ))}
          {thieuCho ? (
            <DongThieuCho key={`${thieuCho.ke.id}-${thieuCho.can}`} thieuCho={thieuCho} duocVuot={duocVuot} onTach={onTach} onDoiKe={onDoiKe} onVuot={onVuot} />
          ) : conLai > 0 ? (
            <DongKeTiep
              soTT={soKe + 1}
              conLai={conLai}
              chuaCo={chuaCo}
              motMa={motMa}
              catThem={catThem}
              onCatThem={(ke) => onChonGoiY(ke.maViTri)}
              ban={ban}
              coGoiY={cheDoXem !== "so-do"}
              goiY={<GoiYKeDich ds={dsGoiY} can={conLai} dangTai={dangTaiGoiY} ban={ban} onChon={onChonGoiY} tenMa={tenMa} soMa={soMa} />}
            />
          ) : null}
        </>
      ) : (
        <div className="grid justify-items-center gap-2 px-6 py-10 text-center">
          <span className="grid size-10 place-items-center rounded-full bg-bo-surface-subtle text-slate-400">
            <PackageOpen className="size-5" aria-hidden="true" />
          </span>
          <p className="max-w-[260px] text-[13px] text-bo-muted">
            {coNguon ? t("Hệ thống sẽ gợi ý kệ còn chỗ, ưu tiên kệ đang chứa cùng mã hàng.") : t("Quét kệ nguồn để bắt đầu.")}
          </p>
        </div>
      )}
    </div>
  );
}
