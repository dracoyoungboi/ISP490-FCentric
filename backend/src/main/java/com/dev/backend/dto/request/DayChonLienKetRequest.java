package com.dev.backend.dto.request;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.*;
import lombok.experimental.FieldDefaults;

import java.util.List;

/**
 * Yêu cầu đồng bộ chọn lọc cho một tập SKU đã liên kết của kênh bán hàng.
 */
@AllArgsConstructor
@NoArgsConstructor
@Getter
@Setter
@Builder
@FieldDefaults(level = AccessLevel.PRIVATE)
public class DayChonLienKetRequest {

    @NotEmpty(message = "Danh sách SKU cần đồng bộ không được để trống")
    @Size(min = 1, max = 200, message = "Chỉ thao tác tối đa 200 SKU mỗi lần")
    List<@NotNull Integer> lienKetIds;

    /**
     * Phạm vi đồng bộ: TON (chỉ đẩy tồn), GIA (cập nhật giá bán),
     * THONG_TIN_ANH (cập nhật thông tin & ảnh sản phẩm cha), TRON_BO (Thông tin + Giá + Tồn).
     * Để trống mặc định TON.
     */
    String phamVi;
}
