import { useMemo, useState } from "react";
import { ArrowUpRight, FileClock, Search, Sparkles } from "lucide-react";
import { cn } from "@/lib/utils";
import { Button } from "@/components/ui/button";
import { Checkbox } from "@/components/ui/checkbox";
import { Dialog, DialogContent, DialogDescription, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import AnhBienThe from "@/components/chung-tu/AnhBienThe";
import { khopTuKhoa, soVN, tachTuKhoa } from "@/components/chung-tu/bangChungTu";
import { CHAN_HOP, DAU_HOP, HOP, MO_TA_HOP, NUT_CHINH, NUT_QUAY_LAI, O_NHAP, TIEU_DE_HOP } from "@/components/chung-tu/kieuHopThoai";
import { MauCo, OTinhTrang } from "@/components/order/goi-y-nhap/hienThi";
import { tenTinhTrang } from "@/components/order/goi-y-nhap/dinhDang";
import { sapXep } from "@/components/order/goi-y-nhap/goiYNhap";
import { O_CHON } from "./kieuTaoYeuCau";
import { dongTimCua, khoaSanPham, laGoiY, mucDssCua } from "./tinhTaoYeuCau";
import { t, tCoPhanTu } from "@/i18n";

// Hiện dần: kho lớn có thể vài nghìn mã cần nhập, vẽ hết một lần làm hộp mở chậm
const SO_MA_HIEN = 60;

// Điện thoại (< 768px): 3 cột (chọn · sản phẩm · số đặt), tình trạng và tồn khả dụng ghi thành dòng phụ dưới SKU
const LUOI = "grid grid-cols-[44px_minmax(0,1fr)_76px] items-center md:grid-cols-[44px_minmax(220px,1fr)_136px_104px_76px]";
const CHI_MAY_TINH = "max-md:hidden";

const trangThai = (ids, chon) => {
  const so = ids.filter((id) => chon.has(String(id))).length;
  return so === 0 ? false : so === ids.length ? true : "indeterminate";
};

// Mở ở thẻ mới: rời màn Tạo yêu cầu thì mất yêu cầu đang lập
const LIEN_KET_THE_MOI = { target: "_blank", rel: "noopener noreferrer" };

/** "Đã có yêu cầu nhập YC-…" dưới SKU, cùng chữ với màn Gợi ý nhập hàng; mã yêu cầu mở yêu cầu đó ở thẻ mới. */
function DaCoYeuCau({ yeuCau }) {
  const ma = (
    <a
      href={`/purchase-requests/${yeuCau.id}`}
      {...LIEN_KET_THE_MOI}
      title={t("Mở yêu cầu nhập {{ma}}", { ma: yeuCau.ma })}
      className="inline-flex items-center gap-0.5 whitespace-nowrap rounded-sm underline decoration-amber-300 underline-offset-2 hover:text-amber-900 hover:decoration-amber-700 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-bo-primary/30"
    >
      {yeuCau.ma}
      <ArrowUpRight className="size-3" aria-hidden="true" />
    </a>
  );
  return (
    <span className="mt-0.5 inline-flex items-center gap-1 text-[11px] font-medium leading-4 text-amber-700">
      <FileClock className="size-3 shrink-0" aria-hidden="true" />
      <span>
        {Number(yeuCau.soYeuCau) > 1
          ? tCoPhanTu("Đã có {{count}} yêu cầu nhập, mới nhất {{ma}}", { count: Number(yeuCau.soYeuCau), ma })
          : tCoPhanTu("Đã có yêu cầu nhập {{ma}}", { ma })}
      </span>
    </span>
  );
}

/**
 * Hộp "Gợi ý cần nhập": các mã đang ở tab Cần đặt của màn Gợi ý nhập hàng (cộng mọi kho), mỗi mã một dòng, gấp lên trước
 * theo cùng luật tình trạng của màn đó (Hết hàng → Thiếu hàng → Sắp hết hàng, cùng mức thì ít ngày còn bán trước). Tích
 * để thêm cả loạt theo số đặt. Mặc định tích mọi mã chưa có trong yêu cầu này và không nằm trong yêu cầu nhập khác đang
 * xử lý (ẩn các mã đó, bật lại được; hiện lại thì không tích sẵn). Mã đã có trong yêu cầu hiện mờ, không tích được.
 *
 * - `dsHang`: danh mục hàng Kho tổng; `dong`: dòng đang có; `tenKho`; `cauHinhDss` để báo khi đang ở kịch bản Ngừng nhập.
 * - `onThem(ids)`: thêm các mã đã tích (màn tự lấy số đặt). Mã đang ẩn (trong yêu cầu khác) không tính là đã chọn.
 * - `traTieuDiemVe` (ref): đóng hộp thì đưa tiêu điểm về phần tử này (ô tìm thêm hàng).
 */
export default function HopGoiYCanNhap({ mo, onDoiMo, dsHang, dong, tenKho, cauHinhDss, onThem, traTieuDiemVe }) {
  return (
    <Dialog open={mo} onOpenChange={onDoiMo}>
      <DialogContent
        showCloseButton={false}
        className={cn(HOP, "sm:max-w-[760px]")}
        onCloseAutoFocus={(e) => {
          const el = traTieuDiemVe?.current;
          if (el?.isConnected && !el.disabled) { e.preventDefault(); el.focus(); }
        }}
      >
        {mo ? <NoiDung dsHang={dsHang} dong={dong} tenKho={tenKho} cauHinhDss={cauHinhDss} onThem={onThem} onDong={() => onDoiMo(false)} /> : null}
      </DialogContent>
    </Dialog>
  );
}

function NoiDung({ dsHang, dong, tenKho, cauHinhDss, onThem, onDong }) {
  const daCo = useMemo(() => new Map((dong ?? []).map((d) => [String(d.bienTheId), d.soLuong])), [dong]);
  // Mỗi mã kèm dạng dòng của màn Gợi ý nhập hàng (`muc`) để xếp và tô tình trạng cùng một luật
  const goiY = useMemo(() => {
    const ds = (dsHang ?? []).filter(laGoiY).map((bt) => ({ ...mucDssCua(bt), bt }));
    return sapXep(ds).map((m) => ({ bt: m.bt, muc: m }));
  }, [dsHang]);
  const soTrung = useMemo(() => goiY.filter(({ bt }) => bt.yeuCauMo && !daCo.has(String(bt.bienTheId))).length, [goiY, daCo]);
  const [tuKhoa, setTuKhoa] = useState("");
  const [anTrung, setAnTrung] = useState(true);
  const [soMaHien, setSoMaHien] = useState(SO_MA_HIEN);
  // Chỉ tích sẵn một lần lúc mở hộp
  const [chon, setChon] = useState(() => new Set(goiY
    .filter(({ bt }) => !bt.yeuCauMo && !daCo.has(String(bt.bienTheId)))
    .map(({ bt }) => String(bt.bienTheId))));

  const hien = useMemo(() => {
    const tu = tachTuKhoa(tuKhoa);
    return goiY.filter(({ bt }) => (!anTrung || !bt.yeuCauMo || daCo.has(String(bt.bienTheId)))
      && (!tu.length || khopTuKhoa(dongTimCua(bt), tu)));
  }, [goiY, tuKhoa, anTrung, daCo]);
  const soSpHien = useMemo(() => new Set(hien.map(({ bt }) => khoaSanPham(bt))).size, [hien]);

  const chonDuoc = hien.filter(({ bt }) => !daCo.has(String(bt.bienTheId))).map(({ bt }) => String(bt.bienTheId));
  const daChon = goiY.map(({ bt }) => bt).filter((bt) => chon.has(String(bt.bienTheId)) && !daCo.has(String(bt.bienTheId))
    && (!anTrung || !bt.yeuCauMo));
  const soSp = new Set(daChon.map(khoaSanPham)).size;
  const tong = daChon.reduce((s, bt) => s + Number(bt.soLuongDeXuat || 0), 0);

  const datChon = (ids, co) => setChon((cu) => {
    const moi = new Set(cu);
    ids.forEach((id) => (co ? moi.add(id) : moi.delete(id)));
    return moi;
  });
  const ttTatCa = chonDuoc.length ? trangThai(chonDuoc, chon) : false;
  const ngungNhap = cauHinhDss?.cheDo === "GLOBAL_PRESET" && cauHinhDss?.kichBanChung === "PRESET_04_PHASE_OUT";

  return (
    <>
      <DialogHeader className={DAU_HOP}>
        <DialogTitle className={cn(TIEU_DE_HOP, "flex items-center gap-2")}>
          <Sparkles className="size-[18px] text-bo-primary" aria-hidden="true" />
          {t("Gợi ý cần nhập · {{tenKho}}", { tenKho: tenKho || t("Kho tổng") })}
        </DialogTitle>
        <DialogDescription className={MO_TA_HOP}>
          {t("Những mã nên nhập thêm, tính từ sức bán gần đây và tồn ở tất cả các kho.")}{" "}
          <a
            href="/purchase-requests/dss?cachTinh=1"
            {...LIEN_KET_THE_MOI}
            title={t("Mở màn Gợi ý nhập hàng ở thẻ mới")}
            className="inline-flex items-center gap-0.5 whitespace-nowrap font-medium text-bo-primary hover:underline"
          >
            {t("Xem cách tính số đặt")}
            <ArrowUpRight className="size-3.5" aria-hidden="true" />
          </a>
        </DialogDescription>
      </DialogHeader>

      <div className="flex shrink-0 flex-wrap items-center gap-x-4 gap-y-2 px-5 pb-3 pt-4 sm:px-6">
        <label className="relative w-full min-w-0 sm:w-72">
          <span className="sr-only">{t("Tìm trong gợi ý")}</span>
          <Search className="pointer-events-none absolute left-2.5 top-2.5 size-4 text-bo-muted" aria-hidden="true" />
          <input
            type="search"
            autoComplete="off"
            value={tuKhoa}
            onChange={(e) => { setTuKhoa(e.target.value); setSoMaHien(SO_MA_HIEN); }}
            placeholder={t("Tìm tên, SKU, màu, cỡ, nhóm hàng")}
            className={cn(O_NHAP, "pl-8")}
          />
        </label>
        {soTrung > 0 ? (
          <label className="flex cursor-pointer items-center gap-2 text-[13px] leading-5 text-slate-700">
            <Checkbox checked={anTrung} onCheckedChange={(v) => setAnTrung(v === true)} className={O_CHON} />
            {t("Ẩn mã đã có yêu cầu nhập đang xử lý ({{soTrung}})", { soTrung: soVN(soTrung) })}
          </label>
        ) : null}
        <span className="text-[13px] tabular-nums text-bo-muted sm:ml-auto">
          {t("{{soMa}} mã · {{soSp}} sản phẩm", { count: hien.length, soMa: soVN(hien.length), soSp: soVN(soSpHien) })}
        </span>
      </div>

      <div className="min-h-0 flex-1 overflow-auto border-y border-bo-border" role="table" aria-label={t("Mã gợi ý cần nhập")}>
        <div className="md:min-w-[600px]">
          <div role="row" className={cn(LUOI, "sticky top-0 z-[1] border-b border-bo-border bg-bo-surface-subtle text-xs font-medium leading-4 text-bo-muted")}>
            <span role="columnheader" className="flex items-center py-2.5 pl-5 sm:pl-6">
              <Checkbox
                checked={ttTatCa}
                disabled={!chonDuoc.length}
                onCheckedChange={() => datChon(chonDuoc, ttTatCa !== true)}
                aria-label={t("Chọn tất cả mã gợi ý đang hiện")}
                className={O_CHON}
              />
            </span>
            <span role="columnheader" className="px-3 py-2.5">{t("Sản phẩm")}</span>
            <span
              role="columnheader"
              className={cn("whitespace-nowrap px-3 py-2.5", CHI_MAY_TINH)}
              title={t("Tính theo sức bán và thời gian giao, gộp mọi kho. Khác tình trạng ở Báo cáo tồn kho, vốn so với tồn tối thiểu của từng kho.")}
            >
              {t("Tình trạng", { context: "ton_kho" })}
            </span>
            <span
              role="columnheader"
              className={cn("whitespace-nowrap px-3 py-2.5 text-right", CHI_MAY_TINH)}
              title={t("Tồn thực tế cộng đang về, trừ hàng giữ cho đơn chưa xuất, trên mọi kho đang hoạt động")}
            >
              {t("Tồn khả dụng")}
            </span>
            <span role="columnheader" className="whitespace-nowrap py-2.5 pl-3 pr-5 text-right sm:pr-6">{t("Số đặt")}</span>
          </div>
          {hien.slice(0, soMaHien).map(({ bt, muc }) => {
            const slCo = daCo.get(String(bt.bienTheId));
            const coRoi = slCo !== undefined;
            const daTich = !coRoi && chon.has(String(bt.bienTheId));
            const dangVe = Number(bt.dangVe || 0);
            return (
              <div key={bt.bienTheId} role="row" className={cn(LUOI, "border-b border-slate-100 text-[13px] tabular-nums last:border-b-0", coRoi && "text-bo-muted")}>
                <span role="cell" className="flex items-center py-2.5 pl-5 sm:pl-6">
                  <Checkbox
                    checked={coRoi || daTich}
                    disabled={coRoi}
                    onCheckedChange={() => datChon([String(bt.bienTheId)], !daTich)}
                    aria-label={t("Chọn {{ten}}", { ten: `${bt.tenSanPham} ${bt.tenMau || ""} ${bt.tenSize || ""}`.trim() })}
                    className={O_CHON}
                  />
                </span>
                <span role="cell" className="flex min-w-0 items-center gap-2.5 px-3 py-2.5">
                  <AnhBienThe src={bt.anh} co="sm" />
                  <span className="flex min-w-0 flex-col items-start" title={bt.tenSanPham}>
                    <span className={cn("block max-w-full truncate font-medium", !coRoi && "text-bo-foreground")}>{bt.tenSanPham}</span>
                    <span className="block max-w-full truncate text-xs leading-4 text-slate-600"><MauCo item={muc} /></span>
                    {coRoi ? <span className="mt-0.5 text-xs text-bo-muted">{t("Đã có trong yêu cầu này · {{slCo}}", { slCo: soVN(slCo) })}</span> : null}
                    {!coRoi && bt.yeuCauMo ? <DaCoYeuCau yeuCau={bt.yeuCauMo} /> : null}
                    <span className="mt-0.5 text-xs leading-4 text-bo-muted md:hidden">
                      {t("{{tinhTrang}} · Tồn khả dụng {{khaDung}}", { tinhTrang: tenTinhTrang(muc), khaDung: soVN(bt.khaDung) })}
                    </span>
                  </span>
                </span>
                <span role="cell" className={cn("px-3 py-2.5", CHI_MAY_TINH)}>
                  <OTinhTrang item={muc} gon />
                </span>
                <span role="cell" className={cn("flex flex-col items-end px-3 py-2.5", CHI_MAY_TINH)}>
                  <span>{soVN(bt.khaDung)}</span>
                  {dangVe > 0 ? (
                    <span className="whitespace-nowrap text-[11px] leading-4 text-bo-muted">{t("gồm {{dangVe}} đang về", { dangVe: soVN(dangVe) })}</span>
                  ) : null}
                </span>
                <span role="cell" className="py-2.5 pl-3 pr-5 text-right font-semibold sm:pr-6">{soVN(bt.soLuongDeXuat)}</span>
              </div>
            );
          })}
          {hien.length > soMaHien ? (
            <div className="flex justify-center px-6 py-3">
              <Button
                type="button"
                variant="outline"
                size="sm"
                className="border-bo-border bg-bo-surface text-bo-foreground shadow-none hover:bg-bo-surface-subtle"
                onClick={() => setSoMaHien((n) => n + SO_MA_HIEN)}
              >
                {t("Hiện thêm {{soThem}} mã (còn {{soCon}})", {
                  count: Math.min(SO_MA_HIEN, hien.length - soMaHien),
                  soThem: soVN(Math.min(SO_MA_HIEN, hien.length - soMaHien)),
                  soCon: soVN(hien.length - soMaHien),
                })}
              </Button>
            </div>
          ) : null}
          {!hien.length ? (
            <p className="px-6 py-8 text-center text-sm text-bo-muted">
              {goiY.length
                ? t("Không có mã gợi ý nào khớp.")
                : ngungNhap
                  ? t("Gợi ý nhập hàng đang để kịch bản Ngừng nhập nên không có mã nào cần đặt.")
                  : t("Toàn hệ thống chưa có mã nào cần đặt.")}
            </p>
          ) : null}
        </div>
      </div>

      <div className={CHAN_HOP}>
        <span className="mr-auto text-[13px] tabular-nums text-bo-muted">
          {t("Đã chọn")} <b className="font-semibold text-bo-foreground">{soVN(daChon.length)}</b>{" "}
          {t("mã · {{soSp}} sản phẩm · tổng", { count: daChon.length, soSp: soVN(soSp) })}{" "}
          <b className="font-semibold text-bo-foreground">{soVN(tong)}</b>
        </span>
        <Button type="button" variant="outline" className={NUT_QUAY_LAI} onClick={onDong}>{t("Quay lại")}</Button>
        <Button
          type="button"
          className={NUT_CHINH}
          disabled={!daChon.length}
          onClick={() => onThem?.(daChon.map((bt) => bt.bienTheId))}
        >
          {t("Thêm {{soMa}} mã", { count: daChon.length, soMa: soVN(daChon.length) })}
        </Button>
      </div>
    </>
  );
}
