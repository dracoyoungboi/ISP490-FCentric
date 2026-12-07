import { useCallback, useEffect, useMemo, useState } from "react";
import { BarChart3, LineChart as LineChartIcon, RefreshCcw, TrendingUp } from "lucide-react";
import { Area, Bar, CartesianGrid, ComposedChart, Line, Rectangle, ReferenceLine, Tooltip, XAxis, YAxis } from "recharts";
import PageContainer from "@/components/backoffice/PageContainer";
import PageHeader from "@/components/backoffice/PageHeader";
import ErrorState from "@/components/shared/ErrorState";
import KhungBieuDo from "@/components/shared/KhungBieuDo";
import { Skeleton } from "@/components/ui/skeleton";
import { Card, LE, THE } from "@/pages/dashboard/admin/tong-quan-moi/ui";
import { FOCUS } from "@/pages/dashboard/admin/tong-quan-moi/boLoc";
import { MAU2 } from "@/pages/dashboard/admin/tong-quan-moi/mau";
import { parseRoles } from "@/components/settings/settings.config";
import { laKhoAo } from "@/pages/warehouse/loaiKho";
import { khoService, getMineKhoList } from "@/services/khoService";
import { baoCaoDoanhThuService } from "@/services/baoCaoDoanhThuService";
import NutXuatExcel from "@/components/shared/NutXuatExcel";
import useCoQuyenXuatBaoCao from "@/hooks/useCoQuyenXuatBaoCao";
import { cn } from "@/lib/utils";
import { formatAxisMoney, formatCurrency, formatCurrencyCompact, formatNumber, formatPercent } from "@/utils/formatters";
import { KhoangTuyChon, Menu, Muc } from "./BoLocKy";
import { GiaiThichBang, GiaiThichBieuDo, GiaiThichChiSo, KemGiaiThich } from "./GiaiThichDoanhThu";
import KhoiTienThu from "./KhoiTienThu";
import { TheTheoKenh, TheTheoNhanVien } from "./TheKenhNhanVien";
import {
  CHI_SO,
  LOAI_KY,
  MOC_NGAY,
  SO_NAM,
  bienLai,
  cuaToi,
  dongBang,
  duLieuBieuDo,
  khoangMoc,
  ngayVN,
  soGon,
  tenTepExcel,
  thamSo,
  tyLeTang,
} from "./tinhBaoCaoDoanhThu";
import { t } from "@/i18n";

/*
 * Báo cáo doanh thu (bố cục Kiểu 3 như màn Tổng quan, phương án A chốt 27/10/2026):
 * - Dải đầu trang: ô phạm vi (kho, kỳ, giờ số liệu) và 4 chỉ số của kỳ so với cùng kỳ năm trước; chọn chỉ số thì biểu đồ đổi.
 * - Biểu đồ chỉ số theo kỳ (cột / đường), cùng kỳ năm trước là nét đứt xám; bên phải thẻ Tiền thu trong kỳ.
 * - Bảng chi tiết theo kỳ (mới nhất trước), điện thoại thành danh sách.
 * - Xuất Excel do máy chủ dựng (cùng số với màn).
 * Doanh thu tính theo ngày giao hàng, tiền thu theo ngày thu tiền. Kỳ đang chạy so với đúng phần đã qua của cùng kỳ năm trước.
 */

/** "▲ 12,8%" xanh / "▼ 3,1%" đỏ. tyLe null: không có số cùng kỳ. */
function SoVoi({ tyLe, sau = t("so với cùng kỳ") }) {
  if (tyLe == null) return <span className="text-bo-muted">{t("Chưa có số cùng kỳ")}</span>;
  const tang = tyLe >= 0;
  // Điện thoại: cho xuống dòng trong ô chỉ số hẹp thay vì cắt "…"
  return (
    <span className="whitespace-nowrap max-md:whitespace-normal">
      <span className={cn("font-medium", tang ? "text-bo-success" : "text-bo-danger")}>
        <span aria-hidden="true">{tang ? "▲" : "▼"}</span>
        <span className="sr-only">{tang ? t("Tăng") : t("Giảm")}</span> {formatPercent(Math.abs(tyLe))}
      </span>
      {sau ? <span className="text-bo-muted"> {sau}</span> : null}
    </span>
  );
}

/**
 * Dòng nhỏ dưới số Doanh thu: "Gồm thuế GTGT", có số cùng kỳ thì thêm "· ▲ 12,8%" (chữ "so với cùng kỳ" ở title và cho
 * trình đọc màn hình, để dòng vừa ô hẹp).
 */
function GomThue({ tyLe }) {
  return (
    <span className="whitespace-nowrap max-md:whitespace-normal" title={tyLe == null ? undefined : t("so với cùng kỳ")}>
      <span className="text-bo-muted">{t("Gồm thuế GTGT")}</span>
      {tyLe == null ? null : (
        <>
          <span className="text-bo-muted">{" · "}</span>
          <SoVoi sau="" tyLe={tyLe} />
          <span className="sr-only"> {t("so với cùng kỳ")}</span>
        </>
      )}
    </span>
  );
}

function BienLai({ a, b }) {
  const nay = bienLai(a?.loiNhuan, a?.doanhThu);
  const truoc = bienLai(b?.loiNhuan, b?.doanhThu);
  const diem = nay != null && truoc != null ? (nay - truoc) * 100 : null;
  // Điện thoại: cho xuống dòng trong ô chỉ số hẹp thay vì cắt mất chữ "điểm"
  return (
    <span className="whitespace-nowrap max-md:whitespace-normal">
      <span className="text-bo-muted">{t("Biên lãi")} {nay == null ? "—" : formatPercent(nay)}</span>
      {diem == null ? null : (
        <span className={cn("font-medium", diem >= 0 ? "text-bo-success" : "text-bo-danger")}>
          {" · "}<span aria-hidden="true">{diem >= 0 ? "▲" : "▼"}</span>
          <span className="sr-only">{diem >= 0 ? t("tăng") : t("giảm")}</span> {Math.abs(diem).toLocaleString("vi-VN", { maximumFractionDigits: 1 })} {t("điểm")}
        </span>
      )}
    </span>
  );
}

