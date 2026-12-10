import { useEffect, useMemo, useState } from "react";
import { useNavigate } from "react-router-dom";
import { AlarmClock, CalendarClock, CalendarDays, ChevronDown, ChevronLeft, ChevronRight, FileClock, ShoppingCart, TriangleAlert } from "lucide-react";
import { Dialog, DialogContent, DialogDescription, DialogTitle } from "@/components/ui/dialog";
import { Button } from "@/components/ui/button";
import { t } from "@/i18n";
import { toast } from "@/lib/thongBaoNhanh";
import { cn } from "@/lib/utils";
import purchaseRequestService from "@/services/purchaseRequestService";
import { getApiErrorMessage } from "@/utils/apiError";
import { tinhDieuChinhTheoNgayGiao, tinhMocLeadTimeNhom } from "@/components/order/dss/goiYNgayGiao";
import { GHI_CHU_TOI_DA, congNgay, docSoDat, lichThang, soNgayConBan, soNgayGiua, tonBanDuoc } from "./goiYNhap";
import { cauLoiSoDat, ngayVN, soNgay, soVN } from "./dinhDang";
import { MauCo } from "./hienThi";
import { THU_TRONG_TUAN } from "@/constants/goiYNhapHang";


/**
 * Lịch chọn hạn giao: ngày trước `minNgay` (hạn giao sớm nhất, sau hạn báo giá) mờ đi; chấm xanh là ngày về theo thời
 * gian giao trung bình, chấm vàng là ngày về nếu giao trễ.
 */
