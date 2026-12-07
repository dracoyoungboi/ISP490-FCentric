package com.dev.backend.workers;

import com.dev.backend.entities.KenhBanHang;
import com.dev.backend.i18n.ThongDiep;
import com.dev.backend.repository.KenhBanHangRepository;
import com.dev.backend.services.KenhBanHangService;
import com.dev.backend.services.impl.entities.DongBoNgayService;
import com.dev.backend.services.impl.entities.KenhBanHangServiceImpl;
import com.dev.backend.services.impl.entities.ThongBaoHeThongService;
import jakarta.persistence.EntityManagerFactory;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import lombok.experimental.NonFinal;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * JOB-04: Tự động kiểm tra và làm mới token ủy quyền của các kênh bán hàng (Shopify OAuth, TikTok Shop, Lazada, Shopee).
 * - Shopify OAuth: nếu có refresh_token, tự động làm mới khi còn dưới 2 giờ.
 * - TikTok Shop: access_token 7 ngày, tự động làm mới khi còn dưới 2 ngày.
 * - Lazada Production: tự động làm mới khi còn dưới 7 ngày.
 * - Shopee: access_token chỉ có 4 giờ (14.400s), tự động làm mới khi còn dưới 1 giờ.
 * Khi làm mới thất bại và token đã hết hạn hoặc còn <= 1 giờ, tự động tạm ngưng kênh để tránh spam cron.
 */
