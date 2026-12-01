package com.dev.backend.services.multitable;

import com.dev.backend.constant.variables.ITrangThaiDonBanHang;
import com.dev.backend.entities.*;
import com.dev.backend.repository.*;
import com.dev.backend.services.impl.entities.LichSuThayDoiService;
import com.dev.backend.services.impl.entities.PhieuXuatKhoService;
import com.dev.backend.services.impl.entities.ThongBaoXuatKhoService;
import com.dev.backend.services.impl.kiemke.HoanKeService;
import com.dev.backend.services.impl.kiemke.PhanBoKeService;
import com.dev.backend.services.impl.multitable.NhatHangServiceImpl;
import com.dev.backend.websocket.OutboundWebSocketHandler;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Đơn / phiếu chuyển bị hủy sau khi đã nhặt: lệnh hoàn kệ ghi theo lô và kệ nơi hàng đã được lấy (đặc tả kiểm kê khoanh
 * vùng 8.2), qua HoanKeService. Lúc đang nhặt: phần quét thừa là phần nằm sau số còn cần theo thứ tự lấy của phân bổ.
 * Lúc đã nhặt xong: theo các dòng lô của phiếu xuất, kệ lấy như lúc xuất kho (PhanBoKeService.layKeDaNhat).
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class HuyDonHoanKeTheoLoTest {

    @Mock private DonBanHangRepository donBanHangRepository;
    @Mock private DanhSachNhatHangRepository danhSachNhatHangRepository;
    @Mock private ChiTietNhatHangRepository chiTietNhatHangRepository;
    @Mock private ChiTietDonBanHangRepository chiTietDonBanHangRepository;
    @Mock private PhieuXuatKhoRepository phieuXuatKhoRepository;
    @Mock private ChiTietPhieuXuatKhoRepository chiTietPhieuXuatKhoRepository;
    @Mock private CanhBaoRepository canhBaoRepository;
    @Mock private OutboundWebSocketHandler outboundWebSocketHandler;
    @Mock private org.springframework.context.ApplicationEventPublisher eventPublisher;
    @Mock private PhanBoLoNhatHangRepository phanBoLoNhatHangRepository;
    @Mock private TonKhoTheoLoRepository tonKhoTheoLoRepository;
    @Mock private ThongBaoXuatKhoService thongBaoXuatKhoService;
    @Mock private LichSuThayDoiService lichSuThayDoiService;
    @Mock private NguoiDungRepository nguoiDungRepository;
    @Mock private EntityManager entityManager;
    @Mock private PhanBoKeService phanBoKeService;
    @Mock private HoanKeService hoanKeService;

    @InjectMocks
    private NhatHangServiceImpl nhatHangService;
    @InjectMocks
    private PhieuXuatKhoService phieuXuatKhoService;

    private final Kho kho = Kho.builder().id(1).tenKho("Kho tổng").build();
    private final BienTheSanPham bienThe = BienTheSanPham.builder().id(100).maSku("POLO-X")
            .sanPham(SanPhamQuanAo.builder().id(10).tenSanPham("Áo Polo").build()).build();
    private final LoHang l1 = LoHang.builder().id(1).maLo("L1").bienTheSanPham(bienThe).build();
    private final LoHang l2 = LoHang.builder().id(2).maLo("L2").bienTheSanPham(bienThe).build();
    private DanhSachNhatHang phieuNhat;
    private ChiTietNhatHang dongNhat;
    private DonBanHang donA;
    private DonBanHang donB;
    private PhanBoLoNhatHang pb1;
    private PhanBoLoNhatHang pb2;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(nhatHangService, "phieuXuatKhoService", phieuXuatKhoService);
        phieuNhat = DanhSachNhatHang.builder().id(1).maPickList("PL-1").khoXuat(kho).trangThai("dang_nhat").build();
        dongNhat = ChiTietNhatHang.builder().id(10).danhSachNhatHang(phieuNhat).bienTheSanPham(bienThe)
                .soLuongCanNhat(BigDecimal.valueOf(11)).soLuongDaQuet(BigDecimal.valueOf(11)).build();
        donA = DonBanHang.builder().id(101).soDonHang("SHP-1").danhSachNhatHang(phieuNhat).khoXuat(kho)
                .trangThai(ITrangThaiDonBanHang.DA_HUY).build();
        donB = DonBanHang.builder().id(102).soDonHang("LZD-2").danhSachNhatHang(phieuNhat).khoXuat(kho)
                .trangThai(ITrangThaiDonBanHang.CHO_DONG_GOI).build();
        when(chiTietDonBanHangRepository.findByDonBanHangId(101)).thenReturn(List.of(
                ChiTietDonBanHang.builder().donBanHang(donA).bienTheSanPham(bienThe).soLuongDat(BigDecimal.valueOf(5)).build()));
        when(chiTietNhatHangRepository.findByDanhSachNhatHangIdWithLockOrderByIdAsc(1)).thenReturn(new ArrayList<>(List.of(dongNhat)));
        when(donBanHangRepository.findByDanhSachNhatHang_Id(1)).thenReturn(List.of(donA, donB));

        // Phân bổ: L1 (nhập 01/10) × 4 ở kệ 70; L2 (nhập 08/10) × 7: 5 ở kệ 80, phần còn lại ở hàng chưa có kệ
        pb1 = PhanBoLoNhatHang.builder().id(51).chiTietNhatHang(dongNhat).loHang(l1).soLuong(BigDecimal.valueOf(4)).build();
        pb2 = PhanBoLoNhatHang.builder().id(52).chiTietNhatHang(dongNhat).loHang(l2).soLuong(BigDecimal.valueOf(7)).build();
        when(phanBoLoNhatHangRepository.findByChiTietId(10)).thenReturn(List.of(pb2, pb1));
        when(tonKhoTheoLoRepository.findByKho_IdAndLoHang_IdIn(eq(1), any())).thenReturn(List.of(
                TonKhoTheoLo.builder().loHang(l1).ngayNhapGanNhat(Instant.parse("2026-10-01T00:00:00Z")).build(),
                TonKhoTheoLo.builder().loHang(l2).ngayNhapGanNhat(Instant.parse("2026-10-08T00:00:00Z")).build()));
        when(phanBoKeService.thuTuLay(any())).thenAnswer(inv -> {
            PhanBoLoNhatHang pb = inv.getArgument(0);
            int sl = pb.getSoLuong().intValue();
            if (pb.getId() == 51) return List.of(new PhanBoKeService.PhanLay(70, sl));
            return sl <= 5 ? List.of(new PhanBoKeService.PhanLay(80, sl))
                    : List.of(new PhanBoKeService.PhanLay(80, 5), new PhanBoKeService.PhanLay(null, sl - 5));
        });
    }

    /**
     * Đang nhặt, đã quét 11, đơn A (5) hủy: còn cần 6. Theo thứ tự lấy L1 kệ 70 ×4 → L2 kệ 80 ×5 → L2 chưa có kệ ×2,
     * phần quét thừa là vị trí 6..10: L2 kệ 80 ×3 + L2 chưa có kệ ×2. Không ghi lệnh kiểu cũ.
     */
    @Test
    void dangNhat_phanQuetThua_theoLoVaKe() {
        nhatHangService.xuLyDonBiHuyTrongPickList(donA);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<HoanKeService.PhanHoan>> phan = ArgumentCaptor.forClass(List.class);
        verify(hoanKeService).taoLenh(same(phieuNhat), same(bienThe), phan.capture(), eq(0));
        assertEquals(1, phan.getValue().size());
        HoanKeService.PhanHoan p = phan.getValue().get(0);
        assertSame(l2, p.lo());
        assertEquals(5, p.soLuong());
        assertEquals(Map.of(80, 3), p.keDaNhat());
        verify(canhBaoRepository, never()).save(any());
        assertEquals(0, BigDecimal.valueOf(6).compareTo(dongNhat.getSoLuongDaQuet()));
    }

    /**
     * Cả hai đơn hủy khi đang nhặt: lần 1 phần quét thừa của đơn A (như trên); phiếu sang Đã hủy, lần 2 cất nốt 6 đã quét
     * theo phân bổ còn lại (L1 ×4 ở kệ 70, L2 ×2 ở kệ 80).
     */
    @Test
    void dangNhat_caPhieuHuy_catNotPhanConLai() {
        donB.setTrangThai(ITrangThaiDonBanHang.DA_HUY);

        nhatHangService.xuLyDonBiHuyTrongPickList(donA);

        assertEquals("da_huy", phieuNhat.getTrangThai());
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<HoanKeService.PhanHoan>> phan = ArgumentCaptor.forClass(List.class);
        verify(hoanKeService, times(2)).taoLenh(same(phieuNhat), same(bienThe), phan.capture(), eq(0));
        List<HoanKeService.PhanHoan> lan2 = phan.getAllValues().get(1);
        assertEquals(2, lan2.size());
        assertSame(l1, lan2.get(0).lo());
        assertEquals(4, lan2.get(0).soLuong());
        assertEquals(Map.of(70, 4), lan2.get(0).keDaNhat());
        assertSame(l2, lan2.get(1).lo());
        assertEquals(2, lan2.get(1).soLuong());
        assertEquals(Map.of(80, 2), lan2.get(1).keDaNhat());
        assertEquals(0, BigDecimal.ZERO.compareTo(dongNhat.getSoLuongDaQuet()));
    }

    /** Phân bổ chưa chia kệ: phần quét thừa theo lô, kệ không rõ (null) — sổ kệ bớt theo thứ tự Đ3. */
    @Test
    void dangNhat_phanBoChuaChiaKe_keKhongRo() {
        doReturn(null).when(phanBoKeService).thuTuLay(any());

        nhatHangService.xuLyDonBiHuyTrongPickList(donA);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<HoanKeService.PhanHoan>> phan = ArgumentCaptor.forClass(List.class);
        verify(hoanKeService).taoLenh(same(phieuNhat), same(bienThe), phan.capture(), eq(0));
        HoanKeService.PhanHoan p = phan.getValue().get(0);
        assertSame(l2, p.lo());
        assertEquals(5, p.soLuong());
        assertNull(p.keDaNhat());
    }

    /** Đã nhặt xong: theo dòng lô của phiếu xuất (L1 ×3 ở kệ 70, L2 ×2 nhặt ở hàng chưa có kệ), phiếu thu hồi. */
    @Test
    void daNhat_theoDongLoCuaPhieuXuat() {
        phieuNhat.setTrangThai("da_nhat");
        PhieuXuatKho px = phieuBan(501, 0);
        when(phieuXuatKhoRepository.findByDonBanHangId(101)).thenReturn(List.of(px));
        when(chiTietPhieuXuatKhoRepository.findByPhieuXuatKhoIdAndLoHangIsNotNull(501)).thenReturn(List.of(
                dongLo(px, l1, 3), dongLo(px, l2, 2)));
        when(phanBoKeService.layKeDaNhat(px, l1, BigDecimal.valueOf(3))).thenReturn(new LinkedHashMap<>(Map.of(70, 3)));
        when(phanBoKeService.layKeDaNhat(px, l2, BigDecimal.valueOf(2))).thenReturn(new LinkedHashMap<>());
        when(hoanKeService.taoLenh(any(), any(), any(), anyInt())).thenReturn(5);

        nhatHangService.xuLyDonBiHuyTrongPickList(donA);

        assertEquals(4, px.getTrangThai());
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<HoanKeService.PhanHoan>> phan = ArgumentCaptor.forClass(List.class);
        verify(hoanKeService).taoLenh(same(phieuNhat), same(bienThe), phan.capture(), eq(0));
        assertEquals(2, phan.getValue().size());
        assertEquals(Map.of(70, 3), phan.getValue().get(0).keDaNhat());
        assertEquals(Map.of(), phan.getValue().get(1).keDaNhat());
        verify(canhBaoRepository, never()).save(any());
    }

    /** Phiếu xuất chỉ có dòng lô cho 3 trong 5: phần còn lại ghi lệnh không có lô. */
    @Test
    void daNhat_dongLoThieu_phanConLaiLenhKhongLo() {
        phieuNhat.setTrangThai("da_nhat");
        PhieuXuatKho px = phieuBan(501, 6);
        when(phieuXuatKhoRepository.findByDonBanHangId(101)).thenReturn(List.of(px));
        when(chiTietPhieuXuatKhoRepository.findByPhieuXuatKhoIdAndLoHangIsNotNull(501)).thenReturn(List.of(dongLo(px, l1, 3)));
        when(hoanKeService.taoLenh(any(), any(), any(), anyInt())).thenReturn(3);

        nhatHangService.xuLyDonBiHuyTrongPickList(donA);

        ArgumentCaptor<CanhBao> lenh = ArgumentCaptor.forClass(CanhBao.class);
        verify(canhBaoRepository).save(lenh.capture());
        assertNull(lenh.getValue().getLoHang());
        assertEquals(0, BigDecimal.valueOf(2).compareTo(lenh.getValue().getSoLuongHienTai()));
    }

    /** Phiếu xuất đã bị hủy tay trước đó (đơn quay về chờ xử lý, hàng ở khu đóng gói): lấy lô từ phiếu hủy gần nhất. */
    @Test
    void daNhat_phieuDaHuyTay_layLoTuPhieuHuyGanNhat() {
        phieuNhat.setTrangThai("da_nhat");
        PhieuXuatKho cu = phieuBan(400, 4);
        PhieuXuatKho moi = phieuBan(450, 4);
        when(phieuXuatKhoRepository.findByDonBanHangId(101)).thenReturn(List.of(cu, moi));
        when(chiTietPhieuXuatKhoRepository.findByPhieuXuatKhoIdAndLoHangIsNotNull(450)).thenReturn(List.of(dongLo(moi, l1, 5)));
        when(phanBoKeService.layKeDaNhat(moi, l1, BigDecimal.valueOf(5))).thenReturn(new LinkedHashMap<>(Map.of(70, 5)));
        when(hoanKeService.taoLenh(any(), any(), any(), anyInt())).thenReturn(5);

        nhatHangService.xuLyDonBiHuyTrongPickList(donA);

        verify(chiTietPhieuXuatKhoRepository, never()).findByPhieuXuatKhoIdAndLoHangIsNotNull(400);
        verify(hoanKeService).taoLenh(same(phieuNhat), same(bienThe), any(), eq(0));
        verify(canhBaoRepository, never()).save(any());
    }

    /** Phiếu chuyển kho bị hủy khi đang nhặt: cất cả số đã quét theo thứ tự lấy, phiếu nhặt Đã hủy trước khi ghi lệnh. */
    @Test
    void chuyenKho_dangNhat_catSoDaQuetTheoThuTuLay() {
        PhieuXuatKho pxCk = PhieuXuatKho.builder().id(900).soPhieuXuat("PX-CK-1").loaiXuat("chuyen_kho").trangThai(0).build();
        phieuNhat.setPhieuXuatKho(pxCk);
        dongNhat.setSoLuongDaQuet(BigDecimal.valueOf(6));
        when(danhSachNhatHangRepository.findByPhieuXuatKho_Id(900)).thenReturn(Optional.of(phieuNhat));
        when(chiTietNhatHangRepository.findByDanhSachNhatHangIdWithLockOrderByIdAsc(1)).thenReturn(List.of(dongNhat));
        List<String> trangThaiLucGhi = new ArrayList<>();
        when(hoanKeService.taoLenh(any(), any(), any(), anyInt())).thenAnswer(inv -> {
            trangThaiLucGhi.add(((DanhSachNhatHang) inv.getArgument(0)).getTrangThai());
            return 6;
        });

        nhatHangService.huyPhieuNhatChuyenKho(pxCk, "PCK-1");

        assertEquals(List.of("da_huy"), trangThaiLucGhi);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<HoanKeService.PhanHoan>> phan = ArgumentCaptor.forClass(List.class);
        verify(hoanKeService).taoLenh(same(phieuNhat), same(bienThe), phan.capture(), eq(0));
        assertEquals(2, phan.getValue().size());
        assertEquals(Map.of(70, 4), phan.getValue().get(0).keDaNhat());
        assertEquals(Map.of(80, 2), phan.getValue().get(1).keDaNhat());
        assertEquals(0, BigDecimal.ZERO.compareTo(dongNhat.getSoLuongDaQuet()));
    }

    /** Phiếu chuyển kho đã nhặt xong bị hủy: theo dòng lô trên PX-CK. */
    @Test
    void chuyenKho_daNhat_theoDongLoPxCk() {
        PhieuXuatKho pxCk = PhieuXuatKho.builder().id(900).soPhieuXuat("PX-CK-1").loaiXuat("chuyen_kho").trangThai(0).build();
        phieuNhat.setPhieuXuatKho(pxCk);
        phieuNhat.setTrangThai("da_nhat");
        dongNhat.setSoLuongDaQuet(BigDecimal.valueOf(3));
        when(danhSachNhatHangRepository.findByPhieuXuatKho_Id(900)).thenReturn(Optional.of(phieuNhat));
        when(chiTietNhatHangRepository.findByDanhSachNhatHangIdWithLockOrderByIdAsc(1)).thenReturn(List.of(dongNhat));
        when(chiTietPhieuXuatKhoRepository.findByPhieuXuatKhoIdAndLoHangIsNotNull(900)).thenReturn(List.of(dongLo(pxCk, l1, 3)));
        // layKeDaNhat chỉ nhận phiếu nhặt còn Đã nhặt: phải lấy kệ trước khi phiếu nhặt sang Đã hủy
        List<String> trangThaiLucLayKe = new ArrayList<>();
        when(phanBoKeService.layKeDaNhat(pxCk, l1, BigDecimal.valueOf(3))).thenAnswer(inv -> {
            trangThaiLucLayKe.add(phieuNhat.getTrangThai());
            return new LinkedHashMap<>(Map.of(70, 3));
        });
        when(hoanKeService.taoLenh(any(), any(), any(), anyInt())).thenReturn(3);

        nhatHangService.huyPhieuNhatChuyenKho(pxCk, "PCK-1");

        assertEquals(List.of("da_nhat"), trangThaiLucLayKe);
        assertEquals("da_huy", phieuNhat.getTrangThai());
        verify(hoanKeService).taoLenh(same(phieuNhat), same(bienThe), any(), eq(0));
        verify(canhBaoRepository, never()).save(any());
    }

    private PhieuXuatKho phieuBan(int id, int trangThai) {
        return PhieuXuatKho.builder().id(id).soPhieuXuat("PXK-" + id).donBanHang(donA).loaiXuat("ban_hang").trangThai(trangThai).build();
    }

    private ChiTietPhieuXuatKho dongLo(PhieuXuatKho px, LoHang lo, int sl) {
        return ChiTietPhieuXuatKho.builder().phieuXuatKho(px).bienTheSanPham(bienThe).loHang(lo).soLuongXuat(BigDecimal.valueOf(sl)).build();
    }
}
