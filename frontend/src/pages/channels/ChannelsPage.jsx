import { Link, useNavigate } from "react-router-dom";
import { Button } from "@/components/ui/button";
import { Skeleton } from "@/components/ui/skeleton";
import PageContainer from "@/components/backoffice/PageContainer";
import ListPageHeader from "@/components/shared/ListPageHeader";
import MockModeNotice from "@/components/shared/MockModeNotice";
import NutGiaiThich from "@/components/shared/NutGiaiThich";
import ChannelLogo, { BieuTuongTaiQuay } from "@/components/channel/ChannelLogo";
import StatusBadge from "@/components/shared/StatusBadge";
import { ngayThang } from "@/components/channel/ngay";
import { conLaiUyQuyen, daKetNoi, hanUyQuyen, nhanTrangThaiKetNoi, trangThaiKetNoi } from "@/components/channel/ketNoiKenh";
import { useKenhDaKetNoi } from "@/components/channel/kenhDaKetNoi";
import useDongBoNgay from "@/components/channel/useDongBoNgay";
import useDongBoTatCa from "@/components/channel/useDongBoTatCa";
import { NutDongBoTatCa, OTienDoDongBoKenh } from "@/components/channel/DongBoTrenDanhSachKenh";
import { SAN_BAN_HANG } from "@/constants/channel";
import { ROLES, hasAnyRole } from "@/utils/roles";
import { GHI_CHU_DU_LIEU_MAU_KENH, isChannelMock, kenhBanHangService } from "@/services/kenhBanHangService";
import useTaiDuLieu from "@/hooks/useTaiDuLieu";
import useTaiLaiKhiQuayLai from "@/hooks/useTaiLaiKhiQuayLai";
import { cn } from "@/lib/utils";
import { formatDateTime } from "@/utils/dateTime";
import { formatNumberOrDash } from "@/utils/formatters";
import { t } from "@/i18n";

const TH = "h-10 whitespace-nowrap px-3 text-[11px] font-semibold uppercase tracking-wide text-bo-muted";
/** Ô của bảng; dưới sm mỗi dòng là một thẻ có lề riêng nên ô bỏ lề. */
const TD = "px-3 py-3 max-sm:p-0";
/** Dưới sm: ô trạng thái / số liệu thành một dòng "nhãn … giá trị" rộng hết thẻ. */
const DONG_THE = "max-sm:flex max-sm:items-baseline max-sm:justify-between max-sm:gap-3 max-sm:text-right";
const NHAN_THE = "shrink-0 text-left text-[13px] text-bo-muted sm:hidden";
/** Máy tính bảng dọc (cảm ứng, từ sm tới dưới lg; dưới sm là thẻ): bảng bỏ hai cột Đồng bộ tự động, Lần chạy gần nhất. */
const AN_BANG = "cam-ung:sm:max-lg:hidden";
const DONG_PHU_BANG = "mt-0.5 hidden text-[13px] cam-ung:sm:max-lg:block";
const NUT = "h-8 rounded-lg px-3 text-[13px] max-sm:w-full";
const NUT_PHU = cn(NUT, "border-bo-border bg-white text-bo-foreground hover:bg-bo-surface-subtle");
const NUT_CHINH = cn(NUT, "bg-bo-primary text-white hover:bg-bo-primary-hover");
const XUONG = "bg-slate-100";

function moiHon(a, b) {
  if (!a) return b ?? null;
  if (!b) return a;
  return new Date(a) > new Date(b) ? a : b;
}

/** Dấu "·" ngăn các mục trên dòng phụ dưới tên sàn. */
function DauCach() {
  return (
    <span aria-hidden="true" className="w-3 shrink-0 text-center">
      ·
    </span>
  );
}

// Tên sàn theo mã kênh, để thông báo kết quả Đồng bộ tất cả ghi tên sàn
const TEN_THEO_KENH = Object.fromEntries(SAN_BAN_HANG.map((san) => [String(san.maKenh).toUpperCase(), san.ten]));