@Component
@Slf4j
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class OmnichannelTokenRefreshJob {

    KenhBanHangRepository kenhBanHangRepository;
    KenhBanHangService kenhBanHangService;
    EntityManagerFactory entityManagerFactory;
    /** Báo quản trị viên khi làm mới thất bại lúc ủy quyền sắp hết; null khi test dựng tay. */
    @NonFinal
    @Autowired(required = false)
    ThongBaoHeThongService thongBaoHeThongService;

    // Chạy mỗi 30 phút (1.800.000 ms), mở phiên JPA thủ công quét các kênh active sắp hết hạn token để gia hạn trước
    @Scheduled(fixedDelay = 1_800_000, initialDelay = 60_000)
    public void kiemTraVaLamMoiToken() {
        DongBoNgayService.chayTrongPhienJpa(entityManagerFactory, () -> {
            Instant now = Instant.now();
            Instant tiktokSapHetHan = now.plus(Duration.ofDays(2));
            Instant shopeeSapHetHan = now.plus(Duration.ofHours(1));
            Instant shopifySapHetHan = now.plus(Duration.ofHours(2));

            // Chỉ quét các gian hàng đang bật (trang_thai = 1) và có hạn dùng token_expires_at
            List<KenhBanHang> dsKenh = kenhBanHangRepository.findByTrangThai(1);
            for (KenhBanHang kenh : dsKenh) {
                if (kenh.getTokenExpiresAt() == null) continue;
                String maKenh = kenh.getMaKenh();

                // Nhánh 1: TikTok Shop access_token (hạn 7 ngày) còn < 2 ngày -> gọi refreshTikTokAccessToken() gia hạn & mã hóa lưu lại DB
                if ("TIKTOK".equalsIgnoreCase(maKenh)) {
                    if (kenh.getTokenExpiresAt().isBefore(tiktokSapHetHan)) {
                        log.info("[TOKEN-REFRESH] Kênh TikTok Shop sắp hết hạn ủy quyền (hạn: {}), tự động kích hoạt làm mới token...",
                                kenh.getTokenExpiresAt());
                        boolean ok = kenhBanHangService.refreshTikTokAccessToken();
                        if (ok) {
                            log.info("[TOKEN-REFRESH] Làm mới token TikTok Shop tự động thành công!");
                        } else {
                            log.warn("[TOKEN-REFRESH] Không thể tự động làm mới token TikTok Shop, cần người dùng ủy quyền lại trên Seller Center!");
                            xuLyLamMoiThatBai(kenh, now);
                        }
                    }
                // Nhánh 2: Lazada Production còn < 7 ngày -> gọi refreshLazadaAccessToken() gia hạn trước khi hết hạn
                } else if ("LAZADA".equalsIgnoreCase(maKenh)) {
                    Instant lazadaSapHetHan = now.plus(Duration.ofDays(7));
                    if (kenh.getTokenExpiresAt().isBefore(lazadaSapHetHan)) {
                        log.info("[TOKEN-REFRESH] Kênh Lazada Production sắp hết hạn ủy quyền (hạn: {}), tự động kích hoạt làm mới token...",
                                kenh.getTokenExpiresAt());
                        boolean ok = kenhBanHangService.refreshLazadaAccessToken(maKenh);
                        if (ok) {
                            log.info("[TOKEN-REFRESH] Làm mới token Lazada Production tự động thành công!");
                        } else {
                            log.warn("[TOKEN-REFRESH] Không thể tự động làm mới token Lazada, cần người dùng ủy quyền lại trên Seller Center!");
                            xuLyLamMoiThatBai(kenh, now);
                        }
                    }
                // Nhánh 3: Shopee access_token (chỉ sống 4 giờ) còn < 1 giờ -> tự gọi refreshShopeeAccessToken() liên tục
                } else if (OmnichannelOrderSyncJob.isShopee(maKenh)) {
                    if (kenh.getTokenExpiresAt().isBefore(shopeeSapHetHan)) {
                        log.info("[TOKEN-REFRESH] Kênh {} Shopee sắp hết hạn access token (hạn: {}), tự động kích hoạt làm mới token...",
                                maKenh, kenh.getTokenExpiresAt());
                        boolean ok = kenhBanHangService.refreshShopeeAccessToken(maKenh);
                        if (ok) {
                            log.info("[TOKEN-REFRESH] Làm mới token Shopee ({}) tự động thành công!", maKenh);
                        } else {
                            log.warn("[TOKEN-REFRESH] Không thể tự động làm mới token Shopee ({}), cần người dùng ủy quyền lại!", maKenh);
                            xuLyLamMoiThatBai(kenh, now);
                        }
                    }
                // Nhánh 4: Shopify OAuth có refresh_token và access_token sắp hết hạn (< 2 giờ)
                } else if (OmnichannelOrderSyncJob.isShopify(maKenh)
                        && kenh.getRefreshToken() != null && !kenh.getRefreshToken().isBlank()) {
                    if (kenh.getTokenExpiresAt().isBefore(shopifySapHetHan)) {
                        log.info("[TOKEN-REFRESH] Kênh {} Shopify OAuth sắp hết hạn access token (hạn: {}), tự động làm mới...",
                                maKenh, kenh.getTokenExpiresAt());
                        boolean ok = kenhBanHangService.refreshShopifyAccessToken();
                        if (ok) {
                            log.info("[TOKEN-REFRESH] Làm mới token Shopify OAuth tự động thành công!");
                        } else {
                            log.warn("[TOKEN-REFRESH] Không thể tự động làm mới token Shopify OAuth, cần ủy quyền lại!");
                            xuLyLamMoiThatBai(kenh, now);
                        }
                    }
                }
            }
        });
    }

    private void xuLyLamMoiThatBai(KenhBanHang kenh, Instant now) {
        baoLamMoiThatBai(kenh);
        if (kenh.getTokenExpiresAt() == null || kenh.getTokenExpiresAt().isAfter(now.plus(Duration.ofHours(1)))) {
            return;
        }
        try {
            kenhBanHangService.ghiNhanSuCoKenh(
                    kenh.getMaKenh(),
                    KenhBanHangServiceImpl.SUC_KHOE_LOI_UY_QUYEN,
                    ThongDiep.vi("kenhBan.tuDongTamNgungHetUyQuyen", kenh.getMaKenh()),
                    true);
        } catch (Exception ex) {
            log.warn("[TOKEN-REFRESH] Không ghi nhận được sự cố tự động tạm ngưng kênh {}: {}",
                    kenh.getMaKenh(), ex.getMessage());
        }
    }

    /** Ủy quyền còn ≤ 48 giờ (hoặc đã hết) mà làm mới thất bại thì báo quản trị viên (ThongBaoHeThongService quyết định). */
    private void baoLamMoiThatBai(KenhBanHang kenh) {
        if (thongBaoHeThongService != null) thongBaoHeThongService.lamMoiUyQuyenThatBai(kenh);
    }
}
