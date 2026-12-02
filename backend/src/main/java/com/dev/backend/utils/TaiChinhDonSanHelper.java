package com.dev.backend.utils;

import com.dev.backend.constant.variables.ITrangThaiDonBanHang;
import com.dev.backend.dto.response.customize.TaiChinhDonSanDto;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Tiện ích mã hóa/giải mã thông tin tài chính sàn {@link TaiChinhDonSanDto} vào tag nội bộ {@code [TAI_CHINH_SAN: ...]}
 * trong trường {@code don_ban_hang.ghi_chu} (Zero-DDL).
 */
public final class TaiChinhDonSanHelper {

    public static final String TAG_TAI_CHINH_SAN = "TAI_CHINH_SAN";

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private static final Pattern PATTERN_TAI_CHINH_SAN =
            Pattern.compile("\\s*\\[TAI_CHINH_SAN:[^\\]]*\\]", Pattern.CASE_INSENSITIVE);

    private TaiChinhDonSanHelper() {
    }

    public static String upsert(String ghiChu, TaiChinhDonSanDto dto) {
        if (dto == null) {
            return ghiChu;
        }
        try {
            String json = OBJECT_MAPPER.writeValueAsString(dto);
            String encoded = Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(json.getBytes(StandardCharsets.UTF_8));
            return ShopeeWaybillMetadataHelper.upsertTag(ghiChu, TAG_TAI_CHINH_SAN, encoded);
        } catch (Exception e) {
            return ghiChu;
        }
    }

    public static Optional<TaiChinhDonSanDto> extract(String ghiChu) {
        if (ghiChu == null || ghiChu.isBlank()) {
            return Optional.empty();
        }
        String raw = ShopeeWaybillMetadataHelper.extractTag(ghiChu, TAG_TAI_CHINH_SAN);
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        try {
            byte[] decoded = Base64.getUrlDecoder().decode(raw.trim());
            TaiChinhDonSanDto dto = OBJECT_MAPPER.readValue(
                    new String(decoded, StandardCharsets.UTF_8), TaiChinhDonSanDto.class);
            return Optional.ofNullable(dto);
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    public static boolean isDaQuyetToan(String ghiChu) {
        return extract(ghiChu)
                .map(dto -> TaiChinhDonSanDto.TRANG_THAI_DA_QUYET_TOAN.equalsIgnoreCase(dto.getTrangThaiQuyetToan()))
                .orElse(false);
    }

    /**
     * Nhận diện bản ghi từng bị đánh dấu nhầm {@code DA_QUYET_TOAN} với {@code doanhThuThucNhan == 0}
     * trong khi đơn chưa hủy và không phát sinh bất kỳ phụ phí, thuế hay hoàn trả nào
     * (do Finance API trả {@code sku_transactions: []} và các trường tổng bằng {@code "0"}).
     */
    public static boolean laQuyetToanGiaKhongDong(TaiChinhDonSanDto dto, Integer trangThaiDon) {
        if (dto == null || !TaiChinhDonSanDto.TRANG_THAI_DA_QUYET_TOAN.equalsIgnoreCase(dto.getTrangThaiQuyetToan())) {
            return false;
        }
        if (Integer.valueOf(ITrangThaiDonBanHang.DA_HUY).equals(trangThaiDon)) {
            return false;
        }
        if (dto.getDoanhThuThucNhan() == null || dto.getDoanhThuThucNhan().compareTo(BigDecimal.ZERO) != 0) {
            return false;
        }
        boolean khongPhuPhi = (dto.getDanhSachPhuPhi() == null || dto.getDanhSachPhuPhi().isEmpty())
                && isNullOrZero(dto.getTongPhuPhiSan());
        boolean khongThue = (dto.getDanhSachThue() == null || dto.getDanhSachThue().isEmpty())
                && isNullOrZero(dto.getTongThueSan());
        boolean khongHoanTra = isNullOrZero(dto.getTienHoanTra());
        return khongPhuPhi && khongThue && khongHoanTra;
    }

    public static boolean isDaQuyetToanThucSu(String ghiChu, Integer trangThaiDon) {
        return extract(ghiChu)
                .map(dto -> TaiChinhDonSanDto.TRANG_THAI_DA_QUYET_TOAN.equalsIgnoreCase(dto.getTrangThaiQuyetToan())
                        && !laQuyetToanGiaKhongDong(dto, trangThaiDon))
                .orElse(false);
    }

    /**
     * Giữ lại các thông tin nền từ lần quét đơn trước (trợ giá sàn, giảm giá shop, tổng khách trả, tiền hàng niêm yết)
     * khi bản đối soát tài chính mới không mang theo payload đơn hàng gốc.
     */
    public static TaiChinhDonSanDto mergeGiuMetadataCu(TaiChinhDonSanDto cu, TaiChinhDonSanDto moi) {
        if (moi == null) {
            return cu;
        }
        if (cu == null) {
            return moi;
        }
        if ((moi.getKenh() == null || moi.getKenh().isBlank()) && cu.getKenh() != null) {
            moi.setKenh(cu.getKenh());
        }
        if ((moi.getTienHangNiemYet() == null || moi.getTienHangNiemYet().compareTo(BigDecimal.ZERO) <= 0)
                && cu.getTienHangNiemYet() != null && cu.getTienHangNiemYet().compareTo(BigDecimal.ZERO) > 0) {
            moi.setTienHangNiemYet(cu.getTienHangNiemYet());
        }
        if (moi.getGiamGiaShop() == null && cu.getGiamGiaShop() != null) {
            moi.setGiamGiaShop(cu.getGiamGiaShop());
        }
        if (moi.getTroGiaSan() == null && cu.getTroGiaSan() != null) {
            moi.setTroGiaSan(cu.getTroGiaSan());
        }
        if (moi.getPhiVanChuyenNguoiMua() == null && cu.getPhiVanChuyenNguoiMua() != null) {
            moi.setPhiVanChuyenNguoiMua(cu.getPhiVanChuyenNguoiMua());
        }
        if (moi.getTroGiaVanChuyenSan() == null && cu.getTroGiaVanChuyenSan() != null) {
            moi.setTroGiaVanChuyenSan(cu.getTroGiaVanChuyenSan());
        }
        if (moi.getTongKhachTra() == null && cu.getTongKhachTra() != null) {
            moi.setTongKhachTra(cu.getTongKhachTra());
        }
        return moi;
    }

    private static boolean isNullOrZero(BigDecimal val) {
        return val == null || val.compareTo(BigDecimal.ZERO) == 0;
    }

    public static String stripFromNote(String ghiChu) {
        if (ghiChu == null || ghiChu.isBlank()) {
            return ghiChu;
        }
        return PATTERN_TAI_CHINH_SAN.matcher(ghiChu).replaceAll("").trim();
    }
}
