package com.dev.backend.workers;

import com.dev.backend.entities.KenhBanHang;
import com.dev.backend.entities.TrangThaiDongBoSanPham;
import com.dev.backend.i18n.ThongDiep;
import com.dev.backend.repository.KenhBanHangRepository;
import com.dev.backend.repository.TrangThaiDongBoSanPhamRepository;
import com.dev.backend.services.KenhBanHangService;
import com.dev.backend.services.impl.entities.DongBoNgayService;
import com.dev.backend.services.lazada.LazadaClient;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.EntityManagerFactory;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.*;

/**
 * JOB-05: Quét định kỳ 30 phút để kiểm tra sức khỏe kênh đang tạm ngưng,
 * chạy đối soát tài chính đơn hàng đa sàn và kiểm tra trạng thái duyệt QC Lazada.
 */
@Component
@Slf4j
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class OmnichannelHealthAndReconcileJob {

    static final int LAZADA_QC_CHUNK_SIZE = 100;

    KenhBanHangRepository kenhBanHangRepository;
    KenhBanHangService kenhBanHangService;
    OmnichannelOrderSyncJob omnichannelOrderSyncJob;
    TrangThaiDongBoSanPhamRepository trangThaiDongBoSanPhamRepository;
    LazadaClient lazadaClient;
    EntityManagerFactory entityManagerFactory;

    /** Thực thi định kỳ mỗi 30 phút trong phiên JPA riêng để truy cập các liên kết an toàn. */
    @Scheduled(fixedDelay = 1_800_000, initialDelay = 300_000)
    public void quetSucKhoeVaDoiSoat() {
        DongBoNgayService.chayTrongPhienJpa(entityManagerFactory, this::thucThiQuet);
    }

    /** Chạy một lượt quét sức khỏe gian hàng tạm ngưng, đối soát tài chính và kiểm duyệt sản phẩm Lazada. */
    public void thucThiQuet() {
        List<KenhBanHang> dsKenh = kenhBanHangRepository.findByTrangThai(1);
        if (dsKenh == null || dsKenh.isEmpty()) {
            return;
        }
        for (KenhBanHang kenh : dsKenh) {
            if (!coThongTinKetNoi(kenh)) {
                continue;
            }
            String maKenh = kenh.getMaKenh();
            try {
                if (Boolean.TRUE.equals(kenh.getTamNgungTuDong())) {
                    kenhBanHangService.kiemTraVaKhoiPhucKenh(maKenh);
                    continue;
                }
                doiSoatTaiChinhAnToan(kenh);
                if (OmnichannelOrderSyncJob.isLazada(maKenh)) {
                    quetTrangThaiQcLazada(kenh);
                }
            } catch (Exception ex) {
                log.warn("[JOB-05] Lỗi khi quét sức khỏe/đối soát kênh {}: {}", maKenh, ex.getMessage());
            }
        }
    }

    private void doiSoatTaiChinhAnToan(KenhBanHang kenh) {
        try {
            omnichannelOrderSyncJob.doiSoatTaiChinhKenh(kenh);
        } catch (Exception ex) {
            log.warn("[JOB-05] Lỗi đối soát tài chính kênh {}: {}", kenh.getMaKenh(), ex.getMessage());
        }
    }

    private void quetTrangThaiQcLazada(KenhBanHang kenh) {
        String maKenh = kenh.getMaKenh();
        String appKey = kenhBanHangService.getLazadaAppKey(maKenh);
        String appSecret = kenhBanHangService.getDecryptedLazadaAppSecret(maKenh);
        String accessToken = kenhBanHangService.getDecryptedLazadaAccessToken(maKenh);
        if (isBlank(appKey) || isBlank(appSecret) || isBlank(accessToken)) {
            return;
        }

        List<TrangThaiDongBoSanPham> mappings = trangThaiDongBoSanPhamRepository.findByKenhBanHangId(kenh.getId());
        if (mappings == null || mappings.isEmpty()) {
            return;
        }

        Map<String, List<TrangThaiDongBoSanPham>> bySkuLower = new LinkedHashMap<>();
        for (TrangThaiDongBoSanPham mapping : mappings) {
            if (Boolean.FALSE.equals(mapping.getChoPhepDongBo())) continue;
            if (isBlank(mapping.getMaSanPhamKenh()) || mapping.getBienTheSanPham() == null) continue;
            String sellerSku = mapping.getBienTheSanPham().getMaSku();
            if (isBlank(sellerSku)) continue;
            bySkuLower.computeIfAbsent(sellerSku.trim().toLowerCase(Locale.ROOT), ignored -> new ArrayList<>())
                    .add(mapping);
        }
        if (bySkuLower.isEmpty()) {
            return;
        }

        List<String> allSkus = bySkuLower.values().stream()
                .map(list -> list.get(0).getBienTheSanPham().getMaSku().trim())
                .toList();
        Instant now = Instant.now();

        for (int start = 0; start < allSkus.size(); start += LAZADA_QC_CHUNK_SIZE) {
            List<String> chunk = allSkus.subList(start, Math.min(start + LAZADA_QC_CHUNK_SIZE, allSkus.size()));
            try {
                JsonNode res = lazadaClient.getProductQcStatus(appKey, appSecret, accessToken, chunk);
                if (res == null || !res.path("data").isArray()) continue;
                for (JsonNode item : res.path("data")) {
                    xuLyMucQcLazada(item, bySkuLower, now);
                }
            } catch (Exception ex) {
                log.warn("[JOB-05] Không kiểm tra được QC Lazada cho kênh {} ({} SKU): {}",
                        maKenh, chunk.size(), ex.getMessage());
            }
        }
    }

    private void xuLyMucQcLazada(
            JsonNode item,
            Map<String, List<TrangThaiDongBoSanPham>> bySkuLower,
            Instant now) {
        String sku = firstNonBlank(item, "seller_sku", "SellerSku", "sku");
        if (sku == null) return;
        String status = firstNonBlank(item, "status", "qc_status", "Status");
        if (status == null || !laTrangThaiQcChanBan(status)) return;

        List<TrangThaiDongBoSanPham> targets = bySkuLower.get(sku.toLowerCase(Locale.ROOT));
        if (targets == null || targets.isEmpty()) return;

        String reason = firstNonBlank(item, "reason", "data", "remark", "Reason");
        String detail = reason != null ? status + " (" + reason + ")" : status;
        String chiTietLoi = ThongDiep.vi("kenhBan.sanPhamNgungKinhDoanhTrenSan", "Lazada", detail);

        for (TrangThaiDongBoSanPham mapping : targets) {
            // Bảo toàn maSanPhamKenh và tắt đồng bộ tự động để người dùng xem lý do và xử lý trước khi bật lại
            mapping.setChoPhepDongBo(false);
            mapping.setTrangThaiDongBo("that_bai");
            mapping.setChiTietLoi(chiTietLoi);
            mapping.setNgayDongBoCuoi(now);
            trangThaiDongBoSanPhamRepository.save(mapping);
        }
    }

    static boolean laTrangThaiQcChanBan(String status) {
        String norm = status.trim().toLowerCase(Locale.ROOT);
        return norm.contains("reject")
                || norm.contains("suspend")
                || norm.contains("fail")
                || norm.contains("lock")
                || norm.contains("ban")
                || norm.contains("delete");
    }

    private static boolean coThongTinKetNoi(KenhBanHang kenh) {
        if (kenh == null || isBlank(kenh.getMaKenh())) return false;
        return !isBlank(kenh.getApiKey()) || !isBlank(kenh.getShopCipher());
    }

    private static String firstNonBlank(JsonNode node, String... fields) {
        if (node == null) return null;
        for (String field : fields) {
            String value = node.path(field).asText("").trim();
            if (!value.isEmpty()) return value;
        }
        return null;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
