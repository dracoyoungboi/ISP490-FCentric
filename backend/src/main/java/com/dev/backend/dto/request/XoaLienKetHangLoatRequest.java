package com.dev.backend.dto.request;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.*;
import lombok.experimental.FieldDefaults;

import java.util.List;

/**
 * Yêu cầu hủy liên kết hàng loạt các SKU khỏi một gian hàng.
 */
@AllArgsConstructor
@NoArgsConstructor
@Getter
@Setter
@Builder
@FieldDefaults(level = AccessLevel.PRIVATE)
public class XoaLienKetHangLoatRequest {

    @NotEmpty(message = "Danh sách SKU cần hủy liên kết không được để trống")
    @Size(min = 1, max = 200, message = "Chỉ thao tác tối đa 200 SKU mỗi lần")
    List<@NotNull Integer> lienKetIds;
}