function LichNgayGiao({ homNay, ngay, onChon, mocThuongLe, mocPhongTre, nutNhanh, minNgay }) {
  const [thang, setThang] = useState(() => ngay.slice(0, 7));
  const { o, nam, so: soThang } = lichThang(thang);
  const doiThang = (buoc) => {
    const [y, m] = thang.split("-").map(Number);
    const d = new Date(Date.UTC(y, m - 1 + buoc, 1));
    setThang(`${d.getUTCFullYear()}-${String(d.getUTCMonth() + 1).padStart(2, "0")}`);
  };
  const ngayThuongLe = congNgay(homNay, mocThuongLe);
  const ngayPhongTre = mocPhongTre ? congNgay(homNay, mocPhongTre) : null;
  const nhoNhat = minNgay && minNgay > homNay ? minNgay : homNay;

  return (
    <div className="flex flex-col gap-4 rounded-lg border border-bo-border bg-white p-3 shadow-sm sm:flex-row">
      <div>
        <div className="mb-1 flex items-center justify-between">
          <button type="button" onClick={() => doiThang(-1)} aria-label={t("Tháng trước")} className="grid size-7 cursor-pointer place-items-center rounded-md text-bo-muted hover:bg-slate-100">
            <ChevronLeft className="size-4" aria-hidden="true" />
          </button>
          <span className="text-sm font-semibold text-bo-heading">{t("Tháng {{thang}}/{{nam}}", { thang: soThang, nam })}</span>
          <button type="button" onClick={() => doiThang(1)} aria-label={t("Tháng sau")} className="grid size-7 cursor-pointer place-items-center rounded-md text-bo-muted hover:bg-slate-100">
            <ChevronRight className="size-4" aria-hidden="true" />
          </button>
        </div>
        <div className="grid grid-cols-7 text-center text-[11px] text-bo-muted">
          {THU_TRONG_TUAN.map((x) => <span key={x} className="py-1">{t(x)}</span>)}
        </div>
        <div className="grid grid-cols-7" role="group" aria-label={t("Chọn hạn giao")}>
          {o.map((iso, i) => {
            if (!iso) return <span key={`trong-${i}`} />;
            const qua = iso < nhoNhat;
            const chon = iso === ngay;
            const cham = iso === ngayThuongLe ? "bg-blue-600" : iso === ngayPhongTre ? "bg-amber-500" : "";
            return (
              <button
                key={iso}
                type="button"
                disabled={qua}
                onClick={() => onChon(iso)}
                aria-label={ngayVN(iso)}
                aria-pressed={chon}
                className={cn(
                  "relative grid size-9 place-items-center rounded-md text-sm tabular-nums",
                  chon ? "bg-bo-primary font-semibold text-white" : qua ? "cursor-not-allowed text-slate-300" : "cursor-pointer text-bo-heading hover:bg-slate-100",
                  iso === homNay && !chon && "font-semibold ring-1 ring-inset ring-bo-border",
                )}
              >
                {Number(iso.slice(8))}
                {cham ? <span className={cn("absolute bottom-1 size-1 rounded-full", chon ? "bg-white" : cham)} /> : null}
              </button>
            );
          })}
        </div>
      </div>
      <div className="flex min-w-0 flex-1 flex-col gap-2 text-xs sm:border-l sm:border-bo-border sm:pl-4">
        <div className="font-medium text-bo-heading">{t("Chọn nhanh")}</div>
        <div className="flex flex-wrap gap-1.5">
          {nutNhanh.map((m) => {
            // Rơi trước hạn giao sớm nhất (hạn báo giá chưa qua): làm mờ, không chọn được
            const truocHan = m.iso < nhoNhat;
            return (
              <button
                key={m.soNgay}
                type="button"
                disabled={truocHan}
                title={truocHan ? t("Trước hạn báo giá") : undefined}
                onClick={() => onChon(m.iso)}
                className={cn(
                  "h-7 cursor-pointer whitespace-nowrap rounded-md border px-2 text-xs disabled:cursor-not-allowed disabled:opacity-50",
                  m.iso === ngay ? "border-bo-primary bg-bo-primary-soft font-medium text-bo-primary-strong" : "border-bo-border text-slate-600 hover:border-slate-300",
                )}
              >
                {t("{{count}} ngày", { count: m.soNgay })}
              </button>
            );
          })}
        </div>
        <div className="mt-auto space-y-1 border-t border-bo-border pt-2 text-bo-muted">
          <div className="flex items-center gap-1.5">
            <span className="size-1.5 rounded-full bg-blue-600" />
            {t("Ngày về theo thời gian giao trung bình ({{ngay}})", { ngay: ngayVN(ngayThuongLe) })}
          </div>
          {ngayPhongTre ? (
            <div className="flex items-center gap-1.5">
              <span className="size-1.5 rounded-full bg-amber-500" />
              {t("Ngày về nếu giao trễ ({{ngay}})", { ngay: ngayVN(ngayPhongTre) })}
            </div>
          ) : null}
          <div>{nhoNhat > homNay ? t("Tới hết hạn báo giá không chọn được.") : t("Ngày đã qua không chọn được.")}</div>
        </div>
      </div>
    </div>
  );
}

/**
 * Hộp Tạo yêu cầu nhập từ các mã đang chọn: hạn giao (mặc định = thời gian giao trung bình lớn nhất trong nhóm, không
 * sớm hơn hạn giao sớm nhất — sau hạn báo giá nếu gửi hôm nay),
 * kho nhận (Kho tổng), số đặt từng mã. Chọn ngày muộn hơn thường lệ thì gợi ý cộng thêm cho đủ bán lúc chờ
 * (logic goiYNgayGiao.js). Tạo xong mở trang chi tiết yêu cầu nhập.
 */
