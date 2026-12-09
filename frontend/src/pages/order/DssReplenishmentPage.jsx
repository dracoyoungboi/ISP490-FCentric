import { useCallback, useEffect, useMemo, useState } from "react";
import { useSearchParams } from "react-router-dom";
import { ArrowRight, PackageSearch, RefreshCw, SearchX, Settings2, ShoppingCart, Sparkles, TriangleAlert } from "lucide-react";
import PageContainer from "@/components/backoffice/PageContainer";
import PageHeader from "@/components/backoffice/PageHeader";
import EmptyState from "@/components/shared/EmptyState";
import ErrorState from "@/components/shared/ErrorState";
import ListToolbar from "@/components/shared/ListToolbar";
import LoadingState from "@/components/shared/LoadingState";
import SearchInput from "@/components/shared/SearchInput";
import StatusTabs from "@/components/shared/StatusTabs";
import TableShell from "@/components/shared/TableShell";
import { Button } from "@/components/ui/button";
import { DOC_COT_GOI_Y_NHAP, TAB_GOI_Y_NHAP } from "@/constants/goiYNhapHang";
import { VAI_TRO_TAO_YEU_CAU_NHAP } from "@/constants/vaiTroTheoNghiepVu";
import { t } from "@/i18n";
import { toast } from "@/lib/thongBaoNhanh";
import dssService from "@/services/dssService";
import { getApiErrorMessage } from "@/utils/apiError";
import { ROLES, hasAnyRole } from "@/utils/roles";
import { simulateDssItem } from "@/components/order/dss/dssFormula";
import BangGoiYNhap from "@/components/order/goi-y-nhap/BangGoiYNhap";
import HopCachTinh from "@/components/order/goi-y-nhap/HopCachTinh";
import HopTaoYeuCauNhap from "@/components/order/goi-y-nhap/HopTaoYeuCauNhap";
import { KhungGiaiThich, NutGiaiThichCot } from "@/components/order/goi-y-nhap/GiaiThichSo";
import {
  TAB, chonDuoc, chonSan, demTheoTab, docSoDat, homNayVn, khacCauHinh, locMa, sapXep, tomTat,
} from "@/components/order/goi-y-nhap/goiYNhap";
import { gioTinh, soVN } from "@/components/order/goi-y-nhap/dinhDang";

/** Đổi cách tính (PUT /config) và bấm Tính lại (POST /recalculate) ghi ngưỡng cảnh báo: QTV, QLK, NVMH. */
const VAI_TRO_SUA_CAU_HINH = [ROLES.QUAN_TRI_VIEN, ROLES.QUAN_LY_KHO, ROLES.NHAN_VIEN_MUA_HANG];

/**
 * Màn Gợi ý nhập hàng (/purchase-requests/dss), làm lại 09/12/2026 theo góp ý hội đồng: ẩn công thức kỹ thuật (chỉ
 * còn ở mục Công thức tính trong hộp Cách tính), chỉ báo trực quan mức gấp ở cột Tình trạng. Dùng chung API và cấu
 * hình với màn cũ (/purchase-requests/dss1). Số liệu do máy chủ tính mỗi lần mở trang (GET, không ghi gì); xem trước
 * cách tính mới tính trên trình duyệt bằng simulateDssItem, bấm Lưu mới ghi.
 */
