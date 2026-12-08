package com.dev.backend.event;

import com.dev.backend.services.KenhBanHangDongBoService;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Lắng nghe sự kiện thay đổi sản phẩm gốc để ghi cờ {@code dirty} trong cùng transaction
 * ({@link TransactionPhase#BEFORE_COMMIT}) và tự động đẩy ngầm lên các sàn sau khi commit
 * ({@link TransactionPhase#AFTER_COMMIT}) trên executor riêng.
 */
@Component
@Slf4j
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class SanPhamDongBoEventListener {

    KenhBanHangDongBoService kenhBanHangDongBoService;

    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void danhDauDirtyTruocCommit(SanPhamDaCapNhatEvent event) {
        if (event == null || !event.coThayDoiDongBo()) {
            return;
        }
        kenhBanHangDongBoService.danhDauDirtyTheoSuKien(event);
    }

    @Async("omnichannelAutoSyncExecutor")
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void handleSauCommit(SanPhamDaCapNhatEvent event) {
        if (event == null || !event.coThayDoiDongBo()) {
            return;
        }
        try {
            kenhBanHangDongBoService.xuLySuKienCapNhatSanPham(event);
        } catch (Exception e) {
            log.warn("[OMNI-AUTO-SYNC] Lỗi khi xử lý đẩy ngầm thay đổi sản phẩm ID {}: {}",
                    event.getSanPhamId(), e.getMessage(), e);
        }
    }
}
