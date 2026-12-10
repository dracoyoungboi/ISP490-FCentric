import { useId } from "react";
import { AlertTriangle, ChevronDown, Warehouse } from "lucide-react";
import { cn } from "@/lib/utils";
import CotThuocTinh, { BangThuocTinh, NhomThuocTinh } from "@/components/chung-tu/CotThuocTinh";
import { soVN } from "@/components/chung-tu/bangChungTu";
import { GOI_Y_O, NHAN_O, O_NHAP, O_NHAP_NHIEU_DONG } from "@/components/chung-tu/kieuHopThoai";
import { GHI_CHU_TOI_DA, MOC_NGAY_GIAO, isoNgay, moTaNgayGiao, sauNgay } from "./tinhTaoYeuCau";
import { t } from "@/i18n";

const O_CHON_KHO = cn(O_NHAP, "cursor-pointer appearance-none pr-9 font-medium");
// Ô Kho nhận khi chưa có kho để hiện, theo lý do (không ghi "Chưa có Kho tổng" khi chỉ là đang tải / không có quyền)
const CHU_KHO_TRONG = {
  dangTai: t("Đang tải Kho tổng…"),
  khongQuyen: t("Tài khoản không có quyền tạo yêu cầu nhập"),
  loi: t("Chưa tải được Kho tổng"),
};

/**
 * Cột phải của màn Tạo yêu cầu nhập hàng (dính lại khi cuộn từ 1280px): Kho nhận (Kho tổng; nhiều Kho tổng thì chọn được),
 * hạn giao (bắt buộc, phải sau hạn báo giá; nút chọn nhanh chỉ ghi số ngày, dòng thời gian giao trung bình / lâu nhất,
 * dòng "Thứ…, dd/MM/yyyy · còn n ngày"), ghi chú
 * (tối đa GHI_CHU_TOI_DA ký tự) và Tóm tắt cho người duyệt (số sản phẩm, biến thể, tổng, theo số đề xuất, cần chú ý,
 * số lượng theo nhóm hàng).
 * `khoChon`: Kho tổng vừa chọn (danh mục có thể còn đang tải theo kho mới); `dangTaiKho`: đang tải hàng của kho đó.
 * `trangThaiKho`: vì sao chưa có kho để hiện — "dangTai" (lần tải đầu), "khongQuyen" (403), "loi" (lỗi khác); bỏ trống
 * mà vẫn không có kho thì máy chủ thật sự không có Kho tổng ("Chưa có Kho tổng").
 * `hanBaoGia`: `{ minIso, hanBaoGiaIso }` — hạn giao sớm nhất và hạn báo giá nếu gửi hôm nay (máy chủ tính theo cấu hình);
 * lịch không cho chọn trước `minIso`, nút chọn nhanh rơi trước đó bị làm mờ.
 */