/**
 * Dải đầu trang: ô phạm vi bên trái, 4 chỉ số (chọn được) bên phải — cùng bố cục với Tổng quan. Không có giá vốn (nhân
 * viên bán hàng): Doanh thu, Đơn đã giao và ô "Đơn của bạn" (chỉ xem, không chọn được); khoaKho: ô kho chỉ ghi tên cửa
 * hàng mình làm, không mở danh sách.
 */
function DauTrang({ boLoc, setBoLoc, dsKho, data, loading, gio, onTaiLai, chiSo, setChiSo, coGiaVon, khoaKho, tenKhoKhoa }) {
  const tenKho = khoaKho ? tenKhoKhoa
    : boLoc.khoId ? dsKho.find((k) => String(k.id) === String(boLoc.khoId))?.tenKho ?? t("Kho đã chọn") : t("Tất cả kho");
  const homNay = new Date();
  const namHienTai = homNay.getFullYear();
  const nhanLoai = LOAI_KY.find((x) => x.value === boLoc.loai)?.label;
  const nhanMoc = boLoc.loai === "ngay"
    ? MOC_NGAY.find((x) => x.value === boLoc.moc)?.label
    : boLoc.loai === "nam" ? t("{{soNam}} năm gần nhất", { soNam: boLoc.soNam }) : t("Năm {{nam}}", { nam: boLoc.nam });
  const a = data?.kyNay;
  const b = data?.cungKy;
  const toi = cuaToi(data);
  const phuDoanhThu = <GomThue tyLe={tyLeTang(a?.doanhThu, b?.doanhThu)} />;
  const o = coGiaVon ? [
    { ...CHI_SO[0], gt: a?.doanhThu, phu: phuDoanhThu },
    { ...CHI_SO[1], gt: a?.loiNhuan, phu: <BienLai a={a} b={b} /> },
    { ...CHI_SO[2], gt: a?.giaVon, phu: <span className="text-bo-muted">{a && Number(a.doanhThu) ? t("{{tyLe}} doanh thu", { tyLe: formatPercent(Number(a.giaVon) / Number(a.doanhThu)) }) : "—"}</span> },
    { ...CHI_SO[3], gt: a?.soDon, phu: <span className="text-bo-muted">{a && Number(a.soDon) > 0 ? t("TB {{tb}} / đơn", { tb: formatCurrency(Number(a.doanhThu) / Number(a.soDon)) }) : "—"}</span> },
  ] : [
    { ...CHI_SO[0], gt: a?.doanhThu, phu: phuDoanhThu },
    { ...CHI_SO[3], gt: a?.soDon, phu: <span className="text-bo-muted">{a && Number(a.soDon) > 0 ? t("TB {{tb}} / đơn", { tb: formatCurrency(Number(a.doanhThu) / Number(a.soDon)) }) : "—"}</span> },
    {
      ma: "cuaToi", ten: t("Đơn của bạn"), tien: false, chiXem: true, gt: toi.soDon,
      phu: <span className="text-bo-muted">{Number(toi.soDon) > 0 ? t("{{doanhThu}} · {{tyLe}} doanh thu", { doanhThu: formatCurrencyCompact(toi.doanhThu), tyLe: formatPercent(toi.tyTrong, 0) }) : t("Chưa có đơn đã giao")}</span>,
    },
  ];
  return (
    <div className="@container/dau">
      <section aria-label={t("Phạm vi và kết quả của kỳ")} className="flex min-w-0 flex-col overflow-hidden rounded-lg border border-bo-border bg-bo-surface shadow-[0_1px_2px_rgba(16,24,40,0.04)] @min-[980px]/dau:flex-row">
        <div className="flex min-w-0 flex-col gap-2 border-b border-bo-border bg-bo-surface-subtle px-4 py-3 @min-[980px]/dau:w-[300px] @min-[980px]/dau:shrink-0 @min-[980px]/dau:justify-center @min-[980px]/dau:border-b-0 @min-[980px]/dau:border-r @min-[980px]/dau:px-5">
          {khoaKho ? (
            // Một tên cho kho đang xem ở báo cáo: "Kho: <tên>" (PQ-17, thay nhãn "Cửa hàng bạn làm")
            <span className="flex min-w-0 items-center gap-x-1.5 text-base font-semibold leading-6 text-bo-foreground">
              {dsKho.length === 1 ? <span className="shrink-0 font-normal text-bo-muted">{t("Kho:")}</span> : null}
              <span className="min-w-0 truncate">{tenKho}</span>
            </span>
          ) : (
            <Menu ariaLabel={t("Chọn kho, đang xem: {{tenKho}}", { tenKho })} className={cn(FOCUS, "inline-flex max-w-full cursor-pointer items-center gap-1.5 self-start rounded text-base font-semibold leading-6 text-bo-foreground hover:text-bo-primary-hover")} nhan={tenKho} rong="w-72">
              <Muc chon={!boLoc.khoId} onChon={() => setBoLoc({ khoId: "" })} phu={dsKho.length ? t("{{count}} kho", { count: dsKho.length }) : null} ten={t("Tất cả kho")} />
              {dsKho.map((k) => <Muc key={k.id} chon={String(boLoc.khoId) === String(k.id)} onChon={() => setBoLoc({ khoId: String(k.id) })} ten={k.tenKho} />)}
            </Menu>
          )}
          <div className="flex min-w-0 flex-wrap items-center gap-1.5">
            <Menu ariaLabel={t("Chọn cách xem, đang xem: {{nhanLoai}}", { nhanLoai })} icon nhan={nhanLoai}>
              {LOAI_KY.map((x) => <Muc key={x.value} chon={boLoc.loai === x.value} onChon={() => setBoLoc({ loai: x.value })} ten={x.label} />)}
            </Menu>
            <Menu ariaLabel={t("Chọn kỳ, đang xem: {{nhanMoc}}", { nhanMoc })} nhan={nhanMoc}>
              {boLoc.loai === "ngay" ? MOC_NGAY.map((x) => {
                const k = x.value === "tuy-chon" ? null : khoangMoc(x.value, homNay);
                return (
                  <Muc key={x.value} chon={boLoc.moc === x.value} onChon={() => setBoLoc({ moc: x.value, khoang: khoangMoc(x.value, homNay, boLoc.khoang) })}
                    phu={k ? `${ngayVN(k.tuNgay)} – ${ngayVN(k.denNgay)}` : null} ten={x.label} />
                );
              }) : boLoc.loai === "nam" ? SO_NAM.map((n) => (
                <Muc key={n} chon={boLoc.soNam === n} onChon={() => setBoLoc({ soNam: n })} phu={`${namHienTai - n + 1} – ${namHienTai}`} ten={t("{{n}} năm gần nhất", { n })} />
              )) : Array.from({ length: 6 }, (_, i) => namHienTai - i).map((y) => (
                <Muc key={y} chon={boLoc.nam === y} onChon={() => setBoLoc({ nam: y })} ten={t("Năm {{y}}", { y })} />
              ))}
            </Menu>
          </div>
          {boLoc.loai === "ngay" && boLoc.moc === "tuy-chon" ? (
            <KhoangTuyChon khoang={boLoc.khoang} onDoi={(k) => setBoLoc({ khoang: k })} />
          ) : null}
          <span className="text-xs text-bo-muted">
            {data ? `${ngayVN(data.tuNgay)} – ${ngayVN(data.denNgay)}` : " "}
            {gio ? t(" · lúc {{gio}} · ", { gio }) : " · "}
            <button className={cn(FOCUS, "inline-flex cursor-pointer items-center gap-1 rounded font-medium text-bo-primary hover:underline")} onClick={onTaiLai} type="button">
              <RefreshCcw className={cn("size-3", loading && "animate-spin")} aria-hidden="true" />{t("Cập nhật", { context: "lam_moi" })}
            </button>
          </span>
        </div>
        <div className={cn("grid min-w-0 flex-1 grid-cols-2", o.length === 3 ? "@min-[640px]/dau:grid-cols-3" : "@min-[640px]/dau:grid-cols-4")}>
          {/* Thẻ chọn nằm trong tablist (display: contents để vẫn xếp theo lưới); ô "Đơn của bạn" chỉ xem nên ở ngoài */}
          <div role="tablist" aria-label={t("Chỉ số của kỳ, chọn để xem trên biểu đồ")} className="contents">
          {o.filter((c) => !c.chiXem).map((c, i) => {
            const on = !c.chiXem && chiSo === c.ma;
            const so = c.tien ? soGon(c.gt) : { so: formatNumber(Number(c.gt) || 0), donVi: t("đơn") };
            const lop = cn(
              // Điện thoại: lề ngang hẹp hơn để dòng so sánh dưới số không bị cắt
              "flex min-w-0 flex-col gap-0.5 border-b-2 px-4 py-3 text-left transition-colors @min-[640px]/dau:px-5 max-md:px-3",
              i % 2 === 1 && "border-l border-l-[#eef1f5]",
              i >= 2 && "border-t border-t-[#eef1f5] @min-[640px]/dau:border-t-0 @min-[640px]/dau:border-l @min-[640px]/dau:border-l-[#eef1f5]",
              // Ô thứ ba của dải 3 ô: điện thoại chiếm cả hàng thứ hai
              o.length === 3 && i === 2 && "col-span-2 @min-[640px]/dau:col-span-1",
              on ? "border-b-bo-primary bg-[#f5f9ff]" : "border-b-transparent",
            );
            const noiDung = (
              <>
                <span className="-my-1 flex min-w-0 items-center gap-0.5">
                  <span className={cn("truncate text-sm", on ? "font-medium text-bo-foreground" : "text-bo-muted")}>{c.ten}</span>
                  <GiaiThichChiSo coGiaVon={coGiaVon} ma={c.ma} />
                </span>
                {loading && !data ? (
                  <span className="flex flex-col gap-1.5 py-1" aria-hidden="true">
                    <Skeleton className="h-6 w-3/4 bg-slate-100" />
                    <Skeleton className="h-3 w-1/2 bg-slate-100" />
                  </span>
                ) : (
                  <>
                    <span className="truncate whitespace-nowrap text-xl font-bold leading-7 tracking-[-0.025em] text-bo-foreground @min-[800px]/dau:text-2xl @min-[800px]/dau:leading-8">
                      {data ? so.so : "—"}<span className="ml-1 text-sm font-medium tracking-normal text-bo-muted">{data ? so.donVi : ""}</span>
                    </span>
                    <span className="min-h-4 truncate text-xs max-md:whitespace-normal">{data ? c.phu : null}</span>
                  </>
                )}
              </>
            );
            // Ô chỉ số là div role="tab" (không phải <button>) vì bên trong có nút chữ "i" — nút lồng trong nút không hợp lệ
            return (
              <div
                key={c.ma}
                role="tab"
                tabIndex={0}
                aria-selected={on}
                aria-controls="bc-bieu-do"
                onClick={() => setChiSo(c.ma)}
                onKeyDown={(e) => {
                  if (e.key === "Enter" || e.key === " ") {
                    e.preventDefault();
                    setChiSo(c.ma);
                  }
                }}
                className={cn(FOCUS, lop, "cursor-pointer", !on && "hover:bg-bo-surface-subtle")}
              >
                {noiDung}
              </div>
            );
          })}
          </div>
          {o.filter((c) => c.chiXem).map((c) => {
            const i = o.indexOf(c);
            const so = { so: formatNumber(Number(c.gt) || 0), donVi: t("đơn") };
            return (
              <div
                key={c.ma}
                className={cn(
                  "flex min-w-0 flex-col gap-0.5 border-b-2 border-b-transparent px-4 py-3 @min-[640px]/dau:px-5 max-md:px-3",
                  i % 2 === 1 && "border-l border-l-[#eef1f5]",
                  i >= 2 && "border-t border-t-[#eef1f5] @min-[640px]/dau:border-t-0 @min-[640px]/dau:border-l @min-[640px]/dau:border-l-[#eef1f5]",
                  o.length === 3 && i === 2 && "col-span-2 @min-[640px]/dau:col-span-1",
                )}
              >
                <span className="truncate text-sm text-bo-muted">{c.ten}</span>
                {loading && !data ? (
                  <span className="flex flex-col gap-1.5 py-1" aria-hidden="true">
                    <Skeleton className="h-6 w-3/4 bg-slate-100" />
                    <Skeleton className="h-3 w-1/2 bg-slate-100" />
                  </span>
                ) : (
                  <>
                    <span className="truncate whitespace-nowrap text-xl font-bold leading-7 tracking-[-0.025em] text-bo-foreground @min-[800px]/dau:text-2xl @min-[800px]/dau:leading-8">
                      {data ? so.so : "—"}<span className="ml-1 text-sm font-medium tracking-normal text-bo-muted">{data ? so.donVi : ""}</span>
                    </span>
                    <span className="min-h-4 truncate text-xs max-md:whitespace-normal">{data ? c.phu : null}</span>
                  </>
                )}
              </div>
            );
          })}
        </div>
      </section>
    </div>
  );
}

