import { useEffect, useMemo, useRef, useState } from "react";
import { useNavigate } from "react-router-dom";
import { AlertTriangle, RotateCcw } from "lucide-react";
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Textarea } from "@/components/ui/textarea";
import purchaseRequestService from "@/services/purchaseRequestService";
import { toast } from "@/lib/thongBaoNhanh";
import { getApiErrorMessage } from "@/utils/apiError";
import { formatNumber, formatCurrency } from "@/utils/formatters";
import { cn } from "@/lib/utils";
import { t } from "@/i18n";
import {
  homNayVnIso,
  tinhDieuChinhTheoNgayGiao,
  tinhMocLeadTimeNhom,
} from "./goiYNgayGiao";
import { ngayVnTuIso } from "@/components/order/tao-yeu-cau/tinhTaoYeuCau";

/**
 * Modal xác nhận tạo Yêu cầu mua hàng (PR) từ các SKU đang tick chọn ở Màn 1 DSS.
 * Tự gợi ý ngày giao theo thời gian giao hàng của nhà cung cấp, hỗ trợ chọn nhanh mốc ngày,
 * cảnh báo khi chọn ngày sớm hoặc nguy cơ hết hàng trước ngày giao, và cho phép bù số lượng 1 bấm
 * khi người dùng chọn ngày giao xa hơn thời gian giao hàng.
 */
