import { useState } from "react";
import { Loader2, PlusCircle, RefreshCw } from "lucide-react";
import { toast } from "@/lib/thongBaoNhanh";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Checkbox } from "@/components/ui/checkbox";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs";
import { kenhBanHangService } from "@/services/kenhBanHangService";
import { getApiErrorMessage } from "@/utils/apiError";
import { formatCurrency, formatNumberOrDash } from "@/utils/formatters";
import { t } from "@/i18n";
import {
  dongGoiPayloadCapNhatTuSan,
  dongGoiPayloadNhapTuSan,
  taoTrangThaiNhapTuSan,
  taoTrangThaiSaiLech,
} from "./hopDoiChieuHelper";

/**
 * Hộp đối chiếu hai bước sau khi tải sản phẩm từ sàn:
 * - Tab 1: xem trước các sản phẩm/biến thể mới trên sàn (kèm gợi ý tạo màu sắc, kích cỡ, chất liệu) rồi nhập & liên kết.
 * - Tab 2: đối chiếu sai lệch tên/giá của các SKU đã liên kết và chọn lọc cập nhật về FCentric.
 */
export default function HopDoiChieuTaiSanPham({
  open,
  onOpenChange,
  maKenh,
  tenSan,
  sanPhamMoiTrenSan = [],
  saiLechDaLienKet = [],
  onHoanTat,
}) {
  const [rowsMoi, setRowsMoi] = useState(() => taoTrangThaiNhapTuSan(sanPhamMoiTrenSan));
  const [rowsSaiLech, setRowsSaiLech] = useState(() => taoTrangThaiSaiLech(saiLechDaLienKet));
  const [tab, setTab] = useState(() => (sanPhamMoiTrenSan.length > 0 ? "san-pham-moi" : "sai-lech"));
  const [dangNhap, setDangNhap] = useState(false);
  const [dangCapNhat, setDangCapNhat] = useState(false);

  const soSpMoiChon = rowsMoi.filter((r) => r.chon).length;
  const payloadCapNhat = dongGoiPayloadCapNhatTuSan(rowsSaiLech);

  const doiChonSpMoi = (key, checked) => {
    setRowsMoi((cu) => cu.map((r) => (r.key === key ? { ...r, chon: Boolean(checked) } : r)));
  };

  const suaThuocTinhBt = (spKey, btKey, field, value) => {
    setRowsMoi((cu) =>
      cu.map((sp) =>
        sp.key === spKey
          ? {
              ...sp,
              bienThes: sp.bienThes.map((bt) => (bt.key === btKey ? { ...bt, [field]: value } : bt)),
            }
          : sp,
      ),
    );
  };

  const doiChonSaiLech = (lienKetId, field, checked) => {
    setRowsSaiLech((cu) =>
      cu.map((r) => (r.lienKetId === lienKetId ? { ...r, [field]: Boolean(checked) } : r)),
    );
  };

  const xacNhanNhap = async () => {
    const payload = dongGoiPayloadNhapTuSan(rowsMoi);
    if (!payload.sanPhams.length) return;
    setDangNhap(true);
    try {
      const res = await kenhBanHangService.nhapSanPhamTuSan(maKenh, payload);
      const soThuocTinhMoi =
        Number(res?.soMauSacTaoMoi || 0) +
        Number(res?.soKichCoTaoMoi || 0) +
        Number(res?.soChatLieuTaoMoi || 0);
      toast.success(
        t("Đã nhập {{sp}} sản phẩm và {{bt}} phân loại mới từ {{ten}}.", {
          sp: formatNumberOrDash(res?.soSanPhamTaoMoi ?? 0),
          bt: formatNumberOrDash(res?.soBienTheTaoMoi ?? 0),
          ten: tenSan,
        }),
        soThuocTinhMoi > 0
          ? {
              description: t("Đã tạo thêm {{count}} thuộc tính mới.", {
                count: soThuocTinhMoi,
              }),
            }
          : undefined,
      );
      setRowsMoi((cu) => cu.filter((r) => !r.chon));
      onHoanTat?.();
      if (rowsSaiLech.length === 0) {
        onOpenChange(false);
      } else {
        setTab("sai-lech");
      }
    } catch (error) {
      toast.error(getApiErrorMessage(error, t("Không nhập được sản phẩm từ {{ten}}", { ten: tenSan })));
    } finally {
      setDangNhap(false);
    }
  };

  const xacNhanCapNhat = async () => {
    if (!payloadCapNhat.mucs.length) return;
    setDangCapNhat(true);
    try {
      const res = await kenhBanHangService.capNhatSanPhamTuSan(maKenh, payloadCapNhat);
      toast.success(
        t("Đã cập nhật {{sp}} sản phẩm và {{bt}} biến thể từ {{ten}}.", {
          sp: formatNumberOrDash(res?.soSanPhamCapNhat ?? 0),
          bt: formatNumberOrDash(res?.soBienTheCapNhat ?? 0),
          ten: tenSan,
        }),
      );
      const daCapNhatIds = new Set(payloadCapNhat.mucs.map((m) => m.lienKetId));
      setRowsSaiLech((cu) => cu.filter((r) => !daCapNhatIds.has(r.lienKetId)));
      onHoanTat?.();
      if (rowsMoi.length === 0) {
        onOpenChange(false);
      }
    } catch (error) {
      toast.error(getApiErrorMessage(error, t("Không cập nhật được thông tin từ {{ten}}", { ten: tenSan })));
    } finally {
      setDangCapNhat(false);
    }
  };

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-h-[85vh] overflow-y-auto sm:max-w-3xl">
        <DialogHeader>
          <DialogTitle>{t("Đối chiếu dữ liệu từ {{ten}}", { ten: tenSan })}</DialogTitle>
          <DialogDescription>
            {t("Chọn sản phẩm mới từ {{ten}} để nhập về FCentric hoặc cập nhật tên, giá cho các SKU đã liên kết.", {
              ten: tenSan,
            })}
          </DialogDescription>
        </DialogHeader>

        <Tabs value={tab} onValueChange={setTab} className="w-full">
          <TabsList className="grid w-full grid-cols-2">
            <TabsTrigger value="san-pham-moi">
              {t("Sản phẩm mới trên {{ten}}", { ten: tenSan })} ({formatNumberOrDash(rowsMoi.length)})
            </TabsTrigger>
            <TabsTrigger value="sai-lech">
              {t("Sai lệch đã liên kết")} ({formatNumberOrDash(rowsSaiLech.length)})
            </TabsTrigger>
          </TabsList>

          <TabsContent value="san-pham-moi" className="mt-3 space-y-3">
            {rowsMoi.length === 0 ? (
              <p className="rounded-md border border-dashed p-6 text-center text-sm text-bo-muted">
                {t("Không có sản phẩm mới trên sàn.")}
              </p>
            ) : (
              <>
                <p className="text-xs text-bo-muted">
                  {t("Chưa có mã SKU trùng trên FCentric. Có thể chỉnh lại màu sắc, kích cỡ hoặc chất liệu trước khi nhập.")}
                </p>
                <div className="max-h-[46vh] space-y-3 overflow-y-auto pr-1">
                  {rowsMoi.map((sp) => (
                    <div key={sp.key} className="rounded-lg border border-bo-border bg-bo-surface p-3">
                      <label className="flex cursor-pointer items-center gap-2.5 font-medium text-sm text-bo-foreground">
                        <Checkbox
                          checked={sp.chon}
                          onCheckedChange={(checked) => doiChonSpMoi(sp.key, checked)}
                        />
                        <span className="truncate">{sp.tenSanPham}</span>
                      </label>
                      <div className="mt-2.5 space-y-2 pl-6">
                        {sp.bienThes.map((bt) => (
                          <div key={bt.key} className="rounded-md border border-slate-200 bg-slate-50/70 p-2.5 text-xs">
                            <div className="flex flex-wrap items-center justify-between gap-2">
                              <span className="font-mono font-medium text-slate-800">
                                {bt.maSkuSan || `${t("Mã trên sàn")}: ${bt.maSanPhamKenh}`}
                              </span>
                              <span className="tabular-nums font-medium text-slate-700">
                                {bt.giaBan ? formatCurrency(bt.giaBan) : "—"}
                              </span>
                            </div>
                            <div className="mt-2 grid grid-cols-1 gap-2 sm:grid-cols-3">
                              <div>
                                <div className="mb-1 flex items-center justify-between gap-1 text-[11px] text-slate-500">
                                  <span>{t("Màu sắc")}</span>
                                  {bt.taoMoiMauSac && bt.tenMauSac === bt.mauSacGoc ? (
                                    <Badge variant="outline" className="border-amber-300 bg-amber-50 px-1 py-0 text-[10px] text-amber-700">
                                      {t("Sẽ tạo mới")}
                                    </Badge>
                                  ) : null}
                                </div>
                                <Input
                                  value={bt.tenMauSac}
                                  onChange={(e) => suaThuocTinhBt(sp.key, bt.key, "tenMauSac", e.target.value)}
                                  className="h-8 bg-white text-xs"
                                  aria-label={t("Màu sắc")}
                                />
                              </div>
                              <div>
                                <div className="mb-1 flex items-center justify-between gap-1 text-[11px] text-slate-500">
                                  <span>{t("Kích cỡ")}</span>
                                  {bt.taoMoiKichCo && bt.tenSize === bt.sizeGoc ? (
                                    <Badge variant="outline" className="border-amber-300 bg-amber-50 px-1 py-0 text-[10px] text-amber-700">
                                      {t("Sẽ tạo mới")}
                                    </Badge>
                                  ) : null}
                                </div>
                                <Input
                                  value={bt.tenSize}
                                  onChange={(e) => suaThuocTinhBt(sp.key, bt.key, "tenSize", e.target.value)}
                                  className="h-8 bg-white text-xs"
                                  aria-label={t("Kích cỡ")}
                                />
                              </div>
                              <div>
                                <div className="mb-1 flex items-center justify-between gap-1 text-[11px] text-slate-500">
                                  <span>{t("Chất liệu")}</span>
                                  {bt.taoMoiChatLieu && bt.tenChatLieu === bt.chatLieuGoc ? (
                                    <Badge variant="outline" className="border-amber-300 bg-amber-50 px-1 py-0 text-[10px] text-amber-700">
                                      {t("Sẽ tạo mới")}
                                    </Badge>
                                  ) : null}
                                </div>
                                <Input
                                  value={bt.tenChatLieu}
                                  onChange={(e) => suaThuocTinhBt(sp.key, bt.key, "tenChatLieu", e.target.value)}
                                  className="h-8 bg-white text-xs"
                                  aria-label={t("Chất liệu")}
                                />
                              </div>
                            </div>
                          </div>
                        ))}
                      </div>
                    </div>
                  ))}
                </div>
                <DialogFooter>
                  <Button type="button" variant="outline" onClick={() => onOpenChange(false)} disabled={dangNhap}>
                    {t("Đóng")}
                  </Button>
                  <Button type="button" onClick={xacNhanNhap} disabled={dangNhap || soSpMoiChon === 0}>
                    {dangNhap ? <Loader2 className="mr-1.5 size-4 animate-spin" /> : <PlusCircle className="mr-1.5 size-4" />}
                    {dangNhap
                      ? t("Đang xử lý…")
                      : t("Nhập {{count}} sản phẩm và liên kết", { count: soSpMoiChon })}
                  </Button>
                </DialogFooter>
              </>
            )}
          </TabsContent>

          <TabsContent value="sai-lech" className="mt-3 space-y-3">
            {rowsSaiLech.length === 0 ? (
              <p className="rounded-md border border-dashed p-6 text-center text-sm text-bo-muted">
                {t("Không có sai lệch tên hoặc giá nào.")}
              </p>
            ) : (
              <>
                <p className="text-xs text-bo-muted">
                  {t("Chọn các mục sai lệch giữa FCentric và {{ten}} để ghi đè về dữ liệu gốc.", { ten: tenSan })}
                </p>
                <div className="max-h-[46vh] space-y-2.5 overflow-y-auto pr-1">
                  {rowsSaiLech.map((muc) => (
                    <div key={muc.lienKetId} className="rounded-lg border border-bo-border bg-bo-surface p-3 text-xs">
                      <div className="font-mono font-semibold text-slate-800">{muc.maSku}</div>
                      {muc.lechTen ? (
                        <div className="mt-2 flex items-start justify-between gap-3 rounded bg-slate-50 p-2">
                          <div className="min-w-0 flex-1 space-y-0.5">
                            <div>
                              <span className="text-slate-500">{t("Trên FCentric")}: </span>
                              <span className="font-medium text-slate-800">{muc.tenFcentric}</span>
                            </div>
                            <div>
                              <span className="text-slate-500">{t("Trên {{ten}}", { ten: tenSan })}: </span>
                              <span className="font-medium text-bo-primary">{muc.tenTrenSan}</span>
                            </div>
                          </div>
                          <label className="flex shrink-0 cursor-pointer items-center gap-1.5 font-medium">
                            <Checkbox
                              checked={muc.capNhatTen}
                              onCheckedChange={(c) => doiChonSaiLech(muc.lienKetId, "capNhatTen", c)}
                            />
                            {t("Cập nhật tên")}
                          </label>
                        </div>
                      ) : null}
                      {muc.lechGia ? (
                        <div className="mt-2 flex items-center justify-between gap-3 rounded bg-slate-50 p-2">
                          <div className="flex flex-wrap gap-3 tabular-nums">
                            <span>
                              <span className="text-slate-500">{t("Trên FCentric")}: </span>
                              <strong className="text-slate-800">{formatCurrency(muc.giaFcentric)}</strong>
                            </span>
                            <span>
                              <span className="text-slate-500">{t("Trên {{ten}}", { ten: tenSan })}: </span>
                              <strong className="text-bo-primary">{formatCurrency(muc.giaTrenSan)}</strong>
                            </span>
                          </div>
                          <label className="flex shrink-0 cursor-pointer items-center gap-1.5 font-medium">
                            <Checkbox
                              checked={muc.capNhatGia}
                              onCheckedChange={(c) => doiChonSaiLech(muc.lienKetId, "capNhatGia", c)}
                            />
                            {t("Cập nhật giá")}
                          </label>
                        </div>
                      ) : null}
                    </div>
                  ))}
                </div>
                <DialogFooter>
                  <Button type="button" variant="outline" onClick={() => onOpenChange(false)} disabled={dangCapNhat}>
                    {t("Đóng")}
                  </Button>
                  <Button type="button" onClick={xacNhanCapNhat} disabled={dangCapNhat || payloadCapNhat.mucs.length === 0}>
                    {dangCapNhat ? <Loader2 className="mr-1.5 size-4 animate-spin" /> : <RefreshCw className="mr-1.5 size-4" />}
                    {dangCapNhat ? t("Đang xử lý…") : t("Cập nhật về FCentric")}
                  </Button>
                </DialogFooter>
              </>
            )}
          </TabsContent>
        </Tabs>
      </DialogContent>
    </Dialog>
  );
}
