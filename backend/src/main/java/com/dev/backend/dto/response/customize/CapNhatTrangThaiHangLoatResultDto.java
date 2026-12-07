package com.dev.backend.dto.response.customize;

import com.dev.backend.dto.response.entities.LienKetSanPhamDto;
import lombok.*;
import lombok.experimental.FieldDefaults;

import java.util.ArrayList;
import java.util.List;

/**
 * Kết quả bật hoặc ngừng đồng bộ hàng loạt cho các SKU đã chọn.
 */
@AllArgsConstructor
@NoArgsConstructor
@Getter
@Setter
@Builder
@FieldDefaults(level = AccessLevel.PRIVATE)
public class CapNhatTrangThaiHangLoatResultDto {
    int tongYeuCau;
    int soDaDoi;
    int soBoQua;
    int soLoi;
    @Builder.Default
    List<LienKetSanPhamDto> dongDaCapNhat = new ArrayList<>();
}
