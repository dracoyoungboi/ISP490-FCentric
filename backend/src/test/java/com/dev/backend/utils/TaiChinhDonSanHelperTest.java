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
}
