package com.dev.backend.services.impl.entities;

import com.dev.backend.dto.request.CapNhatTrangThaiLienKetHangLoatRequest;
import com.dev.backend.dto.request.DayChonLienKetRequest;
import com.dev.backend.dto.request.XoaLienKetHangLoatRequest;
import com.dev.backend.dto.response.customize.CapNhatTrangThaiHangLoatResultDto;
import com.dev.backend.dto.response.customize.DayChonLienKetResultDto;
import com.dev.backend.entities.*;
import com.dev.backend.event.SanPhamDaCapNhatEvent;
import com.dev.backend.exception.customize.CommonException;
import com.dev.backend.repository.*;
import com.dev.backend.services.KenhBanHangDongBoService.TheoDoiDayTon;
import com.dev.backend.services.KenhBanHangService;
import com.dev.backend.services.MinioService;
import com.dev.backend.services.lazada.LazadaClient;
import com.dev.backend.services.multitable.DieuHanhHeThongService;
import com.dev.backend.workers.OmnichannelOrderSyncJob;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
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
import java.time.Clock;
import java.util.*;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Kiểm thử đơn vị cho TASK 3: API đồng bộ chọn lọc 3 phạm vi (TON / GIA / THONG_TIN_ANH / TRON_BO),
 * chống N+1 trên Shopify, nạp đủ biến thể anh em cho sản phẩm cha, chống IDOR và validate @Size.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ChannelSelectiveSyncTask3Test {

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
    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        service = spy(new KenhBanHangDongBoServiceImpl(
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
        ReflectionTestUtils.setField(service, "donBanHangRepository", donBanHangRepository);
    }

    @Test
    void idorGuard_tuChoiNeuCoLienKetKhongThuocKenh() {
        KenhBanHang shopify = KenhBanHang.builder().id(2).maKenh("SHOPIFY").tenKenh("Shopify").apiUrl("shop.myshopify.com").apiKey("shpat_ok").trangThai(1).build();
        when(kenhBanHangRepository.findByMaKenh("SHOPIFY")).thenReturn(Optional.of(shopify));
        when(kenhBanHangService.getDecryptedShopifyAccessToken()).thenReturn("shpat_ok");

        TrangThaiDongBoSanPham row2 = buildMapping(101, shopify, buildVariant(11, 1, "SKU-1", BigDecimal.valueOf(200000)), "1001");
        // Yêu cầu 2 ID (101 thuộc Shopify, 999 thuộc kênh khác) -> repo chỉ trả về 1 bản ghi -> ném lỗi 400
        when(trangThaiDongBoSanPhamRepository.findByIdInAndKenhBanHangIdWithDetails(anyCollection(), eq(2)))
                .thenReturn(List.of(row2));

        assertThrows(CommonException.class, () ->
                service.thucThiDayChonLienKet("SHOPIFY", List.of(101, 999), "TON", TheoDoiDayTon.KHONG_THEO_DOI));
        assertThrows(CommonException.class, () ->
                service.capNhatTrangThaiLienKetHangLoat("SHOPIFY", CapNhatTrangThaiLienKetHangLoatRequest.builder()
                        .lienKetIds(List.of(101, 999)).choPhepDongBo(false).build()));
        assertThrows(CommonException.class, () ->
                service.xoaLienKetHangLoat("SHOPIFY", XoaLienKetHangLoatRequest.builder()
                        .lienKetIds(List.of(101, 999)).build()));
        verify(trangThaiDongBoSanPhamRepository, never()).deleteAll(any());
    }

    @Test
    void beanValidation_chanDanhSachRongVaVuotQua200Sku() {
        Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

        Set<ConstraintViolation<DayChonLienKetRequest>> emptyErr = validator.validate(
                DayChonLienKetRequest.builder().lienKetIds(List.of()).phamVi("TON").build());
        assertFalse(emptyErr.isEmpty());

        List<Integer> over200 = IntStream.rangeClosed(1, 201).boxed().toList();
        Set<ConstraintViolation<DayChonLienKetRequest>> sizeErr = validator.validate(
                DayChonLienKetRequest.builder().lienKetIds(over200).phamVi("TON").build());
        assertFalse(sizeErr.isEmpty());

        Set<ConstraintViolation<CapNhatTrangThaiLienKetHangLoatRequest>> statusOver200 = validator.validate(
                CapNhatTrangThaiLienKetHangLoatRequest.builder().lienKetIds(over200).choPhepDongBo(true).build());
        assertFalse(statusOver200.isEmpty());
    }

    @Test
    void batchTonShopify_chiMoKetNoiMotLanVaBoQuaSkuNgung() {
        KenhBanHang shopify = KenhBanHang.builder().id(2).maKenh("SHOPIFY").tenKenh("Shopify").apiUrl("shop.myshopify.com").apiKey("shpat_ok").trangThai(1).build();
        when(kenhBanHangRepository.findByMaKenh("SHOPIFY")).thenReturn(Optional.of(shopify));
        when(kenhBanHangService.getDecryptedShopifyAccessToken()).thenReturn("shpat_ok");

        TrangThaiDongBoSanPham r1 = buildMapping(101, shopify, buildVariant(11, 1, "SKU-1", BigDecimal.valueOf(200000)), "1001");
        TrangThaiDongBoSanPham r2 = buildMapping(102, shopify, buildVariant(12, 1, "SKU-2", BigDecimal.valueOf(220000)), "1002");
        TrangThaiDongBoSanPham rPaused = buildMapping(103, shopify, buildVariant(13, 1, "SKU-3", BigDecimal.valueOf(230000)), "1003");
        rPaused.setChoPhepDongBo(false);
        rPaused.setTrangThaiDongBo("chua_dong_bo");

        when(trangThaiDongBoSanPhamRepository.findByIdInAndKenhBanHangIdWithDetails(anyCollection(), eq(2)))
                .thenReturn(List.of(r1, r2, rPaused));

        KenhBanHangDongBoServiceImpl.KetNoiDayTon fakeConn = new KenhBanHangDongBoServiceImpl.KetNoiDayTon(
                "shop.myshopify.com", "shpat_ok", 99L, "Kho Chính", Map.of(), null);
        doReturn(fakeConn).when(service).moKetNoiDayTon(shopify);
        when(tonKhoTongHopRepository.sumTongFreeToUseToanHeThongByBienTheIds(anyList())).thenReturn(List.of(
                new Object[]{11, BigDecimal.valueOf(10)},
                new Object[]{12, BigDecimal.valueOf(10)}
        ));
        doReturn(KenhBanHangDongBoServiceImpl.KetQuaGuiTon.THANH_CONG)
                .when(service).dayTonChoDongShopifyTheoMap(any(), eq(fakeConn), anyInt(), isNull(), eq(true));

        DayChonLienKetResultDto kq = service.thucThiDayChonLienKet("SHOPIFY", List.of(101, 102, 103), "TON", TheoDoiDayTon.KHONG_THEO_DOI);

        assertEquals(3, kq.getTongYeuCau());
        assertEquals(2, kq.getSoThanhCong());
        assertEquals(1, kq.getSoBoQuaNgung());
        assertFalse(Boolean.TRUE.equals(rPaused.getChoPhepDongBo()), "Không được tự bật lại SKU đã tắt đồng bộ");
        // N+1 fix: chỉ gọi moKetNoiDayTon đúng 1 lần cho toàn bộ lô
        verify(service, times(1)).moKetNoiDayTon(shopify);
        verify(service, times(2)).dayTonChoDongShopifyTheoMap(any(), eq(fakeConn), eq(10), isNull(), eq(true));
    }

    @Test
    @SuppressWarnings("unchecked")
    void thongTinAnhTikTok_napDuBienTheAnhEmVaGiuNguyenCoGiaChuaChon() {
        KenhBanHang tiktok = KenhBanHang.builder().id(5).maKenh("TIKTOK").tenKenh("TikTok Shop").apiKey("at").shopCipher("ROW_C").trangThai(1).build();
        when(kenhBanHangRepository.findByMaKenh("TIKTOK")).thenReturn(Optional.of(tiktok));
        when(kenhBanHangService.getTikTokAppKey()).thenReturn("ak");
        when(kenhBanHangService.getDecryptedTikTokAppSecret()).thenReturn("as");
        when(kenhBanHangService.getDecryptedTikTokAccessToken()).thenReturn("at");
        when(kenhBanHangService.getTikTokShopCipher()).thenReturn("ROW_C");

        BienTheSanPham bt1 = buildVariant(11, 70, "POLO-S", BigDecimal.valueOf(250000));
        BienTheSanPham bt2 = buildVariant(12, 70, "POLO-M", BigDecimal.valueOf(260000));
        BienTheSanPham bt3 = buildVariant(13, 70, "POLO-L", BigDecimal.valueOf(270000));

        TrangThaiDongBoSanPham r1 = buildMapping(201, tiktok, bt1, "tt_sku_1");
        TrangThaiDongBoSanPham r2 = buildMapping(202, tiktok, bt2, "tt_sku_2");
        TrangThaiDongBoSanPham r3 = buildMapping(203, tiktok, bt3, "tt_sku_3");
        r2.setPriceDirty(true); // SKU anh em không được chọn nhưng đang chờ đồng bộ giá từ trước

        when(trangThaiDongBoSanPhamRepository.findByIdInAndKenhBanHangIdWithDetails(anyCollection(), eq(5)))
                .thenReturn(List.of(r1));
        when(trangThaiDongBoSanPhamRepository.findActiveByKenhIdAndSanPhamIdsWithDetails(eq(5), eq(Set.of(70))))
                .thenReturn(List.of(r1, r2, r3));

        doAnswer(inv -> {
            List<TrangThaiDongBoSanPham> rows = inv.getArgument(1);
            for (TrangThaiDongBoSanPham r : rows) {
                if (Objects.equals(r.getId(), 201)) {
                    r.setInfoDirty(false);
                    r.setImageDirty(false);
                }
            }
            return null;
        }).when(service).dayMotSanPhamDirtyTheoKenh(eq(tiktok), anyList(), any(SanPhamDaCapNhatEvent.class));

        DayChonLienKetResultDto kq = service.thucThiDayChonLienKet("TIKTOK", List.of(201), "THONG_TIN_ANH", TheoDoiDayTon.KHONG_THEO_DOI);

        assertEquals(1, kq.getSoSanPhamCha());
        ArgumentCaptor<List<TrangThaiDongBoSanPham>> rowsCap = ArgumentCaptor.forClass(List.class);
        ArgumentCaptor<SanPhamDaCapNhatEvent> evCap = ArgumentCaptor.forClass(SanPhamDaCapNhatEvent.class);
        verify(service).dayMotSanPhamDirtyTheoKenh(eq(tiktok), rowsCap.capture(), evCap.capture());

        assertEquals(3, rowsCap.getValue().size(), "Phải nạp đủ 3 SKU anh em của sản phẩm cha");
        assertTrue(evCap.getValue().isDoiThongTin());
        assertTrue(evCap.getValue().getBienTheDoiGiaIds().isEmpty());
        assertTrue(Boolean.TRUE.equals(r2.getPriceDirty()), "Cờ priceDirty của SKU anh em không được chọn phải được bảo toàn");
    }

    @Test
    void phamViGiaLazada_chiGoiApiGiaKhongGoiUpdateProductVaGiuInfoDirty() throws Exception {
        KenhBanHang lazada = KenhBanHang.builder().id(3).maKenh("LAZADA").tenKenh("Lazada").apiKey("at").trangThai(1).build();
        when(kenhBanHangRepository.findByMaKenh("LAZADA")).thenReturn(Optional.of(lazada));
        when(kenhBanHangService.getLazadaAppKey("LAZADA")).thenReturn("ak");
        when(kenhBanHangService.getDecryptedLazadaAppSecret("LAZADA")).thenReturn("as");
        when(kenhBanHangService.getDecryptedLazadaAccessToken("LAZADA")).thenReturn("at");

        BienTheSanPham bt = buildVariant(21, 80, "JEAN-30", BigDecimal.valueOf(399000));
        TrangThaiDongBoSanPham row = buildMapping(301, lazada, bt, "987654321");
        row.setInfoDirty(true);

        when(trangThaiDongBoSanPhamRepository.findByIdInAndKenhBanHangIdWithDetails(anyCollection(), eq(3)))
                .thenReturn(List.of(row));
        when(trangThaiDongBoSanPhamRepository.findActiveByKenhIdAndSanPhamIdsWithDetails(eq(3), eq(Set.of(80))))
                .thenReturn(List.of(row));
        when(lazadaClient.updatePriceQuantity(any(), any(), any(), anyString()))
                .thenReturn(objectMapper.readTree("{\"code\":\"0\"}"));

        DayChonLienKetResultDto kq = service.thucThiDayChonLienKet("LAZADA", List.of(301), "GIA", TheoDoiDayTon.KHONG_THEO_DOI);

        assertEquals(1, kq.getSoThanhCong());
        verify(lazadaClient, times(1)).updatePriceQuantity(any(), any(), any(), anyString());
        verify(lazadaClient, never()).updateProduct(any(), any(), any(), anyString());
        assertFalse(Boolean.TRUE.equals(row.getPriceDirty()));
        assertTrue(Boolean.TRUE.equals(row.getInfoDirty()), "Chỉ đồng bộ giá bán không được xóa nhầm infoDirty đang chờ");
    }

    @Test
    void dongBoNgayServiceDayChon_nhoHonHoacBang5ChayNhanh_lonHon5HoacThongTinChayNen() {
        var dongBoService = mock(com.dev.backend.services.KenhBanHangDongBoService.class);
        when(dongBoService.coKenh("SHOPIFY")).thenReturn(true);
        DongBoNgayService dongBoNgay = new DongBoNgayService(dongBoService, Runnable::run, Clock.systemUTC(), Runnable::run);

        // <= 5 SKU phạm vi TON -> chạy trực tiếp (chayNen = false)
        DayChonLienKetRequest smallTon = DayChonLienKetRequest.builder().lienKetIds(List.of(1, 2)).phamVi("TON").build();
        when(dongBoService.xacThucVaTomTatDayChon("SHOPIFY", smallTon)).thenReturn(
                DayChonLienKetResultDto.builder().phamVi("TON").tongYeuCau(2).soBoQuaNgung(0).soSanPhamCha(1).build());
        when(dongBoService.thucThiDayChonLienKet(eq("SHOPIFY"), anyList(), eq("TON"), any())).thenReturn(
                DayChonLienKetResultDto.builder().chayNen(false).phamVi("TON").tongYeuCau(2).soThanhCong(2).build());

        DayChonLienKetResultDto kqNhanh = dongBoNgay.dayChon("shopify", smallTon);
        assertFalse(kqNhanh.isChayNen());
        assertEquals(2, kqNhanh.getSoThanhCong());
        assertNull(dongBoNgay.hienTai("SHOPIFY"));

        // > 5 SKU phạm vi TON -> chạy nền + lưu phiên trong DongBoNgayService
        List<Integer> sixIds = List.of(1, 2, 3, 4, 5, 6);
        DayChonLienKetRequest largeTon = DayChonLienKetRequest.builder().lienKetIds(sixIds).phamVi("TON").build();
        when(dongBoService.xacThucVaTomTatDayChon("SHOPIFY", largeTon)).thenReturn(
                DayChonLienKetResultDto.builder().phamVi("TON").tongYeuCau(6).soBoQuaNgung(0).soSanPhamCha(2).build());
        when(dongBoService.thucThiDayChonLienKet(eq("SHOPIFY"), anyList(), eq("TON"), any())).thenAnswer(inv -> {
            TheoDoiDayTon td = inv.getArgument(3);
            td.batDauDay(6);
            td.daDay("S1", null, true, null);
            return DayChonLienKetResultDto.builder().phamVi("TON").tongYeuCau(6).soThanhCong(6).build();
        });

        DayChonLienKetResultDto kqNen = dongBoNgay.dayChon("shopify", largeTon);
        assertTrue(kqNen.isChayNen());
        assertNotNull(kqNen.getPhienNen());
        assertNotNull(dongBoNgay.hienTai("SHOPIFY"));
    }

    @Test
    void capNhatTrangThaiHangLoat_xuLyHonHopVaKhongGoiApiLeTungDong() {
        KenhBanHang kenh = KenhBanHang.builder().id(2).maKenh("SHOPIFY").tenKenh("Shopify").trangThai(1).build();
        when(kenhBanHangRepository.findByMaKenh("SHOPIFY")).thenReturn(Optional.of(kenh));
        TrangThaiDongBoSanPham rBat = buildMapping(1, kenh, buildVariant(11, 1, "S1", BigDecimal.TEN), "101");
        TrangThaiDongBoSanPham rNgung = buildMapping(2, kenh, buildVariant(12, 1, "S2", BigDecimal.TEN), "102");
        rNgung.setChoPhepDongBo(false);
        rNgung.setTrangThaiDongBo("chua_dong_bo");

        when(trangThaiDongBoSanPhamRepository.findByIdInAndKenhBanHangIdWithDetails(anyCollection(), eq(2)))
                .thenReturn(List.of(rBat, rNgung));

        CapNhatTrangThaiHangLoatResultDto kq = service.capNhatTrangThaiLienKetHangLoat(
                "SHOPIFY", CapNhatTrangThaiLienKetHangLoatRequest.builder().lienKetIds(List.of(1, 2)).choPhepDongBo(true).build());

        assertEquals(2, kq.getTongYeuCau());
        assertEquals(1, kq.getSoDaDoi());
        assertEquals(1, kq.getSoBoQua());
        assertTrue(Boolean.TRUE.equals(rNgung.getChoPhepDongBo()));
        verify(trangThaiDongBoSanPhamRepository, times(1)).saveAll(any());
    }

    private static BienTheSanPham buildVariant(int btId, int spId, String sku, BigDecimal giaBan) {
        SanPhamQuanAo sp = SanPhamQuanAo.builder()
                .id(spId)
                .maSanPham("SP-" + spId)
                .tenSanPham("Áo Polo Thể Thao Nam FCentric Premium")
                .trangThai(1)
                .build();
        return BienTheSanPham.builder()
                .id(btId)
                .sanPham(sp)
                .maSku(sku)
                .giaBan(giaBan)
                .mauSac(MauSac.builder().id(1).tenMau("Đen").build())
                .size(Size.builder().id(1).tenSize("M").build())
                .chatLieu(ChatLieu.builder().id(1).tenChatLieu("Cotton").build())
                .trangThai(1)
                .build();
    }

    private static TrangThaiDongBoSanPham buildMapping(int id, KenhBanHang kenh, BienTheSanPham bt, String maKenh) {
        return TrangThaiDongBoSanPham.builder()
                .id(id)
                .kenhBanHang(kenh)
                .bienTheSanPham(bt)
                .maSanPhamKenh(maKenh)
                .trangThaiDongBo("thanh_cong")
                .choPhepDongBo(true)
                .infoDirty(false)
                .priceDirty(false)
                .imageDirty(false)
                .build();
    }
}
