package com.dev.backend.services.impl.entities;

import com.dev.backend.config.SecurityContextHolder;
import com.dev.backend.constant.variables.IRoleType;
import com.dev.backend.dto.response.customize.TaiChinhDonSanDto;
import com.dev.backend.dto.response.entities.DonBanHangDto;
import com.dev.backend.dto.response.entities.NguoiDungAuthInfo;
import com.dev.backend.entities.DonBanHang;
import com.dev.backend.entities.KenhBanHang;
import com.dev.backend.entities.KhachHang;
import com.dev.backend.mapper.DonBanHangMapper;
import com.dev.backend.repository.ChiTietDonBanHangRepository;
import com.dev.backend.repository.DonBanHangRepository;
import com.dev.backend.repository.PhieuXuatKhoRepository;
import com.dev.backend.repository.PosPaymentRepository;
import com.dev.backend.utils.TaiChinhDonSanHelper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DonBanHangTaiChinhRbacTest {

    @AfterEach
    void clearSecurity() {
        SecurityContextHolder.clear();
    }

    @Test
    void duocXemTaiChinhSan_anToanTheoVaiTro() {
        assertFalse(DonBanHangService.duocXemTaiChinhSan(null));
        assertFalse(DonBanHangService.duocXemTaiChinhSan(
                NguoiDungAuthInfo.builder().id(1).vaiTro(Set.of(IRoleType.nhan_vien_kho)).build()));
        assertFalse(DonBanHangService.duocXemTaiChinhSan(
                NguoiDungAuthInfo.builder().id(2).vaiTro(Set.of(IRoleType.quan_ly_kho)).build()));
        assertTrue(DonBanHangService.duocXemTaiChinhSan(
                NguoiDungAuthInfo.builder().id(3).vaiTro(Set.of(IRoleType.nhan_vien_ban_hang)).build()));
        assertTrue(DonBanHangService.duocXemTaiChinhSan(
                NguoiDungAuthInfo.builder().id(4).vaiTro(Set.of(IRoleType.quan_tri_vien)).build()));
    }

    @Test
    void getDetail_vaiTroKhoKhongNhanTaiChinhSanVaKhongLoTagTrongGhiChu() {
        DonBanHangRepository repo = mock(DonBanHangRepository.class);
        ChiTietDonBanHangRepository ctRepo = mock(ChiTietDonBanHangRepository.class);
        PhieuXuatKhoRepository pxRepo = mock(PhieuXuatKhoRepository.class);
        PosPaymentRepository posRepo = mock(PosPaymentRepository.class);
        DonBanHangMapper mapper = mock(DonBanHangMapper.class);

        DonBanHangService service = new DonBanHangService(repo);
        ReflectionTestUtils.setField(service, "repository", repo);
        ReflectionTestUtils.setField(service, "chiTietDonBanHangRepository", ctRepo);
        ReflectionTestUtils.setField(service, "phieuXuatKhoRepository", pxRepo);
        ReflectionTestUtils.setField(service, "posPaymentRepository", posRepo);
        ReflectionTestUtils.setField(service, "donBanHangMapper", mapper);
        ReflectionTestUtils.setField(service, "chiTietDonBanHangMapper",
                mock(com.dev.backend.mapper.ChiTietDonBanHangMapper.class));
        ReflectionTestUtils.setField(service, "phieuXuatKhoMapper",
                mock(com.dev.backend.mapper.PhieuXuatKhoMapper.class));
        var ctTraMock = mock(com.dev.backend.repository.ChiTietPhieuTraHangRepository.class);
        when(ctTraMock.daTraTheoDong(99)).thenReturn(List.of());
        ReflectionTestUtils.setField(service, "chiTietPhieuTraHangRepository", ctTraMock);
        ReflectionTestUtils.setField(service, "traHangTaiQuayService",
                mock(com.dev.backend.services.impl.trahang.TraHangTaiQuayService.class));

        TaiChinhDonSanDto taiChinh = TaiChinhDonSanDto.builder()
                .kenh("SHOPEE")
                .trangThaiQuyetToan(TaiChinhDonSanDto.TRANG_THAI_DA_QUYET_TOAN)
                .tienHangNiemYet(new BigDecimal("120000"))
                .doanhThuThucNhan(new BigDecimal("86904"))
                .build();
        String ghiChu = TaiChinhDonSanHelper.upsert("Đơn hàng Shopee #123", taiChinh);

        DonBanHang don = DonBanHang.builder()
                .id(99)
                .soDonHang("SHP-123")
                .maDonHangKenh("123")
                .kenhBanHang(KenhBanHang.builder().id(1).maKenh("SHOPEE").tenKenh("Shopee").build())
                .khachHang(KhachHang.builder().id(10).tenKhachHang("Khách A").build())
                .khoXuat(com.dev.backend.entities.Kho.builder().id(5).maKho("KHO_1").tenKho("Kho 1").build())
                .nguoiTao(com.dev.backend.entities.NguoiDung.builder().id(12).build())
                .tienHang(new BigDecimal("120000"))
                .phiVanChuyen(BigDecimal.ZERO)
                .tongCong(new BigDecimal("86904"))
                .trangThai(1)
                .chiTietDonBanHangs(List.of())
                .ghiChu(ghiChu)
                .build();

        when(repo.findById(99)).thenReturn(Optional.of(don));
        when(mapper.toDto(don)).thenAnswer(inv -> DonBanHangDto.builder()
                .id(99)
                .soDonHang("SHP-123")
                .ghiChu(ghiChu)
                .build());
        when(ctRepo.findByDonBanHangId(99)).thenReturn(List.of());
        when(pxRepo.findByDonBanHangId(99)).thenReturn(List.of());
        when(posRepo.findFirstByDonBanHangIdOrderByIdDesc(99)).thenReturn(Optional.empty());

        SecurityContextHolder.setUser(NguoiDungAuthInfo.builder()
                .id(11)
                .vaiTro(Set.of(IRoleType.nhan_vien_kho))
                .phanQuyenNguoiDungKhos(List.of(
                        com.dev.backend.dto.response.entities.PhanQuyenNguoiDungKhoDto.builder()
                                .kho(com.dev.backend.dto.response.entities.KhoDto.builder().id(5).build())
                                .build()))
                .build());
        var resKho = service.getDetail(99);
        assertNull(resKho.getTaiChinhSan());
        assertFalse(resKho.getDonBanHang().getGhiChu().contains("[TAI_CHINH_SAN:"));

        SecurityContextHolder.setUser(NguoiDungAuthInfo.builder()
                .id(12).vaiTro(Set.of(IRoleType.nhan_vien_ban_hang)).build());
        var resBan = service.getDetail(99);
        assertNotNull(resBan.getTaiChinhSan());
        assertEquals(new BigDecimal("86904"), resBan.getTaiChinhSan().getDoanhThuThucNhan());
    }
}
