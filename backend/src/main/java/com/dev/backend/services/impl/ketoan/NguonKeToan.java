package com.dev.backend.services.impl.ketoan;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/**
 * Dữ liệu nguồn đọc từ CSDL để dựng chứng từ kế toán (KeToanNguonRepository). Chỉ là dữ liệu, không có quy tắc kế toán;
 * quy tắc nằm ở DungChungTuAmis.
 */
public final class NguonKeToan {

    private NguonKeToan() {
    }

    /**
     * Đơn bán đã ghi nhận doanh thu (trạng thái 3, 5). phuongThucPos: CASH / PAYOS / KET_HOP (tiền mặt + QR payOS) với
     * đơn tại quầy đã thu đủ, null với đơn khác. laShopify: đơn kéo từ Shopify (kênh SHOPIFY, có mã đơn kênh). soPhieuXuat: các phiếu xuất
     * đã xuất của đơn, theo thứ tự xuất. tienMatDaThu / nganHangDaThu: tiền thu theo phương thức của đơn tại quầy (để
     * báo kế toán cách tách đơn trả kết hợp). thueSuatHoaDon: thuế suất in trên hóa đơn bán hàng (mức chung chụp lúc chốt
     * đơn khi bật in thuế, chụp lại theo ngày giao khi xuất đủ hàng), null = hóa đơn không in thuế. maKenh: mã kênh bán
     * (POS, SHOPIFY, LAZADA, SHOPEE…, null với đơn bán thường) — để gom khách sàn thành một mã khách khi xuất.
     * daThanhToan: đơn ghi "đã thanh toán" trên F Centric — đơn bán thường không lưu cách thu nên vẫn xuất phải thu,
     * kèm việc lập phiếu thu.
     */
    public record DonBan(int id, String soDon, Instant ngayGiaoHang, String maKhachHang, String tenKhachHang,
                         String diaChiKhachHang, String maKho, BigDecimal tienHang,
                         BigDecimal phiVanChuyen, BigDecimal tongCong, String phuongThucPos, boolean laShopify,
                         String maDonKenh, String tenKenh, String soPhieuXuat, BigDecimal tienMatDaThu,
                         BigDecimal nganHangDaThu, BigDecimal thueSuatHoaDon, String maKenh, boolean daThanhToan) {

        public DonBan(int id, String soDon, Instant ngayGiaoHang, String maKhachHang, String tenKhachHang,
                      String diaChiKhachHang, String maKho, BigDecimal tienHang,
                      BigDecimal phiVanChuyen, BigDecimal tongCong, String phuongThucPos, boolean laShopify,
                      String maDonKenh, String tenKenh, String soPhieuXuat) {
            this(id, soDon, ngayGiaoHang, maKhachHang, tenKhachHang, diaChiKhachHang, maKho, tienHang,
                    phiVanChuyen, tongCong, phuongThucPos, laShopify, maDonKenh, tenKenh, soPhieuXuat, null, null, null,
                    null, false);
        }
    }

    /** Dòng hàng của đơn bán. thanhTien = soLuong × donGia (gồm thuế, trước giảm giá); tienGiamGia gồm thuế. */
    public record DongBan(int donId, String maSku, String tenHang, String donViTinh, Integer danhMucId,
                          BigDecimal soLuong, BigDecimal donGia, BigDecimal thanhTien, BigDecimal tienGiamGia) {
    }

    /** Phiếu nhập mua hàng đã hoàn tất. coHoaDon null = chưa nhập hóa đơn nhà cung cấp. */
    public record PhieuMua(int id, String soPhieu, Instant ngayNhap, String soDonMua, String maNhaCungCap,
                           String tenNhaCungCap, String diaChiNhaCungCap, String maSoThueNhaCungCap, String maKho,
                           Boolean coHoaDon, String mauSo, String kyHieu, String soHoaDon, LocalDate ngayHoaDon,
                           BigDecimal thueSuat) {
    }

    /** Dòng nhập (cộng các lô cùng mã hàng, cùng đơn giá): số lượng đạt kiểm tra, đơn giá đơn mua (gồm thuế). */
    public record DongMua(int phieuId, String maSku, String tenHang, String donViTinh, Integer danhMucId,
                          BigDecimal soLuong, BigDecimal donGia) {
    }

