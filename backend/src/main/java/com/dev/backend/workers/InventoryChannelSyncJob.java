package com.dev.backend.workers;

import com.dev.backend.dto.request.DayTonKenhRequest;
import com.dev.backend.entities.KenhBanHang;
import com.dev.backend.event.InventoryDeductedEvent;
import com.dev.backend.repository.KenhBanHangRepository;
import com.dev.backend.services.KenhBanHangDongBoService;
import com.dev.backend.services.impl.entities.DongBoNgayService;
import com.dev.backend.services.impl.entities.ThongBaoHeThongService;
import com.dev.backend.services.multitable.DieuHanhHeThongService;
import com.dev.backend.utils.KenhCauHinhDongBo;
import jakarta.persistence.EntityManagerFactory;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import lombok.experimental.NonFinal;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/**
 * JOB-03 (SRS 12.3): Sync Inventory to Channels.
 * Cơ chế HYBRID ĐỘNG THEO CẤU HÌNH HỆ THỐNG:
 * 1. Batch Scheduled: Chạy định kỳ theo cấu hình OMNI_SYNC_INTERVAL_MINS (mặc định 10 phút).
 * 2. Event-driven Real-time: Khi tồn kho vật lý của SKU rơi xuống < REALTIME_SYNC_THRESHOLD (mặc định 3 đơn vị), lập tức đẩy tồn khẩn cấp chống bán âm.
 */