function TipBieuDo({ active, payload, fmt, coTruoc }) {
  if (!active || !payload?.length) return null;
  const d = payload[0].payload;
  if (d.nay == null) {
    return (
      <div className="min-w-[180px] rounded-lg border border-bo-border bg-bo-surface p-3 text-xs shadow-sm">
        <p className="font-semibold text-bo-foreground">{d.nhanDay}</p>
        <p className="mt-1 text-bo-muted">{t("Chưa tới kỳ này")}</p>
      </div>
    );
  }
  const tang = coTruoc ? tyLeTang(d.nay, d.truoc) : null;
  return (
    <div className="min-w-[180px] rounded-lg border border-bo-border bg-bo-surface p-3 text-xs shadow-sm">
      <p className="mb-2 font-semibold text-bo-foreground">{d.nhanDay}</p>
      <p className="flex justify-between gap-4"><span className="text-bo-muted">{t("Kỳ này")}</span><b className="tabular-nums text-bo-foreground">{fmt(d.nay)}</b></p>
      {coTruoc ? <p className="mt-1 flex justify-between gap-4"><span className="text-bo-muted">{t("Cùng kỳ năm trước")}</span><span className="tabular-nums">{fmt(d.truoc)}</span></p> : null}
      {tang != null ? <p className="mt-1.5"><SoVoi sau="" tyLe={tang} /></p> : null}
    </div>
  );
}

