import { useEffect, useMemo, useSyncExternalStore } from "react";
import { getCurrentUserId } from "@/utils/roles";
import { batDau, chayNgay, dangKy, demDot, docTrangThai, khoiDong } from "./dongBoTatCa";

/** Trạng thái đợt Đồng bộ tất cả dùng chung (dongBoTatCa.js), vẽ lại mỗi khi đợt đổi. */
export function useTrangThaiDongBoTatCa() {
  return useSyncExternalStore(dangKy, docTrangThai, docTrangThai);
}

/**
 * Nút "Đồng bộ tất cả" ở trang Kênh bán hàng (chỉ quản trị viên). Đọc đợt dùng chung với nút ⟳ trên menu trái và khối
 * tiến độ góc dưới phải, nên bấm ở đâu thì chỗ khác cũng thấy đang chạy và kết quả chỉ báo một lần.
 * Bấm ở trang này thì gửi lệnh ngay (nút có chữ rõ ràng), xong báo một câu như trước; dòng từng sàn tự hiện tiến độ.
 */
export default function useDongBoTatCa({ enabled = false } = {}) {
  const userId = useMemo(() => getCurrentUserId(), []);
  useEffect(() => {
    khoiDong(userId, enabled);
  }, [userId, enabled]);
  const s = useTrangThaiDongBoTatCa();
  const { soXong, tong } = demDot(s);
  const dangChay = Boolean(s.dot);
  return {
    dangGui: s.dangGui,
    /** Nút ⟳ trên menu đang đếm ngược 3 giây */
    dangCho: Boolean(s.cho),
    dangChay,
    soXong,
    tong,
    /** Sàn bị bỏ qua trong đợt đang chạy vì đang tạm ngưng tự động */
    boQua: s.dot?.boQua ?? [],
    batDau: () => {
      if (!enabled) return;
      if (s.cho) chayNgay();
      else void batDau({ nguon: "trang" });
    },
  };
}
