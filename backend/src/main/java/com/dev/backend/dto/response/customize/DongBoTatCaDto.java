package com.dev.backend.dto.response.customize;

import lombok.*;
import lombok.experimental.FieldDefaults;

import java.io.Serializable;
import java.util.List;
import java.util.Map;

/**
 * Ảnh chụp tổng hợp tiến độ nút "Đồng bộ tất cả" đa sàn (Task 5), dùng chung cho HTTP 202 và API polling.
 */
@AllArgsConstructor
@NoArgsConstructor
@Getter
@Setter
@Builder
@FieldDefaults(level = AccessLevel.PRIVATE)
public class DongBoTatCaDto implements Serializable {

    boolean dangChay;
    int tongKenh;
    int kenhDangChay;
    int kenhXong;
    int kenhLoi;
    List<String> kenhBoQuaTamNgung;
    Map<String, DongBoNgayDto> phienTheoKenh;
}
