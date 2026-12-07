// src/pages/stock-take/StockTakeUnshelved.jsx
import { useCallback, useMemo, useRef, useState } from "react";
import { useNavigate, useSearchParams } from "react-router-dom";
import { AlertTriangle, ArrowLeft, CircleCheck, Map as MapIcon, MapPinCheck, PackageOpen, Search, Warehouse, X } from "lucide-react";
import PageContainer from "@/components/backoffice/PageContainer";
import ListPageHeader from "@/components/shared/ListPageHeader";
import TableShell from "@/components/shared/TableShell";
import EmptyState from "@/components/shared/EmptyState";
import ErrorState from "@/components/shared/ErrorState";
import LoadingState from "@/components/shared/LoadingState";
import { Button } from "@/components/ui/button";
import DongThongBao, { NutChu } from "@/components/chung-tu/DongThongBao";
import HopXacNhanChungTu from "@/components/chung-tu/HopXacNhanChungTu";
import NutPhanDoan from "@/components/chung-tu/NutPhanDoan";
import { soVN } from "@/components/chung-tu/bangChungTu";
import SearchInput from "@/components/shared/SearchInput";
import BangHangChuaCoKe from "@/components/kiem-ke/BangHangChuaCoKe";
import ChonKhoKiemKe from "@/components/kiem-ke/ChonKhoKiemKe";
import HopXepKe from "@/components/kiem-ke/HopXepKe";
import HopXepKeChungTu from "@/components/kiem-ke/HopXepKeChungTu";
import {
  coTheXep,
  gomTheoLo,
  locHangChuaCoKe,
  soXepDuoc,
  tomTatKetQua,
  tongChoHoanKe,
  tongChuaCoKe,
  xepNgayDuoc,
} from "@/components/kiem-ke/hangChuaCoKe";
import { taiLaiSoHangChuaCoKe } from "@/components/kiem-ke/soHangChuaCoKe";
import { nhatHangService } from "@/services/nhatHangService";
import useKhoKiemKe from "@/components/kiem-ke/useKhoKiemKe";
import useTaiDuLieu from "@/hooks/useTaiDuLieu";
import useQuayLai from "@/hooks/useQuayLai";
import useTaiLaiKhiQuayLai from "@/hooks/useTaiLaiKhiQuayLai";
import { toast } from "@/lib/thongBaoNhanh";
import { layHangChuaCoKe, laySoDo, xepKeNhieu } from "@/services/stockTakeService";
import { getApiErrorMessage } from "@/utils/apiError";
import { formatDate } from "@/utils/formatters";
import { getKhoLamViecId, setKhoLamViecId } from "@/utils/khoLamViec";
import { ROLES, hasAnyRole } from "@/utils/roles";
import { t } from "@/i18n";

const NUT_VIEN = "h-9 gap-2 border-bo-border bg-bo-surface text-bo-foreground hover:bg-bo-surface-subtle";
const NUT_VIEN_NHO = "h-8 gap-1.5 border-bo-border bg-bo-surface text-[13px] text-bo-foreground hover:bg-bo-surface-subtle";
const RONG = new Set();
/** Số lô nêu tên trong thông báo sau khi xếp; còn lại ghi "và n lô khác". */
const SO_LO_NEU_TEN = 3;

/** Số nguyên dương từ tham số URL, không có / sai thì null. */
const soTuUrl = (params, ten) => {
  const n = Number(params.get(ten));
  return Number.isInteger(n) && n > 0 ? n : null;
};

/** Số lệnh hoàn kệ cũ hiện sẵn; nhiều hơn thì có nút xem hết. */
const SO_LENH_CU_THU_GON = 3;
/** Số kệ nêu tên ở một dòng lệnh hoàn kệ cũ; còn lại ghi "và n kệ khác". */
const SO_KE_NEU_TEN = 2;

/**
 * Số sản phẩm một dòng của khối lệnh cũ: lệnh có lô là phần lệch máy chủ tính (`soLuongLech`, phần "Xác nhận đã cất" nhả
 * được), lệnh cũ chưa rõ lô là cả số của lệnh.
 */
const soCuaDong = (l) => (l?.loHangId != null ? Number(l.soLuongLech) || 0 : Number(l?.soLuong) || 0);

/** Tổng số sản phẩm của các dòng lệnh hoàn kệ cũ. */
const tongSpLenh = (ds) => ds.reduce((s, l) => s + soCuaDong(l), 0);

/** Phần xếp của lô có hàng chờ hoàn kệ được tính cho lệnh hoàn kệ trước (máy chủ đóng lệnh, nhả phần đang giữ). */
const laHoanKe = (h) => Number(h?.choHoanKe) > 0;

/** "đang ở kệ A-01-02, A-02-03 và 2 kệ khác" (kệ ở kho đang chứa hàng của lệnh, nhiều trước); không kệ nào thì nói rõ. */
function cauKeDangChua(l) {
  const ke = l.keDangChua?.length ? l.keDangChua : l.viTriKe ? [l.viTriKe] : [];
  if (!ke.length) return t("chưa kệ nào ở kho này chứa mã này");
  const neu = ke.slice(0, SO_KE_NEU_TEN);
  const con = ke.length - neu.length;
  return con > 0
    ? t("đang ở kệ {{ke}} và {{soKe}} kệ khác", { count: con, ke: neu.join(", "), soKe: soVN(con) })
    : t("đang ở kệ {{ke}}", { count: neu.length, ke: neu.join(", ") });
}

/**
 * Một lệnh hoàn kệ cũ: hàng, SKU, số lượng, nút xác nhận; dòng dưới là chứng từ của lệnh (phiếu nhặt đã lấy hàng ra, hoặc
 * phiếu nhập khách trả; bấm mở), ngày và kệ đang chứa (chỗ cất về). Lệnh có lô ghi số phần lệch, lô và phần đang giữ chưa
 * bán được.
 */
