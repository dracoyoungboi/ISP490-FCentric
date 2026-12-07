import { useCallback, useEffect, useMemo, useState } from "react";
import { toast } from "@/lib/thongBaoNhanh";
import { kenhBanHangService } from "@/services/kenhBanHangService";
import { getApiErrorMessage } from "@/utils/apiError";
import { getCurrentUserId } from "@/utils/roles";
import { formatNumber } from "@/utils/formatters";
import { docBoNho, ghiBoNho, maBoNhoKenh, ngheBoNho } from "./boNhoDongBo";
import { DB_TRANG_THAI } from "./tienDoDongBo";
import { t } from "@/i18n";

// Đợt "Đồng bộ tất cả" đang theo dõi, giữ trong tab để tải lại trang giữa chừng vẫn đếm tiếp được
const KHOA_LUU = "fc-dong-bo-tat-ca";
// Đợt lưu quá lâu (rời trang rồi quay lại sau) thì thôi, không báo kết quả muộn
const HAN_LUU_MS = 30 * 60 * 1000;
const CHU_KY_HOI_MS = 3000;
// Cùng câu với useDongBoNgay khi máy chủ khởi động lại giữa đợt
const LY_DO_MAT_THEO_DOI =
  t("Không còn theo dõi được đợt này vì máy chủ vừa khởi động lại. SKU đã đẩy vẫn được lưu, bấm Đồng bộ lại để chạy tiếp.");
const maKenh = (ma) => String(ma || "").trim().toUpperCase();

function docDotDaLuu(userId) {
  try {
    const dot = JSON.parse(sessionStorage.getItem(KHOA_LUU) || "null");
    const conHan = Date.now() - Number(dot?.batDauLuc || 0) < HAN_LUU_MS;
    return dot && dot.userId === userId && dot.phienTheoKenh && conHan ? dot : null;
  } catch {
    return null;
  }
}

function luuDot(dot) {
  try {
    if (dot) sessionStorage.setItem(KHOA_LUU, JSON.stringify(dot));
    else sessionStorage.removeItem(KHOA_LUU);
  } catch {
    // Trình duyệt chặn bộ nhớ phiên: vẫn chạy, chỉ là tải lại trang thì không đếm tiếp
  }
}

/**
 * Nút "Đồng bộ tất cả" ở trang Kênh bán hàng (chỉ quản trị viên).
 * - Bấm: POST /dong-bo-tat-ca (máy chủ chạy nền từng sàn, bỏ qua sàn đang tạm ngưng tự động), ghi đợt của từng sàn vào
 *   bộ nhớ `boNhoDongBo`; mỗi dòng sàn (useDongBoNgay) nghe bộ nhớ đó nên tự hỏi tiến độ và hiện ở cột Lần chạy gần nhất.
 * - Đếm số sàn đã xong chỉ theo các đợt của lần bấm này (mã đợt máy chủ trả về), không lẫn đợt một sàn tự chạy từ
 *   trang của sàn đó hay đợt cũ.
 * - Xong hết: một thông báo nói rõ sàn nào dừng giữa chừng, sàn nào còn SKU lỗi.
 * - Tải lại trang lúc đợt còn chạy: đọc lại đợt đã lưu trong tab, hỏi GET /dong-bo-ngay/tat-ca một lần để bắt nhịp.
 *
 * `tenTheoKenh`: { SHOPIFY: "Shopify", … } để ghi tên sàn trong thông báo.
 */
