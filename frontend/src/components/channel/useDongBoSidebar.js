import { useCallback, useEffect, useMemo, useRef, useState, useSyncExternalStore } from "react";
import { toast } from "@/lib/thongBaoNhanh";
import { kenhBanHangService } from "@/services/kenhBanHangService";
import { getApiErrorMessage } from "@/utils/apiError";
import { getCurrentUserId } from "@/utils/roles";
import { ghiBoNho, docBoNho, maBoNhoKenh, ngheBoNho } from "@/components/channel/boNhoDongBo";
import { DB_TRANG_THAI } from "@/components/channel/tienDoDongBo";
import { t } from "@/i18n";

const CHU_KY_POLL_SIDEBAR_MS = 2000;

/**
 * Điều phối các nút đồng bộ nhanh trên Sidebar (chỉ bật cho quản trị viên):
 * - Đồng bộ tổng tất cả sàn qua POST /dong-bo-tat-ca (HTTP 202 không chặn).
 * - Đồng bộ từng sàn qua POST /{maKenh}/dong-bo-ngay dùng chung API và bộ nhớ `boNhoDongBo`
 *   với nút Đồng bộ ngay lớn trong từng trang kênh.
 */
export default function useDongBoSidebar({ enabled = false, kenhDaKetNoi = [], onXong } = {}) {
  const userId = useMemo(() => getCurrentUserId(), []);
  const danhSachKenh = useMemo(
    () => (Array.isArray(kenhDaKetNoi) ? kenhDaKetNoi.map((m) => String(m || "").trim().toUpperCase()).filter(Boolean) : []),
    [kenhDaKetNoi],
  );
  const [dangDongBoTatCa, setDangDongBoTatCa] = useState(false);
  const pollTimerRef = useRef(null);
  const pollTatCaRef = useRef(null);
  const dangDongBoTatCaRef = useRef(false);
  const theoDoiTatCaRef = useRef(false);
  const onXongRef = useRef(onXong);
  useEffect(() => {
    onXongRef.current = onXong;
  }, [onXong]);

  const dangChayChuoi = useSyncExternalStore(
    useCallback(
      (onChange) => {
        if (!enabled || danhSachKenh.length === 0) return () => {};
        const unsubs = danhSachKenh.map((ma) => ngheBoNho(maBoNhoKenh(ma, userId), onChange));
        return () => unsubs.forEach((u) => u());
      },
      [enabled, danhSachKenh, userId],
    ),
    () =>
      danhSachKenh
        .filter((ma) => docBoNho(maBoNhoKenh(ma, userId))?.phien?.trangThai === DB_TRANG_THAI.DANG_CHAY)
        .join(","),
    () => "",
  );

  const dangChayTheoKenh = useMemo(() => {
    const map = {};
    if (dangChayChuoi) {
      for (const ma of dangChayChuoi.split(",")) map[ma] = true;
    }
    return map;
  }, [dangChayChuoi]);

  const dungPoll = useCallback(() => {
    if (pollTimerRef.current) {
      clearTimeout(pollTimerRef.current);
      pollTimerRef.current = null;
    }
  }, []);

  useEffect(() => () => dungPoll(), [dungPoll]);

  const napPhienVaoBoNho = useCallback(
    (phienTheoKenh) => {
      if (!phienTheoKenh || typeof phienTheoKenh !== "object") return;
      for (const [ma, phien] of Object.entries(phienTheoKenh)) {
        if (!ma || !phien?.maPhien) continue;
        const capNhat = phien.trangThai === DB_TRANG_THAI.DANG_CHAY ? { phien, theoDoi: phien.maPhien } : { phien };
        ghiBoNho(maBoNhoKenh(ma, userId), capNhat);
      }
    },
    [userId],
  );

  const pollTatCa = useCallback(async () => {
    try {
      const snap = await kenhBanHangService.layTrangThaiDongBoTatCa();
      napPhienVaoBoNho(snap?.phienTheoKenh);
      if (snap?.dangChay) {
        pollTimerRef.current = setTimeout(() => void pollTatCaRef.current?.(), CHU_KY_POLL_SIDEBAR_MS);
        return;
      }
      dangDongBoTatCaRef.current = false;
      setDangDongBoTatCa(false);
      if (theoDoiTatCaRef.current) {
        theoDoiTatCaRef.current = false;
        if ((snap?.kenhLoi ?? 0) > 0) {
          toast.warning(
            t("Đã đồng bộ xong tất cả kênh ({{xong}} xong, {{loi}} gặp lỗi).", {
              xong: snap?.kenhXong ?? 0,
              loi: snap?.kenhLoi ?? 0,
            }),
          );
        } else if ((snap?.kenhXong ?? 0) > 0) {
          toast.success(
            t("Đã đồng bộ xong tất cả {{count}} kênh bán hàng.", { count: snap.kenhXong }),
          );
        }
        onXongRef.current?.(snap);
      }
    } catch {
      dangDongBoTatCaRef.current = false;
      setDangDongBoTatCa(false);
      theoDoiTatCaRef.current = false;
    }
  }, [napPhienVaoBoNho]);

  useEffect(() => {
    pollTatCaRef.current = pollTatCa;
  }, [pollTatCa]);

  const dongBoMotKenh = useCallback(
    async (maKenh, tenKenh) => {
      if (!enabled || !maKenh) return;
      const ma = String(maKenh).trim().toUpperCase();
      try {
        const phien = await kenhBanHangService.batDauDongBoNgay(ma);
        if (phien?.maPhien) {
          ghiBoNho(maBoNhoKenh(ma, userId), { phien, theoDoi: phien.maPhien });
        }
        toast.info(t("Đang đồng bộ {{ten}} ở chế độ nền.", { ten: tenKenh || ma }));
        dungPoll();
        pollTimerRef.current = setTimeout(pollTatCa, CHU_KY_POLL_SIDEBAR_MS);
      } catch (error) {
        toast.error(getApiErrorMessage(error, t("Không bắt đầu được đồng bộ")));
      }
    },
    [enabled, userId, dungPoll, pollTatCa],
  );

  const dongBoTatCa = useCallback(async () => {
    if (!enabled || dangDongBoTatCaRef.current) return;
    dangDongBoTatCaRef.current = true;
    setDangDongBoTatCa(true);
    try {
      const kq = await kenhBanHangService.dongBoTatCaKenh();
      napPhienVaoBoNho(kq?.phienTheoKenh);
      if ((kq?.tongKenh ?? 0) === 0) {
        dangDongBoTatCaRef.current = false;
        setDangDongBoTatCa(false);
        toast.warning(t("Không có gian hàng nào đang sẵn sàng để đồng bộ."));
        return;
      }
      if ((kq?.kenhBoQuaTamNgung?.length ?? 0) > 0) {
        toast.info(
          t("Đã bắt đầu đồng bộ {{chay}} kênh (bỏ qua {{boQua}} kênh đang tạm ngưng tự động).", {
            chay: kq.tongKenh,
            boQua: kq.kenhBoQuaTamNgung.length,
          }),
        );
      } else {
        toast.info(t("Đã bắt đầu đồng bộ tất cả {{count}} kênh bán hàng.", { count: kq.tongKenh }));
      }
      if (kq?.dangChay) {
        theoDoiTatCaRef.current = true;
        dungPoll();
        pollTimerRef.current = setTimeout(pollTatCa, CHU_KY_POLL_SIDEBAR_MS);
      } else {
        dangDongBoTatCaRef.current = false;
        setDangDongBoTatCa(false);
        onXongRef.current?.(kq);
      }
    } catch (error) {
      dangDongBoTatCaRef.current = false;
      setDangDongBoTatCa(false);
      toast.error(getApiErrorMessage(error, t("Không bắt đầu được đồng bộ")));
    }
  }, [enabled, napPhienVaoBoNho, dungPoll, pollTatCa]);

  return {
    dangChayTheoKenh,
    dangDongBoTatCa: dangDongBoTatCa || Object.values(dangChayTheoKenh).some(Boolean),
    dongBoMotKenh,
    dongBoTatCa,
  };
}
