package com.dev.backend.dto.response.customize;

import lombok.*;
import lombok.experimental.FieldDefaults;

import java.util.List;

@AllArgsConstructor
@NoArgsConstructor
@Getter
@Setter
@Builder
@FieldDefaults(level = AccessLevel.PRIVATE)
public class TaiSanPhamResultDto {
    int soSku;
    int soMoi;
    int soCapNhat;
    Integer soKhongKhop;
    Integer soNgung;
    Boolean taiDuHet;
    List<SanPhamSanChuaLienKetDto> sanPhamMoiTrenSan;
    List<SanPhamSanSaiLechDto> saiLechDaLienKet;
}

