package com.dev.backend.dto.response.entities;

import lombok.*;
import lombok.experimental.FieldDefaults;

import java.math.BigDecimal;
import java.time.Instant;

@AllArgsConstructor
@NoArgsConstructor
@Getter
@Setter
@Builder
@FieldDefaults(level = AccessLevel.PRIVATE)
public class LienKetSanPhamDto {
    Integer id;
    String skuSan;
    String tenSanPhamSan;
    String tenBienTheSan;
    BigDecimal giaBanSan;
    /** true khi giá bán trên sàn khác giá bán FCentric */
    Boolean lechGia;
    Integer bienTheSanPhamId;
    /** Sản phẩm FCentric của biến thể (chỉ đọc, để giao diện gom các SKU cùng sản phẩm). */
    Integer sanPhamId;
    /** Đường dẫn ảnh đại diện của sản phẩm (ảnh chính, không có thì ảnh đầu); null nếu chưa có ảnh. */
    String anhDaiDien;
    String maSku;
    String tenSanPham;
    String tenBienThe;
    BigDecimal giaBan;
    BigDecimal soLuongKhaDung;
    /** Số tồn sàn đã nhận ở lần đẩy thành công gần nhất; null = chưa đẩy lần nào. */
    BigDecimal soLuongDaDay;
    /** Số tồn dự kiến sẽ đẩy lên sàn theo quy tắc & cấu hình kho hiện hành của kênh. */
    Integer soLuongSeDay;
    /** Thời điểm của lần đẩy thành công đó. */
    Instant ngayDayTonCuoi;
    Boolean choPhepDongBo;
    String trangThaiLienKet; // "da_lien_ket", "chua_lien_ket", "that_bai"
    Instant ngayDongBoCuoi;
    String chiTietLoi;
    Boolean infoDirty;
    Boolean priceDirty;
    Boolean imageDirty;
    Instant lastInfoSyncAt;
}

