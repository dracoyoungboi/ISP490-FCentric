package com.dev.backend.services.impl.entities;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;

/**
 * Xét hạn báo giá của các đơn còn chờ nhà cung cấp: mỗi giờ trong giờ hành chính (8:00–20:00, giờ Việt Nam) để email
 * nhắc, email hết hạn không đi lúc nửa đêm (cùng nhịp với hạn trả lời biên bản trả hàng). Đơn qua hạn lúc 0:00 được ghi
 * Hết hạn ở lượt 8:00; trong lúc đó các màn đã hiện Hết hạn theo giờ và cổng đã chặn gửi. Mỗi đơn xét trong giao dịch
 * riêng: một đơn lỗi không chặn các đơn khác.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class HanBaoGiaJob {

    private final DonMuaHangService donMuaHangService;
    private final YeuCauMuaHangService yeuCauMuaHangService;

    @Scheduled(cron = "0 0 8-20 * * *", zone = "Asia/Ho_Chi_Minh")
    public void chay() {
        Instant now = Instant.now();
        int nhac = 0, hetHan = 0;
        for (Integer id : donMuaHangService.idDonChoBaoGia()) {
            try {
                DonMuaHangService.KetQuaXetHan kq = donMuaHangService.xetHanBaoGia(id, now);
                if (kq == DonMuaHangService.KetQuaXetHan.DA_NHAC) nhac++;
                else if (kq == DonMuaHangService.KetQuaXetHan.HET_HAN) hetHan++;
            } catch (RuntimeException e) {
                log.error("[RFQ-HAN] Không xét được hạn báo giá đơn id {}", id, e);
            }
        }
        if (nhac > 0 || hetHan > 0) {
            log.info("[RFQ-HAN] Đã nhắc {} đơn, {} đơn hết hạn báo giá", nhac, hetHan);
        }
    }

    /**
     * Mỗi giờ (phút 5, cả ngày): tự từ chối yêu cầu nhập Chờ duyệt / Đã duyệt không còn kịp hạn giao, tức gửi yêu cầu
     * báo giá hôm nay thì hạn báo giá không trước hạn giao. Yêu cầu hết kịp từ 0:00 nên bị từ chối ở lượt 0:05; trong
     * lúc chờ, máy chủ vẫn chặn duyệt và gửi yêu cầu báo giá. Chỉ thông báo trong ứng dụng, không gửi email.
     */
    @Scheduled(cron = "0 5 * * * *", zone = "Asia/Ho_Chi_Minh")
    public void tuChoiYeuCauKhongConKip() {
        Instant now = Instant.now();
        int daTuChoi = 0;
        for (Integer id : yeuCauMuaHangService.idYeuCauKhongConKip(now)) {
            try {
                if (yeuCauMuaHangService.tuChoiNeuKhongConKip(id, now)) daTuChoi++;
            } catch (RuntimeException e) {
                log.error("[YCNH-HAN] Không tự từ chối được yêu cầu nhập id {}", id, e);
            }
        }
        if (daTuChoi > 0) {
            log.info("[YCNH-HAN] Đã tự từ chối {} yêu cầu nhập không còn kịp hạn giao", daTuChoi);
        }
    }
}
