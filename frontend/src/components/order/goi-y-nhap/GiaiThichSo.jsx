import { useState } from "react";
import { CircleAlert, CircleCheck, Info, TriangleAlert, X } from "lucide-react";
import { Popover, PopoverContent, PopoverTrigger } from "@/components/ui/popover";
import { t } from "@/i18n";
import { cn } from "@/lib/utils";
import { congNgay, hanDat, laNgungNhap, leadTime, mocNeuDatHomNay, soNgayConBan, tachSoDat, tonBanDuoc } from "./goiYNhap";
import { TEN_KICH_BAN } from "@/constants/goiYNhapHang";
import { ngayNgan, ngayVN, so1, so2, soBan, soNgay, soVN } from "./dinhDang";

/**
 * Hộp giải thích một con số (kiểu hộp Doanh thu ở Tổng quan): tiêu đề, một câu số này là gì, phép tính bằng chính số
 * đang hiện (mỗi dòng [tên, giá trị, là dòng tổng?, dòng phụ]) và một câu ghi chú. Không hiện công thức ký hiệu: công
 * thức chỉ nằm ở mục Công thức tính của hộp Cách tính (góp ý hội đồng: ẩn công thức kỹ thuật).
 */
export function KhungGiaiThich({ tieuDe, moTa, dong, ghiChu, children, onDong }) {
  return (
    <>
      <div className="flex items-start justify-between gap-3">
        <h5 className="text-sm font-semibold text-bo-heading">{tieuDe}</h5>
        {onDong ? (
          <button
            type="button"
            onClick={onDong}
            aria-label={t("Đóng")}
            className="-mr-1 -mt-1 grid size-7 shrink-0 cursor-pointer place-items-center rounded-md text-bo-muted hover:bg-bo-surface-subtle hover:text-bo-heading focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-bo-primary/30"
          >
            <X className="size-4" aria-hidden="true" />
          </button>
        ) : null}
      </div>
      {moTa ? <p className="mt-1 text-sm leading-relaxed text-bo-muted">{moTa}</p> : null}
      {children}
      <DongSo dong={dong} />
      {ghiChu ? <p className="mt-3 text-sm leading-relaxed text-bo-muted">{ghiChu}</p> : null}
    </>
  );
}

/** Khối các dòng số [tên, giá trị, là dòng tổng?, dòng phụ] trên nền xám. */
function DongSo({ dong }) {
  if (!dong?.length) return null;
  return (
    <div className="mt-3 rounded-lg bg-bo-surface-subtle px-3 py-1.5 tabular-nums">
      {dong.map(([ten, giaTri, tong, phu]) => (
        <div
          key={ten}
          className={cn(
            "flex items-baseline justify-between gap-3 py-1.5",
            tong ? "mt-1 border-t border-bo-border pt-2.5 font-semibold text-bo-heading" : "text-bo-foreground",
          )}
        >
          <span className="text-sm">
            {ten}
            {phu ? <span className="block text-xs font-normal text-bo-muted">{phu}</span> : null}
          </span>
          <span className="whitespace-nowrap text-sm">{giaTri}</span>
        </div>
      ))}
    </div>
  );
}

/** Nút bọc quanh một ô số: bấm mở hộp giải thích ngay dưới ô. */
export function SoBamDuoc({ children, noiDung, nhan, className, rong = 340, align = "start" }) {
  const [mo, setMo] = useState(false);
  return (
    <Popover open={mo} onOpenChange={setMo}>
      <PopoverTrigger asChild>
        <button
          type="button"
          title={t("Xem cách tính")}
          className={cn(
            "-mx-1.5 cursor-pointer rounded-md px-1.5 py-1 text-left transition-colors hover:bg-slate-100 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-bo-primary/30 data-[state=open]:bg-slate-100",
            className,
          )}
        >
          {children}
        </button>
      </PopoverTrigger>
      <PopoverContent
        align={align}
        sideOffset={6}
        collisionPadding={16}
        role="dialog"
        aria-label={nhan}
        style={{ width: rong }}
        className="max-h-[min(560px,var(--radix-popover-content-available-height))] max-w-[calc(100vw-32px)] overflow-y-auto rounded-xl border border-bo-border bg-white p-4 text-bo-foreground shadow-xl"
      >
        {mo ? noiDung(() => setMo(false)) : null}
      </PopoverContent>
    </Popover>
  );
}