/** Nút "i" cạnh tiêu đề trang: Đồng bộ tất cả chỉ chạy cho kênh online, dòng Bán hàng tại quầy không có gì để đồng bộ. */
function GiaiThichDongBoTatCa() {
  return (
    <NutGiaiThich label={t("Đồng bộ tất cả chạy cho những kênh nào")} tieuDe={t('Nút "Đồng bộ tất cả"')}>
      <p className="text-bo-muted">{t("Chỉ chạy cho các kênh online đã kết nối, bỏ qua kênh đang tạm ngưng tự động.")}</p>
      <p className="mt-1.5 text-bo-muted">{t("Bán hàng tại quầy dùng thẳng tồn kho FCentric nên không cần đồng bộ.")}</p>
    </NutGiaiThich>
  );
}

/**
 * Danh sách gian hàng: mỗi sàn một dòng (KH mục B.2), bấm để mở trang quản lý của sàn hoặc bắt đầu kết nối.
 * Từ sm là bảng cột cố định (khung hẹp hơn bảng thì cuộn trong khung); dưới sm mỗi sàn một thẻ, không cuộn ngang.
 */
export default function ChannelsPage() {
  // Đồng bộ chỉ dành cho quản trị viên (API cùng quyền); chưa kết nối sàn nào thì không có nút
  const laQuanTriVien = hasAnyRole([ROLES.QUAN_TRI_VIEN]);
  const kenhDaKetNoi = useKenhDaKetNoi();
  const dongBoTatCa = useDongBoTatCa({ enabled: laQuanTriVien, tenTheoKenh: TEN_THEO_KENH });
  const hienNutDongBo = laQuanTriVien && (kenhDaKetNoi.length > 0 || dongBoTatCa.dangChay);
  const boQua = new Set(dongBoTatCa.dangChay ? dongBoTatCa.boQua : []);

  return (
    <PageContainer>
      <ListPageHeader
        title={t("Kênh bán hàng")}
        giaiThich={hienNutDongBo ? <GiaiThichDongBoTatCa /> : null}
        actions={hienNutDongBo ? <NutDongBoTatCa dongBo={dongBoTatCa} /> : null}
      />
      <div className="mt-4 space-y-4">
        <MockModeNotice show={isChannelMock} note={GHI_CHU_DU_LIEU_MAU_KENH} />
        <section className="overflow-hidden rounded-lg border border-bo-border bg-bo-surface shadow-sm">
          <div className="w-full sm:overflow-x-auto">
            <table className="w-full text-sm max-sm:block sm:min-w-[960px] sm:table-fixed cam-ung:sm:max-lg:min-w-0 cam-ung:sm:max-lg:table-auto">
              <colgroup className="max-sm:hidden cam-ung:sm:max-lg:hidden">
                {/* Dưới 1536px: Gian hàng lấy phần còn lại, các cột khác cố định. Từ 1536px chia theo tỉ lệ để mọi cột
                    cùng giãn, không dồn hết phần dư vào Gian hàng; ở 1536px các cột vẫn xấp xỉ bản cố định, chữ
                    "Tồn kho, đơn hàng · mỗi 5 phút" và thẻ "Hết hạn ủy quyền" nằm một dòng. */}
                <col className="2xl:w-[32%]" />
                <col className="w-[176px] 2xl:w-[14%]" />
                <col className="w-[212px] 2xl:w-[19%]" />
                <col className="w-[148px] 2xl:w-[12%]" />
                {/* Đủ chỗ cho tên bước đang chạy và "34/78 SKU · 44%" */}
                <col className="w-[184px] 2xl:w-[15%]" />
                <col className="w-[100px] 2xl:w-[8%]" />
              </colgroup>
              <thead className="max-sm:hidden">
                <tr className="border-b border-bo-border bg-bo-surface-subtle">
                  <th className={`${TH} text-left`}>{t("Gian hàng")}</th>
                  <th className={`${TH} text-left`}>{t("Trạng thái")}</th>
                  <th className={`${TH} text-left ${AN_BANG}`}>{t("Đồng bộ tự động")}</th>
                  <th className={`${TH} text-right`}>{t("SKU đang đồng bộ")}</th>
                  <th className={`${TH} text-left ${AN_BANG}`}>{t("Lần chạy gần nhất")}</th>
                  <th className={TH}>
                    <span className="sr-only">{t("Thao tác")}</span>
                  </th>
                </tr>
              </thead>
              <tbody className="divide-y divide-bo-border max-sm:block">
                <DongTaiQuay />
                {SAN_BAN_HANG.filter((san) => !san.anTam).map((san) => (san.hoTro ? <DongSan key={san.maKenh} san={san} laQuanTriVien={laQuanTriVien} boQuaTrongDot={boQua.has(String(san.maKenh).toUpperCase())} /> : <DongSanChoCapApi key={san.maKenh} san={san} />))}
              </tbody>
            </table>
          </div>
        </section>
      </div>
    </PageContainer>
  );
}