    /**
     * Một bước chuyển kho. loai = chuyen_kho_xuat (phiếu xuất chuyển kho PX-CK: kho nguồn → kho Hàng đang chuyển) hoặc
     * chuyen_kho_nhan (phiếu nhập PN-TRF / PN-RET của phiếu chuyển: kho Hàng đang chuyển → kho nhận).
     * soLenh: số lệnh điều động LDD-…, phiếu cũ không có lệnh thì số phiếu chuyển PX-TRF-…; laHoanVe: phiếu PN-RET
     * nhập lại kho xuất khi hủy giữa đường.
     */
    public record PhieuChuyen(String loai, int id, String soChungTu, Instant ngay, String soLenh, Instant ngayLenh,
                              String maKhoXuat, String tenKhoXuat, String maKhoNhap, String tenKhoNhap,
                              boolean laHoanVe) {
    }

    /** Dòng chuyển kho (cộng các lô cùng mã hàng). */
    public record DongChuyen(String loai, int phieuId, String maSku, String tenHang, String donViTinh,
                             BigDecimal soLuong) {
    }

    /** Tồn một lô ở một kho tại đầu ngày mốc (tồn hiện tại trừ ngược mọi giao dịch từ ngày mốc). */
    public record TonLo(String maKho, String maSku, String donViTinh, int loHangId, BigDecimal soLuong,
                        BigDecimal giaVon) {
    }

    public record HangHoa(String maSku, String tenHang, String donViTinh, Integer danhMucId, BigDecimal giaBan) {
    }

    public record KhachHangKt(String ma, String ten, String diaChi, String soDienThoai, String email) {
    }

    public record NhaCungCapKt(String ma, String ten, String diaChi, String maSoThue, String soDienThoai, String email,
                               String nguoiLienHe) {
    }

    public record KhoKt(String ma, String ten, String diaChi) {
    }

    /** Đơn đã giao kế toán (còn khóa) nhưng sau đó bị hoàn trả. */
    public record SauXuat(int donId, String soDon, String soLo) {
    }

    /**
     * Phiếu mua đã giao kế toán dạng chưa có hóa đơn ("Không kèm hóa đơn"), sau đó mới nhập hóa đơn ở phiếu nhập.
     * thueUoc: mức chung đã dùng để tách thuế lúc xuất (theo ngày nhập).
     */
    public record HoaDonSauXuat(int phieuId, String soPhieu, Instant ngayNhap, String soLo, boolean coHoaDon, String kyHieu,
                                String soHoaDon, LocalDate ngayHoaDon, BigDecimal thueSuat, BigDecimal thueUoc) {
        public HoaDonSauXuat voiThueUoc(BigDecimal ts) {
            return new HoaDonSauXuat(phieuId, soPhieu, ngayNhap, soLo, coHoaDon, kyHieu, soHoaDon, ngayHoaDon, thueSuat, ts);
        }
    }

    /**
     * Đơn đã giao kế toán (còn khóa) rồi bị hoàn trả, có ghi nhật ký lúc hoàn trả (từ 14/11/2026): dựng chứng từ Hàng bán
     * trả lại ngược đúng chứng từ bán. ngayHoan: lúc chuyển đơn sang Bị hoàn trả.
     */
    public record DonHoan(DonBan don, Instant ngayHoan, String maKhachBan) {
    }

    /**
     * Phiếu trả hàng tại quầy (phieu_tra_hang). donDaGiao: chứng từ bán của đơn gốc đang khóa trong một lô; laPos: đơn gốc
     * bán tại quầy (có pos_payment hoặc kênh POS). phuongThucHoan: tien_mat / chuyen_khoan. soPhieuNhap: phiếu PN-RET nhập
     * hàng đạt (null khi chỉ có hàng lỗi).
     */
    public record PhieuTraQuay(int id, String soPhieu, Instant ngay, int donId, String soDon, Instant ngayGiaoDon,
                               boolean donDaGiao, String maKhachHang, String tenKhachHang, String diaChiKhachHang,
                               String maKenh, boolean laPos, String maKhoNhan,
                               String soPhieuNhap, BigDecimal tongTienHoan, String phuongThucHoan, String maKhachBan) {
    }

