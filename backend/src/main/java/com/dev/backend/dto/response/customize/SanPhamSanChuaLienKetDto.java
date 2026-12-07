package com.dev.backend.dto.response.customize;

import lombok.*;
import lombok.experimental.FieldDefaults;

import java.math.BigDecimal;
import java.util.List;

/**
 * Thông tin sản phẩm trên sàn chưa khớp SKU nào trong FCentric, trả về ở bước staging để người dùng xem trước và nhập.
 */
@AllArgsConstructor
@NoArgsConstructor
@Getter
@Setter
@Builder
@FieldDefaults(level = AccessLevel.PRIVATE)
public class SanPhamSanChuaLienKetDto {

    String maSanPhamChaSan;
    String tenSanPham;
    String moTa;
    String anhDaiDien;
    String trangThaiSan;
    List<BienTheSanChuaLienKetDto> bienThes;

    @AllArgsConstructor
    @NoArgsConstructor
    @Getter
    @Setter
    @Builder
    @FieldDefaults(level = AccessLevel.PRIVATE)
    public static class BienTheSanChuaLienKetDto {
        String maSanPhamKenh;
        String maSkuSan;
        String tenBienThe;
        String mauSac;
        String kichCo;
        String chatLieu;
        BigDecimal giaBanSan;
        Integer mauSacGoiYId;
        Integer kichCoGoiYId;
        Integer chatLieuGoiYId;
        boolean taoMoiMauSac;
        boolean taoMoiKichCo;
        boolean taoMoiChatLieu;
    }
}
