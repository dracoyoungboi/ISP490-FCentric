import { useRef, useState } from "react";
import { FileClock, Lock } from "lucide-react";
import { Checkbox } from "@/components/ui/checkbox";
import { Popover, PopoverAnchor, PopoverContent } from "@/components/ui/popover";
import { Link } from "react-router-dom";
import { t, tCoPhanTu } from "@/i18n";
import { cn } from "@/lib/utils";
import { chonDuoc, chonHangLoat, docSoDat, hanDat, laNgungNhap, tonBanDuoc } from "./goiYNhap";
import { cauLoiSoDat, ngayVN, soBan, soVN } from "./dinhDang";
import { MauCo, OTinhTrang } from "./hienThi";
import { LUA_CHON_KICH_BAN } from "@/constants/goiYNhapHang";
import {
  GiaiThichConBan, GiaiThichHanDat, GiaiThichSoDat, GiaiThichTonKhaDung, KhungGiaiThich, NutGiaiThichCot, SoBamDuoc,
} from "./GiaiThichSo";

const O_CHON = "border-slate-300 data-[state=checked]:border-bo-primary data-[state=checked]:bg-bo-primary data-[state=checked]:text-white data-[state=indeterminate]:border-bo-primary data-[state=indeterminate]:bg-bo-primary data-[state=indeterminate]:text-white";

/** Ô Số đặt: sửa được; bấm vào ô thì hộp "Vì sao nên đặt" hiện cạnh ô, rời ô thì đóng. */
function OSoDat({ item, cauHinh, soNgayQuanSat, giaTri, onDoi, chiXem }) {
  const [mo, setMo] = useState(false);
  const hopRef = useRef(null);
  const oRef = useRef(null);
  const goiY = Number(item.suggestedOrderQty);
  const chuoi = giaTri ?? String(goiY);
  const { giaTri: so, loi } = docSoDat(chuoi);
  const daSua = !loi && so !== goiY;
  const noiDung = (onDong) => <GiaiThichSoDat item={item} cauHinh={cauHinh} soNgayQuanSat={soNgayQuanSat} soDangNhap={loi ? null : so} onDong={onDong} />;

  if (chiXem) {
    return (
      <SoBamDuoc nhan={t("Vì sao nên đặt {{n}} cái", { n: soVN(goiY) })} align="end" noiDung={noiDung} className="text-sm font-semibold tabular-nums text-bo-heading">
        {soVN(goiY)}
      </SoBamDuoc>
    );
  }
  return (
    <Popover open={mo} onOpenChange={setMo}>
      <PopoverAnchor asChild>
        <input
          ref={oRef}
          inputMode="numeric"
          value={chuoi}
          onChange={(e) => onDoi(e.target.value)}
          onFocus={(e) => {
            setMo(true);
            e.target.select();
          }}
          onBlur={(e) => {
            if (e.relatedTarget && hopRef.current?.contains(e.relatedTarget)) return;
            setMo(false);
            if (!loi && String(so) !== chuoi) onDoi(String(so));
          }}
          onKeyDown={(e) => {
            if (e.key === "Escape") setMo(false);
          }}
          aria-label={t("Số đặt {{sku}}", { sku: item.maSku })}
          aria-invalid={loi ? true : undefined}
          className={cn(
            "h-8 w-20 rounded-md border bg-white px-2 text-right text-sm tabular-nums text-bo-heading focus:outline-none focus:ring-2",
            loi ? "border-red-500 focus:ring-red-500/25" : daSua ? "border-bo-primary focus:ring-bo-primary/30" : "border-bo-input-border focus:ring-bo-primary/30",
          )}
        />
      </PopoverAnchor>
      {loi ? (
        <div className="mt-0.5 text-[11px] leading-4 text-red-600">{cauLoiSoDat(loi)}</div>
      ) : daSua ? (
        <div className="mt-0.5 whitespace-nowrap text-[11px] tabular-nums text-bo-muted">{t("gợi ý {{n}}", { n: soVN(goiY) })}</div>
      ) : null}
      <PopoverContent
        ref={hopRef}
        side="bottom"
        align="end"
        sideOffset={6}
        collisionPadding={16}
        role="dialog"
        aria-label={t("Vì sao nên đặt {{n}} cái", { n: soVN(goiY) })}
        onOpenAutoFocus={(e) => e.preventDefault()}
        onInteractOutside={(e) => {
          if (e.target === oRef.current) e.preventDefault();
        }}
        onCloseAutoFocus={(e) => e.preventDefault()}
        className="w-[340px] max-w-[calc(100vw-32px)] rounded-xl border border-bo-border bg-white p-4 text-bo-foreground shadow-xl"
      >
        {noiDung(() => setMo(false))}
      </PopoverContent>
    </Popover>
  );
}

