package com.dev.backend.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.*;
import lombok.experimental.FieldDefaults;

import java.math.BigDecimal;
import java.util.List;

/**
 * Yêu cầu cập nhật chọn lọc tên sản phẩm hoặc giá bán từ sàn về dữ liệu gốc FCentric.
 */
@AllArgsConstructor
@NoArgsConstructor
@Getter
@Setter
@Builder
@FieldDefaults(level = AccessLevel.PRIVATE)
public class CapNhatTuSanRequest {

    @Valid
    @NotEmpty(message = "Danh sách cập nhật không được để trống")
    @Size(max = 200, message = "Chỉ cập nhật tối đa 200 dòng mỗi lần")
    List<MucCapNhatTuSan> mucs;

    @AllArgsConstructor
    @NoArgsConstructor
    @Getter
    @Setter
    @Builder
    @FieldDefaults(level = AccessLevel.PRIVATE)
    public static class MucCapNhatTuSan {
        @NotNull(message = "Mã liên kết không được để trống")
        Integer lienKetId;

        boolean capNhatTen;
        String tenMoi;
        boolean capNhatGia;
        BigDecimal giaMoi;
    }
}
