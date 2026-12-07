package com.dev.backend.services.impl.entities;

import com.dev.backend.dto.request.DayTonKenhRequest;
import com.dev.backend.dto.response.customize.DayThayDoiDirtyResultDto;
import com.dev.backend.entities.*;
import com.dev.backend.event.SanPhamDaCapNhatEvent;
import com.dev.backend.repository.*;
import com.dev.backend.services.KenhBanHangDongBoService.TheoDoiDayTon;
import com.dev.backend.services.KenhBanHangService;
import com.dev.backend.services.MinioService;
import com.dev.backend.services.lazada.LazadaClient;
import com.dev.backend.services.multitable.DieuHanhHeThongService;
import com.dev.backend.workers.OmnichannelOrderSyncJob;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Kiểm thử đơn vị cho TASK 2: đẩy sản phẩm dirty qua Đồng bộ ngay và dọn tác dụng phụ
 * tự gọi tuDongLienKet trong luồng đẩy tồn.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class DongBoNgayTask2Test {

    @Mock private KenhBanHangRepository kenhBanHangRepository;
    @Mock private TrangThaiDongBoSanPhamRepository trangThaiDongBoSanPhamRepository;
    @Mock private BienTheSanPhamRepository bienTheSanPhamRepository;
    @Mock private TonKhoTheoLoRepository tonKhoTheoLoRepository;
    @Mock private KenhBanHangService kenhBanHangService;
    @Mock private LichSuThayDoiService lichSuThayDoiService;
    @Mock private NguoiDungRepository nguoiDungRepository;
    @Mock private AnhQuanAoRepository anhQuanAoRepository;
    @Mock private AnhBienTheRepository anhBienTheRepository;
    @Mock private MinioService minioService;
    @Mock private KhoRepository khoRepository;
    @Mock private TonKhoTongHopRepository tonKhoTongHopRepository;
    @Mock private OmnichannelOrderSyncJob omnichannelOrderSyncJob;
    @Mock private DieuHanhHeThongService dieuHanhHeThongService;
    @Mock private DonBanHangRepository donBanHangRepository;
    @Mock private LazadaClient lazadaClient;

    private KenhBanHangDongBoServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new KenhBanHangDongBoServiceImpl(
                kenhBanHangRepository,
                trangThaiDongBoSanPhamRepository,
                bienTheSanPhamRepository,
                tonKhoTheoLoRepository,
                kenhBanHangService,
                lichSuThayDoiService,
                nguoiDungRepository,
                anhQuanAoRepository,
                anhBienTheRepository,
                minioService,
                khoRepository,
                tonKhoTongHopRepository,
                omnichannelOrderSyncJob,
                dieuHanhHeThongService,
                lazadaClient
        );
        ReflectionTestUtils.setField(service, "donBanHangRepository", donBanHangRepository);
    }

    @Test
    void dayThayDoiSanPhamDirty_khongCoSkuDirty_boQuaNgayKhongGoiSan() {
        KenhBanHang shopify = KenhBanHang.builder().id(1).maKenh("SHOPIFY").trangThai(1).build();
        when(kenhBanHangRepository.findByMaKenh("SHOPIFY")).thenReturn(Optional.of(shopify));
        when(trangThaiDongBoSanPhamRepository.findDirtySanPhamIdsByKenhId(1)).thenReturn(List.of());

        TheoDoiDayTon theoDoi = mock(TheoDoiDayTon.class);
        DayThayDoiDirtyResultDto res = service.dayThayDoiSanPhamDirty("SHOPIFY", theoDoi);

        assertEquals(0, res.getTongSanPham());
        verify(trangThaiDongBoSanPhamRepository, never()).findActiveByKenhIdAndSanPhamIdsWithDetails(any(), any());
        verify(theoDoi, never()).batDauCapNhatSanPham(anyInt());
    }

    @Test
    void dayThayDoiSanPhamDirty_napDuBienTheAnhEmVaDemThongTinGiaLoi() {
        KenhBanHang lazada = KenhBanHang.builder().id(2).maKenh("LAZADA").tenKenh("Lazada VN").trangThai(1).build();
        when(kenhBanHangRepository.findByMaKenh("LAZADA")).thenReturn(Optional.of(lazada));
        when(kenhBanHangService.getLazadaAppKey("LAZADA")).thenReturn("ak");
        when(kenhBanHangService.getDecryptedLazadaAppSecret("LAZADA")).thenReturn("as");
        when(kenhBanHangService.getDecryptedLazadaAccessToken("LAZADA")).thenReturn("at");

        SanPhamQuanAo sp1 = SanPhamQuanAo.builder().id(10).maSanPham("SP-10").tenSanPham("Áo 10").build();
        SanPhamQuanAo sp2 = SanPhamQuanAo.builder().id(20).maSanPham("SP-20").tenSanPham("Quần 20").build();
        BienTheSanPham bt1a = BienTheSanPham.builder().id(101).sanPham(sp1).maSku("SKU-10A").giaBan(BigDecimal.valueOf(150000)).build();
        BienTheSanPham bt1b = BienTheSanPham.builder().id(102).sanPham(sp1).maSku("SKU-10B").giaBan(BigDecimal.valueOf(150000)).build();
        BienTheSanPham bt2 = BienTheSanPham.builder().id(201).sanPham(sp2).maSku("SKU-20").giaBan(BigDecimal.valueOf(220000)).build();

        TrangThaiDongBoSanPham row1a = TrangThaiDongBoSanPham.builder()
                .id(1).kenhBanHang(lazada).bienTheSanPham(bt1a).choPhepDongBo(true).priceDirty(true).build();
        TrangThaiDongBoSanPham row1bAnhEm = TrangThaiDongBoSanPham.builder()
                .id(2).kenhBanHang(lazada).bienTheSanPham(bt1b).choPhepDongBo(true).build();
        TrangThaiDongBoSanPham row2 = TrangThaiDongBoSanPham.builder()
                .id(3).kenhBanHang(lazada).bienTheSanPham(bt2).choPhepDongBo(true).priceDirty(true).infoDirty(true).build();

        when(trangThaiDongBoSanPhamRepository.findDirtySanPhamIdsByKenhId(2)).thenReturn(List.of(10, 20));
        when(trangThaiDongBoSanPhamRepository.findActiveByKenhIdAndSanPhamIdsWithDetails(2, List.of(10, 20)))
                .thenReturn(List.of(row1a, row1bAnhEm, row2));

        KenhBanHangDongBoServiceImpl spy = spy(service);
        List<Integer> soDongSp1 = new ArrayList<>();
        doAnswer(inv -> {
            List<TrangThaiDongBoSanPham> rows = inv.getArgument(1);
            Integer spId = rows.get(0).getBienTheSanPham().getSanPham().getId();
            if (spId == 10) {
                soDongSp1.add(rows.size());
                // SP 1 lỗi khóa giá chiến dịch 501, không chặn SP 2
                row1a.setPriceDirty(true);
                row1a.setChiTietLoi("Khóa giá chiến dịch 501");
            } else if (spId == 20) {
                row2.setPriceDirty(false);
                row2.setInfoDirty(false);
            }
            return null;
        }).when(spy).dayMotSanPhamDirtyTheoKenh(eq(lazada), anyList(), any());

        DayThayDoiDirtyResultDto res = spy.dayThayDoiSanPhamDirty("LAZADA", TheoDoiDayTon.KHONG_THEO_DOI);

        assertEquals(List.of(2), soDongSp1, "Phải nạp đủ SKU anh em của SP 1");
        assertEquals(2, res.getTongSanPham());
        assertEquals(2, res.getDaXuLySanPham());
        assertEquals(1, res.getSoCapNhatThongTin());
        assertEquals(1, res.getSoCapNhatGia());
        assertEquals(1, res.getSoLoiCapNhat());
        assertNull(res.getLoiKenh());
        assertEquals(1, res.getDsLoi().size());
        assertEquals("SKU-10A", res.getDsLoi().get(0).getMaSku());
        assertTrue(res.getDsLoi().get(0).getLyDo().contains("501"));
    }

    @Test
    void dayThayDoiSanPhamDirty_shopifyChiCoAnhChinhDirty_khongDuaBtKhongCoAnhRiengVaoBienTheDoiAnhIds() {
        KenhBanHang shopify = KenhBanHang.builder()
                .id(1).maKenh("SHOPIFY").apiUrl("https://fcentric-store.myshopify.com/admin/api/2024-01").trangThai(1).build();
        when(kenhBanHangRepository.findByMaKenh("SHOPIFY")).thenReturn(Optional.of(shopify));
        when(kenhBanHangService.getDecryptedShopifyAccessToken()).thenReturn("shpat_tok");

        SanPhamQuanAo sp = SanPhamQuanAo.builder().id(10).maSanPham("SP-10").build();
        BienTheSanPham bt = BienTheSanPham.builder().id(101).sanPham(sp).maSku("SKU-101").build();
        TrangThaiDongBoSanPham row = TrangThaiDongBoSanPham.builder()
                .id(1).kenhBanHang(shopify).bienTheSanPham(bt).choPhepDongBo(true).imageDirty(true).build();

        when(trangThaiDongBoSanPhamRepository.findDirtySanPhamIdsByKenhId(1)).thenReturn(List.of(10));
        when(trangThaiDongBoSanPhamRepository.findActiveByKenhIdAndSanPhamIdsWithDetails(1, List.of(10)))
                .thenReturn(List.of(row));
        when(anhBienTheRepository.findActiveByBienTheIds(List.of(101))).thenReturn(List.of());

        KenhBanHangDongBoServiceImpl spy = spy(service);
        ArgumentCaptor<SanPhamDaCapNhatEvent> evCaptor = ArgumentCaptor.forClass(SanPhamDaCapNhatEvent.class);
        doNothing().when(spy).dayMotSanPhamDirtyTheoKenh(eq(shopify), anyList(), evCaptor.capture());

        spy.dayThayDoiSanPhamDirty("SHOPIFY", TheoDoiDayTon.KHONG_THEO_DOI);

        SanPhamDaCapNhatEvent captured = evCaptor.getValue();
        assertTrue(captured.isDoiAnhSanPham());
        assertTrue(captured.getBienTheDoiAnhIds().isEmpty());
    }

    @Test
    void dayThayDoiSanPhamDirty_yeuCauDungGiuaChung_dungTruocSpTiepTheo() {
        KenhBanHang lazada = KenhBanHang.builder().id(2).maKenh("LAZADA").trangThai(1).build();
        when(kenhBanHangRepository.findByMaKenh("LAZADA")).thenReturn(Optional.of(lazada));
        when(kenhBanHangService.getLazadaAppKey("LAZADA")).thenReturn("ak");
        when(kenhBanHangService.getDecryptedLazadaAppSecret("LAZADA")).thenReturn("as");
        when(kenhBanHangService.getDecryptedLazadaAccessToken("LAZADA")).thenReturn("at");

        SanPhamQuanAo sp1 = SanPhamQuanAo.builder().id(10).maSanPham("SP-10").build();
        SanPhamQuanAo sp2 = SanPhamQuanAo.builder().id(20).maSanPham("SP-20").build();
        TrangThaiDongBoSanPham r1 = TrangThaiDongBoSanPham.builder()
                .id(1).kenhBanHang(lazada).bienTheSanPham(BienTheSanPham.builder().id(101).sanPham(sp1).maSku("S1").build())
                .choPhepDongBo(true).infoDirty(true).build();
        TrangThaiDongBoSanPham r2 = TrangThaiDongBoSanPham.builder()
                .id(2).kenhBanHang(lazada).bienTheSanPham(BienTheSanPham.builder().id(201).sanPham(sp2).maSku("S2").build())
                .choPhepDongBo(true).infoDirty(true).build();

        when(trangThaiDongBoSanPhamRepository.findDirtySanPhamIdsByKenhId(2)).thenReturn(List.of(10, 20));
        when(trangThaiDongBoSanPhamRepository.findActiveByKenhIdAndSanPhamIdsWithDetails(2, List.of(10, 20)))
                .thenReturn(List.of(r1, r2));

        TheoDoiDayTon theoDoi = mock(TheoDoiDayTon.class);
        when(theoDoi.choKenhRanhToiDa()).thenReturn(java.time.Duration.ZERO);
        when(theoDoi.canDung()).thenReturn(false, true);

        KenhBanHangDongBoServiceImpl spy = spy(service);
        doNothing().when(spy).dayMotSanPhamDirtyTheoKenh(eq(lazada), anyList(), any());

        DayThayDoiDirtyResultDto res = spy.dayThayDoiSanPhamDirty("LAZADA", theoDoi);

        verify(spy, times(1)).dayMotSanPhamDirtyTheoKenh(eq(lazada), anyList(), any());
        assertEquals(1, res.getDaXuLySanPham());
    }

    @Test
    void dayTonKhoLenKenh_lazadaCoMaKhongPhaiSoVaShopeeRong_khongTuDongGoiTuDongLienKet() {
        KenhBanHang lazada = KenhBanHang.builder().id(2).maKenh("LAZADA").trangThai(1).build();
        KenhBanHang shopee = KenhBanHang.builder().id(3).maKenh("SHOPEE").trangThai(1).build();
        when(kenhBanHangRepository.findByMaKenh("LAZADA")).thenReturn(Optional.of(lazada));
        when(kenhBanHangRepository.findByMaKenh("SHOPEE")).thenReturn(Optional.of(shopee));

        TrangThaiDongBoSanPham lzdRow = TrangThaiDongBoSanPham.builder()
                .id(1).kenhBanHang(lazada)
                .bienTheSanPham(BienTheSanPham.builder().id(101).maSku("SKU-CHUA-SO").build())
                .maSanPhamKenh("SKU-CHUA-SO")
                .trangThaiDongBo("thanh_cong")
                .choPhepDongBo(true)
                .build();
        when(trangThaiDongBoSanPhamRepository.findByKenhBanHangId(2)).thenReturn(List.of(lzdRow));
        when(trangThaiDongBoSanPhamRepository.findByKenhBanHangId(3)).thenReturn(List.of());
        when(kenhBanHangService.getLazadaAppKey("LAZADA")).thenReturn(null);
        when(kenhBanHangService.getShopeeShopId("SHOPEE")).thenReturn(null);

        KenhBanHangDongBoServiceImpl spy = spy(service);

        spy.dayTonKhoLenKenh("LAZADA", new DayTonKenhRequest());
        spy.dayTonKhoLenKenh("SHOPEE", new DayTonKenhRequest());

        verify(spy, never()).tuDongLienKet(anyString());
    }
}