/**
 * Cột của biểu đồ cột: Recharts đưa cột âm với height < 0 (vẽ từ đỉnh số âm ngược lên mốc 0), thuộc tính height âm thì
 * trình duyệt báo lỗi. Đổi về y ở mốc 0 và height dương; bo hai góc ở đầu xa mốc 0 (cột dương bo trên, cột âm bo dưới).
 */
function CotBieuDo({ x, y, width, height, fill }) {
  if (!height || !width) return null;
  const am = height < 0;
  return <Rectangle fill={fill} height={Math.abs(height)} radius={am ? [0, 0, 3, 3] : [3, 3, 0, 0]} width={width} x={x} y={am ? y + height : y} />;
}

const KIEU = [
  { value: "cot", ten: t("Biểu đồ cột"), icon: BarChart3 },
  { value: "duong", ten: t("Biểu đồ đường"), icon: LineChartIcon },
];

function TheBieuDo({ data, chiSo, loading, loi, onTaiLai, className }) {
  const [kieu, setKieu] = useState("cot");
  const cs = CHI_SO.find((c) => c.ma === chiSo);
  const rows = useMemo(() => duLieuBieuDo(data, chiSo), [data, chiSo]);
  const coTruoc = data?.loai !== "nam";
  const trong = !rows.some((r) => r.nay || r.truoc);
  const fmt = cs.tien ? formatCurrency : (v) => t("{{soDon}} đơn", { soDon: formatNumber(v), count: v });
  const moiKy = data?.loai === "ngay" ? t("ngày") : data?.loai === "nam" ? t("năm") : t("tháng");
  // Nhiều ngày: thưa nhãn trục để không chồng chữ; luôn có nhãn kỳ cuối, bỏ nhãn liền trước nếu quá sát
  const buoc = rows.length > 12 ? Math.ceil(rows.length / 6) : 1;
  const viTri = rows.map((_, i) => i).filter((i) => i % buoc === 0);
  const cuoi = rows.length - 1;
  if (cuoi >= 0 && viTri[viTri.length - 1] !== cuoi) {
    if (cuoi - viTri[viTri.length - 1] < buoc / 2) viTri.pop();
    viTri.push(cuoi);
  }
  const nhanX = viTri.map((i) => rows[i].nhan);
  // Kỳ có hàng trả, hàng hoàn nhiều hơn hàng bán thì số âm: trục dọc tự mở xuống dưới 0 (miền mặc định [0, auto] lấy
  // min(0, số nhỏ nhất)), cột âm vẽ từ mốc 0 xuống, vùng của biểu đồ đường tô về mốc 0. Kẻ thêm vạch 0 đậm hơn lưới
  // để thấy rõ phần âm; nhãn trục có dấu trừ nên trục rộng thêm.
  const coAm = rows.some((r) => Number(r.nay) < 0 || Number(r.truoc) < 0);
  return (
    <Card
      bodyClassName={cn(LE, "pb-4 pt-3.5")}
      className={className}
      error={Boolean(loi)}
      id="bc-bieu-do"
      loading={loading && !data}
      onRetry={onTaiLai}
      right={trong ? null : (
        <div role="group" aria-label={t("Cách xem")} className="inline-flex rounded-md bg-slate-100 p-0.5">
          {KIEU.map((x) => {
            const Icon = x.icon;
            const on = kieu === x.value;
            return (
              <button key={x.value} type="button" aria-pressed={on} aria-label={x.ten} title={x.ten} onClick={() => setKieu(x.value)}
                className={cn("grid h-6 w-7 cursor-pointer place-items-center rounded text-bo-muted hover:text-bo-foreground", FOCUS, on && "bg-bo-surface text-bo-primary shadow-[0_1px_2px_rgba(0,0,0,0.08)] hover:text-bo-primary")}>
                <Icon className="size-4" aria-hidden="true" />
              </button>
            );
          })}
        </div>
      )}
      scope={<KemGiaiThich chu={cs.tien ? t("đồng, gồm thuế GTGT") : t("đơn")}><GiaiThichBieuDo coTruoc={coTruoc} moiKy={moiKy} /></KemGiaiThich>}
      title={t("{{ten}} theo {{moiKy}}", { ten: cs.ten, moiKy })}
    >
      {trong ? (
        <div className="flex h-[260px] flex-col items-center justify-center gap-2 text-center text-[13px] text-bo-muted">
          <TrendingUp className="size-5 text-slate-400" aria-hidden="true" />
          {t("Chưa có đơn đã giao trong kỳ này và cùng kỳ năm trước.")}
        </div>
      ) : (
        <>
          <div className="mb-3.5 flex flex-wrap items-center gap-x-5 gap-y-1.5 text-xs leading-4 text-bo-muted">
            <span className="inline-flex items-center gap-2 whitespace-nowrap">
              {kieu === "cot" ? <i className="inline-block size-2.5 rounded-[2px] bg-bo-primary" aria-hidden="true" /> : <i className="inline-block w-4 border-t-2 border-bo-primary" aria-hidden="true" />}
              <b className="font-medium text-bo-foreground">{t("Kỳ này")}</b>
            </span>
            {coTruoc ? (
              <span className="inline-flex flex-wrap items-center gap-x-2">
                <i className="inline-block w-4 border-t-2 border-dashed" style={{ borderColor: MAU2.kyTruoc }} aria-hidden="true" />
                <b className="font-medium text-bo-foreground">{t("Cùng kỳ năm trước")}</b>
                {data ? <span className="whitespace-nowrap">{`${ngayVN(data.tuNgayCungKy)} – ${ngayVN(data.denNgayCungKy)}`}</span> : null}
              </span>
            ) : null}
          </div>
          <div className="h-[260px] @max-[520px]:h-[200px]" role="figure" aria-label={t("{{ten}} theo {{moiKy}}{{soSanh}}. Số từng {{moiKy}} có ở bảng Chi tiết bên dưới.", { ten: cs.ten, moiKy, soSanh: coTruoc ? t(", so với cùng kỳ năm trước") : "" })}>
            <KhungBieuDo>
              <ComposedChart accessibilityLayer barCategoryGap="30%" data={rows} margin={{ top: 8, right: 18, bottom: 0, left: 0 }}>
                <CartesianGrid stroke={MAU2.luoi} vertical={false} />
                <XAxis axisLine={{ stroke: MAU2.truc }} dataKey="nhan" interval={0} tick={{ fill: MAU2.chu, fontSize: 12 }} tickLine={false} tickMargin={8} ticks={nhanX} />
                <YAxis axisLine={false} tick={{ fill: MAU2.chu, fontSize: 12 }} tickFormatter={cs.tien ? formatAxisMoney : (v) => formatNumber(v)} tickLine={false} width={coAm ? 52 : 44} />
                {coAm ? <ReferenceLine ifOverflow="extendDomain" stroke={MAU2.truc} y={0} /> : null}
                <Tooltip content={<TipBieuDo coTruoc={coTruoc} fmt={fmt} />} cursor={kieu === "cot" ? { fill: "rgba(22, 119, 255, 0.06)" } : { stroke: MAU2.truc, strokeWidth: 1 }} isAnimationActive={false} wrapperStyle={{ outline: "none", zIndex: 10 }} />
                {kieu === "duong" ? (
                  <Area activeDot={false} dataKey="nay" fill={MAU2.nenVung} fillOpacity={1} isAnimationActive={false} stroke="none" type="linear" />
                ) : (
                  <Bar dataKey="nay" fill={MAU2.chinh} isAnimationActive={false} maxBarSize={28} shape={CotBieuDo} />
                )}
                {coTruoc ? (
                  <Line activeDot={{ r: 5, fill: MAU2.kyTruoc, stroke: "#fff", strokeWidth: 2 }} dataKey="truoc" dot={false} isAnimationActive={false} stroke={MAU2.kyTruoc} strokeDasharray="5 4" strokeWidth={2} type="linear" />
                ) : null}
                {kieu === "duong" ? (
                  <Line activeDot={{ r: 5, fill: MAU2.chinh, stroke: "#fff", strokeWidth: 2 }} dataKey="nay" dot={false} isAnimationActive={false} stroke={MAU2.chinh} strokeLinejoin="round" strokeWidth={2} type="linear" />
                ) : null}
              </ComposedChart>
            </KhungBieuDo>
          </div>
        </>
      )}
    </Card>
  );
}

