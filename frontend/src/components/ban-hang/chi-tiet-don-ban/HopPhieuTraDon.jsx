import { useState } from "react";
import { Loader2, Printer } from "lucide-react";
import { Dialog, DialogContent, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Button } from "@/components/ui/button";
import { CHAN_HOP, DAU_HOP, HOP, NUT_CHINH, NUT_QUAY_LAI, TIEU_DE_HOP } from "@/components/chung-tu/kieuHopThoai";
import useInTaiCho from "@/components/in-tai-cho/useInTaiCho";
import { NGUON_IN_BIEN_BAN_TRA } from "@/components/in-tai-cho/nguonIn";
import { NoiDungPhieu } from "@/pages/pos/returns/ChiTietPhieuTra";
import { cn } from "@/lib/utils";
import { t } from "@/i18n";

/**
 * Hộp xem nhanh một phiếu trả của đơn (thẻ Phiếu trả hàng ở Chứng từ liên quan): cùng nội dung biên bản với hộp Phiếu đã
 * trả ở màn Trả hàng POS, lấy từ `phieuTraHangList` của chi tiết đơn nên không gọi thêm máy chủ.
 * `traTieuDiemVe`: ref tới thẻ đã mở hộp, đóng hộp thì tiêu điểm về đó (thẻ không phải DialogTrigger nên Radix không tự trả).
 * `coIn`: người dùng in được biên bản (quản trị viên, nhân viên bán hàng — cùng quyền API biên bản trả hàng của POS).
 */
export default function HopPhieuTraDon({ phieu, onDong, coIn = false, traTieuDiemVe }) {
  const { inPhieu, dangIn, khungIn } = useInTaiCho();
  // Mốc "Hôm nay / Hôm qua" của dòng Lúc trả: lấy một lần khi màn mở
  const [bayGio] = useState(() => Date.now());
  // Giữ phiếu vừa xem để hộp không co lại trong lúc chạy hiệu ứng đóng (cha đặt phieu = null ngay khi bấm Đóng)
  const [phieuCuoi, setPhieuCuoi] = useState(phieu);
  if (phieu && phieu !== phieuCuoi) setPhieuCuoi(phieu);
  const phieuHien = phieu ?? phieuCuoi;
  return (
    <>
      <Dialog open={Boolean(phieu)} onOpenChange={(mo) => (mo ? null : onDong())}>
        <DialogContent
          showCloseButton={false}
          aria-describedby={undefined}
          onCloseAutoFocus={(suKien) => {
            const the = traTieuDiemVe?.current;
            if (!the?.isConnected) return;
            suKien.preventDefault();
            the.focus();
          }}
          className={cn(HOP, "sm:max-w-[480px]")}
        >
          <DialogHeader className={DAU_HOP}>
            <DialogTitle className={TIEU_DE_HOP}>{t("Phiếu trả hàng")}</DialogTitle>
          </DialogHeader>
          {phieuHien ? (
            <div className="mx-5 mt-4 min-h-0 flex-1 overflow-y-auto rounded-md border border-bo-border sm:mx-6">
              <NoiDungPhieu bayGio={bayGio} phieu={phieuHien} />
            </div>
          ) : null}
          <div className={CHAN_HOP}>
            <Button type="button" variant="outline" className={NUT_QUAY_LAI} onClick={onDong}>
              {t("Đóng")}
            </Button>
            {coIn && phieuHien ? (
              <Button
                type="button"
                className={NUT_CHINH}
                aria-busy={dangIn || undefined}
                disabled={dangIn}
                onClick={() => inPhieu(NGUON_IN_BIEN_BAN_TRA, phieuHien.id)}
              >
                {dangIn ? <Loader2 className="size-4 animate-spin" aria-hidden="true" /> : <Printer className="size-4" aria-hidden="true" />}
                {dangIn ? t("Đang chuẩn bị bản in…") : t("In lại biên bản")}
              </Button>
            ) : null}
          </div>
        </DialogContent>
      </Dialog>
      {khungIn}
    </>
  );
}
