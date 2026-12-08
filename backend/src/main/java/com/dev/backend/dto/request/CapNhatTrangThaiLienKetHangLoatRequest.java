package com.dev.backend.dto.request;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.*;
import lombok.experimental.FieldDefaults;

import java.util.List;

/**
 * Yêu cầu bật hoặc ngừng đồng bộ hàng loạt cho các SKU thuộc một kênh bán hàng.
 */
@AllArgsConstructor
@NoArgsConstructor
@Getter
@Setter
@Builder
@FieldDefaults(level = AccessLevel.PRIVATE)
public class CapNhatTrangThaiLienKetHangLoatRequest {

    @NotEmpty(message = "Danh sách SKU không được để trống")
    @Size(min = 1, max = 200, message = "Chỉ thao tác tối đa 200 SKU mỗi lần")
    List<@NotNull Integer> lienKetIds;

    @NotNull(message = "Trạng thái bật/ngừng đồng bộ không được để trống")
    Boolean choPhepDongBo;
}