@Component
@Slf4j
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class InventoryChannelSyncJob {

    KenhBanHangDongBoService kenhBanHangDongBoService;
    KenhBanHangRepository kenhBanHangRepository;
    DieuHanhHeThongService dieuHanhHeThongService;
    EntityManagerFactory entityManagerFactory;
    AtomicReference<Instant> lastSyncTime = new AtomicReference<>(Instant.EPOCH);
    /** Báo quản trị viên khi đẩy tồn lỗi cả kênh nhiều lượt liền; null khi test dựng tay. */
    @NonFinal
    @Autowired(required = false)
    ThongBaoHeThongService thongBaoHeThongService;

    @NonFinal
    @Autowired(required = false)
    com.dev.backend.repository.TrangThaiDongBoSanPhamRepository trangThaiDongBoSanPhamRepository;

    /**
     * Trigger 1: Batch Scheduled - Heartbeat mỗi 60 giây, kiểm tra theo chu kỳ cấu hình OMNI_SYNC_INTERVAL_MINS
     */
    /**
     * Job quét định kỳ mỗi 60 giây (bắt đầu sau 60 giây khi khởi động):
     * gom các SKU có biến động tồn kho để đẩy tồn theo lô (Delta Sync) lên các sàn đang bật,
     * tránh spam API sàn khi nhiều đơn phát sinh liên tiếp.
     */
    @Scheduled(fixedDelay = 60_000, initialDelay = 60_000)
    public void scheduledInventoryBatchSync() {
        int intervalMins = 10;
        if (dieuHanhHeThongService != null) {
            intervalMins = dieuHanhHeThongService.getCauHinhInt("OMNI_SYNC_INTERVAL_MINS", 10);
        }
        intervalMins = Math.max(1, Math.min(intervalMins, 1440));

        Instant last = lastSyncTime.get();
        Instant now = Instant.now();
        if (last != Instant.EPOCH && Duration.between(last, now).toMinutes() < intervalMins) {
            return;
        }

        lastSyncTime.set(now);
        List<KenhBanHang> activeChannels = kenhBanHangRepository.findByTrangThai(1);
        if (activeChannels.isEmpty()) {
            return;
        }

        log.info("[JOB-03 Batch] Bắt đầu đợt đồng bộ tồn kho định kỳ cho {} kênh bán active (Chu kỳ: {} phút)", activeChannels.size(), intervalMins);
        for (KenhBanHang kenh : activeChannels) {
            if (Boolean.TRUE.equals(kenh.getTamNgungTuDong())) {
                log.info("[JOB-03 Batch] Kênh {} đang tạm ngưng tự động do sự cố ({}), bỏ qua đợt đẩy tồn",
                        kenh.getMaKenh(), kenh.getTrangThaiSucKhoe());
                continue;
            }
            // Cấu hình theo kênh (màn Cấu hình kênh); chưa lưu thì giữ mặc định cũ: bật, 100%, tồn đệm 0, ngưỡng 0
            if (!KenhCauHinhDongBo.tuDongDayTon(dieuHanhHeThongService, kenh.getMaKenh())) {
                log.info("[JOB-03 Batch] Kênh {} đang tắt tự động đẩy tồn, bỏ qua", kenh.getMaKenh());
                continue;
            }
            try {
                DayTonKenhRequest req = DayTonKenhRequest.builder()
                        .khoId(1)
                        .tyLeDayTon(BigDecimal.valueOf(KenhCauHinhDongBo.tyLeDayTon(dieuHanhHeThongService, kenh.getMaKenh())))
                        .tonDem(KenhCauHinhDongBo.tonDem(dieuHanhHeThongService, kenh.getMaKenh()))
                        .nguongVe0(KenhCauHinhDongBo.nguongVe0(dieuHanhHeThongService, kenh.getMaKenh()))
                        .build();
                // Luồng @Scheduled không có phiên JPA như request HTTP: thiếu phiên thì đọc quan hệ LAZY của dòng liên kết
                // bị "no session". Không bọc @Transactional cả đợt: một SKU lỗi sẽ rollback cả các SKU đã đẩy.
                DongBoNgayService.chayTrongPhienJpa(entityManagerFactory, () ->
                        com.dev.backend.services.omnichannel.OmnichannelTelemetryContext.runWith(
                                kenh.getMaKenh(),
                                com.dev.backend.services.omnichannel.OmnichannelTelemetryContext.JOB_SCHEDULED_BATCH,
                                () -> {
                                    var result = kenhBanHangDongBoService.dayTonKhoLenKenh(kenh.getMaKenh(), req);
                                    if (result.getLoiKenh() != null) {
                                        log.warn("[JOB-03 Batch] Đồng bộ tồn kho định kỳ kênh {}: {} SKU thành công, {} SKU lỗi, {} SKU chưa đẩy — {}",
                                                kenh.getMaKenh(), result.getSoDong(), result.getSoLoi(), result.getSoChuaDay(), result.getLoiKenh());
                                    } else {
                                        log.info("[JOB-03 Batch] Đồng bộ tồn kho định kỳ kênh {}: {} SKU thành công, {} SKU lỗi",
                                                kenh.getMaKenh(), result.getSoDong(), result.getSoLoi());
                                    }
                                    if (thongBaoHeThongService != null) thongBaoHeThongService.ketQuaDayTon(kenh, result.getLoiKenh());
                                }));
            } catch (Exception e) {
                log.warn("[JOB-03 Batch] Lỗi đồng bộ tồn kho kênh {}: {}", kenh.getMaKenh(), e.getMessage());
                if (thongBaoHeThongService != null) {
                    // Chỉ dấu "Shopify đã từ chối khóa làm mới" là lỗi xác thực; lỗi có mã khác (429, 5xx…) là tạm thời
                    thongBaoHeThongService.dayTonLoi(kenh, e instanceof com.dev.backend.exception.customize.LoiCoMaException
                            && e.getMessage() != null && e.getMessage().contains("đã từ chối"));
                }
            }
        }
    }

    /**
     * Trigger 2: Real-time Event-driven - Bắt sự kiện khi tồn kho thực tế < REALTIME_SYNC_THRESHOLD
     * hoặc <= ngưỡng riêng Threshold_RT,k của SKU liên kết sàn.
     */
    /**
     * Lắng nghe sự kiện trừ tồn kho nội bộ (InventoryDeductedEvent) khi có đơn xuất/giữ chỗ
     * để đánh dấu SKU cần đồng bộ ngay lên các kênh bán hàng.
     */
    @EventListener
    public void onInventoryDeducted(InventoryDeductedEvent event) {
        int threshold = 3;
        if (dieuHanhHeThongService != null) {
            threshold = dieuHanhHeThongService.getCauHinhInt("REALTIME_SYNC_THRESHOLD", 3);
        }
        threshold = Math.max(0, Math.min(threshold, 100));

        BigDecimal remaining = event.getSoLuongTonConLai();
        if (remaining == null) {
            return;
        }
        boolean vuotNguongToanCuc = remaining.compareTo(BigDecimal.valueOf(threshold)) < 0;
        boolean vuotNguongRieng = false;
        if (!vuotNguongToanCuc && trangThaiDongBoSanPhamRepository != null && event.getBienTheSanPhamId() != null) {
            var mappings = trangThaiDongBoSanPhamRepository.findByBienTheSanPhamId(event.getBienTheSanPhamId());
            if (mappings != null) {
                for (var m : mappings) {
                    if (m.getRealtimeThreshold() != null
                            && m.getKenhBanHang() != null
                            && Integer.valueOf(1).equals(m.getKenhBanHang().getTrangThai())
                            && !Boolean.TRUE.equals(m.getKenhBanHang().getTamNgungTuDong())
                            && remaining.compareTo(BigDecimal.valueOf(Math.max(0, m.getRealtimeThreshold()))) <= 0) {
                        vuotNguongRieng = true;
                        break;
                    }
                }
            }
        }

        if (vuotNguongToanCuc || vuotNguongRieng) {
            List<KenhBanHang> activeChannels = kenhBanHangRepository.findByTrangThai(1);
            boolean coKenhDay = false;
            if (activeChannels != null) {
                for (KenhBanHang kenh : activeChannels) {
                    if (!Boolean.TRUE.equals(kenh.getTamNgungTuDong())
                            && KenhCauHinhDongBo.tuDongDayTon(dieuHanhHeThongService, kenh.getMaKenh())) {
                        coKenhDay = true;
                        break;
                    }
                }
            }
            if (!coKenhDay) {
                log.info("[JOB-03 Real-time] Tất cả kênh bán active đều tắt tự động đẩy tồn, bỏ qua đẩy tồn khẩn cấp SKU ID {}",
                        event.getBienTheSanPhamId());
                return;
            }

            log.warn("[JOB-03 Real-time] CẢNH BÁO TỒN KHO THẤP: SKU ID {} chỉ còn {} đơn vị (< {} units hoặc chạm Threshold_RT). Kích hoạt đẩy tồn tức thì!",
                    event.getBienTheSanPhamId(), remaining, threshold);
            try {
                com.dev.backend.services.omnichannel.OmnichannelTelemetryContext.runWith(
                        null,
                        com.dev.backend.services.omnichannel.OmnichannelTelemetryContext.JOB_REALTIME_CRITICAL,
                        () -> kenhBanHangDongBoService.dayTonKhoKhanCap(event.getBienTheSanPhamId()));
            } catch (Exception e) {
                log.error("[JOB-03 Real-time] Lỗi đẩy tồn khẩn cấp SKU ID {}: {}", event.getBienTheSanPhamId(), e.getMessage());
            }
        }
    }
}