export default function HopTaoYeuCauNhap({ open, onOpenChange, dsMa, soDat, cauHinh, dsKhoTong, homNay, onDaTao }) {
  const navigate = useNavigate();
  const [ngay, setNgay] = useState("");
  const [moLich, setMoLich] = useState(false);
  const [khoId, setKhoId] = useState(null);
  const [hopQty, setHopQty] = useState({});
  const [ghiChu, setGhiChu] = useState("");
  const [dangTao, setDangTao] = useState(false);
  const [daBam, setDaBam] = useState(false);

  // Số gốc của từng mã: số ở bảng (đã kiểm hợp lệ trước khi mở hộp)
  const dong = useMemo(() => (dsMa ?? []).map((it) => {
    const goc = docSoDat(soDat?.[it.bienTheSanPhamId] ?? String(it.suggestedOrderQty)).giaTri ?? Number(it.suggestedOrderQty);
    return { it, goc };
  }), [dsMa, soDat]);

  const moc = useMemo(() => tinhMocLeadTimeNhom(dsMa ?? [], cauHinh, homNay), [dsMa, cauHinh, homNay]);
  // Hạn giao sớm nhất (máy chủ tính theo số ngày hạn báo giá): { hanBaoGiaNeuGui, hanGiaoSomNhat } (yyyy-MM-dd)
  const [hanGiao, setHanGiao] = useState(null);
  const minNgay = hanGiao?.hanGiaoSomNhat || "";
  useEffect(() => {
    if (!open) return undefined;
    let huy = false;
    purchaseRequestService.hanGiaoSomNhat()
      .then((res) => {
        if (huy) return;
        const hg = res?.data?.data ?? null;
        setHanGiao(hg);
        // Ngày mặc định rơi trước hạn giao sớm nhất thì lùi tới ngày đó
        if (hg?.hanGiaoSomNhat) setNgay((cu) => (cu && cu < hg.hanGiaoSomNhat ? hg.hanGiaoSomNhat : cu));
      })
      .catch(() => {}); // không lấy được thì chỉ chặn trước hôm nay, máy chủ vẫn kiểm khi tạo
    return () => { huy = true; };
  }, [open]);

  useEffect(() => {
    if (!open) return;
    setNgay(minNgay && moc.ngayMacDinh < minNgay ? minNgay : moc.ngayMacDinh);
    setMoLich(false);
    setHopQty({});
    // i18n-giu-nguyen: ghi chú lưu vào cơ sở dữ liệu, giữ tiếng Việt ở mọi ngôn ngữ giao diện
    setGhiChu("Lập từ màn Gợi ý nhập hàng");
    setKhoId(dsKhoTong?.[0]?.id ?? null);
    setDaBam(false);
    // chỉ đặt lại lúc mở hộp
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [open]);

  // Ngày giao chọn theo ngày nguyên, ngày mặc định là ⌈L⌉: so phần cộng thêm với cùng mốc ngày nguyên, để chọn đúng
  // ngày thường lệ thì không báo "giao muộn" chỉ vì thời gian giao hàng lẻ (6,4 ngày).
  const dsTheoNgay = useMemo(() => (dsMa ?? []).map((it) => ({
    ...it,
    leadTimeAvg: it.leadTimeAvg ? Math.ceil(Number(it.leadTimeAvg) - 1e-9) : it.leadTimeAvg,
    leadTimeMax: it.leadTimeMax ? Math.ceil(Number(it.leadTimeMax) - 1e-9) : it.leadTimeMax,
  })), [dsMa]);
  const dieuChinh = useMemo(
    () => tinhDieuChinhTheoNgayGiao(dsTheoNgay, ngay, cauHinh, homNay),
    [dsTheoNgay, ngay, cauHinh, homNay],
  );
  const soNgayCho = soNgayGiua(homNay, ngay);

  const hang = dong.map(({ it, goc }) => {
    const ct = dieuChinh.chiTietTheoId.get(String(it.bienTheSanPhamId));
    const chuoi = hopQty[it.bienTheSanPhamId] ?? String(goc);
    const doc = docSoDat(chuoi);
    return { it, goc, them: Number(ct?.soLuongThem || 0), thieu: Number(ct?.soNgayThieuHang || 0), chuoi, ...doc };
  });
  const tong = hang.reduce((s, h) => s + (h.loi ? 0 : h.giaTri), 0);
  const tongThem = hang.reduce((s, h) => s + h.them, 0);
  const maThem = hang.filter((h) => h.them > 0).length;
  const daCong = tongThem > 0 && hang.every((h) => !h.loi && h.giaTri === h.goc + h.them);
  const khacGoc = hang.some((h) => h.chuoi !== String(h.goc));
  const coYeuCau = hang.filter((h) => h.it.openPrCode).length;
  const coLoiSo = hang.some((h) => h.loi);
  const kho = (dsKhoTong ?? []).find((k) => k.id === khoId) ?? dsKhoTong?.[0] ?? null;
  const ngayLoi = !ngay
    ? t("Chọn hạn giao.")
    : minNgay && hanGiao?.hanBaoGiaNeuGui && ngay < minNgay
      ? t("Hạn giao phải sau hạn báo giá hết ngày {{han}}. Chọn từ {{tu}} trở đi.", { han: ngayVN(hanGiao.hanBaoGiaNeuGui), tu: ngayVN(minNgay) })
      : ngay < homNay ? t("Hạn giao phải từ hôm nay trở đi.") : "";
  const ghiChuLoi = ghiChu.trim().length > GHI_CHU_TOI_DA ? t("Ghi chú tối đa {{n}} ký tự", { n: GHI_CHU_TOI_DA }) : "";

  const lechThuongLe = soNgayCho === null ? null : soNgayCho - moc.leadTimeAvgMax;
  const cauNgay = lechThuongLe === null
    ? ""
    : lechThuongLe === 0
      ? t("Đúng thời gian giao trung bình")
      : soNgayCho === moc.leadTimeMax && moc.leadTimeMax > moc.leadTimeAvgMax
        ? t("Đã tính phòng giao trễ")
        : lechThuongLe < 0
          ? t("Sớm hơn trung bình {{count}} ngày", { count: -lechThuongLe })
          : t("Muộn hơn trung bình {{count}} ngày", { count: lechThuongLe });

  const congThem = () => setHopQty(Object.fromEntries(hang.map((h) => [h.it.bienTheSanPhamId, String(h.goc + h.them)])));
  const veGoc = () => setHopQty({});

  async function tao() {
    setDaBam(true);
    if (!kho?.id) {
      toast.error(t("Chưa có Kho tổng đang hoạt động để nhận hàng."));
      return;
    }
    if (ngayLoi || coLoiSo || ghiChuLoi) return;
    if (!hang.length) {
      toast.error(t("Chọn ít nhất một mã để tạo yêu cầu nhập."));
      return;
    }
    setDangTao(true);
    try {
      const res = await purchaseRequestService.create({
        khoNhapId: kho.id,
        ngayGiaoDuKien: `${ngay}T17:00:00+07:00`,
        ghiChu: ghiChu.trim(),
        chiTietYeuCauMuaHangs: hang.map((h) => ({ bienTheSanPhamId: h.it.bienTheSanPhamId, soLuongDat: h.giaTri })),
      });
      const daTao = res?.data?.data;
      toast.success(t("Đã tạo yêu cầu nhập hàng {{ma}}", { ma: daTao?.soYeuCauMuaHang || "" }));
      onOpenChange(false);
      onDaTao?.(daTao);
      if (daTao?.id) navigate(`/purchase-requests/${daTao.id}`);
    } catch (err) {
      toast.error(getApiErrorMessage(err, t("Không tạo được yêu cầu nhập hàng.")));
    } finally {
      setDangTao(false);
    }
  }

  const luuY = [];
  if (tongThem > 0) {
    luuY.push(
      <div key="them" className="flex items-start gap-2">
        <CalendarClock className="mt-0.5 size-4 shrink-0 text-blue-700" aria-hidden="true" />
        <span className="flex-1">
          {t("Hạn giao muộn hơn thời gian giao trung bình của {{count}} mã, nên đặt thêm {{n}} cái để đủ bán lúc chờ.", { count: maThem, n: soVN(tongThem) })}
        </span>
        {daCong ? (
          <span className="whitespace-nowrap text-xs font-medium text-emerald-700">{t("Đã cộng")}</span>
        ) : (
          <button type="button" onClick={congThem} className="cursor-pointer whitespace-nowrap text-xs font-semibold text-bo-primary hover:underline">
            {t("Cộng thêm")}
          </button>
        )}
      </div>,
    );
  }
  if (dieuChinh.soMaNguyCoDutHang > 0) {
    luuY.push(
      <div key="thieu" className="flex items-start gap-2 text-red-700">
        <TriangleAlert className="mt-0.5 size-4 shrink-0" aria-hidden="true" />
        <span>
          {t("{{count}} mã có thể hết hàng trước hạn giao, thiếu lâu nhất {{n}} ngày. Hỏi nhà cung cấp giao sớm hơn.", {
            count: dieuChinh.soMaNguyCoDutHang,
            n: dieuChinh.soNgayThieuLonNhat,
          })}
        </span>
      </div>,
    );
  }
  if (dieuChinh.soMaGiaoSom > 0) {
    luuY.push(
      <div key="som" className="flex items-start gap-2 text-amber-800">
        <AlarmClock className="mt-0.5 size-4 shrink-0" aria-hidden="true" />
        <span>{t("Hạn giao sớm hơn thời gian giao trung bình của {{count}} mã, cần nhà cung cấp xác nhận.", { count: dieuChinh.soMaGiaoSom })}</span>
      </div>,
    );
  }
  if (coYeuCau > 0) {
    luuY.push(
      <div key="yc" className="flex items-start gap-2 text-amber-800">
        <FileClock className="mt-0.5 size-4 shrink-0" aria-hidden="true" />
        <span>{t("{{count}} mã đã có yêu cầu nhập đang xử lý, kiểm tra để khỏi đặt trùng.", { count: coYeuCau })}</span>
      </div>,
    );
  }

  return (
    <Dialog open={open} onOpenChange={(v) => (!dangTao ? onOpenChange(v) : undefined)}>
      <DialogContent className="flex max-h-[calc(100dvh-48px)] w-[720px] max-w-[calc(100%-32px)] flex-col gap-0 overflow-hidden rounded-xl p-0 sm:max-w-[720px]">
        <div className="px-5 pb-3 pt-4 pr-12">
          <DialogTitle className="text-base font-semibold text-bo-heading">
            {kho ? t("Tạo yêu cầu nhập về {{kho}}", { kho: kho.tenKho }) : t("Tạo yêu cầu nhập")}
          </DialogTitle>
          <DialogDescription className="sr-only">{t("Chọn hạn giao, kiểm số đặt từng mã rồi tạo yêu cầu nhập.")}</DialogDescription>
        </div>

        <div className="flex min-h-0 flex-1 flex-col gap-4 overflow-y-auto px-5 pb-4">
          <div className="grid grid-cols-[96px_1fr] items-center gap-x-3 gap-y-3">
            <span className="text-sm text-bo-muted">{t("Hạn giao")}</span>
            <div className="flex flex-wrap items-center gap-x-3 gap-y-1">
              <button
                type="button"
                aria-expanded={moLich}
                onClick={() => setMoLich((x) => !x)}
                className={cn(
                  "inline-flex h-9 cursor-pointer items-center gap-2 rounded-md border bg-white pl-2.5 pr-2 text-sm text-bo-heading",
                  moLich ? "border-bo-primary ring-2 ring-bo-primary/20" : daBam && ngayLoi ? "border-red-500" : "border-bo-input-border hover:border-slate-400",
                )}
              >
                <CalendarDays className="size-4 text-bo-muted" aria-hidden="true" />
                <span className="tabular-nums">{ngay ? ngayVN(ngay) : t("Chọn ngày")}</span>
                {soNgayCho !== null && soNgayCho >= 0 ? (
                  <span className="text-bo-muted">· {soNgayCho === 0 ? t("hôm nay") : t("còn {{count}} ngày", { count: soNgayCho })}</span>
                ) : null}
                <ChevronDown className={cn("size-4 text-bo-muted transition", moLich && "rotate-180")} aria-hidden="true" />
              </button>
              <span className={cn("text-xs", daBam && ngayLoi ? "text-red-600" : "text-bo-muted")}>{daBam && ngayLoi ? ngayLoi : cauNgay}</span>
              <span className="basis-full text-xs text-bo-muted">
                {moc.coLichSu
                  ? t("Thời gian giao trung bình {{tb}} ngày, lâu nhất {{lau}} ngày, theo các lần nhập gần nhất.", { tb: moc.leadTimeAvgMax, lau: moc.leadTimeMax })
                  : t("Thời gian giao trung bình {{tb}} ngày, lâu nhất {{lau}} ngày (mã chưa nhập lần nào, tạm tính).", { tb: moc.leadTimeAvgMax, lau: moc.leadTimeMax })}
              </span>
            </div>
            {moLich ? (
              <>
                <span />
                <LichNgayGiao
                  homNay={homNay}
                  ngay={ngay || homNay}
                  onChon={(iso) => {
                    setNgay(iso);
                    setMoLich(false);
                  }}
                  mocThuongLe={moc.leadTimeAvgMax}
                  mocPhongTre={moc.leadTimeMax > moc.leadTimeAvgMax ? moc.leadTimeMax : null}
                  nutNhanh={moc.nutChonNhanh}
                  minNgay={minNgay}
                />
              </>
            ) : null}

            <span className="text-sm text-bo-muted">{t("Kho nhận")}</span>
            {(dsKhoTong?.length ?? 0) > 1 ? (
              <select
                value={khoId ?? ""}
                onChange={(e) => setKhoId(Number(e.target.value))}
                aria-label={t("Chọn Kho tổng nhận hàng")}
                className="h-9 w-full max-w-xs rounded-md border border-bo-input-border bg-white px-2.5 text-sm text-bo-heading focus:outline-none focus:ring-2 focus:ring-bo-primary/30"
              >
                {dsKhoTong.map((k) => <option key={k.id} value={k.id}>{k.tenKho}</option>)}
              </select>
            ) : kho ? (
              <span className="text-sm text-bo-heading">{kho.tenKho}</span>
            ) : (
              <span className="text-sm text-red-600">{t("Chưa có Kho tổng đang hoạt động để nhận hàng.")}</span>
            )}
          </div>

          <div className="shrink-0 overflow-x-auto rounded-lg border border-bo-border">
            <table className="w-full min-w-[560px] table-fixed text-left text-sm">
              <colgroup>
                <col />
                <col className="w-[116px]" />
                <col className="w-[64px]" />
                <col className="w-[60px]" />
                <col className="w-[104px]" />
              </colgroup>
              <thead className="bg-bo-surface-subtle text-xs text-bo-muted">
                <tr>
                  <th className="px-3 py-2 font-medium">{t("Sản phẩm")}</th>
                  <th className="px-2 py-2 font-medium">{t("Còn bán được")}</th>
                  <th className="px-2 py-2 text-right font-medium">{t("Số gợi ý")}</th>
                  <th className="px-2 py-2 text-right font-medium">{t("Đặt thêm")}</th>
                  <th className="px-3 py-2 text-right font-medium">{t("Số đặt")}</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-bo-border">
                {hang.map((h) => {
                  const d = soNgayConBan(h.it);
                  return (
                    <tr key={h.it.bienTheSanPhamId} className="h-12">
                      <td className="px-3 py-1.5 align-middle">
                        <div className="truncate text-sm text-bo-heading">{h.it.tenSanPham}</div>
                        <div className="truncate text-xs text-bo-muted"><MauCo item={h.it} /></div>
                      </td>
                      <td className="px-2 align-middle">
                        <div className={cn("whitespace-nowrap text-xs tabular-nums", h.thieu ? "font-medium text-red-700" : "text-bo-heading")}>
                          {tonBanDuoc(h.it) <= 0 ? t("Đã hết") : d === null ? "—" : t("{{n}} ngày", { n: soNgay(d) })}
                        </div>
                        {h.thieu ? <div className="whitespace-nowrap text-[11px] tabular-nums text-red-600">{t("thiếu {{count}} ngày", { count: h.thieu })}</div> : null}
                      </td>
                      <td className="px-2 text-right align-middle tabular-nums text-bo-muted">{soVN(h.goc)}</td>
                      <td className={cn("px-2 text-right align-middle tabular-nums", h.them ? "text-bo-primary" : "text-bo-muted")}>
                        {h.them ? `+${soVN(h.them)}` : "—"}
                      </td>
                      <td className="px-3 py-1.5 text-right align-middle">
                        <input
                          inputMode="numeric"
                          value={h.chuoi}
                          onChange={(e) => setHopQty((q) => ({ ...q, [h.it.bienTheSanPhamId]: e.target.value }))}
                          aria-label={t("Số đặt {{sku}}", { sku: h.it.maSku })}
                          aria-invalid={h.loi ? true : undefined}
                          className={cn(
                            "h-8 w-20 rounded-md border bg-white px-2 text-right text-sm tabular-nums focus:outline-none focus:ring-2",
                            h.loi ? "border-red-500 focus:ring-red-500/25" : h.giaTri !== h.goc ? "border-bo-primary focus:ring-bo-primary/30" : "border-bo-input-border focus:ring-bo-primary/30",
                          )}
                        />
                        {h.loi ? <div className="mt-0.5 whitespace-nowrap text-[11px] text-red-600">{cauLoiSoDat(h.loi)}</div> : null}
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>

          {luuY.length || khacGoc ? (
            <div className="space-y-2 rounded-lg bg-bo-surface-subtle px-3 py-2.5 text-sm text-bo-foreground">
              {luuY}
              {khacGoc ? (
                <button type="button" onClick={veGoc} className="cursor-pointer text-xs text-bo-muted hover:underline">
                  {t("Về số gợi ý")}
                </button>
              ) : null}
            </div>
          ) : null}

          <label className="grid gap-1">
            <span className="text-sm text-bo-muted">{t("Ghi chú")}</span>
            <input
              value={ghiChu}
              onChange={(e) => setGhiChu(e.target.value)}
              maxLength={GHI_CHU_TOI_DA}
              className="h-9 rounded-md border border-bo-input-border px-3 text-sm focus:outline-none focus:ring-2 focus:ring-bo-primary/30"
            />
            {ghiChuLoi ? <span className="text-xs text-red-600">{ghiChuLoi}</span> : null}
          </label>
        </div>

        <div className="flex items-center justify-between gap-2 border-t border-bo-border px-5 py-3">
          <span className="text-sm text-bo-muted">
            {t("Tổng")} <b className="tabular-nums text-bo-heading">{t("{{n}} cái", { n: soVN(tong) })}</b>
          </span>
          <div className="flex gap-2">
            <Button type="button" variant="outline" onClick={() => onOpenChange(false)} disabled={dangTao} className="border-bo-border bg-white text-bo-heading">
              {t("Hủy")}
            </Button>
            <Button type="button" onClick={tao} disabled={dangTao || !kho || !hang.length} className="gap-1.5 bg-bo-primary text-white hover:bg-bo-primary-hover">
              <ShoppingCart className="size-4" aria-hidden="true" />
              {dangTao ? t("Đang tạo…") : t("Tạo yêu cầu nhập")}
            </Button>
          </div>
        </div>
      </DialogContent>
    </Dialog>
  );
}
