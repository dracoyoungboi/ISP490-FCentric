package com.dev.backend.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import lombok.*;
import lombok.experimental.FieldDefaults;

import java.math.BigDecimal;
import java.util.List;

/**
 * Yêu cầu nhập và liên kết sản phẩm mới từ sàn thương mại điện tử về FCentric ở bước đối chiếu.
 */
@AllArgsConstructor
@NoArgsConstructor
@Getter
@Setter
@Builder
@FieldDefaults(level = AccessLevel.PRIVATE)
public class NhapSanPhamTuSanRequest {

    @Valid
    @NotEmpty(message = "Danh sách sản phẩm cần nhập không được để trống")
    @Size(max = 50, message = "Chỉ nhập tối đa 50 sản phẩm mỗi lần")
    List<MucSanPhamNhap> sanPhams;

    Integer danhMucId;

    String chatLieuMacDinh;

    @AllArgsConstructor
    @NoArgsConstructor
    @Getter
    @Setter
    @Builder
    @FieldDefaults(level = AccessLevel.PRIVATE)
    public static class MucSanPhamNhap {
        String maSanPhamChaSan;

        @NotBlank(message = "Tên sản phẩm không được để trống")
        String tenSanPham;

        String moTa;
        Integer danhMucId;

        @Valid
        @NotEmpty(message = "Sản phẩm phải có ít nhất một phân loại")
        @Size(max = 100, message = "Mỗi sản phẩm chỉ nhập tối đa 100 phân loại")
        List<MucBienTheNhap> bienThes;
    }

    @AllArgsConstructor
    @NoArgsConstructor
    @Getter
    @Setter
    @Builder
    @FieldDefaults(level = AccessLevel.PRIVATE)
    public static class MucBienTheNhap {
        @NotBlank(message = "Mã sản phẩm trên sàn không được để trống")
        String maSanPhamKenh;

        String maSkuSan;
        Integer mauSacId;
        String tenMauSac;
        Integer sizeId;
        String tenSize;
        Integer chatLieuId;
        String tenChatLieu;
        BigDecimal giaBan;
    }
}