/**
 * Một dòng sàn: tự tải kết nối, cấu hình đồng bộ và số liệu của sàn. Không tải được kết nối thì dòng có nút Thử lại;
 * không tải được cấu hình hay số liệu thì ô đó báo lỗi kèm nút thử lại riêng phần đó.
 */
function DongSan({ san, laQuanTriVien, boQuaTrongDot }) {
  const navigate = useNavigate();
  // Tải 3 API song song theo trạng thái kết nối: kiểm tra token -> cấu hình tự động -> số SKU/mốc đồng bộ gần nhất
  const kn = useTaiDuLieu(() => kenhBanHangService.getKetNoi(san.maKenh), `ket-noi|${san.maKenh}`);
  const ketNoi = daKetNoi(kn.data);
  const ch = useTaiDuLieu(() => kenhBanHangService.getCauHinhDongBo(san.maKenh), `cau-hinh-dong-bo|${san.maKenh}`, { enabled: ketNoi });
  const tq = useTaiDuLieu(() => kenhBanHangService.getTongQuan(san.maKenh), `tong-quan|${san.maKenh}`, { enabled: ketNoi });
  // Quay lại tab thì tải lại ngầm trạng thái kết nối và lần đồng bộ gần nhất
  useTaiLaiKhiQuayLai(
    () => {
      kn.reload();
      if (ketNoi) {
        ch.reload();
        tq.reload();
      }
    },
    { bat: !kn.loading, lanCuoi: kn.capNhatLuc },
  );

  const loiTai = !kn.data && Boolean(kn.error);
  // Lần đầu vào trang: cả dòng là khung xương tới khi có đủ kết nối, cấu hình và số liệu (hoặc biết là lỗi), để không
  // hiện nút "Kết nối" cho gian hàng đã kết nối rồi mới đổi thành "Mở", cũng không điền dần từng cột từ "—"
  const dangTai = kn.initialLoading || (ketNoi && (ch.initialLoading || tq.initialLoading));
  const chuaKetNoi = !kn.initialLoading && !loiTai && !ketNoi;
  // Chưa biết đã kết nối chưa (đang tải, lỗi) thì bấm dòng mở Tổng quan: trang đó tự tải và có màn giới thiệu khi chưa kết nối
  const duongDan = chuaKetNoi ? `${san.duongDan}/setup` : san.duongDan;
  const trangThai = trangThaiKetNoi(kn.data);
  const cauHinh = ch.data;
  const tongQuan = tq.data;
  const loiCauHinh = ketNoi && !cauHinh && Boolean(ch.error);
  const loiTongQuan = ketNoi && !tongQuan && Boolean(tq.error);
  const lanCuoi = ketNoi ? formatDateTime(moiHon(tongQuan?.lanDayTonCuoi, tongQuan?.lanLayDonCuoi), { withYear: false }) : null;
  // Thẻ (dưới sm) của gian hàng chưa kết nối hoặc không tải được: bỏ ba dòng số liệu toàn "—"
  const anSoLieuTrenThe = !dangTai && !ketNoi;
  // Đợt Đồng bộ ngay / Đồng bộ tất cả của sàn: dùng chung bộ nhớ với nút Đồng bộ ngay ở trang của sàn, nên đợt đang
  // chạy (bấm ở đây, ở trang sàn hay người khác bấm) hiện tiến độ ở cột Lần chạy gần nhất; xong thì tải lại số liệu
  const dongBo = useDongBoNgay(san.maKenh, { enabled: ketNoi && laQuanTriVien, onXong: () => tq.reload() });
  const oDongBo = (macDinh) => (
    <OTienDoDongBoKenh
      tienDo={dongBo}
      tenSan={san.ten}
      boQua={boQuaTrongDot}
      macDinh={macDinh}
      lyDoKhoa={trangThai === "het_han" ? t("Ủy quyền lại trước khi đồng bộ") : null}
      onDen={(trang) => navigate(`${san.duongDan}${trang}`)}
    />
  );
  // Máy tính bảng dọc: cột Lần chạy gần nhất ẩn, tiến độ / kết quả đợt ghi dưới số SKU thay cho "Lần chạy …"
  const coDotHien = boQuaTrongDot || dongBo.dangChay || (Boolean(dongBo.phien?.maPhien) && dongBo.cuaTrangNay);

  // Dòng phụ: Shopify ghi tên miền; sàn ủy quyền ghi tên gian hàng và hạn ủy quyền (kèm năm). Chưa kết nối thì không có
  // dòng phụ vì thẻ trạng thái của sàn đã ghi "Chưa kết nối"
  let dongPhu = null;
  if (dangTai) {
    dongPhu = (
      <>
        <Skeleton className={cn("mt-1 h-3.5 w-32", XUONG)} />
        <span className="sr-only">{t("Đang tải…")}</span>
      </>
    );
  } else if (loiTai) {
    dongPhu = <p className="text-[13px] text-bo-danger">{t("Không tải được gian hàng")}</p>;
  } else if (ketNoi && san.kieuKetNoi === "khoa") {
    dongPhu = (
      <p className="truncate text-[13px] text-bo-muted" title={kn.data?.shopDomain || undefined}>
        {kn.data?.shopDomain || "—"}
      </p>
    );
  } else if (ketNoi) {
    const ten = kn.data?.tenGianHang;
    // Hết hạn thì thẻ trạng thái của sàn đã ghi "Hết hạn ủy quyền": không ghi ngày ở đây
    const han = hanUyQuyen(kn.data);
    const coHan = Boolean(han) && !han.hetHan;
    dongPhu =
      ten || coHan ? (
        // Mỗi mục có dấu "·" phía trước; hàng nào bị xuống dòng thì dấu đầu hàng nằm ngoài lề âm và bị cắt
        <div className="overflow-hidden">
          <p className="-ml-3 flex flex-wrap items-start text-[13px] leading-5 text-bo-muted">
            {ten ? (
              <span className="flex min-w-0 max-w-full">
                <DauCach />
                <span className="truncate" title={ten}>
                  {ten}
                </span>
              </span>
            ) : null}
            {coHan ? (
              <span className="flex min-w-0 max-w-full">
                <DauCach />
                <span className="tabular-nums">
                  {t("ủy quyền đến")} <span className="whitespace-nowrap">{ngayThang(han.han, { coNam: true })}</span>
                  {han.sapHet ? (
                    <>
                      {" "}
                      <span className="whitespace-nowrap font-medium text-bo-warning">({conLaiUyQuyen(han)})</span>
                    </>
                  ) : null}
                </span>
              </span>
            ) : null}
          </p>
        </div>
      ) : (
        <p className="text-[13px] text-bo-muted">—</p>
      );
  }

  // Hết hạn: tự động không chạy được dù cấu hình đang bật. Tạm dừng: thẻ trạng thái "Tạm dừng" đã nói, ô này để trống
  let tuDong = "—";
  if (ketNoi && trangThai === "het_han") tuDong = t("Đang dừng");
  else if (ketNoi && trangThai === "tam_dung") tuDong = "—";
  else if (loiCauHinh) tuDong = <LoiTai onThuLai={ch.reload} />;
  else if (ketNoi && cauHinh) {
    const viec = [cauHinh.tuDongDayTon ? t("tồn kho") : null, cauHinh.tuDongLayDon ? t("đơn hàng") : null].filter(Boolean);
    tuDong = viec.length ? (
      <span>
        {viec.join(", ").replace(/^./, (c) => c.toUpperCase())}
        {cauHinh.chuKyPhut ? (
          <>
            {/* Dấu "·" đi cùng cụm sau: xuống dòng thì không treo ở cuối dòng trên */}{" "}
            <span className="whitespace-nowrap">{t("· mỗi {{chuKyPhut}} phút", { chuKyPhut: cauHinh.chuKyPhut })}</span>
          </>
        ) : null}
      </span>
    ) : (
      t("Đang tắt")
    );
  }

  let soSku = "—";
  if (loiTongQuan) soSku = <LoiTai onThuLai={tq.reload} />;
  else if (ketNoi) {
    soSku = (
      <span>
        {formatNumberOrDash(tongQuan?.daLienKet)}
        {Number(tongQuan?.loiDongBo) > 0 ? (
          <span className="ml-1.5 whitespace-nowrap text-[13px] text-bo-danger">{t("· {{loiDongBo}} lỗi", { count: Number(tongQuan.loiDongBo), loiDongBo: formatNumberOrDash(tongQuan.loiDongBo) })}</span>
        ) : null}
      </span>
    );
  }

  return (
    <tr
      onClick={() => navigate(duongDan)}
      aria-busy={dangTai || undefined}
      className="cursor-pointer transition-colors hover:bg-bo-surface-subtle max-sm:flex max-sm:flex-col max-sm:gap-2.5 max-sm:p-4"
    >
      <td className={TD}>
        <div className="flex items-center gap-3">
          <ChannelLogo maKenh={san.maKenh} size={28} />
          <div className="min-w-0 flex-1">
            <p className="font-medium text-bo-heading">{san.ten}</p>
            {dongPhu}
          </div>
        </div>
      </td>
      <td className={cn(TD, DONG_THE, "max-sm:items-center max-sm:border-t max-sm:border-[#eef1f5] max-sm:pt-3", loiTai && "max-sm:hidden")}>
        <span className={NHAN_THE}>{t("Trạng thái")}</span>
        {dangTai ? (
          <Skeleton className={cn("h-6 w-28 rounded-md", XUONG)} />
        ) : loiTai ? (
          <span className="text-bo-muted">—</span>
        ) : (
          <StatusBadge label={nhanTrangThaiKetNoi(trangThai, san.kieuKetNoi)} />
        )}
        {/* Máy tính bảng dọc: cột Đồng bộ tự động đã ẩn, ghi dưới thẻ trạng thái */}
        {ketNoi && !dangTai ? (
          <div className={DONG_PHU_BANG}>
            <span className="text-bo-muted">{t("Tự động:")} </span>
            <span className="text-bo-foreground">{tuDong}</span>
          </div>
        ) : null}
      </td>
      <td className={cn(TD, DONG_THE, "text-bo-foreground", AN_BANG, anSoLieuTrenThe && "max-sm:hidden")}>
        <span className={NHAN_THE}>{t("Đồng bộ tự động")}</span>
        {dangTai ? <Skeleton className={cn("h-4 w-40 max-sm:w-28", XUONG)} /> : tuDong}
      </td>
      <td className={cn(TD, DONG_THE, "text-right tabular-nums text-bo-foreground", anSoLieuTrenThe && "max-sm:hidden")}>
        <span className={NHAN_THE}>{t("SKU đang đồng bộ")}</span>
        {dangTai ? <Skeleton className={cn("ml-auto h-4 w-14", XUONG)} /> : soSku}
        {/* Máy tính bảng dọc: cột Lần chạy gần nhất đã ẩn, ghi dưới số SKU */}
        {ketNoi && !dangTai && coDotHien ? (
          <div className={DONG_PHU_BANG}>{oDongBo(null)}</div>
        ) : ketNoi && !dangTai && lanCuoi ? (
          <div className={cn(DONG_PHU_BANG, "whitespace-nowrap text-bo-muted")}>{t("Lần chạy {{lanCuoi}}", { lanCuoi })}</div>
        ) : null}
      </td>
      <td className={cn(TD, DONG_THE, "tabular-nums text-bo-muted max-sm:text-bo-foreground", AN_BANG, anSoLieuTrenThe && "max-sm:hidden")}>
        <span className={NHAN_THE}>{t("Lần chạy gần nhất")}</span>
        {dangTai ? <Skeleton className={cn("h-4 w-24", XUONG)} /> : ketNoi ? oDongBo(lanCuoi || "—") : "—"}
      </td>
      <td className={cn(TD, "whitespace-nowrap text-right max-sm:pt-1")}>
        {dangTai ? (
          <Skeleton className={cn("ml-auto h-8 w-16 rounded-lg max-sm:h-11 max-sm:w-full", XUONG)} />
        ) : loiTai ? (
          <Button
            type="button"
            variant="outline"
            onClick={(event) => {
              event.stopPropagation();
              kn.reload();
            }}
            className={NUT_PHU}
          >
            {t("Thử lại")}
          </Button>
        ) : (
          <Button asChild variant={ketNoi ? "outline" : "default"} className={ketNoi ? NUT_PHU : NUT_CHINH}>
            <Link to={duongDan} onClick={(event) => event.stopPropagation()}>
              {ketNoi ? t("Mở") : t("Kết nối", { context: "nut" })}
            </Link>
          </Button>
        )}
      </td>
    </tr>
  );
}

