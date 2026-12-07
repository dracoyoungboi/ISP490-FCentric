package com.dev.backend.dto.response.customize;

import lombok.*;
import lombok.experimental.FieldDefaults;

import java.util.ArrayList;
import java.util.List;

/**
 * Kết quả đẩy các sản phẩm đang có cờ thay đổi (dirty) theo kênh trong luồng Đồng bộ ngay.
 */
@AllArgsConstructor
@NoArgsConstructor
@Getter
@Setter
@Builder
@FieldDefaults(level = AccessLevel.PRIVATE)
public class DayThayDoiDirtyResultDto {
    int tongSanPham;
    int daXuLySanPham;
    int soCapNhatThongTin;
    int soCapNhatGia;
    int soLoiCapNhat;
    String loiKenh;
    @Builder.Default
    List<DongBoNgayDto.LoiSkuDto> dsLoi = new ArrayList<>();
}
