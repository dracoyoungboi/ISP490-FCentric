package com.dev.backend.services.impl.multitable;

import com.dev.backend.dto.response.DoanhThuChartDTO;
import com.dev.backend.repository.DoanhThuReportRepository;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Báo cáo doanh thu gồm thuế GTGT và phí giao: tiền hàng + phí vận chuyển = doanh thu ở mọi dòng, kể cả khi trong ngày
 * có hàng trả tại quầy và đơn sàn bị hoàn (đơn hoàn trừ cả phí giao, hàng trả tại quầy không có phí giao).
 */
class DoanhThuReportTienHangTest {

    private static BigDecimal d(long v) {
        return BigDecimal.valueOf(v);
    }

    @Test
    void tienHangCongPhiGiaoBangDoanhThu_khiCoHangTraVaDonHoan() {
        LocalDate ngay = LocalDate.of(2026, 12, 1);
        DoanhThuReportRepository repo = mock(DoanhThuReportRepository.class);
        // Bán trong ngày: đơn quầy 216.000 (không phí giao) + đơn sàn 300.000 (phí giao 20.000)
        List<DoanhThuChartDTO> ban = new ArrayList<>(List.of(
                new DoanhThuChartDTO("01/12", d(496_000), d(20_000), d(516_000), d(300_000), d(216_000), 2L, 1)));
        when(repo.baoCaoTheoNgay(any(), any(), any())).thenReturn(ban);
        // Trả trong ngày: hoàn tại quầy 108.000 + đơn sàn trên bị hoàn (300.000, tiền hàng 280.000)
        List<Object[]> tra = new ArrayList<>();
        tra.add(new Object[]{"2026-12-01", d(408_000), d(250_000), 1L, d(388_000)});
        when(repo.hangTraTheoNgay(any(), any(), any())).thenReturn(tra);

        DoanhThuChartDTO dong = new DoanhThuReportService(repo, null).layBaoCaoTheoNgay(ngay, ngay, null).get(0);

        assertEquals(0, d(108_000).compareTo(dong.getDoanhThu()), "doanh thu còn lại = tiền đơn quầy − tiền hoàn");
        assertEquals(0, d(108_000).compareTo(dong.getTienHang()));
        assertEquals(0, BigDecimal.ZERO.compareTo(dong.getPhiVanChuyen()), "phí giao của đơn hoàn bị trừ theo");
        assertEquals(0, dong.getTienHang().add(dong.getPhiVanChuyen()).compareTo(dong.getDoanhThu()),
                "tiền hàng + phí vận chuyển = doanh thu");
    }

    @Test
    void chiTraTaiQuay_phiGiaoGiuNguyen() {
        LocalDate ngay = LocalDate.of(2026, 12, 1);
        DoanhThuReportRepository repo = mock(DoanhThuReportRepository.class);
        List<DoanhThuChartDTO> ban = new ArrayList<>(List.of(
                new DoanhThuChartDTO("01/12", d(280_000), d(20_000), d(300_000), d(200_000), d(100_000), 1L, 1)));
        when(repo.baoCaoTheoNgay(any(), any(), any())).thenReturn(ban);
        List<Object[]> tra = new ArrayList<>();
        tra.add(new Object[]{"2026-12-01", d(50_000), d(30_000), 0L, d(50_000)});
        when(repo.hangTraTheoNgay(any(), any(), any())).thenReturn(tra);

        DoanhThuChartDTO dong = new DoanhThuReportService(repo, null).layBaoCaoTheoNgay(ngay, ngay, null).get(0);

        assertEquals(0, d(20_000).compareTo(dong.getPhiVanChuyen()), "trả tại quầy không hoàn phí giao");
        assertEquals(0, d(250_000).compareTo(dong.getDoanhThu()));
        assertEquals(0, dong.getTienHang().add(dong.getPhiVanChuyen()).compareTo(dong.getDoanhThu()));
    }
}
