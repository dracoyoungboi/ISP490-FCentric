package com.dev.backend.dto.email;

import java.util.List;

/**
 * M1 · Xác nhận đặt hàng. Khối Thông tin xuất hóa đơn lấy từ cửa hàng lúc gửi (không nằm trong record).
 *
 * @param ngayChapNhan    "19/10/2026"
 * @param tongTienBangChu null khi không đọc được (tổng có phần lẻ): bỏ cụm "Bằng chữ"
 * @param hanGiaoCu       hạn giao trong yêu cầu báo giá khi lúc chấp nhận đã đổi sang hạn mới ("12/12/2026"); null khi
 *                        hạn không đổi
 */
public record XacNhanDatHangEmail(String tenNhaCungCap, String maDon, String thoiDiemBaoGia, String tenKho,
                                  String diaChiKho, String ngayCanGiao, String ngayChapNhan,
                                  List<DongSanPhamEmail> dong, String tongSoLuong, String tongTien,
                                  String tongTienBangChu, String ghiChuNhaCungCap, String hanGiaoCu) {
    public XacNhanDatHangEmail {
        dong = List.copyOf(dong);
    }
}