/** Nút i nhỏ (cạnh tiêu đề cột hoặc tiêu đề trang) mở hộp giải thích. */
export function NutGiaiThichCot({ nhan, noiDung, rong = 340, align = "end", lon = false }) {
  const [mo, setMo] = useState(false);
  return (
    <Popover open={mo} onOpenChange={setMo}>
      <PopoverTrigger asChild>
        <button
          type="button"
          aria-label={nhan}
          className={cn(
            "grid shrink-0 cursor-pointer place-items-center rounded-full text-slate-400 hover:bg-slate-200 hover:text-bo-heading focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-bo-primary/30 data-[state=open]:text-bo-heading",
            lon ? "size-7 text-bo-muted hover:bg-slate-100" : "-my-1 size-5",
          )}
        >
          <Info className={lon ? "size-[18px]" : "size-[13px]"} aria-hidden="true" />
        </button>
      </PopoverTrigger>
      <PopoverContent
        align={align}
        sideOffset={6}
        collisionPadding={16}
        role="dialog"
        aria-label={nhan}
        style={{ width: rong }}
        className="max-h-[min(600px,var(--radix-popover-content-available-height))] max-w-[calc(100vw-32px)] overflow-y-auto rounded-xl border border-bo-border bg-white p-4 text-left text-bo-foreground shadow-xl"
      >
        {mo ? noiDung(() => setMo(false)) : null}
      </PopoverContent>
    </Popover>
  );
}

/** Tồn khả dụng = tồn thực tế + đang về − giữ cho đơn. */
export function GiaiThichTonKhaDung({ item, onDong }) {
  return (
    <KhungGiaiThich
      tieuDe={t("Tồn khả dụng")}
      moTa={t("Hàng có thể dùng để bán, tính cả hàng nhà cung cấp đang giao về, đã trừ hàng giữ cho đơn chưa xuất. Gộp mọi kho đang hoạt động.")}
      dong={[
        [t("Tồn thực tế"), soVN(item.onHand)],
        [t("Đang về"), `+ ${soVN(item.incoming)}`, false, Number(item.incoming) > 0 ? t("đơn mua đã chốt, chưa giao") : ""],
        [t("Giữ cho đơn chưa xuất"), `− ${soVN(item.outgoing)}`],
        [t("Tồn khả dụng"), t("{{n}} cái", { n: soVN(item.ftu) }), true],
      ]}
      ghiChu={
        laNgungNhap(item)
          ? t("Mã đang ở kịch bản Ngừng nhập nên không đặt thêm.")
          : Number(item.avgDailyDemand) > 0
            ? t("Điểm đặt hàng lại của mã này là {{n}} cái: tồn khả dụng xuống tới mức này thì cần đặt.", { n: soVN(item.reorderPoint) })
            : t("Mã chưa có sức bán nên không tính điểm đặt hàng lại.")
      }
      onDong={onDong}
    />
  );
}

/**
 * Các mốc "Nếu đặt hôm nay" của mã cần đặt, xếp dọc theo thời gian (hôm nay → kho hết → hàng về) để so hai ngày;
 * đoạn không có hàng bán tô đỏ, cuối là một câu kết luận.
 */
