package com.dev.backend.services.impl.entities;

import com.dev.backend.config.SecurityContextHolder;
import com.dev.backend.constant.variables.IRoleType;
import com.dev.backend.dto.request.AnhSanPhamSapXep;
import com.dev.backend.dto.request.BienTheSanPhamUpdating;
import com.dev.backend.dto.request.SanPhamQuanAoBasicInfoUpdating;
import com.dev.backend.dto.request.SanPhamQuanAoUpdating;
import com.dev.backend.dto.request.TikTokPriceUpdateRequest;
import com.dev.backend.dto.request.TikTokProductCreateRequest;
import com.dev.backend.dto.response.FileObjectInfo;
import com.dev.backend.dto.response.entities.LienKetSanPhamDto;
import com.dev.backend.dto.response.entities.NguoiDungAuthInfo;
import com.dev.backend.dto.response.entities.SanPhamQuanAoDto;
import com.dev.backend.entities.*;
import com.dev.backend.event.SanPhamDaCapNhatEvent;
import com.dev.backend.event.SanPhamDongBoEventListener;
import com.dev.backend.i18n.LoiThamSoException;
import com.dev.backend.mapper.SanPhamQuanAoMapper;
import com.dev.backend.repository.*;
import com.dev.backend.services.KenhBanHangDongBoService;
import com.dev.backend.services.KenhBanHangService;
import com.dev.backend.services.MinioService;
import com.dev.backend.services.lazada.LazadaClient;
import com.dev.backend.services.multitable.DieuHanhHeThongService;
import com.dev.backend.services.tiktok.TikTokShopClient;
import com.dev.backend.workers.OmnichannelOrderSyncJob;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import jakarta.persistence.TypedQuery;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.lang.reflect.Constructor;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Kiểm thử đơn vị cho TASK 1: phát sự kiện sửa sản phẩm, listener BEFORE/AFTER_COMMIT,
 * đánh dấu dirty + đẩy ngầm, thuLai giữ giá sàn, vá Lazada/TikTok/Shopify.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class SanPhamAutoSyncTask1Test {

    private static final int SP_ID = 1;
    private static final int MAU_DEN = 25;
    private static final int SIZE_S = 18;
    private static final int SIZE_M = 19;

    // ── Mocks cho KenhBanHangDongBoServiceImpl ──
    @Mock private KenhBanHangRepository kenhBanHangRepository;
    @Mock private TrangThaiDongBoSanPhamRepository trangThaiDongBoSanPhamRepository;
    @Mock private BienTheSanPhamRepository bienTheRepo;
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

    // ── Mocks cho SanPhamQuanAoService ──
    @Mock private SanPhamQuanAoRepository sanPhamRepo;
    @Mock private EntityManager entityManager;
    @Mock private TypedQuery<BienTheSanPham> truyVanBienThe;
    @Mock private DanhMucQuanAoService danhMucQuanAoService;
    @Mock private BienTheSanPhamService bienTheSanPhamService;
    @Mock private BienTheSanPhamRepository bienTheSanPhamRepository;
    @Mock private MauSacService mauSacService;
    @Mock private SizeService sizeService;
    @Mock private ChatLieuService chatLieuService;
    @Mock private NguoiDungService nguoiDungService;
    @Mock private LichSuThayDoiService spLichSuService;
    @Mock private AnhBienTheService anhBienTheService;
    @Mock private AnhBienTheRepository spAnhBienTheRepo;
    @Mock private AnhQuanAoRepository spAnhQuanAoRepo;
    @Mock private TepTinService tepTinService;
    @Mock private MinioService spMinioService;
    @Mock private SanPhamQuanAoMapper sanPhamQuanAoMapper;
    @Mock private GiaBanBienTheService giaBanBienTheService;
    @Mock private DieuHanhHeThongService spDieuHanhService;
    @Mock private ApplicationEventPublisher eventPublisher;

    // ── Mocks khác ──
    @Mock private KenhBanHangDongBoService dongBoServiceMock;
    @Mock private RestTemplate restTemplate;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private KenhBanHangDongBoServiceImpl dongBoService;
    private SanPhamQuanAoService sanPhamService;
    private SanPhamQuanAo sanPham;
    private MauSac den;
    private Size sizeS;
    private Size sizeM;
    private ChatLieu chatLieu;

    @BeforeEach
    void setUp() throws Exception {
        dongBoService = new KenhBanHangDongBoServiceImpl(
                kenhBanHangRepository,
                trangThaiDongBoSanPhamRepository,
                bienTheRepo,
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
        ReflectionTestUtils.setField(dongBoService, "donBanHangRepository", donBanHangRepository);

        sanPhamService = new SanPhamQuanAoService(sanPhamRepo);
        Map<String, Object> spDeps = new LinkedHashMap<>();
        spDeps.put("entityManager", entityManager);
        spDeps.put("danhMucQuanAoService", danhMucQuanAoService);
        spDeps.put("bienTheSanPhamService", bienTheSanPhamService);
        spDeps.put("bienTheSanPhamRepository", bienTheSanPhamRepository);
        spDeps.put("mauSacService", mauSacService);
        spDeps.put("sizeService", sizeService);
        spDeps.put("chatLieuService", chatLieuService);
        spDeps.put("nguoiDungService", nguoiDungService);
        spDeps.put("lichSuThayDoiService", spLichSuService);
        spDeps.put("anhBienTheService", anhBienTheService);
        spDeps.put("anhBienTheRepository", spAnhBienTheRepo);
        spDeps.put("anhQuanAoRepository", spAnhQuanAoRepo);
        spDeps.put("tepTinService", tepTinService);
        spDeps.put("minioService", spMinioService);
        spDeps.put("sanPhamQuanAoMapper", sanPhamQuanAoMapper);
        spDeps.put("giaBanBienTheService", giaBanBienTheService);
        spDeps.put("dieuHanhHeThongService", spDieuHanhService);
        spDeps.put("eventPublisher", eventPublisher);
        spDeps.forEach((k, v) -> ReflectionTestUtils.setField(sanPhamService, k, v));

        SecurityContextHolder.setUser(NguoiDungAuthInfo.builder()
                .id(7)
                .vaiTro(Set.of(IRoleType.quan_tri_vien))
                .build());
        when(nguoiDungService.getOne(7)).thenReturn(Optional.of(NguoiDung.builder().id(7).build()));

        DanhMucQuanAo dm = DanhMucQuanAo.builder().id(28).tenDanhMuc("Áo khoác").build();
        when(danhMucQuanAoService.getOne(28)).thenReturn(Optional.of(dm));

        den = MauSac.builder().id(MAU_DEN).maMau("MS-2691").tenMau("Đen").build();
        sizeS = Size.builder().id(SIZE_S).maSize("S").tenSize("S").build();
        sizeM = Size.builder().id(SIZE_M).maSize("M").tenSize("M").build();
        chatLieu = ChatLieu.builder().id(36).maChatLieu("CL-4036").tenChatLieu("Nylon").build();
        when(mauSacService.getOne(MAU_DEN)).thenReturn(Optional.of(den));
        when(sizeService.getOne(SIZE_S)).thenReturn(Optional.of(sizeS));
        when(sizeService.getOne(SIZE_M)).thenReturn(Optional.of(sizeM));

        sanPham = SanPhamQuanAo.builder()
                .id(SP_ID)
                .maSanPham("AK2610051")
                .tenSanPham("Áo khoác cũ")
                .moTa("Mô tả cũ")
                .danhMuc(dm)
                .trangThai(1)
                .build();
        sanPham.setBienTheSanPhams(new ArrayList<>());
        sanPham.setAnhQuanAos(new ArrayList<>());

        when(sanPhamRepo.findById(SP_ID)).thenAnswer(inv -> Optional.of(sanPham));
        when(sanPhamRepo.findDetailById(SP_ID)).thenAnswer(inv -> Optional.of(sanPham));
        when(sanPhamRepo.save(any(SanPhamQuanAo.class))).thenAnswer(inv -> inv.getArgument(0));
        when(sanPhamQuanAoMapper.toDto(any())).thenReturn(SanPhamQuanAoDto.builder().id(SP_ID).build());
        when(bienTheSanPhamRepository.findBySanPham_Id(SP_ID)).thenAnswer(inv -> new ArrayList<>(sanPham.getBienTheSanPhams()));
        when(bienTheSanPhamRepository.findIdDaPhatSinhGiaoDich(SP_ID)).thenReturn(List.of());
        when(bienTheSanPhamRepository.findIdConTonKho(SP_ID)).thenReturn(List.of());

        when(entityManager.createQuery(anyString(), eq(BienTheSanPham.class))).thenReturn(truyVanBienThe);
        when(truyVanBienThe.setParameter(anyString(), any())).thenReturn(truyVanBienThe);
        when(truyVanBienThe.getResultList()).thenReturn(List.of());

        when(entityManager.createNativeQuery(anyString())).thenAnswer(inv -> {
            String sql = inv.getArgument(0);
            Query q = mock(Query.class);
            when(q.setParameter(anyString(), any())).thenReturn(q);
            if (sql.startsWith("SELECT COUNT(DISTINCT")) {
                when(q.getSingleResult()).thenReturn(0L);
            } else if (sql.contains("dot_kiem_ke")) {
                when(q.getResultList()).thenReturn(List.of());
            } else {
                when(q.getSingleResult()).thenReturn(new Object[]{null, null});
            }
            return q;
        });

        when(bienTheSanPhamService.update(anyInt(), any(BienTheSanPham.class))).thenAnswer(inv -> inv.getArgument(1));
        AtomicInteger nextBtId = new AtomicInteger(200);
        when(bienTheSanPhamService.create(any(BienTheSanPham.class))).thenAnswer(inv -> {
            BienTheSanPham bt = inv.getArgument(0);
            bt.setId(nextBtId.incrementAndGet());
            return bt;
        });

        when(spMinioService.upload(any(MultipartFile.class), anyString())).thenAnswer(inv -> inv.getArgument(1));
        when(spMinioService.getPublicUrl(anyString())).thenAnswer(inv -> "https://minio/" + inv.getArgument(0));
        when(spMinioService.getObjectInfo(anyString()))
                .thenReturn(FileObjectInfo.builder().userMetadata(Map.of("file-extension", "png")).build());
        AtomicInteger nextTepId = new AtomicInteger(900);
        when(tepTinService.create(any(TepTin.class))).thenAnswer(inv -> {
            TepTin t = inv.getArgument(0);
            t.setId(nextTepId.incrementAndGet());
            return t;
        });
        when(anhBienTheService.create(any(AnhBienThe.class))).thenAnswer(inv -> inv.getArgument(0));
        when(anhBienTheService.update(anyInt(), any(AnhBienThe.class))).thenAnswer(inv -> inv.getArgument(1));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clear();
    }

    // ── 1. SanPhamQuanAoService phát SanPhamDaCapNhatEvent ──

    @Test
    void updateBasicInfo_doiTenVaMoTa_phatSuKienDoiThongTin() {
        SanPhamQuanAoBasicInfoUpdating dto = SanPhamQuanAoBasicInfoUpdating.builder()
                .tenSanPham("Áo khoác mới")
                .moTa("Mô tả mới")
                .danhMucId(28)
                .build();

        sanPhamService.updateBasicInfo(SP_ID, dto);

        ArgumentCaptor<SanPhamDaCapNhatEvent> captor = ArgumentCaptor.forClass(SanPhamDaCapNhatEvent.class);
        verify(eventPublisher).publishEvent(captor.capture());
        SanPhamDaCapNhatEvent ev = captor.getValue();
        assertEquals(SP_ID, ev.getSanPhamId());
        assertTrue(ev.isDoiThongTin());
        assertFalse(ev.isDoiAnhSanPham());
        assertFalse(ev.isNgungKinhDoanh());
    }

    @Test
    void update_doiGiaAnhVaThemBienThe_phatSuKienDayDu() throws Exception {
        BienTheSanPham btCu = BienTheSanPham.builder()
                .id(11)
                .sanPham(sanPham)
                .mauSac(den)
                .size(sizeS)
                .chatLieu(chatLieu)
                .maSku("AK2610051-CL-4036-S-MS-2691")
                .giaVon(new BigDecimal("100000"))
                .giaBan(new BigDecimal("120000"))
                .trangThai(1)
                .build();
        sanPham.getBienTheSanPhams().add(btCu);

        SanPhamQuanAoUpdating updating = SanPhamQuanAoUpdating.builder()
                .id(SP_ID)
                .maSanPham("AK2610051")
                .tenSanPham("Áo khoác đã sửa tên")
                .moTa("Mô tả cũ")
                .danhMucId(28)
                .mucTonToiThieu(5)
                .trangThai(1)
                .giaVonMacDinh(BigDecimal.ZERO)
                .giaBanMacDinh(BigDecimal.ZERO)
                .isImageUpdated(true)
                .anhSanPhamSapXep(List.of(AnhSanPhamSapXep.builder().viTriTep(0).build()))
                .bienTheSanPhams(List.of(
                        BienTheSanPhamUpdating.builder()
                                .id(11).mauSacId(MAU_DEN).sizeId(SIZE_S)
                                .giaVon(new BigDecimal("100000")).giaBan(new BigDecimal("150000"))
                                .trangThai(1).viTriAnh(0).build(),
                        BienTheSanPhamUpdating.builder()
                                .id(null).mauSacId(MAU_DEN).sizeId(SIZE_M)
                                .giaVon(new BigDecimal("100000")).giaBan(new BigDecimal("150000"))
                                .trangThai(1).build()
                ))
                .build();

        sanPhamService.update(updating, List.of(anh("sp.png")), List.of(anh("bt.png")));

        ArgumentCaptor<SanPhamDaCapNhatEvent> captor = ArgumentCaptor.forClass(SanPhamDaCapNhatEvent.class);
        verify(eventPublisher).publishEvent(captor.capture());
        SanPhamDaCapNhatEvent ev = captor.getValue();
        assertTrue(ev.isDoiThongTin());
        assertTrue(ev.isDoiAnhSanPham());
        assertTrue(ev.getBienTheDoiGiaIds().contains(11));
        assertTrue(ev.getBienTheDoiAnhIds().contains(11));
        assertFalse(ev.getBienTheThemMoiIds().isEmpty());
    }

    @Test
    void changeStatus_ngungVaMoLaiKinhDoanh_phatDungCoSuKien() {
        sanPhamService.changeStatus(SP_ID, 2);

        ArgumentCaptor<SanPhamDaCapNhatEvent> c1 = ArgumentCaptor.forClass(SanPhamDaCapNhatEvent.class);
        verify(eventPublisher, times(1)).publishEvent(c1.capture());
        assertTrue(c1.getValue().isNgungKinhDoanh());
        assertFalse(c1.getValue().isMoLaiKinhDoanh());

        sanPhamService.changeStatus(SP_ID, 1);

        ArgumentCaptor<SanPhamDaCapNhatEvent> c2 = ArgumentCaptor.forClass(SanPhamDaCapNhatEvent.class);
        verify(eventPublisher, times(2)).publishEvent(c2.capture());
        assertFalse(c2.getAllValues().get(1).isNgungKinhDoanh());
        assertTrue(c2.getAllValues().get(1).isMoLaiKinhDoanh());
    }

    // ── 2. SanPhamDongBoEventListener BEFORE_COMMIT & AFTER_COMMIT ──

    @Test
    void eventListener_chuyenTiepBeforeVaAfterCommit_boQuaSuKienRong() {
        SanPhamDongBoEventListener listener = new SanPhamDongBoEventListener(dongBoServiceMock);
        SanPhamDaCapNhatEvent empty = SanPhamDaCapNhatEvent.builder().sanPhamId(SP_ID).build();

        listener.danhDauDirtyTruocCommit(empty);
        listener.handleSauCommit(empty);
        verifyNoInteractions(dongBoServiceMock);

        SanPhamDaCapNhatEvent valid = SanPhamDaCapNhatEvent.builder().sanPhamId(SP_ID).doiThongTin(true).build();
        listener.danhDauDirtyTruocCommit(valid);
        listener.handleSauCommit(valid);
        verify(dongBoServiceMock).danhDauDirtyTheoSuKien(valid);
        verify(dongBoServiceMock).xuLySuKienCapNhatSanPham(valid);
    }

    // ── 3. danhDauDirtyTheoSuKien ──

    @Test
    void danhDauDirtyTheoSuKien_danhDauDungVaBoQuaKenhTatDongNgungVaBoQuaKenhMa() {
        KenhBanHang shopifyBat = KenhBanHang.builder().id(1).maKenh("SHOPIFY").trangThai(1).build();
        KenhBanHang lazadaBat = KenhBanHang.builder().id(2).maKenh("LAZADA").trangThai(1).build();
        KenhBanHang shopeeTat = KenhBanHang.builder().id(3).maKenh("SHOPEE").trangThai(0).build();
        BienTheSanPham bt = BienTheSanPham.builder().id(101).maSku("SKU-101").build();

        TrangThaiDongBoSanPham rowBat = TrangThaiDongBoSanPham.builder()
                .id(1).kenhBanHang(shopifyBat).bienTheSanPham(bt).choPhepDongBo(true).build();
        TrangThaiDongBoSanPham rowNgung = TrangThaiDongBoSanPham.builder()
                .id(2).kenhBanHang(shopifyBat).bienTheSanPham(bt).choPhepDongBo(false).build();
        TrangThaiDongBoSanPham rowBoQuaKenh = TrangThaiDongBoSanPham.builder()
                .id(3).kenhBanHang(lazadaBat).bienTheSanPham(bt).choPhepDongBo(true).build();
        TrangThaiDongBoSanPham rowKenhTat = TrangThaiDongBoSanPham.builder()
                .id(4).kenhBanHang(shopeeTat).bienTheSanPham(bt).choPhepDongBo(true).build();

        when(trangThaiDongBoSanPhamRepository.findBySanPhamIdWithDetails(SP_ID))
                .thenReturn(List.of(rowBat, rowNgung, rowBoQuaKenh, rowKenhTat));

        SanPhamDaCapNhatEvent ev = SanPhamDaCapNhatEvent.builder()
                .sanPhamId(SP_ID)
                .bienTheDoiGiaIds(List.of(101))
                .bienTheDoiAnhIds(List.of(101))
                .bienTheThemMoiIds(List.of(102))
                .boQuaKenhMa("LAZADA")
                .build();

        dongBoService.danhDauDirtyTheoSuKien(ev);

        assertTrue(Boolean.TRUE.equals(rowBat.getInfoDirty()));
        assertTrue(Boolean.TRUE.equals(rowBat.getPriceDirty()));
        assertTrue(Boolean.TRUE.equals(rowBat.getImageDirty()));

        assertFalse(Boolean.TRUE.equals(rowNgung.getInfoDirty()));
        assertFalse(Boolean.TRUE.equals(rowNgung.getPriceDirty()));
        assertFalse(Boolean.TRUE.equals(rowBoQuaKenh.getInfoDirty()));
        assertFalse(Boolean.TRUE.equals(rowKenhTat.getInfoDirty()));
        verify(trangThaiDongBoSanPhamRepository).saveAll(argThat(it -> {
            int count = 0;
            for (TrangThaiDongBoSanPham ignored : it) count++;
            return count == 1;
        }));
    }

    // ── 4. thuLai(lienKetId) giữ đúng giaBanSan & trả cờ dirty ──

    @Test
    void thuLai_traDungGiaBanSanLechGiaVaCoDirty() {
        KenhBanHang kenh = KenhBanHang.builder().id(1).maKenh("SHOPIFY")
                .apiUrl("https://fcentric-store.myshopify.com/admin/api/2024-01")
                .apiKey("shpat_token").trangThai(1).build();
        when(kenhBanHangService.getDecryptedShopifyAccessToken()).thenReturn("shpat_token");
        BienTheSanPham bt = BienTheSanPham.builder().id(101).sanPham(sanPham).maSku("POLO-BLK-M")
                .giaBan(BigDecimal.valueOf(250000)).trangThai(1).build();
        Instant synced = Instant.parse("2026-12-01T10:00:00Z");
        TrangThaiDongBoSanPham mapping = TrangThaiDongBoSanPham.builder()
                .id(11).kenhBanHang(kenh).bienTheSanPham(bt)
                .maSanPhamKenh("48123456789").trangThaiDongBo("that_bai")
                .giaBanSan(BigDecimal.valueOf(200000)).choPhepDongBo(true)
                .infoDirty(true).priceDirty(false).imageDirty(true).lastInfoSyncAt(synced)
                .build();

        when(trangThaiDongBoSanPhamRepository.findById(11)).thenReturn(Optional.of(mapping));
        List<Object[]> stock = new ArrayList<>();
        stock.add(new Object[]{101, BigDecimal.valueOf(6)});
        when(tonKhoTongHopRepository.sumTongFreeToUseToanHeThongByBienTheIds(eq(List.of(101)))).thenReturn(stock);
        when(trangThaiDongBoSanPhamRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        KenhBanHangDongBoServiceImpl spy = spy(dongBoService);
        Map<String, KenhBanHangDongBoServiceImpl.ShopifyVariantInfo> skuMap = Map.of(
                "polo-blk-m", new KenhBanHangDongBoServiceImpl.ShopifyVariantInfo(1001L, 2001L, 3001L, null));
        KenhBanHangDongBoServiceImpl.KetNoiDayTon ketNoi = new KenhBanHangDongBoServiceImpl.KetNoiDayTon(
                "fcentric-store.myshopify.com", "shpat_token", 99L, "Shop location", skuMap, null);
        doReturn(ketNoi).when(spy).moKetNoiDayTon(kenh);
        doReturn(KenhBanHangDongBoServiceImpl.KetQuaGuiTon.THANH_CONG)
                .when(spy).guiTonLenShopify(any(), any(), any(), eq(2001L), eq(6));

        LienKetSanPhamDto dto = spy.thuLai(11);

        assertEquals(0, BigDecimal.valueOf(200000).compareTo(dto.getGiaBanSan()));
        assertTrue(Boolean.TRUE.equals(dto.getLechGia()));
        assertTrue(Boolean.TRUE.equals(dto.getChoPhepDongBo()));
        assertEquals(Boolean.TRUE, dto.getInfoDirty());
        assertEquals(Boolean.FALSE, dto.getPriceDirty());
        assertEquals(Boolean.TRUE, dto.getImageDirty());
        assertEquals(synced, dto.getLastInfoSyncAt());
    }

    // ── 5. Lazada batch XML & price-only XML & escapeCdata ──

    @Test
    @SuppressWarnings({"rawtypes", "unchecked"})
    void lazadaXmlHelpers_tachPriceKhoiBatchTonVaXuLyCdataAnToan() throws Exception {
        Class<?> dongClass = Class.forName("com.dev.backend.services.impl.entities.KenhBanHangDongBoServiceImpl$DongCanCapNhat");
        Constructor<?> ctor = dongClass.getDeclaredConstructor(
                TrangThaiDongBoSanPham.class, int.class, String.class, String.class);
        ctor.setAccessible(true);
        Object hopLe = ctor.newInstance(new TrangThaiDongBoSanPham(), 7, "998877", "SKU-1");
        Object khongSo = ctor.newInstance(new TrangThaiDongBoSanPham(), 3, "ABC", "SKU-BAD");

        String stockXml = KenhBanHangDongBoServiceImpl.buildLazadaBatchXml((List) List.of(hopLe, khongSo)).toString();
        assertTrue(stockXml.contains("<SkuId>998877</SkuId>"));
        assertTrue(stockXml.contains("<Quantity>7</Quantity>"));
        assertFalse(stockXml.contains("<Price>"));
        assertFalse(stockXml.contains("ABC"));

        Map<String, BigDecimal> prices = new LinkedHashMap<>();
        prices.put("998877", new BigDecimal("199000"));
        prices.put("BAD", new BigDecimal("100000"));
        prices.put("111", BigDecimal.ZERO);
        String priceXml = KenhBanHangDongBoServiceImpl.buildLazadaPriceOnlyXml(prices);
        assertTrue(priceXml.contains("<SkuId>998877</SkuId>"));
        assertTrue(priceXml.contains("<Price>199000.00</Price>"));
        assertFalse(priceXml.contains("<Quantity>"));
        assertFalse(priceXml.contains("BAD"));
        assertFalse(priceXml.contains("111"));

        String escaped = KenhBanHangDongBoServiceImpl.escapeCdata("Mô tả]]>nguy hiểm");
        assertTrue(escaped.contains("]]]]><![CDATA[>"));
        assertFalse(escaped.replace("]]]]><![CDATA[>", "").contains("]]>"));
    }

    // ── 6. taoProductSignatureTikTok ──

    @Test
    void taoProductSignatureTikTok_thayDoiKhiDoiDescGiaThuocTinhVaAttributes() {
        BienTheSanPham bt1 = BienTheSanPham.builder()
                .id(101).maSku("SKU-1").giaBan(new BigDecimal("150000"))
                .mauSac(den).size(sizeS).chatLieu(chatLieu).build();
        Map<Integer, TepTin> imgs = Map.of(101, TepTin.builder().tenLuuTru("img/den.png").build());
        List<TikTokProductCreateRequest.ProductAttribute> attrs = List.of(
                TikTokProductCreateRequest.ProductAttribute.builder()
                        .id("100149")
                        .values(List.of(TikTokProductCreateRequest.AttributeValue.builder().id("1").name("Việt Nam").build()))
                        .build()
        );
        List<TikTokProductCreateRequest.ImageUri> mainImgs = List.of(
                TikTokProductCreateRequest.ImageUri.builder().uri("tos-main-1").build());

        String sigBase = KenhBanHangDongBoServiceImpl.taoProductSignatureTikTok(
                "Áo Polo FCentric", "Mô tả 1", "601", "WH1", mainImgs, List.of(bt1), imgs, attrs);
        assertNotNull(sigBase);
        assertTrue(sigBase.matches("^[0-9a-f]{64}$"));

        String sigDesc = KenhBanHangDongBoServiceImpl.taoProductSignatureTikTok(
                "Áo Polo FCentric", "Mô tả 2", "601", "WH1", mainImgs, List.of(bt1), imgs, attrs);
        assertNotEquals(sigBase, sigDesc);

        BienTheSanPham btGiaKhac = BienTheSanPham.builder()
                .id(101).maSku("SKU-1").giaBan(new BigDecimal("175000"))
                .mauSac(den).size(sizeS).chatLieu(chatLieu).build();
        assertNotEquals(sigBase, KenhBanHangDongBoServiceImpl.taoProductSignatureTikTok(
                "Áo Polo FCentric", "Mô tả 1", "601", "WH1", mainImgs, List.of(btGiaKhac), imgs, attrs));

        BienTheSanPham btSizeKhac = BienTheSanPham.builder()
                .id(101).maSku("SKU-1").giaBan(new BigDecimal("150000"))
                .mauSac(den).size(sizeM).chatLieu(chatLieu).build();
        assertNotEquals(sigBase, KenhBanHangDongBoServiceImpl.taoProductSignatureTikTok(
                "Áo Polo FCentric", "Mô tả 1", "601", "WH1", mainImgs, List.of(btSizeKhac), imgs, attrs));

        List<TikTokProductCreateRequest.ProductAttribute> attrsKhac = List.of(
                TikTokProductCreateRequest.ProductAttribute.builder()
                        .id("100149")
                        .values(List.of(TikTokProductCreateRequest.AttributeValue.builder().id("2").name("Hàn Quốc").build()))
                        .build()
        );
        assertNotEquals(sigBase, KenhBanHangDongBoServiceImpl.taoProductSignatureTikTok(
                "Áo Polo FCentric", "Mô tả 1", "601", "WH1", mainImgs, List.of(bt1), imgs, attrsKhac));
    }

    // ── 7. TikTokShopClient.updateProductPrices ──

    @Test
    @SuppressWarnings("unchecked")
    void updateProductPrices_goiDungEndpointVaKiemTraThamSo() {
        TikTokShopClient client = new TikTokShopClient(restTemplate, objectMapper);
        ArgumentCaptor<String> urlCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<HttpEntity<String>> reqCaptor = ArgumentCaptor.forClass(HttpEntity.class);
        when(restTemplate.exchange(urlCaptor.capture(), eq(HttpMethod.POST), reqCaptor.capture(), eq(String.class)))
                .thenReturn(new ResponseEntity<>("{\"code\":0,\"message\":\"Success\"}", HttpStatus.OK));

        TikTokPriceUpdateRequest payload = TikTokPriceUpdateRequest.builder()
                .skus(List.of(TikTokPriceUpdateRequest.SkuPriceItem.builder()
                        .id("sku_1")
                        .price(TikTokPriceUpdateRequest.PriceValue.builder().amount("150000").currency("VND").build())
                        .build()))
                .build();

        JsonNode res = client.updateProductPrices("app_k", "app_s", "tok_1", "cipher_1", "778899", payload);

        assertEquals(0, res.path("code").asInt());
        assertTrue(urlCaptor.getValue().contains("/product/202309/products/778899/prices/update"));
        assertTrue(urlCaptor.getValue().contains("shop_cipher=cipher_1"));
        assertEquals("tok_1", reqCaptor.getValue().getHeaders().getFirst("x-tts-access-token"));
        assertTrue(reqCaptor.getValue().getBody().contains("\"amount\":\"150000\""));
        assertTrue(reqCaptor.getValue().getBody().contains("\"currency\":\"VND\""));

        assertThrows(LoiThamSoException.class, () -> client.updateProductPrices(
                "app_k", "app_s", "tok_1", "cipher_1", "778899",
                TikTokPriceUpdateRequest.builder().skus(List.of()).build()));
    }

    // ── 8. xuLySuKienCapNhatSanPham: đẩy tồn 0 khi ngừng KD, bỏ qua boQuaKenhMa & giữ dirty khi lỗi ──

    @Test
    void xuLySuKienCapNhatSanPham_ngungKinhDoanh_dayTonVe0VaBoQuaKenhMa() {
        KenhBanHang shopifyKenh = KenhBanHang.builder().id(1).maKenh("SHOPIFY")
                .apiUrl("https://fcentric-store.myshopify.com/admin/api/2024-01").trangThai(1).build();
        BienTheSanPham bt = BienTheSanPham.builder().id(101).sanPham(sanPham).maSku("POLO-BLK-M")
                .giaBan(BigDecimal.valueOf(250000)).trangThai(1).build();
        TrangThaiDongBoSanPham row = TrangThaiDongBoSanPham.builder()
                .id(1).kenhBanHang(shopifyKenh).bienTheSanPham(bt)
                .maSanPhamKenh("555001").trangThaiDongBo("thanh_cong").choPhepDongBo(true).build();
        when(trangThaiDongBoSanPhamRepository.findBySanPhamIdWithDetails(SP_ID)).thenReturn(List.of(row));

        KenhBanHangDongBoServiceImpl spy = spy(dongBoService);
        Map<String, KenhBanHangDongBoServiceImpl.ShopifyVariantInfo> skuMap = Map.of(
                "polo-blk-m", new KenhBanHangDongBoServiceImpl.ShopifyVariantInfo(555001L, 2001L, 3001L, null));
        KenhBanHangDongBoServiceImpl.KetNoiDayTon ketNoi = new KenhBanHangDongBoServiceImpl.KetNoiDayTon(
                "fcentric-store.myshopify.com", "shpat_token", 99L, "Shop location", skuMap, null);
        doReturn(ketNoi).when(spy).moKetNoiDayTon(shopifyKenh);
        doReturn(KenhBanHangDongBoServiceImpl.KetQuaGuiTon.THANH_CONG)
                .when(spy).guiTonLenShopify(any(), any(), any(), eq(2001L), eq(0));

        // Bỏ qua đúng SHOPIFY -> không đẩy
        spy.xuLySuKienCapNhatSanPham(SanPhamDaCapNhatEvent.builder()
                .sanPhamId(SP_ID).ngungKinhDoanh(true).boQuaKenhMa("SHOPIFY").build());
        verify(spy, never()).guiTonLenShopify(any(), any(), any(), any(), anyInt());

        // Không bỏ qua -> đẩy tồn = 0 lên Shopify
        spy.xuLySuKienCapNhatSanPham(SanPhamDaCapNhatEvent.builder()
                .sanPhamId(SP_ID).ngungKinhDoanh(true).build());
        verify(spy).guiTonLenShopify(any(), any(), any(), eq(2001L), eq(0));
    }

    @Test
    void xuLySuKienCapNhatSanPham_loiDayGiaShopifyVaLazada_giuNguyenPriceDirtyVaGhiLoi() throws Exception {
        KenhBanHang shopifyKenh = KenhBanHang.builder().id(1).maKenh("SHOPIFY").tenKenh("Shopify FCentric")
                .apiUrl("https://fcentric-store.myshopify.com/admin/api/2024-01").trangThai(1).build();
        KenhBanHang lazadaKenh = KenhBanHang.builder().id(2).maKenh("LAZADA").tenKenh("Lazada FCentric")
                .trangThai(1).build();
        BienTheSanPham bt = BienTheSanPham.builder().id(101).sanPham(sanPham).maSku("POLO-BLK-M")
                .giaBan(BigDecimal.valueOf(250000)).trangThai(1).build();

        TrangThaiDongBoSanPham shopifyRow = TrangThaiDongBoSanPham.builder()
                .id(1).kenhBanHang(shopifyKenh).bienTheSanPham(bt).maSanPhamKenh("555001")
                .choPhepDongBo(true).priceDirty(true).infoDirty(false).imageDirty(false).build();
        TrangThaiDongBoSanPham lazadaRow = TrangThaiDongBoSanPham.builder()
                .id(2).kenhBanHang(lazadaKenh).bienTheSanPham(bt).maSanPhamKenh("998877")
                .choPhepDongBo(true).priceDirty(true).infoDirty(false).imageDirty(false).build();

        when(trangThaiDongBoSanPhamRepository.findBySanPhamIdWithDetails(SP_ID))
                .thenReturn(List.of(shopifyRow, lazadaRow));
        when(kenhBanHangService.getDecryptedShopifyAccessToken()).thenReturn("shpat_tok");
        when(kenhBanHangService.getLazadaAppKey("LAZADA")).thenReturn("ak");
        when(kenhBanHangService.getDecryptedLazadaAppSecret("LAZADA")).thenReturn("as");
        when(kenhBanHangService.getDecryptedLazadaAccessToken("LAZADA")).thenReturn("at");
        when(lazadaClient.updatePriceQuantity(eq("ak"), eq("as"), eq("at"), anyString()))
                .thenReturn(objectMapper.readTree("{\"code\":\"500\",\"message\":\"Invalid price\"}"));

        KenhBanHangDongBoServiceImpl spy = spy(dongBoService);
        doReturn(false).when(spy).capNhatGiaBienTheShopify(any(), any(), eq(555001L), any(), any());

        spy.xuLySuKienCapNhatSanPham(SanPhamDaCapNhatEvent.builder()
                .sanPhamId(SP_ID).bienTheDoiGiaIds(List.of(101)).build());

        assertTrue(Boolean.TRUE.equals(shopifyRow.getPriceDirty()));
        assertEquals("that_bai", shopifyRow.getTrangThaiDongBo());
        assertNotNull(shopifyRow.getChiTietLoi());

        assertTrue(Boolean.TRUE.equals(lazadaRow.getPriceDirty()));
        assertEquals("that_bai", lazadaRow.getTrangThaiDongBo());
        assertNotNull(lazadaRow.getChiTietLoi());
    }

    private static MultipartFile anh(String ten) {
        return new MockMultipartFile("anh", ten, "image/png",
                new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3});
    }
}
