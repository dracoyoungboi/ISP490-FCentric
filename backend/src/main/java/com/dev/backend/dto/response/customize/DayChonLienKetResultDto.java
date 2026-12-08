package com.dev.backend.dto.response.customize;

import com.dev.backend.dto.response.entities.LienKetSanPhamDto;
import lombok.*;
import lombok.experimental.FieldDefaults;

import java.util.ArrayList;
import java.util.List;

/**
 * Kết quả đồng bộ chọn lọc cho danh sách SKU đã chọn trên kênh bán hàng.
 */
@AllArgsConstructor
@NoArgsConstructor
@Getter
@Setter
@Builder
@FieldDefaults(level = AccessLevel.PRIVATE)
public class DayChonLienKetResultDto {
    boolean chayNen;
    DongBoNgayDto phienNen;
    String phamVi;
    int tongYeuCau;
    int soThanhCong;
    int soLoi;
    int soBoQuaNgung;
    int soSanPhamCha;
    String loiKenh;
    @Builder.Default
    List<LienKetSanPhamDto> dongDaCapNhat = new ArrayList<>();
    @Builder.Default
    List<DongBoNgayDto.LoiSkuDto> dsLoi = new ArrayList<>();
}