function MocNeuDatHomNay({ item, moc, homNay }) {
  const sauNgay = (n) => (n === 0 ? t("hôm nay") : t("sau ~{{count}} ngày", { count: n }));
  const ngayCua = (n) => ngayVN(congNgay(homNay, n));
  const ds = [];
  if (moc.daHet) {
    ds.push({ n: 0, cham: "bg-red-500", tieu: t("Hôm nay: kho đã hết hàng"), phu: ngayVN(homNay) });
  } else {
    ds.push({ n: 0, cham: "bg-slate-400", tieu: t("Hôm nay"), phu: t("{{ngay}} · còn {{n}} cái bán được", { ngay: ngayVN(homNay), n: soVN(tonBanDuoc(item)) }) });
    ds.push({ n: moc.het, cham: moc.soNgayThieu ? "bg-red-500" : "bg-amber-500", tieu: t("Dự kiến kho hết hàng"), phu: `${ngayCua(moc.het)} · ${sauNgay(moc.het)}` });
  }
  ds.push({ n: moc.ve, cham: "bg-blue-600", tieu: t("Dự kiến hàng về"), phu: `${ngayCua(moc.ve)} · ${sauNgay(moc.ve)}`, ve: true });
  ds.sort((a, b) => a.n - b.n || (a.ve ? 1 : -1));
  const thieu = moc.soNgayThieu > 0;
  let ketLuan;
  // Kho đã hết thì chắc chắn không có hàng bán tới khi hàng về, chỉ số ngày là ước tính
  if (moc.daHet) ketLuan = t("Không có hàng bán khoảng {{n}} ngày, tới khi hàng về", { n: moc.soNgayThieu });
  else if (thieu) ketLuan = t("Có thể thiếu hàng khoảng {{n}} ngày", { n: moc.soNgayThieu });
  else if (moc.duTruoc > 0) ketLuan = t("Dự kiến về kịp, trước khi hết ~{{n}} ngày", { n: moc.duTruoc });
  else ketLuan = t("Dự kiến về vừa kịp lúc kho hết");
  const dangVe = Math.max(0, Number(item.incoming) || 0);
  let ghiChuDangVe = "";
  if (thieu && dangVe > 0) {
    ghiChuDangVe = moc.daHet
      ? t("Chưa tính {{n}} cái đang về vì chưa biết ngày giao. Hàng đó về sớm thì thiếu ít hơn.", { n: soVN(dangVe) })
      : t("Chưa tính {{n}} cái đang về vì chưa biết ngày giao. Hàng đó về trước {{ngay}} thì thiếu ít hơn.", {
          n: soVN(dangVe),
          ngay: ngayNgan(congNgay(homNay, moc.het)),
        });
  }
  return (
    <div className="mt-3 rounded-lg border border-bo-border px-3 py-2.5">
      <div className="mb-1.5 text-xs font-medium text-bo-muted">{t("Nếu đặt hôm nay")}</div>
      {ds.map((m, i) => {
        const sau = ds[i + 1];
        // Đoạn từ lúc kho hết tới lúc hàng về: không có hàng để bán
        const doanTrong = thieu && sau && sau.ve && !m.ve;
        return (
          <div key={m.tieu} className="flex gap-3">
            <div className="flex w-3 flex-col items-center">
              <span className={cn("mt-1.5 size-2.5 shrink-0 rounded-full", m.cham)} aria-hidden="true" />
              {sau ? <span className={cn("my-0.5 w-0.5 flex-1 rounded", doanTrong ? "bg-red-300" : "bg-slate-200")} aria-hidden="true" /> : null}
            </div>
            <div className={cn("min-w-0", sau && "pb-2.5")}>
              <div className="text-sm text-bo-heading">{m.tieu}</div>
              <div className="text-xs tabular-nums text-bo-muted">{m.phu}</div>
              {doanTrong ? (
                <div className="mt-1 inline-flex items-center gap-1 rounded bg-red-50 px-1.5 py-0.5 text-[11px] font-medium text-red-700">
                  <CircleAlert className="size-3" aria-hidden="true" />
                  {moc.daHet
                    ? t("Không có hàng để bán tới khoảng {{ngay}}", { ngay: ngayNgan(congNgay(homNay, moc.ve)) })
                    : t("Có thể không có hàng để bán tới {{ngay}}", { ngay: ngayNgan(congNgay(homNay, moc.ve)) })}
                </div>
              ) : null}
            </div>
          </div>
        );
      })}
      <div className={cn("mt-2 flex items-start gap-1.5 border-t border-bo-border pt-2 text-sm font-medium", thieu ? "text-red-700" : "text-[#15803d]")}>
        {thieu ? <TriangleAlert className="mt-0.5 size-4 shrink-0" aria-hidden="true" /> : <CircleCheck className="mt-0.5 size-4 shrink-0" aria-hidden="true" />}
        <span>{ketLuan}</span>
      </div>
      {ghiChuDangVe ? <p className="mt-1 text-xs leading-relaxed text-bo-muted">{ghiChuDangVe}</p> : null}
    </div>
  );
}

