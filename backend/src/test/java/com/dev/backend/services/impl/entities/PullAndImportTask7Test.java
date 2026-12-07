package com.dev.backend.services.impl.entities;

import com.dev.backend.dto.request.CapNhatTuSanRequest;
import com.dev.backend.dto.request.NhapSanPhamTuSanRequest;
import com.dev.backend.dto.response.customize.*;
import com.dev.backend.entities.*;
import com.dev.backend.exception.customize.CommonException;
import com.dev.backend.repository.*;
import com.dev.backend.services.KenhBanHangService;
import com.dev.backend.services.MinioService;
import com.dev.backend.services.lazada.LazadaClient;
import com.dev.backend.services.multitable.DieuHanhHeThongService;
import com.dev.backend.services.shopee.ShopeeClient;
import com.dev.backend.services.tiktok.TikTokShopClient;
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
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Kiểm thử đơn vị cho TASK 7:
 * - Tải sản phẩm từ 4 sàn không crash NOT NULL khi gặp SKU mới, bảo toàn trạng thái ngừng đồng bộ
 * - Sửa phân trang Shopee đa trạng thái (NORMAL/UNLIST/BANNED) & bỏ tạo liên kết giả Lazada khi soSku == 0
 * - Nhận diện sai lệch tên/giá của SKU đã liên kết & gợi ý thuộc tính khi nhập mới
 * - KenhBanHangNhapSanPhamService tự tạo màu/size/chất liệu mới, tái sử dụng thuộc tính chuẩn hóa, chặn IDOR
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PullAndImportTask7Test {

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

    @Mock private SanPhamQuanAoRepository sanPhamQuanAoRepository;
    @Mock private MauSacRepository mauSacRepository;
    @Mock private SizeRepository sizeRepository;
    @Mock private ChatLieuRepository chatLieuRepository;
    @Mock private DanhMucQuanAoRepository danhMucQuanAoRepository;

    private KenhBanHangDongBoServiceImpl dongBoService;
    private KenhBanHangNhapSanPhamService nhapService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        nhapService = new KenhBanHangNhapSanPhamService(
                kenhBanHangRepository,
                sanPhamQuanAoRepository,
                bienTheSanPhamRepository,
                trangThaiDongBoSanPhamRepository,
                mauSacRepository,
                sizeRepository,
                chatLieuRepository,
                danhMucQuanAoRepository
        );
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
        ReflectionTestUtils.setField(dongBoService, "kenhBanHangNhapSanPhamService", nhapService);

        when(trangThaiDongBoSanPhamRepository.save(any())).thenAnswer(inv -> {
            TrangThaiDongBoSanPham s = inv.getArgument(0);
            if (s.getBienTheSanPham() == null) {
                fail("Không được phép lưu TrangThaiDongBoSanPham với bienTheSanPham == null");
            }
            return s;
        });
    }

    @Test
    void taiSanPhamTikTok_khongLuuSkuLa_baoToanNgungDongBo_vaGoiYThuocTinhStaging() {
        KenhBanHang tiktok = KenhBanHang.builder().id(5).maKenh("TIKTOK").tenKenh("TikTok Shop").trangThai(1).build();
        when(kenhBanHangRepository.findByMaKenh("TIKTOK")).thenReturn(Optional.of(tiktok));
        when(kenhBanHangService.getTikTokAppKey()).thenReturn("ak");
        when(kenhBanHangService.getDecryptedTikTokAppSecret()).thenReturn("as");
        when(kenhBanHangService.getDecryptedTikTokAccessToken()).thenReturn("at");
        when(kenhBanHangService.getTikTokShopCipher()).thenReturn("ROW_123");

        SanPhamQuanAo sp = SanPhamQuanAo.builder().id(10).tenSanPham("Áo Polo Cổ Điển").trangThai(1).build();
        BienTheSanPham btDaCo = BienTheSanPham.builder().id(101).sanPham(sp).maSku("POLO-BLK-M").giaBan(BigDecimal.valueOf(250000)).build();
        TrangThaiDongBoSanPham ngungDong = TrangThaiDongBoSanPham.builder()
                .id(501).kenhBanHang(tiktok).bienTheSanPham(btDaCo)
                .maSanPhamKenh("99001").trangThaiDongBo("ngung_dong_bo").choPhepDongBo(false)
                .build();
        when(trangThaiDongBoSanPhamRepository.findByKenhBanHangId(5)).thenReturn(List.of(ngungDong));
        when(bienTheSanPhamRepository.findByMaSkuIgnoreCase("POLO-BLK-M")).thenReturn(Optional.of(btDaCo));
        when(bienTheSanPhamRepository.findByMaSkuIgnoreCase("SAN-NEW-XL")).thenReturn(Optional.empty());

        when(mauSacRepository.findAll()).thenReturn(List.of(MauSac.builder().id(1).maMau("DO").tenMau("Đỏ").build()));
        when(sizeRepository.findAll()).thenReturn(List.of());
        when(chatLieuRepository.findAll()).thenReturn(List.of());

        TikTokSkuDto skuDaCo = TikTokSkuDto.builder()
                .id("99001").sellerSku("POLO-BLK-M")
                .price(new TikTokSkuDto.Price("VND", "250000")).build();
        TikTokSkuDto skuLa = TikTokSkuDto.builder()
                .id("99002").sellerSku("SAN-NEW-XL")
                .price(new TikTokSkuDto.Price("VND", "320000"))
                .salesAttributes(List.of(
                        new TikTokSkuDto.SalesAttribute("Màu sắc", "Đỏ", null),
                        new TikTokSkuDto.SalesAttribute("Kích cỡ", "XXL", null)))
                .build();
        TikTokProductDto p1 = TikTokProductDto.builder()
                .id("173001").title("Áo Polo Cổ Điển").status("ACTIVATE").skus(List.of(skuDaCo)).build();
        TikTokProductDto p2 = TikTokProductDto.builder()
                .id("173002").title("Áo Hoodie Mới Trên Sàn").description("Nỉ bông").status("ACTIVATE").skus(List.of(skuLa)).build();

        TikTokProductSearchResponse searchRes = TikTokProductSearchResponse.builder()
                .code(0)
                .data(TikTokProductSearchResponse.ProductSearchData.builder()
                        .products(List.of(p1, p2))
                        .build())
                .build();
        when(tikTokShopClient.searchProducts(eq("ak"), eq("as"), eq("at"), eq("ROW_123"), anyInt(), isNull()))
                .thenReturn(searchRes);

        TaiSanPhamResultDto result = dongBoService.taiSanPhamTuKenh("TIKTOK");

        assertEquals(2, result.getSoSku());
        assertEquals(1, result.getSoKhongKhop());
        assertEquals("ngung_dong_bo", ngungDong.getTrangThaiDongBo(), "Phải giữ nguyên dòng người dùng đã tắt đồng bộ");
        assertNotNull(result.getSanPhamMoiTrenSan());
        assertEquals(1, result.getSanPhamMoiTrenSan().size());
        SanPhamSanChuaLienKetDto.BienTheSanChuaLienKetDto btPreview = result.getSanPhamMoiTrenSan().get(0).getBienThes().get(0);
        assertEquals("SAN-NEW-XL", btPreview.getMaSkuSan());
        assertEquals(1, btPreview.getMauSacGoiYId());
        assertFalse(btPreview.isTaoMoiMauSac());
        assertTrue(btPreview.isTaoMoiKichCo(), "Size XXL chưa có trong hệ thống phải đánh dấu sẽ tạo mới");
    }

    @Test
    void taiSanPhamLazada_khiSanRong_khongTaoLienKetGia() throws Exception {
        KenhBanHang lazada = KenhBanHang.builder().id(3).maKenh("LAZADA").tenKenh("Lazada").trangThai(1).build();
        when(kenhBanHangRepository.findByMaKenh("LAZADA")).thenReturn(Optional.of(lazada));
        when(kenhBanHangService.getLazadaAppKey("LAZADA")).thenReturn("lzd_ak");
        when(kenhBanHangService.getDecryptedLazadaAppSecret("LAZADA")).thenReturn("lzd_as");
        when(kenhBanHangService.getDecryptedLazadaAccessToken("LAZADA")).thenReturn("lzd_at");
        when(trangThaiDongBoSanPhamRepository.findByKenhBanHangId(3)).thenReturn(List.of());
        when(lazadaClient.getProducts("lzd_ak", "lzd_as", "lzd_at", "all", 50, 0))
                .thenReturn(objectMapper.readTree("{\"code\":\"0\",\"data\":{\"total_products\":0,\"products\":[]}}"));

        TaiSanPhamResultDto res = dongBoService.taiSanPhamTuKenh("LAZADA");

        assertEquals(0, res.getSoSku());
        assertEquals(0, res.getSoMoi());
        verify(trangThaiDongBoSanPhamRepository, never()).save(any());
        verify(bienTheSanPhamRepository, never()).findActiveVariantsWithDetails();
    }

    @Test
    void taiSanPhamShopee_phanTrangDaTrangThai_danhDauBanned_vaBaoSaiLechKhongGhiDeFcentric() throws Exception {
        KenhBanHang shopee = KenhBanHang.builder().id(4).maKenh("SHOPEE_OFFICIAL").tenKenh("Shopee").trangThai(1).build();
        when(kenhBanHangRepository.findByMaKenh("SHOPEE_OFFICIAL")).thenReturn(Optional.of(shopee));
        when(kenhBanHangService.getShopeeShopId("SHOPEE_OFFICIAL")).thenReturn(888L);

        SanPhamQuanAo sp = SanPhamQuanAo.builder().id(20).tenSanPham("Áo Thun Basic").trangThai(1).build();
        BienTheSanPham btNormal = BienTheSanPham.builder()
                .id(201).sanPham(sp).maSku("TEE-WHT-M").giaBan(BigDecimal.valueOf(150000)).build();
        TrangThaiDongBoSanPham mapNormal = TrangThaiDongBoSanPham.builder()
                .id(401).kenhBanHang(shopee).bienTheSanPham(btNormal)
                .maSanPhamKenh("1001:2001").trangThaiDongBo("thanh_cong").choPhepDongBo(true).build();

        BienTheSanPham btBanned = BienTheSanPham.builder()
                .id(202).sanPham(sp).maSku("TEE-BAN-S").giaBan(BigDecimal.valueOf(150000)).build();
        TrangThaiDongBoSanPham mapBanned = TrangThaiDongBoSanPham.builder()
                .id(402).kenhBanHang(shopee).bienTheSanPham(btBanned)
                .maSanPhamKenh("1002").trangThaiDongBo("thanh_cong").choPhepDongBo(true).build();

        when(trangThaiDongBoSanPhamRepository.findByKenhBanHangId(4)).thenReturn(List.of(mapNormal, mapBanned));
        when(bienTheSanPhamRepository.findByMaSkuIgnoreCase("TEE-WHT-M")).thenReturn(Optional.of(btNormal));
        when(bienTheSanPhamRepository.findByMaSkuIgnoreCase("TEE-BAN-S")).thenReturn(Optional.of(btBanned));
        when(bienTheSanPhamRepository.findByMaSkuIgnoreCase("SHP-NEW-01")).thenReturn(Optional.empty());

        ShopeeClient mockShopee = mock(ShopeeClient.class);
        doReturn(mockShopee).when(dongBoService).getShopeeClient(shopee);

        when(mockShopee.getItemList(0, 100, "NORMAL")).thenReturn(objectMapper.readTree(
                "{\"error\":\"\",\"response\":{\"has_next_page\":true,\"next_offset\":1,\"item\":[{\"item_id\":1001}]}}"));
        when(mockShopee.getItemList(1, 100, "NORMAL")).thenReturn(objectMapper.readTree(
                "{\"error\":\"\",\"response\":{\"has_next_page\":false,\"item\":[{\"item_id\":1003}]}}"));
        when(mockShopee.getItemList(0, 100, "UNLIST")).thenReturn(objectMapper.readTree(
                "{\"error\":\"\",\"response\":{\"has_next_page\":false,\"item\":[]}}"));
        when(mockShopee.getItemList(0, 100, "BANNED")).thenReturn(objectMapper.readTree(
                "{\"error\":\"\",\"response\":{\"has_next_page\":false,\"item\":[{\"item_id\":1002}]}}"));

        when(mockShopee.getItemBaseInfo(eq(List.of(1001L, 1003L, 1002L)))).thenReturn(objectMapper.readTree(
                "{\"error\":\"\",\"response\":{\"item_list\":["
                        + "{\"item_id\":1001,\"item_name\":\"Áo Thun Basic Bản Mới\",\"has_model\":true},"
                        + "{\"item_id\":1003,\"item_name\":\"Quần Short Mới\",\"has_model\":false,\"item_sku\":\"SHP-NEW-01\",\"price_info\":[{\"current_price\":199000}]},"
                        + "{\"item_id\":1002,\"item_name\":\"Áo Thun Basic\",\"has_model\":false,\"item_sku\":\"TEE-BAN-S\",\"price_info\":[{\"current_price\":150000}]}"
                        + "]}}"));
        when(mockShopee.getModelList(1001L)).thenReturn(objectMapper.readTree(
                "{\"error\":\"\",\"response\":{\"model\":[{\"model_id\":2001,\"model_sku\":\"TEE-WHT-M\",\"price_info\":[{\"current_price\":175000}]}]}}"));

        TaiSanPhamResultDto res = dongBoService.taiSanPhamTuKenh("SHOPEE_OFFICIAL");

        assertEquals(3, res.getSoSku());
        assertEquals(1, res.getSoKhongKhop());
        assertEquals(1, res.getSoNgung());
        assertTrue(Boolean.TRUE.equals(res.getTaiDuHet()));

        // Sản phẩm BANNED phải giữ maSanPhamKenh, tắt đồng bộ và ghi lý do rõ
        assertEquals("1002", mapBanned.getMaSanPhamKenh());
        assertFalse(Boolean.TRUE.equals(mapBanned.getChoPhepDongBo()));
        assertEquals("that_bai", mapBanned.getTrangThaiDongBo());
        assertTrue(mapBanned.getChiTietLoi().contains("BANNED"));

        // Dữ liệu gốc FCentric không bị tự ý ghi đè, nhưng có danh sách sai lệch trả về modal
        assertEquals("Áo Thun Basic", sp.getTenSanPham());
        assertEquals(BigDecimal.valueOf(150000), btNormal.getGiaBan());
        assertNotNull(res.getSaiLechDaLienKet());
        assertEquals(1, res.getSaiLechDaLienKet().size());
        SanPhamSanSaiLechDto diff = res.getSaiLechDaLienKet().get(0);
        assertTrue(diff.isLechTen());
        assertTrue(diff.isLechGia());
        assertEquals("Áo Thun Basic Bản Mới", diff.getTenTrenSan());
    }

    @Test
    void nhapSanPhamTuSan_tuTaoThuocTinhMoi_taiSuDungThuocTinhChuanHoa_vaLienKetNgay() {
        KenhBanHang shopify = KenhBanHang.builder().id(1).maKenh("SHOPIFY").tenKenh("Shopify").trangThai(1).build();
        DanhMucQuanAo dm = DanhMucQuanAo.builder().id(1).maDanhMuc("AO").tenDanhMuc("Áo").trangThai(1).build();
        MauSac mauDenCoSan = MauSac.builder().id(11).maMau("DEN").tenMau("Đen").build();

        when(kenhBanHangRepository.findByMaKenh("SHOPIFY")).thenReturn(Optional.of(shopify));
        when(danhMucQuanAoRepository.findById(1)).thenReturn(Optional.of(dm));
        when(mauSacRepository.findAll()).thenReturn(List.of(mauDenCoSan));
        when(sizeRepository.findAll()).thenReturn(List.of());
        when(chatLieuRepository.findAll()).thenReturn(List.of());

        when(mauSacRepository.save(any())).thenAnswer(inv -> {
            MauSac m = inv.getArgument(0);
            m.setId(91);
            return m;
        });
        when(sizeRepository.save(any())).thenAnswer(inv -> {
            Size s = inv.getArgument(0);
            s.setId(92);
            return s;
        });
        when(chatLieuRepository.save(any())).thenAnswer(inv -> {
            ChatLieu c = inv.getArgument(0);
            c.setId(93);
            return c;
        });
        when(sanPhamQuanAoRepository.save(any())).thenAnswer(inv -> {
            SanPhamQuanAo sp = inv.getArgument(0);
            sp.setId(500);
            return sp;
        });
        when(bienTheSanPhamRepository.save(any())).thenAnswer(inv -> {
            BienTheSanPham bt = inv.getArgument(0);
            bt.setId(600);
            return bt;
        });

        NhapSanPhamTuSanRequest req = NhapSanPhamTuSanRequest.builder()
                .danhMucId(1)
                .sanPhams(List.of(
                        NhapSanPhamTuSanRequest.MucSanPhamNhap.builder()
                                .maSanPhamChaSan("90001")
                                .tenSanPham("Áo Khoác Nhập Sàn")
                                .bienThes(List.of(
                                        NhapSanPhamTuSanRequest.MucBienTheNhap.builder()
                                                .maSanPhamKenh("90001-1")
                                                .maSkuSan("NEW-JACKET-DEN-XXL")
                                                .tenMauSac("  đen ") // Khớp chuẩn hóa với "Đen" đã có
                                                .tenSize("XXL")
                                                .tenChatLieu("Vải dù 2 lớp")
                                                .giaBan(BigDecimal.valueOf(450000))
                                                .build(),
                                        NhapSanPhamTuSanRequest.MucBienTheNhap.builder()
                                                .maSanPhamKenh("90001-2")
                                                .maSkuSan("NEW-JACKET-MINT-XXL")
                                                .tenMauSac("Xanh mint")
                                                .tenSize("XXL") // Dùng lại size XXL vừa tạo trong cùng request
                                                .tenChatLieu("Vải dù 2 lớp")
                                                .giaBan(BigDecimal.valueOf(460000))
                                                .build()
                                ))
                                .build()))
                .build();

        NhapSanPhamTuSanResultDto res = nhapService.nhapSanPhamTuSan("SHOPIFY", req);

        assertEquals(1, res.getSoSanPhamTaoMoi());
        assertEquals(2, res.getSoBienTheTaoMoi());
        assertEquals(2, res.getSoLienKetTaoMoi());
        assertEquals(1, res.getSoMauSacTaoMoi(), "Đen đã có nên chỉ tạo mới 1 màu Xanh mint");
        assertEquals(1, res.getSoKichCoTaoMoi(), "Size XXL chỉ tạo 1 lần dù dùng cho 2 biến thể");
        assertEquals(1, res.getSoChatLieuTaoMoi(), "Vải dù 2 lớp chỉ tạo 1 lần");
        verify(trangThaiDongBoSanPhamRepository, times(2)).save(argThat(m ->
                "thanh_cong".equals(m.getTrangThaiDongBo()) && Boolean.TRUE.equals(m.getChoPhepDongBo())));
    }

    @Test
    void capNhatTuSan_capNhatTenVaGiaChonLoc_vaChanIdorKhacKenh() {
        KenhBanHang shopify = KenhBanHang.builder().id(1).maKenh("SHOPIFY").tenKenh("Shopify").trangThai(1).build();
        KenhBanHang lazada = KenhBanHang.builder().id(3).maKenh("LAZADA").tenKenh("Lazada").trangThai(1).build();
        SanPhamQuanAo sp = SanPhamQuanAo.builder().id(10).tenSanPham("Tên cũ").trangThai(1).build();
        BienTheSanPham bt = BienTheSanPham.builder().id(101).sanPham(sp).maSku("SKU-1").giaBan(BigDecimal.valueOf(100000)).build();
        TrangThaiDongBoSanPham mapShopify = TrangThaiDongBoSanPham.builder()
                .id(11).kenhBanHang(shopify).bienTheSanPham(bt).giaBanSan(BigDecimal.valueOf(100000)).build();
        TrangThaiDongBoSanPham mapLazada = TrangThaiDongBoSanPham.builder()
                .id(12).kenhBanHang(lazada).bienTheSanPham(bt).build();

        when(kenhBanHangRepository.findByMaKenh("SHOPIFY")).thenReturn(Optional.of(shopify));
        when(trangThaiDongBoSanPhamRepository.findById(11)).thenReturn(Optional.of(mapShopify));
        when(trangThaiDongBoSanPhamRepository.findById(12)).thenReturn(Optional.of(mapLazada));

        CapNhatTuSanRequest validReq = CapNhatTuSanRequest.builder()
                .mucs(List.of(CapNhatTuSanRequest.MucCapNhatTuSan.builder()
                        .lienKetId(11)
                        .capNhatTen(true).tenMoi("Tên mới từ Shopify")
                        .capNhatGia(true).giaMoi(BigDecimal.valueOf(125000))
                        .build()))
                .build();

        CapNhatTuSanResultDto updated = nhapService.capNhatTuSan("SHOPIFY", validReq);
        assertEquals(1, updated.getSoSanPhamCapNhat());
        assertEquals(1, updated.getSoBienTheCapNhat());
        assertEquals("Tên mới từ Shopify", sp.getTenSanPham());
        assertEquals(BigDecimal.valueOf(125000), bt.getGiaBan());

        CapNhatTuSanRequest idorReq = CapNhatTuSanRequest.builder()
                .mucs(List.of(CapNhatTuSanRequest.MucCapNhatTuSan.builder()
                        .lienKetId(12).capNhatTen(true).tenMoi("Hack").build()))
                .build();
        assertThrows(CommonException.class, () -> nhapService.capNhatTuSan("SHOPIFY", idorReq));
    }
}
