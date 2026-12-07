package com.dev.backend.dto.response.customize;

import lombok.*;
import lombok.experimental.FieldDefaults;

import java.util.List;

/**
 * Kết quả nhập và liên kết sản phẩm mới từ sàn về FCentric ở bước 2.
 */
@AllArgsConstructor
@NoArgsConstructor
@Getter
@Setter
@Builder
@FieldDefaults(level = AccessLevel.PRIVATE)
public class NhapSanPhamTuSanResultDto {
    int soSanPhamTaoMoi;
    int soBienTheTaoMoi;
    int soLienKetTaoMoi;
    int soMauSacTaoMoi;
    int soKichCoTaoMoi;
    int soChatLieuTaoMoi;
    List<String> danhSachThuocTinhMoi;
    int soBoQua;
}