// Máy tính bảng dọc (cảm ứng): lề ngang ô hẹp hơn để 6 cột còn lại vừa khung
const TH = "h-10 whitespace-nowrap px-3 text-right text-xs font-semibold text-bo-muted cam-ung:max-lg:px-2";
const TD = "whitespace-nowrap px-3 py-2.5 text-right tabular-nums cam-ung:max-lg:px-2";

function TangGiam({ tyLe }) {
  if (tyLe == null) return <span className="text-bo-muted">—</span>;
  return <span className={tyLe >= 0 ? "text-bo-success" : "text-bo-danger"}>{tyLe >= 0 ? "+" : "−"}{formatPercent(Math.abs(tyLe))}</span>;
}

function BangChiTiet({ data, tienThu, loading, loi, onTaiLai, coGiaVon }) {
  const rows = useMemo(() => dongBang(data, tienThu), [data, tienThu]);
  const coThu = Boolean(tienThu);
  const a = data?.kyNay;
  const b = data?.cungKy;
  const tenKy = data?.loai === "ngay" ? t("Ngày") : data?.loai === "nam" ? t("Năm") : t("Tháng");
  const bienCaKy = bienLai(a?.loiNhuan, a?.doanhThu);
  return (
    <Card
      empty={!loading && !loi && Boolean(data) && rows.length === 0}
      emptyIcon={TrendingUp}
      emptyText={t("Kỳ này chưa có đơn đã giao hay khoản thu nào.")}
      error={Boolean(loi)}
      loading={loading && !data}
      onRetry={onTaiLai}
      right={(
        <>
          <span className="hidden text-xs text-bo-muted @min-[720px]:inline">{t("Doanh thu gồm thuế GTGT và phí giao, theo ngày giao hàng · tiền thu theo ngày thu")}</span>
          <GiaiThichBang coGiaVon={coGiaVon} coThu={coThu} />
        </>
      )}
      scope={data ? t("{{count}} {{donVi}} có số liệu", { count: rows.length, donVi: tenKy.toLowerCase() }) : null}
      title={t("Chi tiết theo {{donVi}}", { donVi: tenKy.toLowerCase() })}
    >
      {/* Máy tính, máy tính bảng: bảng cuộn ngang trong khung.
          Máy tính bảng dọc (cảm ứng): bỏ cột Cùng kỳ năm trước, Giá vốn, Biên lãi, Đơn, Hoàn — số đơn, cùng kỳ, biên lãi,
          tiền hoàn thành dòng phụ dưới kỳ, doanh thu, lợi nhuận gộp, chuyển khoản — để bảng vừa khung, không vuốt ngang */}
      <div className="hidden overflow-x-auto @min-[640px]:block">
        <table className={cn("w-full border-collapse text-sm tabular-nums cam-ung:max-lg:min-w-0", coGiaVon ? "min-w-[1060px]" : "min-w-[760px]")}>
          <thead>
            <tr className="border-b border-bo-border bg-bo-surface-subtle">
              <th scope="col" className={cn(TH, "pl-5 text-left cam-ung:max-lg:pl-5")}>{tenKy}</th>
              <th scope="col" className={TH}>{t("Doanh thu")}</th>
              <th scope="col" className={cn(TH, "cam-ung:max-lg:hidden")}>{t("Cùng kỳ năm trước")}</th>
              <th scope="col" className={TH}>{t("Tăng / giảm")}</th>
              {coGiaVon ? (
                <>
                  <th scope="col" className={cn(TH, "cam-ung:max-lg:hidden")}>{t("Giá vốn")}</th>
                  <th scope="col" className={TH}>{t("Lợi nhuận gộp")}</th>
                  <th scope="col" className={cn(TH, "cam-ung:max-lg:hidden")}>{t("Biên lãi")}</th>
                </>
              ) : null}
              <th scope="col" className={cn(TH, "cam-ung:max-lg:hidden")}>{t("Đơn")}</th>
              {coThu ? <th scope="col" className={cn(TH, "border-l border-bo-border")}>{t("Tiền mặt")}</th> : null}
              {coThu ? <th scope="col" className={cn(TH, "cam-ung:max-lg:pr-5")}>{t("Chuyển khoản")}</th> : null}
              {coThu ? <th scope="col" className={cn(TH, "pr-5 cam-ung:max-lg:hidden")}>{t("Hoàn")}</th> : null}
            </tr>
          </thead>
          <tbody>
            {rows.map((r) => (
              <tr key={r.khoa} className="border-b border-[#eef1f5] hover:bg-bo-surface-subtle">
                <th scope="row" className="whitespace-nowrap py-2.5 pl-5 pr-3 text-left font-medium text-bo-foreground">
                  {r.ten}
                  <span className="hidden text-xs font-normal text-bo-muted cam-ung:max-lg:block">{formatNumber(r.soDon)} {t("đơn")}</span>
                </th>
                <td className={cn(TD, "font-semibold text-bo-foreground")}>
                  {formatCurrency(r.doanhThu)}
                  <span className="hidden text-xs font-normal text-slate-600 cam-ung:max-lg:block">{t("cùng kỳ {{doanhThuCungKy}}", { doanhThuCungKy: formatCurrency(r.doanhThuCungKy) })}</span>
                </td>
                <td className={cn(TD, "text-slate-600 cam-ung:max-lg:hidden")}>{formatCurrency(r.doanhThuCungKy)}</td>
                <td className={TD}><TangGiam tyLe={r.tang} /></td>
                {coGiaVon ? (
                  <>
                    <td className={cn(TD, "text-slate-600 cam-ung:max-lg:hidden")}>{formatCurrency(r.giaVon)}</td>
                    <td className={TD}>
                      {formatCurrency(r.loiNhuan)}
                      <span className="hidden text-xs text-bo-muted cam-ung:max-lg:block">{t("biên lãi")} {r.bien == null ? "—" : formatPercent(r.bien)}</span>
                    </td>
                    <td className={cn(TD, "cam-ung:max-lg:hidden")}>{r.bien == null ? <span className="text-bo-muted">—</span> : formatPercent(r.bien)}</td>
                  </>
                ) : null}
                <td className={cn(TD, "text-slate-600 cam-ung:max-lg:hidden")}>{formatNumber(r.soDon)}</td>
                {coThu ? <td className={cn(TD, "border-l border-bo-border")}>{formatCurrency(r.tienMat)}</td> : null}
                {coThu ? (
                  <td className={cn(TD, "cam-ung:max-lg:pr-5")}>
                    {formatCurrency(r.chuyenKhoan)}
                    {r.hoan ? <span className="hidden text-xs text-slate-600 cam-ung:max-lg:block">{t("hoàn −{{hoan}}", { hoan: formatCurrency(r.hoan) })}</span> : null}
                  </td>
                ) : null}
                {coThu ? <td className={cn(TD, "pr-5 text-slate-600 cam-ung:max-lg:hidden")}>{r.hoan ? `−${formatCurrency(r.hoan)}` : formatCurrency(0)}</td> : null}
              </tr>
            ))}
          </tbody>
          {a ? (
            <tfoot>
              <tr className="bg-bo-surface-subtle font-bold text-bo-foreground">
                <th scope="row" className="py-3 pl-5 pr-3 text-left">
                  {t("Cả kỳ")}
                  <span className="hidden whitespace-nowrap text-xs font-normal text-bo-muted cam-ung:max-lg:block">{formatNumber(a.soDon)} {t("đơn")}</span>
                </th>
                <td className={TD}>
                  {formatCurrency(a.doanhThu)}
                  <span className="hidden text-xs font-normal text-slate-600 cam-ung:max-lg:block">{t("cùng kỳ {{doanhThu}}", { doanhThu: formatCurrency(b?.doanhThu) })}</span>
                </td>
                <td className={cn(TD, "cam-ung:max-lg:hidden")}>{formatCurrency(b?.doanhThu)}</td>
                <td className={TD}><TangGiam tyLe={tyLeTang(a.doanhThu, b?.doanhThu)} /></td>
                {coGiaVon ? (
                  <>
                    <td className={cn(TD, "cam-ung:max-lg:hidden")}>{formatCurrency(a.giaVon)}</td>
                    <td className={TD}>
                      {formatCurrency(a.loiNhuan)}
                      <span className="hidden text-xs font-normal text-bo-muted cam-ung:max-lg:block">{t("biên lãi")} {bienCaKy == null ? "—" : formatPercent(bienCaKy)}</span>
                    </td>
                    <td className={cn(TD, "cam-ung:max-lg:hidden")}>{bienCaKy == null ? "—" : formatPercent(bienCaKy)}</td>
                  </>
                ) : null}
                <td className={cn(TD, "cam-ung:max-lg:hidden")}>{formatNumber(a.soDon)}</td>
                {coThu ? <td className={cn(TD, "border-l border-bo-border")}>{formatCurrency(tienThu.tienMat)}</td> : null}
                {coThu ? (
                  <td className={cn(TD, "cam-ung:max-lg:pr-5")}>
                    {formatCurrency(tienThu.chuyenKhoan)}
                    {Number(tienThu.hoan) ? <span className="hidden text-xs font-normal text-slate-600 cam-ung:max-lg:block">{t("hoàn −{{hoan}}", { hoan: formatCurrency(tienThu.hoan) })}</span> : null}
                  </td>
                ) : null}
                {coThu ? <td className={cn(TD, "pr-5 cam-ung:max-lg:hidden")}>{Number(tienThu.hoan) ? `−${formatCurrency(tienThu.hoan)}` : formatCurrency(0)}</td> : null}
              </tr>
            </tfoot>
          ) : null}
        </table>
      </div>
      {/* Điện thoại: mỗi kỳ một dòng */}
      <ul className="m-0 list-none p-0 @min-[640px]:hidden">
        {rows.map((r) => (
          <li key={r.khoa} className="grid grid-cols-[minmax(0,1fr)_auto] gap-x-2 gap-y-0.5 border-b border-[#eef1f5] px-4 py-3 text-sm">
            <b className="font-semibold">{r.ten}</b>
            <b className="text-right font-semibold tabular-nums">{formatCurrency(r.doanhThu)}</b>
            <span className="text-xs text-bo-muted">{formatNumber(r.soDon)} {t("đơn")}{coGiaVon ? t(" · biên lãi {{bien}}", { bien: r.bien == null ? "—" : formatPercent(r.bien) }) : ""}</span>
            <span className="text-right text-xs"><TangGiam tyLe={r.tang} /></span>
            {coThu ? <span className="col-span-2 text-xs text-slate-600">{t("Thu: tiền mặt {{tienMat}} · CK {{chuyenKhoan}}", { tienMat: formatCurrency(r.tienMat), chuyenKhoan: formatCurrency(r.chuyenKhoan) })}{r.hoan ? t(" · hoàn −{{hoan}}", { hoan: formatCurrency(r.hoan) }) : ""}</span> : null}
          </li>
        ))}
      </ul>
    </Card>
  );
}

