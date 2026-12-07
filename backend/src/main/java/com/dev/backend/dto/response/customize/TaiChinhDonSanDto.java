package com.dev.backend.dto.response.customize;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

/**
 * Chi tiết tài chính đối soát của đơn hàng từ sàn TMĐT (lưu dưới dạng tag trong ghiChu, Zero-DDL).
 * Quy ước dấu: các khoản khấu trừ (giảm giá shop, phí vận chuyển thực tế, phụ phí, thuế, hoàn trả) mang dấu âm;
 * trợ giá từ sàn mang dấu dương.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class TaiChinhDonSanDto {

    public static final String TRANG_THAI_TAM_TINH = "TAM_TINH";
    public static final String TRANG_THAI_UOC_TINH_SAN = "UOC_TINH_SAN";
    public static final String TRANG_THAI_DA_QUYET_TOAN = "DA_QUYET_TOAN";

    private String kenh;
    private String trangThaiQuyetToan;
    private BigDecimal tienHangNiemYet;
    private BigDecimal giamGiaShop;
    private BigDecimal troGiaSan;
    private BigDecimal phiVanChuyenNguoiMua;
    private BigDecimal phiVanChuyenThucTe;
    private BigDecimal troGiaVanChuyenSan;
    private List<KhoanMuc> danhSachPhuPhi;
    private BigDecimal tongPhuPhiSan;
    private List<KhoanMuc> danhSachThue;
    private BigDecimal tongThueSan;
    private BigDecimal tienHoanTra;
    private BigDecimal doanhThuThucNhan;
    private BigDecimal tongKhachTra;
    private String capNhatLuc;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class KhoanMuc {
        private String ma;
        private String nhan;
        private BigDecimal soTien;
    }
}
