package com.dev.backend.dto.chuyenke;

import java.math.BigDecimal;
import java.util.List;

/**
 * Yêu cầu chốt chuyển kệ (BA bước 8–9): mọi dòng đi từ cùng một kệ nguồn; một lô tách cất nhiều kệ đích là nhiều dòng.
 * {@code keVuot}: các kệ đích quản lý kho / quản trị viên cho cất vượt sức chứa (Manager Override, BR-BIN-05), mỗi kệ
 * vượt tối đa 10% sức chứa và phiếu phải có ghi chú lý do; vai trò khác gửi kệ nào cũng bị từ chối. Kệ đích không có
 * trong danh sách vẫn kiểm sức chứa như thường.
 */
public record ChuyenKeYeuCau(Integer keNguonId, List<Dong> dong, String ghiChu, List<Integer> keVuot) {

    /** {@code soLuong} nhận số thập phân để báo lỗi số lẻ (khai Integer thì 1.5 bị cắt thành 1 im lặng). */
    public record Dong(Integer loHangId, Integer keDichId, BigDecimal soLuong) {
    }
}