/**
 * Mã chưa cần đặt: một khung xám hai dòng (tồn khả dụng, điểm đặt hàng lại — mỗi dòng ghi số ra từ đâu) và một câu kết
 * luận. Thay cho các mốc "Nếu đặt hôm nay" vì các mốc đó bỏ qua hàng đang về nên dễ hiểu sai.
 */
function ChuaCanDat({ item, cauHinh, khongBan }) {
  if (khongBan) {
    // Không có sức bán thì điểm đặt hàng lại và số đặt đều về 0: nói đúng lý do, không so với điểm đặt
    return <KetLuanChuaCan>{t("Chưa cần đặt: chưa có sức bán nên không tính số đặt")}</KetLuanChuaCan>;
  }
  const ftu = Number(item.ftu) || 0;
  const rop = Math.max(0, Number(item.reorderPoint) || 0);
  const tonThucTe = Math.max(0, Number(item.onHand) || 0);
  const dangVe = Math.max(0, Number(item.incoming) || 0);
  const giu = Math.max(0, Number(item.outgoing) || 0);
  const so = { a: soVN(tonThucTe), b: soVN(dangVe), c: soVN(giu) };
  let gom;
  if (dangVe > 0 && giu > 0) gom = t("{{a}} tại kho + {{b}} đang về − {{c}} giữ cho đơn", so);
  else if (dangVe > 0) gom = t("{{a}} tại kho + {{b}} đang về", so);
  else if (giu > 0) gom = t("{{a}} tại kho − {{c}} giữ cho đơn", so);
  else gom = t("{{a}} tại kho", so);
  // Điểm đặt hàng lại = bán mỗi ngày × thời gian giao + tồn an toàn, làm tròn lên (mùa sale: số bán đã cộng g%, lần giao lâu nhất)
  const s = tachSoDat(item, cauHinh);
  const ss = soVN(Math.max(0, Number(item.safetyStock) || 0));
  const cachRop = s.muaSale
    ? t("{{d}}/ngày (mùa sale {{pt}}) × {{l}} ngày giao lâu nhất + {{ss}} an toàn", {
        d: so2(s.dBan),
        pt: s.tangPhanTram >= 0 ? `+${so1(s.tangPhanTram)}%` : `−${so1(-s.tangPhanTram)}%`,
        l: so2(s.l),
        ss,
      })
    : t("{{d}}/ngày × {{l}} ngày giao + {{ss}} an toàn", { d: so2(s.dBan), l: so2(s.l), ss });
  const ketLuan = ftu > rop
    ? t("Chưa cần đặt: tồn khả dụng còn trên điểm đặt hàng lại")
    : t("Chưa cần đặt: hàng đang có và đang về đã đủ nên số đặt tính ra bằng 0");
  return (
    <>
      <div className="mt-3 rounded-lg bg-bo-surface-subtle px-3 py-1.5 tabular-nums">
        <div className="pt-1 text-[11px] font-semibold text-bo-muted">{t("Có cần đặt không")}</div>
        <div className="flex items-baseline justify-between gap-3 py-1.5 text-sm">
          <span className="text-bo-foreground">
            {t("Tồn khả dụng")}
            <span className="block text-xs text-bo-muted">{gom}</span>
          </span>
          <span className="whitespace-nowrap font-semibold text-bo-heading">{t("{{n}} cái", { n: soVN(ftu) })}</span>
        </div>
        <div className="flex items-baseline justify-between gap-3 py-1.5 text-sm">
          <span className="text-bo-foreground">
            {t("Điểm đặt hàng lại")}
            <span className="block text-xs text-bo-muted">{t("{{cach}}, làm tròn lên", { cach: cachRop })}</span>
          </span>
          <span className="whitespace-nowrap text-bo-heading">{t("{{n}} cái", { n: soVN(rop) })}</span>
        </div>
      </div>
      <KetLuanChuaCan>{ketLuan}</KetLuanChuaCan>
    </>
  );
}

