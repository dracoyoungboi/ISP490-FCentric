package com.dev.backend.dto.response.customize;

import lombok.*;
import lombok.experimental.FieldDefaults;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * DTO đại diện cho nhiệm vụ cất hàng hoàn kệ (Put-away Task / Return to Stock)
 * phát sinh từ các đơn hàng bị hủy trong đợt nhặt hàng hoặc tại bàn đóng gói.
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE)
public class HangCanHoanKeDto {
    Integer id;
    String maNhiemVu;         // PA-20261012-001
    String soDonHang;          // SO-20261012-001 hoặc SHP-1001
    String maPickList;         // PL-20261012-001
    Integer phieuNhatId;       // Mở phiếu nhặt đã lấy hàng ra; null khi phiếu không còn
    Integer bienTheSanPhamId;
    String maSku;
    String tenSanPham;
    String phanLoai;           // Màu / Size
    String viTriKe;            // Kệ chính của lô (gợi ý cất về); null khi lệnh không có lô hoặc lô chưa có kệ ở kho
    Integer loHangId;          // null: lệnh cũ chỉ ghi mã hàng — cất xong bấm Đã cất (xác nhận) để đóng
    String maLo;
    /**
     * Mã các kệ ở kho của lệnh đang chứa hàng này, kệ chứa nhiều trước: lệnh có lô theo lô, lệnh cũ theo mã hàng (sổ kệ
     * cũ chưa bớt nên hàng vẫn ghi ở các kệ này — chỗ cất về). Rỗng khi không kệ nào chứa.
     */
    List<String> keDangChua;
    BigDecimal soLuong;        // Số lượng cần cất trả lại kệ
    /**
     * Lệnh có lô: phần "Xác nhận đã cất" nhả được — phần lệch của lô (lệnh chờ nhiều hơn hàng chưa có kệ vì sổ kệ bị sửa ở
     * nơi khác) chia cho lệnh này, cũ trước (HoanKeService.chiaLech). 0: không lệch, hàng phải cất bằng Xếp kệ. null: lệnh
     * không có lô.
     */
    Integer soLuongLech;
    /** Lệnh giữ hàng khách trả: phiếu nhập khách trả của lệnh (thay cho phiếu nhặt); null ở lệnh của phiếu nhặt. */
    Integer phieuNhapId;
    String soPhieuNhap;
    String loaiNguon;          // PUT_BACK_XE_DAY (Đang nhặt) hoặc RETURN_TO_STOCK_DONG_GOI (Bàn đóng gói)
    Instant thoiGianHuy;
    String trangThai;          // CHO_CAT_KE, DA_CAT_KE
    String lyDo;
}

