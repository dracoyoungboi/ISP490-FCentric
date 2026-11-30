package com.dev.backend.services.impl.entities;

import com.dev.backend.config.SecurityContextHolder;
import com.dev.backend.dto.response.customize.LoHangKhaiBaoDto;
import com.dev.backend.dto.response.entities.NguoiDungAuthInfo;
import com.dev.backend.entities.*;
import com.dev.backend.repository.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Lô của phiếu nhập khách trả đã nhập kho kèm kệ hàng lên lúc nhập (màn chi tiết phiếu nhập, cột "Kệ khi nhập"):
 * hoàn từ phiếu xuất có lệnh giữ thì chờ xếp kệ / đã xếp lúc nào; kho không có kệ thì không dùng kệ; phiếu nhập trước khi
 * có bước xếp kệ theo kệ của lô khi kệ thuộc kho nhận, khác kho thì chưa có kệ và nêu kho của kệ; trả tại quầy theo kệ
 * người nhận chọn; phiếu đơn mua / chưa nhập không tính.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PhieuNhapKhachTraKeKhiNhapTest {

    private static final int PN = 247;
    private static final int BT = 110;

    @Mock private PhieuNhapKhoRepository repository;
    @Mock private ChiTietPhieuNhapKhoRepository chiTietPhieuNhapKhoRepository;
    @Mock private ChiTietLoiLoHangRepository chiTietLoiLoHangRepository;
    @Mock private ViTriKhoRepository viTriKhoRepository;
    @Mock private PhieuTraHangRepository phieuTraHangRepository;
    @Mock private ChiTietPhieuTraHangRepository chiTietPhieuTraHangRepository;
    @Mock private CanhBaoRepository canhBaoRepository;

    private PhieuNhapKhoService service;
    private Kho khoTong, cuaHang;
    private BienTheSanPham bienThe;
    private PhieuNhapKho phieu;
    private ViTriKho keTong, keCuaHang;

    @BeforeEach
    void setUp() {
        service = new PhieuNhapKhoService(repository);
        ReflectionTestUtils.setField(service, "chiTietPhieuNhapKhoRepository", chiTietPhieuNhapKhoRepository);
        ReflectionTestUtils.setField(service, "chiTietLoiLoHangRepository", chiTietLoiLoHangRepository);
        ReflectionTestUtils.setField(service, "viTriKhoRepository", viTriKhoRepository);
        ReflectionTestUtils.setField(service, "phieuTraHangRepository", phieuTraHangRepository);
        ReflectionTestUtils.setField(service, "chiTietPhieuTraHangRepository", chiTietPhieuTraHangRepository);

        khoTong = Kho.builder().id(22).tenKho("Kho tổng").build();
        cuaHang = Kho.builder().id(1).tenKho("Cửa hàng Hà Nội").build();
        bienThe = BienTheSanPham.builder().id(BT).maSku("AK-S").build();
        keTong = ViTriKho.builder().id(3).kho(khoTong).maViTri("A-01-01").build();
        // Kệ gắn kho qua khu vực (không có kho trực tiếp)
        keCuaHang = ViTriKho.builder().id(34).maViTri("A-01-03")
                .khuVucKho(KhuVucKho.builder().id(7).kho(cuaHang).build()).build();
        phieu = PhieuNhapKho.builder().id(PN).soPhieuNhap("PN-RET-202611263").kho(khoTong).trangThai(3).build();
        when(repository.findById(PN)).thenReturn(Optional.of(phieu));
        when(phieuTraHangRepository.findFirstByPhieuNhapKhoIdOrderByIdAsc(PN)).thenReturn(Optional.empty());
        SecurityContextHolder.setUser(NguoiDungAuthInfo.builder().id(1).vaiTro(Set.of("quan_tri_vien")).build());
    }

    @AfterEach
    void dangXuat() {
        SecurityContextHolder.clear();
    }

    private ChiTietPhieuNhapKho dong(int id, LoHang lo, int so) {
        return ChiTietPhieuNhapKho.builder().id(id).phieuNhapKho(phieu).bienTheSanPham(bienThe).loHang(lo)
                .soLuongNhap(BigDecimal.valueOf(so)).build();
    }

    @Test
    @DisplayName("Hoàn từ phiếu xuất nhập trước khi có bước xếp kệ (không lệnh giữ, kho có kệ): không lưu kệ lúc nhập nên không nêu kệ, kể cả khi lô đang có kệ ở kho")
    void hoanTuPhieuXuat_truocBuocXepKe_khongNeuKe() {
        when(viTriKhoRepository.existsByKho_Id(22)).thenReturn(true);
        LoHang loTong = LoHang.builder().id(100).maLo("LO-PN202610212-01").bienTheSanPham(bienThe).viTriKho(keTong).build();
        LoHang loCuaHang = LoHang.builder().id(78).maLo("HJK").bienTheSanPham(bienThe).viTriKho(keCuaHang).build();
        when(chiTietPhieuNhapKhoRepository.findDeclaredLots(PN, BT))
                .thenReturn(List.of(dong(528, loTong, 1), dong(527, loCuaHang, 2)));

        List<LoHangKhaiBaoDto> ds = service.getDanhSachLoDaKhaiBao(PN, BT);

        for (LoHangKhaiBaoDto d : ds) {
            assertNull(d.getKeKhiNhap(), d.getMaLo());
            assertNull(d.getNguonKeKhiNhap(), d.getMaLo());
        }
        // Kệ của lô hiện tại vẫn trả như mọi phiếu (thông tin lô), chỉ không gọi là kệ lúc nhập
        assertEquals("A-01-01", ds.get(0).getMaViTri());
    }

    @Test
    @DisplayName("Hoàn từ phiếu xuất có lệnh giữ: không kệ nào lúc nhập; lô còn chờ ghi số chờ xếp, lô đã xếp ghi lúc xếp, lô không lệnh để trống")
    void hoanTuPhieuXuat_giuChoXepKe() {
        ReflectionTestUtils.setField(service, "canhBaoRepository", canhBaoRepository);
        LoHang loCho = LoHang.builder().id(100).maLo("LO-A").bienTheSanPham(bienThe).viTriKho(keTong).build();
        LoHang loDaXep = LoHang.builder().id(78).maLo("LO-B").bienTheSanPham(bienThe).viTriKho(keTong).build();
        LoHang loKhac = LoHang.builder().id(79).maLo("LO-C").bienTheSanPham(bienThe).build();
        when(chiTietPhieuNhapKhoRepository.findDeclaredLots(PN, BT))
                .thenReturn(List.of(dong(528, loCho, 3), dong(527, loDaXep, 2), dong(529, loKhac, 1)));
        Instant xep = Instant.parse("2026-11-28T03:00:00Z");
        when(canhBaoRepository.lenhCuaPhieuNhap(BigDecimal.valueOf(-PN))).thenReturn(List.of(
                CanhBao.builder().id(1).loHang(loCho).soLuongHienTai(new BigDecimal("2.000")).trangThai(0).build(),
                CanhBao.builder().id(2).loHang(loDaXep).soLuongHienTai(new BigDecimal("2.000")).trangThai(1).ngayXuLy(xep).build()));

        List<LoHangKhaiBaoDto> ds = service.getDanhSachLoDaKhaiBao(PN, BT);

        assertEquals("GIU_CHO_XEP_KE", ds.get(0).getNguonKeKhiNhap());
        assertEquals(List.of(), ds.get(0).getKeKhiNhap());
        assertEquals(2, ds.get(0).getChoXepKe());
        assertNull(ds.get(0).getXepKeLuc());
        assertEquals(0, ds.get(1).getChoXepKe());
        assertEquals(xep, ds.get(1).getXepKeLuc());
        assertEquals(0, ds.get(2).getChoXepKe());
        assertNull(ds.get(2).getXepKeLuc());
    }

    @Test
    @DisplayName("Hoàn từ phiếu xuất vào kho chưa khai báo kệ, không lệnh giữ: kho không dùng kệ")
    void hoanTuPhieuXuat_khoKhongKe() {
        ReflectionTestUtils.setField(service, "canhBaoRepository", canhBaoRepository);
        LoHang lo = LoHang.builder().id(100).maLo("LO-A").bienTheSanPham(bienThe).viTriKho(keCuaHang).build();
        when(chiTietPhieuNhapKhoRepository.findDeclaredLots(PN, BT)).thenReturn(List.of(dong(528, lo, 1)));
        when(canhBaoRepository.lenhCuaPhieuNhap(any())).thenReturn(List.of());
        when(viTriKhoRepository.existsByKho_Id(22)).thenReturn(false);

        LoHangKhaiBaoDto d = service.getDanhSachLoDaKhaiBao(PN, BT).get(0);

        assertEquals("KHO_KHONG_KE", d.getNguonKeKhiNhap());
        assertEquals(List.of(), d.getKeKhiNhap());
    }

    @Test
    @DisplayName("Trả tại quầy: kệ người nhận chọn cho hàng đạt của mã hàng (bỏ dòng lỗi, mã khác), cả số của dòng")
    void traTaiQuay_theoKeDaChon() {
        LoHang lo = LoHang.builder().id(100).maLo("LO-1").bienTheSanPham(bienThe).viTriKho(keTong).build();
        when(chiTietPhieuNhapKhoRepository.findDeclaredLots(PN, BT)).thenReturn(List.of(dong(528, lo, 2)));
        when(phieuTraHangRepository.findFirstByPhieuNhapKhoIdOrderByIdAsc(PN))
                .thenReturn(Optional.of(PhieuTraHang.builder().id(7).build()));
        when(chiTietPhieuTraHangRepository.findByPhieuTraHangIdOrderByIdAsc(7)).thenReturn(List.of(
                ChiTietPhieuTraHang.builder().id(1).phieuTraHangId(7).bienTheSanPhamId(BT)
                        .tinhTrang(ChiTietPhieuTraHang.DAT).viTriKhoId(40).build(),
                ChiTietPhieuTraHang.builder().id(2).phieuTraHangId(7).bienTheSanPhamId(BT)
                        .tinhTrang(ChiTietPhieuTraHang.LOI).build(),
                ChiTietPhieuTraHang.builder().id(3).phieuTraHangId(7).bienTheSanPhamId(999)
                        .tinhTrang(ChiTietPhieuTraHang.DAT).viTriKhoId(41).build()));
        when(viTriKhoRepository.findAllById(List.of(40)))
                .thenReturn(List.of(ViTriKho.builder().id(40).kho(khoTong).maViTri("B-02-02").build()));

        LoHangKhaiBaoDto d = service.getDanhSachLoDaKhaiBao(PN, BT).get(0);

        assertEquals("KE_DA_CHON", d.getNguonKeKhiNhap());
        assertEquals(List.of("B-02-02:2"), d.getKeKhiNhap().stream().map(k -> k.getMaViTri() + ":" + k.getSoLuong()).toList());
    }

    @Test
    @DisplayName("Phiếu chưa nhập kho hoặc phiếu đơn mua: không tính kệ khi nhập (null)")
    void khongApDung() {
        LoHang lo = LoHang.builder().id(100).maLo("LO-1").bienTheSanPham(bienThe).viTriKho(keTong).build();
        when(chiTietPhieuNhapKhoRepository.findDeclaredLots(PN, BT)).thenReturn(List.of(dong(528, lo, 1)));

        phieu.setTrangThai(0);
        assertNull(service.getDanhSachLoDaKhaiBao(PN, BT).get(0).getKeKhiNhap());

        phieu.setTrangThai(3);
        phieu.setDonMuaHang(DonMuaHang.builder().id(50).build());
        LoHangKhaiBaoDto d = service.getDanhSachLoDaKhaiBao(PN, BT).get(0);
        assertNull(d.getKeKhiNhap());
        assertNull(d.getNguonKeKhiNhap());
        verify(phieuTraHangRepository, never()).findFirstByPhieuNhapKhoIdOrderByIdAsc(any());
    }
}
