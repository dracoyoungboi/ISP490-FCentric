package com.dev.backend.dto.response.customize;

import lombok.*;
import lombok.experimental.FieldDefaults;

import java.math.BigDecimal;

/**
 * Sai lệch tên hoặc giá giữa sản phẩm FCentric và sàn đối với các SKU đã liên kết.
 */
@AllArgsConstructor
@NoArgsConstructor
@Getter
@Setter
@Builder
@FieldDefaults(level = AccessLevel.PRIVATE)
public class SanPhamSanSaiLechDto {
    Integer lienKetId;
    Integer bienTheId;
    Integer sanPhamId;
    String maSku;
    String maSanPhamKenh;
    String tenFcentric;
    String tenTrenSan;
    BigDecimal giaFcentric;
    BigDecimal giaTrenSan;
    boolean lechTen;
    boolean lechGia;
}