const loiCua = (e) => e?.response?.data?.message || e?.message || "";

export default function BaoCaoDoanhThu() {
  const coQuyenXuat = useCoQuyenXuatBaoCao();
  const vaiTro = parseRoles(localStorage.getItem("role"));
  const laQtv = vaiTro.includes("quan_tri_vien");
  // quanLy: vai trò thấy giá vốn, lợi nhuận và chọn được mọi kho (quản trị viên; quản lý kho hiện không vào được màn này
  // nhưng giữ để khớp XemGiaVon). Nhân viên bán hàng chỉ thấy doanh thu, đơn: máy chủ không gửi giá vốn và tệp Excel của
  // họ cũng bỏ các cột đó. Khi đã có số liệu thì cờ coGiaVon máy chủ trả là chuẩn, quanLy chỉ dùng lúc chưa tải xong.
  const quanLy = laQtv || vaiTro.includes("quan_ly_kho");
  const [boLoc, datBoLoc] = useState(() => ({
    loai: "thang",
    nam: new Date().getFullYear(),
    moc: "30",
    khoang: khoangMoc("30"),
    soNam: 5,
    khoId: "",
  }));
  const setBoLoc = useCallback((x) => datBoLoc((cu) => ({ ...cu, ...x })), []);
  const [chiSo, setChiSo] = useState("doanhThu");
  const [dsKho, setDsKho] = useState([]);
  const [khoDaTai, setKhoDaTai] = useState(false);
  const [tongHop, setTongHop] = useState({ data: null, loading: true, loi: null, gio: null });
  const [tienThu, setTienThu] = useState({ data: null, loading: true, loi: null });
  const [lan, setLan] = useState(0);

  // Kho cho bộ lọc: quản trị viên mọi kho; quản lý kho, nhân viên bán hàng các kho mình được phân công. Bỏ kho ảo, kho
  // ngừng hoạt động.
  useEffect(() => {
    let huy = false;
    const tai = laQtv ? khoService.getAllKho().then((body) => body?.data?.content ?? []) : getMineKhoList();
    tai.then((ds) => { if (!huy) setDsKho(ds.filter((k) => !laKhoAo(k) && Number(k.trangThai ?? 1) === 1)); })
      .then(() => { if (!huy) setKhoDaTai(true); })
      .catch(() => {});
    return () => { huy = true; };
  }, [laQtv]);

  const coGiaVon = tongHop.data ? tongHop.data.coGiaVon !== false : quanLy;
  // Đang xem chỉ số giá vốn / lợi nhuận mà người xem không có số đó: về Doanh thu
  const chiSoXem = coGiaVon || !CHI_SO.find((c) => c.ma === chiSo)?.giaVon ? chiSo : "doanhThu";
  // Nhân viên bán hàng làm ở một cửa hàng: ô kho chỉ ghi tên cửa hàng ("Tất cả kho" của họ chính là cửa hàng đó)
  const khoaKho = !quanLy && dsKho.length <= 1;
  const tenKhoKhoa = dsKho[0]?.tenKho ?? (khoDaTai ? t("Chưa có nơi làm việc") : t("Cửa hàng của bạn"));

  const ts = useMemo(() => thamSo(boLoc), [boLoc]);

  // Doanh thu và tiền thu tải song song, mỗi khối tự báo đang tải / lỗi (khối này chậm không giữ khối kia)
  useEffect(() => {
    const ctrl = new AbortController();
    queueMicrotask(() => {
      if (ctrl.signal.aborted) return;
      setTongHop((cu) => ({ ...cu, loading: true }));
      setTienThu((cu) => ({ ...cu, loading: true }));
    });
    baoCaoDoanhThuService.tongHop(ts, { signal: ctrl.signal })
      .then((d) => {
        if (ctrl.signal.aborted) return;
        setTongHop({ data: d, loading: false, loi: null, gio: new Date().toLocaleTimeString("vi-VN", { hour: "2-digit", minute: "2-digit" }) });
      })
      // Giữ lỗi gốc (loiGoc) để phân biệt 403: không có quyền thì không "Thử lại" ở từng thẻ
      .catch((e) => { if (!ctrl.signal.aborted) setTongHop({ data: null, loading: false, loi: loiCua(e) || t("Không tải được"), loiGoc: e, gio: null }); });
    baoCaoDoanhThuService.tienThu(ts, { signal: ctrl.signal })
      .then((d) => { if (!ctrl.signal.aborted) setTienThu({ data: d, loading: false, loi: null }); })
      .catch((e) => { if (!ctrl.signal.aborted) setTienThu({ data: null, loading: false, loi: loiCua(e) || t("Không tải được") }); });
    return () => ctrl.abort();
  }, [ts, lan]);

  const taiLai = () => setLan((n) => n + 1);
  // 403 (không có quyền xem doanh thu / cửa hàng đang lọc): một ô khóa như các trang danh sách (ErrorState), thay dải
  // báo lỗi và các thẻ "Thử lại"; giữ đầu trang để còn đổi kho / kỳ
  const khongQuyen = !tongHop.loading && tongHop.loiGoc?.response?.status === 403;


  return (
    <PageContainer className="flex flex-col gap-4">
      <PageHeader
        className="mb-0"
        title={t("Báo cáo doanh thu")}
        actions={coQuyenXuat ? (
          <NutXuatExcel
            taiTep={() => baoCaoDoanhThuService.xuatExcel(ts)}
            tenTep={() => tenTepExcel(ts)}
            disabled={!tongHop.data || tongHop.loading}
          />
        ) : null}
      />

      <DauTrang
        boLoc={boLoc}
        chiSo={chiSoXem}
        data={tongHop.data}
        dsKho={dsKho}
        gio={tongHop.gio}
        loading={tongHop.loading || tienThu.loading}
        onTaiLai={taiLai}
        setBoLoc={setBoLoc}
        setChiSo={setChiSo}
        coGiaVon={coGiaVon}
        khoaKho={khoaKho}
        tenKhoKhoa={tenKhoKhoa}
      />
      {khongQuyen ? (
        <section className={THE}>
          <ErrorState error={tongHop.loiGoc} />
        </section>
      ) : (
        <>
          {tongHop.loi ? (
            <p role="alert" className="m-0 rounded-lg border border-red-200 bg-bo-danger-soft px-4 py-2.5 text-sm text-red-800">
              {t("Không tải được doanh thu: {{loi}}", { loi: tongHop.loi })}
            </p>
          ) : null}
          {tongHop.data?.theoKhoPhuTrach && !khoaKho ? <p className="-mt-2 mb-0 text-xs text-bo-muted">{t("Chỉ tính nơi làm việc của bạn.")}</p> : null}

          <div className="flex flex-wrap items-stretch gap-4">
            <TheBieuDo chiSo={chiSoXem} className="min-w-0 flex-[999_1_560px]" data={tongHop.data} loading={tongHop.loading} loi={tongHop.loi} onTaiLai={taiLai} />
            <KhoiTienThu
              anGhiChuKho={khoaKho}
              className="min-w-0 flex-[1_1_340px] xl:max-w-[420px]"
              loading={tienThu.loading}
              loi={tienThu.loi}
              onTaiLai={taiLai}
              tienThu={tienThu.data}
            />
          </div>

          <div className="flex flex-wrap items-stretch gap-4">
            <TheTheoKenh className="min-w-0 flex-[1_1_420px]" data={tongHop.data} loading={tongHop.loading} loi={tongHop.loi} onTaiLai={taiLai} />
            <TheTheoNhanVien className="min-w-0 flex-[1_1_420px]" data={tongHop.data} loading={tongHop.loading} loi={tongHop.loi} onTaiLai={taiLai} />
          </div>

          <BangChiTiet coGiaVon={coGiaVon} data={tongHop.data} loading={tongHop.loading} loi={tongHop.loi} onTaiLai={taiLai} tienThu={tienThu.data} />
        </>
      )}
    </PageContainer>
  );
}