/**
 * Dòng "Đã có yêu cầu nhập …" dưới tên mã: mã yêu cầu bấm được, mở trang chi tiết yêu cầu nhập (mới nhất nếu có nhiều).
 * Máy chủ cũ chưa trả openPrId thì mã chỉ hiện chữ.
 */
function YeuCauDangMo({ item }) {
  const ma = item.openPrId ? (
    <Link
      to={`/purchase-requests/${item.openPrId}`}
      title={t("Mở yêu cầu nhập {{ma}}", { ma: item.openPrCode })}
      className="whitespace-nowrap rounded-sm underline decoration-amber-300 underline-offset-2 hover:text-amber-900 hover:decoration-amber-700 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-bo-primary/30"
    >
      {item.openPrCode}
    </Link>
  ) : (
    <span>{item.openPrCode}</span>
  );
  return (
    <div className="mt-0.5 inline-flex items-center gap-1 text-[11px] font-medium text-amber-700">
      <FileClock className="size-3 shrink-0" aria-hidden="true" />
      <span>
        {Number(item.openPrCount) > 1
          ? tCoPhanTu("Đã có {{count}} yêu cầu nhập, mới nhất {{ma}}", { count: Number(item.openPrCount), ma })
          : tCoPhanTu("Đã có yêu cầu nhập {{ma}}", { ma })}
      </span>
    </div>
  );
}

/** Ô Hạn đặt: ngày muộn nhất nên đặt, hoặc "Đặt ngay" khi đã tới / quá hạn. */
function OHanDat({ item, cauHinh, homNay }) {
  const han = hanDat(item, homNay, cauHinh);
  if (!han) {
    // Cần đặt mà kho đã hết nhưng chưa có sức bán (hàng giữ cho đơn nhiều hơn hàng có): không có ngày để tính, vẫn đặt ngay
    if (item.needsReorder && !laNgungNhap(item) && tonBanDuoc(item) <= 0) {
      return (
        <div>
          <span className="block text-sm font-medium text-red-700">{t("Đặt ngay")}</span>
          <span className="block text-[11px] leading-4 text-bo-muted">{t("kho đã hết")}</span>
        </div>
      );
    }
    return <span className="text-bo-muted">—</span>;
  }
  let tren;
  let duoi;
  let mau;
  if (tonBanDuoc(item) <= 0) {
    // Kho đã hết: ngày quá hạn tính ra chỉ là hôm nay trừ thời gian giao hàng, không phải ngày hết thật
    tren = t("Đặt ngay");
    duoi = t("kho đã hết");
    mau = "text-red-700";
  } else if (han.conNgay < 0) {
    tren = t("Đặt ngay");
    duoi = t("quá hạn từ {{ngay}}", { ngay: ngayVN(han.iso) });
    mau = "text-red-700";
  } else if (han.conNgay === 0) {
    tren = t("Đặt ngay");
    duoi = t("hạn là hôm nay");
    mau = "text-red-700";
  } else {
    tren = ngayVN(han.iso);
    duoi = t("còn {{count}} ngày", { count: han.conNgay });
    mau = han.conNgay <= 2 ? "text-amber-800" : "text-bo-heading";
  }
  return (
    <SoBamDuoc
      nhan={t("Hạn đặt")}
      noiDung={(onDong) => <GiaiThichHanDat item={item} cauHinh={cauHinh} homNay={homNay} onDong={onDong} />}
    >
      <span className={cn("block text-sm font-medium tabular-nums", mau)}>{tren}</span>
      <span className="block text-[11px] leading-4 tabular-nums text-bo-muted">{duoi}</span>
    </SoBamDuoc>
  );
}

/** Chế độ tự chọn theo mức bán: mỗi mã một kịch bản, ghi dưới ô Số đặt. Kịch bản chung thì không lặp lại trên mọi dòng. */
function KichBanMa({ item, cauHinh }) {
  if (cauHinh?.mode !== "BY_ABC_CLASS") return null;
  const kb = LUA_CHON_KICH_BAN.find((x) => x.preset === item.appliedPreset);
  if (!kb) return null;
  return (
    <div className="mt-1 inline-flex items-center gap-1 whitespace-nowrap text-[11px] font-medium leading-4" style={{ color: kb.mau }}>
      <span className="size-1.5 rounded-full" style={{ background: kb.mau }} aria-hidden="true" />
      {t(kb.ten)}
    </div>
  );
}