export default function useDongBoTatCa({ enabled = false, tenTheoKenh = {} } = {}) {
  const userId = useMemo(() => getCurrentUserId(), []);
  // Đợt đã lưu từ trước khi tải lại trang: `batLai` = chờ hỏi máy chủ một lần trước khi đếm
  const [dot, setDot] = useState(() => {
    const daLuu = enabled ? docDotDaLuu(userId) : null;
    return daLuu ? { ...daLuu, batLai: true } : null;
  });
  const [dangGui, setDangGui] = useState(false);
  const [, setNhip] = useState(0);
  const boNhoCua = useCallback((ma) => maBoNhoKenh(ma, userId), [userId]);

  const datDot = useCallback((moi) => {
    setDot(moi);
    luuDot(moi);
  }, []);

  // Nghe bộ nhớ của các sàn trong đợt: dòng sàn nhận tiến độ mới thì đếm lại
  const dsKenh = useMemo(() => Object.keys(dot?.phienTheoKenh ?? {}), [dot]);
  useEffect(() => {
    if (!dsKenh.length) return undefined;
    const thoi = dsKenh.map((ma) => ngheBoNho(boNhoCua(ma), () => setNhip((n) => n + 1)));
    return () => thoi.forEach((f) => f());
  }, [dsKenh, boNhoCua]);

  // Hỏi GET /dong-bo-ngay/tat-ca trong lúc đợt còn chạy:
  // - Tải lại trang giữa chừng (`batLai`): hỏi ngay, đợt nào máy chủ không còn giữ thì bỏ khỏi đợt; hỏi lỗi thì thôi
  //   theo dõi để nút không kẹt ở "Đang đồng bộ".
  // - Sau đó cứ 3 giây hỏi lại làm dự phòng: sàn không có dòng trên trang (không ai hỏi tiến độ riêng) vẫn được ghi kết
  //   quả vào bộ nhớ; đợt máy chủ không còn giữ (khởi động lại) ghi là lỗi để đợt kết thúc được.
  useEffect(() => {
    if (!enabled || !dot) return undefined;
    let boQua = false;
    const hoi = () =>
      kenhBanHangService.layTrangThaiDongBoTatCa().then(
        (snap) => {
          if (boQua) return;
          if (dot.batLai) {
            const conGiu = {};
            for (const [ma, maPhien] of Object.entries(dot.phienTheoKenh)) {
              const p = snap?.phienTheoKenh?.[ma];
              if (p?.maPhien !== maPhien) continue;
              conGiu[ma] = maPhien;
              ghiBoNho(boNhoCua(ma), p.trangThai === DB_TRANG_THAI.DANG_CHAY ? { phien: p, theoDoi: maPhien } : { phien: p });
            }
            datDot(Object.keys(conGiu).length ? { ...dot, phienTheoKenh: conGiu, batLai: false } : null);
            return;
          }
          const biThay = [];
          for (const [ma, maPhien] of Object.entries(dot.phienTheoKenh)) {
            const daCo = docBoNho(boNhoCua(ma)).phien;
            if (daCo?.maPhien === maPhien && daCo.trangThai !== DB_TRANG_THAI.DANG_CHAY) continue;
            const p = snap?.phienTheoKenh?.[ma];
            if (p?.maPhien === maPhien) {
              if (p.trangThai !== DB_TRANG_THAI.DANG_CHAY) ghiBoNho(boNhoCua(ma), { phien: p });
            } else if (p) {
              // Máy chủ chỉ giữ đợt gần nhất của mỗi sàn: đã có đợt mới hơn thì đợt của lần bấm này đã xong mà không
              // còn xem được kết quả; bỏ sàn đó khỏi phần đếm, không ghi nhầm là lỗi
              biThay.push(ma);
            } else {
              // Máy chủ không còn đợt nào của sàn (vừa khởi động lại): đợt kết thúc, ghi lỗi như nút Đồng bộ ngay
              ghiBoNho(boNhoCua(ma), { phien: { ...(daCo?.maPhien === maPhien ? daCo : { maKenh: ma, maPhien }), trangThai: DB_TRANG_THAI.LOI, loi: LY_DO_MAT_THEO_DOI, skuDangDay: null } });
            }
          }
          if (biThay.length) {
            const conLai = Object.fromEntries(Object.entries(dot.phienTheoKenh).filter(([ma]) => !biThay.includes(ma)));
            const conGi = Object.keys(conLai).length + Object.keys(dot.loiNgay ?? {}).length;
            datDot(conGi ? { ...dot, phienTheoKenh: conLai } : null);
          }
        },
        () => {
          if (!boQua && dot.batLai) datDot(null);
        },
      );
    if (dot.batLai) hoi();
    const hen = setInterval(hoi, CHU_KY_HOI_MS);
    return () => {
      boQua = true;
      clearInterval(hen);
    };
  }, [enabled, dot, boNhoCua, datDot]);

  // Kết quả từng sàn của đợt: null khi chưa có ảnh chụp đúng mã đợt (coi như còn chạy)
  const ketQuaTheoKenh = {};
  for (const [ma, maPhien] of Object.entries(dot?.phienTheoKenh ?? {})) {
    const p = docBoNho(boNhoCua(ma)).phien;
    ketQuaTheoKenh[ma] = p?.maPhien === maPhien ? p : null;
  }
  for (const [ma, loi] of Object.entries(dot?.loiNgay ?? {})) {
    ketQuaTheoKenh[ma] = { trangThai: DB_TRANG_THAI.LOI, loi };
  }
  const dsKetQua = Object.entries(ketQuaTheoKenh);
  const tong = dsKetQua.length;
  const soXong = dsKetQua.filter(([, p]) => p && p.trangThai !== DB_TRANG_THAI.DANG_CHAY).length;
  const xongHet = Boolean(dot) && !dot.batLai && tong > 0 && soXong === tong;

  useEffect(() => {
    if (!xongHet) return;
    const ten = (ma) => tenTheoKenh[ma] ?? ma;
    const loiNgay = dot?.loiNgay ?? {};
    // Sàn máy chủ không khởi chạy được (lỗi ngay khi bấm) tách riêng với sàn chạy rồi dừng giữa chừng
    const khongBatDau = dsKetQua.filter(([ma]) => ma in loiNgay).map(([ma]) => ten(ma));
    const loi = dsKetQua.filter(([ma, p]) => !(ma in loiNgay) && p.trangThai === DB_TRANG_THAI.LOI).map(([ma]) => ten(ma));
    const daDung = dsKetQua.filter(([, p]) => p.trangThai === DB_TRANG_THAI.DA_DUNG).map(([ma]) => ten(ma));
    const coLoiSku = dsKetQua
      .filter(([, p]) => p.trangThai === DB_TRANG_THAI.XONG && (Number(p.soLoi) || 0) + (Number(p.soLoiCapNhat) || 0) > 0)
      .map(([ma, p]) => {
        const soLoi = (Number(p.soLoi) || 0) + (Number(p.soLoiCapNhat) || 0);
        return t("{{ten}} có {{soLoi}} SKU lỗi", { ten: ten(ma), soLoi: formatNumber(soLoi), count: soLoi });
      });
    const chiTiet = [
      khongBatDau.length ? t("{{dsTen}} không bắt đầu được", { dsTen: khongBatDau.join(", ") }) : null,
      loi.length ? t("{{dsTen}} dừng giữa chừng", { dsTen: loi.join(", ") }) : null,
      daDung.length ? t("{{dsTen}} đã dừng", { dsTen: daDung.join(", ") }) : null,
      ...coLoiSku,
    ]
      .filter(Boolean)
      .join("; ");
    const hong = khongBatDau.length + loi.length + daDung.length;
    if (hong > 0) {
      const cau = t("Đồng bộ xong {{xong}}/{{tong}} kênh. {{chiTiet}}.", { xong: tong - hong, tong, chiTiet });
      if (loi.length || khongBatDau.length) toast.error(cau);
      else toast.warning(cau);
    } else if (coLoiSku.length) {
      toast.warning(t("Đã đồng bộ xong {{count}} kênh. {{chiTiet}}.", { count: tong, chiTiet }));
    } else {
      toast.success(t("Đã đồng bộ xong tất cả {{count}} kênh bán hàng.", { count: tong }));
    }
    datDot(null);
    // Chỉ chạy một lần khi đợt vừa xong hết
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [xongHet]);

  const batDau = useCallback(async () => {
    if (!enabled || dangGui || dot) return;
    setDangGui(true);
    try {
      const kq = await kenhBanHangService.dongBoTatCaKenh();
      const phienTheoKenh = {};
      const loiNgay = {};
      for (const [ma, p] of Object.entries(kq?.phienTheoKenh ?? {})) {
        const m = maKenh(ma);
        if (p?.maPhien) {
          phienTheoKenh[m] = p.maPhien;
          // Dòng sàn đang nghe bộ nhớ: nhận đợt đang chạy là tự hỏi tiến độ mỗi giây
          ghiBoNho(boNhoCua(m), p.trangThai === DB_TRANG_THAI.DANG_CHAY ? { phien: p, theoDoi: p.maPhien } : { phien: p });
        } else {
          loiNgay[m] = p?.loi ?? null;
        }
      }
      const soChay = Object.keys(phienTheoKenh).length + Object.keys(loiNgay).length;
      if (!soChay) {
        toast.warning(t("Không có gian hàng nào đang sẵn sàng để đồng bộ."));
        return;
      }
      const boQua = (kq?.kenhBoQuaTamNgung ?? []).map(maKenh);
      if (boQua.length) {
        toast.info(t("Đã bắt đầu đồng bộ {{chay}} kênh (bỏ qua {{boQua}} kênh đang tạm ngưng tự động).", { chay: soChay, boQua: boQua.length }));
      } else {
        toast.info(t("Đã bắt đầu đồng bộ tất cả {{count}} kênh bán hàng.", { count: soChay }));
      }
      datDot({ userId, phienTheoKenh, loiNgay, boQua, batDauLuc: Date.now() });
    } catch (error) {
      toast.error(getApiErrorMessage(error, t("Không bắt đầu được đồng bộ")));
    } finally {
      setDangGui(false);
    }
  }, [enabled, dangGui, dot, boNhoCua, userId, datDot]);

  return {
    dangGui,
    dangChay: Boolean(dot) && !xongHet,
    soXong,
    tong,
    /** Sàn bị bỏ qua trong đợt đang chạy vì đang tạm ngưng tự động */
    boQua: dot?.boQua ?? [],
    batDau,
  };
}