function DongLenhCu({ l, dangDong, ban, onDong, onMoPhieu, onMoPhieuNhap }) {
  return (
    <li className="flex flex-wrap items-start justify-between gap-x-4 gap-y-1">
      <div className="min-w-0">
        <div>
          <span className="font-medium text-bo-foreground">{l.tenSanPham}</span>{" "}
          <span className="font-mono text-xs text-bo-muted">{l.maSku}</span>
          <span className="text-bo-muted"> · {t("{{soSp}} sp", { soSp: soVN(soCuaDong(l)) })}</span>
        </div>
        <div className="text-xs leading-5 text-bo-muted">
          {l.phieuNhapId != null ? (
            <>
              {t("Khách trả")}{" "}
              <NutChu
                onClick={() => onMoPhieuNhap(l.phieuNhapId)}
                data-nut-nho=""
                className="font-mono text-xs font-medium"
                aria-label={t("Mở phiếu nhập {{ma}}", { ma: l.soPhieuNhap ?? `#${l.phieuNhapId}` })}
              >
                {l.soPhieuNhap ?? `#${l.phieuNhapId}`}
              </NutChu>
              {" · "}
            </>
          ) : null}
          {l.maPickList ? (
            <>
              {t("Phiếu nhặt")}{" "}
              {l.phieuNhatId != null ? (
                <NutChu
                  onClick={() => onMoPhieu(l.phieuNhatId)}
                  // Nút nằm giữa câu: giữ cao bằng chữ trên màn cảm ứng (vùng chạm 44px vẫn tràn ra quanh nút)
                  data-nut-nho=""
                  className="font-mono text-xs font-medium"
                  aria-label={t("Mở phiếu nhặt {{ma}}", { ma: l.maPickList })}
                >
                  {l.maPickList}
                </NutChu>
              ) : (
                <span className="font-mono">{l.maPickList}</span>
              )}
              {" · "}
            </>
          ) : null}
          {l.thoiGianHuy ? (
            <>{l.phieuNhapId != null ? t("nhận {{ngay}}", { ngay: formatDate(l.thoiGianHuy) }) : t("hủy {{ngay}}", { ngay: formatDate(l.thoiGianHuy) })} · </>
          ) : null}
          {l.loHangId != null && l.maLo ? <>{t("Lô {{maLo}}", { maLo: l.maLo })} · </> : null}
          {cauKeDangChua(l)}
          {l.loHangId != null ? <> · {t("đang giữ, chưa bán được")}</> : null}
        </div>
      </div>
      <NutChu
        onClick={() => onDong(l)}
        disabled={ban}
        aria-label={t("Xác nhận đã cất {{maSku}}", { maSku: l.maSku ?? l.tenSanPham ?? "" })}
      >
        {dangDong === l.id ? t("Đang lưu…") : t("Xác nhận đã cất")}
      </NutChu>
    </li>
  );
}

/**
 * Lệnh hoàn kệ cần xác nhận tay: lệnh cũ chưa rõ lô (tạo trước khi lệnh ghi lô; sổ kệ chưa bớt nên hàng vẫn ghi ở kệ, không
 * nằm trong bảng) và lệnh có lô mà lô không còn đủ hàng chưa có kệ (sổ kệ bị sửa tay). Người kho cất hàng về kệ ghi ở dòng
 * (hoặc thấy đã nằm trên kệ) rồi bấm Xác nhận đã cất — từng dòng hoặc cả khối — để tắt lời nhắc (kiểm kê theo mã của lệnh cũ
 * mới bắt đầu được). Khung như DongThongBao tone warn nhưng không là vùng role="status": bấm nút / dòng biến mất thì trình
 * đọc màn hình không đọc lại cả danh sách.
 */
function LenhHoanKeCu({ ds, dangDong, dangDongHet, onDong, onDongHet, onMoPhieu, onMoPhieuNhap }) {
  const [moHet, setMoHet] = useState(false);
  if (!ds.length) return null;
  // Nhiều lệnh cũ (vd. Kho tổng tồn từ tháng trước): thu gọn để bảng hàng chưa có kệ không bị đẩy xuống quá xa
  const hien = moHet ? ds : ds.slice(0, SO_LENH_CU_THU_GON);
  const soSp = tongSpLenh(ds);
  const ban = dangDong != null || dangDongHet;
  const coKhongLo = ds.some((l) => l.loHangId == null);
  const coLo = ds.some((l) => l.loHangId != null);
  const coKhachTra = ds.some((l) => l.phieuNhapId != null);
  return (
    <section
      aria-label={t("Hàng chờ xác nhận đã cất lại kệ")}
      className="flex items-start gap-3 rounded-md border border-l-[3px] border-bo-border border-l-amber-500 bg-bo-surface px-3 py-2.5 text-[13px] leading-5 text-bo-foreground"
    >
      <AlertTriangle className="mt-0.5 size-4 shrink-0 text-amber-600" aria-hidden="true" />
      <div className="min-w-0 flex-1">
        <div className="flex flex-wrap items-start justify-between gap-x-4 gap-y-1">
          <p className="m-0 font-medium">
            {coKhachTra
              ? t("{{soSp}} sản phẩm chờ xác nhận đã cất lại kệ", { count: soSp, soSp: soVN(soSp) })
              : t("{{soSp}} sản phẩm đã nhặt cho đơn hoặc phiếu chuyển bị hủy, chưa ai xác nhận cất lại kệ", { count: soSp, soSp: soVN(soSp) })}
          </p>
          {ds.length > 1 ? (
            <NutChu onClick={onDongHet} disabled={ban}>
              {t("Xác nhận đã cất tất cả ({{soDong}})", { soDong: soVN(ds.length) })}
            </NutChu>
          ) : null}
        </div>
        {coKhongLo ? (
          <p className="m-0 text-bo-muted">
            {coLo
              ? t("Dòng không ghi lô: sổ kệ vẫn tính hàng đang nằm ở kệ ghi trên dòng. Cất hàng về kệ đó (hoặc thấy đã nằm sẵn trên kệ) rồi bấm Xác nhận đã cất: chỉ tắt lời nhắc, tồn kho không đổi.")
              : t("Sổ kệ vẫn tính hàng này đang nằm ở kệ ghi trên từng dòng. Cất hàng về kệ đó (hoặc thấy đã nằm sẵn trên kệ) rồi bấm Xác nhận đã cất: chỉ tắt lời nhắc, tồn kho không đổi.")}
          </p>
        ) : null}
        {coLo ? (
          <p className="m-0 text-bo-muted">
            {t("Dòng có lô: sổ kệ hoặc tồn lô đã được sửa ở chỗ khác (vd. kiểm kê, chuyển kệ) nên số này không còn để xếp kệ. Thấy hàng đã nằm trên kệ, hoặc kiểm kê đã ghi giảm, thì bấm Xác nhận đã cất để nhả phần đang giữ.")}
          </p>
        ) : null}
        <ul className="mt-2.5 grid gap-2">
          {hien.map((l) => (
            <DongLenhCu key={l.id} l={l} dangDong={dangDong} ban={ban} onDong={onDong} onMoPhieu={onMoPhieu} onMoPhieuNhap={onMoPhieuNhap} />
          ))}
        </ul>
        {ds.length > SO_LENH_CU_THU_GON ? (
          <NutChu onClick={() => setMoHet((m) => !m)} className="mt-2" aria-expanded={moHet}>
            {moHet ? t("Thu gọn") : t("Xem cả {{soDong}} dòng", { soDong: soVN(ds.length) })}
          </NutChu>
        ) : null}
        {ds.some((l) => l.phieuNhapId == null) ? (
          <p className="mb-0 mt-2 text-xs text-bo-muted">
            {t("Hàng của đơn hoặc phiếu chuyển hủy từ nay tự vào nhóm Chờ hoàn kệ ở bảng dưới. Khối này chỉ còn lời nhắc từ trước và dòng lệch do sổ kệ bị sửa tay.")}
          </p>
        ) : null}
      </div>
    </section>
  );
}