function KetLuanChuaCan({ children }) {
  return (
    <div className="mt-2.5 flex items-start gap-1.5 text-sm font-semibold text-[#15803d]">
      <CircleCheck className="mt-0.5 size-4 shrink-0" aria-hidden="true" />
      <span>{children}</span>
    </div>
  );
}

/** Còn bán được: câu trả lời trước (đủ bán bao lâu / kho đã hết), nguồn số, rồi các mốc nếu đặt hôm nay. */
export function GiaiThichConBan({ item, cauHinh, soNgayQuanSat, homNay, onDong }) {
  const d = soNgayConBan(item);
  const ton = tonBanDuoc(item);
  const het = ton <= 0;
  const tonThucTe = Math.max(0, Number(item.onHand) || 0);
  const giu = Math.max(0, Number(item.outgoing) || 0);
  const dangVe = Math.max(0, Number(item.incoming) || 0);
  const tonLau = laNgungNhap(item) || item.urgencyLevel === "EXCESS_OR_PHASE_OUT";
  const moc = !tonLau && item.needsReorder ? mocNeuDatHomNay(item, cauHinh, homNay) : null;
  const chuaCan = !moc && !tonLau && !item.needsReorder;

  let traLoi;
  let cachTinh;
  if (het) {
    traLoi = t("Kho đã hết");
    cachTinh = tonThucTe > 0 ? t("{{n}} cái trong kho đã giữ hết cho đơn chưa xuất", { n: soVN(tonThucTe) }) : "";
  } else if (d === null) {
    traLoi = t("Chưa ước được");
    cachTinh = t("{{n}} ngày qua không bán được cái nào nên chưa tính được đủ bán bao lâu.", { n: soNgayQuanSat });
  } else {
    traLoi = t("Đủ bán ~{{n}} ngày", { n: soNgay(d) });
    // Mã chưa cần đặt không có khung nguồn số: ghi thẳng phép chia bằng số
    cachTinh = chuaCan
      ? t("{{ton}} cái bán được tại kho ÷ {{d}} cái/ngày", { ton: soVN(ton), d: so2(item.avgDailyDemand) })
      : t("= tồn bán được tại kho ÷ bán mỗi ngày");
  }

  const dong = [];
  if (!het) {
    dong.push([
      t("Tồn bán được tại kho"),
      t("{{n}} cái", { n: soVN(ton) }),
      false,
      giu > 0 ? t("tồn thực tế {{a}} − giữ cho đơn {{b}}", { a: soVN(tonThucTe), b: soVN(giu) }) : "",
    ]);
    if (d !== null) {
      dong.push([t("Bán mỗi ngày"), t("{{n}} cái/ngày", { n: so2(item.avgDailyDemand) }), false, t("trung bình {{n}} ngày qua", { n: soNgayQuanSat })]);
    }
  }
  if (dangVe > 0) dong.push([t("Đang về"), t("{{n}} cái", { n: soVN(dangVe) }), false, t("chưa tính vì chưa có trong kho")]);

  let ghiChuTonLau = "";
  if (laNgungNhap(item)) {
    ghiChuTonLau = Number(item.excessStock) > 0
      ? t("Đang ngừng nhập. Bán hết trong số ngày đã đặt vẫn dư ~{{n}} cái, nên xả bớt.", { n: soVN(item.excessStock) })
      : t("Đang ngừng nhập. Hàng còn lại bán hết trong số ngày đã đặt.");
  } else if (tonLau && (d === null || (item.deadStock && d <= 60))) {
    // Máy chủ xếp tồn lâu khi 30 ngày không bán (deadStock), nên ghi số ngày lớn hơn trong hai mốc như ô ở bảng
    ghiChuTonLau = t("{{n}} ngày qua không bán được cái nào, chưa nên nhập thêm.", {
      n: d === null ? Math.max(Number(soNgayQuanSat) || 0, 30) : 30,
    });
  } else if (tonLau) {
    ghiChuTonLau = t("Tồn đủ bán quá lâu so với sức bán, chưa nên nhập thêm.");
  }

  const soLan = Number(item.leadTimeSampleCount) || 0;
  let nguon = "";
  if (moc && het) {
    nguon = soLan > 0
      ? t("Ước tính theo thời gian giao trung bình {{count}} lần nhập gần nhất. Ngày thực tế còn tùy nhà cung cấp.", { count: soLan })
      : t("Ước tính theo thời gian giao mặc định vì mã chưa nhập lần nào. Ngày thực tế còn tùy nhà cung cấp.");
  } else if (moc) {
    nguon = soLan > 0
      ? t("Ước tính theo sức bán {{n}} ngày qua và thời gian giao trung bình {{count}} lần nhập gần nhất. Ngày thực tế còn tùy nhà cung cấp và sức bán.", { n: soNgayQuanSat, count: soLan })
      : t("Ước tính theo sức bán {{n}} ngày qua và thời gian giao mặc định vì mã chưa nhập lần nào. Ngày thực tế còn tùy nhà cung cấp và sức bán.", { n: soNgayQuanSat });
  } else if (!het && d !== null) {
    nguon = t("Ước tính theo sức bán {{n}} ngày qua.", { n: soNgayQuanSat });
  }

  return (
    <KhungGiaiThich tieuDe={t("Còn bán được")} onDong={onDong}>
      <div className={cn("mt-1 text-[22px] font-semibold leading-tight tabular-nums", het ? "text-red-700" : "text-bo-heading")}>{traLoi}</div>
      {cachTinh ? <p className="mt-0.5 text-sm text-bo-muted">{cachTinh}</p> : null}
      {het && d === null ? (
        <p className="mt-0.5 text-sm text-bo-muted">{t("{{n}} ngày qua không bán được cái nào.", { n: soNgayQuanSat })}</p>
      ) : null}
      {chuaCan ? null : <DongSo dong={dong} />}
      {moc ? <MocNeuDatHomNay item={item} moc={moc} homNay={homNay} /> : null}
      {chuaCan ? <ChuaCanDat item={item} cauHinh={cauHinh} khongBan={d === null} /> : null}
      {ghiChuTonLau ? <p className="mt-3 rounded-lg bg-bo-surface-subtle px-3 py-2 text-sm leading-relaxed text-bo-foreground">{ghiChuTonLau}</p> : null}
      {nguon ? <p className="mt-3 text-xs leading-relaxed text-bo-muted">{nguon}</p> : null}
    </KhungGiaiThich>
  );
}

