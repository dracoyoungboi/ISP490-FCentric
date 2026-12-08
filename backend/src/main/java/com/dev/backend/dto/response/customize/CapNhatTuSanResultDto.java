package com.dev.backend.dto.response.customize;

import lombok.*;
import lombok.experimental.FieldDefaults;

/**
 * Kết quả cập nhật chọn lọc tên hoặc giá bán từ sàn về dữ liệu gốc FCentric.
 */
@AllArgsConstructor
@NoArgsConstructor
@Getter
@Setter
@Builder
@FieldDefaults(level = AccessLevel.PRIVATE)
public class CapNhatTuSanResultDto {
    int soSanPhamCapNhat;
    int soBienTheCapNhat;
}