function DongMa({item, cauHinh, homNay, soNgayQuanSat, coTheChon, coCotChon, daChon, onChon, giaTriSoDat, onDoiSoDat }) {
  const coO = coTheChon && chonDuoc(item);
  return (
    <tr className={cn("h-14 hover:bg-bo-surface-subtle", daChon ? "bg-blue-50/40" : "bg-white")}>
      {coCotChon ? (
        <td className="w-11 pl-4 pr-2 align-middle">
          {coO ? (
            <Checkbox
              checked={daChon}
              onCheckedChange={(v) => onChon([item.bienTheSanPhamId], v === true)}
              aria-label={t("Chọn {{sku}}", { sku: item.maSku })}
              className={O_CHON}
            />
          ) : null}
        </td>
      ) : null}
      <td className={cn("py-2 pr-3 align-middle", !coCotChon && "pl-4")}>
        <div className="min-w-0" title={item.tenSanPham}>
          <div className="line-clamp-2 text-sm font-semibold leading-5 text-bo-heading">{item.tenSanPham}</div>
          <div className="truncate text-xs text-slate-600">
            <MauCo item={item} />
          </div>
          {item.openPrCode ? <YeuCauDangMo item={item} /> : null}
        </div>
      </td>
      <td className="px-3 align-middle">
        <SoBamDuoc
          nhan={t("Còn bán được")}
          noiDung={(onDong) => <GiaiThichConBan item={item} cauHinh={cauHinh} soNgayQuanSat={soNgayQuanSat} homNay={homNay} onDong={onDong} />}
        >
          <OTinhTrang item={item} soNgayQuanSat={soNgayQuanSat} />
        </SoBamDuoc>
      </td>
      <td className="px-3 align-middle text-sm">
        <OHanDat item={item} cauHinh={cauHinh} homNay={homNay} />
      </td>
      <td className={cn("px-3 text-right align-middle text-sm tabular-nums", Number(item.onHand) <= 0 ? "text-red-600" : "text-bo-heading")}>
        {soVN(item.onHand)}
      </td>
      <td className={cn("px-3 text-right align-middle text-sm tabular-nums", Number(item.incoming) > 0 ? "text-bo-primary" : "text-bo-muted")}>
        {Number(item.incoming) > 0 ? `+${soVN(item.incoming)}` : "—"}
      </td>
      <td className="px-3 text-right align-middle text-sm">
        <SoBamDuoc
          nhan={t("Tồn khả dụng")}
          align="end"
          noiDung={(onDong) => <GiaiThichTonKhaDung item={item} onDong={onDong} />}
          className={cn("-mr-1.5 inline-block text-right font-semibold tabular-nums", Number(item.ftu) <= 0 ? "text-red-600" : "text-bo-heading")}
        >
          {soVN(item.ftu)}
        </SoBamDuoc>
        {Number(item.outgoing) > 0 ? (
          <div className="text-[11px] leading-4 tabular-nums text-bo-muted">{t("giữ cho đơn {{n}}", { n: soVN(item.outgoing) })}</div>
        ) : null}
      </td>
      <td className="px-3 text-right align-middle text-sm tabular-nums text-bo-heading">
        {Number(item.avgDailyDemand) > 0 ? soBan(item.avgDailyDemand) : "—"}
      </td>
      <td className="py-2 pl-3 pr-4 text-right align-middle">
        {laNgungNhap(item) ? (
          <span className="inline-flex items-center gap-1 whitespace-nowrap text-xs text-slate-500">
            <Lock className="size-3.5" aria-hidden="true" />
            {t("Ngừng nhập")}
          </span>
        ) : item.needsReorder && Number(item.suggestedOrderQty) > 0 ? (
          <>
            <OSoDat item={item} cauHinh={cauHinh} soNgayQuanSat={soNgayQuanSat} giaTri={giaTriSoDat} onDoi={onDoiSoDat} chiXem={!coTheChon} />
            <KichBanMa item={item} cauHinh={cauHinh} />
          </>
        ) : (
          <span className="text-xs text-bo-muted">—</span>
        )}
      </td>
    </tr>
  );
}

function trangThaiChon(ds, chon) {
  const loat = ds.filter(chonHangLoat);
  const daChon = ds.filter((x) => chonDuoc(x) && chon.has(x.bienTheSanPhamId)).length;
  if (!loat.length && !daChon) return { coO: false };
  const tatCa = loat.length > 0 && loat.every((x) => chon.has(x.bienTheSanPhamId));
  return { coO: true, checked: tatCa ? true : daChon > 0 ? "indeterminate" : false, ids: loat.map((x) => x.bienTheSanPhamId), chonDuocIds: ds.filter(chonDuoc).map((x) => x.bienTheSanPhamId) };
}

/** Bấm ô chọn tổng: đang chọn hết thì bỏ hết; còn mã chọn hàng loạt được thì chọn thêm; không còn (chỉ còn mã đã có yêu cầu nhập người dùng tự tích) thì bỏ chọn. */
function huongChon(tt) {
  if (tt.checked === true || !tt.ids.length) return [tt.chonDuocIds, false];
  return [tt.ids, true];
}