export default function CotThongTinYeuCau({
  kho: khoTai,
  khoChon,
  dangTaiKho = false,
  trangThaiKho,
  dsKhoTong = [],
  onDoiKho,
  khoDeXuatTen,
  ngayGiao,
  onDoiNgay,
  mocLeadTime = null,
  dieuChinhNgay = null,
  buDaApDung = null,
  onApDungBuNgayGiao,
  onBoBuNgayGiao,
  ghiChu,
  onDoiGhiChu,
  khoa = false,
  tomTat,
  homNay = new Date(),
  hanBaoGia = null,
}) {
  const id = useId();
  // Vừa đổi kho: hiện ngay kho đã chọn (tên, quản lý lấy từ danh sách Kho tổng) dù danh mục chưa tải xong
  const kho = dsKhoTong.find((k) => String(k.id) === String(khoChon ?? khoTai?.id)) ?? khoTai;
  const moTa = moTaNgayGiao(ngayGiao, homNay, hanBaoGia ?? {});
  const minNgay = hanBaoGia?.minIso || isoNgay(homNay);
  const khongQuyen = !kho && trangThaiKho === "khongQuyen";
  const chuKhoTrong = (!kho && CHU_KHO_TRONG[trangThaiKho]) || t("Chưa có Kho tổng");
  const lonNhat = Math.max(1, ...(tomTat?.theoNhom ?? []).map((x) => x.soLuong));
  const dsMocNgay = mocLeadTime?.nutChonNhanh?.length
    ? mocLeadTime.nutChonNhanh
    : MOC_NGAY_GIAO.map((n) => ({ loai: "coDinh", soNgay: n, iso: sauNgay(n, homNay) }));
  const daApDungDuBu = Boolean(
    dieuChinhNgay?.tongThem > 0
    && dieuChinhNgay.chiTiet?.every(
      (m) => m.soLuongThem <= 0 || Number(buDaApDung?.theoId?.[String(m.id)] || 0) === m.soLuongThem,
    ),
  );

  return (
    <CotThuocTinh
      nhan={t("Thông tin yêu cầu nhập hàng")}
      // Khung chứng từ của màn này không cắt tràn (để đầu khối dính khi cuộn): tự bo góc dưới cho nền xám của cột.
      // Điện thoại: cột lên trước bảng hàng (kho nhập, ngày giao là bước đầu), khi đó không bo góc dưới
      className="rounded-b-lg xl:rounded-bl-none xl:[&>div]:sticky xl:[&>div]:top-[92px] max-md:order-first max-md:rounded-b-none max-md:border-t-0 max-md:border-b"
    >
      <div className="contents xl:block">
        <NhomThuocTinh nhan={t("Kho nhận")}>
          {dsKhoTong.length > 1 && !khoa ? (
            <label className="relative block">
              <span className="sr-only">{t("Chọn Kho tổng nhận hàng")}</span>
              <select value={kho?.id ?? ""} aria-busy={dangTaiKho || undefined} onChange={(e) => onDoiKho?.(e.target.value)} className={O_CHON_KHO}>
                {dsKhoTong.map((k) => <option key={k.id} value={k.id}>{k.tenKho}{k.maKho ? ` (${k.maKho})` : ""}</option>)}
              </select>
              <ChevronDown className="pointer-events-none absolute right-3 top-2.5 size-4 text-bo-muted" aria-hidden="true" />
            </label>
          ) : (
            <div className="flex items-center gap-2.5 rounded-md border border-bo-border bg-bo-surface px-2.5 py-2">
              <span className="inline-flex size-7 shrink-0 items-center justify-center rounded-md bg-bo-primary-soft text-bo-primary">
                <Warehouse className="size-4" aria-hidden="true" />
              </span>
              <span className="min-w-0">
                <span className={cn("block text-sm font-semibold leading-5 text-bo-foreground", !khongQuyen && "truncate")}>
                  {kho?.tenKho || chuKhoTrong}
                  {kho?.maKho ? <span className="ml-1.5 font-mono text-xs font-normal text-bo-muted">{kho.maKho}</span> : null}
                </span>
                {khongQuyen ? null : <span className="block text-xs leading-4 text-bo-muted">{t("Nhận hàng từ nhà cung cấp")}</span>}
              </span>
            </div>
          )}
          <p className="mt-2 text-xs leading-[18px] text-bo-muted" aria-live="polite">
            {dangTaiKho ? (
              <>{t("Đang tải hàng của {{tenKho}}…", { tenKho: kho?.tenKho || t("Kho tổng") })}</>
            ) : khoDeXuatTen ? (
              <>
                {t("Hàng bổ sung cho")} <b className="font-semibold text-bo-foreground">{khoDeXuatTen}</b>{" "}
                {t("(kho bán hàng). Hàng nhập về {{tenKho}}, sau đó chuyển sang {{khoDeXuat}} bằng phiếu chuyển kho.", { tenKho: kho?.tenKho || t("Kho tổng"), khoDeXuat: khoDeXuatTen })}
              </>
            ) : (
              <>
                {t("Chỉ Kho tổng nhận hàng từ nhà cung cấp.")}
                {/* Mọi quản lý kho làm việc tại Kho tổng đều duyệt được, không riêng người quản lý ghi trên kho */}
                {t(" Quản lý Kho tổng duyệt yêu cầu này.")}
              </>
            )}
          </p>
        </NhomThuocTinh>

        <NhomThuocTinh>
          <div className="grid gap-1.5">
            <label htmlFor={`${id}-ngay`} className={NHAN_O}>
              {t("Hạn giao")} <span className="text-bo-danger" aria-hidden="true">*</span>
            </label>
            <input
              id={`${id}-ngay`}
              type="date"
              required
              value={ngayGiao}
              min={minNgay}
              disabled={khoa}
              onChange={(e) => onDoiNgay?.(e.target.value)}
              aria-describedby={`${id}-ngay-goi-y`}
              aria-invalid={moTa.loi ? true : undefined}
              className={cn(O_NHAP, moTa.loi && "border-bo-danger")}
            />
            <div className="flex flex-wrap gap-1.5" role="group" aria-label={t("Chọn nhanh hạn giao")}>
              {dsMocNgay.map((m) => {
                const dangChon = ngayGiao === m.iso;
                // Rơi trước hạn giao sớm nhất (hạn báo giá chưa qua): làm mờ, không chọn được
                const truocHan = m.iso < minNgay;
                return (
                  <button
                    key={`${m.loai}-${m.soNgay}`}
                    type="button"
                    disabled={khoa || truocHan}
                    title={truocHan ? t("Trước hạn báo giá") : undefined}
                    aria-pressed={dangChon}
                    onClick={() => onDoiNgay?.(m.iso)}
                    className={cn(
                      "h-7 rounded-md border px-2.5 text-xs font-medium transition-colors disabled:cursor-not-allowed disabled:opacity-50",
                      dangChon
                        ? "border-bo-primary bg-bo-primary-soft text-bo-primary-strong"
                        : "border-bo-border bg-bo-surface text-slate-600 hover:border-slate-300 hover:text-bo-foreground",
                    )}
                  >
                    {t("{{count}} ngày", { count: m.soNgay })}
                  </button>
                );
              })}
            </div>
            {tomTat?.soDong > 0 && mocLeadTime ? (
              <p className="m-0 text-xs leading-4 text-bo-muted">
                {mocLeadTime.coLichSu
                  ? t("Thời gian giao trung bình {{tb}} ngày, lâu nhất {{lau}} ngày, theo các lần nhập gần nhất.", { tb: mocLeadTime.leadTimeAvgMax, lau: mocLeadTime.leadTimeMax })
                  : t("Thời gian giao trung bình {{tb}} ngày, lâu nhất {{lau}} ngày (mã chưa nhập lần nào, tạm tính).", { tb: mocLeadTime.leadTimeAvgMax, lau: mocLeadTime.leadTimeMax })}
              </p>
            ) : null}
            <p id={`${id}-ngay-goi-y`} className={GOI_Y_O}>
              <span className={moTa.loi ? "font-medium text-bo-danger" : ngayGiao ? "font-medium text-bo-foreground" : ""}>{moTa.trai}</span>
              <span>{moTa.phai}</span>
            </p>
            {!moTa.loi && ngayGiao && tomTat?.soDong && dieuChinhNgay ? (
              <div className="grid gap-1.5 pt-0.5">
                {dieuChinhNgay.tongThem > 0 ? (
                  daApDungDuBu ? (
                    <div className="flex flex-wrap items-center justify-between gap-2 rounded-md border border-emerald-200 bg-emerald-50/80 px-2.5 py-2 text-xs text-emerald-900">
                      <span>
                        {t("Đã cộng +{{tong}} sản phẩm cho hạn giao đã chọn", { tong: soVN(dieuChinhNgay.tongThem) })}
                      </span>
                      {!khoa && onBoBuNgayGiao ? (
                        <button
                          type="button"
                          onClick={onBoBuNgayGiao}
                          className="font-medium text-emerald-800 underline underline-offset-2 hover:text-emerald-950"
                        >
                          {t("Bỏ phần bù")}
                        </button>
                      ) : null}
                    </div>
                  ) : (
                    <div className="grid gap-1.5 rounded-md border border-blue-200 bg-blue-50/80 px-2.5 py-2 text-xs leading-[18px] text-blue-950">
                      <p>
                        {t("Hạn giao muộn hơn thời gian giao trung bình của {{soMa}} mã, nên đặt thêm {{tong}} sản phẩm để đủ bán lúc chờ.", {
                          count: dieuChinhNgay.soMaCanBu,
                          tong: soVN(dieuChinhNgay.tongThem),
                          soMa: soVN(dieuChinhNgay.soMaCanBu),
                        })}
                      </p>
                      {!khoa && onApDungBuNgayGiao ? (
                        <div>
                          <button
                            type="button"
                            onClick={onApDungBuNgayGiao}
                            className="inline-flex h-7 items-center rounded-md border border-blue-300 bg-white px-2.5 text-xs font-medium text-blue-900 transition-colors hover:bg-blue-100/70"
                          >
                            {t("Đặt thêm {{tong}} sản phẩm", { count: dieuChinhNgay.tongThem, tong: soVN(dieuChinhNgay.tongThem) })}
                          </button>
                        </div>
                      ) : null}
                    </div>
                  )
                ) : null}
                {dieuChinhNgay.soMaGiaoSom > 0 ? (
                  <div className="flex items-start gap-1.5 rounded-md border border-amber-200 bg-amber-50 px-2.5 py-2 text-xs leading-[18px] text-amber-950">
                    <AlertTriangle className="mt-0.5 size-3.5 shrink-0 text-amber-700" aria-hidden="true" />
                    <span>
                      {t("Hạn giao sớm hơn thời gian giao trung bình của {{soMa}} mã, cần nhà cung cấp xác nhận.", {
                        count: dieuChinhNgay.soMaGiaoSom,
                        soMa: soVN(dieuChinhNgay.soMaGiaoSom),
                      })}
                    </span>
                  </div>
                ) : null}
                {dieuChinhNgay.soMaNguyCoDutHang > 0 ? (
                  <div className="flex items-start gap-1.5 rounded-md border border-red-200 bg-red-50 px-2.5 py-2 text-xs leading-[18px] text-red-900">
                    <AlertTriangle className="mt-0.5 size-3.5 shrink-0 text-red-600" aria-hidden="true" />
                    <span>
                      {t("{{soMa}} mã có thể hết hàng trước hạn giao, thiếu lâu nhất {{ngay}} ngày.", {
                        count: dieuChinhNgay.soMaNguyCoDutHang,
                        soMa: soVN(dieuChinhNgay.soMaNguyCoDutHang),
                        ngay: soVN(dieuChinhNgay.soNgayThieuLonNhat),
                      })}
                    </span>
                  </div>
                ) : null}
              </div>
            ) : null}
          </div>
        </NhomThuocTinh>

        <NhomThuocTinh>
          <div className="grid gap-1.5">
            <label htmlFor={`${id}-ghi-chu`} className={NHAN_O}>{t("Ghi chú")}</label>
            <textarea
              id={`${id}-ghi-chu`}
              aria-describedby={`${id}-ghi-chu-goi-y`}
              value={ghiChu}
              maxLength={GHI_CHU_TOI_DA}
              disabled={khoa}
              onChange={(e) => onDoiGhiChu?.(e.target.value.slice(0, GHI_CHU_TOI_DA))}
              placeholder={t("Lý do cần nhập, vd. bổ sung size M, L trước đợt khuyến mãi")}
              className={O_NHAP_NHIEU_DONG}
            />
            <p id={`${id}-ghi-chu-goi-y`} className={GOI_Y_O}>
              <span>{t("Không bắt buộc")}</span>
              <span>{t("{{daGo}}/{{toiDa}} ký tự", { daGo: ghiChu.length, toiDa: GHI_CHU_TOI_DA })}</span>
            </p>
          </div>
        </NhomThuocTinh>

        {tomTat?.soDong ? (
          <NhomThuocTinh nhan={t("Tóm tắt cho người duyệt")}>
            <BangThuocTinh
              rongNhan={128}
              muc={[
                { ma: "sp", nhan: t("Sản phẩm"), giaTri: <span className="tabular-nums">{soVN(tomTat.soSp)}</span> },
                { ma: "bt", nhan: t("Biến thể"), giaTri: <span className="tabular-nums">{soVN(tomTat.soDong)}</span> },
                { ma: "tong", nhan: t("Tổng số lượng"), giaTri: <b className="font-semibold tabular-nums">{soVN(tomTat.tongSl)}</b> },
                { ma: "dx", nhan: t("Theo số đặt"), giaTri: <span className="tabular-nums">{t("{{theoDeXuat}}/{{soDong}} dòng", { count: Number(tomTat.soDong) || 0, theoDeXuat: soVN(tomTat.theoDeXuat), soDong: soVN(tomTat.soDong) })}</span> },
                {
                  ma: "cy",
                  nhan: t("Cần chú ý"),
                  an: !tomTat.soChuY,
                  giaTri: <span className="font-medium tabular-nums text-bo-warning">{t("{{soChuY}} mã", { count: tomTat.soChuY, soChuY: soVN(tomTat.soChuY) })}</span>,
                },
              ]}
            />
            {tomTat.theoNhom?.length ? (
              <ul className="m-0 mt-3.5 grid list-none gap-2 p-0" aria-label={t("Số lượng theo nhóm hàng")}>
                {tomTat.theoNhom.map((x) => (
                  <li key={x.ten} className="grid grid-cols-[minmax(0,1fr)_auto] gap-x-2 gap-y-1 text-xs leading-4">
                    <span className="truncate text-slate-700" title={x.ten}>{x.ten}</span>
                    <span className="font-medium tabular-nums text-bo-foreground">{soVN(x.soLuong)}</span>
                    <span className="col-span-2 h-1 overflow-hidden rounded-full bg-slate-200" aria-hidden="true">
                      <span
                        className="block h-full rounded-full bg-bo-primary"
                        // data-viz: độ dài thanh theo số lượng của nhóm
                        style={{ width: `${Math.max(4, Math.round((x.soLuong / lonNhat) * 100))}%` }}
                      />
                    </span>
                  </li>
                ))}
              </ul>
            ) : null}
          </NhomThuocTinh>
        ) : null}
      </div>
    </CotThuocTinh>
  );
}