/**
 * Dòng "Bán hàng tại quầy": kênh bán nội bộ luôn có sẵn, không cần kết nối hay đồng bộ, nên chỉ có trạng thái và
 * nút mở màn bán tại quầy. Các cột đồng bộ để "—" (dưới sm thì bỏ hẳn các dòng đó trên thẻ).
 */
function DongTaiQuay() {
  const navigate = useNavigate();
  return (
    <tr
      onClick={() => navigate("/pos")}
      className="cursor-pointer transition-colors hover:bg-bo-surface-subtle max-sm:flex max-sm:flex-col max-sm:gap-2.5 max-sm:p-4"
    >
      <td className={TD}>
        <div className="flex items-center gap-3">
          <BieuTuongTaiQuay size={28} />
          <div className="min-w-0 flex-1">
            <p className="font-medium text-bo-heading">{t("Bán hàng tại quầy")}</p>
            <p className="truncate text-[13px] text-bo-muted">{t("Bán trực tiếp cho khách tại cửa hàng")}</p>
          </div>
        </div>
      </td>
      <td className={cn(TD, DONG_THE, "max-sm:items-center max-sm:border-t max-sm:border-[#eef1f5] max-sm:pt-3")}>
        <span className={NHAN_THE}>{t("Trạng thái")}</span>
        <StatusBadge label="Đang hoạt động" /* i18n-giu-nguyen: StatusBadge tự dịch */ />
        {/* Máy tính bảng dọc: cột Đồng bộ tự động đã ẩn, ghi dưới thẻ trạng thái như dòng sàn */}
        <div className={cn(DONG_PHU_BANG, "text-bo-muted")}>{t("Không cần đồng bộ")}</div>
      </td>
      {/* Quầy bán thẳng trên tồn kho FCentric: ghi rõ không cần đồng bộ thay cho "—" (dễ đọc thành thiếu số liệu),
          hai cột số liệu đồng bộ để trống */}
      <td className={cn(TD, DONG_THE, "text-bo-muted max-sm:hidden", AN_BANG)}>{t("Không cần đồng bộ")}</td>
      <td className={cn(TD, "max-sm:hidden")} />
      <td className={cn(TD, "max-sm:hidden", AN_BANG)} />
      <td className={cn(TD, "whitespace-nowrap text-right max-sm:pt-1")}>
        <Button asChild variant="outline" className={NUT_PHU}>
          <Link to="/pos" onClick={(event) => event.stopPropagation()}>
            {t("Mở")}
          </Link>
        </Button>
      </td>
    </tr>
  );
}

