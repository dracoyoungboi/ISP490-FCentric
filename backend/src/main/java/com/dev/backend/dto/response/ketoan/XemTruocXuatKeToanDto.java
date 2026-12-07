package com.dev.backend.dto.response.ketoan;

import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * Kết quả bước "Kiểm tra" trước khi tạo lô: số chứng từ và tiền theo loại, lỗi chặn (chứng từ để lại lô sau), cảnh
 * báo (vẫn xuất), phát sinh sau khi xuất (đơn đã xuất rồi bị hoàn trả) và đối chiếu doanh thu với Báo cáo doanh thu.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class XemTruocXuatKeToanDto {
    private LocalDate ngayMoc;
    private LocalDate denNgay;
    /** Ngày hạch toán sớm nhất trong lô (null khi lô chỉ có danh mục / rỗng). */
    private LocalDate tuNgay;
    private boolean coTonDauKy;
    private List<TongHopLoai> tongHop;
    private List<VanDe> loiChan;
    private List<VanDe> canhBao;
    private List<VanDe> phatSinhSauXuat;
    private DoiChieu doiChieu;
    /** Có ít nhất một chứng từ (hoặc tồn đầu kỳ) để tạo lô. */
    private boolean coTheTaoLo;
    /** Lý do không tạo được lô (chưa đặt ngày mốc, ngày "xuất đến hết" sai, không có gì mới) — null khi tạo được. */
    private String lyDoKhongTheTao;
    /**
     * Dấu vết nội dung lô lúc kiểm tra (chứng từ, tiền, số dòng). Gửi lại khi tạo lô: dữ liệu đổi giữa lúc xem và lúc
     * bấm tạo thì máy chủ từ chối, để lô tạo ra đúng như người dùng đã xem.
     */
    private String dauVet;
    /** Biến động kho từ sau lô trước không có chứng từ kế toán tương ứng (kiểm kê, xuất khác…): kế toán lập tay. */
    private List<VanDe> bienDongKho;
    /**
     * Kiểm khớp tồn: kho × mã hàng có tồn F Centric tại ngày chốt khác tồn cộng từ chứng từ đã giao ở mọi lô và chứng từ
     * của lô này (đúng những gì AMIS có sau khi nhập), và chỗ sổ kho đứt chuỗi. Rỗng = AMIS khớp F Centric.
     */
    private List<VanDe> khopTon;
    /**
     * Các tệp Excel kế toán nhập vào AMIS, đúng thứ tự trong 00_HUONG_DAN.txt của lô (danh mục trước, chứng từ sau).
     * Màn tạo lô hiện danh sách này để người tạo lô thấy trước kế toán sẽ nhập những gì.
     */
    private List<TepNhap> tepNhap;

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class TongHopLoai {
        private String loai;
        private String ten;
        private int soChungTu;
        private int soDong;
        private BigDecimal truocThue;
        private BigDecimal thue;
        /** Thuế của phiếu mua chưa có hóa đơn, kế toán ghi khi Nhận hóa đơn trên AMIS. */
        private BigDecimal thueChoHoaDon;
        private BigDecimal tongCong;
        /** Tên tệp Excel chứa các chứng từ loại này trong tệp nén (vd. 30_BanHang_20261112_20261112.xlsx). */
        private String tenTep;
    }

    /** Một tệp Excel trong lô: tên tệp, nơi nhập trên AMIS, dòng tiêu đề, lưu ý khi ghép cột (null = không có). */
    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class TepNhap {
        private String ten;
        private String noiNhap;
        private int dongTieuDe;
        private String luuY;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class VanDe {
        private String loai;
        private Integer idNguon;
        private String soChungTu;
        private String noiDung;
        /** Mã việc kế toán (services/impl/ketoan/ViecKeToan), null = xem lại; màn Tạo lô xếp theo mã này. */
        private String viec;
        /** Số liệu tách sẵn để hiện thành cột: maKho, soLuong (âm = giảm), soDon, phieuXuat, cap, giaTri, thue… */
        private Map<String, Object> chiTiet;
    }

    /**
     * Doanh thu (tổng tiền khách trả của đơn trạng thái 3, 5: gồm thuế GTGT và phí giao, như Báo cáo doanh thu) từ ngày mốc
     * đến ngày chốt, so với phần đã giao kế toán ở các lô trước + phần trong lô này + phần bị chặn. chenhLech khác 0 khi
     * có đơn đã xuất rồi bị hoàn trả (báo cáo bỏ đơn đó, kế toán vẫn có), xem phatSinhSauXuat. thueTrongLo: thuế GTGT
     * của lô (bán trừ trả lại); doanhThuChuaThueTrongLo = doanhThuTrongLo − thueTrongLo, số AMIS ghi vào doanh thu.
     */
    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class DoiChieu {
        private BigDecimal doanhThuBaoCao;
        private BigDecimal doanhThuLoTruoc;
        private BigDecimal doanhThuTrongLo;
        private BigDecimal doanhThuBiChan;
        private BigDecimal chenhLech;
        private BigDecimal thueTrongLo;
        private BigDecimal doanhThuChuaThueTrongLo;
    }
}