function nguonLeadTime(item, cauHinh) {
  const soLan = Number(item.leadTimeSampleCount) || 0;
  if (soLan <= 0) {
    return t("chưa nhập lần nào, tạm lấy mặc định {{a}}–{{b}} ngày", {
      a: so1(cauHinh?.defaultLeadTimeAvg ?? 5),
      b: so1(cauHinh?.defaultLeadTimeMax ?? 7),
    });
  }
  return t("trung bình {{count}} lần nhập gần nhất", { count: soLan });
}

/** Hạn đặt = hôm nay + ⌊còn bán được − thời gian giao hàng⌋. */
export function GiaiThichHanDat({ item, cauHinh, homNay, onDong }) {
  const han = hanDat(item, homNay, cauHinh);
  const d = soNgayConBan(item);
  if (!han || d === null) return null;
  const l = so1(leadTime(item, cauHinh).lAvg);
  // Kho đã hết: ngày tính ra (hôm nay − thời gian giao hàng) không phải ngày kho hết thật, nên không hiện ngày
  const hetKho = tonBanDuoc(item) <= 0;
  let ghiChu = "";
  if (hetKho) ghiChu = t("Kho đã hết, nên đặt ngay; dự kiến hàng về sau ~{{n}} ngày.", { n: l });
  else if (han.conNgay < 0) ghiChu = t("Hạn đã qua từ {{ngay}}.", { ngay: ngayVN(han.iso) });
  else if (han.conNgay === 0) ghiChu = t("Hạn là hôm nay.");
  return (
    <KhungGiaiThich
      tieuDe={t("Hạn đặt")}
      moTa={t("Ngày muộn nhất nên đặt để hàng mới về kịp trước khi kho hết.")}
      dong={[
        [t("Còn bán được"), hetKho ? t("Đã hết") : t("~{{n}} ngày", { n: so1(d) })],
        [t("Thời gian giao hàng"), t("~{{n}} ngày", { n: l }), false, nguonLeadTime(item, cauHinh)],
        [
          t("Hạn đặt"),
          han.conNgay <= 0 ? t("Đặt ngay") : ngayVN(han.iso),
          true,
          hetKho ? undefined : t("hôm nay + {{a}} − {{b}} ngày, làm tròn xuống", { a: so1(d), b: l }),
        ],
      ]}
      ghiChu={ghiChu}
      onDong={onDong}
    />
  );
}

