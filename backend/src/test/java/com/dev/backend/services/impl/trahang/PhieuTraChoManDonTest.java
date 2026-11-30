package com.dev.backend.services.impl.trahang;

import com.dev.backend.dto.trahang.TraHangDto;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** Phiếu trả gửi kèm Chi tiết đơn bán hàng: vai trò kho không nhận phần tài khoản hoàn tiền, không ai nhận tên chủ TK. */
class PhieuTraChoManDonTest {

    private static TraHangDto.PhieuChiTiet phieu() {
        return new TraHangDto.PhieuChiTiet(4, "RET-20261130-0004", Instant.parse("2026-11-30T10:33:00Z"), "PN-RET-1", 9001,
                "SO2026112114", Instant.parse("2026-11-20T20:27:00Z"), "Cửa hàng Hà Nội", "Cửa hàng Hà Nội", false,
                "Nguyễn Thu Hà", "0912***678", "Anh Min", true, "Trần Quản Lý", "Khách quen", "chuyen_khoan",
                "Vietcombank", "****6789", "NGUYEN THU HA", "FT2633201", BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ZERO,
                new BigDecimal("80000.00"), "ghi chú", List.of());
    }

    @Test
    void banHang_giuTaiKhoanHoan_boTenChuTaiKhoan() {
        TraHangDto.PhieuChiTiet p = TraHangTaiQuayService.anChoManDon(phieu(), true);
        assertEquals("Vietcombank", p.nganHang());
        assertEquals("****6789", p.soTaiKhoan());
        assertEquals("FT2633201", p.maGiaoDich());
        assertEquals("Trần Quản Lý", p.nguoiDuyet());
        assertEquals("Khách quen", p.lyDoDuyet());
        assertNull(p.tenChuTaiKhoan());
        assertEquals(new BigDecimal("80000.00"), p.tongTienHoan());
    }

    @Test
    void vaiTroKho_boTaiKhoanHoanVaLyDoDuyet_giuSoTienVaCachHoan() {
        TraHangDto.PhieuChiTiet p = TraHangTaiQuayService.anChoManDon(phieu(), false);
        assertNull(p.nganHang());
        assertNull(p.soTaiKhoan());
        assertNull(p.maGiaoDich());
        assertNull(p.tenChuTaiKhoan());
        assertNull(p.nguoiDuyet());
        assertNull(p.lyDoDuyet());
        assertEquals("chuyen_khoan", p.phuongThucHoan());
        assertEquals(new BigDecimal("80000.00"), p.tongTienHoan());
        assertEquals("RET-20261130-0004", p.soPhieu());
        assertEquals(true, p.quaHan());
    }
}