    /** Dòng trả hàng: tiền hoàn đã gồm thuế (giá thực trả sau giảm giá của dòng gốc). tinhTrang: dat / loi. */
    public record DongTraQuay(int phieuId, String maSku, String tenHang, String donViTinh, Integer danhMucId,
                              BigDecimal soLuong, BigDecimal thanhTienHoan, String tinhTrang) {
    }

    /**
     * Một mã hàng ở một kho trong một chứng từ gốc của biến động kho, một chiều (huong tang / giam). Dựng phiếu nhập kho
     * khác (tăng) hoặc xuất kho khác (giảm). loaiThamChieu: phieu_dieu_chinh_kho / phieu_xuat_kho / phieu_nhap_kho; nhom như
     * BienDongKho. giaTri: tổng số lượng × giá vốn lô (đơn giá đơn mua, đã gồm thuế); thieuGia: số dòng sổ kho không có giá vốn.
     */
    public record DongKhoKhac(String huong, String loaiThamChieu, int idThamChieu, String soChungTu, String nhom,
                              Instant ngay, String ghiChu, String maKho, String maSku, String tenHang, String donViTinh,
                              BigDecimal soLuong, BigDecimal giaTri, int thieuGia) {
    }

    /**
     * Biến động kho không có chứng từ kế toán tương ứng, gộp theo chứng từ gốc và kho. nhom: kiem_ke / xuat_khac /
     * nhap_lai_ban_truoc_moc / nhap_hang_hoan / nhap_khac / ghi_giam_chuyen_kho / xuat_ban_khong_doanh_thu / khac. tang, giam: tổng số lượng tăng, giảm (đều không âm).
     * ghiChu: ghi chú phiếu nhập (phiếu hàng hoàn ghi phiếu xuất và đơn gốc), lý do của phiếu điều chỉnh, "Đơn …" của
     * phiếu xuất bán. phuongAn, soBienBan, soPhieuChuyen: phiếu ghi giảm hao hụt chuyển kho — cách xử lý chênh lệch
     * (bien_ban_giao_nhan.phuong_an_xu_ly: GIAO_BU_HANG / GHI_GIAM_HAO_HUT), biên bản giao nhận và phiếu chuyển; null với loại khác.
     * idDon: đơn bán của phiếu xuất bán (mở màn đơn từ màn Tạo lô xuất); null với loại khác.
     */
    public record BienDongKho(String nhom, String loaiThamChieu, Integer idThamChieu, String soChungTu, String maKho,
                              int soDong, BigDecimal tang, BigDecimal giam, Instant ngay, String ghiChu,
                              String phuongAn, String soBienBan, String soPhieuChuyen, Integer idDon) {
    }

    /** Tồn F Centric của một mã hàng ở một kho tại một thời điểm (cộng các lô). */
    public record TonMa(String maKho, String maSku, BigDecimal soLuong) {
    }

    /**
     * Chỗ sổ kho đứt chuỗi của một lô ở một kho: "số trước" của một dòng sổ khác "số sau" của dòng liền trước (ngay =
     * lúc của dòng sau, ngayTruoc = lúc của dòng trước), hoặc "số sau" của dòng cuối khác tồn hiện tại (ngay null, soTruoc =
     * tồn hiện tại). Tồn đã đổi mà không ghi sổ: lô xuất (tính theo sổ) lệch tồn F Centric đúng phần chênh.
     */
    public record SoKhoDut(String maKho, String maSku, int loHangId, Instant ngayTruoc, BigDecimal sauDongTruoc,
                           Instant ngay, BigDecimal soTruoc, String loaiThamChieu, Integer idThamChieu) {
        public BigDecimal chenh() {
            return soTruoc.subtract(sauDongTruoc);
        }
    }

    /** Lô xuất còn hiệu lực (không kéo cột tệp). */
    public record LoHieuLuc(int id, String soLo, String maBam) {
    }

    /** Chứng từ đã mở khóa của một lô: số chứng từ đã giao nằm trong tệp lô nhưng kế toán đã xóa trên AMIS. */
    public record ChungTuMoKhoa(int loId, String loai, String soChungTu) {
    }
}
