package com.dev.backend.services.impl.ketoan;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Chứng từ bán lấy tổng cộng của đơn (số khách trả) làm chuẩn khi tổng dòng, tiền hàng, phí, tổng cộng lệch nhau. */
class DieuChinhTongTest {

    private static BigDecimal n(String v) {
        return new BigDecimal(v);
    }

    private static void kiem(DungChungTuAmis.DieuChinhTong dc, String giamDong, String giamPhi, String phiThem) {
        assertEquals(0, n(giamDong).compareTo(dc.giamDong()), "giamDong");
        assertEquals(0, n(giamPhi).compareTo(dc.giamPhi()), "giamPhi");
        assertEquals(0, n(phiThem).compareTo(dc.phiThem()), "phiThem");
    }

    @Test
    void khopNhauThiKhongDieuChinh() {
        kiem(DungChungTuAmis.dieuChinhTong(n("120000"), n("120000"), n("25000"), n("145000")), "0", "0", "0");
    }

    @Test
    void khachTraNhieuHonGhiThemVaoPhi() {
        // SHP-1016: dòng 120k, phí 25k, tổng 150k
        kiem(DungChungTuAmis.dieuChinhTong(n("120000"), n("120000"), n("25000"), n("150000")), "0", "0", "5000");
        // LZD-530304632472563: dòng 375k, tiền hàng 400k, không phí, tổng 400k
        kiem(DungChungTuAmis.dieuChinhTong(n("375000"), n("400000"), n("0"), n("400000")), "0", "0", "25000");
    }

    @Test
    void khachTraItHonGiamPhiTruocRoiDenDong() {
        // SHP-261120S3WBWNQG: dòng 120k, phí 16,5k, tổng 100k → giảm hết phí, 20k còn lại vào dòng hàng
        kiem(DungChungTuAmis.dieuChinhTong(n("120000"), n("120000"), n("16500"), n("100000")), "20000", "16500", "0");
    }

    @Test
    void shopifyCuVaMaGiamPhiShipGiuNhuTruoc() {
        // Tổng dòng 200k, tiền hàng 180k (giảm dòng chưa lưu), phí 30k, khách trả 200k (giảm phí ship 10k)
        kiem(DungChungTuAmis.dieuChinhTong(n("200000"), n("180000"), n("30000"), n("200000")), "20000", "10000", "0");
    }
}
