package com.dev.backend.services.impl.kiemke;

import com.dev.backend.dto.kiemke.KiemKeDto;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Phần hàng khách trả đang giữ tính cho phiếu nhập (màn Hàng chưa có kệ lọc theo phiếu, dòng nhắc trên phiếu) phải là phần
 * bù của phần lệch (HoanKeService.chiaLech): một lệnh không vừa nằm trong bảng vừa nằm trong khối lệch.
 */
class HangChuaCoKePhanKhachTraTest {

    private static KiemKeDto.HoanKe lenh(int id, int so, String lyDo, Integer chungTuId) {
        return new KiemKeDto.HoanKe(id, so, lyDo, chungTuId == null ? null : "PN-RET-" + chungTuId, chungTuId, null, null,
                Instant.parse("2026-11-30T00:00:00Z"));
    }

    /**
     * Lô còn 2 chưa có kệ; lệnh khách trả X (cũ, 2) và lệnh đơn hủy (mới, 2) — lệch 2. Phần lệch chia cũ trước rơi vào X,
     * nên phần trong bảng chia mới trước rơi vào đơn hủy: X không có phần nào trong bảng.
     */
    @Test
    void lenhKhacCuaLo_cungTruVaoPhanTrongBang_moiTruoc() {
        // Danh sách lệnh của màn (hoanKeTheoLo) xếp mới trước
        List<KiemKeDto.HoanKe> moiTruoc = List.of(lenh(20, 2, HangChuaCoKeService.LY_DO_HUY_DON, null),
                lenh(10, 2, HangChuaCoKeService.LY_DO_KHACH_TRA, 7));

        assertEquals(List.of(), HangChuaCoKeService.phanKhachTra(moiTruoc, null, 2));
        assertEquals(Map.of(10, 2), HoanKeService.chiaLech(List.of(new int[]{10, 2}, new int[]{20, 2}), 2));
    }

    /** Không lệch (lô còn 4 chưa có kệ): cả hai lệnh nằm trong bảng, X được đủ 2. */
    @Test
    void khongLech_lenhKhachTraDuocDuPhan() {
        List<KiemKeDto.HoanKe> moiTruoc = List.of(lenh(20, 2, HangChuaCoKeService.LY_DO_HUY_DON, null),
                lenh(10, 2, HangChuaCoKeService.LY_DO_KHACH_TRA, 7));

        List<KiemKeDto.PhanChungTu> phan = HangChuaCoKeService.phanKhachTra(moiTruoc, null, 4);

        assertEquals(1, phan.size());
        assertEquals(7, phan.get(0).phieuNhapId());
        assertEquals(2, phan.get(0).soLuong());
    }
}
