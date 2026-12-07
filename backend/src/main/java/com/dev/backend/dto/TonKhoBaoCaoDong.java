package com.dev.backend.dto;

import java.math.BigDecimal;

/**
 * Một dòng của màn Báo cáo tồn kho (GET /thong-ke-he-thong/ton-kho-tong-quan): số liệu của {@link TonKhoProjection} kèm
 * tình trạng máy chủ đã tính theo luật chung (PhanLoaiTonKho), để màn, tệp Excel và Tổng quan cùng một kết quả.
 *
 * @param mucTonToiThieu     mức đặt ở sản phẩm (null: để trống)
 * @param tonToiThieu        tồn tối thiểu đang áp dụng: mức của sản phẩm, để trống thì ngưỡng mặc định ở Cấu hình
 * @param tonToiThieuMacDinh true khi tonToiThieu lấy từ ngưỡng mặc định
 * @param coTheBan           số đem so: tồn khả dụng trừ hàng giữ cho đơn bán và phiếu chuyển chưa xuất; null khi không xét
 * @param tinhTrang          het_hang | thieu_hang | con_hang | dang_van_chuyen; null: không xét (kho chưa từng nhập mã,
 *                           mã ngừng kinh doanh, Kho Trung Chuyển đã hết)
 * @param tongGiaTri         null với người không được xem giá vốn (SRS 2.4.1, XemGiaVon)
 */
public record TonKhoBaoCaoDong(
        Integer bienTheId,
        String maSku,
        String maSanPham,
        String tenSanPham,
        String tenMau,
        String maSize,
        String tenChatLieu,
        Integer mucTonToiThieu,
        Integer tonToiThieu,
        boolean tonToiThieuMacDinh,
        Integer khoId,
        String tenKho,
        BigDecimal onHand,
        BigDecimal incoming,
        BigDecimal outgoing,
        BigDecimal freeToUse,
        BigDecimal coTheBan,
        String tinhTrang,
        BigDecimal tongGiaTri
) {
}
