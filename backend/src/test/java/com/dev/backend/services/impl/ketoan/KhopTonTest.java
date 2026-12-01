package com.dev.backend.services.impl.ketoan;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

/** Cộng tồn từ dòng chứng từ của lô (trong bộ nhớ và đọc lại tệp nén đã giao), so với tồn F Centric. */
class KhopTonTest {

    private static Map<String, Object> dong(Object... cap) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i + 1 < cap.length; i += 2) m.put((String) cap[i], cap[i + 1]);
        return m;
    }

    private static BigDecimal n(int v) {
        return BigDecimal.valueOf(v);
    }

    private static final KhopTon.Khoa TONG_A = new KhopTon.Khoa("KHO_TONG", "A");
    private static final KhopTon.Khoa HN_A = new KhopTon.Khoa("KHO_HN", "A");

    private static List<DungChungTuAmis.Tep> tepMau() {
        return List.of(
                new DungChungTuAmis.Tep("05_TonDauKy", HoSoAmis.TON_DAU_KY,
                        List.of(dong("Mã kho", "KHO_TONG", "Mã hàng", "A", "Số lượng", n(10)))),
                new DungChungTuAmis.Tep("10_MuaHang", HoSoAmis.MUA_HANG,
                        List.of(dong("Số phiếu nhập", "PN-1", "Mã hàng", "A", "Mã kho", "KHO_TONG", "Số lượng", n(5)))),
                new DungChungTuAmis.Tep("20_ChuyenKho", HoSoAmis.CHUYEN_KHO,
                        List.of(dong("Số chứng từ", "CK-1", "Mã hàng", "A", "Xuất tại kho", "KHO_TONG", "Nhập tại kho", "KHO_HN",
                                "Số lượng", n(3)))),
                new DungChungTuAmis.Tep("25_XuatKhoKhac", HoSoAmis.XUAT_KHO,
                        List.of(dong("Số chứng từ", "XK-1", "Mã hàng", "A", "Mã kho", "KHO_HN", "Số lượng", n(1)))),
                new DungChungTuAmis.Tep("30_BanHang", HoSoAmis.BAN_HANG, List.of(
                        dong("Số chứng từ", "SO-1", "Mã hàng", "A", "Mã kho", "KHO_TONG", "Số lượng", n(4)),
                        // dòng phí vận chuyển: không có mã kho, không đổi tồn
                        dong("Số chứng từ", "SO-1", "Mã hàng", "VC", "Số lượng", n(1)))),
                new DungChungTuAmis.Tep("23_HangTraLai", HoSoAmis.TRA_LAI, List.of(
                        dong("Số chứng từ", "TL-1", "Mã hàng", "A", "Mã kho", "KHO_TONG", "Số lượng", n(2)),
                        // hàng lỗi / trả lại không kèm phiếu nhập: không có mã kho
                        dong("Số chứng từ", "TL-1-L", "Mã hàng", "A", "Số lượng", n(7)))),
                new DungChungTuAmis.Tep("04_VatTuHangHoa", HoSoAmis.VAT_TU_HANG_HOA,
                        List.of(dong("Mã hàng", "A"))));
    }

    @Test
    void congTheoChieuCuaTungMau() {
        Map<KhopTon.Khoa, BigDecimal> tong = KhopTon.cong(KhopTon.dongTon(tepMau()));
        assertEquals(0, n(10 + 5 - 3 - 4 + 2).compareTo(tong.get(TONG_A)));
        assertEquals(0, n(3 - 1).compareTo(tong.get(HN_A)));
        assertEquals(2, tong.size());
    }

    @Test
    void docLaiTepNenGiongDongTrongBoNho() throws IOException {
        ByteArrayOutputStream ra = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(ra)) {
            zip.putNextEntry(new ZipEntry("00_HUONG_DAN.txt"));
            zip.write("x".getBytes());
            for (DungChungTuAmis.Tep t : tepMau()) {
                zip.putNextEntry(new ZipEntry(t.ten() + "_01112026_02112026.xlsx"));
                zip.write(GhiTepAmis.ghi(HoSoAmis.mau(t.mau()), t.dong(), List.of("dòng hướng dẫn")));
            }
        }
        List<KhopTon.Dong> doc = KhopTon.docLo(ra.toByteArray());
        Map<KhopTon.Khoa, BigDecimal> mong = KhopTon.cong(KhopTon.dongTon(tepMau()));
        Map<KhopTon.Khoa, BigDecimal> thuc = KhopTon.cong(doc);
        assertEquals(mong.keySet(), thuc.keySet());
        mong.forEach((k, v) -> assertEquals(0, v.compareTo(thuc.get(k)), k.toString()));
        assertTrue(doc.stream().anyMatch(d -> "SO-1".equals(d.soChungTu())));
        assertTrue(doc.stream().anyMatch(d -> "PN-1".equals(d.soChungTu())));
    }

    @Test
    void tepHangTraLaiTenCuVanDoc() {
        assertEquals(HoSoAmis.TRA_LAI, KhopTon.mauTheoTen("31_HangTraLai_01112026_02112026.xlsx"));
        assertEquals(HoSoAmis.TRA_LAI, KhopTon.mauTheoTen("23_HangTraLai.xlsx"));
        assertNull(KhopTon.mauTheoTen("90_DoiChieu.xlsx"));
        assertNull(KhopTon.mauTheoTen("04_VatTuHangHoa.xlsx"));
    }

    @Test
    void chiBaoKhoMaLech() {
        Map<KhopTon.Khoa, BigDecimal> fc = Map.of(TONG_A, n(10), HN_A, n(2));
        Map<KhopTon.Khoa, BigDecimal> ct = Map.of(TONG_A, n(7), HN_A, new BigDecimal("2.00"),
                new KhopTon.Khoa("KHO_TRANSIT", "A"), n(8));
        List<KhopTon.Lech> lech = KhopTon.soSanh(fc, ct);
        assertEquals(2, lech.size());
        assertEquals("KHO_TONG", lech.get(0).maKho());
        assertEquals(0, n(3).compareTo(lech.get(0).chenh()));
        assertEquals("KHO_TRANSIT", lech.get(1).maKho());
        assertEquals(0, n(-8).compareTo(lech.get(1).chenh()));
    }
}