export default function DssCreatePrModal({
  open,
  onOpenChange,
  khoTong,
  dsKhoTong = [],
  selectedItems,
  qtyMap,
  config = null,
  onSuccess,
}) {
  const navigate = useNavigate();
  const [ngayGiao, setNgayGiao] = useState("");
  const [ghiChu, setGhiChu] = useState("");
  const [selectedKhoId, setSelectedKhoId] = useState(null);
  const [baseQtyMap, setBaseQtyMap] = useState({});
  const [modalQtyMap, setModalQtyMap] = useState({});
  const [submitting, setSubmitting] = useState(false);

  const khoList = dsKhoTong.length > 0 ? dsKhoTong : khoTong ? [khoTong] : [];
  const activeKho = khoList.find((k) => k.id === selectedKhoId) || khoTong || khoList[0] || null;
  const homNayIso = homNayVnIso();
  // Hạn giao sớm nhất (sau hạn báo giá nếu gửi hôm nay), máy chủ tính theo số ngày hạn báo giá
  const [hanGiao, setHanGiao] = useState(null);
  const hanGiaoRef = useRef(null);
  const minNgay = hanGiao?.hanGiaoSomNhat && hanGiao.hanGiaoSomNhat > homNayIso ? hanGiao.hanGiaoSomNhat : homNayIso;
  useEffect(() => {
    if (!open) return undefined;
    let huy = false;
    purchaseRequestService.hanGiaoSomNhat()
      .then((res) => {
        if (huy) return;
        const hg = res?.data?.data ?? null;
        setHanGiao(hg);
        hanGiaoRef.current = hg;
        if (hg?.hanGiaoSomNhat) setNgayGiao((cu) => (cu && cu < hg.hanGiaoSomNhat ? hg.hanGiaoSomNhat : cu));
      })
      .catch(() => {}); // không lấy được thì chỉ chặn trước hôm nay, máy chủ vẫn kiểm khi tạo
    return () => { huy = true; };
  }, [open]);

  const modalItems = useMemo(
    () => (selectedItems || []).filter((it) => {
      if (it.prCreationLocked) return false;
      const base = baseQtyMap[it.bienTheSanPhamId] ?? qtyMap[it.bienTheSanPhamId] ?? it.suggestedOrderQty;
      return Number(base) > 0;
    }),
    [selectedItems, baseQtyMap, qtyMap],
  );

  const mocLeadTime = useMemo(
    () => tinhMocLeadTimeNhom(modalItems, config, homNayIso),
    [modalItems, config, homNayIso],
  );

  // Mỗi lần mở modal: chốt ảnh chụp số gốc Q và gợi ý ngày giao theo thời gian giao hàng lớn nhất của nhóm
  useEffect(() => {
    if (!open) return;
    const homNay = homNayVnIso();
    const hoatDong = (selectedItems || []).filter(
      (it) => !it.prCreationLocked && Number(qtyMap[it.bienTheSanPhamId] ?? it.suggestedOrderQty) > 0,
    );
    const nextBase = {};
    for (const it of hoatDong) {
      nextBase[it.bienTheSanPhamId] = Math.max(
        1,
        Math.round(Number(qtyMap[it.bienTheSanPhamId] ?? it.suggestedOrderQty)),
      );
    }
    const moc = tinhMocLeadTimeNhom(hoatDong, config, homNay);
    setBaseQtyMap(nextBase);
    setModalQtyMap(nextBase);
    const somNhat = hanGiaoRef.current?.hanGiaoSomNhat || "";
    setNgayGiao(somNhat && moc.ngayMacDinh < somNhat ? somNhat : moc.ngayMacDinh);
    setGhiChu(t("Lập từ màn Gợi ý nhập hàng"));
    setSelectedKhoId(khoTong?.id ?? dsKhoTong[0]?.id ?? null);
  }, [open, selectedItems, qtyMap, config, khoTong?.id, dsKhoTong]);

  const dieuChinh = useMemo(
    () => tinhDieuChinhTheoNgayGiao(modalItems, ngayGiao, config, homNayIso),
    [modalItems, ngayGiao, config, homNayIso],
  );

  const allLines = modalItems.map((it) => {
    const id = it.bienTheSanPhamId;
    const baseQty = Number(baseQtyMap[id] ?? 0);
    const qty = Math.max(0, Number(modalQtyMap[id] ?? baseQty));
    const chiTietNgay = dieuChinh.chiTietTheoId.get(String(id)) || null;
    return { item: it, baseQty, qty, chiTietNgay };
  });

  const validLines = allLines.filter((l) => l.qty > 0);
  const totalUnits = validLines.reduce((acc, l) => acc + l.qty, 0);
  const estimatedValue = validLines.reduce(
    (acc, l) => acc + l.qty * Number(l.item.donGiaNhapGanNhat || 0),
    0,
  );

  const daKhacSoGoc = allLines.some((l) => l.qty !== l.baseQty);
  const daApDungDuTheoNgay = dieuChinh.tongThem > 0 && allLines.every(
    (l) => l.qty === l.baseQty + Number(l.chiTietNgay?.soLuongThem || 0),
  );

  function handleApDungNgayGiao() {
    const next = { ...modalQtyMap };
    for (const l of allLines) {
      next[l.item.bienTheSanPhamId] = l.baseQty + Number(l.chiTietNgay?.soLuongThem || 0);
    }
    setModalQtyMap(next);
  }

  function handleKhoiPhucGoc() {
    setModalQtyMap({ ...baseQtyMap });
  }

  // Submit form -> gọi purchaseRequestService.create ghi bảng `yeu_cau_mua_hang` & `chi_tiet_yeu_cau_mua_hang`
  async function handleSubmit(e) {
    e.preventDefault();
    if (!activeKho?.id) {
      toast.error(t("Chưa xác định được Kho tổng nhận hàng."));
      return;
    }
    if (validLines.length === 0) {
      toast.error(t("Chọn ít nhất 1 sản phẩm có số lượng đặt lớn hơn 0."));
      return;
    }
    if (!ngayGiao) {
      toast.error(t("Chọn hạn giao."));
      return;
    }
    if (hanGiao?.hanGiaoSomNhat && hanGiao?.hanBaoGiaNeuGui && ngayGiao < hanGiao.hanGiaoSomNhat) {
      toast.error(t("Hạn giao phải sau hạn báo giá hết ngày {{han}}. Chọn từ {{tu}} trở đi.", {
        han: ngayVnTuIso(hanGiao.hanBaoGiaNeuGui), tu: ngayVnTuIso(hanGiao.hanGiaoSomNhat),
      }));
      return;
    }
    if (ngayGiao < homNayIso) {
      toast.error(t("Hạn giao phải từ hôm nay trở đi."));
      return;
    }

    setSubmitting(true);
    try {
      const deliveryIso = `${ngayGiao}T17:00:00+07:00`;
      const res = await purchaseRequestService.create({
        khoNhapId: activeKho.id,
        ngayGiaoDuKien: deliveryIso,
        ghiChu: ghiChu.trim(),
        chiTietYeuCauMuaHangs: validLines.map((l) => ({
          bienTheSanPhamId: l.item.bienTheSanPhamId,
          soLuongDat: l.qty,
        })),
      });
      const created = res?.data?.data;
      toast.success(t("Đã tạo yêu cầu nhập hàng {{ma}}", { ma: created?.soYeuCauMuaHang || "" }));
      onOpenChange(false);
      onSuccess?.(created);
      if (created?.id) {
        navigate(`/purchase-requests/${created.id}`);
      }
    } catch (err) {
      toast.error(getApiErrorMessage(err, t("Không tạo được yêu cầu nhập hàng.")));
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-w-2xl">
        <DialogHeader>
          <DialogTitle>{t("Xác nhận tạo yêu cầu nhập hàng từ gợi ý")}</DialogTitle>
          <DialogDescription>
            {t("Nhập về {{kho}} với {{soMa}} mã hàng và tổng {{tong}} sản phẩm.", {
              kho: activeKho?.tenKho || t("Kho tổng"),
              soMa: validLines.length,
              tong: formatNumber(totalUnits),
            })}
          </DialogDescription>
        </DialogHeader>

        <form onSubmit={handleSubmit} className="space-y-4">
          <div className="max-h-56 overflow-y-auto rounded-md border border-bo-border">
            <table className="w-full text-left text-xs">
              <thead className="border-b border-bo-border bg-bo-surface-subtle text-bo-muted">
                <tr>
                  <th className="px-3 py-2">{t("Mã SKU")}</th>
                  <th className="px-3 py-2">{t("Sản phẩm")}</th>
                  <th className="px-2.5 py-2 text-right">{t("Q gốc")}</th>
                  <th className="px-2.5 py-2 text-right">{t("Bù giao xa")}</th>
                  <th className="px-3 py-2 text-right">{t("Số lượng đặt")}</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-bo-border">
                {allLines.map(({ item, baseQty, qty, chiTietNgay }) => {
                  const bu = Number(chiTietNgay?.soLuongThem || 0);
                  return (
                    <tr key={item.bienTheSanPhamId}>
                      <td className="px-3 py-1.5 align-top font-mono text-slate-700">{item.maSku}</td>
                      <td className="px-3 py-1.5 align-top text-bo-heading">
                        <div>{item.tenSanPham}</div>
                        {chiTietNgay?.nguyCoDutHang ? (
                          <p className="mt-0.5 text-[11px] font-medium text-red-600">
                            {t("Có thể hết hàng trước hạn giao {{count}} ngày", { count: chiTietNgay.soNgayThieuHang })}
                          </p>
                        ) : null}
                      </td>
                      <td className="px-2.5 py-1.5 text-right align-top tabular-nums text-bo-muted">
                        {formatNumber(baseQty)}
                      </td>
                      <td className="px-2.5 py-1.5 text-right align-top tabular-nums">
                        {bu > 0 ? (
                          <span className="font-medium text-bo-primary">+{formatNumber(bu)}</span>
                        ) : (
                          <span className="text-bo-muted">—</span>
                        )}
                      </td>
                      <td className="px-3 py-1.5 text-right align-top">
                        <Input
                          type="number"
                          min={0}
                          value={qty}
                          onChange={(e) => {
                            const val = Math.max(0, parseInt(e.target.value || "0", 10) || 0);
                            setModalQtyMap((prev) => ({ ...prev, [item.bienTheSanPhamId]: val }));
                          }}
                          className="ml-auto h-7 w-20 text-right tabular-nums"
                          aria-label={t("Số lượng đặt {{sku}}", { sku: item.maSku })}
                        />
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>

          {estimatedValue > 0 ? (
            <p className="text-xs text-bo-muted">
              {t("Giá trị nhập ước tính theo giá vốn gần nhất")}:{" "}
              <strong className="text-bo-heading">{formatCurrency(estimatedValue)}</strong>
            </p>
          ) : null}

          <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
            <div className="space-y-1.5">
              <Label htmlFor="dss-pr-date">{t("Hạn giao")}</Label>
              <Input
                id="dss-pr-date"
                type="date"
                min={minNgay}
                value={ngayGiao}
                onChange={(e) => setNgayGiao(e.target.value)}
                required
              />
              <div className="flex flex-wrap gap-1.5" role="group" aria-label={t("Chọn nhanh hạn giao")}>
                {mocLeadTime.nutChonNhanh.map((m) => {
                  const active = ngayGiao === m.iso;
                  const label = t("{{count}} ngày", { count: m.soNgay });
                  // Rơi trước hạn giao sớm nhất: làm mờ, không chọn được
                  const truocHan = m.iso < minNgay;
                  return (
                    <button
                      key={`${m.loai}-${m.soNgay}`}
                      type="button"
                      disabled={truocHan}
                      title={truocHan ? t("Trước hạn báo giá") : undefined}
                      onClick={() => setNgayGiao(m.iso)}
                      aria-pressed={active}
                      className={cn(
                        "h-7 rounded-md border px-2 text-[11px] font-medium transition-colors disabled:cursor-not-allowed disabled:opacity-50",
                        active
                          ? "border-bo-primary bg-bo-primary-soft text-bo-primary-strong"
                          : "border-bo-border bg-bo-surface text-slate-600 hover:border-slate-300 hover:text-bo-foreground",
                      )}
                    >
                      {label}
                    </button>
                  );
                })}
              </div>
              {mocLeadTime ? (
                <p className="text-[11px] text-bo-muted">
                  {mocLeadTime.coLichSu
                    ? t("Thời gian giao trung bình {{tb}} ngày, lâu nhất {{lau}} ngày, theo các lần nhập gần nhất.", { tb: mocLeadTime.leadTimeAvgMax, lau: mocLeadTime.leadTimeMax })
                    : t("Thời gian giao trung bình {{tb}} ngày, lâu nhất {{lau}} ngày (mã chưa nhập lần nào, tạm tính).", { tb: mocLeadTime.leadTimeAvgMax, lau: mocLeadTime.leadTimeMax })}
                </p>
              ) : null}
            </div>
            <div className="space-y-1.5">
              <Label htmlFor={khoList.length > 1 ? "dss-pr-kho" : undefined}>{t("Kho nhận hàng")}</Label>
              {khoList.length > 1 ? (
                <select
                  id="dss-pr-kho"
                  value={activeKho?.id ?? ""}
                  onChange={(e) => setSelectedKhoId(Number(e.target.value))}
                  aria-label={t("Chọn Kho tổng nhận hàng")}
                  className="flex h-9 w-full rounded-md border border-input bg-background px-3 py-1 text-sm shadow-xs focus-visible:outline-none focus-visible:ring-1 focus-visible:ring-ring"
                >
                  {khoList.map((k) => (
                    <option key={k.id} value={k.id}>
                      {k.tenKho}
                    </option>
                  ))}
                </select>
              ) : (
                <Input value={activeKho?.tenKho || t("Kho tổng")} disabled />
              )}
            </div>
          </div>

          {dieuChinh.tongThem > 0 ? (
            <div className="space-y-2 rounded-md border border-blue-200 bg-blue-50/80 px-3 py-2.5 text-xs text-blue-950">
              <p>
                {t("Hạn giao muộn hơn thời gian giao trung bình của {{soMa}} mã, nên đặt thêm {{tong}} sản phẩm để đủ bán lúc chờ.", {
                  count: dieuChinh.soMaCanBu,
                  tong: formatNumber(dieuChinh.tongThem),
                  soMa: dieuChinh.soMaCanBu,
                })}
              </p>
              <div className="flex flex-wrap items-center gap-2">
                {!daApDungDuTheoNgay ? (
                  <Button type="button" size="sm" variant="outline" onClick={handleApDungNgayGiao} className="h-7 bg-white text-xs">
                    {t("Đặt thêm {{tong}} sản phẩm", { count: dieuChinh.tongThem, tong: formatNumber(dieuChinh.tongThem) })}
                  </Button>
                ) : (
                  <span className="font-medium text-emerald-700">
                    {t("Đã cộng +{{tong}} sản phẩm cho hạn giao đã chọn", { tong: formatNumber(dieuChinh.tongThem) })}
                  </span>
                )}
                {daKhacSoGoc ? (
                  <Button type="button" size="sm" variant="ghost" onClick={handleKhoiPhucGoc} className="h-7 px-2 text-xs text-slate-600">
                    <RotateCcw className="mr-1 size-3" aria-hidden="true" />
                    {t("Khôi phục số gốc")}
                  </Button>
                ) : null}
              </div>
            </div>
          ) : daKhacSoGoc ? (
            <div className="flex items-center justify-between gap-2 rounded-md border border-bo-border bg-bo-surface-subtle px-3 py-2 text-xs text-bo-muted">
              <span>{t("Số lượng đặt đã thay đổi so với gợi ý ban đầu.")}</span>
              <Button type="button" size="sm" variant="ghost" onClick={handleKhoiPhucGoc} className="h-7 px-2 text-xs text-bo-foreground">
                <RotateCcw className="mr-1 size-3" aria-hidden="true" />
                {t("Khôi phục số gốc")}
              </Button>
            </div>
          ) : null}

          {dieuChinh.soMaGiaoSom > 0 ? (
            <div className="flex items-start gap-2 rounded-md border border-amber-200 bg-amber-50 px-3 py-2 text-xs text-amber-950">
              <AlertTriangle className="mt-0.5 size-3.5 shrink-0 text-amber-700" aria-hidden="true" />
              <span>
                {t("Hạn giao sớm hơn thời gian giao trung bình của {{soMa}} mã, cần nhà cung cấp xác nhận.", {
                  count: dieuChinh.soMaGiaoSom,
                  soMa: dieuChinh.soMaGiaoSom,
                })}
              </span>
            </div>
          ) : null}

          {dieuChinh.soMaNguyCoDutHang > 0 ? (
            <div className="flex items-start gap-2 rounded-md border border-red-200 bg-red-50 px-3 py-2 text-xs text-red-900">
              <AlertTriangle className="mt-0.5 size-3.5 shrink-0 text-red-600" aria-hidden="true" />
              <span>
                {t("{{soMa}} mã có thể hết hàng trước hạn giao, thiếu lâu nhất {{ngay}} ngày.", {
                  count: dieuChinh.soMaNguyCoDutHang,
                  soMa: dieuChinh.soMaNguyCoDutHang,
                  ngay: dieuChinh.soNgayThieuLonNhat,
                })}
              </span>
            </div>
          ) : null}

          <div className="space-y-1">
            <Label htmlFor="dss-pr-note">{t("Ghi chú yêu cầu")}</Label>
            <Textarea
              id="dss-pr-note"
              rows={2}
              value={ghiChu}
              onChange={(e) => setGhiChu(e.target.value)}
              maxLength={450}
            />
          </div>

          <DialogFooter>
            <Button type="button" variant="outline" onClick={() => onOpenChange(false)} disabled={submitting}>
              {t("Hủy")}
            </Button>
            <Button type="submit" disabled={submitting || validLines.length === 0}>
              {submitting ? t("Đang tạo yêu cầu…") : t("Tạo yêu cầu nhập")}
            </Button>
          </DialogFooter>
        </form>
      </DialogContent>
    </Dialog>
  );
}
