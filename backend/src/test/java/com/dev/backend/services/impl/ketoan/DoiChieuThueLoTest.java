package com.dev.backend.services.impl.ketoan;

import com.dev.backend.entities.ChungTuXuatKeToan;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Đối chiếu doanh thu của lô xuất: doanh thu gồm thuế (như Báo cáo doanh thu) trừ thuế GTGT của lô ra doanh thu chưa
 * thuế AMIS ghi vào tài khoản doanh thu.
 */
class DoiChieuThueLoTest {

    private static final LocalDate NGAY = LocalDate.of(2026, 11, 30);

    private static DungChungTuAmis.ChungTu ct(String loai, long tong, long truocThue, long thue) {
        return new DungChungTuAmis.ChungTu(loai, 1, "CT", NGAY, BigDecimal.valueOf(tong), BigDecimal.valueOf(truocThue),
                BigDecimal.valueOf(thue), 1);
    }

    @Test
    void thueThuan_banTruTraLai_boQuaChungTuKho() {
        List<DungChungTuAmis.ChungTu> ds = List.of(
                ct(ChungTuXuatKeToan.LOAI_BAN_HANG, 150_000, 138_889, 11_111),
                ct(ChungTuXuatKeToan.LOAI_BAN_HANG, 90_000, 83_333, 6_667),
                ct(ChungTuXuatKeToan.LOAI_TRA_LAI_QUAY, 120_000, 111_111, 8_889),
                ct(ChungTuXuatKeToan.LOAI_TRA_LAI_DON, 30_000, 27_778, 2_222),
                // Phiếu kho, mua hàng không thuộc doanh thu
                ct("mua_hang", 1_000_000, 925_926, 74_074),
                ct("nhap_khac_pnk", 50_000, 46_296, 0));

        BigDecimal doanhThu = XuatKeToanService.doanhThuThuan(ds);
        BigDecimal thue = XuatKeToanService.thueThuan(ds);

        assertEquals(new BigDecimal("90000"), doanhThu);
        assertEquals(new BigDecimal("6667"), thue);
        // Chưa thuế = bán trước thuế trừ trả lại trước thuế
        assertEquals(new BigDecimal("83333"), doanhThu.subtract(thue));
    }

    @Test
    void thueThuan_khongCoChungTu_bang0() {
        assertEquals(BigDecimal.ZERO, XuatKeToanService.thueThuan(List.of()));
    }
}
