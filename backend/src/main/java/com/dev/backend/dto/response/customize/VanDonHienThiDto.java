package com.dev.backend.dto.response.customize;

import java.util.List;

/**
 * DTO phục vụ hiển thị và in trực tiếp tem vận đơn sàn (AWB) trên trình duyệt mà không phụ thuộc iframe PDF.
 *
 * @param loai      "anh" (danh sách trang PNG), "html" (HTML gốc từ sàn/nội bộ), hoặc "pdf" (fallback base64)
 * @param trangAnh  Danh sách data URL PNG theo từng trang khi loai = "anh"
 * @param html      Nội dung HTML khi loai = "html"
 * @param pdfBase64 Dữ liệu PDF mã hóa Base64 để tải xuống/mở tab mới khi cần
 * @param tenTep    Tên tệp gợi ý khi tải xuống
 */
public record VanDonHienThiDto(
        String loai,
        List<String> trangAnh,
        String html,
        String pdfBase64,
        String tenTep
) {}