/**
 * Bảng gợi ý: danh sách phẳng, mỗi dòng một mã (tên sản phẩm, màu | cỡ · SKU), cùng kiểu Báo cáo tồn kho, xếp theo mức
 * gấp của từng mã. Cột ô chọn chỉ có khi danh sách đang xem có mã chọn được. Bấm vào tình trạng, hạn đặt, tồn khả dụng
 * hoặc ô Số đặt để xem số đó tính ra sao.
 */
export default function BangGoiYNhap({
  items, cauHinh, homNay, soNgayQuanSat, coTheChon, chon, onChon, soDat, onDoiSoDat,
}) {
  const tong = trangThaiChon(items, chon);
  // Tab không có mã chọn được (Chưa cần, Nên xả bớt) thì bỏ cột ô chọn cho bảng sát lề
  const coCotChon = coTheChon && items.some(chonDuoc);

  const th = (chu, phai = false, them = "") => (
    <th className={cn("sticky top-0 z-10 border-b border-bo-border bg-bo-surface-subtle px-3 py-2.5 text-xs font-medium text-bo-muted", phai ? "text-right" : "text-left", them)}>
      {chu}
    </th>
  );
  const dongMa = (it) => (
    <DongMa
      key={it.bienTheSanPhamId}
      item={it}
      coCotChon={coCotChon}
      cauHinh={cauHinh}
      homNay={homNay}
      soNgayQuanSat={soNgayQuanSat}
      coTheChon={coTheChon}
      daChon={chon.has(it.bienTheSanPhamId)}
      onChon={onChon}
      giaTriSoDat={soDat[it.bienTheSanPhamId]}
      onDoiSoDat={(v) => onDoiSoDat(it.bienTheSanPhamId, v)}
    />
  );

  return (
    <table className="w-full min-w-[1100px] table-fixed border-separate border-spacing-0 text-left">
      <colgroup>
        {coCotChon ? <col className="w-11" /> : null}
        <col />
        <col className="w-[224px]" />
        <col className="w-[150px]" />
        <col className="w-[96px]" />
        <col className="w-[80px]" />
        <col className="w-[112px]" />
        <col className="w-[100px]" />
        <col className="w-[118px]" />
      </colgroup>
      <thead>
        <tr>
          {coCotChon ? (
            <th className="sticky top-0 z-10 border-b border-bo-border bg-bo-surface-subtle py-2.5 pl-4 pr-2 text-left">
              {tong.coO ? (
                <Checkbox
                  checked={tong.checked}
                  onCheckedChange={() => onChon(...huongChon(tong))}
                  aria-label={t("Chọn tất cả mã cần đặt")}
                  className={O_CHON}
                />
              ) : null}
            </th>
          ) : null}
          {th(t("Sản phẩm"), false, coCotChon ? "pl-0" : "pl-4")}
          {th(t("Tình trạng", { context: "ton_kho" }))}
          {th(t("Hạn đặt"))}
          {th(t("Tồn thực tế"), true)}
          {th(t("Đang về"), true)}
          {th(t("Tồn khả dụng"), true)}
          {th(
            <span className="inline-flex items-center justify-end gap-0.5 whitespace-nowrap">
              {t("Bán/ngày")}
              <NutGiaiThichCot
                nhan={t("Bán/ngày là gì")}
                noiDung={(onDong) => <GiaiThichBanNgay soNgayQuanSat={soNgayQuanSat} onDong={onDong} />}
              />
            </span>,
            true,
          )}
          {th(t("Số đặt"), true, "pr-4")}
        </tr>
      </thead>
      <tbody className="[&_td]:border-b [&_td]:border-bo-border">
        {items.map((it) => dongMa(it))}
      </tbody>
    </table>
  );
}

/** Nội dung hộp giải thích cột Bán/ngày. */
function GiaiThichBanNgay({ soNgayQuanSat, onDong }) {
  return (
    <KhungGiaiThich
      tieuDe={t("Bán/ngày")}
      moTa={t("Trung bình mỗi ngày bán được bao nhiêu cái, tính trên {{n}} ngày gần nhất.", { n: soNgayQuanSat })}
      ghiChu={t("Tính mọi kênh (tại quầy, sàn, bán online) ở mọi kho. Không tính đơn nháp và đơn đã hủy. Ngày không bán được cái nào vẫn tính vào số ngày. Đổi số ngày ở Cách tính.") + " " + t("Mã chạy kịch bản Mùa sale tính số đặt theo số bán đã cộng thêm % đợt sale; bấm ô Số đặt để xem.")}
      onDong={onDong}
    />
  );
}