/** "LO1 → A-01-02 · LO2 → B-01-01, B-01-02 · và 3 lô khác". */
function cauTheoLo(phan, maLo, maKe) {
  const lo = gomTheoLo(phan);
  const cau = lo.slice(0, SO_LO_NEU_TEN).map((l) => `${maLo(l.loHangId)} → ${l.ke.map(maKe).join(", ")}`);
  return cau.join(" · ") + (lo.length > SO_LO_NEU_TEN ? t(" · và {{soLo}} lô khác", { count: lo.length - SO_LO_NEU_TEN, soLo: soVN(lo.length - SO_LO_NEU_TEN) }) : "");
}

/**
 * Hàng chưa có kệ (/warehouse/unshelved?khoId=&tuDot=&phieuChuyen=&phieuNhap=): lô còn tồn ở kho mà sổ kệ chưa ghi đủ
 * (tồn lô ở kho − Σ kệ), thường là hàng vừa nhận chuyển kho hoặc khách trả. Gom theo chứng từ nhập; nút "Xếp kệ" của từng lô mở
 * hộp (kệ gợi ý điền sẵn, đổi kệ / chia kệ được), tích nhiều lô thì xếp một lượt ở thanh "Đã chọn". Chỉ ghi sổ kệ, tồn
 * kho không đổi.
 * `tuDot`: đợt kiểm kê vừa bị chặn vì hàng chưa có kệ (có nút quay lại). `phieuChuyen` / `phieuNhap`: chỉ hàng của một
 * chứng từ (liên kết "Xếp kệ" ở phiếu chuyển kho, phiếu nhập; có nút về chứng từ).
 */
