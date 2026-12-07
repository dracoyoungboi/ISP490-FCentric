package com.dev.backend.services.impl.entities;

import com.dev.backend.dto.request.DayTonKenhRequest;
import com.dev.backend.dto.request.TikTokTestConnectionRequest;
import com.dev.backend.dto.response.customize.TikTokAuthorizedShopsResponse;
import com.dev.backend.dto.response.customize.TikTokShopDto;
import com.dev.backend.dto.response.customize.TikTokTestConnectionResponse;
import com.dev.backend.dto.response.customize.TikTokWarehousesResponse;
import com.dev.backend.dto.response.entities.ShopifyConfigResponse;
import com.dev.backend.entities.BienTheSanPham;
import com.dev.backend.entities.KenhBanHang;
import com.dev.backend.entities.SanPhamQuanAo;
import com.dev.backend.entities.TrangThaiDongBoSanPham;
import com.dev.backend.repository.*;
import com.dev.backend.services.KenhBanHangDongBoService;
import com.dev.backend.services.KenhBanHangService;
import com.dev.backend.services.MinioService;
import com.dev.backend.services.lazada.LazadaClient;
import com.dev.backend.services.multitable.DieuHanhHeThongService;
import com.dev.backend.services.shopee.ShopeeClient;
import com.dev.backend.services.tiktok.TikTokShopClient;
import com.dev.backend.utils.PaymentSecretCipher;
import com.dev.backend.workers.OmnichannelOrderSyncJob;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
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

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Kiểm thử đơn vị cho TASK 4: phát hiện sức khỏe gian hàng 4 sàn, lỗi Shopify 402/423,
 * không ghi đè apiUrl của TikTok, bảo toàn maSanPhamKenh khi sản phẩm bị khóa/tạm ngưng và phục hồi kết nối.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ChannelHealthTask4Test {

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
    @Mock private ShopeeClient shopeeClient;
    @Mock private PaymentSecretCipher paymentSecretCipher;

    private KenhBanHangDongBoServiceImpl dongBoService;
    private KenhBanHangServiceImpl kenhService;
    private final ObjectMapper objectMapper = new ObjectMapper();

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

        kenhService = spy(new KenhBanHangServiceImpl(
                kenhBanHangRepository,
                paymentSecretCipher,
                lichSuThayDoiService,
                nguoiDungRepository,
                trangThaiDongBoSanPhamRepository
        ));
        ReflectionTestUtils.setField(kenhService, "tiktokShopClient", tikTokShopClient);
        ReflectionTestUtils.setField(kenhService, "lazadaClient", lazadaClient);
    }

    @Test
    void shopify402Va423_phanLoaiLoiCaKenhVaTamNgungKenh_con429KhongTamNgung() {
        KenhBanHang shopify = KenhBanHang.builder().id(2).maKenh("SHOPIFY").tenKenh("Shopify").trangThai(1).build();

        KenhBanHangDongBoServiceImpl.KetQuaGuiTon k402 = dongBoService.phanLoaiLoiShopify(402, "{\"errors\":\"Payment required\"}");
        KenhBanHangDongBoServiceImpl.KetQuaGuiTon k423 = dongBoService.phanLoaiLoiShopify(423, "{\"errors\":\"Locked\"}");
        KenhBanHangDongBoServiceImpl.KetQuaGuiTon k429 = dongBoService.phanLoaiLoiShopify(429, "{\"errors\":\"Rate limit\"}");

        assertTrue(k402.loiKenh());
        assertTrue(k423.loiKenh());
        assertTrue(k429.loiKenh());

        dongBoService.ghiNhanSuCoKenhTuLoi(shopify, k402.lyDo(), 402, "402");
        verify(kenhBanHangService).ghiNhanSuCoKenh("SHOPIFY", KenhBanHangServiceImpl.SUC_KHOE_BI_KHOA, k402.lyDo(), true);

        dongBoService.ghiNhanSuCoKenhTuLoi(shopify, k429.lyDo(), 429, "429");
        verify(kenhBanHangService, never()).ghiNhanSuCoKenh(eq("SHOPIFY"), anyString(), eq(k429.lyDo()), anyBoolean());
    }

    @Test
    void shopeeTestConnection_phatHienFrozen_ghiNhanBiKhoaVaKhoiPhucKhiNormal() throws Exception {
        KenhBanHang shopee = KenhBanHang.builder()
                .id(4).maKenh("SHOPEE_OFFICIAL").tenKenh("Shopee Official")
                .clientId("123").apiSecret("enc_sec").apiKey("enc_tok").shopCipher("999")
                .trangThai(1).trangThaiSucKhoe("binh_thuong").tamNgungTuDong(false)
                .build();
        when(kenhBanHangRepository.findByMaKenh("SHOPEE_OFFICIAL")).thenReturn(Optional.of(shopee));
        when(paymentSecretCipher.decrypt("enc_sec")).thenReturn("sec");
        when(paymentSecretCipher.decrypt("enc_tok")).thenReturn("tok");
        doReturn(shopeeClient).when(kenhService).taoShopeeClient(any(), any(), any(), any());

        when(shopeeClient.getShopInfo()).thenReturn(objectMapper.readTree(
                "{\"error\":\"\",\"message\":\"success\",\"response\":{\"shop_name\":\"Shopee A\",\"status\":\"FROZEN\"}}"));

        boolean frozenResult = kenhService.testShopeeConnection("SHOPEE_OFFICIAL");
        assertFalse(frozenResult);
        assertEquals(KenhBanHangServiceImpl.SUC_KHOE_BI_KHOA, shopee.getTrangThaiSucKhoe());
        assertTrue(Boolean.TRUE.equals(shopee.getTamNgungTuDong()));
        assertNotNull(shopee.getApiKey(), "Không được xóa khóa khi shop tạm bị khóa");

        when(shopeeClient.getShopInfo()).thenReturn(objectMapper.readTree(
                "{\"error\":\"\",\"message\":\"success\",\"response\":{\"shop_name\":\"Shopee A\",\"status\":\"NORMAL\"}}"));

        ShopifyConfigResponse recovered = kenhService.kiemTraVaKhoiPhucKenh("SHOPEE_OFFICIAL");
        assertEquals(KenhBanHangServiceImpl.SUC_KHOE_BINH_THUONG, recovered.getTrangThaiSucKhoe());
        assertFalse(Boolean.TRUE.equals(recovered.getTamNgungTuDong()));
        assertNull(recovered.getLyDoLoiKenh());
    }

    @Test
    void tiktokTestConnection_khongGhiDeApiUrlBangTenGianHang() {
        String apiUrlGoc = "https://open-api.tiktokglobalshop.com";
        KenhBanHang tiktok = KenhBanHang.builder()
                .id(5).maKenh("TIKTOK").tenKenh("TikTok Shop")
                .apiUrl(apiUrlGoc).clientId("ak").apiSecret("enc_as").apiKey("enc_at").shopCipher("OLD_CIPHER")
                .trangThai(1).build();
        when(kenhBanHangRepository.findByMaKenh("TIKTOK")).thenReturn(Optional.of(tiktok));
        when(paymentSecretCipher.decrypt("enc_as")).thenReturn("as");
        when(paymentSecretCipher.decrypt("enc_at")).thenReturn("at");

        TikTokShopDto shop = new TikTokShopDto();
        shop.setName("FCentric Fashion Flagship");
        shop.setCipher("NEW_CIPHER");
        shop.setId("7001");
        TikTokAuthorizedShopsResponse authRes = new TikTokAuthorizedShopsResponse();
        authRes.setShops(List.of(shop));
        when(tikTokShopClient.getAuthorizedShops("ak", "as", "at")).thenReturn(authRes);
        when(tikTokShopClient.getWarehouses(any(), any(), any(), any())).thenReturn(new TikTokWarehousesResponse());

        TikTokTestConnectionResponse res = kenhService.testTikTokConnection(new TikTokTestConnectionRequest());

        assertTrue(res.isConnected());
        assertEquals(apiUrlGoc, tiktok.getApiUrl(), "apiUrl chuẩn của TikTok không được bị ghi đè bởi shop.getName()");
        assertEquals("FCentric Fashion Flagship", tiktok.getTenKenh());
        assertEquals("NEW_CIPHER", tiktok.getShopCipher());
    }

    @Test
    void shopeeSanPhamTamKhoaAbnormal_giuNguyenMaSanPhamKenhVaTatDongBo() throws Exception {
        KenhBanHang shopee = KenhBanHang.builder()
                .id(4).maKenh("SHOPEE_OFFICIAL").tenKenh("Shopee Official").trangThai(1).build();
        SanPhamQuanAo sp = SanPhamQuanAo.builder().id(10).tenSanPham("Áo Polo").trangThai(1).build();
        BienTheSanPham bt = BienTheSanPham.builder().id(101).maSku("POLO-BLK-S").sanPham(sp).trangThai(1).build();
        TrangThaiDongBoSanPham mapping = TrangThaiDongBoSanPham.builder()
                .id(55).kenhBanHang(shopee).bienTheSanPham(bt)
                .maSanPhamKenh("45971776365:436739002410")
                .choPhepDongBo(true).trangThaiDongBo("thanh_cong").soLuongDaDay(5)
                .ngayDayTonCuoi(Instant.now().minusSeconds(7200))
                .build();

        when(kenhBanHangRepository.findByMaKenh("SHOPEE_OFFICIAL")).thenReturn(Optional.of(shopee));
        when(kenhBanHangService.getShopeePartnerId("SHOPEE_OFFICIAL")).thenReturn(100L);
        when(kenhBanHangService.getDecryptedShopeePartnerKey("SHOPEE_OFFICIAL")).thenReturn("pk");
        when(kenhBanHangService.getShopeeShopId("SHOPEE_OFFICIAL")).thenReturn(999L);
        when(kenhBanHangService.getDecryptedShopeeAccessToken("SHOPEE_OFFICIAL")).thenReturn("at");
        when(trangThaiDongBoSanPhamRepository.findByKenhBanHangId(4)).thenReturn(List.of(mapping));
        when(tonKhoTongHopRepository.sumTongFreeToUseToanHeThongByBienTheIds(anyList()))
                .thenReturn(List.<Object[]>of(new Object[]{101, BigDecimal.valueOf(12)}));

        ShopeeClient mockClient = mock(ShopeeClient.class);
        doReturn(mockClient).when(dongBoService).getShopeeClient(shopee);
        when(mockClient.updateStockBatch(eq(45971776365L), anyList())).thenReturn(objectMapper.readTree(
                "{\"error\":\"error_param\",\"message\":\"product 45971776365 status is abnormal\"}"));

        dongBoService.dayTonKhoLenKenh("SHOPEE_OFFICIAL", DayTonKenhRequest.builder().khoId(1).build(),
                KenhBanHangDongBoService.TheoDoiDayTon.KHONG_THEO_DOI);

        assertEquals("45971776365:436739002410", mapping.getMaSanPhamKenh(), "Sản phẩm tạm khóa phải giữ nguyên maSanPhamKenh");
        assertFalse(Boolean.TRUE.equals(mapping.getChoPhepDongBo()));
        assertEquals("that_bai", mapping.getTrangThaiDongBo());
        assertNotNull(mapping.getChiTietLoi());
        assertTrue(mapping.getChiTietLoi().contains("Shopee"));
    }
}
