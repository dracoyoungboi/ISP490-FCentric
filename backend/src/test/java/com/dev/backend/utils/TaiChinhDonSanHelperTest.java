package com.dev.backend.utils;

import com.dev.backend.dto.response.customize.TaiChinhDonSanDto;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class TaiChinhDonSanHelperTest {

    @Test
    void upsertVaExtract_baoToanTagKhacVaGiaiMaDung() {
        TaiChinhDonSanDto dto = TaiChinhDonSanDto.builder()
                .kenh("SHOPEE")
                .trangThaiQuyetToan(TaiChinhDonSanDto.TRANG_THAI_DA_QUYET_TOAN)
                .tienHangNiemYet(new BigDecimal("120000"))
                .phiVanChuyenNguoiMua(BigDecimal.ZERO)
                .phiVanChuyenThucTe(new BigDecimal("-16500"))
                .troGiaVanChuyenSan(new BigDecimal("16500"))
                .danhSachPhuPhi(List.of(
                        TaiChinhDonSanDto.KhoanMuc.builder()
                                .ma("commission_fee")
                                .nhan("Phí cố định")
                                .soTien(new BigDecimal("-19800"))
                                .build()
                ))
                .tongPhuPhiSan(new BigDecimal("-31296"))
                .tongThueSan(new BigDecimal("-1800"))
                .doanhThuThucNhan(new BigDecimal("86904"))
                .tongKhachTra(new BigDecimal("100000"))
                .build();

        String goc = "[VẬN ĐƠN: SPXVN123] | [COD: 100000] | Đơn hàng Shopee";
        String daGan = TaiChinhDonSanHelper.upsert(goc, dto);

        assertTrue(daGan.contains("[VẬN ĐƠN: SPXVN123]"));
        assertTrue(daGan.contains("[COD: 100000]"));
        assertTrue(daGan.contains("[TAI_CHINH_SAN:"));
        assertTrue(TaiChinhDonSanHelper.isDaQuyetToan(daGan));

        Optional<TaiChinhDonSanDto> extracted = TaiChinhDonSanHelper.extract(daGan);
        assertTrue(extracted.isPresent());
        assertEquals(new BigDecimal("120000"), extracted.get().getTienHangNiemYet());
        assertEquals(new BigDecimal("86904"), extracted.get().getDoanhThuThucNhan());
        assertEquals(new BigDecimal("100000"), extracted.get().getTongKhachTra());
        assertEquals(1, extracted.get().getDanhSachPhuPhi().size());

        String daLoc = TaiChinhDonSanHelper.stripFromNote(daGan);
        assertFalse(daLoc.contains("[TAI_CHINH_SAN:"));
        assertTrue(daLoc.contains("[VẬN ĐƠN: SPXVN123]"));
        assertTrue(daLoc.contains("[COD: 100000]"));
    }

    @Test
    void laQuyetToanGiaKhongDongVaMergeGiuMetadataCu() {
        TaiChinhDonSanDto giaKhong = TaiChinhDonSanDto.builder()
                .kenh("TIKTOK_SHOP")
                .trangThaiQuyetToan(TaiChinhDonSanDto.TRANG_THAI_DA_QUYET_TOAN)
                .tienHangNiemYet(new BigDecimal("80000"))
                .doanhThuThucNhan(BigDecimal.ZERO)
                .build();
        assertTrue(TaiChinhDonSanHelper.laQuyetToanGiaKhongDong(giaKhong, 8));
        assertFalse(TaiChinhDonSanHelper.laQuyetToanGiaKhongDong(giaKhong, 4));
        String noteGia = TaiChinhDonSanHelper.upsert("Đơn TTS", giaKhong);
        assertFalse(TaiChinhDonSanHelper.isDaQuyetToanThucSu(noteGia, 8));
        assertTrue(TaiChinhDonSanHelper.isDaQuyetToanThucSu(noteGia, 4));

        TaiChinhDonSanDto cu = TaiChinhDonSanDto.builder()
                .kenh("TIKTOK_SHOP")
                .tienHangNiemYet(new BigDecimal("80000"))
                .troGiaSan(new BigDecimal("14500"))
                .troGiaVanChuyenSan(new BigDecimal("19700"))
                .tongKhachTra(new BigDecimal("65500"))
                .build();
        TaiChinhDonSanDto moi = TaiChinhDonSanDto.builder()
                .trangThaiQuyetToan(TaiChinhDonSanDto.TRANG_THAI_DA_QUYET_TOAN)
                .doanhThuThucNhan(new BigDecimal("64000"))
                .build();
        TaiChinhDonSanDto merged = TaiChinhDonSanHelper.mergeGiuMetadataCu(cu, moi);
        assertEquals("TIKTOK_SHOP", merged.getKenh());
        assertEquals(new BigDecimal("80000"), merged.getTienHangNiemYet());
        assertEquals(new BigDecimal("14500"), merged.getTroGiaSan());
        assertEquals(new BigDecimal("19700"), merged.getTroGiaVanChuyenSan());
        assertEquals(new BigDecimal("65500"), merged.getTongKhachTra());
    }
}
