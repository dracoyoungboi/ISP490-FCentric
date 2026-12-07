package com.dev.backend.dto.request;

import lombok.*;
import lombok.experimental.FieldDefaults;

@AllArgsConstructor
@Getter
@Setter
@NoArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE)
@Builder
public class SanPhamQuanAoBasicInfoUpdating {

    String tenSanPham;
    String moTa;
    String maVach;
    Integer danhMucId;
    /** null: để trống, dùng ngưỡng mặc định ở Cấu hình; 0: không báo sắp hết. */
    Integer mucTonToiThieu;
    // true = áp dụng mucTonToiThieu kể cả null (xóa trống ô); false = chỉ đổi khi có số (cách cũ, null là giữ nguyên).
    boolean capNhatMucTon;
    Integer thuongHieuId;
    // true = áp dụng thay đổi thương hiệu (null thuongHieuId = gỡ liên kết);
    // false = giữ nguyên liên kết hiện tại, bỏ qua thuongHieuId.
    boolean capNhatThuongHieu;
}