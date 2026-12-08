package com.dev.backend.services.impl.entities;

import com.dev.backend.dto.request.DayTonKenhRequest;
import com.dev.backend.dto.response.customize.DayTonResultDto;
import com.dev.backend.entities.BienTheSanPham;
import com.dev.backend.entities.KenhBanHang;
import com.dev.backend.entities.SanPhamQuanAo;
import com.dev.backend.entities.TrangThaiDongBoSanPham;
import com.dev.backend.event.InventoryDeductedEvent;
import com.dev.backend.repository.*;
import com.dev.backend.services.KenhBanHangDongBoService;
import com.dev.backend.services.KenhBanHangService;
import com.dev.backend.services.MinioService;
import com.dev.backend.services.impl.entities.DonBanHangService;
import com.dev.backend.services.lazada.LazadaClient;
import com.dev.backend.services.multitable.DieuHanhHeThongService;
import com.dev.backend.services.multitable.NhatHangService;
import com.dev.backend.services.shopee.ShopeeClient;
import com.dev.backend.services.tiktok.TikTokShopClient;
import com.dev.backend.workers.InventoryChannelSyncJob;
import com.dev.backend.workers.OmnichannelHealthAndReconcileJob;
import com.dev.backend.workers.OmnichannelOrderSyncJob;
import com.dev.backend.workers.OmnichannelTokenRefreshJob;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManagerFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Kiểm thử đơn vị cho TASK 6:
 * - Backoff lỗi 60 phút đồng nhất 4 sàn
 * - Lazy Shopify Catalog Load khi 0 SKU dirty
 * - Tự động bỏ qua kênh đang tạm ngưng (tamNgungTuDong) trong JOB-01, JOB-03 và đẩy khẩn cấp
 * - Làm mới Shopify OAuth & auto-pause khi refresh token thất bại sát hạn ở JOB-04
 * - JOB-05 phục hồi kênh tạm ngưng, đối soát tài chính và quét trạng thái duyệt QC Lazada
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class CronHardeningTask6Test {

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
    @Mock private LazadaClient lazadaClient;
    @Mock private TikTokShopClient tikTokShopClient;
    @Mock private EntityManagerFactory entityManagerFactory;

    private KenhBanHangDongBoServiceImpl dongBoService;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private KenhBanHang shopifyKenh;
    private BienTheSanPham bienThe101;

    @BeforeEach
    void setUp() {
        dongBoService = spy(new KenhBanHangDongBoServiceImpl(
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
        ));
        ReflectionTestUtils.setField(dongBoService, "tiktokShopClient", tikTokShopClient);

        shopifyKenh = KenhBanHang.builder()
                .id(1).maKenh("SHOPIFY").tenKenh("Shopify")
                .apiUrl("https://fcentric.myshopify.com/admin/api/2024-01")
                .apiKey("shpat_tok").trangThai(1).tamNgungTuDong(false).build();
        SanPhamQuanAo sp = SanPhamQuanAo.builder().id(10).tenSanPham("Áo Polo").trangThai(1).build();
        bienThe101 = BienTheSanPham.builder().id(101).sanPham(sp).maSku("POLO-BLK-M").trangThai(1).build();
        when(kenhBanHangRepository.findByMaKenh("SHOPIFY")).thenReturn(Optional.of(shopifyKenh));
        when(trangThaiDongBoSanPhamRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void canBoQuaBackoffLoi_skuThatBaiCungSoTonTrong60Phut_traVeTrue() {
        Instant now = Instant.parse("2026-12-07T10:00:00Z");
        TrangThaiDongBoSanPham dong = TrangThaiDongBoSanPham.builder()
                .trangThaiDongBo("that_bai")
                .soLuongDaDay(12)
                .ngayDayTonCuoi(now.minus(Duration.ofMinutes(25)))
                .build();

        assertTrue(KenhBanHangDongBoServiceImpl.canBoQuaBackoffLoi(dong, 12, now, false, false));
        assertTrue(KenhBanHangDongBoServiceImpl.canBoQuaBackoffLoi(dong, 12, now, false));
    }

    @Test
    void canBoQuaBackoffLoi_doiTonHoacQua60PhutHoacBoQuaBackoffHoacEpDay_traVeFalse() {
        Instant now = Instant.parse("2026-12-07T10:00:00Z");
        TrangThaiDongBoSanPham dong = TrangThaiDongBoSanPham.builder()
                .trangThaiDongBo("that_bai")
                .soLuongDaDay(12)
                .ngayDayTonCuoi(now.minus(Duration.ofMinutes(25)))
                .build();

        assertFalse(KenhBanHangDongBoServiceImpl.canBoQuaBackoffLoi(dong, 11, now, false, false), "Đổi tồn phải đẩy lại ngay");
        assertFalse(KenhBanHangDongBoServiceImpl.canBoQuaBackoffLoi(dong, 12, now, false, true), "Đồng bộ ngay bỏ qua backoff");
        assertFalse(KenhBanHangDongBoServiceImpl.canBoQuaBackoffLoi(dong, 12, now, true, false), "Ép đẩy toàn bộ phải đẩy lại");

        dong.setNgayDayTonCuoi(now.minus(Duration.ofMinutes(61)));
        assertFalse(KenhBanHangDongBoServiceImpl.canBoQuaBackoffLoi(dong, 12, now, false, false), "Quá 60 phút phải thử lại");
    }

    @Test
    void lazyShopifyCatalogLoad_khiKhongCoSkuDirty_khongGoiMoKetNoiDayTon() {
        TrangThaiDongBoSanPham clean = TrangThaiDongBoSanPham.builder()
                .id(1).kenhBanHang(shopifyKenh).bienTheSanPham(bienThe101)
                .maSanPhamKenh("48001").choPhepDongBo(true)
                .trangThaiDongBo("thanh_cong").soLuongDaDay(15)
                .build();
        when(trangThaiDongBoSanPhamRepository.findByKenhBanHangId(1)).thenReturn(List.of(clean));
        when(tonKhoTongHopRepository.sumTongFreeToUseToanHeThongByBienTheIds(eq(List.of(101))))
                .thenReturn(List.<Object[]>of(new Object[]{101, BigDecimal.valueOf(15)}));

        var theoDoi = mock(KenhBanHangDongBoService.TheoDoiDayTon.class);
        when(theoDoi.choKenhRanhToiDa()).thenReturn(Duration.ZERO);
        when(theoDoi.epDayToanBo()).thenReturn(false);

        DayTonResultDto result = dongBoService.dayTonTheoQuyTacDaLuu("SHOPIFY", theoDoi);

        assertEquals(1, result.getSoDong());
        assertEquals(0, result.getSoChuaDay());
        verify(theoDoi).daBoQuaKhongDoi(1);
        verify(theoDoi).batDauDay(0);
        verify(dongBoService, never()).moKetNoiDayTon(any());
        verify(dongBoService, never()).guiTonLenShopify(any(), any(), any(), any(), anyInt());
    }

    @Test
    void lazyShopifyCatalogLoad_skuThatBaiTrong60Phut_cungBoQuaMoKetNoiDayTon() {
        TrangThaiDongBoSanPham failedRecent = TrangThaiDongBoSanPham.builder()
                .id(2).kenhBanHang(shopifyKenh).bienTheSanPham(bienThe101)
                .maSanPhamKenh("48001").choPhepDongBo(true)
                .trangThaiDongBo("that_bai").soLuongDaDay(15)
                .ngayDayTonCuoi(Instant.now().minus(Duration.ofMinutes(15)))
                .build();
        when(trangThaiDongBoSanPhamRepository.findByKenhBanHangId(1)).thenReturn(List.of(failedRecent));
        when(tonKhoTongHopRepository.sumTongFreeToUseToanHeThongByBienTheIds(eq(List.of(101))))
                .thenReturn(List.<Object[]>of(new Object[]{101, BigDecimal.valueOf(15)}));

        DayTonResultDto result = dongBoService.dayTonKhoLenKenh("SHOPIFY", DayTonKenhRequest.builder().khoId(1).build());

        assertEquals(1, result.getSoDong());
        assertEquals(0, result.getSoLoi());
        verify(dongBoService, never()).moKetNoiDayTon(any());
    }

    @Test
    void uniformBackoff_lazadaVaShopee_boQuaTrong60PhutVaThuLaiKhiDongBoNgay() throws Exception {
        // 1. Lazada SKU lỗi cách đây 10 phút với tồn = 9
        KenhBanHang lazada = KenhBanHang.builder().id(3).maKenh("LAZADA").tenKenh("Lazada").trangThai(1).build();
        TrangThaiDongBoSanPham lzdErr = TrangThaiDongBoSanPham.builder()
                .id(31).kenhBanHang(lazada).bienTheSanPham(bienThe101)
                .maSanPhamKenh("998877").choPhepDongBo(true)
                .trangThaiDongBo("that_bai").soLuongDaDay(9)
                .ngayDongBoCuoi(Instant.now().minus(Duration.ofMinutes(10)))
                .build();
        when(kenhBanHangRepository.findByMaKenh("LAZADA")).thenReturn(Optional.of(lazada));
        when(kenhBanHangService.getLazadaAppKey("LAZADA")).thenReturn("ak");
        when(kenhBanHangService.getDecryptedLazadaAppSecret("LAZADA")).thenReturn("as");
        when(kenhBanHangService.getDecryptedLazadaAccessToken("LAZADA")).thenReturn("tok");
        when(trangThaiDongBoSanPhamRepository.findByKenhBanHangId(3)).thenReturn(List.of(lzdErr));
        when(tonKhoTongHopRepository.sumTongFreeToUseToanHeThongByBienTheIds(eq(List.of(101))))
                .thenReturn(List.<Object[]>of(new Object[]{101, BigDecimal.valueOf(9)}));

        var theoDoiJob = mock(KenhBanHangDongBoService.TheoDoiDayTon.class);
        when(theoDoiJob.choKenhRanhToiDa()).thenReturn(Duration.ZERO);
        dongBoService.dayTonTheoQuyTacDaLuu("LAZADA", theoDoiJob, false, false);
        verify(theoDoiJob).daBoQuaKhongDoi(1);
        verify(lazadaClient, never()).updateSellableQuantity(any(), any(), any(), any());
        verify(lazadaClient, never()).updatePriceQuantity(any(), any(), any(), any());

        // 2. Shopee SKU lỗi cách đây 10 phút -> job bỏ qua, boQuaBackoffLoi = true thì gọi API lại
        KenhBanHang shopee = KenhBanHang.builder().id(4).maKenh("SHOPEE_OFFICIAL").tenKenh("Shopee").trangThai(1).build();
        TrangThaiDongBoSanPham shpErr = TrangThaiDongBoSanPham.builder()
                .id(41).kenhBanHang(shopee).bienTheSanPham(bienThe101)
                .maSanPhamKenh("459001:9001").choPhepDongBo(true)
                .trangThaiDongBo("that_bai").soLuongDaDay(9)
                .ngayDongBoCuoi(Instant.now().minus(Duration.ofMinutes(10)))
                .build();
        when(kenhBanHangRepository.findByMaKenh("SHOPEE_OFFICIAL")).thenReturn(Optional.of(shopee));
        when(kenhBanHangService.getShopeeShopId("SHOPEE_OFFICIAL")).thenReturn(999L);
        when(trangThaiDongBoSanPhamRepository.findByKenhBanHangId(4)).thenReturn(List.of(shpErr));
        ShopeeClient mockShopee = mock(ShopeeClient.class);
        doReturn(mockShopee).when(dongBoService).getShopeeClient(shopee);

        dongBoService.dayTonTheoQuyTacDaLuu("SHOPEE_OFFICIAL", theoDoiJob, false, false);
        verify(mockShopee, never()).updateStockBatch(anyLong(), anyList());

        when(mockShopee.updateStockBatch(eq(459001L), anyList()))
                .thenReturn(objectMapper.readTree("{\"error\":\"\",\"response\":{\"success_list\":[{\"model_id\":9001}]}}"));
        var theoDoiManual = mock(KenhBanHangDongBoService.TheoDoiDayTon.class);
        when(theoDoiManual.choKenhRanhToiDa()).thenReturn(Duration.ZERO);
        dongBoService.dayTonTheoQuyTacDaLuu("SHOPEE_OFFICIAL", theoDoiManual, true, false);
        verify(mockShopee, times(1)).updateStockBatch(eq(459001L), anyList());
    }

    @Test
    void inventoryChannelSyncJob_boQuaKenhTamNgungTuDong_caBatchVaRealtimeVaKhanCap() {
        KenhBanHang pausedShopify = KenhBanHang.builder()
                .id(1).maKenh("SHOPIFY").tenKenh("Shopify").trangThai(1)
                .tamNgungTuDong(true).trangThaiSucKhoe(KenhBanHangServiceImpl.SUC_KHOE_BI_KHOA)
                .build();
        when(kenhBanHangRepository.findByTrangThai(1)).thenReturn(List.of(pausedShopify));
        when(dieuHanhHeThongService.getCauHinhInt("OMNI_SYNC_INTERVAL_MINS", 10)).thenReturn(10);
        when(dieuHanhHeThongService.getCauHinhInt("REALTIME_SYNC_THRESHOLD", 3)).thenReturn(3);

        KenhBanHangDongBoService mockDongBo = mock(KenhBanHangDongBoService.class);
        InventoryChannelSyncJob job = new InventoryChannelSyncJob(
                mockDongBo, kenhBanHangRepository, dieuHanhHeThongService, entityManagerFactory);
        ReflectionTestUtils.setField(job, "trangThaiDongBoSanPhamRepository", trangThaiDongBoSanPhamRepository);

        job.scheduledInventoryBatchSync();
        verify(mockDongBo, never()).dayTonKhoLenKenh(anyString(), any());

        job.onInventoryDeducted(new InventoryDeductedEvent(this, 101, BigDecimal.ONE, 1));
        verify(mockDongBo, never()).dayTonKhoKhanCap(any());

        TrangThaiDongBoSanPham mapping = TrangThaiDongBoSanPham.builder()
                .id(10).kenhBanHang(pausedShopify).bienTheSanPham(bienThe101)
                .maSanPhamKenh("48001").choPhepDongBo(true).trangThaiDongBo("thanh_cong").build();
        when(trangThaiDongBoSanPhamRepository.findByBienTheSanPhamId(101)).thenReturn(List.of(mapping));
        dongBoService.dayTonKhoKhanCap(101);
        verify(dongBoService, never()).moKetNoiDayTon(any());
    }

    @Test
    void omnichannelOrderSyncJob_boQuaKenhTamNgungTuDong() {
        KenhBanHang paused = KenhBanHang.builder()
                .id(1).maKenh("SHOPIFY").tenKenh("Shopify").trangThai(1)
                .tamNgungTuDong(true).trangThaiSucKhoe(KenhBanHangServiceImpl.SUC_KHOE_LOI_UY_QUYEN)
                .build();
        when(kenhBanHangRepository.findByTrangThai(1)).thenReturn(List.of(paused));
        when(dieuHanhHeThongService.getCauHinhInt("OMNI_SYNC_INTERVAL_MINS", 10)).thenReturn(10);

        OmnichannelOrderSyncJob orderJob = new OmnichannelOrderSyncJob(
                kenhBanHangRepository, mock(DonBanHangRepository.class), mock(ChiTietDonBanHangRepository.class),
                mock(KhachHangRepository.class), bienTheSanPhamRepository, trangThaiDongBoSanPhamRepository,
                kenhBanHangService, khoRepository, mock(NhatHangService.class),
                mock(PhieuXuatKhoRepository.class), dieuHanhHeThongService, mock(DonBanHangService.class));

        orderJob.scheduledOrderSync();

        verify(kenhBanHangService, never()).getDecryptedShopifyAccessToken();
    }

    @Test
    void omnichannelTokenRefreshJob_lamMoiShopifyOAuth_vaTuDongTamNgungKhiThatBaiSapHetHan() {
        Instant now = Instant.now();
        KenhBanHang shopifyOAuth = KenhBanHang.builder()
                .id(1).maKenh("SHOPIFY").tenKenh("Shopify").trangThai(1)
                .refreshToken("enc_ref_sh").tokenExpiresAt(now.plus(Duration.ofMinutes(90)))
                .build();
        KenhBanHang shopeeExpiring = KenhBanHang.builder()
                .id(4).maKenh("SHOPEE_OFFICIAL").tenKenh("Shopee").trangThai(1)
                .refreshToken("enc_ref_sp").tokenExpiresAt(now.plus(Duration.ofMinutes(30)))
                .build();
        when(kenhBanHangRepository.findByTrangThai(1)).thenReturn(List.of(shopifyOAuth, shopeeExpiring));
        when(kenhBanHangService.refreshShopifyAccessToken()).thenReturn(true);
        when(kenhBanHangService.refreshShopeeAccessToken("SHOPEE_OFFICIAL")).thenReturn(false);

        ThongBaoHeThongService thongBao = mock(ThongBaoHeThongService.class);
        OmnichannelTokenRefreshJob tokenJob = new OmnichannelTokenRefreshJob(
                kenhBanHangRepository, kenhBanHangService, entityManagerFactory);
        ReflectionTestUtils.setField(tokenJob, "thongBaoHeThongService", thongBao);

        tokenJob.kiemTraVaLamMoiToken();

        verify(kenhBanHangService).refreshShopifyAccessToken();
        verify(kenhBanHangService).refreshShopeeAccessToken("SHOPEE_OFFICIAL");
        verify(thongBao).lamMoiUyQuyenThatBai(shopeeExpiring);
        verify(kenhBanHangService).ghiNhanSuCoKenh(
                eq("SHOPEE_OFFICIAL"),
                eq(KenhBanHangServiceImpl.SUC_KHOE_LOI_UY_QUYEN),
                anyString(),
                eq(true));
    }

    @Test
    void omnichannelHealthAndReconcileJob_khoiPhucKenhTamNgung_doiSoatKenhKhoe_vaDanhDauLazadaQcRejected() throws Exception {
        KenhBanHang pausedShopee = KenhBanHang.builder()
                .id(4).maKenh("SHOPEE_OFFICIAL").tenKenh("Shopee").trangThai(1)
                .apiKey("enc_at").shopCipher("999").tamNgungTuDong(true)
                .trangThaiSucKhoe(KenhBanHangServiceImpl.SUC_KHOE_BI_KHOA)
                .build();
        KenhBanHang healthyLazada = KenhBanHang.builder()
                .id(3).maKenh("LAZADA").tenKenh("Lazada").trangThai(1)
                .apiKey("enc_lzd").tamNgungTuDong(false)
                .trangThaiSucKhoe(KenhBanHangServiceImpl.SUC_KHOE_BINH_THUONG)
                .build();
        TrangThaiDongBoSanPham lzdMapping = TrangThaiDongBoSanPham.builder()
                .id(301).kenhBanHang(healthyLazada).bienTheSanPham(bienThe101)
                .maSanPhamKenh("778899").choPhepDongBo(true).trangThaiDongBo("thanh_cong")
                .build();

        when(kenhBanHangRepository.findByTrangThai(1)).thenReturn(List.of(pausedShopee, healthyLazada));
        when(kenhBanHangService.getLazadaAppKey("LAZADA")).thenReturn("lzd_ak");
        when(kenhBanHangService.getDecryptedLazadaAppSecret("LAZADA")).thenReturn("lzd_as");
        when(kenhBanHangService.getDecryptedLazadaAccessToken("LAZADA")).thenReturn("lzd_at");
        when(trangThaiDongBoSanPhamRepository.findByKenhBanHangId(3)).thenReturn(List.of(lzdMapping));
        when(lazadaClient.getProductQcStatus("lzd_ak", "lzd_as", "lzd_at", List.of("POLO-BLK-M")))
                .thenReturn(objectMapper.readTree(
                        "{\"code\":\"0\",\"data\":[{\"seller_sku\":\"POLO-BLK-M\",\"status\":\"rejected\",\"reason\":\"Missing size chart\"}]}"));

        OmnichannelHealthAndReconcileJob healthJob = new OmnichannelHealthAndReconcileJob(
                kenhBanHangRepository,
                kenhBanHangService,
                omnichannelOrderSyncJob,
                trangThaiDongBoSanPhamRepository,
                lazadaClient,
                entityManagerFactory);

        healthJob.thucThiQuet();

        verify(kenhBanHangService).kiemTraVaKhoiPhucKenh("SHOPEE_OFFICIAL");
        verify(omnichannelOrderSyncJob, never()).doiSoatTaiChinhKenh(pausedShopee);
        verify(omnichannelOrderSyncJob).doiSoatTaiChinhKenh(healthyLazada);

        assertEquals("778899", lzdMapping.getMaSanPhamKenh(), "Phải bảo toàn maSanPhamKenh khi Lazada từ chối QC");
        assertFalse(Boolean.TRUE.equals(lzdMapping.getChoPhepDongBo()));
        assertEquals("that_bai", lzdMapping.getTrangThaiDongBo());
        assertNotNull(lzdMapping.getChiTietLoi());
        assertTrue(lzdMapping.getChiTietLoi().contains("Missing size chart"));
        verify(trangThaiDongBoSanPhamRepository).save(lzdMapping);
    }
}