export default function StockTakeUnshelved() {
  const navigate = useNavigate();
  const [params, setParams] = useSearchParams();
  const dotVe = soTuUrl(params, "tuDot");
  const phieuChuyen = soTuUrl(params, "phieuChuyen");
  const phieuNhap = soTuUrl(params, "phieuNhap");
  const kho = useKhoKiemKe();
  const khoDangXem = kho.dsKho.find((k) => k.id === kho.khoId);
  const tenKhoDangXem = khoDangXem?.tenKho ?? khoDangXem?.ten ?? null;
  const laQtv = hasAnyRole([ROLES.QUAN_TRI_VIEN]);

  const tai = useCallback(() => layHangChuaCoKe(kho.khoId), [kho.khoId]);
  const q = useTaiDuLieu(tai, `kk-chua-ke-${kho.khoId}`, { enabled: kho.khoId != null });
  // Đổi kho: danh sách kho cũ còn giữ trong lúc tải — coi như đang tải, không hiện lô của kho cũ
  const duLieu = q.dungKhoa ? q.data : undefined;
  // Danh sách rỗng: kho chưa khai báo kệ nào (máy chủ coi là kho không quản lý kệ, trả rỗng) hay đã xếp hết? Tra sơ đồ kệ
  const taiSoDo = useCallback(() => laySoDo(kho.khoId), [kho.khoId]);
  const soDo = useTaiDuLieu(taiSoDo, `kk-chua-ke-so-do-${kho.khoId}`, { enabled: kho.khoId != null && Array.isArray(duLieu) && duLieu.length === 0 });
  const khoChuaCoKe = soDo.dungKhoa && !soDo.loading && !soDo.error
    && !(soDo.data?.khuVuc ?? []).some((kv) => (kv.ke ?? []).length > 0);
  // Lệnh hoàn kệ cũ chưa rõ lô của kho (lệnh có lô đã nằm trong bảng, nhóm Chờ hoàn kệ)
  const taiLenhCu = useCallback(
    async () => (typeof nhatHangService.getHangCanHoanKe === "function" ? (await nhatHangService.getHangCanHoanKe(kho.khoId)) ?? [] : []),
    [kho.khoId],
  );
  const qLenhCu = useTaiDuLieu(taiLenhCu, `kk-hoan-ke-cu-${kho.khoId}`, { enabled: kho.khoId != null });
  // Lệnh cần xác nhận tay: lệnh cũ chưa rõ lô, và lệnh có lô có phần lệch (lô không còn đủ hàng chưa có kệ cho các lệnh
  // chờ vì sổ kệ bị sửa ở nơi khác). Phần lệch do máy chủ tính trong cùng lần đọc danh sách (soLuongLech, cùng cách nút
  // xác nhận nhả), không ghép với bảng hàng chưa có kệ tải riêng: hai lần tải lệch giờ nhau thì hiện dòng không có thật
  const lenhCu = useMemo(() => {
    if (!qLenhCu.dungKhoa || !Array.isArray(qLenhCu.data)) return [];
    return qLenhCu.data.filter((l) => soCuaDong(l) > 0);
  }, [qLenhCu.dungKhoa, qLenhCu.data]);
  // Lọc theo phiếu nhập (liên kết "Xếp kệ" ở phiếu khách trả): chỉ lệnh của phiếu đó — hàng giữ của phiếu bị sổ kệ sửa ở
  // nơi khác không còn trong bảng để xếp, nút xác nhận ở đây là chỗ duy nhất nhả được. Lọc theo phiếu chuyển: không hiện
  const lenhCuHien = useMemo(
    () => (phieuNhap != null ? lenhCu.filter((l) => l.phieuNhapId === phieuNhap) : lenhCu),
    [lenhCu, phieuNhap],
  );
  const [dangDongLenh, setDangDongLenh] = useState(null);
  // Hộp "Xác nhận đã cất tất cả": `ds` chụp lúc mở (danh sách tải lại giữa chừng không đổi việc đang làm)
  const [hopDongHet, setHopDongHet] = useState({ mo: false, ds: [] });
  const [dangDongHet, setDangDongHet] = useState(false);

  const [tim, setTim] = useState("");
  const [loc, setLoc] = useState("tat-ca");
  const [nhom, setNhom] = useState("phieu");
  // Lô đang chọn gắn với kho: một lô có hàng chưa có kệ ở nhiều kho, đổi kho thì lựa chọn cũ không còn hiệu lực
  const [chonTheoKho, setChonTheoKho] = useState({ khoId: null, ids: RONG });
  const chon = chonTheoKho.khoId === kho.khoId ? chonTheoKho.ids : RONG;
  // Hộp xem lại các lô đang chọn trước khi xếp theo gợi ý (mỗi lô một kệ): `phien` đổi mỗi lần mở
  const [xemLai, setXemLai] = useState({ phien: 0, mo: false, ids: [] });
  // Hộp xếp kệ: `phien` đổi mỗi lần mở (hộp dựng lại với lô mới), giữ nguyên khi đóng để Radix trả tiêu điểm
  const [hop, setHop] = useState({ phien: 0, mo: false, ds: [] });
  const [dangChayHop, setDangChayHop] = useState(false);
  const [loiHop, setLoiHop] = useState(null);
  const [lanTaiKe, setLanTaiKe] = useState(0);
  // Sau khi xếp, dòng (và nút vừa bấm) biến mất: đưa tiêu điểm về bảng để người dùng bàn phím không mất chỗ
  const bangRef = useRef(null);

  const theoChungTu = useMemo(() => locHangChuaCoKe(duLieu, { phieuChuyen, phieuNhap }), [duLieu, phieuChuyen, phieuNhap]);
  const ds = useMemo(() => locHangChuaCoKe(theoChungTu, { tim, loc }), [theoChungTu, tim, loc]);
  const tong = tongChuaCoKe(theoChungTu);
  const choHoanKe = tongChoHoanKe(theoChungTu);
  const soXepNgay = theoChungTu.filter(xepNgayDuoc).length;
  // Thanh "Đã chọn" chỉ tính lô đang hiện và xếp được (lô bị tìm kiếm / bộ lọc ẩn đi không bị xếp ngoài ý muốn)
  const daChon = ds.filter((h) => chon.has(h.loHangId) && coTheXep(h));
  const daChonXepNgay = daChon.filter(xepNgayDuoc);
  const khoa = dangChayHop;

  useTaiLaiKhiQuayLai(
    () => {
      q.reload();
      qLenhCu.reload();
    },
    { bat: !q.loading && !hop.mo && !xemLai.mo && !khoa && !hopDongHet.mo && !dangDongHet && dangDongLenh == null, lanCuoi: q.capNhatLuc },
  );

  const doiChon = (ids, bat) =>
    setChonTheoKho((cu) => {
      const moi = new Set(cu.khoId === kho.khoId ? cu.ids : RONG);
      ids.forEach((id) => (bat ? moi.add(id) : moi.delete(id)));
      return { khoId: kho.khoId, ids: moi };
    });
  const boChon = () => setChonTheoKho({ khoId: kho.khoId, ids: RONG });

  /** Đổi kho đang xem: bỏ lọc chứng từ (chứng từ thuộc kho cũ). */
  const doiKho = (id) =>
    setParams(
      (cu) => {
        const moi = new URLSearchParams(cu);
        moi.set("khoId", String(id));
        moi.delete("phieuChuyen");
        moi.delete("phieuNhap");
        return moi;
      },
      { replace: true },
    );
  const boLocChungTu = () =>
    setParams(
      (cu) => {
        const moi = new URLSearchParams(cu);
        moi.delete("phieuChuyen");
        moi.delete("phieuNhap");
        return moi;
      },
      { replace: true },
    );

  /**
   * Gửi các phần xếp kệ (nhân viên kho đổi kho làm việc về kho đang xem trước, như mọi thao tác ghi theo kho). Đang lọc
   * theo phiếu nhập: máy chủ đóng lệnh giữ hàng khách trả của phiếu đó trước.
   */
  const ghi = async (phan) => {
    if (!laQtv && getKhoLamViecId() !== kho.khoId) setKhoLamViecId(kho.khoId);
    return tomTatKetQua(await xepKeNhieu(kho.khoId, phieuNhap != null ? phan.map((p) => ({ ...p, phieuNhapId: phieuNhap })) : phan));
  };

  /**
   * Sau một lượt xếp: gỡ lô đã xếp hết phần xếp được khỏi bảng ngay, báo kết quả theo lô, tải lại bảng và số đếm trên
   * menu. `maKeTheoId` (Map id → mã kệ, từ hộp xếp kệ): tên kệ không nằm trong gợi ý của lô.
   */
  const sauKhiXep = (kq, dsLo, maKeTheoId) => {
    const maLo = (id) => dsLo.find((h) => h.loHangId === id)?.maLo ?? "";
    const maKe = (id) =>
      maKeTheoId?.get(id) ?? dsLo.flatMap((h) => [h.keGoiY, ...(h.keLienQuan ?? [])]).find((k) => k?.id === id)?.ma ?? t("kệ đã chọn");
    const daXepTheoLo = new Map();
    kq.daXep.forEach((p) => daXepTheoLo.set(p.loHangId, (daXepTheoLo.get(p.loHangId) ?? 0) + p.soLuong));
    const xepHet = new Set(dsLo.filter((h) => (daXepTheoLo.get(h.loHangId) ?? 0) >= h.chuaCoKe).map((h) => h.loHangId));
    if (xepHet.size) q.setData((cu) => (Array.isArray(cu) ? cu.filter((h) => !xepHet.has(h.loHangId)) : cu));
    if (daXepTheoLo.size) doiChon([...daXepTheoLo.keys()], false);
    if (kq.daXep.length) {
      toast.success(kq.soLoDaXep === 1 ? t("Đã xếp lô {{maLo}} lên kệ", { maLo: maLo(kq.daXep[0].loHangId) }) : t("Đã xếp {{soLo}} lô lên kệ", { count: kq.soLoDaXep, soLo: soVN(kq.soLoDaXep) }), {
        description: t("{{soSanPham}} sản phẩm · {{chiTiet}}", { count: Number(kq.soSanPham) || 0, soSanPham: soVN(kq.soSanPham), chiTiet: cauTheoLo(kq.daXep, maLo, maKe) }),
      });
    }
    if (kq.loi.length) {
      const loLoi = gomTheoLo(kq.loi);
      toast.error(loLoi.length === 1 ? t("Chưa xếp được lô {{maLo}}", { maLo: maLo(loLoi[0].loHangId) }) : t("{{soLo}} lô chưa xếp được", { count: loLoi.length, soLo: soVN(loLoi.length) }), {
        description: loLoi.slice(0, 2).map((l) => `${maLo(l.loHangId)}: ${l.loi.join(" ")}`).join(" · "),
      });
    }
    // Xếp lô có hàng chờ hoàn kệ đóng / bớt lệnh: khối lệnh cũ tải lại cùng bảng
    q.reload();
    qLenhCu.reload();
    taiLaiSoHangChuaCoKe();
    if (!document.activeElement || document.activeElement === document.body) bangRef.current?.focus();
  };

  /**
   * Thanh "Đã chọn" > "Xếp N lô theo gợi ý": mở hộp liệt kê từng lô và kệ sẽ vào (để sau, đổi kệ được), bấm nút trong
   * hộp mới ghi. Không ghi thẳng: mỗi lô một kệ khác nhau, người kho cần thấy hết trước khi xác nhận đã cất đúng chỗ.
   */
  const moXemLai = (dsLo) => {
    if (!dsLo.length || khoa) return;
    setXemLai((cu) => ({ phien: cu.phien + 1, mo: true, ids: dsLo.map((h) => h.loHangId) }));
  };
  const dongXemLai = () => {
    setXemLai((cu) => ({ ...cu, mo: false }));
    q.reload();
    qLenhCu.reload();
  };
  /** Phần xếp từ hộp xem lại: gắn cờ hoàn kệ theo lô như mọi lần xếp ở màn này. */
  const ghiTuXemLai = (phan) => ghi(phan.map((p) => ({ ...p, hoanKe: laHoanKe(theoChungTu.find((h) => h.loHangId === p.loHangId)) })));
  /** Một lượt trong hộp xem lại ghi được: bỏ chọn các lô đó, tải lại bảng. */
  const sauXemLai = (kq) => {
    doiChon([...new Set(kq.daXep.map((p) => p.loHangId))], false);
    q.reload();
    qLenhCu.reload();
  };

  const moHop = (dsLo) => {
    const xepDuoc = dsLo.filter(coTheXep);
    if (!xepDuoc.length) return;
    setLoiHop(null);
    setHop((cu) => ({ phien: cu.phien + 1, mo: true, ds: xepDuoc }));
  };
  const dongHop = () => setHop((cu) => ({ ...cu, mo: false }));
  // Lô trong hộp lấy theo dữ liệu mới nhất: sau lần xếp bị từ chối bảng tải lại, hộp thấy số chưa có kệ / chờ nhặt mới
  // (đang lọc theo chứng từ: phần của chứng từ đó)
  const loTrongHop = useMemo(
    () => hop.ds.map((h) => theoChungTu.find((x) => x.loHangId === h.loHangId) ?? h),
    [hop.ds, theoChungTu],
  );
  const xepTuHop = async (phan, maKeTheoId) => {
    setLoiHop(null);
    setDangChayHop(true);
    try {
      const kq = await ghi(phan.map((p) => ({ ...p, hoanKe: laHoanKe(loTrongHop.find((h) => h.loHangId === p.loHangId)) })));
      if (!kq.daXep.length) {
        // Không phần nào ghi được: giữ hộp để người dùng đổi kệ / số; tải lại bảng và sơ đồ kệ (sức chứa có thể đã đổi)
        setLoiHop(gomTheoLo(kq.loi).flatMap((l) => l.loi).join(" ") || t("Chưa xếp được lên kệ"));
        setLanTaiKe((n) => n + 1);
        q.reload();
        return;
      }
      dongHop();
      sauKhiXep(kq, hop.ds, maKeTheoId);
    } catch (error) {
      setLoiHop(getApiErrorMessage(error, t("Chưa xếp được lên kệ. Thử lại sau giây lát.")));
    } finally {
      setDangChayHop(false);
    }
  };

  /** Đóng một lệnh hoàn kệ cũ chưa rõ lô sau khi người kho đã cất hàng về kệ (sổ kệ không đổi). */
  const dongLenhCu = async (lenh) => {
    if (dangDongLenh != null) return;
    setDangDongLenh(lenh.id);
    try {
      if (!laQtv && getKhoLamViecId() !== kho.khoId) setKhoLamViecId(kho.khoId);
      await nhatHangService.xacNhanHoanKe(lenh.id);
      toast.success(lenh.maSku ? t("Đã ghi nhận hàng đã cất {{maSku}}", { maSku: lenh.maSku }) : t("Đã ghi nhận hàng đã cất"));
    } catch (error) {
      toast.error(t("Chưa ghi nhận được hàng đã cất"), { description: getApiErrorMessage(error, t("Lỗi kết nối. Thử lại sau giây lát.")) });
    } finally {
      setDangDongLenh(null);
      qLenhCu.reload();
      // Lệnh có lô vừa bớt phần lệch: số chờ hoàn kệ của lô trong bảng đổi theo
      if (lenh.loHangId != null) q.reload();
      // Dòng (và nút vừa bấm) biến mất: đưa tiêu điểm về bảng như sau khi xếp kệ
      if (!document.activeElement || document.activeElement === document.body) bangRef.current?.focus();
    }
  };

  /**
   * Xác nhận đã cất cả khối (hộp xác nhận): gọi lần lượt từng lệnh, mỗi lệnh một giao dịch như bấm từng dòng; dòng máy chủ
   * từ chối (vd. lô vừa được xếp kệ ở nơi khác) thì bỏ qua và báo số dòng chưa ghi nhận cùng lỗi đầu tiên.
   */
  const dongHetLenhCu = async () => {
    if (dangDongHet || dangDongLenh != null) return;
    const ds = hopDongHet.ds;
    setDangDongHet(true);
    let soSpXong = 0;
    let soLoi = 0;
    let loiDau = null;
    try {
      if (!laQtv && getKhoLamViecId() !== kho.khoId) setKhoLamViecId(kho.khoId);
      for (const l of ds) {
        try {
          await nhatHangService.xacNhanHoanKe(l.id);
          soSpXong += soCuaDong(l);
        } catch (error) {
          soLoi += 1;
          loiDau = loiDau ?? error;
        }
      }
    } finally {
      setDangDongHet(false);
      setHopDongHet((h) => ({ ...h, mo: false }));
      qLenhCu.reload();
      if (ds.some((l) => l.loHangId != null)) q.reload();
      if (!document.activeElement || document.activeElement === document.body) bangRef.current?.focus();
    }
    if (soLoi === 0) {
      toast.success(t("Đã ghi nhận đã cất {{soSp}} sản phẩm", { count: soSpXong, soSp: soVN(soSpXong) }));
    } else {
      toast.error(t("Còn {{soDong}} dòng chưa ghi nhận được", { count: soLoi, soDong: soVN(soLoi) }), {
        description: getApiErrorMessage(loiDau, t("Lỗi kết nối. Thử lại sau giây lát.")),
      });
    }
  };
  const spHopDongHet = tongSpLenh(hopDongHet.ds);
  const hopDongHetCoLo = hopDongHet.ds.some((l) => l.loHangId != null);

  // Lọc theo chứng từ: nguon của lô đã đổi sang phiếu nhập của chứng từ đang lọc (locHangChuaCoKe)
  const maChungTu = phieuChuyen
    ? theoChungTu.find((h) => h.nguon?.phieuChuyenId === phieuChuyen)?.nguon?.soPhieuChuyen
    : phieuNhap
      ? theoChungTu.find((h) => h.nguon?.phieuNhapId === phieuNhap)?.nguon?.soPhieuNhap
        // Phiếu chỉ còn hàng giữ lệch (không còn trong bảng): lấy số phiếu ở khối lệnh cũ
        ?? lenhCuHien.find((l) => l.soPhieuNhap)?.soPhieuNhap
      : null;
  const locChungTu = phieuChuyen != null || phieuNhap != null;
  // Về chứng từ: lùi lịch sử nếu vừa từ chứng từ sang, mở thẳng bằng đường dẫn thì mở chứng từ
  const quayLaiChungTu = useQuayLai(phieuChuyen ? `/transfer-tickets/${phieuChuyen}` : `/goods-receipts/${phieuNhap}`);
  const veChungTu = locChungTu ? quayLaiChungTu : null;

  const khongCoKho = !kho.dangTai && !kho.loi && !kho.dsKho.length;
  const veDot = dotVe ? () => navigate(`/stock-take/${dotVe}`) : null;
  const dangTai = kho.dangTai || (q.loading && !q.dungKhoa);

  const thanBang = dangTai ? (
    <LoadingState rows={5} label={t("Đang tải hàng chưa có kệ")} />
  ) : q.error && !duLieu ? (
    <ErrorState description={t("Không tải được: {{error}}.", { error: getApiErrorMessage(q.error, t("lỗi kết nối")) })} onRetry={q.reload} />
  ) : !theoChungTu.length && khoChuaCoKe ? (
    <EmptyState
      icon={MapIcon}
      title={t("Kho chưa khai báo kệ nào")}
      description={t("Kho này chưa quản lý vị trí kệ nên không có hàng nào cần xếp. Muốn quản lý kệ, thêm kệ ở Vị trí kệ; tồn hiện có sẽ hiện ở đây để xếp.")}
      action={
        <Button variant="outline" onClick={() => navigate("/warehouse/locations")} className={NUT_VIEN}>
          <MapIcon className="size-4" />
          {t("Vị trí kệ")}
        </Button>
      }
    />
  ) : !theoChungTu.length ? (
    <EmptyState
      icon={CircleCheck}
      title={
        locChungTu
          ? (lenhCuHien.length ? t("Không còn hàng của phiếu để xếp kệ") : t("Hàng của chứng từ này đã lên kệ hết"))
          : t("Mọi hàng trong kho đã có kệ")
      }
      description={
        locChungTu
          ? (lenhCuHien.length ? t("Phần hàng đang giữ ở khối phía trên cần xác nhận đã cất.") : t("Xem cả kho để xếp hàng của các chứng từ khác."))
          : lenhCu.length
            ? (veDot ? t("Còn lệnh ở khối phía trên cần xác nhận đã cất trước khi bắt đầu đợt kiểm kê.") : t("Người nhặt hàng thấy đủ chỗ lấy."))
            : veDot
              ? t("Sổ kệ khớp tồn lô. Quay lại đợt kiểm kê để bắt đầu.")
              : t("Người nhặt hàng thấy đủ chỗ lấy; kiểm kê toàn kho, theo danh mục bắt đầu được.")
      }
      action={
        locChungTu ? (
          <Button variant="outline" onClick={boLocChungTu} className={NUT_VIEN}>
            {t("Xem cả kho")}
          </Button>
        ) : veDot ? (
          <Button onClick={veDot} className="gap-2 bg-bo-primary text-white hover:bg-bo-primary-hover">
            <ArrowLeft className="size-4" />
            {t("Về đợt kiểm kê")}
          </Button>
        ) : undefined
      }
    />
  ) : !ds.length ? (
    <EmptyState
      icon={Search}
      title={tim.trim() ? t("Không có lô nào khớp “{{tuKhoa}}”", { tuKhoa: tim.trim() }) : t("Không có lô nào trong mục này")}
      description={tim.trim() ? t("Thử mã lô, SKU hoặc tên sản phẩm khác.") : t("Chọn Tất cả để xem mọi lô chưa có kệ.")}
      action={
        <Button
          variant="outline"
          onClick={() => {
            setTim("");
            setLoc("tat-ca");
          }}
          className={NUT_VIEN}
        >
          {t("Xóa bộ lọc")}
        </Button>
      }
    />
  ) : (
    <div ref={bangRef} tabIndex={-1} aria-label={t("Danh sách hàng chưa có kệ")} className="outline-none">
      <BangHangChuaCoKe
        ds={ds}
        nhom={nhom}
        chon={chon}
        onDoiChon={doiChon}
        khoa={khoa}
        onMoHop={moHop}
      />
    </div>
  );

  const thanhChon = daChon.length ? (
    <div className="flex flex-wrap items-center gap-x-4 gap-y-2">
      <span className="text-[13px] tabular-nums text-bo-foreground">
        <b className="font-semibold">{t("Đã chọn {{soLo}} lô", { count: daChon.length, soLo: soVN(daChon.length) })}</b>
        <span className="text-bo-muted"> · {t("{{soSp}} sản phẩm xếp được", { count: daChon.reduce((s, h) => s + soXepDuoc(h), 0), soSp: soVN(daChon.reduce((s, h) => s + soXepDuoc(h), 0)) })}</span>
      </span>
      <NutChu onClick={boChon}>{t("Bỏ chọn")}</NutChu>
      <span className="ml-auto flex flex-wrap items-center gap-2">
        {daChonXepNgay.length && daChonXepNgay.length < daChon.length ? (
          <span className="text-xs text-bo-muted">{t("{{soLo}} lô cần chọn kệ sẽ để lại", { count: daChon.length - daChonXepNgay.length, soLo: soVN(daChon.length - daChonXepNgay.length) })}</span>
        ) : null}
        <Button variant="outline" size="sm" onClick={() => moHop(daChon)} disabled={khoa} className={NUT_VIEN_NHO}>
          <PackageOpen className="size-3.5" />
          {t("Chọn một kệ cho {{soLo}} lô", { count: daChon.length, soLo: soVN(daChon.length) })}
        </Button>
        {daChonXepNgay.length ? (
          <Button size="sm" onClick={() => moXemLai(daChon)} disabled={khoa} className="h-8 gap-1.5 bg-bo-primary text-[13px] text-white hover:bg-bo-primary-hover">
            <MapPinCheck className="size-3.5" />
            {t("Xếp {{soLo}} lô theo gợi ý", { count: daChonXepNgay.length, soLo: soVN(daChonXepNgay.length) })}
          </Button>
        ) : null}
      </span>
    </div>
  ) : null;

  return (
    <PageContainer fill className="space-y-4">
      <ListPageHeader
        title={t("Hàng chưa có kệ")}
        actions={
          <>
            {veChungTu ? (
              <Button variant="outline" onClick={veChungTu} className={NUT_VIEN}>
                <ArrowLeft className="size-4" />
                {phieuChuyen ? t("Về phiếu chuyển") : t("Về phiếu nhập")}
              </Button>
            ) : null}
            <Button variant="outline" onClick={() => navigate("/warehouse/locations")} className={NUT_VIEN}>
              <MapIcon className="size-4" />
              {t("Vị trí kệ")}
            </Button>
          </>
        }
      />

      {kho.loi ? (
        <div className="rounded-lg border border-bo-border bg-bo-surface">
          <ErrorState
            title={t("Không tải được danh sách kho")}
            description={t("{{loi}}. Thử lại sau giây lát.", { loi: getApiErrorMessage(kho.loi, t("Lỗi kết nối")) })}
            onRetry={kho.taiLai}
          />
        </div>
      ) : khongCoKho ? (
        <div className="rounded-lg border border-bo-border bg-bo-surface">
          <EmptyState
            icon={Warehouse}
            title={laQtv ? t("Chưa có kho giao dịch nào") : t("Bạn chưa được phân kho nào")}
            description={laQtv ? t("Tạo kho trước rồi quay lại để xếp hàng lên kệ.") : t("Nhờ quản trị viên phân kho để xem hàng chưa có kệ.")}
          />
        </div>
      ) : (
        <>
          {!phieuChuyen ? (
            <LenhHoanKeCu
              ds={lenhCuHien}
              dangDong={dangDongLenh}
              dangDongHet={dangDongHet}
              onDong={dongLenhCu}
              onDongHet={() => setHopDongHet({ mo: true, ds: lenhCuHien })}
              onMoPhieu={(id) => navigate(`/goods-issues/pick-lists/${id}`)}
              onMoPhieuNhap={(id) => navigate(`/goods-receipts/${id}`)}
            />
          ) : null}
          <HopXacNhanChungTu
            mo={hopDongHet.mo}
            onDoiMo={(m) => !m && !dangDongHet && setHopDongHet((h) => ({ ...h, mo: false }))}
            tieuDe={t("Xác nhận đã cất {{soSp}} sản phẩm?", { count: spHopDongHet, soSp: soVN(spHopDongHet) })}
            moTa={
              t("Chỉ bấm khi hàng đã nằm trên kệ. Lời nhắc của {{soDong}} dòng sẽ tắt, tồn kho không đổi.", {
                count: hopDongHet.ds.length,
                soDong: soVN(hopDongHet.ds.length),
              })
              + (hopDongHetCoLo ? ` ${t("Hàng đang giữ của các dòng có lô sẽ bán lại được.")}` : "")
            }
            nhanXacNhan={t("Xác nhận đã cất tất cả")}
            dangChay={dangDongHet}
            onXacNhan={dongHetLenhCu}
          />
          {choHoanKe.soLuong > 0 ? (
            <DongThongBao tone="warn">
              {/* Lọc theo phiếu nhập: hàng chờ hoàn kệ còn lại chỉ là hàng khách trả của chính phiếu (locHangChuaCoKe) */}
              {phieuNhap != null
                ? t("{{soSp}} sản phẩm khách trả của phiếu này đang giữ, chưa bán được.", { count: choHoanKe.soLuong, soSp: soVN(choHoanKe.soLuong) })
                : t("{{soSp}} sản phẩm chờ hoàn kệ: hàng khách trả, hoặc hàng đã nhặt cho đơn hoặc phiếu chuyển bị hủy. Hàng này chưa bán được.", {
                  count: choHoanKe.soLuong,
                  soSp: soVN(choHoanKe.soLuong),
                })}{" "}
              <span className="text-bo-muted">{t("Xếp lên kệ để bán lại.")}</span>
            </DongThongBao>
          ) : null}
          {/* Toàn bộ là hàng chờ hoàn kệ: dải trên đã nói đủ, không thêm dải "chưa ghi ở kệ nào" */}
          {theoChungTu.length && (veDot || tong.soLuong > choHoanKe.soLuong) ? (
            veDot ? (
              <DongThongBao tone="warn" actions={<NutChu onClick={veDot}>{t("Về đợt kiểm kê")}</NutChu>}>
                {t("Đợt kiểm kê chưa bắt đầu được vì còn hàng chưa có kệ. Xếp hết các lô dưới đây rồi quay lại đợt.")}{" "}
                <span className="text-bo-muted">{t("Chỉ ghi sổ kệ, tồn kho không đổi.")}</span>
              </DongThongBao>
            ) : (
              <DongThongBao tone="info">
                {t("Hàng đã vào kho nhưng chưa ghi ở kệ nào: người nhặt hàng không thấy chỗ lấy, kiểm kê toàn kho chưa bắt đầu được.")}{" "}
                <span className="text-bo-muted">{t("Xếp kệ chỉ ghi sổ kệ, tồn kho không đổi.")}</span>
              </DongThongBao>
            )
          ) : null}

          <TableShell
            fill
            footer={thanhChon}
            toolbar={
              <div className="grid gap-3 border-b border-bo-border px-4 py-3">
                <div className="flex flex-wrap items-center gap-3">
                  {kho.dsKho.length ? (
                    <ChonKhoKiemKe dsKho={kho.dsKho} value={kho.khoId} onChange={doiKho} nhan={t("Đang xem kho")} hienNhan className="w-full sm:w-auto sm:min-w-[280px] sm:max-w-[420px]" />
                  ) : null}
                  <SearchInput
                    label={t("Tìm lô")}
                    placeholder={t("Mã lô, SKU, tên sản phẩm")}
                    value={tim}
                    onChange={(e) => setTim(e.target.value)}
                    onClear={() => setTim("")}
                    className="sm:w-[300px]"
                  />
                  {locChungTu ? (
                    <span className="inline-flex h-8 items-center gap-1.5 rounded-full border border-blue-200 bg-bo-primary-soft pl-3 pr-1 text-[13px] font-medium text-bo-primary-strong">
                      {phieuChuyen ? t("Phiếu chuyển") : t("Phiếu nhập")} <span className="font-mono">{maChungTu ?? `#${phieuChuyen ?? phieuNhap}`}</span>
                      <button
                        type="button"
                        onClick={boLocChungTu}
                        aria-label={t("Bỏ lọc chứng từ, xem cả kho")}
                        className="grid size-6 place-items-center rounded-full hover:bg-white/70"
                      >
                        <X className="size-3.5" />
                      </button>
                    </span>
                  ) : null}
                  <span className="flex items-center gap-2 lg:ml-auto">
                    <span className="text-xs text-bo-muted">{t("Xem")}</span>
                    <NutPhanDoan
                      nhan={t("Cách xem")}
                      value={nhom}
                      onChange={setNhom}
                      luaChon={[
                        { value: "phieu", label: t("Theo chứng từ") },
                        { value: "lo", label: t("Từng lô") },
                      ]}
                    />
                  </span>
                </div>
                {theoChungTu.length ? (
                  <div className="flex flex-wrap items-center justify-between gap-3">
                    <NutPhanDoan
                      nhan={t("Lọc lô")}
                      value={loc}
                      onChange={setLoc}
                      luaChon={[
                        { value: "tat-ca", label: t("Tất cả"), count: tong.soLo },
                        { value: "ngay", label: t("Xếp ngay được"), count: soXepNgay },
                        { value: "chon", label: t("Cần chọn kệ"), count: tong.soLo - soXepNgay },
                      ]}
                    />
                    <span className="text-[13px] tabular-nums text-bo-muted">
                      {t("{{soLo}} lô ·", { count: tong.soLo, soLo: soVN(tong.soLo) })} <b className="font-semibold text-bo-foreground">{soVN(tong.soLuong)}</b> {t("sản phẩm chưa có kệ")}
                    </span>
                  </div>
                ) : null}
              </div>
            }
          >
            {thanBang}
          </TableShell>
        </>
      )}

      {xemLai.mo ? (
        <HopXepKeChungTu
          key={xemLai.phien}
          mo
          kho={{ id: kho.khoId, ten: tenKhoDangXem }}
          phieuChuyenId={phieuChuyen}
          phieuNhapId={phieuNhap}
          loHangIds={xemLai.ids}
          tieuDe={t("Xếp {{soLo}} lô đã chọn lên kệ", { count: xemLai.ids.length, soLo: soVN(xemLai.ids.length) })}
          ghiPhan={ghiTuXemLai}
          onDaXep={sauXemLai}
          onDong={dongXemLai}
        />
      ) : null}

      <HopXepKe
        key={hop.phien}
        mo={hop.mo}
        dsLo={loTrongHop}
        khoId={kho.khoId}
        dangChay={dangChayHop}
        loi={loiHop}
        lanTaiKe={lanTaiKe}
        onDoiMo={(m) => !m && !dangChayHop && dongHop()}
        onSua={() => setLoiHop(null)}
        onXep={xepTuHop}
      />
    </PageContainer>
  );
}
