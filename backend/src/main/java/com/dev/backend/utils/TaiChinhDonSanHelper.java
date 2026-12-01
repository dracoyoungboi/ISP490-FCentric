package com.dev.backend.utils;

import com.dev.backend.dto.response.customize.TaiChinhDonSanDto;
import com.fasterxml.jackson.databind.ObjectMapper;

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

    public static String stripFromNote(String ghiChu) {
        if (ghiChu == null || ghiChu.isBlank()) {
            return ghiChu;
        }
        return PATTERN_TAI_CHINH_SAN.matcher(ghiChu).replaceAll("").trim();
    }
}
