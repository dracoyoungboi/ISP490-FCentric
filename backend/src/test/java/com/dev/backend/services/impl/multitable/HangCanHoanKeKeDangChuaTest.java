package com.dev.backend.services.impl.multitable;

import com.dev.backend.config.SecurityContextHolder;
import com.dev.backend.constant.variables.IRoleType;
import com.dev.backend.dto.response.customize.HangCanHoanKeDto;
import com.dev.backend.dto.response.entities.NguoiDungAuthInfo;
import com.dev.backend.entities.BienTheSanPham;
import com.dev.backend.entities.CanhBao;
import com.dev.backend.entities.DanhSachNhatHang;
import com.dev.backend.entities.Kho;
import com.dev.backend.entities.LoHang;
import com.dev.backend.entities.PhieuNhapKho;
import com.dev.backend.repository.CanhBaoRepository;
import com.dev.backend.repository.DanhSachNhatHangRepository;
import com.dev.backend.repository.PhieuNhapKhoRepository;
import com.dev.backend.repository.TonKhoViTriRepository;
import com.dev.backend.services.impl.kiemke.HoanKeService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Danh sách lệnh hoàn kệ (màn Hàng chưa có kệ, khối lời nhắc cũ): mỗi lệnh kèm phiếu nhặt để mở và các kệ ở kho đang chứa
 * hàng của lệnh (chỗ cất về) — lệnh cũ theo mã hàng, lệnh có lô theo lô; kệ chứa nhiều trước.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class HangCanHoanKeKeDangChuaTest {

    private static final int KHO = 22;
    private static final int BT_CU = 110;
    private static final int BT_LO = 98;
    private static final int LO = 78;
    private static final int PL = 501;

    @Mock private CanhBaoRepository canhBaoRepository;
    @Mock private DanhSachNhatHangRepository danhSachNhatHangRepository;
    @Mock private TonKhoViTriRepository tonKhoViTriRepository;
    @Mock private HoanKeService hoanKeService;
    @Mock private PhieuNhapKhoRepository phieuNhapKhoRepository;

    @InjectMocks
    private NhatHangServiceImpl service;

    private Kho kho;
    private BienTheSanPham btCu, btLo;
    private LoHang lo;

    @BeforeEach
    void setUp() {
        kho = Kho.builder().id(KHO).tenKho("Kho tổng").build();
        btCu = BienTheSanPham.builder().id(BT_CU).maSku("AK-S").build();
        btLo = BienTheSanPham.builder().id(BT_LO).maSku("AK-M").build();
        lo = LoHang.builder().id(LO).maLo("HJK").bienTheSanPham(btLo).build();
        when(danhSachNhatHangRepository.findById(PL))
                .thenReturn(Optional.of(DanhSachNhatHang.builder().id(PL).maPickList("PL-20261015-002").build()));
        SecurityContextHolder.setUser(NguoiDungAuthInfo.builder().id(1).vaiTro(Set.of(IRoleType.quan_tri_vien)).build());
    }

    @AfterEach
    void dangXuat() {
        SecurityContextHolder.clear();
    }

    private CanhBao lenh(int id, BienTheSanPham bt, LoHang loHang) {
        return CanhBao.builder().id(id).bienTheSanPham(bt).loHang(loHang).kho(kho).soLuongHienTai(BigDecimal.ONE)
                .nguongCanhBao(BigDecimal.valueOf(PL)).ngayCanhBao(Instant.parse("2026-10-15T07:03:20Z")).trangThai(0).build();
    }

    @Test
    @DisplayName("Lệnh cũ theo mã hàng, lệnh có lô theo lô; kệ chứa nhiều trước, bằng số thì theo mã kệ; kèm id phiếu nhặt")
    void keDangChua_theoMaHangHoacLo_nhieuTruoc() {
        when(canhBaoRepository.findByKhoIdAndLoaiCanhBaoAndTrangThai(KHO, "HOAN_KE_CHO_CAT", 0))
                .thenReturn(List.of(lenh(2, btCu, null), lenh(3, btLo, lo)));
        // Truy vấn trả theo mã kệ: A-01-01 1, A-02-03 47, B-01-01 47
        when(tonKhoViTriRepository.keCuaBienTheTheoKho(eq(KHO), eq(Set.of(BT_CU)))).thenReturn(List.of(
                new Object[]{BT_CU, "A-01-01", 1L},
                new Object[]{BT_CU, "A-02-03", 47L},
                new Object[]{BT_CU, "B-01-01", 47L}));
        when(tonKhoViTriRepository.keCuaLoTheoKho(eq(KHO), eq(Set.of(LO)))).thenReturn(List.of(
                new Object[]{LO, 78, "A-02-03", 10},
                new Object[]{LO, 79, "A-03-02", 9}));

        List<HangCanHoanKeDto> ds = service.getDanhSachHangCanHoanKe(KHO);

        assertEquals(List.of("A-02-03", "B-01-01", "A-01-01"), ds.get(0).getKeDangChua());
        assertEquals(PL, ds.get(0).getPhieuNhatId());
        assertEquals("PL-20261015-002", ds.get(0).getMaPickList());
        assertNull(ds.get(0).getLoHangId());
        assertEquals(List.of("A-02-03", "A-03-02"), ds.get(1).getKeDangChua());
        assertEquals(LO, ds.get(1).getLoHangId());
    }

    @Test
    @DisplayName("Không kệ nào chứa: danh sách rỗng; không có lệnh thì không truy vấn sổ kệ")
    void keDangChua_rongVaKhongTruyVanThua() {
        when(canhBaoRepository.findByKhoIdAndLoaiCanhBaoAndTrangThai(KHO, "HOAN_KE_CHO_CAT", 0))
                .thenReturn(List.of(lenh(2, btCu, null)));
        when(tonKhoViTriRepository.keCuaBienTheTheoKho(any(), any())).thenReturn(List.of());

        assertEquals(List.of(), service.getDanhSachHangCanHoanKe(KHO).get(0).getKeDangChua());
        verify(tonKhoViTriRepository, never()).keCuaLoTheoKho(any(), any());

        reset(tonKhoViTriRepository);
        when(canhBaoRepository.findByKhoIdAndLoaiCanhBaoAndTrangThai(KHO, "HOAN_KE_CHO_CAT", 0)).thenReturn(List.of());
        assertTrue(service.getDanhSachHangCanHoanKe(KHO).isEmpty());
        verifyNoInteractions(tonKhoViTriRepository);
    }

    @Test
    @DisplayName("Dựng tay không có sổ kệ (repository null): vẫn trả danh sách, kệ đang chứa rỗng")
    void khongCoSoKe_vanTraDanhSach() {
        ReflectionTestUtils.setField(service, "tonKhoViTriRepository", null);
        when(canhBaoRepository.findByKhoIdAndLoaiCanhBaoAndTrangThai(KHO, "HOAN_KE_CHO_CAT", 0))
                .thenReturn(List.of(lenh(2, btCu, null)));

        assertEquals(List.of(), service.getDanhSachHangCanHoanKe(KHO).get(0).getKeDangChua());
    }

    @Test
    @DisplayName("Lệnh có lô kèm phần lệch máy chủ tính (0 khi không lệch), lệnh không lô thì null; lệnh khách trả kèm phiếu nhập, không phiếu nhặt")
    void phanLech_vaPhieuNhapCuaLenhKhachTra() {
        CanhBao khachTra = CanhBao.builder().id(5).bienTheSanPham(btLo).loHang(lo).kho(kho).soLuongHienTai(BigDecimal.valueOf(3))
                .nguongCanhBao(new BigDecimal("-249.000")).ngayCanhBao(Instant.parse("2026-11-28T03:00:00Z")).trangThai(0).build();
        when(canhBaoRepository.findByKhoIdAndLoaiCanhBaoAndTrangThai(KHO, "HOAN_KE_CHO_CAT", 0))
                .thenReturn(List.of(lenh(2, btCu, null), lenh(3, btLo, lo), khachTra));
        when(hoanKeService.phanLech(eq(KHO), eq(Set.of(LO)))).thenReturn(Map.of(3, 1));
        when(phieuNhapKhoRepository.findAllById(List.of(249)))
                .thenReturn(List.of(PhieuNhapKho.builder().id(249).soPhieuNhap("PN-RET-202611281").build()));

        List<HangCanHoanKeDto> ds = service.getDanhSachHangCanHoanKe(KHO);

        assertNull(ds.get(0).getSoLuongLech(), "lệnh không lô");
        assertEquals(1, ds.get(1).getSoLuongLech());
        assertEquals(0, ds.get(2).getSoLuongLech(), "không lệch: phải cất bằng Xếp kệ");
        assertEquals(249, ds.get(2).getPhieuNhapId());
        assertEquals("PN-RET-202611281", ds.get(2).getSoPhieuNhap());
        assertNull(ds.get(2).getMaPickList());
        assertNull(ds.get(1).getPhieuNhapId());
        verify(danhSachNhatHangRepository, never()).findById(-249);
    }
}