/**
 * Dòng sàn đang chờ cấp API (Shopee): máy chủ chưa có API của sàn nên không tải gì, chỉ ghi trạng thái và nút mở màn
 * giới thiệu. Các cột đồng bộ để "—" như dòng Bán hàng tại quầy (dưới sm thì bỏ hẳn các dòng đó trên thẻ).
 */
function DongSanChoCapApi({ san }) {
  const navigate = useNavigate();
  return (
    <tr
      onClick={() => navigate(san.duongDan)}
      className="cursor-pointer transition-colors hover:bg-bo-surface-subtle max-sm:flex max-sm:flex-col max-sm:gap-2.5 max-sm:p-4"
    >
      <td className={TD}>
        <div className="flex items-center gap-3">
          <ChannelLogo maKenh={san.maKenh} size={28} />
          <div className="min-w-0 flex-1">
            <p className="font-medium text-bo-heading">{san.ten}</p>
            {/* Tên sàn ở dòng trên: không lặp lại để vừa cột Gian hàng khi menu trái đang mở */}
            <p className="truncate text-[13px] text-bo-muted">{t("Đang xin cấp quyền API")}</p>
          </div>
        </div>
      </td>
      <td className={cn(TD, DONG_THE, "max-sm:items-center max-sm:border-t max-sm:border-[#eef1f5] max-sm:pt-3")}>
        <span className={NHAN_THE}>{t("Trạng thái")}</span>
        <StatusBadge label="Chờ cấp API" /* i18n-giu-nguyen: StatusBadge tự dịch */ />
      </td>
      <td className={cn(TD, DONG_THE, "text-bo-foreground max-sm:hidden")}>—</td>
      <td className={cn(TD, DONG_THE, "text-right tabular-nums text-bo-foreground max-sm:hidden")}>—</td>
      <td className={cn(TD, DONG_THE, "tabular-nums text-bo-muted max-sm:hidden")}>—</td>
      <td className={cn(TD, "whitespace-nowrap text-right max-sm:pt-1")}>
        <Button asChild variant="outline" className={NUT_PHU}>
          <Link to={san.duongDan} onClick={(event) => event.stopPropagation()}>
            {t("Xem")}
          </Link>
        </Button>
      </td>
    </tr>
  );
}

/** Một phần số liệu của dòng không tải được: báo ngay tại ô, kèm nút tải lại riêng phần đó. */
function LoiTai({ onThuLai }) {
  return (
    <span className="inline-flex flex-wrap items-baseline gap-x-1.5 text-[13px]">
      <span className="text-bo-danger">{t("Không tải được")}</span>
      <button
        type="button"
        onClick={(event) => {
          event.stopPropagation();
          onThuLai();
        }}
        className="rounded-sm font-medium text-bo-primary hover:text-bo-primary-hover hover:underline focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-bo-primary/30 max-sm:-my-3 max-sm:py-3"
      >
        {t("Thử lại")}
      </button>
    </span>
  );
}