/** Vì sao nên đặt Q cái: đủ bán lúc chờ hàng và tới lần đặt sau, cộng tồn an toàn, trừ tồn khả dụng. */
export function GiaiThichSoDat({ item, cauHinh, soNgayQuanSat, soDangNhap, onDong }) {
  const s = tachSoDat(item, cauHinh);
  const { lAvg, lMax } = leadTime(item, cauHinh);
  const daSua = soDangNhap != null && soDangNhap !== s.nenDat;
  const soLan = Number(item.leadTimeSampleCount) || 0;
  return (
    <KhungGiaiThich
      tieuDe={t("Vì sao nên đặt {{n}} cái", { n: soVN(s.nenDat) })}
      moTa={t("Đặt đủ bán trong lúc chờ hàng về và tới lần đặt sau, cộng tồn an toàn, trừ tồn khả dụng. Kịch bản {{kb}}.", {
        kb: t(TEN_KICH_BAN[item.appliedPreset] ?? "Bình thường"),
      })}
      dong={[
        [
          t("Bán mỗi ngày"),
          `~${soBan(s.dBan)}`,
          false,
          s.muaSale
            ? s.tangPhanTram >= 0
              ? t("đã cộng {{n}}% mùa sale", { n: so1(s.tangPhanTram) })
              : t("đã trừ {{n}}% mùa sale", { n: so1(-s.tangPhanTram) })
            : t("trung bình {{n}} ngày qua", { n: soNgayQuanSat ?? 14 }),
        ],
        [
          t("Cần đủ bán {{n}} ngày", { n: so1(s.soNgay) }),
          soVN(s.canBan),
          false,
          t("{{l}} ngày giao hàng + {{t}} ngày tới lần đặt sau", { l: so1(s.l), t: s.t }),
        ],
        [t("Tồn an toàn"), `+ ${soVN(s.tonAnToan)}`, false, t("phòng bán vượt hoặc hàng về trễ")],
        s.tonKhaDung < 0
          ? [t("Tồn khả dụng"), `+ ${soVN(-s.tonKhaDung)}`, false, t("âm vì hàng giữ cho đơn nhiều hơn hàng có, phải đặt bù")]
          : [t("Tồn khả dụng"), `− ${soVN(s.tonKhaDung)}`],
        [t("Nên đặt"), t("{{n}} cái", { n: soVN(s.nenDat) }), true, t("làm tròn lên")],
      ]}
      ghiChu={[
        soLan > 0
          ? t("Thời gian giao trung bình {{a}} ngày, lâu nhất {{b}} ngày, lấy từ {{count}} lần nhập gần nhất.", { a: so1(lAvg), b: so1(lMax), count: soLan })
          : t("Thời gian giao trung bình {{a}} ngày, lâu nhất {{b}} ngày (mã chưa nhập lần nào, tạm tính).", { a: so1(lAvg), b: so1(lMax) }),
        daSua ? t("Bạn đã sửa thành {{n}} cái.", { n: soVN(soDangNhap) }) : "",
      ].filter(Boolean).join(" ")}
      onDong={onDong}
    />
  );
}