export default function DssReplenishmentPage() {
  const coTheSua = hasAnyRole(VAI_TRO_SUA_CAU_HINH);
  const coTheTao = hasAnyRole(VAI_TRO_TAO_YEU_CAU_NHAP);
  const homNay = useMemo(() => homNayVn(), []);

  const [duLieu, setDuLieu] = useState(null);
  const [dangTai, setDangTai] = useState(true);
  const [loiTai, setLoiTai] = useState(null);
  const [dangTinh, setDangTinh] = useState(false);
  const [nhap, setNhap] = useState(null);
  const [tab, setTab] = useState(TAB.CAN_DAT);
  const [tuKhoa, setTuKhoa] = useState("");
  const [chon, setChon] = useState(() => new Set());
  const [soDat, setSoDat] = useState({});
  const [moCachTinh, setMoCachTinh] = useState(false);
  const [moCongThuc, setMoCongThuc] = useState(false);
  const [moTao, setMoTao] = useState(false);

  // giuNhap: Tính lại khi đang xem trước cách tính chưa lưu thì giữ bản nháp, không âm thầm bỏ
  const nhanKetQua = useCallback((payload, giuNhap = null) => {
    setDuLieu(payload);
    setNhap(giuNhap ? { ...giuNhap } : payload?.config ? { ...payload.config } : null);
    setChon(chonSan(payload?.items));
    setSoDat({});
  }, []);

  const taiLai = useCallback(async () => {
    setDangTai(true);
    setLoiTai(null);
    try {
      const res = await dssService.getRecommendations();
      nhanKetQua(res?.data?.data ?? null);
    } catch (err) {
      setLoiTai(err);
    } finally {
      setDangTai(false);
    }
  }, [nhanKetQua]);

  useEffect(() => {
    taiLai();
  }, [taiLai]);

  // ?cachTinh=1 (link "Xem cách tính" ở hộp Gợi ý cần nhập của màn Tạo yêu cầu): mở sẵn hộp Cách tính khi số liệu đã về,
  // rồi bỏ tham số để tải lại trang không mở lại
  const [thamSo, setThamSo] = useSearchParams();
  const moSanCachTinh = thamSo.get("cachTinh") === "1";
  useEffect(() => {
    if (!moSanCachTinh || !nhap) return;
    setMoCongThuc(false);
    setMoCachTinh(true);
    setThamSo((cu) => {
      const moi = new URLSearchParams(cu);
      moi.delete("cachTinh");
      return moi;
    }, { replace: true });
  }, [moSanCachTinh, nhap, setThamSo]);

  const cauHinhLuu = duLieu?.config ?? null;
  const dsKhoTong = useMemo(() => (duLieu?.includedWarehouses ?? []).filter((k) => k.laKhoTong), [duLieu]);
  const khoNeo = dsKhoTong[0]?.id ?? duLieu?.khoId ?? null;
  const soKho = duLieu?.includedWarehouseCount || duLieu?.includedWarehouses?.length || 0;
  const soNgayQuanSat = cauHinhLuu?.observationDaysN ?? 14;
  const xemTruoc = khacCauHinh(nhap, cauHinhLuu);

  // Xem trước cách tính chưa lưu: tính lại SS / ROP / Q trên trình duyệt (không gọi máy chủ)
  const items = useMemo(() => {
    const goc = duLieu?.items ?? [];
    return xemTruoc ? goc.map((it) => simulateDssItem(it, nhap)) : goc;
  }, [duLieu, nhap, xemTruoc]);

  const daSapXep = useMemo(() => sapXep(items), [items]);
  const dem = useMemo(() => demTheoTab(items), [items]);
  const tt = useMemo(() => tomTat(items), [items]);
  const hienThi = useMemo(() => locMa(daSapXep, tab, tuKhoa), [daSapXep, tab, tuKhoa]);
  const daChon = useMemo(() => daSapXep.filter((it) => chon.has(it.bienTheSanPhamId) && chonDuoc(it)), [daSapXep, chon]);
  const tongDaChon = daChon.reduce((s, it) => s + (docSoDat(soDat[it.bienTheSanPhamId] ?? String(it.suggestedOrderQty)).giaTri || 0), 0);
  const daChonCoYeuCau = daChon.filter((it) => it.openPrCode).length;

  const doiChon = (ids, bat) => setChon((cu) => {
    const moi = new Set(cu);
    for (const id of ids) {
      if (bat) moi.add(id);
      else moi.delete(id);
    }
    return moi;
  });

  async function tinhLai() {
    setDangTinh(true);
    try {
      const res = await dssService.recalculate(khoNeo);
      nhanKetQua(res?.data?.data ?? null, xemTruoc ? nhap : null);
      toast.success(t("Đã tính lại theo tồn và đơn mới nhất."));
    } catch (err) {
      toast.error(getApiErrorMessage(err, t("Không tính lại được gợi ý nhập hàng.")));
    } finally {
      setDangTinh(false);
    }
  }

  async function luuCachTinh() {
    if (!nhap) return;
    setDangTinh(true);
    try {
      const res = await dssService.updateConfig({ ...nhap, khoId: khoNeo, recalculateNow: true });
      nhanKetQua(res?.data?.data ?? null);
      setMoCachTinh(false);
      toast.success(t("Đã lưu cách tính và tính lại gợi ý."));
    } catch (err) {
      toast.error(getApiErrorMessage(err, t("Không lưu được cách tính gợi ý.")));
    } finally {
      setDangTinh(false);
    }
  }

  function moTaoYeuCau() {
    if (xemTruoc) {
      toast.error(t("Lưu hoặc hoàn tác cách tính đang xem trước rồi mới tạo yêu cầu nhập."));
      return;
    }
    const sai = daChon.find((it) => docSoDat(soDat[it.bienTheSanPhamId] ?? String(it.suggestedOrderQty)).loi);
    if (sai) {
      toast.error(t("Sửa ô Số đặt của {{sku}} trước khi tạo yêu cầu nhập.", { sku: sai.maSku }));
      return;
    }
    setMoTao(true);
  }

  const moHopCachTinh = (congThuc = false) => {
    setMoCongThuc(congThuc);
    setMoCachTinh(true);
  };

  const gio = gioTinh(duLieu?.calculatedAt);
  const tabs = TAB_GOI_Y_NHAP.map(({ ma, label }) => ({
    value: ma,
    label: t(label),
    count: dangTai || loiTai ? null : dem[ma],
    tone: ma === TAB.CAN_DAT && tt.gap > 0 ? "danger" : undefined,
  }));

  const giaiThichTrang = (
    <NutGiaiThichCot
      lon
      align="start"
      rong={460}
      nhan={t("Cách đọc màn này")}
      noiDung={(onDong) => (
        <KhungGiaiThich
          tieuDe={t("Cách đọc màn này")}
          moTa={t("Số liệu tính lại mỗi lần mở trang hoặc bấm Tính lại. Sức bán lấy {{n}} ngày gần nhất, tồn gộp {{k}} kho đang hoạt động, hàng đặt về Kho tổng. Bấm vào một số hoặc ô Số đặt để xem số đó tính ra sao.", { n: soNgayQuanSat, k: soKho })}
          onDong={onDong}
        >
          <dl className="mt-3 grid grid-cols-[104px_1fr] gap-x-3 gap-y-1.5 border-t border-bo-border pt-3 text-sm">
            {DOC_COT_GOI_Y_NHAP.map(({ cot: a, ngu, y: b }) => [
              <dt key={`a-${a}`} className="font-medium text-bo-heading">{t(a, { context: ngu })}</dt>,
              <dd key={`b-${a}`} className="text-bo-muted">{t(b)}</dd>,
            ])}
          </dl>
          <div className="mt-3 border-t border-bo-border pt-2.5">
            <button
              type="button"
              onClick={() => {
                onDong();
                moHopCachTinh(true);
              }}
              className="inline-flex cursor-pointer items-center gap-1 rounded-sm text-sm font-medium text-bo-primary hover:underline focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-bo-primary/30"
            >
              {t("Xem công thức tính")}
              <ArrowRight className="size-3.5" aria-hidden="true" />
            </button>
          </div>
        </KhungGiaiThich>
      )}
    />
  );

  const dongTomTat = (
    <div className="flex min-h-10 flex-wrap items-center gap-x-4 gap-y-1 border-b border-bo-border px-4 py-1.5 text-sm">
      {tab === TAB.CAN_DAT ? (
        <>
          {tt.gap > 0 ? (
            <>
              <span className="inline-flex items-center gap-1.5 font-medium text-red-700">
                <TriangleAlert className="size-4" aria-hidden="true" />
                {t("{{count}} mã có thể hết trước khi hàng về", { count: tt.gap })}
              </span>
              <span className="hidden h-4 w-px bg-bo-border sm:block" />
            </>
          ) : null}
          {tt.canDat > 0 ? (
            <span className="text-bo-muted">
              {t("Cần đặt {{count}} mã, tổng", { count: tt.canDat })}{" "}
              <b className="tabular-nums text-bo-heading">{t("{{n}} cái", { n: soVN(tt.tongGoiY) })}</b>
            </span>
          ) : (
            <span className="text-bo-muted">{t("Không mã nào cần đặt")}</span>
          )}
        </>
      ) : (
        <span className="text-bo-muted">
          {tab === TAB.CHUA_CAN
            ? t("{{count}} mã chưa cần đặt", { count: dem[TAB.CHUA_CAN] })
            : t("{{count}} mã bán chậm hoặc đang ngừng nhập", { count: dem[TAB.XA] })}
        </span>
      )}
      <span className="ml-auto inline-flex items-center gap-2 text-xs text-bo-muted">
        {gio ? (
          <span>
            {t("Số liệu lúc")} <b className="font-medium tabular-nums text-bo-foreground">{gio}</b>
          </span>
        ) : null}
        {coTheSua ? (
          <button
            type="button"
            onClick={tinhLai}
            disabled={dangTinh}
            title={t("Tính lại theo tồn và đơn mới nhất, đồng thời cập nhật cảnh báo tồn thấp")}
            className="inline-flex h-7 cursor-pointer items-center gap-1 rounded-md border border-bo-border bg-white px-2 text-xs font-medium text-bo-heading hover:bg-slate-50 disabled:cursor-default disabled:opacity-60"
          >
            <RefreshCw className={dangTinh ? "size-3.5 animate-spin" : "size-3.5"} aria-hidden="true" />
            {dangTinh ? t("Đang tính…") : t("Tính lại")}
          </button>
        ) : null}
      </span>
    </div>
  );

  let than;
  if (dangTai) {
    than = <LoadingState label={t("Đang tính gợi ý nhập hàng")} />;
  } else if (loiTai) {
    than = <ErrorState description={t("Không tải được gợi ý nhập hàng. Vui lòng thử lại.")} error={loiTai} onRetry={taiLai} />;
  } else if (!hienThi.length) {
    than = tuKhoa.trim() ? (
      <EmptyState
        icon={SearchX}
        title={t("Không có mã nào khớp từ khóa")}
        description={t("Thử tìm theo tên, mã sản phẩm hoặc SKU khác.")}
        action={<Button variant="outline" onClick={() => setTuKhoa("")} className="border-bo-border bg-bo-surface text-bo-foreground">{t("Xóa tìm kiếm")}</Button>}
      />
    ) : (
      <EmptyState
        icon={PackageSearch}
        title={tab === TAB.CAN_DAT ? t("Chưa mã nào cần đặt") : t("Không có mã nào ở mục này")}
        description={tab === TAB.CAN_DAT
          ? t("Tồn khả dụng của các mã còn trên điểm đặt hàng lại, hoặc mã chưa có sức bán. Số liệu tính lại mỗi lần mở trang hoặc bấm Tính lại.")
          : t("Số liệu tính lại mỗi lần mở trang hoặc bấm Tính lại.")}
      />
    );
  } else {
    than = (
      <BangGoiYNhap
        items={hienThi}
        cauHinh={nhap ?? cauHinhLuu}
        homNay={homNay}
        soNgayQuanSat={soNgayQuanSat}
        coTheChon={coTheTao}
        chon={chon}
        onChon={doiChon}
        soDat={soDat}
        onDoiSoDat={(id, v) => setSoDat((cu) => ({ ...cu, [id]: v }))}
      />
    );
  }

  return (
    <PageContainer fill className="space-y-4">
      <PageHeader
        title={t("Gợi ý nhập hàng")}
        giaiThich={giaiThichTrang}
        actions={
          <Button
            type="button"
            variant="outline"
            onClick={() => moHopCachTinh(false)}
            disabled={!nhap}
            className="gap-1.5 border-bo-border bg-white text-bo-heading hover:bg-slate-50"
          >
            <Settings2 className="size-4" aria-hidden="true" />
            {t("Cách tính")}
            {!coTheSua ? <span className="ml-0.5 text-xs font-normal text-bo-muted">· {t("chỉ xem")}</span> : null}
          </Button>
        }
      />

      {xemTruoc && !moCachTinh ? (
        <div role="status" className="flex flex-wrap items-center justify-between gap-2 rounded-lg border border-amber-200 bg-amber-50 px-4 py-2 text-sm text-amber-900">
          <span className="inline-flex items-center gap-1.5">
            <Sparkles className="size-4 shrink-0 text-amber-700" aria-hidden="true" />
            {t("Bảng đang xem trước cách tính mới, chưa lưu.")}
          </span>
          <span className="flex gap-2">
            <Button type="button" size="sm" variant="outline" onClick={() => setNhap({ ...cauHinhLuu })} className="border-amber-300 bg-white text-amber-900">
              {t("Hoàn tác")}
            </Button>
            <Button type="button" size="sm" onClick={() => moHopCachTinh(false)} className="bg-bo-primary text-white hover:bg-bo-primary-hover">
              {t("Mở Cách tính")}
            </Button>
          </span>
        </div>
      ) : null}

      <TableShell
        fill
        toolbar={
          <>
            <ListToolbar
              tabs={<StatusTabs label={t("Lọc gợi ý nhập hàng")} tabs={tabs} value={tab} onChange={setTab} />}
            >
              <SearchInput
                value={tuKhoa}
                onChange={(e) => setTuKhoa(e.target.value)}
                onClear={() => setTuKhoa("")}
                placeholder={t("Tên, mã sản phẩm hoặc SKU")}
                label={t("Tìm sản phẩm")}
                className="sm:w-72"
              />
            </ListToolbar>
            {!dangTai && !loiTai ? dongTomTat : null}
          </>
        }
        footer={
          coTheTao && !dangTai && !loiTai ? (
            <div className="flex flex-wrap items-center justify-between gap-3">
              <span className="text-sm text-bo-muted">
                {daChon.length ? (
                  <>
                    {t("Đã chọn")} <b className="text-bo-heading">{t("{{count}} mã", { count: daChon.length })}</b>
                    {" · "}
                    <b className="tabular-nums text-bo-heading">{t("{{n}} cái", { n: soVN(tongDaChon) })}</b>
                    {daChonCoYeuCau ? (
                      <span className="text-amber-700"> · {t("{{count}} mã đã có yêu cầu nhập đang xử lý", { count: daChonCoYeuCau })}</span>
                    ) : null}
                    {" · "}
                    <button type="button" onClick={() => setChon(new Set())} className="cursor-pointer text-bo-primary hover:underline">
                      {t("Bỏ chọn")}
                    </button>
                  </>
                ) : (
                  t("Chọn mã cần đặt để tạo yêu cầu nhập.")
                )}
              </span>
              <Button
                type="button"
                onClick={moTaoYeuCau}
                disabled={!daChon.length}
                className="gap-1.5 bg-bo-primary text-white hover:bg-bo-primary-hover"
              >
                <ShoppingCart className="size-4" aria-hidden="true" />
                {daChon.length ? t("Tạo yêu cầu nhập ({{n}})", { n: daChon.length }) : t("Tạo yêu cầu nhập")}
              </Button>
            </div>
          ) : null
        }
      >
        {than}
      </TableShell>

      <HopCachTinh
        open={moCachTinh}
        onOpenChange={setMoCachTinh}
        cauHinhLuu={cauHinhLuu}
        nhap={nhap}
        onDoiNhap={setNhap}
        coTheSua={coTheSua}
        dangLuu={dangTinh}
        onLuu={luuCachTinh}
        moCongThuc={moCongThuc}
      />

      {coTheTao ? (
        <HopTaoYeuCauNhap
          open={moTao}
          onOpenChange={setMoTao}
          dsMa={daChon}
          soDat={soDat}
          cauHinh={nhap ?? cauHinhLuu}
          dsKhoTong={dsKhoTong}
          homNay={homNay}
          onDaTao={(daTao) => (daTao?.id ? null : taiLai())}
        />
      ) : null}
    </PageContainer>
  );
}
