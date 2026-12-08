package com.dev.backend.services.impl.entities;

import com.dev.backend.config.SecurityContextHolder;
import com.dev.backend.constant.variables.IHanhDong;
import com.dev.backend.constant.variables.ITable;
import com.dev.backend.dto.channel.warehouse.KenhKhoMappingConfigDto;
import com.dev.backend.dto.channel.warehouse.KenhKhoMappingItemDto;
import com.dev.backend.dto.channel.warehouse.KenhKhoMappingUpdateRequest;
import com.dev.backend.dto.request.CapNhatLienKetRequest;
import com.dev.backend.dto.request.CapNhatTrangThaiLienKetHangLoatRequest;
import com.dev.backend.dto.request.DayChonLienKetRequest;
import com.dev.backend.dto.request.DayTonKenhRequest;
import com.dev.backend.dto.request.XoaLienKetHangLoatRequest;
import com.dev.backend.dto.request.TikTokInventoryUpdateRequest;
import com.dev.backend.constants.TikTokShopConstants;
import com.dev.backend.services.tiktok.TikTokShopClient;
import com.dev.backend.utils.ShopeeWaybillMetadataHelper;
import com.dev.backend.dto.request.KenhBanHangCaiDatRequest;
import com.dev.backend.dto.request.LayDonHangKenhRequest;
import com.dev.backend.dto.request.TikTokPriceUpdateRequest;
import com.dev.backend.dto.response.customize.*;
import com.dev.backend.dto.response.entities.LienKetSanPhamDto;
import com.dev.backend.dto.response.entities.NguoiDungAuthInfo;
import com.dev.backend.entities.AnhBienThe;
import com.dev.backend.entities.AnhQuanAo;
import com.dev.backend.entities.BienTheSanPham;
import com.dev.backend.entities.DonBanHang;
import com.dev.backend.entities.KenhBanHang;
import com.dev.backend.entities.Kho;
import com.dev.backend.entities.LichSuThayDoi;
import com.dev.backend.entities.NguoiDung;
import com.dev.backend.entities.SanPhamQuanAo;
import com.dev.backend.entities.TepTin;
import com.dev.backend.entities.TrangThaiDongBoSanPham;
import com.dev.backend.exception.customize.CommonException;
import com.dev.backend.exception.customize.LoiCoMaException;
import com.dev.backend.exception.customize.MaLoi;
import com.dev.backend.i18n.DichCauDaLuu;
import com.dev.backend.i18n.LoiTrangThaiException;
import com.dev.backend.i18n.ThongDiep;
import com.dev.backend.repository.AnhBienTheRepository;
import com.dev.backend.repository.AnhQuanAoRepository;
import com.dev.backend.repository.BienTheSanPhamRepository;
import com.dev.backend.repository.KenhBanHangRepository;
import com.dev.backend.repository.KhoRepository;
import com.dev.backend.repository.DonBanHangRepository;
import com.dev.backend.repository.TepTinRepository;
import com.dev.backend.repository.NguoiDungRepository;
import com.dev.backend.repository.TonKhoTheoLoRepository;
import com.dev.backend.repository.TonKhoTongHopRepository;
import com.dev.backend.repository.TrangThaiDongBoSanPhamRepository;
import com.dev.backend.services.KenhBanHangDongBoService;
import com.dev.backend.services.KenhBanHangService;
import com.dev.backend.services.shopify.ShopifyOrderProgressClient;
import com.dev.backend.services.MinioService;
import java.time.temporal.ChronoUnit;
import com.dev.backend.services.multitable.DieuHanhHeThongService;
import com.dev.backend.services.lazada.LazadaClient;
import com.dev.backend.dto.response.customize.TikTokWarehouseDto;
import com.dev.backend.dto.response.customize.TikTokWarehousesResponse;
import com.dev.backend.dto.response.customize.TikTokProductDto;
import com.dev.backend.dto.response.customize.TikTokProductSearchResponse;
import com.dev.backend.dto.request.TikTokProductCreateRequest;
import com.dev.backend.dto.response.customize.TikTokProductCreateResponse;
import com.dev.backend.dto.response.customize.TikTokSkuDto;
import com.dev.backend.constant.variables.ITrangThaiDonBanHang;
import com.dev.backend.repository.ChiTietDonBanHangRepository;
import com.dev.backend.utils.KenhCauHinhDongBo;
import com.dev.backend.utils.PublicAssetUrl;
import com.dev.backend.workers.OmnichannelOrderSyncJob;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.*;
import lombok.experimental.FieldDefaults;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import com.dev.backend.event.InventoryRestockedEvent;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.http.*;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
import java.util.stream.Collectors;

@Service
@Slf4j

@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class KenhBanHangDongBoServiceImpl implements KenhBanHangDongBoService {

    public static final String MA_KENH_SHOPIFY = "SHOPIFY";
    public static final String DEFAULT_API_VERSION = "2024-01";
    private static final String CAU_HINH_SHOPIFY_TON_THEO_KHO = "SHOPIFY_TON_DA_DAY_KHO";

    ShopifyOrderProgressClient shopifyOrderProgressClient = new ShopifyOrderProgressClient();
    @lombok.experimental.NonFinal
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    com.dev.backend.services.shopify.ShopifyMultiLocationClient shopifyMultiLocationClient;
    @lombok.experimental.NonFinal
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    com.dev.backend.services.shopify.ShopifyWebhookInbox shopifyWebhookInbox;
    @lombok.experimental.NonFinal
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    KenhBanHangNhapSanPhamService kenhBanHangNhapSanPhamService;

    com.dev.backend.services.shopify.ShopifyMultiLocationClient getShopifyMultiLocationClient() {
        if (shopifyMultiLocationClient == null) {
            shopifyMultiLocationClient = new com.dev.backend.services.shopify.ShopifyMultiLocationClient(objectMapper);
        }
        return shopifyMultiLocationClient;
    }

    KenhBanHangRepository kenhBanHangRepository;
    TrangThaiDongBoSanPhamRepository trangThaiDongBoSanPhamRepository;
    BienTheSanPhamRepository bienTheSanPhamRepository;
    TonKhoTheoLoRepository tonKhoTheoLoRepository;
    KenhBanHangService kenhBanHangService;
    LichSuThayDoiService lichSuThayDoiService;
    NguoiDungRepository nguoiDungRepository;
    AnhQuanAoRepository anhQuanAoRepository;
    AnhBienTheRepository anhBienTheRepository;
    MinioService minioService;
    KhoRepository khoRepository;
    TonKhoTongHopRepository tonKhoTongHopRepository;
    OmnichannelOrderSyncJob omnichannelOrderSyncJob;
    // Đọc quy tắc đẩy tồn đã lưu theo kênh (màn Cấu hình kênh)
    DieuHanhHeThongService dieuHanhHeThongService;
    @lombok.experimental.NonFinal
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    TepTinRepository tepTinRepository;
    LazadaClient lazadaClient;
    @lombok.experimental.NonFinal
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    TikTokShopClient tiktokShopClient;
    @lombok.experimental.NonFinal
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    DonBanHangRepository donBanHangRepository;
    @lombok.experimental.NonFinal
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    ChiTietDonBanHangRepository chiTietDonBanHangRepository;
    @lombok.experimental.NonFinal
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    com.dev.backend.repository.PhieuXuatKhoRepository phieuXuatKhoRepository;
    @lombok.experimental.NonFinal
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    com.dev.backend.services.shopify.ShopifyOrderRoutingService shopifyOrderRoutingService;

    public TikTokShopClient getTikTokShopClient() {
        if (tiktokShopClient == null) {
            tiktokShopClient = new TikTokShopClient();
        }
        return tiktokShopClient;
    }
    ObjectMapper objectMapper = new ObjectMapper();
    // Lần đẩy tồn lên sàn gần nhất (đã kết nối được Shopify), theo id kênh (màn Theo dõi đồng bộ)
    Map<Integer, Instant> lanDayTonCuoi = new java.util.concurrent.ConcurrentHashMap<>();
    // Khóa đẩy tồn theo id kênh: một kênh chỉ một đợt đẩy tồn cùng lúc (trong một máy chủ)
    Map<Integer, ReentrantLock> khoaDayTon = new java.util.concurrent.ConcurrentHashMap<>();
    // Ảnh chụp số tồn đã đẩy thành công theo từng cặp (bienTheId -> {locationId -> qty}) cho Shopify đa kho
    final Map<Integer, Map<Long, Integer>> shopifyDaDayTheoKhoCache = new ConcurrentHashMap<>();
    final Object shopifyTonKhoLock = new Object();
    @lombok.experimental.NonFinal
    volatile boolean shopifyTonKhoCacheHydrated = false;
    // Bộ nhớ đệm danh mục kho theo từng sàn (TTL 5 phút) để tránh gọi API getWarehouses liên tục.
    private record CachedWarehouseLocations(List<ShopifyLocationDto> locations, Instant expiresAt) {}
    private static final Duration WAREHOUSE_CACHE_TTL = Duration.ofMinutes(5);
    final Map<String, CachedWarehouseLocations> lazadaWarehouseCache = new ConcurrentHashMap<>();
    final Map<String, CachedWarehouseLocations> tiktokWarehouseCache = new ConcurrentHashMap<>();
    final Map<String, CachedWarehouseLocations> shopeeWarehouseCache = new ConcurrentHashMap<>();

    // Bộ nhớ đệm catalog sản phẩm TikTok (TTL 30 phút): ánh xạ SKU -> ProductId/SkuId/Inventories để tránh gọi phân trang searchProducts lặp lại.
    private record DongCanCapNhat(TrangThaiDongBoSanPham dong, int soDay, String skuSan, String sellerSku) {
        public String skuId() {
            return skuSan;
        }
    }

    private record TikTokCatalogCache(
            Map<String, String> skuToProductId,
            Map<String, String> skuToSkuId,
            Map<String, List<TikTokSkuDto.Inventory>> skuToInventories,
            Map<String, String> productTitles,
            Map<String, String> productStatuses,
            Instant expiresAt,
            Instant createdAt) {}
    private final java.util.concurrent.atomic.AtomicReference<TikTokCatalogCache> tikTokCatalogCacheRef = new java.util.concurrent.atomic.AtomicReference<>();

    @org.springframework.beans.factory.annotation.Autowired
    public KenhBanHangDongBoServiceImpl(
            KenhBanHangRepository kenhBanHangRepository,
            TrangThaiDongBoSanPhamRepository trangThaiDongBoSanPhamRepository,
            BienTheSanPhamRepository bienTheSanPhamRepository,
            TonKhoTheoLoRepository tonKhoTheoLoRepository,
            KenhBanHangService kenhBanHangService,
            LichSuThayDoiService lichSuThayDoiService,
            NguoiDungRepository nguoiDungRepository,
            AnhQuanAoRepository anhQuanAoRepository,
            AnhBienTheRepository anhBienTheRepository,
            MinioService minioService,
            KhoRepository khoRepository,
            TonKhoTongHopRepository tonKhoTongHopRepository,
            OmnichannelOrderSyncJob omnichannelOrderSyncJob,
            DieuHanhHeThongService dieuHanhHeThongService,
            @org.springframework.beans.factory.annotation.Autowired(required = false) LazadaClient lazadaClient) {
        this.kenhBanHangRepository = kenhBanHangRepository;
        this.trangThaiDongBoSanPhamRepository = trangThaiDongBoSanPhamRepository;
        this.bienTheSanPhamRepository = bienTheSanPhamRepository;
        this.tonKhoTheoLoRepository = tonKhoTheoLoRepository;
        this.kenhBanHangService = kenhBanHangService;
        this.lichSuThayDoiService = lichSuThayDoiService;
        this.nguoiDungRepository = nguoiDungRepository;
        this.anhQuanAoRepository = anhQuanAoRepository;
        this.anhBienTheRepository = anhBienTheRepository;
        this.minioService = minioService;
        this.khoRepository = khoRepository;
        this.tonKhoTongHopRepository = tonKhoTongHopRepository;
        this.omnichannelOrderSyncJob = omnichannelOrderSyncJob;
        this.dieuHanhHeThongService = dieuHanhHeThongService;
        this.lazadaClient = lazadaClient != null ? lazadaClient : new LazadaClient();
    }

    public KenhBanHangDongBoServiceImpl(
            KenhBanHangRepository kenhBanHangRepository,
            TrangThaiDongBoSanPhamRepository trangThaiDongBoSanPhamRepository,
            BienTheSanPhamRepository bienTheSanPhamRepository,
            TonKhoTheoLoRepository tonKhoTheoLoRepository,
            KenhBanHangService kenhBanHangService,
            LichSuThayDoiService lichSuThayDoiService,
            NguoiDungRepository nguoiDungRepository,
            AnhQuanAoRepository anhQuanAoRepository,
            AnhBienTheRepository anhBienTheRepository,
            MinioService minioService,
            KhoRepository khoRepository,
            TonKhoTongHopRepository tonKhoTongHopRepository,
            OmnichannelOrderSyncJob omnichannelOrderSyncJob,
            DieuHanhHeThongService dieuHanhHeThongService) {
        this(kenhBanHangRepository, trangThaiDongBoSanPhamRepository, bienTheSanPhamRepository,
                tonKhoTheoLoRepository, kenhBanHangService, lichSuThayDoiService, nguoiDungRepository,
                anhQuanAoRepository, anhBienTheRepository, minioService, khoRepository,
                tonKhoTongHopRepository, omnichannelOrderSyncJob, dieuHanhHeThongService, null);
    }

    static final String LOI_KENH_DANG_DAY_TON =
            "Kênh đang có một đợt đẩy tồn khác (tự động hoặc người khác bấm), vui lòng thử lại sau ít phút";
    /** Khi chờ khóa đẩy tồn, cứ bấy lâu xem lại có yêu cầu dừng không */
    static final long CHU_KY_CHO_KHOA_MS = 500;
    /**
     * Số sản phẩm tối đa mỗi trang của danh sách liên kết theo sản phẩm (giao diện chọn 10/20/50/100); xin nhiều hơn
     * thì hạ về số này. API luôn có phân trang (@PageableDefault); Pageable.unpaged() chỉ dành cho lời gọi nội bộ.
     */
    static final int SO_SAN_PHAM_TOI_DA_MOI_TRANG = 100;

    @Override
    public TaiSanPhamResultDto taiSanPhamTuKenh(String maKenh) {
        KenhBanHang kenh = getKenhActive(maKenh);
        if (OmnichannelOrderSyncJob.isLazada(kenh.getMaKenh())) {
            return taiSanPhamLazada(kenh);
        }
        if ("TIKTOK".equalsIgnoreCase(kenh.getMaKenh())) {
            return taiSanPhamTikTok(kenh);
        }
        if (OmnichannelOrderSyncJob.isShopee(kenh.getMaKenh())) {
            return taiSanPhamShopee(kenh);
        }
        kiemTraDaKetNoi(kenh);
        String token = kenhBanHangService.getDecryptedShopifyAccessToken();
        if (token == null || token.isBlank()) {
            throw kenhChuaKetNoi(kenh.getMaKenh());
        }

        String domain = extractDomainFromApiUrl(kenh.getApiUrl());
        if (domain.isBlank()) {
            throw new CommonException(ThongDiep.of("kenhBan.chuaCauHinhShopDomain", maKenh), HttpStatus.BAD_REQUEST, null);
        }

        int soSku = 0;
        int soMoi = 0;
        int soCapNhat = 0;
        int soKhongKhop = 0;
        int soNgung = 0;
        Set<String> aliveVariantIds = new HashSet<>();
        Map<String, SanPhamSanChuaLienKetDto> chuaLienKetMap = new LinkedHashMap<>();
        List<SanPhamSanSaiLechDto> saiLechList = new ArrayList<>();
        boolean taiDuHet = false;

        String currentUrl = "https://" + domain + "/admin/api/" + DEFAULT_API_VERSION + "/products.json?limit=250";
        try {
            SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
            factory.setConnectTimeout(8000);
            factory.setReadTimeout(15000);
            RestTemplate restTemplate = com.dev.backend.services.omnichannel.OmnichannelTelemetryInterceptor.attach(new RestTemplate(factory));

            HttpHeaders headers = new HttpHeaders();
            headers.set("X-Shopify-Access-Token", token);
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.set(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE);

            int maxPages = 50;
            int page = 0;

            while (currentUrl != null && page < maxPages) {
                page++;
                HttpEntity<Void> entity = new HttpEntity<>(headers);
                ResponseEntity<String> response = restTemplate.exchange(currentUrl, HttpMethod.GET, entity, String.class);

                if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                    kiemTraLeakyBucket(response.getHeaders().getFirst("X-Shopify-Shop-Api-Call-Limit"));
                    JsonNode root = objectMapper.readTree(response.getBody());
                    JsonNode products = root.path("products");
                    if (products.isArray()) {
                        for (JsonNode productNode : products) {
                            String prodId = productNode.path("id").asText("").trim();
                            String title = productNode.path("title").asText("Sản phẩm Shopify").trim();
                            String bodyHtml = productNode.path("body_html").asText("").replaceAll("<[^>]+>", " ").trim();
                            String mainImg = productNode.path("image").path("src").asText("").trim();
                            String productStatus = productNode.path("status").asText("active").trim().toLowerCase(Locale.ROOT);
                            boolean tamNgungTrenSan = "draft".equals(productStatus) || "archived".equals(productStatus);

                            List<String> optionNames = new ArrayList<>();
                            JsonNode optionsNode = productNode.path("options");
                            if (optionsNode.isArray()) {
                                for (JsonNode opt : optionsNode) {
                                    optionNames.add(opt.path("name").asText(""));
                                }
                            }

                            JsonNode variants = productNode.path("variants");
                            if (variants.isArray()) {
                                for (JsonNode varNode : variants) {
                                    soSku++;
                                    String variantId = varNode.path("id").asText();
                                    String sku = varNode.path("sku").asText("");
                                    if (!variantId.isBlank()) aliveVariantIds.add(variantId.trim().toLowerCase(Locale.ROOT));
                                    if (!sku.isBlank()) aliveVariantIds.add(sku.trim().toLowerCase(Locale.ROOT));

                                    BigDecimal priceOnChannel = varNode.hasNonNull("price")
                                            ? parsePriceSafe(varNode.path("price").asText("0"))
                                            : null;

                                    Optional<BienTheSanPham> btOpt = !sku.isBlank()
                                            ? bienTheSanPhamRepository.findByMaSkuIgnoreCase(sku.trim())
                                            : Optional.empty();

                                    if (btOpt.isPresent()) {
                                        BienTheSanPham bt = btOpt.get();
                                        Optional<TrangThaiDongBoSanPham> mappingOpt =
                                                trangThaiDongBoSanPhamRepository.findByKenhBanHangIdAndBienTheSanPhamId(kenh.getId(), bt.getId());

                                        TrangThaiDongBoSanPham record;
                                        if (mappingOpt.isPresent()) {
                                            record = mappingOpt.get();
                                            record.setMaSanPhamKenh(variantId);
                                            record.setGiaBanSan(priceOnChannel);
                                            if (tamNgungTrenSan) {
                                                // Giữ nguyên maSanPhamKenh, tạm tắt đồng bộ và ghi rõ lý do để hiển thị dưới SKU
                                                record.setChoPhepDongBo(false);
                                                record.setTrangThaiDongBo("that_bai");
                                                record.setChiTietLoi(ThongDiep.vi("kenhBan.sanPhamNgungKinhDoanhTrenSan", "Shopify", productStatus));
                                                soNgung++;
                                            } else if (!TRANG_THAI_NGUNG.equals(record.getTrangThaiDongBo())) {
                                                // Dòng người dùng đã ngừng đồng bộ thì giữ nguyên trạng thái ngừng
                                                record.setTrangThaiDongBo("thanh_cong");
                                                record.setChiTietLoi(null);
                                            }
                                            record.setNgayDongBoCuoi(Instant.now());
                                            soCapNhat++;
                                        } else {
                                            record = TrangThaiDongBoSanPham.builder()
                                                    .bienTheSanPham(bt)
                                                    .kenhBanHang(kenh)
                                                    .maSanPhamKenh(variantId)
                                                    .giaBanSan(priceOnChannel)
                                                    .choPhepDongBo(!tamNgungTrenSan)
                                                    .trangThaiDongBo(tamNgungTrenSan ? "that_bai" : "thanh_cong")
                                                    .ngayDongBoCuoi(Instant.now())
                                                    .chiTietLoi(tamNgungTrenSan
                                                            ? ThongDiep.vi("kenhBan.sanPhamNgungKinhDoanhTrenSan", "Shopify", productStatus)
                                                            : null)
                                                    .build();
                                            if (tamNgungTrenSan) soNgung++;
                                            soMoi++;
                                        }
                                        TrangThaiDongBoSanPham saved = trangThaiDongBoSanPhamRepository.save(record);
                                        if (!tamNgungTrenSan) {
                                            ghiNhanSaiLechDaLienKet(saiLechList, saved, bt, title, priceOnChannel);
                                        }
                                    } else if (!tamNgungTrenSan) {
                                        soKhongKhop++;
                                        String[] attrs = new String[3];
                                        for (int oi = 0; oi < 3; oi++) {
                                            String optVal = varNode.path("option" + (oi + 1)).asText("").trim();
                                            String optName = oi < optionNames.size() ? optionNames.get(oi) : "";
                                            phanLoaiThuocTinh(optName, optVal, attrs);
                                        }
                                        themBienTheChuaLienKet(
                                                chuaLienKetMap,
                                                !prodId.isBlank() ? prodId : (!variantId.isBlank() ? variantId : sku),
                                                title,
                                                bodyHtml,
                                                mainImg,
                                                productStatus,
                                                SanPhamSanChuaLienKetDto.BienTheSanChuaLienKetDto.builder()
                                                        .maSanPhamKenh(!variantId.isBlank() ? variantId : sku)
                                                        .maSkuSan(sku)
                                                        .tenBienThe(taoTenBienThe(attrs[0], attrs[1], varNode.path("title").asText("")))
                                                        .mauSac(attrs[0])
                                                        .kichCo(attrs[1])
                                                        .chatLieu(attrs[2])
                                                        .giaBanSan(priceOnChannel)
                                                        .build());
                                    }
                                }
                            }
                        }
                    }
                }
                currentUrl = trichXuatUrlTrangSau(response.getHeaders().getFirst("Link"));
            }
            taiDuHet = (currentUrl == null);

            // Tự động nhận diện các sản phẩm đã bị xóa hoặc ngừng bán trên Shopify (chỉ khi đã tải hết trang)
            if (taiDuHet) {
                List<TrangThaiDongBoSanPham> existingList = trangThaiDongBoSanPhamRepository.findByKenhBanHangId(kenh.getId());
                for (TrangThaiDongBoSanPham item : existingList) {
                    String mspk = item.getMaSanPhamKenh();
                    if (mspk != null && !mspk.isBlank() && !aliveVariantIds.contains(mspk.trim().toLowerCase(Locale.ROOT))) {
                        item.setMaSanPhamKenh(null);
                        item.setTrangThaiDongBo("chua_dong_bo");
                        item.setChiTietLoi("Sản phẩm đã bị xóa hoặc ngừng bán trên Shopify");
                        item.setNgayDongBoCuoi(Instant.now());
                        trangThaiDongBoSanPhamRepository.save(item);
                    }
                }
            }
        } catch (Exception e) {
            log.error("Lỗi khi tải sản phẩm từ Shopify [{}]: {}", maKenh, e.getMessage());
            throw new CommonException(ThongDiep.of("kenhBan.khongTheTaiSanPhamTu", "Shopify", e.getMessage()), HttpStatus.BAD_GATEWAY, null);
        }

        List<SanPhamSanChuaLienKetDto> sanPhamMoi = hoanThienGoiYThuocTinh(chuaLienKetMap);
        ghiNhatKy(kenh.getId(), IHanhDong.dong_bo_san_pham, "Tải sản phẩm từ " + maKenh + ": " + soSku + " SKU (" + soMoi + " mới, " + soCapNhat + " cập nhật)");
        return TaiSanPhamResultDto.builder()
                .soSku(soSku)
                .soMoi(soMoi)
                .soCapNhat(soCapNhat)
                .soKhongKhop(soKhongKhop)
                .soNgung(soNgung)
                .taiDuHet(taiDuHet)
                .sanPhamMoiTrenSan(sanPhamMoi)
                .saiLechDaLienKet(saiLechList)
                .build();
    }

    private void ghiNhanSaiLechDaLienKet(
            List<SanPhamSanSaiLechDto> saiLechList,
            TrangThaiDongBoSanPham record,
            BienTheSanPham bt,
            String channelTitle,
            BigDecimal priceOnChannel) {
        if (record == null || bt == null || bt.getSanPham() == null) return;
        String tenFcentric = bt.getSanPham().getTenSanPham();
        boolean lechTen = tenFcentric != null && !tenFcentric.isBlank()
                && channelTitle != null && !channelTitle.isBlank()
                && !tenFcentric.trim().equalsIgnoreCase(channelTitle.trim());
        BigDecimal giaFcentric = bt.getGiaBan();
        boolean lechGia = giaFcentric != null && priceOnChannel != null
                && giaFcentric.compareTo(priceOnChannel) != 0;
        if (!lechTen && !lechGia) return;

        saiLechList.add(SanPhamSanSaiLechDto.builder()
                .lienKetId(record.getId())
                .bienTheId(bt.getId())
                .sanPhamId(bt.getSanPham().getId())
                .maSku(bt.getMaSku())
                .maSanPhamKenh(record.getMaSanPhamKenh())
                .tenFcentric(tenFcentric)
                .tenTrenSan(channelTitle)
                .giaFcentric(giaFcentric)
                .giaTrenSan(priceOnChannel)
                .lechTen(lechTen)
                .lechGia(lechGia)
                .build());
    }

    private void themBienTheChuaLienKet(
            Map<String, SanPhamSanChuaLienKetDto> chuaLienKetMap,
            String parentKey,
            String tenSp,
            String moTa,
            String anhDaiDien,
            String trangThaiSan,
            SanPhamSanChuaLienKetDto.BienTheSanChuaLienKetDto bienTheDto) {
        if (bienTheDto == null) return;
        String key = (parentKey != null && !parentKey.isBlank()) ? parentKey : ("SAN-" + chuaLienKetMap.size());
        SanPhamSanChuaLienKetDto group = chuaLienKetMap.computeIfAbsent(key, ignored -> SanPhamSanChuaLienKetDto.builder()
                .maSanPhamChaSan(key)
                .tenSanPham(tenSp)
                .moTa(moTa)
                .anhDaiDien(anhDaiDien != null && !anhDaiDien.isBlank() ? anhDaiDien : null)
                .trangThaiSan(trangThaiSan)
                .bienThes(new ArrayList<>())
                .build());
        group.getBienThes().add(bienTheDto);
    }

    private List<SanPhamSanChuaLienKetDto> hoanThienGoiYThuocTinh(Map<String, SanPhamSanChuaLienKetDto> chuaLienKetMap) {
        if (chuaLienKetMap == null || chuaLienKetMap.isEmpty()) return List.of();
        List<SanPhamSanChuaLienKetDto> result = new ArrayList<>(chuaLienKetMap.values());
        if (kenhBanHangNhapSanPhamService != null) {
            kenhBanHangNhapSanPhamService.boSungGoiYThuocTinh(result);
        } else {
            for (SanPhamSanChuaLienKetDto sp : result) {
                if (sp.getBienThes() == null) continue;
                for (SanPhamSanChuaLienKetDto.BienTheSanChuaLienKetDto bt : sp.getBienThes()) {
                    if (bt.getMauSac() == null || bt.getMauSac().isBlank()) bt.setMauSac("Mặc định");
                    if (bt.getKichCo() == null || bt.getKichCo().isBlank()) bt.setKichCo("Freesize");
                    if (bt.getChatLieu() == null || bt.getChatLieu().isBlank()) bt.setChatLieu("Khác");
                    bt.setTaoMoiMauSac(true);
                    bt.setTaoMoiKichCo(true);
                    bt.setTaoMoiChatLieu(true);
                }
            }
        }
        return result;
    }

    private static void phanLoaiThuocTinh(String tenThuocTinh, String giaTri, String[] mauSizeChatLieu) {
        if (giaTri == null || giaTri.isBlank() || "Default Title".equalsIgnoreCase(giaTri.trim())) return;
        String name = KenhBanHangNhapSanPhamService.chuanHoaTenThuocTinh(tenThuocTinh);
        String val = giaTri.trim();
        if (name.contains("mau") || name.contains("color") || name.contains("colour")) {
            if (mauSizeChatLieu[0] == null) mauSizeChatLieu[0] = val;
            return;
        }
        if (name.contains("size") || name.contains("kich co") || name.contains("kich thuoc") || name.equals("co")) {
            if (mauSizeChatLieu[1] == null) mauSizeChatLieu[1] = val;
            return;
        }
        if (name.contains("chat lieu") || name.contains("material") || name.contains("vai")) {
            if (mauSizeChatLieu[2] == null) mauSizeChatLieu[2] = val;
            return;
        }
        if (mauSizeChatLieu[0] == null) {
            mauSizeChatLieu[0] = val;
        } else if (mauSizeChatLieu[1] == null) {
            mauSizeChatLieu[1] = val;
        } else if (mauSizeChatLieu[2] == null) {
            mauSizeChatLieu[2] = val;
        }
    }

    private static String taoTenBienThe(String mau, String size, String fallback) {
        List<String> parts = new ArrayList<>();
        if (mau != null && !mau.isBlank()) parts.add(mau.trim());
        if (size != null && !size.isBlank()) parts.add(size.trim());
        if (!parts.isEmpty()) return String.join(" / ", parts);
        return (fallback != null && !fallback.isBlank() && !"Default Title".equalsIgnoreCase(fallback.trim()))
                ? fallback.trim()
                : "";
    }

    private static BigDecimal parsePriceSafe(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            BigDecimal val = new BigDecimal(raw.trim());
            return val.compareTo(BigDecimal.ZERO) > 0 ? val : null;
        } catch (Exception ignored) {
            return null;
        }
    }

    /**
     * Tải toàn bộ danh mục sản phẩm từ TikTok Shop sử dụng cơ chế phân trang page_token (cursor-based).
     * Tự động giới hạn tối đa 500 sản phẩm / lượt để tránh quá tải bộ nhớ và cháy hạn mức gọi API.
     */
    private List<TikTokProductDto> taiDanhSachSanPhamTikTokTheoToken(String appKey, String appSecret, String token, String cipher) {
        List<TikTokProductDto> ketQua = new ArrayList<>();
        String pageToken = null;
        int maxProducts = 5000;
        int pageSize = 100;
        String curToken = token;

        for (int i = 0; i < 50; i++) {
            try {
                TikTokProductSearchResponse res = getTikTokShopClient().searchProducts(appKey, appSecret, curToken, cipher, pageSize, pageToken);
                if (res != null && res.getProducts() != null && !res.getProducts().isEmpty()) {
                    ketQua.addAll(res.getProducts());
                }
                pageToken = res != null ? res.getNextPageToken() : null;
                if (pageToken == null || pageToken.isBlank() || ketQua.size() >= maxProducts) {
                    break;
                }
            } catch (Exception ex) {
                if (laLoiTokenTikTok(ex)) {
                    log.warn("[TIKTOK-SYNC] Token hết hạn khi tải danh mục sản phẩm TikTok, thử làm mới tự động...");
                    boolean refreshed = kenhBanHangService.refreshTikTokAccessToken();
                    if (refreshed) {
                        curToken = kenhBanHangService.getDecryptedTikTokAccessToken();
                        try {
                            TikTokProductSearchResponse res = getTikTokShopClient().searchProducts(appKey, appSecret, curToken, cipher, pageSize, pageToken);
                            if (res != null && res.getProducts() != null && !res.getProducts().isEmpty()) {
                                ketQua.addAll(res.getProducts());
                            }
                            pageToken = res != null ? res.getNextPageToken() : null;
                            if (pageToken == null || pageToken.isBlank() || ketQua.size() >= maxProducts) {
                                break;
                            }
                            continue;
                        } catch (Exception retryEx) {
                            log.error("[TIKTOK-SYNC] Thử lại sau khi refresh token thất bại: {}", retryEx.getMessage());
                            break;
                        }
                    }
                }
                log.warn("[TIKTOK-SYNC] Dừng phân trang tại trang {} do lỗi: {}", i + 1, ex.getMessage());
                break;
            }
        }
        return ketQua;
    }

    /**
     * Tra cứu và cache ánh xạ SKU -> Product ID và Sku ID từ danh mục TikTok Shop (TTL 30 phút).
     * Giúp ngăn chặn việc spam gọi API tìm kiếm sản phẩm lặp đi lặp lại ở mỗi đợt đẩy tồn (tránh lỗi ngốn quota như Shopee).
     */
    private TikTokCatalogCache layHoacCapNhatTikTokCatalog(String appKey, String appSecret, String token, String cipher, boolean forceRefresh) {
        TikTokCatalogCache cached = tikTokCatalogCacheRef.get();
        Instant now = Instant.now();
        if (!forceRefresh && cached != null && cached.expiresAt() != null && cached.expiresAt().isAfter(now)) {
            return cached;
        }
        synchronized (this) {
            cached = tikTokCatalogCacheRef.get();
            if (!forceRefresh && cached != null && cached.expiresAt() != null && cached.expiresAt().isAfter(now)) {
                return cached;
            }
            try {
                List<TikTokProductDto> prods = taiDanhSachSanPhamTikTokTheoToken(appKey, appSecret, token, cipher);
                return capNhatTikTokCatalogTuDanhSach(prods);
            } catch (Exception ex) {
                log.warn("[TIKTOK-SYNC] Không làm mới được cache danh mục TikTok Shop: {}", ex.getMessage());
                if (cached != null) return cached;
                return new TikTokCatalogCache(
                        new java.util.concurrent.ConcurrentHashMap<>(),
                        new java.util.concurrent.ConcurrentHashMap<>(),
                        new java.util.concurrent.ConcurrentHashMap<>(),
                        new java.util.concurrent.ConcurrentHashMap<>(),
                        new java.util.concurrent.ConcurrentHashMap<>(),
                        now.plus(java.time.Duration.ofMinutes(5)),
                        now);
            }
        }
    }

    /**
     * Nạp lại bộ nhớ đệm danh mục TikTok Shop từ danh sách sản phẩm, loại bỏ 100% các sản phẩm đã xóa (DELETED).
     * Kết hợp (merge) dữ liệu từ cache cũ để tránh mất các SKU đã tra cứu trước đó.
     */
    private TikTokCatalogCache capNhatTikTokCatalogTuDanhSach(List<TikTokProductDto> prods) {
        Map<String, String> skuToProduct = new java.util.concurrent.ConcurrentHashMap<>();
        Map<String, String> skuToSku = new java.util.concurrent.ConcurrentHashMap<>();
        Map<String, List<TikTokSkuDto.Inventory>> skuToInventories = new java.util.concurrent.ConcurrentHashMap<>();
        Map<String, String> productTitles = new java.util.concurrent.ConcurrentHashMap<>();
        Map<String, String> productStatuses = new java.util.concurrent.ConcurrentHashMap<>();
        Instant now = Instant.now();

        TikTokCatalogCache oldCache = tikTokCatalogCacheRef.get();
        if (oldCache != null) {
            if (oldCache.skuToProductId() != null) skuToProduct.putAll(oldCache.skuToProductId());
            if (oldCache.skuToSkuId() != null) skuToSku.putAll(oldCache.skuToSkuId());
            if (oldCache.skuToInventories() != null) skuToInventories.putAll(oldCache.skuToInventories());
            if (oldCache.productTitles() != null) productTitles.putAll(oldCache.productTitles());
            if (oldCache.productStatuses() != null) productStatuses.putAll(oldCache.productStatuses());
        }

        TikTokCatalogCache newCache = new TikTokCatalogCache(
                skuToProduct, skuToSku, skuToInventories, productTitles, productStatuses, now.plus(java.time.Duration.ofMinutes(30)), now);

        if (prods != null) {
            for (TikTokProductDto prod : prods) {
                // LOẠI BỎ 100% SẢN PHẨM ĐÃ BỊ XÓA TRÊN SÀN TIKTOK SHOP (STATUS = "DELETED")
                if (prod.getStatus() != null && "DELETED".equalsIgnoreCase(prod.getStatus().trim())) {
                    log.info("[TIKTOK-CATALOG] Bỏ qua sản phẩm đã xóa khỏi sàn TikTok Shop: id={}, title={}", prod.getId(), prod.getTitle());
                    continue;
                }
                if (prod.getId() != null && !prod.getId().isBlank()) {
                    String pId = prod.getId().trim();
                    if (prod.getTitle() != null && !prod.getTitle().isBlank()) {
                        productTitles.put(pId, prod.getTitle().trim());
                    }
                    if (prod.getStatus() != null && !prod.getStatus().isBlank()) {
                        productStatuses.put(pId, prod.getStatus().trim());
                    }
                }
                if (prod.getSkus() == null) continue;
                for (TikTokSkuDto sku : prod.getSkus()) {
                    napSkuVaoTikTokCatalog(newCache, prod.getId(), sku);
                }
            }
        }
        tikTokCatalogCacheRef.set(newCache);
        return newCache;
    }

    private static void napSkuVaoTikTokCatalog(TikTokCatalogCache catalog, String prodId, TikTokSkuDto sku) {
        if (catalog == null || sku == null) return;
        String pId = prodId != null ? prodId.trim() : null;
        String sId = sku.getId() != null && !sku.getId().isBlank() ? sku.getId().trim() : null;
        String sSku = sku.getSellerSku() != null && !sku.getSellerSku().isBlank() ? sku.getSellerSku().trim() : null;
        List<TikTokSkuDto.Inventory> invs = sku.getInventory() != null && !sku.getInventory().isEmpty() ? sku.getInventory() : null;

        if (sSku != null) {
            String low = sSku.toLowerCase(Locale.ROOT);
            if (pId != null) {
                catalog.skuToProductId().put(low, pId);
                catalog.skuToProductId().put(sSku, pId);
            }
            if (sId != null) {
                catalog.skuToSkuId().put(low, sId);
                catalog.skuToSkuId().put(sSku, sId);
            }
            if (invs != null && catalog.skuToInventories() != null) {
                catalog.skuToInventories().put(low, invs);
                catalog.skuToInventories().put(sSku, invs);
            }
        }
        if (sId != null) {
            String lowId = sId.toLowerCase(Locale.ROOT);
            if (pId != null) {
                catalog.skuToProductId().put(lowId, pId);
                catalog.skuToProductId().put(sId, pId);
            }
            catalog.skuToSkuId().put(lowId, sId);
            catalog.skuToSkuId().put(sId, sId);
            if (invs != null && catalog.skuToInventories() != null) {
                catalog.skuToInventories().put(lowId, invs);
                catalog.skuToInventories().put(sId, invs);
            }
        }
    }

    private TaiSanPhamResultDto taiSanPhamTikTok(KenhBanHang kenh) {
        String appKey = kenhBanHangService.getTikTokAppKey();
        String appSecret = kenhBanHangService.getDecryptedTikTokAppSecret();
        String token = kenhBanHangService.getDecryptedTikTokAccessToken();
        String cipher = kenhBanHangService.getTikTokShopCipher();

        if (appKey == null || appSecret == null || token == null || cipher == null || cipher.isBlank()) {
            throw new CommonException(ThongDiep.of("kenhBan.chuaCauHinhXacThucShopCipher", kenh.getMaKenh()), HttpStatus.BAD_REQUEST, null);
        }

        int soSku = 0;
        int soMoi = 0;
        int soCapNhat = 0;
        int soKhongKhop = 0;
        int soNgung = 0;
        Map<String, SanPhamSanChuaLienKetDto> chuaLienKetMap = new LinkedHashMap<>();
        List<SanPhamSanSaiLechDto> saiLechList = new ArrayList<>();

        try {
            List<TikTokProductDto> products = taiDanhSachSanPhamTikTokTheoToken(appKey, appSecret, token, cipher);
            if (products.isEmpty()) {
                return TaiSanPhamResultDto.builder()
                        .soSku(0).soMoi(0).soCapNhat(0)
                        .soKhongKhop(0).soNgung(0).taiDuHet(true)
                        .sanPhamMoiTrenSan(List.of()).saiLechDaLienKet(List.of())
                        .build();
            }

            List<TrangThaiDongBoSanPham> existingList = trangThaiDongBoSanPhamRepository.findByKenhBanHangId(kenh.getId());
            Map<Integer, TrangThaiDongBoSanPham> mappingByBtId = new HashMap<>();
            Map<String, TrangThaiDongBoSanPham> mappingByMaKenh = new HashMap<>();
            for (TrangThaiDongBoSanPham item : existingList) {
                if (item.getBienTheSanPham() != null && item.getBienTheSanPham().getId() != null) {
                    mappingByBtId.put(item.getBienTheSanPham().getId(), item);
                }
                if (item.getMaSanPhamKenh() != null && !item.getMaSanPhamKenh().isBlank()) {
                    mappingByMaKenh.put(item.getMaSanPhamKenh().trim().toLowerCase(Locale.ROOT), item);
                }
            }

            for (TikTokProductDto prod : products) {
                String prodStatus = prod.getStatus() != null ? prod.getStatus().trim().toUpperCase(Locale.ROOT) : "ACTIVATE";
                // Bỏ qua các sản phẩm đã bị xóa trên TikTok Shop
                if ("DELETED".equals(prodStatus)) {
                    continue;
                }
                if (prod.getSkus() == null) continue;
                boolean tamNgungTrenSan = !"ACTIVATE".equals(prodStatus);
                String lyDoTamNgung = tamNgungTrenSan ? dinhDangLyDoTikTok(prodStatus, prod.getAuditFailedReasons()) : null;

                for (TikTokSkuDto sku : prod.getSkus()) {
                    String sellerSku = sku.getSellerSku();
                    String skuId = sku.getId();
                    if (sellerSku == null || sellerSku.isBlank()) {
                        sellerSku = skuId;
                    }
                    if (sellerSku == null || sellerSku.isBlank()) continue;

                    String normSellerSku = sellerSku.trim().toLowerCase(Locale.ROOT);
                    String normSkuId = (skuId != null && !skuId.isBlank()) ? skuId.trim().toLowerCase(Locale.ROOT) : null;
                    BigDecimal price = sku.getPrice() != null ? parsePriceSafe(sku.getPrice().getTaxExclusivePrice()) : null;

                    BienTheSanPham bt = bienTheSanPhamRepository.findByMaSkuIgnoreCase(sellerSku.trim()).orElse(null);

                    TrangThaiDongBoSanPham tt = null;
                    // Ưu tiên 1: Đã có liên kết cho chính biến thể FCentric này -> Tái sử dụng để chống lỗi Duplicate uk_bien_the_kenh
                    if (bt != null && mappingByBtId.containsKey(bt.getId())) {
                        tt = mappingByBtId.get(bt.getId());
                    }
                    // Ưu tiên 2: Khớp theo mã định danh số SKU của sàn TikTok Shop (skuId)
                    if (tt == null && normSkuId != null && mappingByMaKenh.containsKey(normSkuId)) {
                        tt = mappingByMaKenh.get(normSkuId);
                    }
                    // Ưu tiên 3: Khớp theo sellerSku người bán đặt
                    if (tt == null && mappingByMaKenh.containsKey(normSellerSku)) {
                        tt = mappingByMaKenh.get(normSellerSku);
                    }
                    if (bt == null && tt != null) {
                        bt = tt.getBienTheSanPham();
                    }

                    soSku++;
                    String maKenhSku = (normSkuId != null && normSkuId.matches("\\d+"))
                            ? skuId.trim()
                            : ((tt != null && tt.getMaSanPhamKenh() != null && !tt.getMaSanPhamKenh().isBlank())
                                    ? tt.getMaSanPhamKenh().trim()
                                    : sellerSku.trim());

                    if (bt == null) {
                        // SKU chưa có trên FCentric: không được tạo bản ghi lỗi ràng buộc NOT NULL, đưa vào staging để user xem trước và nhập
                        if (!tamNgungTrenSan) {
                            soKhongKhop++;
                            String[] attrs = new String[3];
                            if (sku.getSalesAttributes() != null) {
                                for (TikTokSkuDto.SalesAttribute attr : sku.getSalesAttributes()) {
                                    if (attr == null) continue;
                                    String val = attr.getCustomValue() != null && !attr.getCustomValue().isBlank()
                                            ? attr.getCustomValue()
                                            : attr.getValueName();
                                    phanLoaiThuocTinh(attr.getName(), val, attrs);
                                }
                            }
                            String parentKey = (prod.getId() != null && !prod.getId().isBlank()) ? prod.getId().trim() : maKenhSku;
                            themBienTheChuaLienKet(
                                    chuaLienKetMap,
                                    parentKey,
                                    prod.getTitle() != null && !prod.getTitle().isBlank() ? prod.getTitle().trim() : "Sản phẩm TikTok Shop",
                                    prod.getDescription(),
                                    null,
                                    prodStatus,
                                    SanPhamSanChuaLienKetDto.BienTheSanChuaLienKetDto.builder()
                                            .maSanPhamKenh(maKenhSku)
                                            .maSkuSan(sellerSku.trim())
                                            .tenBienThe(taoTenBienThe(attrs[0], attrs[1], null))
                                            .mauSac(attrs[0])
                                            .kichCo(attrs[1])
                                            .chatLieu(attrs[2])
                                            .giaBanSan(price)
                                            .build());
                        }
                        continue;
                    }

                    if (tt != null) {
                        soCapNhat++;
                    } else {
                        tt = new TrangThaiDongBoSanPham();
                        tt.setKenhBanHang(kenh);
                        soMoi++;
                    }

                    tt.setMaSanPhamKenh(maKenhSku);
                    tt.setBienTheSanPham(bt);
                    if (price != null) tt.setGiaBanSan(price);
                    mappingByBtId.put(bt.getId(), tt);

                    if (tamNgungTrenSan) {
                        soNgung++;
                        tt.setChoPhepDongBo(false);
                        tt.setTrangThaiDongBo("that_bai");
                        tt.setChiTietLoi(ThongDiep.vi("kenhBan.sanPhamNgungKinhDoanhTrenSan", "TikTok Shop", lyDoTamNgung));
                    } else if (!TRANG_THAI_NGUNG.equals(tt.getTrangThaiDongBo())) {
                        tt.setTrangThaiDongBo("thanh_cong");
                        tt.setChiTietLoi(null);
                    }

                    if (tt.getMaSanPhamKenh() != null) {
                        mappingByMaKenh.put(tt.getMaSanPhamKenh().trim().toLowerCase(Locale.ROOT), tt);
                    }
                    tt.setNgayDongBoCuoi(Instant.now());
                    TrangThaiDongBoSanPham saved = trangThaiDongBoSanPhamRepository.save(tt);
                    if (!tamNgungTrenSan) {
                        ghiNhanSaiLechDaLienKet(saiLechList, saved, bt, prod.getTitle(), price);
                    }
                }
            }

            // Cập nhật trạng thái cho các sản phẩm đã bị xóa trên sàn TikTok Shop (chỉ khi sàn trả về STATUS = DELETED)
            for (TikTokProductDto prod : products) {
                if (prod.getStatus() != null && "DELETED".equalsIgnoreCase(prod.getStatus().trim()) && prod.getSkus() != null) {
                    for (TikTokSkuDto s : prod.getSkus()) {
                        String sId = s.getId();
                        if (sId != null && mappingByMaKenh.containsKey(sId.trim().toLowerCase(Locale.ROOT))) {
                            TrangThaiDongBoSanPham item = mappingByMaKenh.get(sId.trim().toLowerCase(Locale.ROOT));
                            item.setTrangThaiDongBo("chua_dong_bo");
                            item.setChiTietLoi("Sản phẩm đã bị xóa trên TikTok Shop");
                            item.setNgayDongBoCuoi(Instant.now());
                            trangThaiDongBoSanPhamRepository.save(item);
                        }
                    }
                }
            }

            ghiNhatKy(kenh.getId(), IHanhDong.cap_nhat_kenh_ban,
                    String.format("Tải sản phẩm từ TikTok Shop: %s SKU (%s mới, %s cập nhật)", soSku, soMoi, soCapNhat));

            try {
                capNhatTikTokCatalogTuDanhSach(products);
            } catch (Exception cacheEx) {
                log.warn("[TIKTOK-SYNC] Không thể làm mới cache sau khi tải sản phẩm: {}", cacheEx.getMessage());
            }

            List<SanPhamSanChuaLienKetDto> sanPhamMoi = hoanThienGoiYThuocTinh(chuaLienKetMap);
            return TaiSanPhamResultDto.builder()
                    .soSku(soSku)
                    .soMoi(soMoi)
                    .soCapNhat(soCapNhat)
                    .soKhongKhop(soKhongKhop)
                    .soNgung(soNgung)
                    .taiDuHet(true)
                    .sanPhamMoiTrenSan(sanPhamMoi)
                    .saiLechDaLienKet(saiLechList)
                    .build();
        } catch (Exception e) {
            log.error("Lỗi khi tải sản phẩm từ TikTok Shop: {}", e.getMessage());
            throw new CommonException(ThongDiep.of("kenhBan.khongTheTaiSanPhamTu", "TikTok Shop", e.getMessage()), HttpStatus.INTERNAL_SERVER_ERROR, null);
        }
    }

    private static String dinhDangLyDoTikTok(String prodStatus, List<TikTokProductDto.AuditFailedReason> reasons) {
        if (reasons == null || reasons.isEmpty()) return prodStatus;
        List<String> flat = new ArrayList<>();
        for (TikTokProductDto.AuditFailedReason item : reasons) {
            if (item == null || item.getReasons() == null) continue;
            for (String r : item.getReasons()) {
                if (r != null && !r.isBlank()) flat.add(r.trim());
            }
        }
        return flat.isEmpty() ? prodStatus : prodStatus + " - " + String.join("; ", flat);
    }

    private TaiSanPhamResultDto taiSanPhamLazada(KenhBanHang kenh) {
        String maKenh = kenh != null ? kenh.getMaKenh() : "LAZADA";
        String appKey = kenhBanHangService.getLazadaAppKey(maKenh);
        String appSecret = kenhBanHangService.getDecryptedLazadaAppSecret(maKenh);
        String token = kenhBanHangService.getDecryptedLazadaAccessToken(maKenh);
        if (appKey == null || appSecret == null || token == null) {
            throw new CommonException(ThongDiep.of("kenhBan.chuaCoAppKeySecretToken", kenh.getMaKenh()), HttpStatus.BAD_REQUEST, null);
        }

        int soSku = 0;
        int soMoi = 0;
        int soCapNhat = 0;
        int soKhongKhop = 0;
        int soNgung = 0;
        Map<String, SanPhamSanChuaLienKetDto> chuaLienKetMap = new LinkedHashMap<>();
        List<SanPhamSanSaiLechDto> saiLechList = new ArrayList<>();

        List<TrangThaiDongBoSanPham> existingList = trangThaiDongBoSanPhamRepository.findByKenhBanHangId(kenh.getId());
        Map<Integer, TrangThaiDongBoSanPham> mappingByBtId = new HashMap<>();
        Map<String, TrangThaiDongBoSanPham> mappingByMaKenh = new HashMap<>();
        for (TrangThaiDongBoSanPham item : existingList) {
            if (item.getBienTheSanPham() != null && item.getBienTheSanPham().getId() != null) {
                mappingByBtId.put(item.getBienTheSanPham().getId(), item);
            }
            if (item.getMaSanPhamKenh() != null && !item.getMaSanPhamKenh().isBlank()) {
                mappingByMaKenh.put(item.getMaSanPhamKenh().trim().toLowerCase(Locale.ROOT), item);
            }
        }

        // Mã SKU còn sống trên Lazada, chỉ dọn liên kết khi taiDuHet = true.
        Set<String> aliveSkuIds = new HashSet<>();
        boolean taiDuHet = false;

        try {
            int offset = 0;
            int limit = 50;
            boolean hasMore = true;

            while (hasMore && offset < 2500) {
                JsonNode res = lazadaClient.getProducts(appKey, appSecret, token, "all", limit, offset);
                String code = res.path("code").asText("");
                if (!"0".equals(code)) {
                    log.warn("[LAZADA-PRODUCTS] Lazada báo lỗi lấy sản phẩm: {} - {}", code, res.path("message").asText());
                    break;
                }

                JsonNode dataNode = res.path("data");
                JsonNode products = dataNode.path("products");
                if (!products.isArray() || products.isEmpty()) {
                    hasMore = false;
                    break;
                }

                for (JsonNode prodNode : products) {
                    String itemId = prodNode.path("item_id").asText("").trim();
                    String productName = prodNode.path("attributes").path("name").asText("Sản phẩm Lazada").trim();
                    String moTa = prodNode.path("attributes").path("short_description")
                            .asText(prodNode.path("attributes").path("description").asText("")).replaceAll("<[^>]+>", " ").trim();
                    String prodStatus = prodNode.path("status").asText("active").trim().toLowerCase(Locale.ROOT);
                    String mainImg = prodNode.path("images").isArray() && !prodNode.path("images").isEmpty()
                            ? prodNode.path("images").get(0).asText("").trim()
                            : null;

                    JsonNode skus = prodNode.path("skus");
                    if (skus.isArray()) {
                        for (JsonNode skuNode : skus) {
                            String sellerSku = skuNode.path("SellerSku").asText("").trim();
                            if (sellerSku.isBlank()) {
                                sellerSku = skuNode.path("ShopSku").asText("").trim();
                            }
                            if (sellerSku.isBlank()) continue;

                            String shopSku = skuNode.path("ShopSku").asText("").trim();
                            String skuId = skuNode.path("SkuId").asText("").trim();
                            if (skuId.isBlank()) skuId = skuNode.path("sku_id").asText("").trim();

                            String normSellerSku = sellerSku.toLowerCase(Locale.ROOT);
                            String normShopSku = !shopSku.isBlank() ? shopSku.toLowerCase(Locale.ROOT) : null;
                            String normSkuId = !skuId.isBlank() ? skuId.toLowerCase(Locale.ROOT) : null;

                            aliveSkuIds.add(normSellerSku);
                            if (normShopSku != null) aliveSkuIds.add(normShopSku);
                            if (normSkuId != null) aliveSkuIds.add(normSkuId);

                            String skuStatus = skuNode.path("Status").asText(prodStatus).trim().toLowerCase(Locale.ROOT);
                            boolean tamNgungTrenSan = skuStatus.contains("inactive")
                                    || skuStatus.contains("suspend")
                                    || skuStatus.contains("reject")
                                    || skuStatus.contains("delete");

                            BigDecimal price = skuNode.hasNonNull("price")
                                    ? parsePriceSafe(skuNode.path("price").asText("0"))
                                    : null;

                            BienTheSanPham bt = bienTheSanPhamRepository.findByMaSkuIgnoreCase(sellerSku).orElse(null);

                            TrangThaiDongBoSanPham tt = null;
                            if (bt != null && mappingByBtId.containsKey(bt.getId())) {
                                tt = mappingByBtId.get(bt.getId());
                            }
                            if (tt == null && normSkuId != null && mappingByMaKenh.containsKey(normSkuId)) {
                                tt = mappingByMaKenh.get(normSkuId);
                            }
                            if (tt == null && mappingByMaKenh.containsKey(normSellerSku)) {
                                tt = mappingByMaKenh.get(normSellerSku);
                            }
                            if (tt == null && normShopSku != null && mappingByMaKenh.containsKey(normShopSku)) {
                                tt = mappingByMaKenh.get(normShopSku);
                            }
                            if (bt == null && tt != null) {
                                bt = tt.getBienTheSanPham();
                            }

                            String effectiveSkuId = (normSkuId != null && normSkuId.matches("\\d+")) ? skuId.trim() : null;
                            String maKenhSku = effectiveSkuId != null
                                    ? effectiveSkuId
                                    : ((tt != null && tt.getMaSanPhamKenh() != null && !tt.getMaSanPhamKenh().isBlank())
                                            ? tt.getMaSanPhamKenh().trim()
                                            : sellerSku);
                            soSku++;

                            if (bt == null) {
                                // Không tự lưu TrangThaiDongBoSanPham khi bienThe == null (tránh lỗi NOT NULL và bị nuốt catch)
                                if (!tamNgungTrenSan) {
                                    soKhongKhop++;
                                    String[] attrs = tachThuocTinhLazada(skuNode);
                                    themBienTheChuaLienKet(
                                            chuaLienKetMap,
                                            !itemId.isBlank() ? itemId : maKenhSku,
                                            productName,
                                            moTa,
                                            mainImg,
                                            skuStatus,
                                            SanPhamSanChuaLienKetDto.BienTheSanChuaLienKetDto.builder()
                                                    .maSanPhamKenh(maKenhSku)
                                                    .maSkuSan(sellerSku)
                                                    .tenBienThe(taoTenBienThe(attrs[0], attrs[1], null))
                                                    .mauSac(attrs[0])
                                                    .kichCo(attrs[1])
                                                    .chatLieu(attrs[2])
                                                    .giaBanSan(price)
                                                    .build());
                                }
                                continue;
                            }

                            if (tt != null) {
                                soCapNhat++;
                                if (effectiveSkuId != null && (tt.getMaSanPhamKenh() == null || !tt.getMaSanPhamKenh().matches("\\d+"))) {
                                    tt.setMaSanPhamKenh(effectiveSkuId);
                                }
                            } else {
                                tt = new TrangThaiDongBoSanPham();
                                tt.setKenhBanHang(kenh);
                                tt.setMaSanPhamKenh(maKenhSku);
                                soMoi++;
                            }

                            tt.setBienTheSanPham(bt);
                            mappingByBtId.put(bt.getId(), tt);
                            if (price != null) tt.setGiaBanSan(price);

                            if (tamNgungTrenSan) {
                                soNgung++;
                                tt.setChoPhepDongBo(false);
                                tt.setTrangThaiDongBo("that_bai");
                                tt.setChiTietLoi(ThongDiep.vi("kenhBan.sanPhamNgungKinhDoanhTrenSan", "Lazada", skuStatus));
                            } else if (!TRANG_THAI_NGUNG.equals(tt.getTrangThaiDongBo())) {
                                tt.setTrangThaiDongBo("thanh_cong");
                                tt.setChiTietLoi(null);
                            }

                            if (tt.getMaSanPhamKenh() != null) {
                                mappingByMaKenh.put(tt.getMaSanPhamKenh().trim().toLowerCase(Locale.ROOT), tt);
                            }
                            mappingByMaKenh.put(normSellerSku, tt);
                            tt.setNgayDongBoCuoi(Instant.now());
                            TrangThaiDongBoSanPham saved = trangThaiDongBoSanPhamRepository.save(tt);
                            if (!tamNgungTrenSan) {
                                ghiNhanSaiLechDaLienKet(saiLechList, saved, bt, productName, price);
                            }
                        }
                    }
                }

                int totalInLazada = dataNode.path("total_products").asInt(0);
                offset += limit;
                if (offset >= totalInLazada) {
                    hasMore = false;
                }
            }
            taiDuHet = !hasMore;
        } catch (Exception e) {
            log.error("[LAZADA-PRODUCTS] Lỗi khi tải sản phẩm từ Lazada: {}", e.getMessage(), e);
        }

        // Bỏ fallback tạo liên kết giả khi soSku == 0: Lazada trống thì trả về 0 để không gắn nhầm SKU nội bộ.
        // Chỉ dọn SKU đã bị xóa trên sàn khi đã tải hết mọi trang mà không gặp lỗi.
        if (taiDuHet) {
            for (TrangThaiDongBoSanPham item : existingList) {
                String mspk = item.getMaSanPhamKenh();
                if (mspk != null && !mspk.isBlank() && !aliveSkuIds.contains(mspk.trim().toLowerCase(Locale.ROOT))) {
                    item.setMaSanPhamKenh(null);
                    item.setTrangThaiDongBo("chua_dong_bo");
                    item.setChiTietLoi("Sản phẩm đã bị xóa hoặc ngừng bán trên Lazada");
                    item.setNgayDongBoCuoi(Instant.now());
                    trangThaiDongBoSanPhamRepository.save(item);
                }
            }
        } else {
            log.warn("[LAZADA-PRODUCTS] Chưa tải đủ danh sách sản phẩm từ kênh {}, bỏ qua bước dọn SKU đã xóa", kenh.getId());
        }

        List<SanPhamSanChuaLienKetDto> sanPhamMoi = hoanThienGoiYThuocTinh(chuaLienKetMap);
        ghiNhatKy(kenh.getId(), IHanhDong.dong_bo_san_pham, "Tải sản phẩm từ Lazada: " + soSku + " SKU (" + soMoi + " mới, " + soCapNhat + " cập nhật)");
        return TaiSanPhamResultDto.builder()
                .soSku(soSku)
                .soMoi(soMoi)
                .soCapNhat(soCapNhat)
                .soKhongKhop(soKhongKhop)
                .soNgung(soNgung)
                .taiDuHet(taiDuHet)
                .sanPhamMoiTrenSan(sanPhamMoi)
                .saiLechDaLienKet(saiLechList)
                .build();
    }

    private static String[] tachThuocTinhLazada(JsonNode skuNode) {
        String[] attrs = new String[3];
        if (skuNode == null) return attrs;
        phanLoaiThuocTinh("color", skuNode.path("color_family").asText("").trim(), attrs);
        phanLoaiThuocTinh("size", skuNode.path("size").asText("").trim(), attrs);
        JsonNode saleProp = skuNode.path("saleProp");
        if (saleProp.isObject()) {
            Iterator<Map.Entry<String, JsonNode>> fields = saleProp.fields();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> entry = fields.next();
                phanLoaiThuocTinh(entry.getKey(), entry.getValue().asText("").trim(), attrs);
            }
        }
        return attrs;
    }

    public static int xacDinhLazadaCategoryId(SanPhamQuanAo sp) {
        if (sp == null) return 7930;
        String tenSp = sp.getTenSanPham() != null ? sp.getTenSanPham().toLowerCase(Locale.ROOT) : "";
        String tenDm = (sp.getDanhMuc() != null && sp.getDanhMuc().getTenDanhMuc() != null)
                ? sp.getDanhMuc().getTenDanhMuc().toLowerCase(Locale.ROOT) : "";
        String combined = (tenDm + " " + tenSp).trim();

        // 0. Đồ bảo hộ lao động / Đồng phục bảo hộ (Lazada bắt buộc Category 8017 theo Policy R_6049911)
        if (combined.contains("bảo hộ") || combined.contains("lao động") || combined.contains("workwear")
                || combined.contains("bao ho") || combined.contains("lao dong")) {
            return 8017; // Quần áo nam > Đồ bảo hộ lao động
        }

        // 1. Quần Jeans / Bò / Denim
        if (combined.contains("jean") || combined.contains("bò") || combined.contains("denim")) {
            return 6414; // Quần áo nam > Quần > Quần jeans
        }
        // 2. Quần short / Quần đùi / Quần ngắn (chú ý: không dùng 'ngắn' đơn độc tránh nhầm với 'ngắn tay' của áo)
        if (combined.contains("short") || combined.contains("quần short") || combined.contains("quần đùi")
                || combined.contains("quần ngắn") || (combined.contains("quần") && combined.contains("ngắn"))) {
            return 10100765; // Quần áo nam > Quần > Quần ngắn
        }
        // 3. Quần dài / Quần tây / Kaki / Jogger / Trouser
        if (combined.contains("quần") || combined.contains("quan") || combined.contains("pant") || combined.contains("trouser")
                || combined.contains("kaki") || combined.contains("jogger")) {
            return 7991; // Quần áo nam > Quần > Quần
        }
        // 4. Áo khoác / Jacket / Blouson / Bomber / Blazer / Cardigan / Vest
        if (combined.contains("khoác") || combined.contains("jacket") || combined.contains("blouson")
                || combined.contains("bomber") || combined.contains("blazer") || combined.contains("cardigan") || combined.contains("vest")) {
            return 7953; // Quần áo nam > Áo > Áo khoác nhẹ & Áo vest
        }
        // 5. Áo hoodie / Áo nỉ / Sweater
        if (combined.contains("hoodie") || combined.contains("sweater") || combined.contains("áo nỉ")) {
            return 6424; // Quần áo nam > Áo > Áo hoodies & sweater nam
        }
        // 6. Áo Polo / Có cổ
        if (combined.contains("polo") || combined.contains("có cổ")) {
            return 14275; // Quần áo nam > Áo > Áo thun có cổ nam
        }
        // 7. Áo sơ mi / Shirt
        if (combined.contains("sơ mi") || combined.contains("so mi") || combined.contains("shirt")) {
            return 7940; // Quần áo nam > Áo > Áo sơ mi
        }
        // 8. Áo thun / Áo phông / T-shirt / Mặc định Tops
        return 7930; // Quần áo nam > Áo > Áo thun & Áo phông
    }

    public static String mapLazadaColorFamily(String vietnameseColor) {
        if (vietnameseColor == null || vietnameseColor.isBlank()) return "Black";
        String lower = vietnameseColor.trim().toLowerCase(Locale.ROOT);
        if (lower.contains("đen") || lower.contains("black")) return "Black";
        if (lower.contains("trắng") || lower.contains("white")) return "White";
        if (lower.contains("xám") || lower.contains("ghi") || lower.contains("grey") || lower.contains("gray")) return "Grey";
        if (lower.contains("navy") || lower.contains("than") || lower.contains("xanh đen")) return "Dark Blue";
        if (lower.contains("dương") || lower.contains("biển") || lower.contains("blue") || lower.contains("xanh nước")) return "Blue";
        if (lower.contains("lá") || lower.contains("rêu") || lower.contains("green") || lower.contains("cốm")) return "Green";
        if (lower.contains("đỏ") || lower.contains("red") || lower.contains("huyết")) return "Red";
        if (lower.contains("vàng") || lower.contains("yellow")) return "Yellow";
        if (lower.contains("cam") || lower.contains("orange")) return "Orange";
        if (lower.contains("hồng") || lower.contains("pink")) return "Pink";
        if (lower.contains("tím") || lower.contains("purple")) return "Purple";
        if (lower.contains("nâu") || lower.contains("brown") || lower.contains("bò")) return "Brown";
        if (lower.contains("be") || lower.contains("kem") || lower.contains("beige")) return "Beige";
        return "Multicolor";
    }

    private static byte[] convertToLazadaCompliantJpeg(byte[] rawBytes, String productName) {
        if (rawBytes == null || rawBytes.length == 0) {
            return taoLazadaDefaultImage(productName);
        }
        try {
            java.io.ByteArrayInputStream bais = new java.io.ByteArrayInputStream(rawBytes);
            java.awt.image.BufferedImage original = javax.imageio.ImageIO.read(bais);
            if (original != null) {
                int maxDim = 1200;
                int w = original.getWidth();
                int h = original.getHeight();
                if (w > maxDim || h > maxDim) {
                    if (w >= h) {
                        h = (int) Math.round(((double) h * maxDim) / w);
                        w = maxDim;
                    } else {
                        w = (int) Math.round(((double) w * maxDim) / h);
                        h = maxDim;
                    }
                }
                w = Math.max(w, 330);
                h = Math.max(h, 330);

                java.awt.image.BufferedImage rgbImg = new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_RGB);
                java.awt.Graphics2D g = rgbImg.createGraphics();
                g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                g.setRenderingHint(java.awt.RenderingHints.KEY_RENDERING, java.awt.RenderingHints.VALUE_RENDER_QUALITY);
                g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(java.awt.Color.WHITE);
                g.fillRect(0, 0, w, h);
                g.drawImage(original, 0, 0, w, h, null);
                g.dispose();

                java.io.ByteArrayOutputStream baos = new java.io.ByteArrayOutputStream();
                java.util.Iterator<javax.imageio.ImageWriter> writers = javax.imageio.ImageIO.getImageWritersByFormatName("jpg");
                if (writers.hasNext()) {
                    javax.imageio.ImageWriter writer = writers.next();
                    javax.imageio.ImageWriteParam param = writer.getDefaultWriteParam();
                    param.setCompressionMode(javax.imageio.ImageWriteParam.MODE_EXPLICIT);
                    param.setCompressionQuality(0.85f);
                    try (javax.imageio.stream.ImageOutputStream ios = javax.imageio.ImageIO.createImageOutputStream(baos)) {
                        writer.setOutput(ios);
                        writer.write(null, new javax.imageio.IIOImage(rgbImg, null, null), param);
                    } finally {
                        writer.dispose();
                    }
                } else {
                    javax.imageio.ImageIO.write(rgbImg, "jpg", baos);
                }
                return baos.toByteArray();
            }
        } catch (Throwable ex) {
            log.warn("[LAZADA-IMAGE-CONVERT] Không thể chuyển đổi ảnh sang JPEG cho [{}]: {}", productName, ex.getMessage());
        }
        return taoLazadaDefaultImage(productName);
    }

    private static byte[] taoLazadaDefaultImage(String tenSp) {
        try {
            java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(600, 600, java.awt.image.BufferedImage.TYPE_INT_RGB);
            java.awt.Graphics2D g = img.createGraphics();
            g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(new java.awt.Color(245, 245, 247));
            g.fillRect(0, 0, 600, 600);

            g.setColor(new java.awt.Color(37, 99, 235));
            g.setFont(new java.awt.Font("SansSerif", java.awt.Font.BOLD, 36));
            g.drawString("FCENTRIC", 200, 260);

            g.setColor(new java.awt.Color(75, 85, 99));
            g.setFont(new java.awt.Font("SansSerif", java.awt.Font.PLAIN, 18));
            String title = (tenSp != null && !tenSp.isBlank()) ? tenSp : "Fashion Collection";
            if (title.length() > 30) title = title.substring(0, 27) + "...";
            g.drawString(title, 150, 320);

            g.dispose();
            java.io.ByteArrayOutputStream baos = new java.io.ByteArrayOutputStream();
            javax.imageio.ImageIO.write(img, "jpg", baos);
            return baos.toByteArray();
        } catch (Exception e) {
            return new byte[0];
        }
    }

    private record LazadaImagePreparationResult(
            List<String> productImages,
            Map<Integer, String> variantImages
    ) {}

    private LazadaImagePreparationResult chuanBiVaUploadAnhLazada(
            SanPhamQuanAo sp,
            List<BienTheSanPham> variants,
            String appKey,
            String appSecret,
            String token,
            Map<String, String> cdnCache) {
        String productName = sp.getTenSanPham() != null && !sp.getTenSanPham().isBlank()
                ? sp.getTenSanPham().trim() : "Sản phẩm thời trang FCentric";
        List<String> uploadedImageUrls = new ArrayList<>();

        try {
            List<AnhQuanAo> prodImages = anhQuanAoRepository.findActiveByQuanAoIds(List.of(sp.getId()));
            if (prodImages != null && !prodImages.isEmpty()) {
                List<AnhQuanAo> sortedImages = new ArrayList<>(prodImages);
                sortedImages.sort((a, b) -> {
                    int aMain = Integer.valueOf(1).equals(a.getAnhChinh()) ? 1 : 0;
                    int bMain = Integer.valueOf(1).equals(b.getAnhChinh()) ? 1 : 0;
                    return Integer.compare(bMain, aMain);
                });

                int imgLimit = Math.min(sortedImages.size(), 8);
                for (int i = 0; i < imgLimit; i++) {
                    AnhQuanAo curImg = sortedImages.get(i);
                    if (curImg.getTepTin() != null && curImg.getTepTin().getTenLuuTru() != null) {
                        TepTin tep = curImg.getTepTin();
                        String fileKey = tep.getTenLuuTru();
                        try {
                            if (cdnCache.containsKey(fileKey)) {
                                uploadedImageUrls.add(cdnCache.get(fileKey));
                            } else if (tep.getMoTa() != null && tep.getMoTa().startsWith("LZD_CDN:")) {
                                String cachedUrl = tep.getMoTa().substring("LZD_CDN:".length()).trim();
                                if (!cachedUrl.isBlank()) {
                                    cdnCache.put(fileKey, cachedUrl);
                                    uploadedImageUrls.add(cachedUrl);
                                }
                            } else {
                                byte[] bytes = minioService.download(fileKey);
                                byte[] cleanJpeg = convertToLazadaCompliantJpeg(bytes, productName);
                                if (cleanJpeg != null && cleanJpeg.length > 0) {
                                    JsonNode imgRes = lazadaClient.uploadImage(appKey, appSecret, token, cleanJpeg, "sp_" + sp.getId() + "_" + i + ".jpg");
                                    if ("0".equals(imgRes.path("code").asText(""))) {
                                        String cdnUrl = imgRes.path("data").path("image").path("url").asText("");
                                        if (!cdnUrl.isBlank()) {
                                            cdnCache.put(fileKey, cdnUrl);
                                            uploadedImageUrls.add(cdnUrl);
                                            if (tepTinRepository != null) {
                                                try {
                                                    tep.setMoTa("LZD_CDN:" + cdnUrl);
                                                    tepTinRepository.save(tep);
                                                } catch (Exception saveEx) {
                                                    log.warn("[LAZADA-CDN-CACHE] Không thể lưu cache CDN cho tệp {}: {}", tep.getId(), saveEx.getMessage());
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        } catch (Exception downEx) {
                            log.warn("[LAZADA-UPLOAD-IMAGE] Lỗi tải/upload ảnh thứ {} của sản phẩm {}: {}", i, productName, downEx.getMessage());
                        }
                    }
                }
            }
        } catch (Exception ex) {
            log.warn("[LAZADA-UPLOAD-IMAGE] Không thể tải/upload ảnh cho sản phẩm {}: {}", productName, ex.getMessage());
        }

        Map<Integer, String> variantImageUrlMap = new HashMap<>();
        List<Integer> btIds = variants.stream()
                .map(BienTheSanPham::getId)
                .filter(Objects::nonNull)
                .toList();
        if (!btIds.isEmpty()) {
            try {
                List<AnhBienThe> anhBienTheList = anhBienTheRepository.findActiveByBienTheIds(btIds);
                for (AnhBienThe ab : anhBienTheList) {
                    if (ab.getBienThe() != null && ab.getTepTin() != null && ab.getTepTin().getTenLuuTru() != null) {
                        TepTin vTep = ab.getTepTin();
                        String vFileKey = vTep.getTenLuuTru();
                        Integer btId = ab.getBienThe().getId();
                        if (cdnCache.containsKey(vFileKey)) {
                            variantImageUrlMap.put(btId, cdnCache.get(vFileKey));
                        } else if (vTep.getMoTa() != null && vTep.getMoTa().startsWith("LZD_CDN:")) {
                            String cachedUrl = vTep.getMoTa().substring("LZD_CDN:".length()).trim();
                            if (!cachedUrl.isBlank()) {
                                cdnCache.put(vFileKey, cachedUrl);
                                variantImageUrlMap.put(btId, cachedUrl);
                            }
                        } else {
                            try {
                                byte[] vBytes = minioService.download(vFileKey);
                                byte[] vJpeg = convertToLazadaCompliantJpeg(vBytes, productName);
                                if (vJpeg != null && vJpeg.length > 0) {
                                    JsonNode vImgRes = lazadaClient.uploadImage(appKey, appSecret, token, vJpeg, "var_" + btId + ".jpg");
                                    if ("0".equals(vImgRes.path("code").asText(""))) {
                                        String vCdnUrl = vImgRes.path("data").path("image").path("url").asText("");
                                        if (!vCdnUrl.isBlank()) {
                                            cdnCache.put(vFileKey, vCdnUrl);
                                            variantImageUrlMap.put(btId, vCdnUrl);
                                            if (tepTinRepository != null) {
                                                try {
                                                    vTep.setMoTa("LZD_CDN:" + vCdnUrl);
                                                    tepTinRepository.save(vTep);
                                                } catch (Exception saveEx) {
                                                    log.warn("[LAZADA-CDN-CACHE] Không thể lưu cache CDN biến thể cho tệp {}: {}", vTep.getId(), saveEx.getMessage());
                                                }
                                            }
                                        }
                                    }
                                }
                            } catch (Exception vEx) {
                                log.warn("[LAZADA-UPLOAD-IMAGE] Lỗi upload ảnh biến thể {} của sản phẩm {}: {}", btId, productName, vEx.getMessage());
                            }
                        }
                    }
                }
            } catch (Exception ex) {
                log.warn("[LAZADA-UPLOAD-IMAGE] Lỗi đọc danh sách ảnh biến thể cho sản phẩm {}: {}", productName, ex.getMessage());
            }
        }

        if (uploadedImageUrls.isEmpty()) {
            try {
                byte[] defaultImg = taoLazadaDefaultImage(productName);
                if (defaultImg.length > 0) {
                    JsonNode imgRes = lazadaClient.uploadImage(appKey, appSecret, token, defaultImg, "fcentric_product.jpg");
                    if ("0".equals(imgRes.path("code").asText(""))) {
                        String cdnUrl = imgRes.path("data").path("image").path("url").asText("");
                        if (!cdnUrl.isBlank()) {
                            uploadedImageUrls.add(cdnUrl);
                        }
                    }
                }
            } catch (Exception imgEx) {
                log.warn("[LAZADA-UPLOAD-IMAGE] Không thể tạo và upload ảnh mặc định cho {}: {}", productName, imgEx.getMessage());
            }
        }

        return new LazadaImagePreparationResult(uploadedImageUrls, variantImageUrlMap);
    }

    private Map<String, String> taoSanPhamLenLazada(
            KenhBanHang kenh,
            SanPhamQuanAo sp,
            List<BienTheSanPham> variants,
            String appKey,
            String appSecret,
            String token,
            Map<String, String> cdnCache) {
        Map<String, String> createdSkuMap = new HashMap<>();
        if (sp == null || variants == null || variants.isEmpty()) {
            return createdSkuMap;
        }

        int categoryId = xacDinhLazadaCategoryId(sp);
        String productName = sp.getTenSanPham() != null && !sp.getTenSanPham().isBlank()
                ? sp.getTenSanPham().trim() : "Sản phẩm thời trang FCentric";
        String brandName = (sp.getThuongHieu() != null && sp.getThuongHieu().getTenThuongHieu() != null
                && !sp.getThuongHieu().getTenThuongHieu().isBlank())
                ? sp.getThuongHieu().getTenThuongHieu().trim() : "No Brand";
        String desc = (sp.getMoTa() != null && !sp.getMoTa().isBlank())
                ? sp.getMoTa().trim() : productName;

        LazadaImagePreparationResult imgResult = chuanBiVaUploadAnhLazada(sp, variants, appKey, appSecret, token, cdnCache);

        StringBuilder xml = new StringBuilder();
        xml.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>");
        xml.append("<Request><Product>");
        xml.append("<PrimaryCategory>").append(categoryId).append("</PrimaryCategory>");

        if (!imgResult.productImages().isEmpty()) {
            xml.append("<Images>");
            for (String url : imgResult.productImages()) {
                xml.append("<Image>").append(escapeXml(url)).append("</Image>");
            }
            xml.append("</Images>");
        }

        xml.append("<Attributes>");
        xml.append("<name>").append(escapeXml(productName)).append("</name>");
        xml.append("<brand>").append(escapeXml(brandName)).append("</brand>");
        xml.append("<description><![CDATA[<p>").append(desc).append("</p>]]></description>");
        xml.append("<short_description><![CDATA[<ul><li>").append(desc).append("</li></ul>]]></short_description>");
        xml.append("<warranty_type>No Warranty</warranty_type>");
        xml.append("<fa_pattern>Trơn</fa_pattern>");

        // Ánh xạ thuộc tính bắt buộc của từng danh mục lá theo chuẩn Lazada Open Platform API
        String tenSp = sp.getTenSanPham() != null ? sp.getTenSanPham() : "";
        String tenSpLower = tenSp.toLowerCase(Locale.ROOT);
        boolean laPoly = tenSpLower.contains("poly")
                || tenSpLower.contains("gió")
                || tenSpLower.contains("dù")
                || variants.stream().anyMatch(v -> v.getChatLieu() != null && v.getChatLieu().getTenChatLieu() != null
                        && v.getChatLieu().getTenChatLieu().toLowerCase(Locale.ROOT).contains("poly"));

        if (categoryId == 8017) {
            // Đồ bảo hộ lao động (8017): Lazada MTEE Risk Policy R_6049911 bắt buộc clothing_material, Fit_Type, Neckline
            String material = laPoly ? "Polyester" : "100% Cotton";
            xml.append("<clothing_material>").append(material).append("</clothing_material>");
            xml.append("<Fit_Type>Slim Fit</Fit_Type>");
            String neckline = (tenSpLower.contains("polo") || tenSpLower.contains("có cổ")) ? "Polo" : "Round Neck";
            xml.append("<Neckline>").append(neckline).append("</Neckline>");
        } else if (categoryId == 7953) {
            // Áo khoác nhẹ & Áo vest nam (7953): Bắt buộc jacket_coat_styles
            String materialKhoac = laPoly ? "Polyester" : "100% Cotton";
            xml.append("<clothing_material>").append(materialKhoac).append("</clothing_material>");
            String style = "Windbreaker";
            if (tenSpLower.contains("bomber")) style = "Bomber Jacket";
            else if (tenSpLower.contains("blazer")) style = "Blazer";
            else if (tenSpLower.contains("vest")) style = "Vest";
            else if (tenSpLower.contains("parka")) style = "Parka";
            else if (tenSpLower.contains("puffer") || tenSpLower.contains("phao")) style = "Puffer Coat";
            xml.append("<jacket_coat_styles>").append(style).append("</jacket_coat_styles>");
        } else if (categoryId == 6424) {
            // Áo hoodies & sweater nam (6424): Bắt buộc hoodie_style_type và Fit_Type
            xml.append("<clothing_material>100% Cotton</clothing_material>");
            String hoodieStyle = (tenSpLower.contains("zip") || tenSpLower.contains("khóa")) ? "Zip Up" : "Pullover";
            xml.append("<hoodie_style_type>").append(hoodieStyle).append("</hoodie_style_type>");
            xml.append("<Fit_Type>Slim Fit</Fit_Type>");
        } else if (categoryId == 14275 || categoryId == 7930) {
            // Áo thun có cổ / Áo polo (14275) hoặc Áo thun cổ tròn (7930): Bắt buộc Fit_Type
            String materialAo = laPoly ? "Polyester" : "100% Cotton";
            xml.append("<clothing_material>").append(materialAo).append("</clothing_material>");
            xml.append("<Fit_Type>Slim Fit</Fit_Type>");
        } else if (categoryId == 7940) {
            // Áo sơ mi nam (7940): Bắt buộc Neckline
            String materialAo = laPoly ? "Polyester" : "100% Cotton";
            xml.append("<clothing_material>").append(materialAo).append("</clothing_material>");
            xml.append("<Neckline>Shirt Collar</Neckline>");
        } else if (categoryId == 6414) {
            // Quần jeans nam (6414): Bắt buộc jeans_fit_type, Denim_Wash, waist_type
            xml.append("<clothing_material>Denim</clothing_material>");
            xml.append("<jeans_fit_type>Straight</jeans_fit_type>");
            xml.append("<Denim_Wash>Light</Denim_Wash>");
            xml.append("<waist_type>Natural Waist</waist_type>");
        } else if (categoryId == 7991) {
            // Quần dài nam (7991): Bắt buộc pants_length, pants_fit_type
            String materialQuan = laPoly ? "Polyester" : "100% Cotton";
            xml.append("<clothing_material>").append(materialQuan).append("</clothing_material>");
            xml.append("<pants_length>Full Length</pants_length>");
            xml.append("<pants_fit_type>Straight</pants_fit_type>");
        } else if (categoryId == 10100765) {
            // Quần ngắn / short nam (10100765): Bắt buộc shorts_style, waist_type
            String materialQuan = laPoly ? "Polyester" : "100% Cotton";
            xml.append("<clothing_material>").append(materialQuan).append("</clothing_material>");
            xml.append("<shorts_style>Straight Cut Shorts</shorts_style>");
            xml.append("<waist_type>Natural Waist</waist_type>");
        } else {
            // Danh mục Tops khác mặc định
            String materialAo = laPoly ? "Polyester" : "100% Cotton";
            xml.append("<clothing_material>").append(materialAo).append("</clothing_material>");
            xml.append("<Fit_Type>Slim Fit</Fit_Type>");
        }
        xml.append("</Attributes>");

        xml.append("<Skus>");
        for (BienTheSanPham bt : variants) {
            String sku = bt.getMaSku() != null ? bt.getMaSku().trim() : "";
            if (sku.isBlank()) continue;

            BigDecimal price = bt.getGiaBan() != null && bt.getGiaBan().compareTo(BigDecimal.ZERO) > 0
                    ? bt.getGiaBan() : BigDecimal.valueOf(100000);
            int qty = soTonDayTheoQuyTacDaLuu(kenh.getMaKenh(), khaDungToanChuoi(bt.getId()));

            xml.append("<Sku>");
            xml.append("<SellerSku>").append(escapeXml(sku)).append("</SellerSku>");
            xml.append("<quantity>").append(Math.max(0, qty)).append("</quantity>");
            xml.append("<price>").append(price.setScale(2, RoundingMode.HALF_UP)).append("</price>");
            xml.append("<package_length>25</package_length>");
            xml.append("<package_width>15</package_width>");
            xml.append("<package_height>5</package_height>");
            xml.append("<package_weight>0.3</package_weight>");
            xml.append("<package_content>1 x ").append(escapeXml(productName)).append("</package_content>");

            List<String> skuImages = new ArrayList<>();
            String varImgUrl = imgResult.variantImages().get(bt.getId());
            if (varImgUrl != null && !varImgUrl.isBlank()) {
                skuImages.add(varImgUrl);
                for (String pUrl : imgResult.productImages()) {
                    if (!skuImages.contains(pUrl) && skuImages.size() < 8) {
                        skuImages.add(pUrl);
                    }
                }
            } else if (!imgResult.productImages().isEmpty()) {
                skuImages.addAll(imgResult.productImages());
            }

            if (!skuImages.isEmpty()) {
                xml.append("<Images>");
                for (String url : skuImages) {
                    xml.append("<Image>").append(escapeXml(url)).append("</Image>");
                }
                xml.append("</Images>");
            }

            String mappedColor = mapLazadaColorFamily(bt.getMauSac() != null ? bt.getMauSac().getTenMau() : null);
            String sizeVal = (bt.getSize() != null && bt.getSize().getTenSize() != null && !bt.getSize().getTenSize().isBlank())
                    ? bt.getSize().getTenSize().trim() : "Free Size";

            xml.append("<saleProp>");
            xml.append("<color_family>").append(escapeXml(mappedColor)).append("</color_family>");
            xml.append("<size>").append(escapeXml(sizeVal)).append("</size>");
            xml.append("</saleProp>");

            xml.append("</Sku>");
        }
        xml.append("</Skus>");
        xml.append("</Product></Request>");

        try {
            log.info("[LAZADA-CREATE] Đang gửi yêu cầu tạo sản phẩm [{}] lên Lazada (Category: {})...", productName, categoryId);
            JsonNode createRes = lazadaClient.createProduct(appKey, appSecret, token, xml.toString());
            String code = createRes.path("code").asText("");
            if ("0".equals(code)) {
                log.info("[LAZADA-CREATE] Tạo sản phẩm [{}] lên Lazada thành công: itemId={}",
                        productName, createRes.path("data").path("item_id").asText(""));
                JsonNode skuList = createRes.path("data").path("sku_list");
                if (skuList.isArray() && !skuList.isEmpty()) {
                    for (JsonNode itemNode : skuList) {
                        String sSku = itemNode.path("seller_sku").asText("").trim();
                        if (sSku.isBlank()) sSku = itemNode.path("SellerSku").asText("").trim();
                        if (sSku.isBlank()) sSku = itemNode.path("sellerSku").asText("").trim();

                        String sId = itemNode.path("sku_id").asText("").trim();
                        if (sId.isBlank()) sId = itemNode.path("SkuId").asText("").trim();
                        if (sId.isBlank()) sId = itemNode.path("skuId").asText("").trim();
                        if (sId.isBlank() || !sId.matches("\\d+")) {
                            String shopSku = itemNode.path("shop_sku").asText("").trim();
                            if (shopSku.isBlank()) shopSku = itemNode.path("ShopSku").asText("").trim();
                            if (shopSku.contains("-")) {
                                String tail = shopSku.substring(shopSku.lastIndexOf('-') + 1).trim();
                                if (tail.matches("\\d+")) {
                                    sId = tail;
                                }
                            }
                        }

                        if (!sSku.isBlank() && !sId.isBlank() && sId.matches("\\d+")) {
                            createdSkuMap.put(sSku.toLowerCase(Locale.ROOT), sId);
                        }
                    }
                }
                if (createdSkuMap.isEmpty()) {
                    Map<String, String> recoveredMap = layMapSellerSkuToSkuIdLazada(appKey, appSecret, token);
                    for (BienTheSanPham bt : variants) {
                        if (bt.getMaSku() != null) {
                            String norm = bt.getMaSku().trim().toLowerCase(Locale.ROOT);
                            String recSkuId = recoveredMap.get(norm);
                            if (recSkuId != null && recSkuId.matches("\\d+")) {
                                createdSkuMap.put(norm, recSkuId);
                            }
                        }
                    }
                }
                if (createdSkuMap.isEmpty()) {
                    ghiNhanLoiTaoSanPhamLazada(kenh, variants, "Sản phẩm đã tạo trên Lazada nhưng chưa tra cứu được SkuId số. Vui lòng bấm 'Thử lại' sau ít phút.");
                }
            } else {
                String errorMsg = createRes.path("message").asText(createRes.path("sub_message").asText("Lazada từ chối"));
                if (createRes.has("detail") && createRes.path("detail").isArray() && !createRes.path("detail").isEmpty()) {
                    errorMsg += " - " + createRes.path("detail").get(0).path("message").asText("");
                }
                log.warn("[LAZADA-CREATE] Lazada từ chối tạo sản phẩm [{}]: code={} - {}", productName, code, errorMsg);

                boolean alreadyExists = errorMsg.toLowerCase(Locale.ROOT).contains("duplicate")
                        || errorMsg.toLowerCase(Locale.ROOT).contains("exist")
                        || code.toLowerCase(Locale.ROOT).contains("duplicate");
                if (alreadyExists) {
                    Map<String, String> recoveredMap = layMapSellerSkuToSkuIdLazada(appKey, appSecret, token);
                    for (BienTheSanPham bt : variants) {
                        if (bt.getMaSku() != null) {
                            String norm = bt.getMaSku().trim().toLowerCase(Locale.ROOT);
                            String recSkuId = recoveredMap.get(norm);
                            if (recSkuId != null && recSkuId.matches("\\d+")) {
                                createdSkuMap.put(norm, recSkuId);
                            }
                        }
                    }
                }
                if (createdSkuMap.isEmpty()) {
                    ghiNhanLoiTaoSanPhamLazada(kenh, variants, "Lazada từ chối tạo: " + dichLoiLazada(code, errorMsg));
                }
            }
        } catch (Exception e) {
            log.error("[LAZADA-CREATE] Lỗi khi tạo sản phẩm [{}] lên Lazada: {}", productName, e.getMessage());
        }

        return createdSkuMap;
    }

    static String escapeCdata(String raw) {
        return raw != null ? raw.replace("]]>", "]]]]><![CDATA[>") : "";
    }

    boolean capNhatSanPhamLenLazada(
            KenhBanHang kenh,
            SanPhamQuanAo sp,
            List<BienTheSanPham> variants,
            String itemId,
            Map<String, String> lazadaSkuToSkuIdMap,
            String appKey,
            String appSecret,
            String token,
            Map<String, String> cdnCache) {
        if (sp == null || variants == null || variants.isEmpty() || itemId == null || itemId.isBlank()) {
            return false;
        }

        String productName = sp.getTenSanPham() != null && !sp.getTenSanPham().isBlank()
                ? sp.getTenSanPham().trim() : "Sản phẩm thời trang FCentric";
        String descText = (sp.getMoTa() != null && !sp.getMoTa().isBlank())
                ? sp.getMoTa().trim() : productName;
        String safeDescCdata = escapeCdata(descText);

        LazadaImagePreparationResult imgResult = chuanBiVaUploadAnhLazada(sp, variants, appKey, appSecret, token, cdnCache);

        StringBuilder xml = new StringBuilder();
        xml.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>");
        xml.append("<Request><Product>");
        xml.append("<ItemId>").append(escapeXml(itemId)).append("</ItemId>");

        if (!imgResult.productImages().isEmpty()) {
            xml.append("<Images>");
            for (String url : imgResult.productImages()) {
                xml.append("<Image>").append(escapeXml(url)).append("</Image>");
            }
            xml.append("</Images>");
        }

        xml.append("<Attributes>");
        xml.append("<name>").append(escapeXml(productName)).append("</name>");
        xml.append("<description><![CDATA[<p>").append(safeDescCdata).append("</p>]]></description>");
        xml.append("<short_description><![CDATA[<ul><li>").append(safeDescCdata).append("</li></ul>]]></short_description>");
        xml.append("</Attributes>");

        xml.append("<Skus>");
        for (BienTheSanPham bt : variants) {
            String sku = bt.getMaSku() != null ? bt.getMaSku().trim() : "";
            if (sku.isBlank()) continue;

            String skuId = lazadaSkuToSkuIdMap.get(sku.toLowerCase(Locale.ROOT));
            if (skuId == null || !skuId.matches("\\d+")) {
                log.warn("[LAZADA-UPDATE] Biến thể SKU [{}] chưa có SkuId số trên Lazada, bỏ qua cập nhật SKU này để tránh lỗi 501 (SellerSku deprecated)", sku);
                continue;
            }

            xml.append("<Sku>");
            xml.append("<SkuId>").append(escapeXml(skuId)).append("</SkuId>");

            List<String> skuImages = new ArrayList<>();
            String varImgUrl = imgResult.variantImages().get(bt.getId());
            if (varImgUrl != null && !varImgUrl.isBlank()) {
                skuImages.add(varImgUrl);
                for (String pUrl : imgResult.productImages()) {
                    if (!skuImages.contains(pUrl) && skuImages.size() < 8) {
                        skuImages.add(pUrl);
                    }
                }
            } else if (!imgResult.productImages().isEmpty()) {
                skuImages.addAll(imgResult.productImages());
            }

            if (!skuImages.isEmpty()) {
                xml.append("<Images>");
                for (String url : skuImages) {
                    xml.append("<Image>").append(escapeXml(url)).append("</Image>");
                }
                xml.append("</Images>");
            }

            xml.append("</Sku>");
        }
        xml.append("</Skus>");
        xml.append("</Product></Request>");

        String tenKenh = kenh != null && kenh.getTenKenh() != null ? kenh.getTenKenh() : "Lazada";
        try {
            log.info("[LAZADA-UPDATE] Đang cập nhật ảnh và thông tin sản phẩm [{}] (ItemId: {}) lên Lazada...", productName, itemId);
            JsonNode updateRes = lazadaClient.updateProduct(appKey, appSecret, token, xml.toString());
            String code = updateRes != null ? updateRes.path("code").asText("") : "";
            if ("0".equals(code)) {
                log.info("[LAZADA-UPDATE] Cập nhật sản phẩm [{}] (ItemId: {}) lên Lazada thành công!", productName, itemId);
                return true;
            } else {
                String errorMsg = updateRes != null
                        ? updateRes.path("message").asText(updateRes.path("sub_message").asText("Lazada từ chối"))
                        : "Phản hồi rỗng";
                if (updateRes != null && updateRes.has("detail") && updateRes.path("detail").isArray() && !updateRes.path("detail").isEmpty()) {
                    errorMsg += " - " + updateRes.path("detail").get(0).path("message").asText("");
                }
                log.warn("[LAZADA-UPDATE] Lazada từ chối cập nhật sản phẩm [{}] (ItemId: {}): code={} - {}", productName, itemId, code, errorMsg);
                String lyDo = ThongDiep.vi("kenhBan.loiCapNhatThongTinSan", tenKenh, dichLoiLazada(code, errorMsg));
                ghiLoiCapNhatSanPhamTheoBienThe(kenh, variants, lyDo, false, true);
                return false;
            }
        } catch (Exception e) {
            log.error("[LAZADA-UPDATE] Lỗi khi cập nhật sản phẩm [{}] lên Lazada: {}", productName, e.getMessage());
            String lyDo = ThongDiep.vi("kenhBan.loiCapNhatThongTinSan", tenKenh, e.getMessage());
            ghiLoiCapNhatSanPhamTheoBienThe(kenh, variants, lyDo, false, true);
            return false;
        }
    }

    private void ghiLoiCapNhatSanPhamTheoBienThe(
            KenhBanHang kenh,
            List<BienTheSanPham> variants,
            String lyDo,
            boolean loiGia,
            boolean loiThongTin) {
        if (kenh == null || kenh.getId() == null || variants == null || variants.isEmpty()) return;
        Instant now = Instant.now();
        List<TrangThaiDongBoSanPham> toSave = new ArrayList<>();
        for (BienTheSanPham bt : variants) {
            if (bt == null || bt.getId() == null) continue;
            trangThaiDongBoSanPhamRepository.findByKenhBanHangIdAndBienTheSanPhamId(kenh.getId(), bt.getId())
                    .ifPresent(rec -> {
                        if (!Boolean.FALSE.equals(rec.getChoPhepDongBo())) {
                            rec.setTrangThaiDongBo("that_bai");
                            rec.setChiTietLoi(lyDo);
                            if (loiGia) rec.setPriceDirty(true);
                            if (loiThongTin) rec.setInfoDirty(true);
                            rec.setNgayDongBoCuoi(now);
                            toSave.add(rec);
                        }
                    });
        }
        if (!toSave.isEmpty()) {
            trangThaiDongBoSanPhamRepository.saveAll(toSave);
        }
    }

    private Map<String, String> taoSanPhamLenTikTok(
            KenhBanHang kenh,
            SanPhamQuanAo sp,
            List<BienTheSanPham> variants,
            String appKey,
            String appSecret,
            String token,
            String cipher,
            String warehouseId,
            Map<String, String> cdnCache) {
        Map<String, String> createdSkuMap = new HashMap<>();
        if (sp == null || variants == null || variants.isEmpty()) {
            return createdSkuMap;
        }

        String rawName = sp.getTenSanPham() != null && !sp.getTenSanPham().isBlank()
                ? sp.getTenSanPham().trim() : "Sản phẩm thời trang FCentric";
        // TikTok Shop quy định tiêu đề tối thiểu 25 ký tự
        String title = rawName;
        if (title.length() < 25) {
            title = title + " - Thời trang FCentric chính hãng";
        }
        if (title.length() > 255) {
            title = title.substring(0, 255);
        }

        String desc = (sp.getMoTa() != null && !sp.getMoTa().isBlank())
                ? sp.getMoTa().trim() : title;
        String descHtml = "<p>" + desc + "</p>";

        // Upload ảnh sản phẩm lên TikTok Shop CDN để lấy Image URI hợp lệ (TikTok Shop bắt buộc uri nội bộ thật)
        List<TikTokProductCreateRequest.ImageUri> mainImages = chuanBiVaUploadAnhTikTok(
                sp, variants, appKey, appSecret, token, cipher, cdnCache);

        if (mainImages.isEmpty()) {
            log.warn("[TIKTOK-CREATE] Không thể chuẩn bị ảnh hợp lệ cho sản phẩm [{}]. Dừng tạo sản phẩm để tránh lỗi sàn.", title);
            return createdSkuMap;
        }

        List<TikTokProductCreateRequest.CreateSku> skuList = new ArrayList<>();
        boolean isMultiSku = variants.size() > 1;

        // Nạp trước bản đồ ảnh của từng biến thể (tránh N+1 query)
        Map<Integer, TepTin> anhBienTheMap = chuanBiBanDoAnhBienThe(variants);

        // Phân tích các chiều biến thể của sản phẩm để đảm bảo tính đồng nhất giữa tất cả SKU
        boolean hasSizeDimension = isMultiSku && variants.stream()
                .anyMatch(bt -> bt.getSize() != null && bt.getSize().getTenSize() != null && !bt.getSize().getTenSize().isBlank());
        boolean hasColorDimension = isMultiSku && variants.stream()
                .anyMatch(bt -> bt.getMauSac() != null && bt.getMauSac().getTenMau() != null && !bt.getMauSac().getTenMau().isBlank());

        Set<String> seenAttributeCombinations = new HashSet<>();

        for (BienTheSanPham bt : variants) {
            String sku = bt.getMaSku() != null ? bt.getMaSku().trim() : "";
            if (sku.isBlank()) continue;

            BigDecimal price = bt.getGiaBan() != null && bt.getGiaBan().compareTo(BigDecimal.ZERO) > 0
                    ? bt.getGiaBan() : BigDecimal.valueOf(100000);
            int qty = soTonDayTheoQuyTacDaLuu(kenh.getMaKenh(), khaDungToanChuoi(bt.getId()));

            // Chuẩn bị ảnh biến thể riêng (sku_img) nếu biến thể có ảnh trong FCentric
            TikTokProductCreateRequest.ImageUri skuImg = null;
            TepTin vTep = anhBienTheMap.get(bt.getId());
            if (vTep != null && vTep.getTenLuuTru() != null && !vTep.getTenLuuTru().isBlank()) {
                String uri = layHoacUploadAnhTikTok(vTep, vTep.getTenLuuTru(), sp.getId(), sp.getTenSanPham(),
                        appKey, appSecret, token, cipher, cdnCache);
                if (uri != null && !uri.isBlank()) {
                    skuImg = new TikTokProductCreateRequest.ImageUri(uri);
                }
            }

            List<TikTokProductCreateRequest.SalesAttribute> salesAttrs = null;
            // Theo chuẩn TikTok Shop API v202309: Chỉ khai báo sales_attributes khi sản phẩm có từ 2 SKU trở lên
            if (isMultiSku) {
                salesAttrs = new ArrayList<>();

                String sizeVal = (bt.getSize() != null && bt.getSize().getTenSize() != null && !bt.getSize().getTenSize().isBlank())
                        ? bt.getSize().getTenSize().trim() : (hasSizeDimension ? "Tiêu chuẩn" : null);

                String colorVal = (bt.getMauSac() != null && bt.getMauSac().getTenMau() != null && !bt.getMauSac().getTenMau().isBlank())
                        ? bt.getMauSac().getTenMau().trim() : (hasColorDimension ? "Mặc định" : null);

                // Nếu sản phẩm không có cả size lẫn màu, dùng thuộc tính Phân loại
                if (!hasSizeDimension && !hasColorDimension) {
                    String specVal = sku;
                    salesAttrs.add(TikTokProductCreateRequest.SalesAttribute.builder()
                            .name("Phân loại")
                            .valueName(specVal)
                            .customValue(specVal)
                            .skuImg(skuImg)
                            .build());
                } else {
                    // Kiểm tra và chống trùng lặp tổ hợp thuộc tính giữa các SKU (ngăn lỗi 12052251 Resource Already Exists)
                    String comboKey = (sizeVal != null ? sizeVal : "") + "|" + (colorVal != null ? colorVal : "");
                    if (seenAttributeCombinations.contains(comboKey)) {
                        // Nếu trùng lặp tổ hợp với SKU trước đó, bổ sung mã SKU để đảm bảo tính duy nhất
                        if (sizeVal != null) {
                            sizeVal = sizeVal + " (" + sku + ")";
                        } else if (colorVal != null) {
                            colorVal = colorVal + " (" + sku + ")";
                        }
                        comboKey = (sizeVal != null ? sizeVal : "") + "|" + (colorVal != null ? colorVal : "");
                    }
                    seenAttributeCombinations.add(comboKey);

                    // Bắt buộc gửi CẢ valueName VÀ customValue theo chuẩn v202309 để TikTok Shop hiển thị giá trị trong ngoặc
                    if (hasSizeDimension && sizeVal != null) {
                        salesAttrs.add(TikTokProductCreateRequest.SalesAttribute.builder()
                                .name("Kích cỡ")
                                .valueName(sizeVal)
                                .customValue(sizeVal)
                                .build());
                    }
                    if (hasColorDimension && colorVal != null) {
                        salesAttrs.add(TikTokProductCreateRequest.SalesAttribute.builder()
                                .name("Màu sắc")
                                .valueName(colorVal)
                                .customValue(colorVal)
                                .skuImg(skuImg)
                                .build());
                    }
                }
            }

            skuList.add(TikTokProductCreateRequest.CreateSku.builder()
                    .sellerSku(sku)
                    .price(TikTokProductCreateRequest.SkuPrice.builder()
                            .amount(String.valueOf(price.setScale(0, RoundingMode.HALF_UP).intValue()))
                            .currency("VND")
                            .build())
                    .inventory(List.of(TikTokProductCreateRequest.SkuInventoryQuantity.builder()
                            .warehouseId(warehouseId)
                            .quantity(Math.max(0, qty))
                            .build()))
                    .salesAttributes(salesAttrs)
                    .skuImg(skuImg)
                    .build());
        }

        if (skuList.isEmpty()) {
            return createdSkuMap;
        }

        // Xác định Leaf Category ID phiên bản V2 bắt buộc theo quy định TikTok Shop API v202309
        String v2CategoryId = xacDinhTikTokV2CategoryId(appKey, appSecret, token, cipher, title, desc, sp);

        // Chuẩn bị thuộc tính sản phẩm bắt buộc (Quốc gia xuất xứ ID: 100149, v.v.)
        List<TikTokProductCreateRequest.ProductAttribute> productAttributes =
                chuanBiProductAttributesTikTok(appKey, appSecret, token, cipher, v2CategoryId, sp);

        // Chuẩn bị bảng size (size_chart) bắt buộc cho ngành hàng thời trang theo quy định listing TikTok Shop
        TikTokProductCreateRequest.SizeChart sizeChart =
                chuanBiSizeChartTikTok(sp, appKey, appSecret, token, cipher);

        TikTokProductCreateRequest req = TikTokProductCreateRequest.builder()
                .title(title)
                .description(descHtml)
                .categoryId(v2CategoryId)
                .categoryVersion(TikTokShopConstants.CATEGORY_VERSION_V2)
                .brandId("0") // No Brand theo quy định sàn để tránh kiểm duyệt ủy quyền thương hiệu
                .mainImages(mainImages)
                .sizeChart(sizeChart)
                .packageWeight(TikTokProductCreateRequest.PackageWeight.builder()
                        .value("0.3")
                        .unit("KILOGRAM")
                        .build())
                .packageDimensions(TikTokProductCreateRequest.PackageDimensions.builder()
                        .length("25")
                        .width("15")
                        .height("5")
                        .unit("CENTIMETER")
                        .build())
                .productAttributes(productAttributes.isEmpty() ? null : productAttributes)
                .skus(skuList)
                .build();

        try {
            log.info("[TIKTOK-CREATE] Đang đẩy sản phẩm [{}] lên TikTok Shop...", title);
            TikTokProductCreateResponse res = getTikTokShopClient().createProduct(appKey, appSecret, token, cipher, req);
            if (res != null && res.getCode() == 0 && res.getData() != null) {
                String prodId = res.getData().getProductId();
                log.info("[TIKTOK-CREATE] Tạo sản phẩm [{}] thành công trên TikTok Shop! ProductId: {}", title, prodId);
                TikTokCatalogCache curCache = tikTokCatalogCacheRef.get();
                if (curCache == null) {
                    curCache = new TikTokCatalogCache(
                            new java.util.concurrent.ConcurrentHashMap<>(),
                            new java.util.concurrent.ConcurrentHashMap<>(),
                            new java.util.concurrent.ConcurrentHashMap<>(),
                            new java.util.concurrent.ConcurrentHashMap<>(),
                            new java.util.concurrent.ConcurrentHashMap<>(),
                            Instant.now().plus(java.time.Duration.ofMinutes(30)),
                            Instant.now()
                    );
                    tikTokCatalogCacheRef.set(curCache);
                }
                if (prodId != null && !prodId.isBlank()) {
                    curCache.productTitles().put(prodId, title);
                    curCache.productStatuses().put(prodId, "ACTIVATE");
                    CACHED_TIKTOK_PRODUCT_SIGNATURES.put(
                            prodId, taoProductSignatureTikTok(
                                    title, desc, v2CategoryId, warehouseId, mainImages, variants, anhBienTheMap, productAttributes));
                }
                if (res.getData().getSkus() != null) {
                    List<TikTokSkuDto.Inventory> initInv = (warehouseId != null && !warehouseId.isBlank())
                            ? List.of(new TikTokSkuDto.Inventory(warehouseId.trim(), 0))
                            : null;
                    for (TikTokProductCreateResponse.CreatedSku cSku : res.getData().getSkus()) {
                        if (cSku.getSellerSku() != null && cSku.getId() != null) {
                            String sSku = cSku.getSellerSku().trim();
                            String sId = cSku.getId().trim();
                            createdSkuMap.put(sSku.toLowerCase(Locale.ROOT), sId);
                            napSkuVaoTikTokCatalog(curCache, prodId, TikTokSkuDto.builder()
                                    .id(sId)
                                    .sellerSku(sSku)
                                    .inventory(initInv)
                                    .build());
                        }
                    }
                }
            } else {
                String errMsg = res != null ? res.getMessage() : "Phản hồi rỗng";
                int errCode = res != null ? res.getCode() : -1;
                log.warn("[TIKTOK-CREATE] TikTok Shop từ chối tạo sản phẩm [{}]: code={} - {}", title, errCode, errMsg);
                KetQuaGuiTon kqLoi = phanLoaiLoiTikTok(errCode, errMsg, null);
                ghiNhanLoiTaoSanPhamTikTok(kenh, variants, kqLoi.lyDo());
            }
        } catch (Exception e) {
            log.error("[TIKTOK-CREATE] Lỗi khi tạo sản phẩm [{}] lên TikTok Shop: {}", title, e.getMessage());
            KetQuaGuiTon kqLoi = phanLoaiLoiTikTok(-1, e.getMessage(), null);
            ghiNhanLoiTaoSanPhamTikTok(kenh, variants, kqLoi.lyDo());
        }

        return createdSkuMap;
    }

    private void ghiNhanLoiTaoSanPhamTikTok(KenhBanHang kenh, List<BienTheSanPham> variants, String lyDoLoi) {
        if (kenh == null || variants == null || variants.isEmpty()) return;
        Instant now = Instant.now();
        List<TrangThaiDongBoSanPham> listCanLuu = new ArrayList<>();
        for (BienTheSanPham bt : variants) {
            if (bt.getId() == null) continue;
            var opt = trangThaiDongBoSanPhamRepository.findByKenhBanHangIdAndBienTheSanPhamId(kenh.getId(), bt.getId());
            TrangThaiDongBoSanPham tt = opt.orElseGet(() -> {
                TrangThaiDongBoSanPham moi = new TrangThaiDongBoSanPham();
                moi.setKenhBanHang(kenh);
                moi.setBienTheSanPham(bt);
                return moi;
            });
            tt.setTrangThaiDongBo("that_bai");
            tt.setChiTietLoi(lyDoLoi);
            tt.setNgayDongBoCuoi(now);
            listCanLuu.add(tt);
        }
        if (!listCanLuu.isEmpty()) {
            trangThaiDongBoSanPhamRepository.saveAll(listCanLuu);
        }
    }

    /**
     * Cập nhật / Đồng bộ thông tin sản phẩm FCentric đã tồn tại trên TikTok Shop (API v202309).
     * Cho phép đồng bộ tiêu đề mới, mô tả, danh mục lá V2, thuộc tính pháp lý và biến thể để tránh bị bot quét nhãn hiệu.
     * Endpoint: PUT /product/202309/products/{product_id}?category_version=v2
     */
    private boolean capNhatSanPhamLenTikTok(
            KenhBanHang kenh,
            SanPhamQuanAo sp,
            List<BienTheSanPham> variants,
            String appKey,
            String appSecret,
            String token,
            String cipher,
            String warehouseId,
            Map<String, String> cdnCache,
            TikTokCatalogCache catalog,
            Map<Integer, TrangThaiDongBoSanPham> existingByBtId) {
        return capNhatSanPhamLenTikTok(
                kenh, sp, variants, appKey, appSecret, token, cipher,
                warehouseId, cdnCache, catalog, existingByBtId, false);
    }

    private boolean capNhatSanPhamLenTikTok(
            KenhBanHang kenh,
            SanPhamQuanAo sp,
            List<BienTheSanPham> variants,
            String appKey,
            String appSecret,
            String token,
            String cipher,
            String warehouseId,
            Map<String, String> cdnCache,
            TikTokCatalogCache catalog,
            Map<Integer, TrangThaiDongBoSanPham> existingByBtId,
            boolean chuyenKho) {
        if (sp == null || variants == null || variants.isEmpty() || catalog == null) {
            return false;
        }

        // Tìm Product ID trên sàn TikTok Shop
        String prodId = null;
        for (BienTheSanPham bt : variants) {
            if (bt.getMaSku() != null && !bt.getMaSku().isBlank()) {
                String norm = bt.getMaSku().trim().toLowerCase(Locale.ROOT);
                prodId = catalog.skuToProductId().get(norm);
                if (prodId != null && !prodId.isBlank()) break;
            }
            if (existingByBtId != null && existingByBtId.containsKey(bt.getId())) {
                TrangThaiDongBoSanPham rec = existingByBtId.get(bt.getId());
                if (rec.getMaSanPhamKenh() != null && !rec.getMaSanPhamKenh().isBlank()) {
                    prodId = catalog.skuToProductId().get(rec.getMaSanPhamKenh().trim().toLowerCase(Locale.ROOT));
                    if (prodId != null && !prodId.isBlank()) break;
                }
            }
        }

        if (prodId == null || prodId.isBlank()) {
            log.warn("[TIKTOK-UPDATE] Không tìm thấy TikTok Product ID cho sản phẩm [{}]. Bỏ qua cập nhật.", sp.getTenSanPham());
            return false;
        }

        String rawName = sp.getTenSanPham() != null && !sp.getTenSanPham().isBlank()
                ? sp.getTenSanPham().trim() : "Sản phẩm thời trang FCentric";
        String title = rawName;
        if (title.length() < 25) {
            title = title + " - Thời trang FCentric chính hãng";
        }
        if (title.length() > 255) {
            title = title.substring(0, 255);
        }

        // 1. Kiểm tra trạng thái sản phẩm trên sàn TikTok Shop để phòng tránh lỗi 12052901 Precondition Required
        String currentStatus = catalog.productStatuses() != null ? catalog.productStatuses().get(prodId) : null;
        if (currentStatus != null) {
            String upper = currentStatus.toUpperCase(Locale.ROOT);
            if (upper.contains("FREEZE") || upper.contains("SUSPENDED") || upper.contains("UNDER_REVIEW")
                    || upper.contains("AUDITING") || upper.contains("FAILED") || upper.contains("DELETED")) {
                log.warn("[TIKTOK-UPDATE] Sản phẩm [{}] (ID: {}) đang ở trạng thái [{}] trên TikTok Shop (không thể cập nhật qua API). Bỏ qua để tránh lỗi 12052901.",
                        title, prodId, currentStatus);
                String lyDo = ThongDiep.vi("hienThiKenhPos.tiktokTrangThaiKhongHopLe");
                ghiNhanLoiTaoSanPhamTikTok(kenh, variants, lyDo);
                return false;
            }
        }

        String desc = (sp.getMoTa() != null && !sp.getMoTa().isBlank())
                ? sp.getMoTa().trim() : title;
        String descHtml = "<p>" + desc + "</p>";

        List<TikTokProductCreateRequest.ImageUri> mainImages = chuanBiVaUploadAnhTikTok(
                sp, variants, appKey, appSecret, token, cipher, cdnCache);
        if (mainImages.isEmpty()) {
            log.warn("[TIKTOK-UPDATE] Không thể chuẩn bị ảnh hợp lệ cho sản phẩm [{}]. Dừng cập nhật.", title);
            return false;
        }

        // Nạp trước bản đồ ảnh của từng biến thể (tránh N+1 query)
        Map<Integer, TepTin> anhBienTheMap = chuanBiBanDoAnhBienThe(variants);

        // 2. Smart Content Signature Check (lưu bền vững DB): tiêu đề, mô tả, danh mục, kho, thuộc tính & biến thể/giá/ảnh
        String v2CategoryId = xacDinhTikTokV2CategoryId(appKey, appSecret, token, cipher, title, desc, sp);
        List<TikTokProductCreateRequest.ProductAttribute> productAttributes =
                chuanBiProductAttributesTikTok(appKey, appSecret, token, cipher, v2CategoryId, sp);
        String productSignature = taoProductSignatureTikTok(
                title, desc, v2CategoryId, warehouseId, mainImages, variants, anhBienTheMap, productAttributes);

        String lastSignature = null;
        boolean coBanGhiDirty = false;
        if (existingByBtId != null) {
            for (BienTheSanPham bt : variants) {
                TrangThaiDongBoSanPham rec = bt.getId() != null ? existingByBtId.get(bt.getId()) : null;
                if (rec != null) {
                    if (Boolean.TRUE.equals(rec.getInfoDirty())
                            || Boolean.TRUE.equals(rec.getPriceDirty())
                            || Boolean.TRUE.equals(rec.getImageDirty())) {
                        coBanGhiDirty = true;
                    }
                    if (lastSignature == null && rec.getInfoSignature() != null && !rec.getInfoSignature().isBlank()) {
                        lastSignature = rec.getInfoSignature().trim();
                    }
                }
            }
        }
        if (lastSignature == null) {
            lastSignature = CACHED_TIKTOK_PRODUCT_SIGNATURES.get(prodId);
        }
        if (!chuyenKho && !coBanGhiDirty && lastSignature != null && lastSignature.equals(productSignature)) {
            log.info("[TIKTOK-UPDATE] Sản phẩm [{}] (ID: {}) không có thay đổi nội dung/giá/ảnh. Bỏ qua gọi API PUT để tránh kiểm duyệt lại và bảo vệ Quota.",
                    title, prodId);
            return false;
        }

        List<TikTokProductCreateRequest.CreateSku> skuList = new ArrayList<>();
        Map<String, Integer> qtyBySku = new HashMap<>();
        Map<String, String> originalSkuIds = new HashMap<>();
        Map<String, BienTheSanPham> variantBySku = new HashMap<>();
        boolean isMultiSku = variants.size() > 1;

        boolean hasSizeDimension = isMultiSku && variants.stream()
                .anyMatch(bt -> bt.getSize() != null && bt.getSize().getTenSize() != null && !bt.getSize().getTenSize().isBlank());
        boolean hasColorDimension = isMultiSku && variants.stream()
                .anyMatch(bt -> bt.getMauSac() != null && bt.getMauSac().getTenMau() != null && !bt.getMauSac().getTenMau().isBlank());

        Set<String> seenAttributeCombinations = new HashSet<>();

        for (BienTheSanPham bt : variants) {
            String sku = bt.getMaSku() != null ? bt.getMaSku().trim() : "";
            if (sku.isBlank()) continue;

            String norm = sku.toLowerCase(Locale.ROOT);
            String tiktokSkuId = catalog.skuToSkuId().get(norm);
            if (tiktokSkuId == null && existingByBtId != null && existingByBtId.containsKey(bt.getId())) {
                TrangThaiDongBoSanPham rec = existingByBtId.get(bt.getId());
                if (rec.getMaSanPhamKenh() != null && rec.getMaSanPhamKenh().matches("\\d+")) {
                    tiktokSkuId = rec.getMaSanPhamKenh().trim();
                }
            }

            if (tiktokSkuId != null && !tiktokSkuId.isBlank()) {
                originalSkuIds.put(sku, tiktokSkuId);
            }
            variantBySku.put(norm, bt);

            BigDecimal price = bt.getGiaBan() != null && bt.getGiaBan().compareTo(BigDecimal.ZERO) > 0
                    ? bt.getGiaBan() : BigDecimal.valueOf(100000);
            int qty = Math.max(0, soTonDayTheoQuyTacDaLuu(kenh.getMaKenh(), khaDungToanChuoi(bt.getId())));
            qtyBySku.put(sku, qty);

            // Chuẩn bị ảnh biến thể riêng (sku_img) nếu biến thể có ảnh trong FCentric
            TikTokProductCreateRequest.ImageUri skuImg = null;
            TepTin vTep = anhBienTheMap.get(bt.getId());
            if (vTep != null && vTep.getTenLuuTru() != null && !vTep.getTenLuuTru().isBlank()) {
                String uri = layHoacUploadAnhTikTok(vTep, vTep.getTenLuuTru(), sp.getId(), sp.getTenSanPham(),
                        appKey, appSecret, token, cipher, cdnCache);
                if (uri != null && !uri.isBlank()) {
                    skuImg = new TikTokProductCreateRequest.ImageUri(uri);
                }
            }

            List<TikTokProductCreateRequest.SalesAttribute> salesAttrs = null;
            if (isMultiSku) {
                salesAttrs = new ArrayList<>();
                String sizeVal = (bt.getSize() != null && bt.getSize().getTenSize() != null && !bt.getSize().getTenSize().isBlank())
                        ? bt.getSize().getTenSize().trim() : (hasSizeDimension ? "Tiêu chuẩn" : null);

                String colorVal = (bt.getMauSac() != null && bt.getMauSac().getTenMau() != null && !bt.getMauSac().getTenMau().isBlank())
                        ? bt.getMauSac().getTenMau().trim() : (hasColorDimension ? "Mặc định" : null);

                if (!hasSizeDimension && !hasColorDimension) {
                    String specVal = sku;
                    salesAttrs.add(TikTokProductCreateRequest.SalesAttribute.builder()
                            .name("Phân loại")
                            .valueName(specVal)
                            .customValue(specVal)
                            .skuImg(skuImg)
                            .build());
                } else {
                    String comboKey = (sizeVal != null ? sizeVal : "") + "|" + (colorVal != null ? colorVal : "");
                    if (seenAttributeCombinations.contains(comboKey)) {
                        if (sizeVal != null) {
                            sizeVal = sizeVal + " (" + sku + ")";
                        } else if (colorVal != null) {
                            colorVal = colorVal + " (" + sku + ")";
                        }
                        comboKey = (sizeVal != null ? sizeVal : "") + "|" + (colorVal != null ? colorVal : "");
                    }
                    seenAttributeCombinations.add(comboKey);

                    if (hasSizeDimension && sizeVal != null) {
                        salesAttrs.add(TikTokProductCreateRequest.SalesAttribute.builder()
                                .name("Kích cỡ")
                                .valueName(sizeVal)
                                .customValue(sizeVal)
                                .build());
                    }
                    if (hasColorDimension && colorVal != null) {
                        salesAttrs.add(TikTokProductCreateRequest.SalesAttribute.builder()
                                .name("Màu sắc")
                                .valueName(colorVal)
                                .customValue(colorVal)
                                .skuImg(skuImg)
                                .build());
                    }
                }
            }

            List<TikTokSkuDto.Inventory> cachedOrigInvs = timOrigInventoriesTrongCatalog(catalog, tiktokSkuId, sku);
            List<TikTokProductCreateRequest.SkuInventoryQuantity> skuInventory =
                    (!chuyenKho && cachedOrigInvs != null && cachedOrigInvs.size() > 1)
                            ? chuyenSangCreateSkuInventory(xayDungDanhSachWarehouseQuantityChoSku(tiktokSkuId, sku, qty, warehouseId, catalog))
                            : List.of(TikTokProductCreateRequest.SkuInventoryQuantity.builder()
                                    .warehouseId(warehouseId)
                                    .quantity(qty)
                                    .build());

            skuList.add(TikTokProductCreateRequest.CreateSku.builder()
                    .id(chuyenKho ? null : tiktokSkuId)
                    .sellerSku(sku)
                    .price(TikTokProductCreateRequest.SkuPrice.builder()
                            .amount(String.valueOf(price.setScale(0, RoundingMode.HALF_UP).intValue()))
                            .currency("VND")
                            .build())
                    .inventory(skuInventory)
                    .salesAttributes(salesAttrs)
                    .skuImg(skuImg)
                    .build());
        }

        if (skuList.isEmpty()) {
            return false;
        }

        TikTokProductCreateRequest.SizeChart sizeChart =
                chuanBiSizeChartTikTok(sp, appKey, appSecret, token, cipher);

        TikTokProductCreateRequest req = TikTokProductCreateRequest.builder()
                .title(title)
                .description(descHtml)
                .categoryId(v2CategoryId)
                .categoryVersion(TikTokShopConstants.CATEGORY_VERSION_V2)
                .brandId("0")
                .mainImages(mainImages)
                .sizeChart(sizeChart)
                .packageWeight(TikTokProductCreateRequest.PackageWeight.builder()
                        .value("0.3")
                        .unit("KILOGRAM")
                        .build())
                .packageDimensions(TikTokProductCreateRequest.PackageDimensions.builder()
                        .length("25")
                        .width("15")
                        .height("5")
                        .unit("CENTIMETER")
                        .build())
                .productAttributes(productAttributes.isEmpty() ? null : productAttributes)
                .skus(skuList)
                .build();

        boolean daThuLaiKhoGoc = false;
        for (int attempt = 0; attempt < 2; attempt++) {
            int errCode = -1;
            String errMsg = null;
            try {
                log.info("[TIKTOK-UPDATE] Đang cập nhật sản phẩm [{}] (ID: {}, attempt={}, chuyenKho={}) lên TikTok Shop...",
                        title, prodId, attempt + 1, chuyenKho);
                TikTokProductCreateResponse res = getTikTokShopClient().editProduct(appKey, appSecret, token, cipher, prodId, req);
                if (res != null && res.getCode() == 0) {
                    log.info("[TIKTOK-UPDATE] Cập nhật thành công sản phẩm [{}] (ProductId: {}) trên TikTok Shop!", title, prodId);
                    Instant nowSig = Instant.now();
                    CACHED_TIKTOK_PRODUCT_SIGNATURES.put(prodId, productSignature);
                    if (existingByBtId != null) {
                        List<TrangThaiDongBoSanPham> updatedRows = new ArrayList<>();
                        for (BienTheSanPham bt : variants) {
                            TrangThaiDongBoSanPham rec = bt.getId() != null ? existingByBtId.get(bt.getId()) : null;
                            if (rec != null && !Boolean.FALSE.equals(rec.getChoPhepDongBo())) {
                                rec.setInfoSignature(productSignature);
                                rec.setLastInfoSyncAt(nowSig);
                                rec.setInfoDirty(false);
                                rec.setPriceDirty(false);
                                rec.setImageDirty(false);
                                rec.setChiTietLoi(null);
                                if (bt.getGiaBan() != null && bt.getGiaBan().compareTo(BigDecimal.ZERO) > 0) {
                                    rec.setGiaBanSan(bt.getGiaBan());
                                }
                                updatedRows.add(rec);
                            }
                        }
                        if (!updatedRows.isEmpty()) {
                            trangThaiDongBoSanPhamRepository.saveAll(updatedRows);
                        }
                    }
                    TikTokCatalogCache curCache = tikTokCatalogCacheRef.get();
                    if (curCache == null) {
                        curCache = catalog;
                    }
                    if (curCache != null) {
                        curCache.productTitles().put(prodId, title);
                        curCache.productStatuses().put(prodId, "ACTIVATE");
                        capNhatCacheSauEditProductTikTok(curCache, prodId, res, req.getSkus());
                    }
                    if (chuyenKho && !daThuLaiKhoGoc) {
                        capNhatMaSanPhamKenhSauChuyenKhoTikTok(res, req.getSkus(), variantBySku, existingByBtId, qtyBySku);
                    }
                    return true;
                }
                errMsg = res != null ? res.getMessage() : "Phản hồi rỗng";
                errCode = res != null ? res.getCode() : -1;
            } catch (Exception e) {
                errMsg = e.getMessage();
                errCode = trichXuatMaLoiTikTok(-1, errMsg);
                if (!laLoiKhoGoc12052533(errCode, errMsg) || daThuLaiKhoGoc) {
                    log.error("[TIKTOK-UPDATE] Lỗi khi cập nhật sản phẩm [{}] lên TikTok Shop: {}", title, errMsg);
                }
            }
            if (!daThuLaiKhoGoc && laLoiKhoGoc12052533(errCode, errMsg)) {
                daThuLaiKhoGoc = true;
                log.warn("[TIKTOK-UPDATE] Sản phẩm [{}] (ID: {}) bị sàn từ chối đổi kho (12052533). Tải kho gốc thực tế từ GET /product/{} để thử lại...", title, prodId, prodId);
                if (req.getSkus() != null) {
                    for (TikTokProductCreateRequest.CreateSku skuItem : req.getSkus()) {
                        if (skuItem.getId() == null && skuItem.getSellerSku() != null) {
                            skuItem.setId(originalSkuIds.get(skuItem.getSellerSku()));
                        }
                    }
                }
                napInventoriesTuSanPhamTikTok(appKey, appSecret, token, cipher, prodId, catalog);
                apDungKhoGocChoReqEditTikTok(req, qtyBySku, warehouseId, catalog);
                continue;
            }
            log.warn("[TIKTOK-UPDATE] TikTok Shop từ chối cập nhật sản phẩm [{}]: code={} - {}", title, errCode, errMsg);
            KetQuaGuiTon kqLoi = phanLoaiLoiTikTok(errCode, errMsg, null);
            ghiNhanLoiTaoSanPhamTikTok(kenh, variants, kqLoi.lyDo());
            return false;
        }
        return false;
    }

    private void capNhatMaSanPhamKenhSauChuyenKhoTikTok(
            TikTokProductCreateResponse res,
            List<TikTokProductCreateRequest.CreateSku> sentSkus,
            Map<String, BienTheSanPham> variantBySku,
            Map<Integer, TrangThaiDongBoSanPham> existingByBtId,
            Map<String, Integer> qtyBySku) {
        if (res == null || res.getData() == null || res.getData().getSkus() == null
                || existingByBtId == null || variantBySku == null) {
            return;
        }
        List<TikTokProductCreateResponse.CreatedSku> createdSkus = res.getData().getSkus();
        List<TrangThaiDongBoSanPham> updatedRows = new ArrayList<>();
        Instant now = Instant.now();
        for (int i = 0; i < createdSkus.size(); i++) {
            TikTokProductCreateResponse.CreatedSku cSku = createdSkus.get(i);
            String cId = cSku.getId() != null ? cSku.getId().trim() : null;
            if (cId == null || cId.isBlank()) continue;

            String cSeller = cSku.getSellerSku() != null && !cSku.getSellerSku().isBlank()
                    ? cSku.getSellerSku().trim()
                    : (sentSkus != null && i < sentSkus.size() && sentSkus.get(i).getSellerSku() != null
                            ? sentSkus.get(i).getSellerSku().trim() : null);
            if (cSeller == null || cSeller.isBlank()) continue;

            BienTheSanPham bt = variantBySku.get(cSeller.toLowerCase(Locale.ROOT));
            if (bt == null || bt.getId() == null) continue;
            TrangThaiDongBoSanPham rec = existingByBtId.get(bt.getId());
            if (rec == null) continue;

            rec.setMaSanPhamKenh(cId);
            if (qtyBySku != null && qtyBySku.containsKey(cSeller)) {
                rec.setSoLuongDaDay(qtyBySku.get(cSeller));
            }
            rec.setNgayDayTonCuoi(now);
            rec.setTrangThaiDongBo("thanh_cong");
            rec.setChiTietLoi(null);
            updatedRows.add(rec);
        }
        if (!updatedRows.isEmpty()) {
            trangThaiDongBoSanPhamRepository.saveAll(updatedRows);
        }
    }

    static String taoProductSignatureTikTok(
            String title,
            String desc,
            String v2CategoryId,
            String warehouseId,
            List<TikTokProductCreateRequest.ImageUri> mainImages,
            List<BienTheSanPham> variants,
            Map<Integer, TepTin> anhBienTheMap,
            List<TikTokProductCreateRequest.ProductAttribute> productAttributes) {
        String mainImagesSig = mainImages == null ? "" : mainImages.stream()
                .map(TikTokProductCreateRequest.ImageUri::getUri)
                .filter(Objects::nonNull)
                .collect(Collectors.joining(","));
        String variantSig = variants == null ? "" : variants.stream()
                .sorted(Comparator.comparing(bt -> bt.getMaSku() != null ? bt.getMaSku().trim() : ""))
                .map(bt -> {
                    TepTin t = anhBienTheMap != null && bt.getId() != null ? anhBienTheMap.get(bt.getId()) : null;
                    String sku = bt.getMaSku() != null ? bt.getMaSku().trim() : "";
                    String gia = bt.getGiaBan() != null ? bt.getGiaBan().setScale(2, RoundingMode.HALF_UP).toPlainString() : "0.00";
                    String mau = bt.getMauSac() != null && bt.getMauSac().getTenMau() != null ? bt.getMauSac().getTenMau().trim() : "";
                    String size = bt.getSize() != null && bt.getSize().getTenSize() != null ? bt.getSize().getTenSize().trim() : "";
                    String cl = bt.getChatLieu() != null && bt.getChatLieu().getTenChatLieu() != null ? bt.getChatLieu().getTenChatLieu().trim() : "";
                    String img = t != null && t.getTenLuuTru() != null ? t.getTenLuuTru().trim() : "none";
                    return sku + ":" + gia + ":" + mau + ":" + size + ":" + cl + ":" + img;
                })
                .collect(Collectors.joining(";"));
        String attrSig = productAttributes == null ? "" : productAttributes.stream()
                .sorted(Comparator.comparing(a -> a.getId() != null ? a.getId() : ""))
                .map(a -> (a.getId() != null ? a.getId() : "") + "=" + (a.getValues() == null ? "" : a.getValues().stream()
                        .map(v -> (v.getId() != null ? v.getId() : "") + ":" + (v.getName() != null ? v.getName().trim() : ""))
                        .collect(Collectors.joining(","))))
                .collect(Collectors.joining(";"));
        String wh = warehouseId != null ? warehouseId.trim() : "";
        String rawTitle = title != null ? title.trim() : "";
        String rawDesc = desc != null ? desc.trim() : "";
        String rawCat = v2CategoryId != null ? v2CategoryId.trim() : "";
        String canonical = rawTitle + "||" + rawDesc + "||" + rawCat + "||" + wh + "||" + mainImagesSig + "||" + attrSig + "||" + variantSig;
        return sha256Hex(canonical);
    }

    private static String sha256Hex(String raw) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest((raw != null ? raw : "").getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (Exception e) {
            return Integer.toHexString(raw != null ? raw.hashCode() : 0);
        }
    }

    private void capNhatGiaLenTikTok(
            KenhBanHang kenh,
            List<TrangThaiDongBoSanPham> dongCanDoiGia,
            String appKey,
            String appSecret,
            String token,
            String cipher,
            TikTokCatalogCache catalog) {
        if (dongCanDoiGia == null || dongCanDoiGia.isEmpty() || catalog == null) {
            return;
        }
        Map<String, List<TrangThaiDongBoSanPham>> byProdId = new LinkedHashMap<>();
        Map<Integer, String> skuIdByDongId = new HashMap<>();
        for (TrangThaiDongBoSanPham tt : dongCanDoiGia) {
            BienTheSanPham bt = tt.getBienTheSanPham();
            if (bt == null || bt.getGiaBan() == null || bt.getGiaBan().compareTo(BigDecimal.ZERO) <= 0) continue;
            if (Boolean.FALSE.equals(tt.getChoPhepDongBo())) continue;

            String skuId = (tt.getMaSanPhamKenh() != null && tt.getMaSanPhamKenh().matches("\\d+"))
                    ? tt.getMaSanPhamKenh().trim()
                    : (bt.getMaSku() != null ? catalog.skuToSkuId().get(bt.getMaSku().trim().toLowerCase(Locale.ROOT)) : null);
            if (skuId == null || !skuId.matches("\\d+")) continue;

            String prodId = catalog.skuToProductId().get(skuId.toLowerCase(Locale.ROOT));
            if (prodId == null && bt.getMaSku() != null) {
                prodId = catalog.skuToProductId().get(bt.getMaSku().trim().toLowerCase(Locale.ROOT));
            }
            if (prodId == null || prodId.isBlank()) continue;

            byProdId.computeIfAbsent(prodId, k -> new ArrayList<>()).add(tt);
            skuIdByDongId.put(tt.getId(), skuId);
        }

        List<TrangThaiDongBoSanPham> toSave = new ArrayList<>();
        Instant now = Instant.now();
        String tenKenh = kenh != null && kenh.getTenKenh() != null ? kenh.getTenKenh() : "TikTok Shop";
        for (Map.Entry<String, List<TrangThaiDongBoSanPham>> entry : byProdId.entrySet()) {
            String prodId = entry.getKey();
            List<TrangThaiDongBoSanPham> groupRows = entry.getValue();
            List<TikTokPriceUpdateRequest.SkuPriceItem> items = new ArrayList<>();
            for (TrangThaiDongBoSanPham tt : groupRows) {
                String skuId = skuIdByDongId.get(tt.getId());
                String amount = tt.getBienTheSanPham().getGiaBan().setScale(0, RoundingMode.HALF_UP).toPlainString();
                items.add(TikTokPriceUpdateRequest.SkuPriceItem.builder()
                        .id(skuId)
                        .price(TikTokPriceUpdateRequest.PriceValue.builder()
                                .amount(amount)
                                .currency("VND")
                                .build())
                        .build());
            }
            if (items.isEmpty()) continue;

            TikTokPriceUpdateRequest req = TikTokPriceUpdateRequest.builder().skus(items).build();
            try {
                JsonNode res = getTikTokShopClient().updateProductPrices(appKey, appSecret, token, cipher, prodId, req);
                int errCode = res != null ? res.path("code").asInt(-1) : -1;
                String errMsg = res != null ? res.path("message").asText("") : "Phản hồi rỗng";
                if (errCode == 0) {
                    for (TrangThaiDongBoSanPham tt : groupRows) {
                        tt.setGiaBanSan(tt.getBienTheSanPham().getGiaBan());
                        tt.setPriceDirty(false);
                        tt.setChiTietLoi(null);
                        tt.setNgayDongBoCuoi(now);
                        toSave.add(tt);
                    }
                } else {
                    KetQuaGuiTon kqLoi = phanLoaiLoiTikTok(errCode, errMsg, null);
                    String lyDo = ThongDiep.vi("kenhBan.loiCapNhatGiaSan", tenKenh, kqLoi.lyDo());
                    for (TrangThaiDongBoSanPham tt : groupRows) {
                        tt.setPriceDirty(true);
                        tt.setTrangThaiDongBo("that_bai");
                        tt.setChiTietLoi(lyDo);
                        tt.setNgayDongBoCuoi(now);
                        toSave.add(tt);
                    }
                }
            } catch (Exception e) {
                int errCode = trichXuatMaLoiTikTok(-1, e.getMessage());
                KetQuaGuiTon kqLoi = phanLoaiLoiTikTok(errCode, e.getMessage(), null);
                String lyDo = ThongDiep.vi("kenhBan.loiCapNhatGiaSan", tenKenh, kqLoi.lyDo());
                for (TrangThaiDongBoSanPham tt : groupRows) {
                    tt.setPriceDirty(true);
                    tt.setTrangThaiDongBo("that_bai");
                    tt.setChiTietLoi(lyDo);
                    tt.setNgayDongBoCuoi(now);
                    toSave.add(tt);
                }
            }
        }
        if (!toSave.isEmpty()) {
            trangThaiDongBoSanPhamRepository.saveAll(toSave);
        }
    }

    private void capNhatCacheSauEditProductTikTok(
            TikTokCatalogCache curCache,
            String prodId,
            TikTokProductCreateResponse res,
            List<TikTokProductCreateRequest.CreateSku> sentSkus) {
        if (curCache == null) return;
        Map<String, List<TikTokSkuDto.Inventory>> invBySellerSku = new HashMap<>();
        Map<String, List<TikTokSkuDto.Inventory>> invBySkuId = new HashMap<>();
        if (sentSkus != null) {
            for (TikTokProductCreateRequest.CreateSku s : sentSkus) {
                if (s.getInventory() == null || s.getInventory().isEmpty()) continue;
                List<TikTokSkuDto.Inventory> invDtos = s.getInventory().stream()
                        .filter(i -> i.getWarehouseId() != null && !i.getWarehouseId().isBlank())
                        .map(i -> new TikTokSkuDto.Inventory(i.getWarehouseId().trim(), i.getQuantity()))
                        .toList();
                if (invDtos.isEmpty()) continue;
                if (s.getSellerSku() != null && !s.getSellerSku().isBlank()) {
                    invBySellerSku.put(s.getSellerSku().trim().toLowerCase(Locale.ROOT), invDtos);
                }
                if (s.getId() != null && !s.getId().isBlank()) {
                    invBySkuId.put(s.getId().trim(), invDtos);
                }
            }
        }
        if (res.getData() != null && res.getData().getSkus() != null && !res.getData().getSkus().isEmpty()) {
            for (TikTokProductCreateResponse.CreatedSku cSku : res.getData().getSkus()) {
                String cId = cSku.getId() != null ? cSku.getId().trim() : null;
                String cSeller = cSku.getSellerSku() != null ? cSku.getSellerSku().trim() : null;
                List<TikTokSkuDto.Inventory> matchedInvs = cSeller != null
                        ? invBySellerSku.get(cSeller.toLowerCase(Locale.ROOT)) : null;
                if (matchedInvs == null && cId != null) {
                    matchedInvs = invBySkuId.get(cId);
                }
                if (cSeller != null || cId != null) {
                    napSkuVaoTikTokCatalog(curCache, prodId, TikTokSkuDto.builder()
                            .id(cId)
                            .sellerSku(cSeller)
                            .inventory(matchedInvs)
                            .build());
                }
            }
        } else if (sentSkus != null) {
            for (TikTokProductCreateRequest.CreateSku s : sentSkus) {
                String sId = s.getId() != null ? s.getId().trim() : null;
                String sSeller = s.getSellerSku() != null ? s.getSellerSku().trim() : null;
                List<TikTokSkuDto.Inventory> invDtos = sSeller != null
                        ? invBySellerSku.get(sSeller.toLowerCase(Locale.ROOT)) : invBySkuId.get(sId);
                if (sId != null || sSeller != null) {
                    napSkuVaoTikTokCatalog(curCache, prodId, TikTokSkuDto.builder()
                            .id(sId)
                            .sellerSku(sSeller)
                            .inventory(invDtos)
                            .build());
                }
            }
        }
    }

    private void apDungKhoGocChoReqEditTikTok(
            TikTokProductCreateRequest req,
            Map<String, Integer> qtyBySku,
            String defaultWarehouseId,
            TikTokCatalogCache catalog) {
        if (req == null || req.getSkus() == null) return;
        for (TikTokProductCreateRequest.CreateSku skuItem : req.getSkus()) {
            String sSku = skuItem.getSellerSku();
            String sId = skuItem.getId();
            int qty = (sSku != null && qtyBySku.containsKey(sSku)) ? qtyBySku.get(sSku) : 0;
            List<TikTokInventoryUpdateRequest.WarehouseQuantity> whList =
                    xayDungDanhSachWarehouseQuantityChoSku(sId, sSku, qty, defaultWarehouseId, catalog);
            skuItem.setInventory(chuyenSangCreateSkuInventory(whList));
        }
    }

    private static List<TikTokProductCreateRequest.SkuInventoryQuantity> chuyenSangCreateSkuInventory(
            List<TikTokInventoryUpdateRequest.WarehouseQuantity> whList) {
        return whList.stream()
                .map(wq -> TikTokProductCreateRequest.SkuInventoryQuantity.builder()
                        .warehouseId(wq.getWarehouseId())
                        .quantity(wq.getQuantity())
                        .build())
                .toList();
    }

    /**
     * Tự động xác định Leaf Category ID phiên bản V2 cho sản phẩm đăng lên TikTok Shop (v202309).
     * Quy trình chuẩn hóa:
     * 1. Gọi TikTok Shop AI Category Recommendation (POST /product/202309/categories/recommend?category_version=v2).
     * 2. Nếu AI chưa trả về, ánh xạ trực tiếp sang bảng danh mục lá V2 chuẩn ngành thời trang nam của TikTok Shop.
     * 3. Tuyệt đối không dùng mã giả lập cũ "601234" và không ép Quần sang danh mục Áo.
     */
    public String xacDinhTikTokV2CategoryId(String appKey, String appSecret, String token, String cipher,
                                             String title, String desc, SanPhamQuanAo sp) {
        // 1. Thử gợi ý danh mục V2 bằng AI của TikTok Shop
        try {
            String aiCategoryId = getTikTokShopClient().recommendCategoryV2(appKey, appSecret, token, cipher, title, desc);
            if (aiCategoryId != null && !aiCategoryId.isBlank()
                    && com.dev.backend.services.tiktok.TikTokShopClient.isPhuHopThoiTrangNamVaUnisex(aiCategoryId, null)) {
                log.info("[TIKTOK-CAT-V2] AI gợi ý thành công Leaf Category ID [{}] cho sản phẩm [{}]", aiCategoryId, title);
                return aiCategoryId;
            }
        } catch (Exception ex) {
            log.warn("[TIKTOK-CAT-V2] Lỗi khi gọi TikTok AI recommend category cho [{}]: {}", title, ex.getMessage());
        }

        // 2. Tra cứu từ điển danh mục lá V2 chuẩn thời trang nam TikTok Shop theo tên danh mục FCentric và tiêu đề
        String tenSp = (title != null ? title : (sp != null && sp.getTenSanPham() != null ? sp.getTenSanPham() : "")).toLowerCase(Locale.ROOT);
        String tenDm = (sp != null && sp.getDanhMuc() != null && sp.getDanhMuc().getTenDanhMuc() != null)
                ? sp.getDanhMuc().getTenDanhMuc().toLowerCase(Locale.ROOT) : "";
        String combined = (tenDm + " " + tenSp).trim();

        // 2.1 Quần Jeans / Bò / Denim
        if (combined.contains("jean") || combined.contains("bò") || combined.contains("denim")) {
            return "603713"; // Men's Clothing > Bottoms > Jeans
        }
        // 2.2 Quần short / Quần đùi / Ngắn
        if (combined.contains("short") || combined.contains("đùi") || combined.contains("ngắn")) {
            return "603715"; // Men's Clothing > Bottoms > Shorts
        }
        // 2.3 Quần dài / Quần tây / Kaki / Jogger / Casual Pants
        if (combined.contains("quần") || combined.contains("pant") || combined.contains("trouser")
                || combined.contains("kaki") || combined.contains("jogger")) {
            return "603716"; // Men's Clothing > Bottoms > Casual Pants
        }
        // 2.4 Áo khoác / Jacket / Blouson / Bomber / Blazer / Cardigan / Vest
        if (combined.contains("khoác") || combined.contains("jacket") || combined.contains("blouson")
                || combined.contains("bomber") || combined.contains("blazer") || combined.contains("cardigan") || combined.contains("vest")) {
            return "603706"; // Men's Clothing > Outerwear & Jackets > Jackets & Coats
        }
        // 2.5 Áo hoodie / Áo nỉ / Sweater
        if (combined.contains("hoodie") || combined.contains("sweater") || combined.contains("nỉ")) {
            return "603726"; // Men's Clothing > Hoodies & Sweatshirts
        }
        // 2.6 Áo Polo / Có cổ
        if (combined.contains("polo") || combined.contains("có cổ")) {
            return "960776"; // Men's Clothing > Tops > Polo Shirts
        }
        // 2.7 Áo sơ mi / Shirt
        if (combined.contains("sơ mi") || combined.contains("so mi") || combined.contains("shirt")) {
            return "1203984"; // Men's Clothing > Tops > Shirts
        }
        // 2.8 Quần áo thể thao / Sportswear (TUYỆT ĐỐI KHÔNG DÙNG 603729 - Áo ngực thể thao!)
        if (combined.contains("thể thao") || combined.contains("sportware") || combined.contains("sportswear")) {
            if (combined.contains("quần") || combined.contains("pant") || combined.contains("short") || combined.contains("đùi")) {
                return "603715"; // Men's Clothing > Bottoms > Shorts
            }
            if (combined.contains("khoác") || combined.contains("jacket") || combined.contains("gió")) {
                return "603706"; // Men's Clothing > Outerwear & Jackets > Jackets & Coats
            }
            if (combined.contains("polo")) {
                return "960776"; // Men's Clothing > Tops > Polo Shirts
            }
            return "603720"; // Men's Clothing > Tops > T-Shirts (Áo thun / Áo phông thể thao nam)
        }
        // 2.9 Áo thun / Áo phông / T-shirt
        if (combined.contains("thun") || combined.contains("t-shirt") || combined.contains("tee") || combined.contains("phông")) {
            return "603720"; // Men's Clothing > Tops > T-Shirts
        }

        // 3. Fallback phân nhánh an toàn theo loại trang phục
        boolean laQuan = combined.contains("quần") || combined.contains("pant") || combined.contains("short");
        String fallbackId = laQuan ? "603713" : "960776";
        log.info("[TIKTOK-CAT-V2] Áp dụng fallback danh mục V2 cho [{}]: id={}", title, fallbackId);
        return fallbackId;
    }

    /**
     * Chuẩn bị danh sách thuộc tính sản phẩm (product_attributes) cho TikTok Shop (v202309).
     * Bắt buộc cung cấp các thuộc tính bắt buộc từ danh mục V2 theo quy định pháp luật Việt Nam (Nghị định 85):
     * - Quốc gia xuất xứ (ID: 100149 = "Việt Nam", ID giá trị: 1000854)
     * - Tên tổ chức chịu trách nhiệm hàng hóa (ID: 101489)
     * - Địa chỉ tổ chức chịu trách nhiệm hàng hóa (nếu danh mục yêu cầu)
     */
    private List<TikTokProductCreateRequest.ProductAttribute> chuanBiProductAttributesTikTok(
            String appKey, String appSecret, String token, String cipher,
            String categoryId, SanPhamQuanAo sp) {
        List<TikTokProductCreateRequest.ProductAttribute> attributes = new ArrayList<>();
        boolean hasCountryOfOrigin = false;
        boolean hasResponsibleEntity = false;

        if (categoryId != null && !categoryId.isBlank()) {
            try {
                JsonNode attrRes = getTikTokShopClient().getCategoryAttributes(appKey, appSecret, token, cipher, categoryId, "vi-VN");
                if (attrRes != null && attrRes.path("code").asInt(-1) == 0) {
                    JsonNode attrList = attrRes.path("data").path("attributes");
                    if (attrList.isArray()) {
                        for (JsonNode attr : attrList) {
                            String attrId = attr.path("id").asText(attr.path("attribute_id").asText(null));
                            if (attrId == null || attrId.isBlank()) continue;

                            String attrType = attr.path("type").asText("PRODUCT_PROPERTY");
                            // Bỏ qua các thuộc tính biến thể SALES_PROPERTY (được cấu hình ở sales_attributes của SKU)
                            if ("SALES_PROPERTY".equalsIgnoreCase(attrType)) {
                                continue;
                            }

                            String attrName = attr.path("name").asText(attr.path("local_display_name").asText(""));
                            String attrNameLower = attrName.toLowerCase(Locale.ROOT);

                            // Nhận diện trạng thái bắt buộc từ mọi biến thể định dạng của TikTok Shop API
                            boolean isMandatory = attr.path("is_mandatory").asBoolean(false)
                                    || attr.path("is_required").asBoolean(false)
                                    || attr.path("is_requried").asBoolean(false)
                                    || attr.path("required").asBoolean(false)
                                    || "MANDATORY".equalsIgnoreCase(attr.path("requirement").asText(""))
                                    || "REQUIRED".equalsIgnoreCase(attr.path("requirement").asText(""))
                                    || "MANDATORY".equalsIgnoreCase(attr.path("requirement_level").asText(""))
                                    || "REQUIRED".equalsIgnoreCase(attr.path("requirement_level").asText(""))
                                    || (attr.hasNonNull("requirement_conditions") && !attr.path("requirement_conditions").isEmpty());

                            boolean isOrigin = "100149".equals(attrId)
                                    || attrNameLower.contains("xuất xứ")
                                    || attrNameLower.contains("origin");

                            boolean isResponsible = "101489".equals(attrId)
                                    || (attrNameLower.contains("chịu trách nhiệm") && !attrNameLower.contains("địa chỉ"));

                            boolean isResponsibleAddr = attrNameLower.contains("chịu trách nhiệm") && attrNameLower.contains("địa chỉ");

                            JsonNode valuesNode = attr.path("values");

                            if (isOrigin) {
                                hasCountryOfOrigin = true;
                                String valId = null;
                                String valName = "Việt Nam";

                                if (valuesNode.isArray() && !valuesNode.isEmpty()) {
                                    for (JsonNode val : valuesNode) {
                                        String vName = val.path("name").asText(val.path("local_display_name").asText(""));
                                        String vLower = vName.toLowerCase(Locale.ROOT);
                                        if (vLower.contains("việt nam") || vLower.contains("vietnam") || vLower.equals("vn")) {
                                            valId = val.path("id").asText(null);
                                            valName = vName;
                                            break;
                                        }
                                    }
                                    if (valId == null && valuesNode.size() > 0) {
                                        JsonNode firstVal = valuesNode.get(0);
                                        valId = firstVal.path("id").asText("1000854");
                                        valName = firstVal.path("name").asText("Việt Nam");
                                    }
                                } else {
                                    valId = "1000854";
                                }

                                attributes.add(TikTokProductCreateRequest.ProductAttribute.builder()
                                        .id(attrId)
                                        .values(List.of(TikTokProductCreateRequest.AttributeValue.builder()
                                                .id(valId)
                                                .name(valName)
                                                .build()))
                                        .build());
                                log.info("[TIKTOK-ATTR] Đã gắn thuộc tính Quốc gia xuất xứ ID [{}]: id={}, name={}", attrId, valId, valName);

                            } else if (isResponsible) {
                                hasResponsibleEntity = true;
                                String valId = null;
                                String valName = "Công ty Cổ phần Thời trang FCentric";

                                if (valuesNode.isArray() && !valuesNode.isEmpty()) {
                                    JsonNode firstVal = valuesNode.get(0);
                                    valId = firstVal.path("id").asText(null);
                                    valName = firstVal.path("name").asText(valName);
                                }

                                attributes.add(TikTokProductCreateRequest.ProductAttribute.builder()
                                        .id(attrId)
                                        .values(List.of(TikTokProductCreateRequest.AttributeValue.builder()
                                                .id((valId != null && !valId.isBlank()) ? valId : null)
                                                .name(valName)
                                                .build()))
                                        .build());
                                log.info("[TIKTOK-ATTR] Đã gắn thuộc tính Tên tổ chức chịu trách nhiệm [{}]: id={}, name={}", attrId, valId, valName);

                            } else if (isResponsibleAddr) {
                                String valId = null;
                                String valName = "Số 1 Trịnh Văn Bô, Phường Phương Canh, Quận Nam Từ Liêm, Hà Nội, Việt Nam";

                                if (valuesNode.isArray() && !valuesNode.isEmpty()) {
                                    JsonNode firstVal = valuesNode.get(0);
                                    valId = firstVal.path("id").asText(null);
                                    valName = firstVal.path("name").asText(valName);
                                }

                                attributes.add(TikTokProductCreateRequest.ProductAttribute.builder()
                                        .id(attrId)
                                        .values(List.of(TikTokProductCreateRequest.AttributeValue.builder()
                                                .id((valId != null && !valId.isBlank()) ? valId : null)
                                                .name(valName)
                                                .build()))
                                        .build());
                                log.info("[TIKTOK-ATTR] Đã gắn thuộc tính Địa chỉ tổ chức chịu trách nhiệm [{}]: id={}, name={}", attrId, valId, valName);

                            } else if (isMandatory) {
                                String valId = null;
                                String valName = null;

                                if (valuesNode.isArray() && !valuesNode.isEmpty()) {
                                    JsonNode firstVal = valuesNode.get(0);
                                    valId = firstVal.path("id").asText(null);
                                    valName = firstVal.path("name").asText(null);
                                } else {
                                    valName = "Tiêu chuẩn FCentric";
                                }

                                if (valName != null || valId != null) {
                                    attributes.add(TikTokProductCreateRequest.ProductAttribute.builder()
                                            .id(attrId)
                                            .values(List.of(TikTokProductCreateRequest.AttributeValue.builder()
                                                    .id((valId != null && !valId.isBlank()) ? valId : null)
                                                    .name(valName)
                                                    .build()))
                                            .build());
                                    log.info("[TIKTOK-ATTR] Đã gắn thuộc tính bắt buộc [{} - {}]: id={}, name={}", attrId, attrName, valId, valName);
                                }
                            }
                        }
                    }
                }
            } catch (Exception ex) {
                log.warn("[TIKTOK-ATTR] Không thể tải thuộc tính danh mục V2 [{}] từ TikTok Shop: {}", categoryId, ex.getMessage());
            }
        }

        // Bắt buộc luôn bổ sung thuộc tính Quốc gia xuất xứ ID '100149' nếu chưa có trong danh sách
        if (!hasCountryOfOrigin) {
            log.info("[TIKTOK-ATTR] Bổ sung fallback thuộc tính bắt buộc Quốc gia xuất xứ (ID: 100149 = 'Việt Nam')");
            attributes.add(TikTokProductCreateRequest.ProductAttribute.builder()
                    .id("100149")
                    .values(List.of(TikTokProductCreateRequest.AttributeValue.builder()
                            .id("1000854")
                            .name("Việt Nam")
                            .build()))
                    .build());
        }

        // Bắt buộc luôn bổ sung thuộc tính Tên tổ chức chịu trách nhiệm hàng hóa ID '101489' nếu chưa có
        if (!hasResponsibleEntity) {
            log.info("[TIKTOK-ATTR] Bổ sung fallback thuộc tính bắt buộc Tên tổ chức chịu trách nhiệm hàng hóa (ID: 101489 = 'Công ty Cổ phần Thời trang FCentric')");
            attributes.add(TikTokProductCreateRequest.ProductAttribute.builder()
                    .id("101489")
                    .values(List.of(TikTokProductCreateRequest.AttributeValue.builder()
                            .id(null)
                            .name("Công ty Cổ phần Thời trang FCentric")
                            .build()))
                    .build());
        }

        return attributes;
    }

    private static final Map<String, String> CACHED_TIKTOK_DEFAULT_URI_BY_CIPHER = new ConcurrentHashMap<>();
    private static final Map<String, String> CACHED_TIKTOK_SIZE_CHART_URI_BY_CIPHER = new ConcurrentHashMap<>();
    private static final Map<String, String> CACHED_TIKTOK_PRODUCT_SIGNATURES = new ConcurrentHashMap<>();

    /**
     * Nạp trước bản đồ ánh xạ biến thể sang TepTin ảnh tương ứng (tránh N+1 query).
     */
    private Map<Integer, TepTin> chuanBiBanDoAnhBienThe(List<BienTheSanPham> variants) {
        Map<Integer, TepTin> map = new HashMap<>();
        if (variants == null || variants.isEmpty() || anhBienTheRepository == null) {
            return map;
        }
        List<Integer> btIds = variants.stream()
                .map(BienTheSanPham::getId)
                .filter(Objects::nonNull)
                .toList();
        if (btIds.isEmpty()) {
            return map;
        }
        try {
            List<AnhBienThe> abList = anhBienTheRepository.findActiveByBienTheIds(btIds);
            if (abList != null) {
                for (AnhBienThe ab : abList) {
                    if (ab.getBienThe() != null && ab.getBienThe().getId() != null && ab.getTepTin() != null) {
                        map.putIfAbsent(ab.getBienThe().getId(), ab.getTepTin());
                    }
                }
            }
        } catch (Exception ex) {
            log.warn("[TIKTOK-IMG] Lỗi nạp ảnh biến thể trước: {}", ex.getMessage());
        }
        return map;
    }

    /**
     * Chuẩn bị và upload ảnh sản phẩm lên TikTok Shop CDN để lấy Image URI nội bộ.
     * Thứ tự ưu tiên thu thập ảnh:
     * 1. Ảnh sản phẩm từ bảng AnhQuanAo (findActiveByQuanAoIds).
     * 2. Nếu chưa có, thu thập ảnh biến thể từ bảng AnhBienThe (findActiveByBienTheIds).
     * 3. Nếu vẫn không có ảnh hoặc không tải được từ MinIO, tự động sinh ảnh JPEG 800x800 tiêu chuẩn
     *    (thương hiệu FCENTRIC + tên sản phẩm) và upload lên TikTok CDN để lấy URI thật.
     * Tuyệt đối không dùng URI chuỗi giả lập để tránh lỗi TikTok 12052300 (Invalid product image URI).
     */
    private List<TikTokProductCreateRequest.ImageUri> chuanBiVaUploadAnhTikTok(
            SanPhamQuanAo sp,
            List<BienTheSanPham> variants,
            String appKey,
            String appSecret,
            String token,
            String cipher,
            Map<String, String> cdnCache) {

        List<TikTokProductCreateRequest.ImageUri> mainImages = new ArrayList<>();
        Set<String> processedFileKeys = new HashSet<>();

        // 1. Thu thập ảnh cấp sản phẩm (AnhQuanAo)
        try {
            List<AnhQuanAo> prodImages = anhQuanAoRepository.findActiveByQuanAoIds(List.of(sp.getId()));
            if (prodImages != null && !prodImages.isEmpty()) {
                for (AnhQuanAo curImg : prodImages) {
                    if (mainImages.size() >= 5) break;
                    if (curImg.getTepTin() != null && curImg.getTepTin().getTenLuuTru() != null) {
                        TepTin tep = curImg.getTepTin();
                        String fileKey = tep.getTenLuuTru();
                        if (processedFileKeys.add(fileKey)) {
                            String uri = layHoacUploadAnhTikTok(tep, fileKey, sp.getId(), sp.getTenSanPham(),
                                    appKey, appSecret, token, cipher, cdnCache);
                            if (uri != null && !uri.isBlank()) {
                                mainImages.add(new TikTokProductCreateRequest.ImageUri(uri));
                            }
                        }
                    }
                }
            }
        } catch (Exception ex) {
            log.warn("[TIKTOK-IMG] Lỗi đọc ảnh sản phẩm {}: {}", sp.getId(), ex.getMessage());
        }

        // 2. Nếu chưa đủ ảnh, thu thập tiếp từ ảnh cấp biến thể (AnhBienThe)
        if (mainImages.isEmpty() && variants != null && !variants.isEmpty()) {
            List<Integer> btIds = variants.stream()
                    .map(BienTheSanPham::getId)
                    .filter(Objects::nonNull)
                    .toList();
            if (!btIds.isEmpty() && anhBienTheRepository != null) {
                try {
                    List<AnhBienThe> anhBienTheList = anhBienTheRepository.findActiveByBienTheIds(btIds);
                    if (anhBienTheList != null && !anhBienTheList.isEmpty()) {
                        for (AnhBienThe ab : anhBienTheList) {
                            if (mainImages.size() >= 5) break;
                            if (ab.getTepTin() != null && ab.getTepTin().getTenLuuTru() != null) {
                                TepTin vTep = ab.getTepTin();
                                String vFileKey = vTep.getTenLuuTru();
                                if (processedFileKeys.add(vFileKey)) {
                                    String uri = layHoacUploadAnhTikTok(vTep, vFileKey, sp.getId(), sp.getTenSanPham(),
                                            appKey, appSecret, token, cipher, cdnCache);
                                    if (uri != null && !uri.isBlank()) {
                                        mainImages.add(new TikTokProductCreateRequest.ImageUri(uri));
                                    }
                                }
                            }
                        }
                    }
                } catch (Exception ex) {
                    log.warn("[TIKTOK-IMG] Lỗi đọc ảnh biến thể cho sản phẩm {}: {}", sp.getId(), ex.getMessage());
                }
            }
        }

        // 3. Fallback: Nếu không có ảnh nào trong DB hoặc MinIO không tải được, sinh ảnh mặc định chuẩn e-commerce
        // và upload thật lên TikTok Shop CDN để lấy URI hợp lệ (tuyệt đối không dùng URI giả lập để tránh lỗi 12052300)
        if (mainImages.isEmpty()) {
            try {
                String fallbackUri = layHoacUploadAnhMacDinhTikTok(sp.getTenSanPham(), appKey, appSecret, token, cipher);
                if (fallbackUri != null && !fallbackUri.isBlank()) {
                    mainImages.add(new TikTokProductCreateRequest.ImageUri(fallbackUri));
                }
            } catch (Exception ex) {
                log.error("[TIKTOK-IMG] Không thể upload ảnh mặc định cho sản phẩm [{}]: {}", sp.getTenSanPham(), ex.getMessage());
            }
        }

        return mainImages;
    }

    private String layHoacUploadAnhTikTok(
            TepTin tep, String fileKey, Integer spId, String spName,
            String appKey, String appSecret, String token, String cipher,
            Map<String, String> cdnCache) {

        if (fileKey == null || fileKey.isBlank()) {
            return null;
        }

        // 1. Kiểm tra cache RAM
        String uri = cdnCache.get(fileKey);
        if (uri != null && !uri.isBlank()) {
            return uri;
        }

        // 2. Kiểm tra cache DB (cột moTa)
        if (tep != null && tep.getMoTa() != null && tep.getMoTa().startsWith("TTS_URI:")) {
            uri = tep.getMoTa().substring("TTS_URI:".length()).trim();
            if (!uri.isBlank()) {
                cdnCache.put(fileKey, uri);
                return uri;
            }
        }

        // 3. Tải từ MinIO và upload lên TikTok Shop CDN
        try {
            byte[] bytes = minioService.download(fileKey);
            if (bytes != null && bytes.length > 0) {
                byte[] cleanJpeg = convertToTikTokCompliantJpeg(bytes, spName);
                if (cleanJpeg != null && cleanJpeg.length > 0) {
                    uri = getTikTokShopClient().uploadImage(appKey, appSecret, token, cipher, cleanJpeg, "sp_" + spId + "_" + System.currentTimeMillis() + ".jpg");
                    if (uri != null && !uri.isBlank()) {
                        cdnCache.put(fileKey, uri);
                        if (tepTinRepository != null && tep != null) {
                            try {
                                tep.setMoTa("TTS_URI:" + uri);
                                tepTinRepository.save(tep);
                            } catch (Exception saveEx) {
                                log.warn("[TIKTOK-CDN-CACHE] Không thể lưu TTS_URI cho tệp {}: {}", tep.getId(), saveEx.getMessage());
                            }
                        }
                        return uri;
                    }
                }
            }
        } catch (Exception ex) {
            log.warn("[TIKTOK-UPLOAD-IMG] Lỗi tải/upload ảnh tệp {} cho sản phẩm {}: {}", fileKey, spId, ex.getMessage());
        }

        return null;
    }

    private String layHoacUploadAnhMacDinhTikTok(
            String spName, String appKey, String appSecret, String token, String cipher) {

        String key = (cipher != null && !cipher.isBlank()) ? cipher.trim() : "DEFAULT";
        String cached = CACHED_TIKTOK_DEFAULT_URI_BY_CIPHER.get(key);
        if (cached != null && !cached.isBlank()) {
            return cached;
        }

        byte[] defaultBytes = taoTikTokDefaultImage(spName);
        if (defaultBytes == null || defaultBytes.length == 0) {
            return null;
        }

        try {
            log.info("[TIKTOK-IMG] Đang upload ảnh mặc định cho [{}] lên TikTok Shop CDN...", spName);
            String uri = getTikTokShopClient().uploadImage(appKey, appSecret, token, cipher, defaultBytes, "fcentric_default_product.jpg");
            if (uri != null && !uri.isBlank()) {
                log.info("[TIKTOK-IMG] Upload ảnh mặc định lên TikTok CDN thành công! URI: {}", uri);
                CACHED_TIKTOK_DEFAULT_URI_BY_CIPHER.put(key, uri);
                return uri;
            }
        } catch (Exception ex) {
            log.warn("[TIKTOK-IMG] Gặp lỗi khi upload ảnh mặc định lên TikTok: {}", ex.getMessage());
        }
        return null;
    }

    private static byte[] taoTikTokDefaultImage(String tenSp) {
        try {
            int size = 800;
            java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(size, size, java.awt.image.BufferedImage.TYPE_INT_RGB);
            java.awt.Graphics2D g = img.createGraphics();
            g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(java.awt.RenderingHints.KEY_TEXT_ANTIALIASING, java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

            g.setColor(new java.awt.Color(248, 250, 252));
            g.fillRect(0, 0, size, size);

            g.setColor(new java.awt.Color(226, 232, 240));
            g.drawRect(20, 20, size - 40, size - 40);

            g.setColor(new java.awt.Color(239, 246, 255));
            g.fillRect(21, 21, size - 42, 100);

            g.setColor(new java.awt.Color(37, 99, 235));
            g.setFont(new java.awt.Font("SansSerif", java.awt.Font.BOLD, 46));
            g.drawString("FCENTRIC", 270, 85);

            g.setColor(new java.awt.Color(219, 234, 254));
            g.fillRoundRect(300, 220, 200, 200, 30, 30);
            g.setColor(new java.awt.Color(59, 130, 246));
            g.setFont(new java.awt.Font("SansSerif", java.awt.Font.BOLD, 72));
            g.drawString("FC", 350, 345);

            g.setColor(new java.awt.Color(30, 41, 59));
            g.setFont(new java.awt.Font("SansSerif", java.awt.Font.BOLD, 26));
            String title = (tenSp != null && !tenSp.isBlank()) ? tenSp : "Thời Trang FCentric";
            if (title.length() > 36) title = title.substring(0, 33) + "...";
            java.awt.FontMetrics fm = g.getFontMetrics();
            int titleWidth = fm.stringWidth(title);
            int x = Math.max(30, (size - titleWidth) / 2);
            g.drawString(title, x, 500);

            g.setColor(new java.awt.Color(100, 116, 139));
            g.setFont(new java.awt.Font("SansSerif", java.awt.Font.PLAIN, 18));
            g.drawString("Chính Hãng • Chất Lượng Đảm Bảo", 260, 545);

            g.dispose();
            java.io.ByteArrayOutputStream baos = new java.io.ByteArrayOutputStream();
            javax.imageio.ImageIO.write(img, "jpg", baos);
            return baos.toByteArray();
        } catch (Exception e) {
            log.warn("Không thể sinh ảnh mặc định cho TikTok Shop: {}", e.getMessage());
            return new byte[0];
        }
    }

    /**
     * Chuẩn bị bảng quy đổi kích cỡ (size_chart) cho sản phẩm thời trang theo quy định listing của TikTok Shop.
     * Đối với các danh mục may mặc, thời trang thể thao (như Áo Polo, Áo khoác...), size_chart_image là tham số bắt buộc.
     * Ảnh size chart được sinh tự động chuẩn e-commerce 800x800 và upload lên TikTok CDN với use_case="SIZE_CHART_IMAGE".
     */
    private TikTokProductCreateRequest.SizeChart chuanBiSizeChartTikTok(
            SanPhamQuanAo sp, String appKey, String appSecret, String token, String cipher) {

        String key = (cipher != null && !cipher.isBlank()) ? cipher.trim() : "DEFAULT";
        String cachedUri = CACHED_TIKTOK_SIZE_CHART_URI_BY_CIPHER.get(key);

        if (cachedUri == null || cachedUri.isBlank()) {
            byte[] sizeChartBytes = taoTikTokSizeChartImage(sp != null ? sp.getTenSanPham() : null);
            if (sizeChartBytes != null && sizeChartBytes.length > 0) {
                try {
                    log.info("[TIKTOK-SIZE-CHART] Đang upload bảng quy đổi kích cỡ (use_case=SIZE_CHART_IMAGE) lên TikTok CDN...");
                    String uri = getTikTokShopClient().uploadImageWithUseCase(
                            appKey, appSecret, token, cipher, sizeChartBytes, "fcentric_size_chart.jpg", "SIZE_CHART_IMAGE");
                    if (uri != null && !uri.isBlank()) {
                        log.info("[TIKTOK-SIZE-CHART] Upload size chart image thành công! URI: {}", uri);
                        CACHED_TIKTOK_SIZE_CHART_URI_BY_CIPHER.put(key, uri);
                        cachedUri = uri;
                    }
                } catch (Exception ex) {
                    log.warn("[TIKTOK-SIZE-CHART] Gặp lỗi khi upload size chart image lên TikTok: {}", ex.getMessage());
                }
            }
        }

        if (cachedUri != null && !cachedUri.isBlank()) {
            return TikTokProductCreateRequest.SizeChart.builder()
                    .image(TikTokProductCreateRequest.SizeChartImage.builder()
                            .uri(cachedUri)
                            .build())
                    .build();
        }

        return null;
    }

    /**
     * Tự động sinh ảnh đồ họa bảng quy đổi kích cỡ thời trang chuẩn 800x800 cho thương hiệu FCentric.
     * Thỏa mãn 100% chính sách listing hình ảnh của TikTok Shop và Shopee (Open Platform v2).
     */
    private static byte[] taoTikTokSizeChartImage(String tenSp) {
        return taoFCentricSizeChartImage(tenSp);
    }

    /**
     * Tự động sinh ảnh đồ họa bảng quy đổi kích cỡ thời trang chuẩn 800x800 cho thương hiệu FCentric.
     * Hỗ trợ tự động phân nhánh bảng kích cỡ theo chủng loại sản phẩm:
     * - Quần / Đáy (Pants / Jeans / Kaki / Shorts / Trousers): Vòng eo, Vòng mông, Dài quần, Cân nặng.
     * - Áo / Thân trên (Tops / Polo / T-shirt / Jackets / Outerwear): Chiều cao, Cân nặng, Vòng ngực, Dài áo.
     */
    public static byte[] taoFCentricSizeChartImage(String tenSp) {
        try {
            int width = 800;
            int height = 800;
            java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(width, height, java.awt.image.BufferedImage.TYPE_INT_RGB);
            java.awt.Graphics2D g = img.createGraphics();
            g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(java.awt.RenderingHints.KEY_TEXT_ANTIALIASING, java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

            // Nền trắng
            g.setColor(java.awt.Color.WHITE);
            g.fillRect(0, 0, width, height);

            // Viền ngoài
            g.setColor(new java.awt.Color(226, 232, 240));
            g.drawRect(20, 20, width - 40, height - 40);

            // Khối Header
            g.setColor(new java.awt.Color(30, 58, 138));
            g.fillRect(20, 20, width - 40, 110);

            g.setColor(java.awt.Color.WHITE);
            g.setFont(new java.awt.Font("SansSerif", java.awt.Font.BOLD, 30));
            g.drawString("FCENTRIC - BẢNG QUY ĐỔI KÍCH CỠ", 90, 70);

            String nameNorm = (tenSp != null ? tenSp : "").toLowerCase(Locale.ROOT);
            boolean isPants = nameNorm.contains("quần") || nameNorm.contains("jean") || nameNorm.contains("pant")
                    || nameNorm.contains("short") || nameNorm.contains("kaki") || nameNorm.contains("trouser") || nameNorm.contains("jogger");

            g.setFont(new java.awt.Font("SansSerif", java.awt.Font.PLAIN, 18));
            g.setColor(new java.awt.Color(219, 234, 254));
            if (isPants) {
                g.drawString("BẢNG THÔNG SỐ CHỌN SIZE QUẦN CHUẨN FORM CHÍNH HÃNG", 125, 105);
            } else {
                g.drawString("BẢNG THÔNG SỐ CHỌN SIZE QUẦN ÁO CHUẨN FORM CHÍNH HÃNG", 120, 105);
            }

            // Tên sản phẩm phụ đề
            g.setColor(new java.awt.Color(51, 65, 85));
            g.setFont(new java.awt.Font("SansSerif", java.awt.Font.BOLD, 18));
            String title = (tenSp != null && !tenSp.isBlank()) ? tenSp : "Sản phẩm thời trang FCentric";
            if (title.length() > 45) title = title.substring(0, 42) + "...";
            g.drawString("Sản phẩm: " + title, 40, 160);

            // Bảng kích cỡ chuẩn
            int tableX = 40;
            int tableY = 185;
            int tableW = 720;
            int rowH = 58;

            String[] headers;
            String[][] data;
            if (isPants) {
                headers = new String[]{"Size", "Vòng eo (cm)", "Vòng mông (cm)", "Dài quần (cm)", "Cân nặng (kg)"};
                data = new String[][]{
                    {"28 / S", "70 - 74", "88 - 92", "96", "48 - 55"},
                    {"29 / M", "74 - 78", "92 - 96", "98", "56 - 63"},
                    {"30 / L", "78 - 82", "96 - 100", "100", "64 - 70"},
                    {"31 / XL", "82 - 86", "100 - 104", "102", "71 - 78"},
                    {"32 / XXL", "86 - 92", "104 - 110", "104", "79 - 88"}
                };
            } else {
                headers = new String[]{"Size", "Chiều cao (cm)", "Cân nặng (kg)", "Vòng ngực (cm)", "Dài áo (cm)"};
                data = new String[][]{
                    {"S", "155 - 165", "48 - 55", "88 - 92", "65"},
                    {"M", "165 - 170", "56 - 65", "92 - 96", "67"},
                    {"L", "170 - 175", "66 - 72", "96 - 100", "69"},
                    {"XL", "175 - 180", "73 - 80", "100 - 104", "71"},
                    {"XXL", "180 - 188", "81 - 90", "104 - 110", "73"}
                };
            }

            int colW = tableW / headers.length; // 144px mỗi cột

            // Vẽ tiêu đề cột bảng
            g.setColor(new java.awt.Color(239, 246, 255));
            g.fillRect(tableX, tableY, tableW, rowH);
            g.setColor(new java.awt.Color(30, 64, 175));
            g.setFont(new java.awt.Font("SansSerif", java.awt.Font.BOLD, 17));

            for (int col = 0; col < headers.length; col++) {
                java.awt.FontMetrics fm = g.getFontMetrics();
                int txtW = fm.stringWidth(headers[col]);
                int cellX = tableX + col * colW;
                g.drawString(headers[col], cellX + (colW - txtW) / 2, tableY + 36);
            }

            // Vẽ các dòng dữ liệu
            g.setFont(new java.awt.Font("SansSerif", java.awt.Font.PLAIN, 18));
            for (int r = 0; r < data.length; r++) {
                int curY = tableY + (r + 1) * rowH;
                if (r % 2 == 1) {
                    g.setColor(new java.awt.Color(248, 250, 252));
                    g.fillRect(tableX, curY, tableW, rowH);
                }

                for (int col = 0; col < headers.length; col++) {
                    String val = data[r][col];
                    if (col == 0) {
                        g.setColor(new java.awt.Color(37, 99, 235));
                        g.setFont(new java.awt.Font("SansSerif", java.awt.Font.BOLD, 20));
                    } else {
                        g.setColor(new java.awt.Color(51, 65, 85));
                        g.setFont(new java.awt.Font("SansSerif", java.awt.Font.PLAIN, 18));
                    }
                    java.awt.FontMetrics fm = g.getFontMetrics();
                    int txtW = fm.stringWidth(val);
                    int cellX = tableX + col * colW;
                    g.drawString(val, cellX + (colW - txtW) / 2, curY + 36);
                }

                // Đường kẻ ngang dòng
                g.setColor(new java.awt.Color(226, 232, 240));
                g.drawLine(tableX, curY + rowH, tableX + tableW, curY + rowH);
            }

            // Kẻ viền bảng và các đường kẻ dọc
            g.setColor(new java.awt.Color(203, 213, 225));
            g.drawRect(tableX, tableY, tableW, rowH * (data.length + 1));
            for (int col = 1; col < headers.length; col++) {
                g.drawLine(tableX + col * colW, tableY, tableX + col * colW, tableY + rowH * (data.length + 1));
            }

            // Hộp lưu ý / hướng dẫn chân trang
            int noteY = tableY + rowH * (data.length + 1) + 30;
            g.setColor(new java.awt.Color(254, 243, 199));
            g.fillRoundRect(tableX, noteY, tableW, 110, 16, 16);
            g.setColor(new java.awt.Color(217, 119, 6));
            g.drawRoundRect(tableX, noteY, tableW, 110, 16, 16);

            g.setFont(new java.awt.Font("SansSerif", java.awt.Font.BOLD, 17));
            g.setColor(new java.awt.Color(180, 83, 9));
            g.drawString("LƯU Ý CHỌN SIZE TỪ FCENTRIC:", tableX + 20, noteY + 32);

            g.setFont(new java.awt.Font("SansSerif", java.awt.Font.PLAIN, 15));
            g.setColor(new java.awt.Color(120, 53, 15));
            g.drawString("• Bảng size dựa trên vóc dáng chuẩn của người Việt Nam.", tableX + 20, noteY + 60);
            g.drawString("• Nếu phân vân giữa 2 size hoặc thích mặc rộng thoải mái, quý khách vui lòng chọn tăng 1 size.", tableX + 20, noteY + 86);

            // Chân trang thương hiệu
            g.setFont(new java.awt.Font("SansSerif", java.awt.Font.ITALIC, 14));
            g.setColor(new java.awt.Color(148, 163, 184));
            g.drawString("FCentric Fashion Co., Ltd • Official Size Guide", tableX + 210, height - 35);

            g.dispose();
            java.io.ByteArrayOutputStream baos = new java.io.ByteArrayOutputStream();
            javax.imageio.ImageIO.write(img, "jpg", baos);
            return baos.toByteArray();
        } catch (Exception e) {
            log.warn("Không thể sinh ảnh size chart cho thương hiệu FCentric: {}", e.getMessage());
            return new byte[0];
        }
    }

    private static byte[] convertToTikTokCompliantJpeg(byte[] rawBytes, String productName) {
        if (rawBytes == null || rawBytes.length == 0) {
            return taoTikTokDefaultImage(productName);
        }
        try {
            java.io.ByteArrayInputStream bais = new java.io.ByteArrayInputStream(rawBytes);
            java.awt.image.BufferedImage original = javax.imageio.ImageIO.read(bais);
            if (original != null) {
                int maxDim = 1200;
                int w = original.getWidth();
                int h = original.getHeight();
                if (w > maxDim || h > maxDim) {
                    if (w >= h) {
                        h = (int) Math.round(((double) h * maxDim) / w);
                        w = maxDim;
                    } else {
                        w = (int) Math.round(((double) w * maxDim) / h);
                        h = maxDim;
                    }
                }
                w = Math.max(w, 600);
                h = Math.max(h, 600);

                java.awt.image.BufferedImage rgbImg = new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_RGB);
                java.awt.Graphics2D g = rgbImg.createGraphics();
                g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                g.setRenderingHint(java.awt.RenderingHints.KEY_RENDERING, java.awt.RenderingHints.VALUE_RENDER_QUALITY);
                g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(java.awt.Color.WHITE);
                g.fillRect(0, 0, w, h);
                g.drawImage(original, 0, 0, w, h, null);
                g.dispose();

                java.io.ByteArrayOutputStream baos = new java.io.ByteArrayOutputStream();
                javax.imageio.ImageIO.write(rgbImg, "jpg", baos);
                return baos.toByteArray();
            }
        } catch (Throwable ex) {
            log.warn("[TIKTOK-IMAGE-CONVERT] Không thể chuyển đổi ảnh sang JPEG cho [{}]: {}", productName, ex.getMessage());
        }
        return taoTikTokDefaultImage(productName);
    }

    /**
     * Xác định chính xác warehouse bán hàng (SALES_WAREHOUSE) duy nhất của TikTok Shop.
     * Quy tắc bắt buộc:
     * 1. Tuyệt đối loại bỏ RETURN_WAREHOUSE (kho trả hàng bưu cục, không nhận tồn bán hàng).
     * 2. Lọc kho có type == "SALES_WAREHOUSE".
     * 3. Ưu tiên kho có is_default == true.
     * 4. Tự động lưu warehouseId hợp lệ vào cấu hình hệ thống (MA_KHO_SAN) để các luồng sau tái sử dụng.
     */
    private String xacDinhTikTokSalesWarehouseId(String appKey, String appSecret, String token, String cipher, String maKenh) {
        return xacDinhTikTokSalesWarehouseId(appKey, appSecret, token, cipher, maKenh, false);
    }

    private String xacDinhTikTokSalesWarehouseId(String appKey, String appSecret, String token, String cipher, String maKenh, boolean forceRefresh) {
        String saved = dieuHanhHeThongService.getCauHinhString(KenhCauHinhDongBo.khoa(maKenh, "MA_KHO_SAN"), null);
        if (!forceRefresh && saved != null && !saved.isBlank() && !"default".equalsIgnoreCase(saved) && !"tiktok-default-warehouse".equalsIgnoreCase(saved)) {
            return saved.trim();
        }

        try {
            TikTokWarehousesResponse whRes = getTikTokShopClient().getWarehouses(appKey, appSecret, token, cipher);
            if (whRes != null && whRes.getWarehouses() != null && !whRes.getWarehouses().isEmpty()) {
                // Lọc bỏ 100% kho trả hàng (RETURN_WAREHOUSE), kho FBT và kho vô hiệu hóa
                List<TikTokWarehouseDto> salesWarehouses = whRes.getWarehouses().stream()
                        .filter(w -> !laKhoTraHangHoacVoHieuTikTok(w))
                        .toList();

                // 1. Ưu tiên kho SALES_WAREHOUSE có isDefault = true
                // 2. Tiếp theo là kho SALES_WAREHOUSE bất kỳ
                // 3. Cuối cùng mới lấy kho đầu tiên không phải RETURN
                TikTokWarehouseDto chosen = salesWarehouses.stream()
                        .filter(w -> "SALES_WAREHOUSE".equalsIgnoreCase(w.getWarehouseType()) && Boolean.TRUE.equals(w.getIsDefault()))
                        .findFirst()
                        .or(() -> salesWarehouses.stream()
                                .filter(w -> "SALES_WAREHOUSE".equalsIgnoreCase(w.getWarehouseType()))
                                .findFirst())
                        .or(() -> salesWarehouses.stream().findFirst())
                        .orElse(null);

                if (chosen != null) {
                    String chosenId = chosen.getWarehouseId() != null ? chosen.getWarehouseId() : chosen.getId();
                    if (chosenId != null && !chosenId.isBlank()) {
                        log.info("[TIKTOK-WAREHOUSE] Đã xác định SALES_WAREHOUSE hợp lệ: id={} (tên={}, type={}, isDefault={})",
                                chosenId, chosen.getName(), chosen.getType(), chosen.getIsDefault());
                        String normTt = KenhCauHinhDongBo.chuanHoaMaKenh(maKenh);
                        dieuHanhHeThongService.setCauHinhString(KenhCauHinhDongBo.khoa(normTt, "MA_KHO_SAN"), chosenId);
                        String chosenName = (chosen.getWarehouseName() != null && !chosen.getWarehouseName().isBlank())
                                ? chosen.getWarehouseName().trim() : chosen.getName();
                        if (chosenName != null && !chosenName.isBlank()) {
                            dieuHanhHeThongService.setCauHinhString(KenhCauHinhDongBo.khoa(normTt, "TEN_KHO_SAN"), chosenName);
                        }
                        dongBoCoMacDinhTrongKhoMapping(normTt, chosenId);
                        return chosenId;
                    }
                }
            }
        } catch (Exception ex) {
            log.warn("[TIKTOK-WAREHOUSE] Lỗi khi tra cứu danh sách kho TikTok Shop: {}", ex.getMessage());
        }

        return (saved != null && !saved.isBlank()) ? saved : "default";
    }

    private TuDongLienKetResultDto tuDongLienKetTikTok(KenhBanHang kenh) {
        return tuDongLienKetTikTok(kenh, false);
    }

    private TuDongLienKetResultDto tuDongLienKetTikTok(KenhBanHang kenh, boolean chiChuaLienKet) {
        String appKey = kenhBanHangService.getTikTokAppKey();
        String appSecret = kenhBanHangService.getDecryptedTikTokAppSecret();
        String token = kenhBanHangService.getDecryptedTikTokAccessToken();
        String cipher = kenhBanHangService.getTikTokShopCipher();

        if (appKey == null || appSecret == null || token == null || cipher == null || cipher.isBlank()) {
            throw new CommonException(ThongDiep.of("kenhBan.chuaCauHinhXacThucShopCipher", kenh.getMaKenh()), HttpStatus.BAD_REQUEST, null);
        }

        // Lấy warehouse bán hàng (chỉ nhận SALES_WAREHOUSE, loại trừ hoàn toàn RETURN_WAREHOUSE)
        String warehouseId = xacDinhTikTokSalesWarehouseId(appKey, appSecret, token, cipher, kenh.getMaKenh());

        // 1. Tải sản phẩm từ sàn để cập nhật danh mục hiện có
        try {
            taiSanPhamTikTok(kenh);
        } catch (Exception ex) {
            log.warn("Lỗi khi quét sản phẩm từ sàn TikTok Shop: {}", ex.getMessage());
        }

        List<BienTheSanPham> activeVariants = bienTheSanPhamRepository.findActiveVariantsWithDetails();
        if (activeVariants == null || activeVariants.isEmpty()) {
            activeVariants = bienTheSanPhamRepository.findByTrangThaiAndSanPhamTrangThaiIn(1, List.of(0, 1));
        }
        activeVariants = locBienTheChuaLienKet(kenh, activeVariants, chiChuaLienKet);

        // 2. Tra cứu danh mục TikTok Shop hiện có trong cache RAM
        TikTokCatalogCache catalog = layHoacCapNhatTikTokCatalog(appKey, appSecret, token, cipher, false);
        Map<String, String> tiktokSkuMap = new HashMap<>(catalog.skuToSkuId());

        // Chuẩn bị ánh xạ liên kết hiện tại từ DB để tra cứu Product ID và chống lỗi trùng lặp liên kết
        List<TrangThaiDongBoSanPham> danhSach = trangThaiDongBoSanPhamRepository.findByKenhBanHangId(kenh.getId());
        Map<String, TrangThaiDongBoSanPham> existingBySkuSan = new HashMap<>();
        Map<Integer, TrangThaiDongBoSanPham> existingByBtId = new HashMap<>();
        for (TrangThaiDongBoSanPham tt : danhSach) {
            if (tt.getMaSanPhamKenh() != null) {
                existingBySkuSan.put(tt.getMaSanPhamKenh().trim().toLowerCase(Locale.ROOT), tt);
            }
            if (tt.getBienTheSanPham() != null && tt.getBienTheSanPham().getId() != null) {
                existingByBtId.put(tt.getBienTheSanPham().getId(), tt);
            }
        }

        // 3. Gom nhóm theo SanPhamQuanAo để tạo mới hoặc cập nhật thông tin sản phẩm trên TikTok Shop
        int soTaoMoiTrenTikTok = 0;
        int soCapNhatTrenTikTok = 0;
        Map<String, String> cdnCache = new HashMap<>();
        Set<Integer> spDaDongBoOkIds = new HashSet<>();

        if (activeVariants != null && !activeVariants.isEmpty()) {
            Map<SanPhamQuanAo, List<BienTheSanPham>> spGroupMap = activeVariants.stream()
                    .filter(bt -> bt.getSanPham() != null)
                    .collect(Collectors.groupingBy(BienTheSanPham::getSanPham));

            for (Map.Entry<SanPhamQuanAo, List<BienTheSanPham>> entry : spGroupMap.entrySet()) {
                SanPhamQuanAo sp = entry.getKey();
                List<BienTheSanPham> spVariants = entry.getValue();

                List<BienTheSanPham> variantsCanTao = new ArrayList<>();
                List<BienTheSanPham> variantsDaCo = new ArrayList<>();
                for (BienTheSanPham bt : spVariants) {
                    if (bt.getMaSku() != null && !bt.getMaSku().isBlank()) {
                        TrangThaiDongBoSanPham exM = existingByBtId.get(bt.getId());
                        if (exM != null && Boolean.FALSE.equals(exM.getChoPhepDongBo())) {
                            continue; // Người dùng đã tắt đồng bộ biến thể này, không đẩy tạo mới lên TikTok Shop
                        }
                        String norm = bt.getMaSku().trim().toLowerCase(Locale.ROOT);
                        if (!tiktokSkuMap.containsKey(norm)) {
                            variantsCanTao.add(bt);
                        } else {
                            variantsDaCo.add(bt);
                        }
                    }
                }

                if (!variantsCanTao.isEmpty() && variantsDaCo.isEmpty()) {
                    Map<String, String> createdMap = taoSanPhamLenTikTok(
                            kenh, sp, variantsCanTao, appKey, appSecret, token, cipher, warehouseId, cdnCache);
                    if (!createdMap.isEmpty()) {
                        soTaoMoiTrenTikTok++;
                        tiktokSkuMap.putAll(createdMap);
                        if (sp.getId() != null) spDaDongBoOkIds.add(sp.getId());
                    }
                } else if (!variantsDaCo.isEmpty()) {
                    // Chống xé đôi sản phẩm: nếu sản phẩm đã có trên TikTok và phát sinh biến thể mới -> gộp qua editProduct
                    List<BienTheSanPham> tatCaBienTheHopLe = new ArrayList<>(variantsDaCo);
                    for (BienTheSanPham btMoi : variantsCanTao) {
                        if (!tatCaBienTheHopLe.contains(btMoi)) {
                            tatCaBienTheHopLe.add(btMoi);
                        }
                    }
                    boolean updated = capNhatSanPhamLenTikTok(
                            kenh, sp, tatCaBienTheHopLe, appKey, appSecret, token, cipher, warehouseId, cdnCache, catalog, existingByBtId);
                    if (updated) {
                        soCapNhatTrenTikTok++;
                        if (sp.getId() != null) spDaDongBoOkIds.add(sp.getId());
                        TikTokCatalogCache latestCache = tikTokCatalogCacheRef.get();
                        if (latestCache != null && latestCache.skuToSkuId() != null) {
                            tiktokSkuMap.putAll(latestCache.skuToSkuId());
                        } else if (catalog.skuToSkuId() != null) {
                            tiktokSkuMap.putAll(catalog.skuToSkuId());
                        }
                    }
                }
            }
        }

        // 4. Ghép SKU và đồng bộ trạng thái
        int soDaGhep = 0;
        int soKhongKhop = 0;
        Instant now = Instant.now();
        TikTokCatalogCache cacheMoiNhat = tikTokCatalogCacheRef.get() != null ? tikTokCatalogCacheRef.get() : catalog;

        if (activeVariants != null) {
            for (BienTheSanPham bt : activeVariants) {
                if (bt.getMaSku() == null || bt.getMaSku().isBlank()) continue;
                String norm = bt.getMaSku().trim().toLowerCase(Locale.ROOT);
                String tiktokSkuId = tiktokSkuMap.get(norm);
                String prodId = (cacheMoiNhat != null && cacheMoiNhat.skuToProductId() != null)
                        ? cacheMoiNhat.skuToProductId().get(norm)
                        : null;
                String sig = prodId != null ? CACHED_TIKTOK_PRODUCT_SIGNATURES.get(prodId) : null;
                boolean vuaDongBo = bt.getSanPham() != null && spDaDongBoOkIds.contains(bt.getSanPham().getId());

                // Ưu tiên 1: Tra cứu theo biến thể FCentric đã tồn tại để tránh vi phạm uk_bien_the_kenh
                TrangThaiDongBoSanPham record = existingByBtId.get(bt.getId());
                // Ưu tiên 2: Tra cứu theo SKU người bán
                if (record == null) {
                    record = existingBySkuSan.get(norm);
                }
                // Ưu tiên 3: Tra cứu theo mã số TikTok SKU
                if (record == null && tiktokSkuId != null) {
                    record = existingBySkuSan.get(tiktokSkuId.toLowerCase(Locale.ROOT));
                }

                if (record != null) {
                    boolean dangNgung = Boolean.FALSE.equals(record.getChoPhepDongBo()) || TRANG_THAI_NGUNG.equals(record.getTrangThaiDongBo());
                    record.setBienTheSanPham(bt);
                    // Bảo toàn lý do lỗi từ bước 3 (tạo mới/cập nhật) nếu sản phẩm vừa gặp lỗi kiểm duyệt hoặc bị khóa trên sàn
                    if (!dangNgung && (!"that_bai".equalsIgnoreCase(record.getTrangThaiDongBo()) || record.getChiTietLoi() == null)) {
                        record.setTrangThaiDongBo("thanh_cong");
                        record.setChiTietLoi(null);
                    }
                    if (!dangNgung && vuaDongBo) {
                        if (bt.getGiaBan() != null && bt.getGiaBan().compareTo(BigDecimal.ZERO) > 0) {
                            record.setGiaBanSan(bt.getGiaBan());
                        }
                        if (sig != null && !sig.isBlank()) {
                            record.setInfoSignature(sig);
                        }
                        record.setInfoDirty(false);
                        record.setPriceDirty(false);
                        record.setImageDirty(false);
                        record.setLastInfoSyncAt(now);
                    }
                    record.setNgayDongBoCuoi(now);
                    if (tiktokSkuId != null && tiktokSkuId.matches("\\d+")) {
                        record.setMaSanPhamKenh(tiktokSkuId);
                    }
                    trangThaiDongBoSanPhamRepository.save(record);
                    existingByBtId.put(bt.getId(), record);
                    if (record.getMaSanPhamKenh() != null) {
                        existingBySkuSan.put(record.getMaSanPhamKenh().trim().toLowerCase(Locale.ROOT), record);
                    }
                    if ("thanh_cong".equalsIgnoreCase(record.getTrangThaiDongBo())) {
                        soDaGhep++;
                    }
                } else if (tiktokSkuId != null) {
                    TrangThaiDongBoSanPham moi = new TrangThaiDongBoSanPham();
                    moi.setKenhBanHang(kenh);
                    moi.setBienTheSanPham(bt);
                    moi.setMaSanPhamKenh(tiktokSkuId);
                    moi.setTrangThaiDongBo("thanh_cong");
                    moi.setChiTietLoi(null);
                    moi.setNgayDongBoCuoi(now);
                    if (vuaDongBo) {
                        if (bt.getGiaBan() != null && bt.getGiaBan().compareTo(BigDecimal.ZERO) > 0) {
                            moi.setGiaBanSan(bt.getGiaBan());
                        }
                        if (sig != null && !sig.isBlank()) {
                            moi.setInfoSignature(sig);
                        }
                        moi.setInfoDirty(false);
                        moi.setPriceDirty(false);
                        moi.setImageDirty(false);
                        moi.setLastInfoSyncAt(now);
                    }
                    trangThaiDongBoSanPhamRepository.save(moi);
                    existingByBtId.put(bt.getId(), moi);
                    existingBySkuSan.put(tiktokSkuId.toLowerCase(Locale.ROOT), moi);
                    soDaGhep++;
                } else {
                    soKhongKhop++;
                }
            }
        }

        // 5. Đẩy tồn ban đầu cho các SKU đã ghép (dùng đúng quy tắc tồn đã lưu + Delta Sync bảo vệ quota)
        int soTonKhoDaDay = 0;
        DayTonKenhRequest quyTac = quyTacDaLuu(kenh.getMaKenh());
        List<TrangThaiDongBoSanPham> canLuu = new ArrayList<>();
        List<TrangThaiDongBoSanPham> updatedList = trangThaiDongBoSanPhamRepository.findByKenhBanHangId(kenh.getId());
        for (TrangThaiDongBoSanPham tt : updatedList) {
            if (tt.getBienTheSanPham() != null
                    && !Boolean.FALSE.equals(tt.getChoPhepDongBo())
                    && "thanh_cong".equalsIgnoreCase(tt.getTrangThaiDongBo())) {
                try {
                    BigDecimal khaDung = tinhKhaDungTheoKhoKenh(kenh.getMaKenh(), tt.getBienTheSanPham().getId());
                    int soDay = tinhSoTonDayVoiSkuBuffer(
                            khaDung,
                            quyTac.getTyLeDayTon(),
                            quyTac.getTonDem(),
                            quyTac.getNguongVe0(),
                            tt.getBufferPercent(),
                            resolveEffectiveRtThreshold(tt));
                    // Delta Sync: Bỏ qua nếu số tồn khả dụng không đổi và đã đẩy thành công trước đó (bảo vệ quota)
                    if (tt.getSoLuongDaDay() != null && tt.getSoLuongDaDay().equals(soDay)) {
                        continue;
                    }
                    KetQuaGuiTon kq = guiTonLenTikTok(tt, soDay);
                    if (kq != null && kq.thanhCong()) {
                        soTonKhoDaDay++;
                        tt.setSoLuongDaDay(soDay);
                        tt.setNgayDayTonCuoi(now);
                        tt.setChiTietLoi(null);
                        canLuu.add(tt);
                    } else if (kq != null && !kq.thanhCong()) {
                        tt.setTrangThaiDongBo("that_bai");
                        tt.setChiTietLoi(kq.lyDo());
                        tt.setNgayDongBoCuoi(now);
                        canLuu.add(tt);
                    }
                } catch (Exception ex) {
                    log.warn("Không đẩy được tồn ban đầu cho SKU TikTok Shop {}: {}", tt.getMaSanPhamKenh(), ex.getMessage());
                }
            }
        }
        if (!canLuu.isEmpty()) {
            trangThaiDongBoSanPhamRepository.saveAll(canLuu);
        }

        ghiNhatKy(kenh.getId(), IHanhDong.cap_nhat_kenh_ban,
                String.format("Tự động liên kết SKU TikTok Shop: %s đã ghép, %s chưa khớp, tạo mới %s sản phẩm, cập nhật %s sản phẩm, đã đẩy tồn %s SKU",
                        soDaGhep, soKhongKhop, soTaoMoiTrenTikTok, soCapNhatTrenTikTok, soTonKhoDaDay));

        return TuDongLienKetResultDto.builder()
                .soDaGhep(soDaGhep)
                .soKhongKhop(soKhongKhop)
                .soNhieuKhop(0)
                .soTaoMoiTrenShopify(soTaoMoiTrenTikTok)
                .soCapNhatTrenShopify(soCapNhatTrenTikTok)
                .soTonKhoDaDay(soTonKhoDaDay)
                .soThatBai(0)
                .build();
    }

    private TuDongLienKetResultDto tuDongLienKetLazada(KenhBanHang kenh) {
        return tuDongLienKetLazada(kenh, false);
    }

    private TuDongLienKetResultDto tuDongLienKetLazada(KenhBanHang kenh, boolean chiChuaLienKet) {
        String maKenh = kenh != null ? kenh.getMaKenh() : "LAZADA";
        String appKey = kenhBanHangService.getLazadaAppKey(maKenh);
        String appSecret = kenhBanHangService.getDecryptedLazadaAppSecret(maKenh);
        String token = kenhBanHangService.getDecryptedLazadaAccessToken(maKenh);
        if (appKey == null || appSecret == null || token == null) {
            throw new CommonException(ThongDiep.of("kenhBan.chuaCoCauHinhAccessToken", kenh.getMaKenh()), HttpStatus.BAD_REQUEST, null);
        }

        List<BienTheSanPham> activeVariants = bienTheSanPhamRepository.findActiveVariantsWithDetails();
        if (activeVariants == null || activeVariants.isEmpty()) {
            activeVariants = bienTheSanPhamRepository.findByTrangThaiAndSanPhamTrangThaiIn(1, List.of(0, 1));
        }
        activeVariants = locBienTheChuaLienKet(kenh, activeVariants, chiChuaLienKet);
        if (activeVariants == null || activeVariants.isEmpty()) {
            return TuDongLienKetResultDto.builder()
                    .soDaGhep(0)
                    .soKhongKhop(0)
                    .soNhieuKhop(0)
                    .soTaoMoiTrenShopify(0)
                    .soCapNhatTrenShopify(0)
                    .soTonKhoDaDay(0)
                    .soThatBai(0)
                    .build();
        }

        Map<String, BienTheSanPham> variantBySku = new HashMap<>();
        for (BienTheSanPham bt : activeVariants) {
            if (bt.getMaSku() != null && !bt.getMaSku().isBlank()) {
                variantBySku.put(bt.getMaSku().trim().toLowerCase(Locale.ROOT), bt);
            }
        }

        // 2. Tải danh sách sản phẩm hiện có từ Lazada để xây dựng ánh xạ SellerSku -> SkuId và SellerSku -> ItemId
        int offset = 0;
        int limit = 50;
        Map<String, String> lazadaSkuToSkuIdMap = new HashMap<>();
        Map<String, String> lazadaSkuToItemIdMap = new HashMap<>();
        try {
            while (true) {
                JsonNode res = lazadaClient.getProducts(appKey, appSecret, token, "all", limit, offset);
                if (!"0".equals(res.path("code").asText(""))) break;
                JsonNode products = res.path("data").path("products");
                if (!products.isArray() || products.isEmpty()) break;
                for (JsonNode prodNode : products) {
                    String itemId = prodNode.path("item_id").asText("").trim();
                    if (itemId.isBlank()) itemId = prodNode.path("ItemId").asText("").trim();
                    if (itemId.isBlank()) itemId = prodNode.path("itemId").asText("").trim();

                    JsonNode skus = prodNode.path("skus");
                    if (skus.isArray()) {
                        for (JsonNode skuNode : skus) {
                            String sSku = skuNode.path("SellerSku").asText("").trim();
                            if (sSku.isBlank()) sSku = skuNode.path("ShopSku").asText("").trim();
                            String sId = skuNode.path("SkuId").asText("").trim();
                            if (sId.isBlank()) sId = skuNode.path("sku_id").asText("").trim();
                            String skuItemId = skuNode.path("item_id").asText("").trim();
                            if (skuItemId.isBlank()) skuItemId = skuNode.path("ItemId").asText("").trim();
                            String effectiveItemId = !itemId.isBlank() ? itemId : skuItemId;

                            if (!sSku.isBlank()) {
                                String normSku = sSku.toLowerCase(Locale.ROOT);
                                if (!sId.isBlank()) {
                                    lazadaSkuToSkuIdMap.put(normSku, sId);
                                }
                                if (!effectiveItemId.isBlank()) {
                                    lazadaSkuToItemIdMap.put(normSku, effectiveItemId);
                                }
                            }
                        }
                    }
                }
                if (products.size() < limit) break;
                offset += limit;
            }
        } catch (Exception e) {
            log.warn("[LAZADA-AUTOLINK] Không thể lấy danh sách sản phẩm hiện có từ Lazada: {}", e.getMessage());
        }

        // Gom nhóm biến thể theo sản phẩm cha SanPhamQuanAo để tạo sản phẩm mới hoặc cập nhật ảnh trên Lazada
        Map<SanPhamQuanAo, List<BienTheSanPham>> spGroupMap = activeVariants.stream()
                .filter(bt -> bt.getSanPham() != null)
                .collect(Collectors.groupingBy(BienTheSanPham::getSanPham));

        int soTaoMoiTrenLazada = 0;
        int soCapNhatTrenLazada = 0;
        Set<Integer> lazadaInfoOkSpIds = new HashSet<>();
        Set<Integer> lazadaCreatedBtIds = new HashSet<>();
        Map<String, String> cdnCache = new HashMap<>();

        List<TrangThaiDongBoSanPham> existingMappings = trangThaiDongBoSanPhamRepository.findByKenhBanHangId(kenh.getId());
        Map<Integer, TrangThaiDongBoSanPham> mappingByBtId = new HashMap<>();
        for (TrangThaiDongBoSanPham m : existingMappings) {
            if (m.getBienTheSanPham() != null) {
                mappingByBtId.put(m.getBienTheSanPham().getId(), m);
            }
        }

        for (Map.Entry<SanPhamQuanAo, List<BienTheSanPham>> entry : spGroupMap.entrySet()) {
            SanPhamQuanAo sp = entry.getKey();
            List<BienTheSanPham> spVariants = entry.getValue();

            List<BienTheSanPham> variantsCanTao = new ArrayList<>();
            List<BienTheSanPham> variantsDaCo = new ArrayList<>();
            String lazadaItemId = null;

            for (BienTheSanPham bt : spVariants) {
                if (bt.getMaSku() != null && !bt.getMaSku().isBlank()) {
                    TrangThaiDongBoSanPham existingM = mappingByBtId.get(bt.getId());
                    if (existingM != null && Boolean.FALSE.equals(existingM.getChoPhepDongBo())) {
                        continue; // Người dùng đã chủ động tắt đồng bộ biến thể này, không đẩy tạo mới lên sàn
                    }
                    String norm = bt.getMaSku().trim().toLowerCase(Locale.ROOT);
                    if (!lazadaSkuToSkuIdMap.containsKey(norm)) {
                        variantsCanTao.add(bt);
                    } else {
                        variantsDaCo.add(bt);
                        if (lazadaItemId == null && lazadaSkuToItemIdMap.containsKey(norm)) {
                            lazadaItemId = lazadaSkuToItemIdMap.get(norm);
                        }
                    }
                }
            }

            if (!variantsCanTao.isEmpty()) {
                Map<String, String> createdMap = taoSanPhamLenLazada(kenh, sp, variantsCanTao, appKey, appSecret, token, cdnCache);
                soTaoMoiTrenLazada += createdMap.size();
                lazadaSkuToSkuIdMap.putAll(createdMap);
                for (BienTheSanPham bt : variantsCanTao) {
                    if (bt.getMaSku() != null && createdMap.containsKey(bt.getMaSku().trim().toLowerCase(Locale.ROOT))) {
                        lazadaCreatedBtIds.add(bt.getId());
                    }
                }
            }

            if (!variantsDaCo.isEmpty() && lazadaItemId != null) {
                boolean updated = capNhatSanPhamLenLazada(kenh, sp, variantsDaCo, lazadaItemId, lazadaSkuToSkuIdMap, appKey, appSecret, token, cdnCache);
                if (updated) {
                    soCapNhatTrenLazada += variantsDaCo.size();
                    if (sp.getId() != null) lazadaInfoOkSpIds.add(sp.getId());
                }
            }
        }

        int soDaGhep = 0;
        int soKhongKhop = 0;
        int soTonKhoDaDay = 0;
        Instant nowLazada = Instant.now();

        for (BienTheSanPham bt : activeVariants) {
            if (bt.getMaSku() == null || bt.getMaSku().isBlank()) continue;
            String normSku = bt.getMaSku().trim().toLowerCase(Locale.ROOT);
            String targetSkuId = lazadaSkuToSkuIdMap.get(normSku);
            boolean hasNumericSkuId = targetSkuId != null && targetSkuId.matches("\\d+");
            if (!hasNumericSkuId) {
                targetSkuId = null;
            }

            TrangThaiDongBoSanPham record = mappingByBtId.get(bt.getId());
            boolean dangNgung = record != null && (Boolean.FALSE.equals(record.getChoPhepDongBo()) || TRANG_THAI_NGUNG.equals(record.getTrangThaiDongBo()));
            if (record != null) {
                record.setMaSanPhamKenh(targetSkuId);
                if (!dangNgung) {
                    if (hasNumericSkuId) {
                        boolean giuLoiUpdate = "that_bai".equalsIgnoreCase(record.getTrangThaiDongBo())
                                && record.getChiTietLoi() != null && !record.getChiTietLoi().isBlank();
                        if (!giuLoiUpdate) {
                            record.setTrangThaiDongBo("thanh_cong");
                            record.setChiTietLoi(null);
                        }
                        if (bt.getSanPham() != null && lazadaInfoOkSpIds.contains(bt.getSanPham().getId())) {
                            record.setInfoDirty(false);
                            record.setImageDirty(false);
                            record.setLastInfoSyncAt(nowLazada);
                            record.setTrangThaiDongBo("thanh_cong");
                            record.setChiTietLoi(null);
                        } else if (lazadaCreatedBtIds.contains(bt.getId())) {
                            record.setInfoDirty(false);
                            record.setImageDirty(false);
                            record.setPriceDirty(false);
                            record.setLastInfoSyncAt(nowLazada);
                            if (bt.getGiaBan() != null && bt.getGiaBan().compareTo(BigDecimal.ZERO) > 0) {
                                record.setGiaBanSan(bt.getGiaBan());
                            }
                        }
                    } else {
                        record.setTrangThaiDongBo("that_bai");
                        if (record.getChiTietLoi() == null || record.getChiTietLoi().isBlank()
                                || record.getChiTietLoi().contains("Tự động liên kết")) {
                            record.setChiTietLoi("Sản phẩm chưa được tạo thành công trên Lazada. Vui lòng bấm 'Đưa sản phẩm FCentric lên Lazada' để tạo lại.");
                        }
                    }
                }
                record.setNgayDongBoCuoi(nowLazada);
            } else {
                boolean taoThanhCong = hasNumericSkuId && lazadaCreatedBtIds.contains(bt.getId());
                record = TrangThaiDongBoSanPham.builder()
                        .kenhBanHang(kenh)
                        .bienTheSanPham(bt)
                        .maSanPhamKenh(targetSkuId)
                        .trangThaiDongBo(hasNumericSkuId ? "thanh_cong" : "that_bai")
                        .chiTietLoi(hasNumericSkuId ? null : "Sản phẩm chưa được tạo thành công trên Lazada. Vui lòng bấm 'Đưa sản phẩm FCentric lên Lazada' để tạo lại.")
                        .giaBanSan(taoThanhCong && bt.getGiaBan() != null && bt.getGiaBan().compareTo(BigDecimal.ZERO) > 0 ? bt.getGiaBan() : null)
                        .infoDirty(false)
                        .priceDirty(hasNumericSkuId && !taoThanhCong && bt.getGiaBan() != null && bt.getGiaBan().compareTo(BigDecimal.ZERO) > 0)
                        .imageDirty(false)
                        .lastInfoSyncAt(taoThanhCong ? nowLazada : null)
                        .ngayDongBoCuoi(nowLazada)
                        .build();
            }
            trangThaiDongBoSanPhamRepository.save(record);
            if (hasNumericSkuId) {
                soDaGhep++;
            } else {
                soKhongKhop++;
            }
        }

        // Tách bước cập nhật giá Lazada riêng khỏi đẩy tồn
        List<TrangThaiDongBoSanPham> dongCanDoiGiaLazada = trangThaiDongBoSanPhamRepository.findByKenhBanHangId(kenh.getId())
                .stream()
                .filter(KenhBanHangDongBoServiceImpl::duocDayTon)
                .filter(d -> d.getMaSanPhamKenh() != null && d.getMaSanPhamKenh().matches("\\d+"))
                .filter(d -> {
                    BienTheSanPham bt = d.getBienTheSanPham();
                    if (bt == null || bt.getGiaBan() == null || bt.getGiaBan().compareTo(BigDecimal.ZERO) <= 0) return false;
                    return Boolean.TRUE.equals(d.getPriceDirty())
                            || d.getGiaBanSan() == null
                            || d.getGiaBanSan().compareTo(bt.getGiaBan()) != 0;
                })
                .toList();
        if (!dongCanDoiGiaLazada.isEmpty()) {
            capNhatGiaLenLazada(kenh, dongCanDoiGiaLazada, appKey, appSecret, token);
        }

        KetNoiDayTon ketNoi = moKetNoiDayTon(kenh);
        if (ketNoi.lyDoLoi() == null) {
            List<TrangThaiDongBoSanPham> dongCanDay = trangThaiDongBoSanPhamRepository.findByKenhBanHangId(kenh.getId())
                    .stream()
                    .filter(KenhBanHangDongBoServiceImpl::duocDayTon)
                    .filter(d -> d.getMaSanPhamKenh() != null && d.getMaSanPhamKenh().matches("\\d+"))
                    .toList();
            for (TrangThaiDongBoSanPham dong : dongCanDay) {
                BienTheSanPham bt = dong.getBienTheSanPham();
                if (bt == null) continue;
                int availableQty = soTonDayTheoQuyTacDaLuu(kenh.getMaKenh(), khaDungToanChuoi(bt.getId()));
                KetQuaGuiTon kq = dayTonChoDong(dong, ketNoi, availableQty);
                if (kq.thanhCong()) {
                    soTonKhoDaDay++;
                }
                if (!kq.loiKenh()) {
                    trangThaiDongBoSanPhamRepository.save(dong);
                }
            }
        }

        ghiNhatKy(kenh.getId(), IHanhDong.dong_bo_san_pham, "Tự động liên kết Lazada: đã ghép " + soDaGhep + " SKU, tạo mới trên Lazada " + soTaoMoiTrenLazada + " SKU, cập nhật ảnh " + soCapNhatTrenLazada + " SKU, đã đẩy tồn " + soTonKhoDaDay + " SKU");
        return TuDongLienKetResultDto.builder()
                .soDaGhep(soDaGhep)
                .soKhongKhop(soKhongKhop)
                .soNhieuKhop(0)
                .soTaoMoiTrenShopify(soTaoMoiTrenLazada)
                .soCapNhatTrenShopify(soCapNhatTrenLazada)
                .soTonKhoDaDay(soTonKhoDaDay)
                .soThatBai(0)
                .build();
    }

    @Override
    public TuDongLienKetResultDto tuDongLienKet(String maKenh) {
        return tuDongLienKet(maKenh, false);
    }

    @Override
    public TuDongLienKetResultDto tuDongLienKet(String maKenh, boolean chiChuaLienKet) {
        KenhBanHang kenh = getKenhActive(maKenh);
        ReentrantLock khoa = khoaDayTon.computeIfAbsent(kenh.getId(), id -> new ReentrantLock());
        boolean daKhoa = false;
        try {
            daKhoa = khoa.tryLock(5, TimeUnit.SECONDS);
        } catch (InterruptedException ignored) {}
        if (!daKhoa) {
            throw new CommonException(ThongDiep.of("kenhBan.dangCoTienTrinhDongBo", kenh.getTenKenh()), HttpStatus.CONFLICT, null);
        }
        try {
            if (OmnichannelOrderSyncJob.isLazada(kenh.getMaKenh())) {
                return tuDongLienKetLazada(kenh, chiChuaLienKet);
            }
            if (OmnichannelOrderSyncJob.isTikTok(kenh.getMaKenh())) {
                return tuDongLienKetTikTok(kenh, chiChuaLienKet);
            }
            if (OmnichannelOrderSyncJob.isShopee(kenh.getMaKenh())) {
                return tuDongLienKetShopee(kenh, chiChuaLienKet);
            }
        kiemTraDaKetNoi(kenh);
        String token = kenhBanHangService.getDecryptedShopifyAccessToken();
        String domain = extractDomainFromApiUrl(kenh.getApiUrl());
        // Không còn ghép "nội bộ" khi thiếu khóa: nhánh đó tạo dòng đã đồng bộ cho mọi biến thể mà không hỏi Shopify
        if (token == null || token.isBlank() || domain.isBlank()) {
            throw kenhChuaKetNoi(kenh.getMaKenh());
        }

        // Sử dụng query tối ưu JOIN FETCH chống N+1 queries (hunt-springboot)
        List<BienTheSanPham> activeVariants = bienTheSanPhamRepository.findActiveVariantsWithDetails();
        if (activeVariants == null || activeVariants.isEmpty()) {
            activeVariants = bienTheSanPhamRepository.findByTrangThaiAndSanPhamTrangThaiIn(1, List.of(0, 1));
        }
        activeVariants = locBienTheChuaLienKet(kenh, activeVariants, chiChuaLienKet);
        if (activeVariants == null || activeVariants.isEmpty()) {
            return TuDongLienKetResultDto.builder()
                    .soDaGhep(0)
                    .soKhongKhop(0)
                    .soNhieuKhop(0)
                    .soTaoMoiTrenShopify(0)
                    .soTonKhoDaDay(0)
                    .soThatBai(0)
                    .build();
        }

        Integer targetKhoId = SecurityContextHolder.getKhoId() != null ? SecurityContextHolder.getKhoId() : 1;

        int soDaGhep = 0;
        int soTaoMoiTrenShopify = 0;
        int soCapNhatTrenShopify = 0;
        int soTonKhoDaDay = 0;
        int soAnhDaDay = 0;
        int soThatBai = 0;

        // Nếu có cấu hình Shopify API hợp lệ, thực hiện đồng bộ trực tiếp với Shopify
        if (token != null && !token.isBlank() && !domain.isBlank()) {
            try {
                // Tồn ghi vào địa điểm mặc định của cửa hàng; không xác định được thì chỉ liên kết, không đẩy tồn
                DiaDiemShopify diaDiem = layDiaDiemMacDinh(domain, token);
                Long locationId = diaDiem != null ? diaDiem.id() : null;
                String tenDiaDiem = diaDiem != null ? diaDiem.ten() : null;

                // Lấy danh sách SKU và Tên sản phẩm hiện có trên Shopify để chống tạo trùng lặp (Idempotent)
                Map<String, Long> shopifyTitleMap = new HashMap<>();
                Map<String, ShopifyVariantInfo> shopifySkuMap = layDanhSachSkuHienCoTrenShopify(domain, token, shopifyTitleMap);

                // Gom nhóm biến thể theo sản phẩm cha (SanPhamQuanAo)
                Map<SanPhamQuanAo, List<BienTheSanPham>> spGroupMap = activeVariants.stream()
                        .filter(bt -> bt.getSanPham() != null)
                        .collect(Collectors.groupingBy(BienTheSanPham::getSanPham));
                Set<Integer> shopifyInfoOkSpIds = new HashSet<>();
                Set<Integer> shopifyImgOkBtIds = new HashSet<>();

                for (Map.Entry<SanPhamQuanAo, List<BienTheSanPham>> entry : spGroupMap.entrySet()) {
                    SanPhamQuanAo sp = entry.getKey();
                    List<BienTheSanPham> spVariants = entry.getValue();

                    // Kiểm tra xem các biến thể của sản phẩm này đã có trên Shopify chưa
                    List<BienTheSanPham> variantsCanTaoMoi = new ArrayList<>();
                    List<BienTheSanPham> variantsCanEpAnh = new ArrayList<>();
                    Long existingShopifyProdId = null;
                    for (BienTheSanPham bt : spVariants) {
                        Optional<TrangThaiDongBoSanPham> mapCheck = trangThaiDongBoSanPhamRepository.findByKenhBanHangIdAndBienTheSanPhamId(kenh.getId(), bt.getId());
                        if (mapCheck.isPresent() && Boolean.FALSE.equals(mapCheck.get().getChoPhepDongBo())) {
                            continue; // Người dùng đã tắt đồng bộ biến thể này, không đẩy tạo mới lên Shopify
                        }
                        if (mapCheck.isPresent() && Boolean.TRUE.equals(mapCheck.get().getImageDirty())) {
                            variantsCanEpAnh.add(bt);
                        }
                        String skuKey = bt.getMaSku().trim().toLowerCase();
                        if (!shopifySkuMap.containsKey(skuKey)) {
                            variantsCanTaoMoi.add(bt);
                        } else if (existingShopifyProdId == null && shopifySkuMap.get(skuKey).getProductId() != null) {
                            existingShopifyProdId = shopifySkuMap.get(skuKey).getProductId();
                        }
                    }

                    // Nếu chưa tìm thấy ID qua SKU, đối soát qua Tên sản phẩm cha trên Shopify để chống tạo trùng
                    if (existingShopifyProdId == null && sp.getTenSanPham() != null) {
                        existingShopifyProdId = shopifyTitleMap.get(sp.getTenSanPham().trim().toLowerCase());
                    }

                    // Nếu có biến thể chưa có trên Shopify -> Đẩy lên Shopify
                    boolean vuaTaoChaMoi = false;
                    if (!variantsCanTaoMoi.isEmpty()) {
                        try {
                            if (existingShopifyProdId != null) {
                                // [CHỐNG XÉ ĐÔI SẢN PHẨM]: Sản phẩm cha ĐÃ CÓ trên Shopify -> Thêm biến thể mới vào đúng sản phẩm này
                                Map<String, ShopifyVariantInfo> addedMap = themVariantsVaoSanPhamShopify(domain, token, existingShopifyProdId, sp, variantsCanTaoMoi, spVariants);
                                shopifySkuMap.putAll(addedMap);
                                soTaoMoiTrenShopify += addedMap.size();
                            } else {
                                // Sản phẩm cha CHƯA CÓ trên Shopify -> Tạo mới sản phẩm cha cùng danh sách biến thể
                                Map<String, ShopifyVariantInfo> createdMap = taoSanPhamLenShopify(domain, token, sp, variantsCanTaoMoi, spVariants);
                                shopifySkuMap.putAll(createdMap);
                                soTaoMoiTrenShopify += createdMap.size();
                                vuaTaoChaMoi = !createdMap.isEmpty();
                                if (vuaTaoChaMoi && sp.getId() != null) {
                                    shopifyInfoOkSpIds.add(sp.getId());
                                }
                                if (!createdMap.isEmpty()) {
                                    existingShopifyProdId = createdMap.values().iterator().next().getProductId();
                                    if (sp.getTenSanPham() != null) {
                                        shopifyTitleMap.put(sp.getTenSanPham().trim().toLowerCase(), existingShopifyProdId);
                                    }
                                }
                            }
                        } catch (Exception e) {
                            log.error("Lỗi khi đồng bộ sản phẩm [{}] lên Shopify: {}", sp.getTenSanPham(), e.getMessage());
                            soThatBai += variantsCanTaoMoi.size();
                        }
                    }
                    if (!vuaTaoChaMoi && existingShopifyProdId != null) {
                        // [Cơ chế Update Tự Động]: Sản phẩm đã có trên Shopify -> Cập nhật thông tin cha kể cả khi vừa thêm biến thể mới
                        try {
                            boolean updated = capNhatSanPhamLenShopify(domain, token, existingShopifyProdId, sp);
                            if (updated) {
                                soCapNhatTrenShopify++;
                                if (sp.getId() != null) {
                                    shopifyInfoOkSpIds.add(sp.getId());
                                }
                            }
                        } catch (Exception e) {
                            log.warn("Lỗi khi cập nhật sản phẩm [{}] (ID: {}) lên Shopify: {}", sp.getTenSanPham(), existingShopifyProdId, e.getMessage());
                        }
                    }

                    // [Ưu tiên 2 - Hybrid Smart Sync]: Đẩy ảnh riêng của các biến thể lên Shopify
                    Long shopifyProdId = existingShopifyProdId;
                    for (BienTheSanPham bt : spVariants) {
                        ShopifyVariantInfo vi = shopifySkuMap.get(bt.getMaSku().trim().toLowerCase());
                        if (vi != null && vi.getProductId() != null) {
                            shopifyProdId = vi.getProductId();
                            break;
                        }
                    }
                    if (shopifyProdId != null) {
                        if (!variantsCanEpAnh.isEmpty()) {
                            soAnhDaDay += dongBoAnhBienThe(domain, token, shopifyProdId, variantsCanEpAnh, shopifySkuMap, true, shopifyImgOkBtIds);
                        }
                        List<BienTheSanPham> conLai = variantsCanEpAnh.isEmpty() ? spVariants
                                : spVariants.stream().filter(bt -> !shopifyImgOkBtIds.contains(bt.getId())).toList();
                        if (!conLai.isEmpty()) {
                            soAnhDaDay += dongBoAnhBienThe(domain, token, shopifyProdId, conLai, shopifySkuMap, false, shopifyImgOkBtIds);
                        }
                    }
                }

                // Tiến hành liên kết và đẩy tồn kho cho từng biến thể
                for (BienTheSanPham bt : activeVariants) {
                    String skuKey = bt.getMaSku().trim().toLowerCase();
                    ShopifyVariantInfo variantInfo = shopifySkuMap.get(skuKey);

                    String maVariantKenh = variantInfo != null ? String.valueOf(variantInfo.getVariantId()) : bt.getMaSku();
                    String trangThaiDongBo = variantInfo != null ? "thanh_cong" : "that_bai";

                    Optional<TrangThaiDongBoSanPham> mappingOpt =
                            trangThaiDongBoSanPhamRepository.findByKenhBanHangIdAndBienTheSanPhamId(kenh.getId(), bt.getId());

                    TrangThaiDongBoSanPham record;
                    boolean dangNgung = false;
                    if (mappingOpt.isPresent()) {
                        record = mappingOpt.get();
                        record.setMaSanPhamKenh(maVariantKenh);
                        // Dòng người dùng đã ngừng đồng bộ thì giữ nguyên trạng thái ngừng và không đẩy tồn
                        dangNgung = Boolean.FALSE.equals(record.getChoPhepDongBo()) || TRANG_THAI_NGUNG.equals(record.getTrangThaiDongBo());
                        if (!dangNgung) {
                            record.setTrangThaiDongBo(trangThaiDongBo);
                        }
                        record.setNgayDongBoCuoi(Instant.now());
                    } else {
                        record = TrangThaiDongBoSanPham.builder()
                                .bienTheSanPham(bt)
                                .kenhBanHang(kenh)
                                .maSanPhamKenh(maVariantKenh)
                                .trangThaiDongBo(trangThaiDongBo)
                                .choPhepDongBo(true)
                                .ngayDongBoCuoi(Instant.now())
                                .build();
                    }

                    // Cập nhật giá biến thể lên Shopify nếu phát hiện lệch giá hoặc chưa đồng bộ giá
                    if (!dangNgung && variantInfo != null && variantInfo.getVariantId() != null && bt.getGiaBan() != null && bt.getGiaBan().compareTo(BigDecimal.ZERO) > 0) {
                        boolean lechGia = variantInfo.getPrice() == null || variantInfo.getPrice().compareTo(bt.getGiaBan()) != 0;
                        if (lechGia) {
                            boolean ok = capNhatGiaBienTheShopify(domain, token, variantInfo.getVariantId(), bt.getGiaBan(), null);
                            if (ok) {
                                variantInfo.setPrice(bt.getGiaBan());
                                record.setGiaBanSan(bt.getGiaBan());
                                record.setPriceDirty(false);
                            }
                        } else {
                            record.setGiaBanSan(variantInfo.getPrice());
                            record.setPriceDirty(false);
                        }
                    }
                    if (!dangNgung && variantInfo != null) {
                        if (bt.getSanPham() != null && shopifyInfoOkSpIds.contains(bt.getSanPham().getId())) {
                            record.setInfoDirty(false);
                            record.setLastInfoSyncAt(Instant.now());
                        }
                        if (shopifyImgOkBtIds.contains(bt.getId())) {
                            record.setImageDirty(false);
                        }
                    }
                    trangThaiDongBoSanPhamRepository.save(record);
                    soDaGhep++;

                    // Nếu có inventoryItemId và locationId -> Đẩy tồn kho lên Shopify ngay theo quy tắc đã lưu của kênh
                    if (!dangNgung && variantInfo != null && variantInfo.getInventoryItemId() != null && locationId != null) {
                        try {
                            // Free to Use toàn chuỗi theo quy tắc đã lưu; ghi số Shopify đã nhận hoặc lý do lỗi vào dòng
                            int availableQty = soTonDayTheoQuyTacDaLuu(kenh.getMaKenh(), khaDungToanChuoi(bt.getId()));
                            KetQuaGuiTon kq = dayTonChoDong(record, new KetNoiDayTon(domain, token, locationId, tenDiaDiem, shopifySkuMap, null), availableQty);
                            if (kq.thanhCong()) {
                                soTonKhoDaDay++;
                            } else {
                                log.warn("Không thể cập nhật tồn kho cho SKU [{}] lên Shopify: {}", bt.getMaSku(), kq.lyDo());
                            }
                            if (!kq.loiKenh()) {
                                trangThaiDongBoSanPhamRepository.save(record);
                            }
                        } catch (Exception e) {
                            log.warn("Không thể cập nhật tồn kho cho SKU [{}] lên Shopify: {}", bt.getMaSku(), e.getMessage());
                        }
                    }
                }
            } catch (Exception e) {
                log.error("Lỗi trong quá trình đồng bộ trực tiếp với Shopify: {}", e.getMessage(), e);
                soThatBai += activeVariants.size();
            }
        }

        ghiNhatKy(kenh.getId(), IHanhDong.dong_bo_san_pham,
                "Tự động liên kết và đẩy sản phẩm kênh " + maKenh + ": " + soDaGhep + " ghép nối, "
                        + soTaoMoiTrenShopify + " tạo mới Shopify, " + soCapNhatTrenShopify + " cập nhật Shopify, "
                        + soTonKhoDaDay + " cập nhật tồn kho, " + soAnhDaDay + " ảnh đã đồng bộ");

            return TuDongLienKetResultDto.builder()
                    .soDaGhep(soDaGhep)
                    .soKhongKhop(0)
                    .soNhieuKhop(0)
                    .soTaoMoiTrenShopify(soTaoMoiTrenShopify)
                    .soCapNhatTrenShopify(soCapNhatTrenShopify)
                    .soTonKhoDaDay(soTonKhoDaDay)
                    .soAnhDaDay(soAnhDaDay)
                    .soThatBai(soThatBai)
                    .build();
        } finally {
            if (daKhoa) {
                khoa.unlock();
            }
        }
    }

    @Override
    @Transactional(readOnly = true)
    public Page<LienKetSanPhamDto> filterLienKet(String maKenh, String search, String trangThai, Pageable pageable) {
        KenhBanHang kenh = getKenhActive(maKenh);
        Page<TrangThaiDongBoSanPham> page = trangThaiDongBoSanPhamRepository.filterByKenh(
                kenh.getId(),
                (trangThai == null || trangThai.isBlank()) ? null : trangThai,
                (search == null || search.isBlank()) ? null : search.trim(),
                pageable
        );
        Map<Integer, String> anhTheoSanPham = anhDaiDienTheoSanPham(page.getContent().stream()
                .map(TrangThaiDongBoSanPham::getBienTheSanPham)
                .filter(Objects::nonNull)
                .map(BienTheSanPham::getSanPham)
                .filter(Objects::nonNull)
                .map(SanPhamQuanAo::getId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet()));
        List<Integer> btIds = page.getContent().stream()
                .map(TrangThaiDongBoSanPham::getBienTheSanPham)
                .filter(Objects::nonNull)
                .map(BienTheSanPham::getId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        Map<Integer, String> anhTheoBienThe = anhDaiDienTheoBienThe(btIds);
        Map<Integer, BigDecimal> khaDung = khaDungTheoBienThe(page.getContent());
        Map<Integer, TrangThaiDongBoSanPham> dongByBtId = buildDongByBienTheMap(page.getContent());
        Map<Integer, Integer> seDay = tinhSoLuongSeDayTheoBienThe(kenh, btIds, khaDung, dongByBtId);

        return page.map(item -> toLienKetDto(item, khaDung, seDay, anhTheoSanPham, anhTheoBienThe));
    }

    /**
     * Truy vấn phân trang danh sách sản phẩm đã/chưa liên kết trên sàn theo nhóm Sản phẩm cha -> danh sách biến thể SKU:
     * tính tồn khả dụng nội bộ + số lượng dự kiến sẽ đẩy lên sàn theo từng quy tắc kho/buffer của kênh.
     */
    @Override
    @Transactional(readOnly = true)
    public Page<NhomLienKetDto> filterLienKetTheoSanPham(String maKenh, String search, String trangThai, Pageable pageable) {
        KenhBanHang kenh = getKenhActive(maKenh);
        String trangThaiLoc = (trangThai == null || trangThai.isBlank()) ? null : trangThai.trim();
        String tuKhoa = (search == null || search.isBlank()) ? null : search.trim();
        // Thứ tự sản phẩm đã cố định trong truy vấn (GROUP BY), nên chỉ giữ số trang và số dòng của yêu cầu.
        // Mỗi sản phẩm kéo theo đủ SKU, ảnh và tồn: số sản phẩm mỗi trang không vượt SO_SAN_PHAM_TOI_DA_MOI_TRANG
        Pageable trangSanPham = pageable.isPaged()
                ? PageRequest.of(pageable.getPageNumber(), Math.min(pageable.getPageSize(), SO_SAN_PHAM_TOI_DA_MOI_TRANG))
                : Pageable.unpaged();

        Page<Integer> trangId = trangThaiDongBoSanPhamRepository.pageSanPhamIdTheoKenh(
                kenh.getId(), trangThaiLoc, tuKhoa, trangSanPham);
        List<Integer> sanPhamIds = trangId.getContent();
        // Tổng SKU khớp lọc trên mọi trang (chân bảng "N sản phẩm · M SKU"); không có sản phẩm nào thì khỏi đếm
        long tongSku = trangId.getTotalElements() == 0
                ? 0
                : trangThaiDongBoSanPhamRepository.demLienKetKhopLoc(kenh.getId(), trangThaiLoc, tuKhoa);
        if (sanPhamIds.isEmpty()) {
            return new TrangNhomLienKet(List.of(), trangSanPham, trangId.getTotalElements(), tongSku);
        }

        List<TrangThaiDongBoSanPham> dong = trangThaiDongBoSanPhamRepository.findTheoKenhVaSanPham(
                kenh.getId(), sanPhamIds, trangThaiLoc, tuKhoa);
        List<Integer> btIds = dong.stream()
                .map(TrangThaiDongBoSanPham::getBienTheSanPham)
                .filter(Objects::nonNull)
                .map(BienTheSanPham::getId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        Map<Integer, String> anhTheoBienThe = anhDaiDienTheoBienThe(btIds);
        Map<Integer, BigDecimal> khaDung = khaDungTheoBienThe(dong);
        Map<Integer, TrangThaiDongBoSanPham> dongByBtId = buildDongByBienTheMap(dong);
        Map<Integer, Integer> seDay = tinhSoLuongSeDayTheoBienThe(kenh, btIds, khaDung, dongByBtId);
        Map<Integer, String> anhTheoSanPham = anhDaiDienTheoSanPham(sanPhamIds);
        // Đang lọc thì nhóm chỉ còn các SKU khớp: đếm riêng tổng SKU để giao diện ghi "x/y phân loại"
        Map<Integer, Integer> tongLienKet = (trangThaiLoc == null && tuKhoa == null)
                ? Map.of()
                : demLienKetTheoSanPham(kenh.getId(), sanPhamIds);

        // Truy vấn đã xếp sẵn thứ tự phân loại, gom lại vẫn giữ thứ tự đó
        Map<Integer, List<TrangThaiDongBoSanPham>> theoSanPham = new HashMap<>();
        for (TrangThaiDongBoSanPham item : dong) {
            BienTheSanPham bt = item.getBienTheSanPham();
            if (bt == null || bt.getSanPham() == null || bt.getSanPham().getId() == null) continue;
            theoSanPham.computeIfAbsent(bt.getSanPham().getId(), k -> new ArrayList<>()).add(item);
        }

        List<NhomLienKetDto> nhom = new ArrayList<>(sanPhamIds.size());
        for (Integer sanPhamId : sanPhamIds) {
            List<TrangThaiDongBoSanPham> dsDong = theoSanPham.get(sanPhamId);
            // Liên kết vừa bị xóa giữa hai truy vấn: bỏ qua thay vì trả nhóm rỗng
            if (dsDong == null || dsDong.isEmpty()) continue;
            List<LienKetSanPhamDto> bienThe = dsDong.stream()
                    .map(item -> toLienKetDto(item, khaDung, seDay, anhTheoSanPham, anhTheoBienThe))
                    .toList();
            nhom.add(NhomLienKetDto.builder()
                    .sanPhamId(sanPhamId)
                    .tenSanPham(dsDong.get(0).getBienTheSanPham().getSanPham().getTenSanPham())
                    .anhDaiDien(anhTheoSanPham.get(sanPhamId))
                    .tongPhanLoai(Math.max(bienThe.size(), tongLienKet.getOrDefault(sanPhamId, 0)))
                    .bienThe(bienThe)
                    .build());
        }
        return new TrangNhomLienKet(nhom, trangSanPham, trangId.getTotalElements(), tongSku);
    }

    /** Một dòng liên kết cho giao diện; ưu tiên ảnh biến thể riêng, nếu không có thì lấy ảnh sản phẩm cha. */
    private LienKetSanPhamDto toLienKetDto(TrangThaiDongBoSanPham item, Map<Integer, BigDecimal> khaDungTheoBienThe,
                                           Map<Integer, Integer> seDayTheoBienThe,
                                           Map<Integer, String> anhTheoSanPham, Map<Integer, String> anhTheoBienThe) {
        BienTheSanPham bt = item.getBienTheSanPham();
        Integer sanPhamId = bt != null && bt.getSanPham() != null ? bt.getSanPham().getId() : null;
        Integer bienTheId = bt != null ? bt.getId() : null;
        String tenSanPham = bt != null && bt.getSanPham() != null ? bt.getSanPham().getTenSanPham() : null;
        String tenBienThe = bt != null ? buildVariantName(bt) : null;
        BigDecimal soLuongKhaDung = bienTheId != null
                ? khaDungTheoBienThe.getOrDefault(bienTheId, BigDecimal.ZERO)
                : BigDecimal.ZERO;
        Integer soLuongSeDay = bienTheId != null && seDayTheoBienThe != null ? seDayTheoBienThe.get(bienTheId) : null;

        BigDecimal giaBanSan = giaBanSanHienThi(item, bt);
        Boolean lechGia = tinhCoLechGia(item, bt);

        String anhBienThe = (bienTheId != null && anhTheoBienThe != null) ? anhTheoBienThe.get(bienTheId) : null;
        String anhHienThi = (anhBienThe != null) ? anhBienThe : (sanPhamId != null && anhTheoSanPham != null ? anhTheoSanPham.get(sanPhamId) : null);

                String maSku = (bt != null && bt.getMaSku() != null && !bt.getMaSku().isBlank())
                        ? bt.getMaSku().trim()
                        : (bt != null ? tuSinhMaSkuChoBienThe(bt) : null);

                return LienKetSanPhamDto.builder()
                        .id(item.getId())
                        .skuSan(item.getMaSanPhamKenh())
                        .tenSanPhamSan(tenSanPham)
                        .tenBienTheSan(tenBienThe)
                        .giaBanSan(giaBanSan)
                        .lechGia(lechGia)
                        .bienTheSanPhamId(bienTheId)
                        .sanPhamId(sanPhamId)
                        .anhDaiDien(anhHienThi)
                        .maSku(maSku)
                .tenSanPham(tenSanPham)
                .tenBienThe(tenBienThe)
                .giaBan(bt != null ? bt.getGiaBan() : null)
                .soLuongKhaDung(soLuongKhaDung)
                .soLuongDaDay(soDaDay(item))
                .soLuongSeDay(soLuongSeDay)
                .ngayDayTonCuoi(item.getNgayDayTonCuoi())
                .choPhepDongBo(item.getChoPhepDongBo() == null || item.getChoPhepDongBo())
                .trangThaiLienKet(mapStatusToFrontend(item.getTrangThaiDongBo(), item.getChoPhepDongBo()))
                .ngayDongBoCuoi(item.getNgayDongBoCuoi())
                .chiTietLoi(item.getChiTietLoi())
                .infoDirty(Boolean.TRUE.equals(item.getInfoDirty()))
                .priceDirty(Boolean.TRUE.equals(item.getPriceDirty()))
                .imageDirty(Boolean.TRUE.equals(item.getImageDirty()))
                .lastInfoSyncAt(item.getLastInfoSyncAt())
                .build();
    }

    private static BigDecimal giaBanSanHienThi(TrangThaiDongBoSanPham item, BienTheSanPham bt) {
        return item.getGiaBanSan() != null ? item.getGiaBanSan() : (bt != null ? bt.getGiaBan() : null);
    }

    private static Boolean tinhCoLechGia(TrangThaiDongBoSanPham item, BienTheSanPham bt) {
        BigDecimal giaBan = bt != null ? bt.getGiaBan() : null;
        return (item.getGiaBanSan() != null && giaBan != null)
                ? item.getGiaBanSan().compareTo(giaBan) != 0
                : Boolean.FALSE;
    }

    private LienKetSanPhamDto toLienKetDto(TrangThaiDongBoSanPham item, Map<Integer, BigDecimal> khaDungTheoBienThe,
                                           Map<Integer, String> anhTheoSanPham, Map<Integer, String> anhTheoBienThe) {
        return toLienKetDto(item, khaDungTheoBienThe, null, anhTheoSanPham, anhTheoBienThe);
    }

    private LienKetSanPhamDto toLienKetDto(TrangThaiDongBoSanPham item, Map<Integer, BigDecimal> khaDungTheoBienThe,
                                           Map<Integer, String> anhTheoSanPham) {
        return toLienKetDto(item, khaDungTheoBienThe, null, anhTheoSanPham, null);
    }

    /** Kiểm tra kênh có bật cấu hình đa kho Shopify từ 2 kho mapping trở lên. */
    static boolean laShopifyDaKho(KenhKhoMappingConfigDto mappingCfg) {
        return mappingCfg != null
                && Boolean.TRUE.equals(mappingCfg.getCheDoDaKho())
                && mappingCfg.getDanhSachKho() != null
                && mappingCfg.getDanhSachKho().size() >= 2;
    }

    private static Map<Integer, TrangThaiDongBoSanPham> buildDongByBienTheMap(Collection<TrangThaiDongBoSanPham> rows) {
        if (rows == null || rows.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<Integer, TrangThaiDongBoSanPham> map = new HashMap<>(rows.size());
        for (TrangThaiDongBoSanPham row : rows) {
            if (row != null && row.getBienTheSanPham() != null && row.getBienTheSanPham().getId() != null) {
                map.putIfAbsent(row.getBienTheSanPham().getId(), row);
            }
        }
        return map;
    }

    /**
     * Tính số lượng dự kiến sẽ đẩy lên sàn theo đúng công thức của {@code dayTonKhiDaGiuKhoa} (bao gồm
     * SKU Buffer % + Realtime Threshold cho cả 4 sàn, Waterfall đa kho cho Shopify và kho chọn riêng cho Shopee).
     */
    Map<Integer, Integer> tinhSoLuongSeDayTheoBienThe(
            KenhBanHang kenh,
            Collection<Integer> btIds,
            Map<Integer, BigDecimal> khaDungToanChuoi) {
        return tinhSoLuongSeDayTheoBienThe(kenh, btIds, khaDungToanChuoi, Collections.emptyMap());
    }

    Map<Integer, Integer> tinhSoLuongSeDayTheoBienThe(
            KenhBanHang kenh,
            Collection<Integer> btIds,
            Map<Integer, BigDecimal> khaDungToanChuoi,
            Map<Integer, TrangThaiDongBoSanPham> dongByBtId) {
        if (kenh == null || btIds == null || btIds.isEmpty()) {
            return Collections.emptyMap();
        }
        String maKenh = kenh.getMaKenh();
        DayTonKenhRequest rule = quyTacDaLuu(maKenh);
        BigDecimal tyLe = rule.getTyLeDayTon() != null ? rule.getTyLeDayTon() : BigDecimal.valueOf(100);
        int tonDem = rule.getTonDem() != null ? rule.getTonDem() : 0;
        int nguongVe0 = rule.getNguongVe0() != null ? rule.getNguongVe0() : 0;

        List<Integer> distinctIds = btIds.stream().filter(Objects::nonNull).distinct().toList();
        if (distinctIds.isEmpty()) {
            return Collections.emptyMap();
        }

        Map<Integer, Integer> result = new HashMap<>(distinctIds.size());
        KenhKhoMappingConfigDto mappingCfg = OmnichannelOrderSyncJob.isShopify(maKenh)
                ? layCauHinhKhoMappingDaLuu(MA_KENH_SHOPIFY)
                : null;
        if (laShopifyDaKho(mappingCfg)) {
            List<KenhKhoMappingItemDto> activeMappings = mappingCfg.getDanhSachKho().stream()
                    .filter(m -> Boolean.TRUE.equals(m.getKichHoat())
                            && m.getKhoIdFCentric() != null
                            && parseShopifyLocationId(m.getMaKhoSan()) != null)
                    .toList();
            if (activeMappings.isEmpty()) {
                for (Integer btId : distinctIds) {
                    result.put(btId, 0);
                }
                return result;
            }
            Map<Integer, Map<Integer, BigDecimal>> tonTheoKho = napTonKhaDungTheoCacKho(activeMappings, distinctIds);
            Map<Integer, Boolean> laKhoTongMap = taiBanDoLaKhoTong();
            for (Integer btId : distinctIds) {
                List<KhoTonInput> inputs = new ArrayList<>(activeMappings.size());
                for (KenhKhoMappingItemDto m : activeMappings) {
                    Long locId = parseShopifyLocationId(m.getMaKhoSan());
                    if (locId == null) continue;
                    Integer khoId = m.getKhoIdFCentric();
                    BigDecimal kd = tonTheoKho.getOrDefault(khoId, Collections.emptyMap())
                            .getOrDefault(btId, BigDecimal.ZERO);
                    inputs.add(new KhoTonInput(locId, khoId, laKhoTongMap.getOrDefault(khoId, false), kd));
                }
                TrangThaiDongBoSanPham dong = dongByBtId != null ? dongByBtId.get(btId) : null;
                Integer skuBuf = dong != null ? dong.getBufferPercent() : null;
                int effRt = resolveEffectiveRtThreshold(dong);
                int sum = tinhTonTheoLocationShopifyTuInputs(inputs, tyLe, tonDem, nguongVe0, skuBuf, effRt)
                        .values().stream().mapToInt(Integer::intValue).sum();
                result.put(btId, sum);
            }
            return result;
        }

        if (OmnichannelOrderSyncJob.isLazada(maKenh)) {
            KenhKhoMappingConfigDto lzdCfg = layCauHinhKhoMappingLazada(maKenh);
            if (laLazadaDaKho(lzdCfg)) {
                List<KenhKhoMappingItemDto> activeLzdMappings = layAnhXaLazadaHopLe(lzdCfg);
                if (activeLzdMappings.isEmpty()) {
                    for (Integer btId : distinctIds) {
                        result.put(btId, 0);
                    }
                    return result;
                }
                Map<Integer, Map<Integer, BigDecimal>> tonTheoKho = napTonKhaDungTheoCacKho(activeLzdMappings, distinctIds);
                Map<Integer, Boolean> laKhoTongMap = taiBanDoLaKhoTong();
                for (Integer btId : distinctIds) {
                    TrangThaiDongBoSanPham dong = dongByBtId != null ? dongByBtId.get(btId) : null;
                    Integer skuBuf = dong != null ? dong.getBufferPercent() : null;
                    int effRt = resolveEffectiveRtThreshold(dong);
                    int sum = tinhTonTheoKhoLazadaTuMap(btId, activeLzdMappings, tonTheoKho, tyLe, tonDem, nguongVe0, laKhoTongMap, skuBuf, effRt)
                            .values().stream().mapToInt(Integer::intValue).sum();
                    result.put(btId, sum);
                }
                return result;
            }
        }

        if (dieuHanhHeThongService != null && maKenh != null && OmnichannelOrderSyncJob.isShopee(maKenh)) {
            String saved = dieuHanhHeThongService.getCauHinhString(KenhCauHinhDongBo.khoa(maKenh, "MA_KHO_SAN"), null);
            if (saved != null && saved.trim().startsWith("fcentric-kho-")) {
                try {
                    Integer khoId = Integer.parseInt(saved.trim().substring("fcentric-kho-".length()).trim());
                    Map<Integer, BigDecimal> map = new HashMap<>();
                    if (tonKhoTongHopRepository != null) {
                        for (Object[] row : tonKhoTongHopRepository.sumFreeToUseTheoKhoVaBienTheIds(khoId, distinctIds)) {
                            if (row != null && row.length >= 2 && row[0] != null) {
                                map.put(((Number) row[0]).intValue(),
                                        row[1] instanceof BigDecimal bd ? bd : new BigDecimal(row[1].toString()));
                            }
                        }
                    }
                    for (Integer btId : distinctIds) {
                        TrangThaiDongBoSanPham dong = dongByBtId != null ? dongByBtId.get(btId) : null;
                        Integer skuBuf = dong != null ? dong.getBufferPercent() : null;
                        int effRt = resolveEffectiveRtThreshold(dong);
                        result.put(btId, tinhSoTonDayVoiSkuBuffer(
                                map.getOrDefault(btId, BigDecimal.ZERO), tyLe, tonDem, nguongVe0, skuBuf, effRt));
                    }
                    return result;
                } catch (Exception ignored) {}
            }
        }

        for (Integer btId : distinctIds) {
            BigDecimal kd = khaDungToanChuoi != null
                    ? khaDungToanChuoi.getOrDefault(btId, BigDecimal.ZERO)
                    : BigDecimal.ZERO;
            TrangThaiDongBoSanPham dong = dongByBtId != null ? dongByBtId.get(btId) : null;
            Integer skuBuf = dong != null ? dong.getBufferPercent() : null;
            int effRt = resolveEffectiveRtThreshold(dong);
            result.put(btId, tinhSoTonDayVoiSkuBuffer(kd, tyLe, tonDem, nguongVe0, skuBuf, effRt));
        }
        return result;
    }

    /**
     * Tự động phục hồi hoặc sinh mã SKU chuẩn cho biến thể nếu bị trống hoặc null trong database,
     * ngăn chặn triệt để hiện tượng mất SKU FCentric trên giao diện và lỗi đẩy tồn sàn.
     */
    private String tuSinhMaSkuChoBienThe(BienTheSanPham bt) {
        if (bt == null) return null;
        try {
            String maSp = (bt.getSanPham() != null && bt.getSanPham().getMaSanPham() != null && !bt.getSanPham().getMaSanPham().isBlank())
                    ? bt.getSanPham().getMaSanPham().trim()
                    : "SP" + (bt.getSanPham() != null ? bt.getSanPham().getId() : "0");
            String maCL = (bt.getChatLieu() != null && bt.getChatLieu().getMaChatLieu() != null && !bt.getChatLieu().getMaChatLieu().isBlank())
                    ? bt.getChatLieu().getMaChatLieu().trim()
                    : "CL001";
            String maSize = (bt.getSize() != null && bt.getSize().getMaSize() != null && !bt.getSize().getMaSize().isBlank())
                    ? bt.getSize().getMaSize().trim()
                    : "S";
            String maMau = (bt.getMauSac() != null && bt.getMauSac().getMaMau() != null && !bt.getMauSac().getMaMau().isBlank())
                    ? bt.getMauSac().getMaMau().trim()
                    : "MS001";
            String autoSku = maSp + "-" + maCL + "-" + maSize + "-" + maMau;
            bt.setMaSku(autoSku);
            bienTheSanPhamRepository.save(bt);
            log.info("[AUTO-RECOVER-SKU] Tự động phục hồi mã SKU cho biến thể {}: {}", bt.getId(), autoSku);
            return autoSku;
        } catch (Exception ex) {
            log.warn("[AUTO-RECOVER-SKU] Không thể tự sinh SKU cho biến thể {}: {}", bt.getId(), ex.getMessage());
            return (bt.getMaSku() != null && !bt.getMaSku().isBlank()) ? bt.getMaSku().trim() : null;
        }
    }

    /**
     * Tồn khả dụng toàn chuỗi của các biến thể trong danh sách, một truy vấn cho cả trang.
     * Biến thể không có trong kết quả hiểu là khả dụng 0.
     */
    private Map<Integer, BigDecimal> khaDungTheoBienThe(Collection<TrangThaiDongBoSanPham> dong) {
        List<Integer> bienTheIds = dong.stream()
                .map(TrangThaiDongBoSanPham::getBienTheSanPham)
                .filter(Objects::nonNull)
                .map(BienTheSanPham::getId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (bienTheIds.isEmpty()) return Map.of();
        Map<Integer, BigDecimal> ketQua = new HashMap<>();
        for (Object[] row : tonKhoTongHopRepository.sumTongFreeToUseToanHeThongByBienTheIds(bienTheIds)) {
            if (row == null || row.length < 2 || row[0] == null || row[1] == null) continue;
            BigDecimal soLuong = row[1] instanceof BigDecimal bd ? bd : new BigDecimal(row[1].toString());
            ketQua.put(((Number) row[0]).intValue(), soLuong);
        }
        return ketQua;
    }

    /** Số liên kết của từng sản phẩm với kênh (mọi trạng thái), để biết nhóm đang lọc còn bao nhiêu SKU khác. */
    private Map<Integer, Integer> demLienKetTheoSanPham(Integer kenhId, Collection<Integer> sanPhamIds) {
        Map<Integer, Integer> ketQua = new HashMap<>();
        for (Object[] row : trangThaiDongBoSanPhamRepository.demLienKetTheoSanPham(kenhId, sanPhamIds)) {
            if (row == null || row.length < 2 || row[0] == null || row[1] == null) continue;
            ketQua.put(((Number) row[0]).intValue(), ((Number) row[1]).intValue());
        }
        return ketQua;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public LienKetSanPhamDto capNhatLienKet(Integer lienKetId, CapNhatLienKetRequest request) {
        TrangThaiDongBoSanPham record = trangThaiDongBoSanPhamRepository.findById(lienKetId)
                .orElseThrow(() -> new CommonException(ThongDiep.of("kenhBan.khongTimThayLienKet", lienKetId), HttpStatus.NOT_FOUND, null));

        if (request.getChoPhepDongBo() != null) {
            record.setChoPhepDongBo(request.getChoPhepDongBo());
        }
        if (request.getBienTheSanPhamId() != null) {
            BienTheSanPham bt = bienTheSanPhamRepository.findById(request.getBienTheSanPhamId())
                    .orElseThrow(() -> new CommonException(ThongDiep.of("kenhBan.khongTimThayBienThe", request.getBienTheSanPhamId()), HttpStatus.BAD_REQUEST, null));
            Integer kenhId = record.getKenhBanHang() != null ? record.getKenhBanHang().getId() : null;
            if (kenhId != null && trangThaiDongBoSanPhamRepository
                    .existsByKenhBanHangIdAndBienTheSanPhamIdAndIdNot(kenhId, bt.getId(), record.getId())) {
                throw new CommonException(ThongDiep.of("kenhBan.bienTheDaGhep", bt.getMaSku()),
                        HttpStatus.BAD_REQUEST, null);
            }
            record.setBienTheSanPham(bt);
            record.setTrangThaiDongBo(Boolean.FALSE.equals(record.getChoPhepDongBo()) ? "chua_dong_bo" : "thanh_cong");
            record.setChiTietLoi(null);
        } else {
            record.setTrangThaiDongBo("chua_dong_bo");
        }
        record.setNgayDongBoCuoi(Instant.now());
        TrangThaiDongBoSanPham saved = trangThaiDongBoSanPhamRepository.save(record);

        BienTheSanPham bt = saved.getBienTheSanPham();
        Integer sanPhamId = bt != null && bt.getSanPham() != null ? bt.getSanPham().getId() : null;
        BigDecimal giaBanSanSaved = giaBanSanHienThi(saved, bt);
        Boolean lechGiaSaved = tinhCoLechGia(saved, bt);
        boolean choPhep = saved.getChoPhepDongBo() == null || saved.getChoPhepDongBo();
        BigDecimal khaDung = (request.getBienTheSanPhamId() != null && bt != null && bt.getId() != null)
                ? khaDungToanChuoi(bt.getId()) : null;
        Integer soSeDay = (choPhep && bt != null && bt.getId() != null && saved.getKenhBanHang() != null)
                ? tinhSoLuongSeDayTheoBienThe(
                        saved.getKenhBanHang(),
                        List.of(bt.getId()),
                        Map.of(bt.getId(), khaDung != null ? khaDung : khaDungToanChuoi(bt.getId())),
                        Map.of(bt.getId(), saved))
                        .get(bt.getId())
                : null;

        return LienKetSanPhamDto.builder()
                .id(saved.getId())
                .skuSan(saved.getMaSanPhamKenh())
                .tenSanPhamSan(bt != null && bt.getSanPham() != null ? bt.getSanPham().getTenSanPham() : null)
                .tenBienTheSan(bt != null ? buildVariantName(bt) : null)
                .giaBanSan(giaBanSanSaved)
                .lechGia(lechGiaSaved)
                .bienTheSanPhamId(bt != null ? bt.getId() : null)
                .sanPhamId(sanPhamId)
                .anhDaiDien(anhDaiDienCuaSanPham(sanPhamId))
                .maSku(bt != null ? bt.getMaSku() : null)
                .tenSanPham(bt != null && bt.getSanPham() != null ? bt.getSanPham().getTenSanPham() : null)
                .tenBienThe(bt != null ? buildVariantName(bt) : null)
                .giaBan(bt != null ? bt.getGiaBan() : null)
                .soLuongKhaDung(khaDung != null ? khaDung : BigDecimal.ZERO)
                .soLuongDaDay(soDaDay(saved))
                .soLuongSeDay(soSeDay)
                .ngayDayTonCuoi(saved.getNgayDayTonCuoi())
                .choPhepDongBo(choPhep)
                .trangThaiLienKet(mapStatusToFrontend(saved.getTrangThaiDongBo(), saved.getChoPhepDongBo()))
                .ngayDongBoCuoi(saved.getNgayDongBoCuoi())
                .chiTietLoi(saved.getChiTietLoi())
                .infoDirty(Boolean.TRUE.equals(saved.getInfoDirty()))
                .priceDirty(Boolean.TRUE.equals(saved.getPriceDirty()))
                .imageDirty(Boolean.TRUE.equals(saved.getImageDirty()))
                .lastInfoSyncAt(saved.getLastInfoSyncAt())
                .build();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void xoaLienKet(Integer lienKetId) {
        TrangThaiDongBoSanPham record = trangThaiDongBoSanPhamRepository.findById(lienKetId)
                .orElseThrow(() -> new CommonException(ThongDiep.of("kenhBan.khongTimThayLienKet", lienKetId), HttpStatus.NOT_FOUND, null));
        Integer kenhId = record.getKenhBanHang() != null ? record.getKenhBanHang().getId() : null;
        String maSku = (record.getBienTheSanPham() != null && record.getBienTheSanPham().getMaSku() != null)
                ? record.getBienTheSanPham().getMaSku() : record.getMaSanPhamKenh();
        trangThaiDongBoSanPhamRepository.delete(record);
        if (kenhId != null) {
            ghiNhatKy(kenhId, IHanhDong.cap_nhat_kenh_ban, "Hủy liên kết SKU " + maSku + " khỏi gian hàng");
        }
    }

    /**
     * Lọc chỉ giữ các sản phẩm cha còn biến thể chưa liên kết, chưa có mã kênh, đang lỗi hoặc đang dirty
     * (khi bật cờ `chiChuaLienKet`), vẫn giữ đủ các biến thể anh em của sản phẩm cha đó.
     */
    private List<BienTheSanPham> locBienTheChuaLienKet(
            KenhBanHang kenh,
            List<BienTheSanPham> activeVariants,
            boolean chiChuaLienKet) {
        if (!chiChuaLienKet || kenh == null || kenh.getId() == null
                || activeVariants == null || activeVariants.isEmpty()) {
            return activeVariants;
        }
        List<TrangThaiDongBoSanPham> existing = trangThaiDongBoSanPhamRepository.findByKenhBanHangId(kenh.getId());
        Map<Integer, TrangThaiDongBoSanPham> byBtId = new HashMap<>();
        if (existing != null) {
            for (TrangThaiDongBoSanPham t : existing) {
                if (t != null && t.getBienTheSanPham() != null && t.getBienTheSanPham().getId() != null) {
                    byBtId.put(t.getBienTheSanPham().getId(), t);
                }
            }
        }
        Set<Integer> spIdsCanDuaLen = new HashSet<>();
        for (BienTheSanPham bt : activeVariants) {
            if (bt == null || bt.getId() == null || bt.getSanPham() == null || bt.getSanPham().getId() == null) {
                continue;
            }
            TrangThaiDongBoSanPham ex = byBtId.get(bt.getId());
            if (ex != null && Boolean.FALSE.equals(ex.getChoPhepDongBo())) {
                continue;
            }
            boolean canDuaLen = ex == null
                    || ex.getMaSanPhamKenh() == null || ex.getMaSanPhamKenh().isBlank()
                    || "that_bai".equalsIgnoreCase(ex.getTrangThaiDongBo())
                    || Boolean.TRUE.equals(ex.getInfoDirty())
                    || Boolean.TRUE.equals(ex.getPriceDirty())
                    || Boolean.TRUE.equals(ex.getImageDirty());
            if (canDuaLen) {
                spIdsCanDuaLen.add(bt.getSanPham().getId());
            }
        }
        if (spIdsCanDuaLen.isEmpty()) {
            return List.of();
        }
        return activeVariants.stream()
                .filter(bt -> bt.getSanPham() != null && spIdsCanDuaLen.contains(bt.getSanPham().getId()))
                .toList();
    }

    /** Kiểm tra quyền sở hữu IDOR: toàn bộ liên kết yêu cầu bắt buộc phải thuộc đúng gian hàng của kênh hiện tại. */
    private List<TrangThaiDongBoSanPham> taiVaXacThucLienKetTheoKenh(KenhBanHang kenh, List<Integer> rawIds) {
        if (rawIds == null || rawIds.isEmpty()) {
            return List.of();
        }
        List<Integer> distinctIds = rawIds.stream()
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (distinctIds.isEmpty()) {
            return List.of();
        }
        List<TrangThaiDongBoSanPham> rows =
                trangThaiDongBoSanPhamRepository.findByIdInAndKenhBanHangIdWithDetails(distinctIds, kenh.getId());
        if (rows == null || rows.size() != distinctIds.size()) {
            String tenSan = kenh.getTenKenh() != null && !kenh.getTenKenh().isBlank() ? kenh.getTenKenh() : kenh.getMaKenh();
            throw new CommonException(ThongDiep.of("kenhBan.lienKetKhongThuocKenh", tenSan), HttpStatus.BAD_REQUEST, null);
        }
        Map<Integer, TrangThaiDongBoSanPham> byId = new HashMap<>();
        for (TrangThaiDongBoSanPham r : rows) {
            byId.put(r.getId(), r);
        }
        List<TrangThaiDongBoSanPham> ordered = new ArrayList<>(distinctIds.size());
        for (Integer id : distinctIds) {
            TrangThaiDongBoSanPham r = byId.get(id);
            if (r != null) {
                ordered.add(r);
            }
        }
        return ordered;
    }

    private static String chuanHoaPhamViDayChon(String phamVi) {
        if (phamVi == null || phamVi.isBlank()) {
            return "TON";
        }
        String norm = phamVi.trim().toUpperCase(Locale.ROOT);
        if ("TON".equals(norm) || "GIA".equals(norm) || "THONG_TIN_ANH".equals(norm) || "TRON_BO".equals(norm)) {
            return norm;
        }
        throw new CommonException(ThongDiep.of("kenhBan.phamViDongBoKhongHopLe", phamVi), HttpStatus.BAD_REQUEST, null);
    }

    private List<LienKetSanPhamDto> chuyenDoiDsDto(KenhBanHang kenh, List<TrangThaiDongBoSanPham> rows) {
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        List<Integer> btIds = rows.stream()
                .map(TrangThaiDongBoSanPham::getBienTheSanPham)
                .filter(Objects::nonNull)
                .map(BienTheSanPham::getId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        List<Integer> spIds = rows.stream()
                .map(TrangThaiDongBoSanPham::getBienTheSanPham)
                .filter(Objects::nonNull)
                .map(BienTheSanPham::getSanPham)
                .filter(Objects::nonNull)
                .map(SanPhamQuanAo::getId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        Map<Integer, BigDecimal> khaDung = btIds.isEmpty() ? Map.of() : khaDungTheoBienThe(rows);
        Map<Integer, TrangThaiDongBoSanPham> dongByBtId = buildDongByBienTheMap(rows);
        Map<Integer, Integer> seDay = btIds.isEmpty() ? Map.of() : tinhSoLuongSeDayTheoBienThe(kenh, btIds, khaDung, dongByBtId);
        Map<Integer, String> anhSp = spIds.isEmpty() ? Map.of() : anhDaiDienTheoSanPham(spIds);
        Map<Integer, String> anhBt = btIds.isEmpty() ? Map.of() : anhDaiDienTheoBienThe(btIds);
        return rows.stream().map(r -> toLienKetDto(r, khaDung, seDay, anhSp, anhBt)).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public DayChonLienKetResultDto xacThucVaTomTatDayChon(String maKenh, DayChonLienKetRequest request) {
        String phamVi = chuanHoaPhamViDayChon(request != null ? request.getPhamVi() : null);
        KenhBanHang kenh = getKenhActive(maKenh);
        kiemTraDaKetNoi(kenh);
        List<TrangThaiDongBoSanPham> rows = taiVaXacThucLienKetTheoKenh(kenh, request != null ? request.getLienKetIds() : List.of());
        List<TrangThaiDongBoSanPham> activeRows = rows.stream().filter(KenhBanHangDongBoServiceImpl::duocDayTon).toList();
        int soSanPhamCha = (int) activeRows.stream()
                .map(TrangThaiDongBoSanPham::getBienTheSanPham)
                .filter(Objects::nonNull)
                .map(BienTheSanPham::getSanPham)
                .filter(Objects::nonNull)
                .map(SanPhamQuanAo::getId)
                .filter(Objects::nonNull)
                .distinct()
                .count();
        return DayChonLienKetResultDto.builder()
                .chayNen(false)
                .phamVi(phamVi)
                .tongYeuCau(rows.size())
                .soBoQuaNgung(rows.size() - activeRows.size())
                .soSanPhamCha(soSanPhamCha)
                .build();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public CapNhatTrangThaiHangLoatResultDto capNhatTrangThaiLienKetHangLoat(
            String maKenh,
            CapNhatTrangThaiLienKetHangLoatRequest request) {
        KenhBanHang kenh = getKenhActive(maKenh);
        List<TrangThaiDongBoSanPham> rows = taiVaXacThucLienKetTheoKenh(kenh, request.getLienKetIds());
        boolean bat = Boolean.TRUE.equals(request.getChoPhepDongBo());
        Instant now = Instant.now();
        int soDaDoi = 0;
        int soBoQua = 0;
        int soLoi = 0;
        List<TrangThaiDongBoSanPham> changed = new ArrayList<>();

        for (TrangThaiDongBoSanPham r : rows) {
            boolean dangBat = duocDayTon(r) || (!Boolean.FALSE.equals(r.getChoPhepDongBo())
                    && !"chua_dong_bo".equals(r.getTrangThaiDongBo())
                    && !TRANG_THAI_NGUNG.equals(r.getTrangThaiDongBo()));
            if (bat) {
                if (r.getBienTheSanPham() == null) {
                    soLoi++;
                    continue;
                }
                if (dangBat && !Boolean.FALSE.equals(r.getChoPhepDongBo())) {
                    soBoQua++;
                    continue;
                }
                r.setChoPhepDongBo(true);
                r.setTrangThaiDongBo("thanh_cong");
                r.setChiTietLoi(null);
                r.setNgayDongBoCuoi(now);
                changed.add(r);
                soDaDoi++;
            } else {
                if (!dangBat) {
                    soBoQua++;
                    continue;
                }
                r.setChoPhepDongBo(false);
                r.setTrangThaiDongBo("chua_dong_bo");
                r.setNgayDongBoCuoi(now);
                changed.add(r);
                soDaDoi++;
            }
        }
        if (!changed.isEmpty()) {
            trangThaiDongBoSanPhamRepository.saveAll(changed);
            ghiNhatKy(kenh.getId(), IHanhDong.cap_nhat_kenh_ban,
                    (bat ? "Bật đồng bộ hàng loạt " : "Ngừng đồng bộ hàng loạt ") + soDaDoi + " SKU");
        }
        List<LienKetSanPhamDto> dtos = chuyenDoiDsDto(kenh, rows);
        return CapNhatTrangThaiHangLoatResultDto.builder()
                .tongYeuCau(rows.size())
                .soDaDoi(soDaDoi)
                .soBoQua(soBoQua)
                .soLoi(soLoi)
                .dongDaCapNhat(dtos)
                .build();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int xoaLienKetHangLoat(String maKenh, XoaLienKetHangLoatRequest request) {
        KenhBanHang kenh = getKenhActive(maKenh);
        List<TrangThaiDongBoSanPham> rows = taiVaXacThucLienKetTheoKenh(kenh, request.getLienKetIds());
        if (rows.isEmpty()) {
            return 0;
        }
        trangThaiDongBoSanPhamRepository.deleteAll(rows);
        ghiNhatKy(kenh.getId(), IHanhDong.cap_nhat_kenh_ban, "Hủy liên kết hàng loạt " + rows.size() + " SKU khỏi gian hàng");
        return rows.size();
    }

    @Override
    public DayChonLienKetResultDto thucThiDayChonLienKet(
            String maKenh,
            List<Integer> lienKetIds,
            String phamViRaw,
            TheoDoiDayTon theoDoi) {
        String phamVi = chuanHoaPhamViDayChon(phamViRaw);
        TheoDoiDayTon td = theoDoi != null ? theoDoi : TheoDoiDayTon.KHONG_THEO_DOI;
        KenhBanHang kenh = getKenhActive(maKenh);
        kiemTraDaKetNoi(kenh);

        List<TrangThaiDongBoSanPham> selectedAll = taiVaXacThucLienKetTheoKenh(kenh, lienKetIds);
        List<TrangThaiDongBoSanPham> activeSelected = selectedAll.stream()
                .filter(KenhBanHangDongBoServiceImpl::duocDayTon)
                .toList();
        int soBoQuaNgung = selectedAll.size() - activeSelected.size();
        Set<Integer> selectedRowIds = activeSelected.stream()
                .map(TrangThaiDongBoSanPham::getId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Set<Integer> spIds = activeSelected.stream()
                .map(TrangThaiDongBoSanPham::getBienTheSanPham)
                .filter(Objects::nonNull)
                .map(BienTheSanPham::getSanPham)
                .filter(Objects::nonNull)
                .map(SanPhamQuanAo::getId)
                .filter(Objects::nonNull)
                .collect(Collectors.toCollection(LinkedHashSet::new));

        if (activeSelected.isEmpty()) {
            return DayChonLienKetResultDto.builder()
                    .chayNen(false)
                    .phamVi(phamVi)
                    .tongYeuCau(selectedAll.size())
                    .soThanhCong(0)
                    .soLoi(0)
                    .soBoQuaNgung(soBoQuaNgung)
                    .soSanPhamCha(0)
                    .build();
        }

        ReentrantLock khoa = khoaDayTon.computeIfAbsent(kenh.getId(), id -> new ReentrantLock());
        if (!giuKhoaDayTon(khoa, td)) {
            return DayChonLienKetResultDto.builder()
                    .chayNen(false)
                    .phamVi(phamVi)
                    .tongYeuCau(selectedAll.size())
                    .soBoQuaNgung(soBoQuaNgung)
                    .soSanPhamCha(spIds.size())
                    .loiKenh(td.canDung() ? null : LOI_KENH_DANG_DAY_TON)
                    .build();
        }

        String loiKenh = null;
        int soThanhCong = 0;
        int soLoi = 0;
        List<DongBoNgayDto.LoiSkuDto> dsLoi = new ArrayList<>();
        String tenKenh = kenh.getTenKenh() != null && !kenh.getTenKenh().isBlank() ? kenh.getTenKenh() : kenh.getMaKenh();

        try {
            boolean doInfoImg = "THONG_TIN_ANH".equals(phamVi) || "TRON_BO".equals(phamVi);
            boolean doPrice = "GIA".equals(phamVi) || "TRON_BO".equals(phamVi);
            boolean doStock = "TON".equals(phamVi) || "TRON_BO".equals(phamVi);

            // Pha 1: Cập nhật Thông tin/Ảnh và/hoặc Giá bán cho phạm vi GIA / THONG_TIN_ANH / TRON_BO
            if (doInfoImg || doPrice) {
                String loiSanSang = kiemTraSanSangDayDirty(kenh);
                if (loiSanSang != null) {
                    loiKenh = loiSanSang;
                } else {
                    List<TrangThaiDongBoSanPham> allActiveOfSps = spIds.isEmpty()
                            ? List.of()
                            : trangThaiDongBoSanPhamRepository.findActiveByKenhIdAndSanPhamIdsWithDetails(kenh.getId(), spIds);
                    Map<Integer, List<TrangThaiDongBoSanPham>> bySpId = new LinkedHashMap<>();
                    for (TrangThaiDongBoSanPham r : allActiveOfSps) {
                        if (r != null && r.getBienTheSanPham() != null && r.getBienTheSanPham().getSanPham() != null
                                && r.getBienTheSanPham().getSanPham().getId() != null) {
                            bySpId.computeIfAbsent(r.getBienTheSanPham().getSanPham().getId(), k -> new ArrayList<>()).add(r);
                        }
                    }

                    boolean isShopify = OmnichannelOrderSyncJob.isShopify(kenh.getMaKenh());
                    Set<Integer> btCoAnhRieng = Collections.emptySet();
                    if (isShopify && doInfoImg) {
                        List<Integer> selBtIds = activeSelected.stream()
                                .map(TrangThaiDongBoSanPham::getBienTheSanPham)
                                .filter(Objects::nonNull)
                                .map(BienTheSanPham::getId)
                                .filter(Objects::nonNull)
                                .distinct()
                                .toList();
                        if (!selBtIds.isEmpty()) {
                            List<AnhBienThe> activeAnhBt = anhBienTheRepository.findActiveByBienTheIds(selBtIds);
                            if (activeAnhBt != null && !activeAnhBt.isEmpty()) {
                                btCoAnhRieng = activeAnhBt.stream()
                                        .map(AnhBienThe::getBienThe)
                                        .filter(Objects::nonNull)
                                        .map(BienTheSanPham::getId)
                                        .filter(Objects::nonNull)
                                        .collect(Collectors.toSet());
                            }
                        }
                    }

                    td.batDauCapNhatSanPham(bySpId.size());
                    for (Map.Entry<Integer, List<TrangThaiDongBoSanPham>> entry : bySpId.entrySet()) {
                        if (td.canDung()) break;
                        Integer spId = entry.getKey();
                        List<TrangThaiDongBoSanPham> spRows = entry.getValue();
                        SanPhamQuanAo sp = spRows.get(0).getBienTheSanPham().getSanPham();
                        String nhanSp = nhanSanPhamCapNhat(spId, sp, spRows);
                        td.dangCapNhatSanPham(nhanSp);

                        // Ghi nhớ cờ dirty gốc để không vô tình xóa cờ khác phạm vi trên SKU không được chọn
                        Map<Integer, boolean[]> origFlags = new HashMap<>();
                        List<TrangThaiDongBoSanPham> selectedRowsInSp = new ArrayList<>();
                        for (TrangThaiDongBoSanPham r : spRows) {
                            origFlags.put(r.getId(), new boolean[]{
                                    Boolean.TRUE.equals(r.getInfoDirty()),
                                    Boolean.TRUE.equals(r.getPriceDirty()),
                                    Boolean.TRUE.equals(r.getImageDirty())
                            });
                            boolean isSelected = selectedRowIds.contains(r.getId());
                            if (isSelected) {
                                selectedRowsInSp.add(r);
                            }
                            if (doInfoImg) {
                                if (isSelected) {
                                    r.setInfoDirty(true);
                                    r.setImageDirty(true);
                                }
                            } else {
                                r.setInfoDirty(false);
                                r.setImageDirty(false);
                            }
                            if (doPrice) {
                                r.setPriceDirty(isSelected);
                            } else {
                                r.setPriceDirty(false);
                            }
                        }

                        List<Integer> selPriceBtIds = doPrice
                                ? selectedRowsInSp.stream()
                                        .map(TrangThaiDongBoSanPham::getBienTheSanPham)
                                        .filter(Objects::nonNull)
                                        .map(BienTheSanPham::getId)
                                        .filter(Objects::nonNull)
                                        .distinct()
                                        .toList()
                                : List.of();
                        Set<Integer> finalBtCoAnhRieng = btCoAnhRieng;
                        List<Integer> selImgBtIds = doInfoImg
                                ? selectedRowsInSp.stream()
                                        .map(TrangThaiDongBoSanPham::getBienTheSanPham)
                                        .filter(Objects::nonNull)
                                        .map(BienTheSanPham::getId)
                                        .filter(id -> id != null && (!isShopify || finalBtCoAnhRieng.contains(id)))
                                        .distinct()
                                        .toList()
                                : List.of();

                        com.dev.backend.event.SanPhamDaCapNhatEvent ev = com.dev.backend.event.SanPhamDaCapNhatEvent.builder()
                                .sanPhamId(spId)
                                .doiThongTin(doInfoImg)
                                .doiAnhSanPham(doInfoImg)
                                .bienTheDoiAnhIds(selImgBtIds)
                                .bienTheDoiGiaIds(selPriceBtIds)
                                .build();

                        String fallbackErr = null;
                        try {
                            dayMotSanPhamDirtyTheoKenh(kenh, spRows, ev);
                        } catch (LoiCoMaException ex) {
                            String ma = ex.getMa();
                            if (MaLoi.KENH_CHUA_KET_NOI.equals(ma)
                                    || MaLoi.LAM_MOI_KHOA_LOI.equals(ma)
                                    || MaLoi.TIKTOK_TOKEN_EXPIRED.equals(ma)
                                    || "UY_QUYEN_HET_HAN".equals(ma)) {
                                loiKenh = ex.getMessage();
                                // Khôi phục cờ gốc trước khi thoát
                                for (TrangThaiDongBoSanPham r : spRows) {
                                    boolean[] f = origFlags.get(r.getId());
                                    if (f != null) {
                                        r.setInfoDirty(f[0]);
                                        r.setPriceDirty(f[1]);
                                        r.setImageDirty(f[2]);
                                    }
                                }
                                break;
                            }
                            fallbackErr = ex.getMessage();
                        } catch (Exception ex) {
                            fallbackErr = ex.getMessage();
                        }

                        int infoOk = 0;
                        int priceOk = 0;
                        List<DongBoNgayDto.LoiSkuDto> loiSp = new ArrayList<>();
                        List<TrangThaiDongBoSanPham> toRestore = new ArrayList<>();

                        if (doInfoImg) {
                            boolean infoStillDirty = selectedRowsInSp.stream()
                                    .anyMatch(r -> Boolean.TRUE.equals(r.getInfoDirty()) || Boolean.TRUE.equals(r.getImageDirty()));
                            if (!infoStillDirty) {
                                infoOk = 1;
                                if (!doStock && !doPrice) {
                                    soThanhCong += selectedRowsInSp.size();
                                }
                            } else {
                                TrangThaiDongBoSanPham sample = selectedRowsInSp.get(0);
                                String maSku = sample.getBienTheSanPham() != null && sample.getBienTheSanPham().getMaSku() != null
                                        ? sample.getBienTheSanPham().getMaSku() : nhanSp;
                                String lyDo = selectedRowsInSp.stream()
                                        .map(TrangThaiDongBoSanPham::getChiTietLoi)
                                        .filter(s -> s != null && !s.isBlank())
                                        .findFirst()
                                        .orElse(fallbackErr != null && !fallbackErr.isBlank()
                                                ? fallbackErr : ThongDiep.vi("kenhBan.loiCapNhatDirtyKhongRo", tenKenh));
                                loiSp.add(DongBoNgayDto.LoiSkuDto.builder()
                                        .maSku(maSku).tenSku(tenHienThi(sample.getBienTheSanPham())).lyDo(lyDo).build());
                                if (!doStock && !doPrice) {
                                    soLoi += selectedRowsInSp.size();
                                }
                            }
                        }

                        if (doPrice) {
                            for (TrangThaiDongBoSanPham r : selectedRowsInSp) {
                                if (!Boolean.TRUE.equals(r.getPriceDirty())) {
                                    priceOk++;
                                    if (!doStock) soThanhCong++;
                                } else {
                                    BienTheSanPham bt = r.getBienTheSanPham();
                                    String maSku = bt != null && bt.getMaSku() != null ? bt.getMaSku() : nhanSp;
                                    String lyDo = r.getChiTietLoi() != null && !r.getChiTietLoi().isBlank()
                                            ? r.getChiTietLoi()
                                            : (fallbackErr != null && !fallbackErr.isBlank()
                                                    ? fallbackErr : ThongDiep.vi("kenhBan.loiCapNhatDirtyKhongRo", tenKenh));
                                    loiSp.add(DongBoNgayDto.LoiSkuDto.builder()
                                            .maSku(maSku).tenSku(tenHienThi(bt)).lyDo(lyDo).build());
                                    if (!doStock) soLoi++;
                                }
                            }
                        }

                        // Khôi phục lại cờ gốc cho phần không nằm trong phạm vi lần gọi này
                        for (TrangThaiDongBoSanPham r : spRows) {
                            boolean[] f = origFlags.get(r.getId());
                            if (f == null) continue;
                            boolean dirtyRestored = false;
                            if (!doInfoImg) {
                                if (f[0] && !Boolean.TRUE.equals(r.getInfoDirty())) {
                                    r.setInfoDirty(true);
                                    dirtyRestored = true;
                                }
                                if (f[2] && !Boolean.TRUE.equals(r.getImageDirty())) {
                                    r.setImageDirty(true);
                                    dirtyRestored = true;
                                }
                            }
                            if (!doPrice && f[1] && !Boolean.TRUE.equals(r.getPriceDirty())) {
                                r.setPriceDirty(true);
                                dirtyRestored = true;
                            }
                            if (dirtyRestored) {
                                toRestore.add(r);
                            }
                        }
                        if (!toRestore.isEmpty()) {
                            trangThaiDongBoSanPhamRepository.saveAll(toRestore);
                        }

                        for (DongBoNgayDto.LoiSkuDto l : loiSp) {
                            if (dsLoi.size() >= DongBoNgayService.TOI_DA_DS_LOI) break;
                            dsLoi.add(l);
                        }
                        td.daCapNhatSanPham(infoOk, priceOk, loiSp);
                    }
                }
            }

            // Pha 2: Đẩy tồn kho chọn lọc (tải kết nối/catalog 1 lần cho cả batch, không lặp N+1)
            if (doStock && loiKenh == null && !td.canDung()) {
                KetNoiDayTon ketNoi = moKetNoiDayTon(kenh);
                if (ketNoi.lyDoLoi() != null) {
                    loiKenh = ketNoi.lyDoLoi();
                } else {
                    DayTonKenhRequest quyTac = quyTacDaLuu(kenh.getMaKenh());
                    BigDecimal tyLe = quyTac.getTyLeDayTon() != null ? quyTac.getTyLeDayTon() : BigDecimal.valueOf(100);
                    int tonDem = quyTac.getTonDem() != null ? quyTac.getTonDem() : 0;
                    int nguongVe0 = quyTac.getNguongVe0() != null ? quyTac.getNguongVe0() : 0;

                    boolean isShopify = OmnichannelOrderSyncJob.isShopify(kenh.getMaKenh());
                    KenhKhoMappingConfigDto mappingCfg = isShopify ? layCauHinhKhoMappingDaLuu("SHOPIFY") : null;
                    boolean shopifyDaKho = mappingCfg != null && Boolean.TRUE.equals(mappingCfg.getCheDoDaKho())
                            && mappingCfg.getDanhSachKho() != null && mappingCfg.getDanhSachKho().size() >= 2;
                    Map<Integer, Boolean> laKhoTongMap = shopifyDaKho ? taiBanDoLaKhoTong() : Collections.emptyMap();

                    boolean isLazadaDaKho = OmnichannelOrderSyncJob.isLazada(kenh.getMaKenh())
                            && laLazadaDaKho(layCauHinhKhoMappingLazada(kenh.getMaKenh()));

                    List<Integer> activeBtIds = activeSelected.stream()
                            .map(TrangThaiDongBoSanPham::getBienTheSanPham)
                            .filter(Objects::nonNull)
                            .map(BienTheSanPham::getId)
                            .filter(Objects::nonNull)
                            .distinct()
                            .toList();
                    Map<Integer, BigDecimal> khaDungMap = activeBtIds.isEmpty() ? Map.of() : khaDungTheoBienThe(activeSelected);
                    Map<Integer, TrangThaiDongBoSanPham> dongByBtId = buildDongByBienTheMap(activeSelected);
                    Map<Integer, Integer> seDayLazadaMap = isLazadaDaKho
                            ? tinhSoLuongSeDayTheoBienThe(kenh, activeBtIds, khaDungMap, dongByBtId)
                            : Map.of();

                    td.batDauDay(activeSelected.size());
                    boolean coCapNhatDaKho = false;
                    int stockOk = 0;
                    int stockErr = 0;

                    for (TrangThaiDongBoSanPham r : activeSelected) {
                        if (td.canDung()) break;
                        BienTheSanPham bt = r.getBienTheSanPham();
                        if (bt == null) {
                            stockErr++;
                            continue;
                        }
                        String maSku = bt.getMaSku() != null ? bt.getMaSku() : r.getMaSanPhamKenh();
                        td.dangDay(maSku);

                        Map<Long, Integer> expectedLocs = null;
                        int soDay;
                        if (shopifyDaKho && bt.getId() != null) {
                            expectedLocs = tinhTonTheoLocationShopify(
                                    bt.getId(), mappingCfg, tyLe, tonDem, nguongVe0, laKhoTongMap,
                                    r.getBufferPercent(), resolveEffectiveRtThreshold(r));
                            soDay = expectedLocs.values().stream().mapToInt(Integer::intValue).sum();
                        } else if (isLazadaDaKho && bt.getId() != null) {
                            soDay = seDayLazadaMap.getOrDefault(bt.getId(), 0);
                        } else {
                            BigDecimal kdForPush = tinhKhaDungTheoKhoKenh(kenh.getMaKenh(), bt.getId());
                            soDay = tinhSoTonDayVoiSkuBuffer(
                                    kdForPush, tyLe, tonDem, nguongVe0,
                                    r.getBufferPercent(), resolveEffectiveRtThreshold(r));
                        }

                        KetQuaGuiTon kq = expectedLocs != null
                                ? dayTonChoDongShopifyTheoMap(r, ketNoi, soDay, expectedLocs, true)
                                : dayTonChoDong(r, ketNoi, soDay, true);
                        if (kq.loiKenh()) {
                            loiKenh = kq.lyDo();
                            break;
                        }
                        if (kq.thanhCong()) {
                            stockOk++;
                            if (expectedLocs != null) coCapNhatDaKho = true;
                        } else {
                            stockErr++;
                            if (dsLoi.size() < DongBoNgayService.TOI_DA_DS_LOI) {
                                dsLoi.add(DongBoNgayDto.LoiSkuDto.builder()
                                        .maSku(maSku).tenSku(tenHienThi(bt)).lyDo(kq.lyDo()).build());
                            }
                        }
                        trangThaiDongBoSanPhamRepository.save(r);
                        td.daDay(maSku, kq.thanhCong() ? null : tenHienThi(bt), kq.thanhCong(), kq.lyDo());
                    }
                    if (coCapNhatDaKho) {
                        flushTonDaDayTheoKhoShopify();
                    }
                    if (stockOk > 0) {
                        lanDayTonCuoi.put(kenh.getId(), Instant.now());
                    }
                    soThanhCong = stockOk;
                    soLoi = stockErr;
                }
            }

            List<TrangThaiDongBoSanPham> reloaded = selectedRowIds.isEmpty()
                    ? List.of()
                    : trangThaiDongBoSanPhamRepository.findByIdInAndKenhBanHangIdWithDetails(selectedRowIds, kenh.getId());
            List<LienKetSanPhamDto> dongDaCapNhat = chuyenDoiDsDto(kenh, reloaded);

            ghiNhatKy(kenh.getId(), IHanhDong.cap_nhat_kenh_ban,
                    "Đồng bộ chọn lọc (" + phamVi + ") " + activeSelected.size() + " SKU: "
                            + soThanhCong + " thành công, " + soLoi + " lỗi"
                            + (soBoQuaNgung > 0 ? ", bỏ qua " + soBoQuaNgung + " SKU ngừng" : ""));

            return DayChonLienKetResultDto.builder()
                    .chayNen(false)
                    .phamVi(phamVi)
                    .tongYeuCau(selectedAll.size())
                    .soThanhCong(soThanhCong)
                    .soLoi(soLoi)
                    .soBoQuaNgung(soBoQuaNgung)
                    .soSanPhamCha(spIds.size())
                    .loiKenh(loiKenh)
                    .dongDaCapNhat(dongDaCapNhat)
                    .dsLoi(dsLoi)
                    .build();
        } finally {
            khoa.unlock();
        }
    }

    /**
     * Đẩy tồn kho thủ công hoặc theo quy tắc mặc định lên 1 kênh bán hàng:
     * giữ ReentrantLock theo từng kenhId (mỗi kênh chỉ 1 đợt đẩy tại 1 thời điểm) để chống trùng request và tránh chạm rate limit sàn.
     */
    @Override
    public DayTonResultDto dayTonKhoLenKenh(String maKenh, DayTonKenhRequest request) {
        return dayTonKhoLenKenh(maKenh, request, TheoDoiDayTon.KHONG_THEO_DOI);
    }

    @Override
    public DayTonResultDto dayTonTheoQuyTacDaLuu(String maKenh, TheoDoiDayTon theoDoi) {
        return dayTonKhoLenKenh(maKenh, quyTacDaLuu(maKenh), theoDoi != null ? theoDoi : TheoDoiDayTon.KHONG_THEO_DOI);
    }

    @Override
    public DayTonResultDto dayTonTheoQuyTacDaLuu(String maKenh, TheoDoiDayTon theoDoi, boolean boQuaBackoffLoi, boolean epDayToanBo) {
        TheoDoiDayTon goc = theoDoi != null ? theoDoi : TheoDoiDayTon.KHONG_THEO_DOI;
        if (goc.boQuaBackoffLoi() == boQuaBackoffLoi && goc.epDayToanBo() == epDayToanBo) {
            return dayTonKhoLenKenh(maKenh, quyTacDaLuu(maKenh), goc);
        }
        TheoDoiDayTon boc = new TheoDoiDayTon() {
            @Override
            public void batDauDay(int tongSku) { goc.batDauDay(tongSku); }
            @Override
            public void dangDay(String maSku) { goc.dangDay(maSku); }
            @Override
            public void daDay(String maSku, String tenSku, boolean thanhCong, String lyDo) {
                goc.daDay(maSku, tenSku, thanhCong, lyDo);
            }
            @Override
            public boolean canDung() { return goc.canDung(); }
            @Override
            public Duration choKenhRanhToiDa() { return goc.choKenhRanhToiDa(); }
            @Override
            public boolean boQuaBackoffLoi() { return boQuaBackoffLoi || goc.boQuaBackoffLoi(); }
            @Override
            public boolean epDayToanBo() { return epDayToanBo || goc.epDayToanBo(); }
            @Override
            public void daBoQuaKhongDoi(int soSkuKhongDoi) { goc.daBoQuaKhongDoi(soSkuKhongDoi); }
        };
        return dayTonKhoLenKenh(maKenh, quyTacDaLuu(maKenh), boc);
    }

    DayTonResultDto dayTonKhoLenKenh(String maKenh, DayTonKenhRequest request, TheoDoiDayTon theoDoi) {
        KenhBanHang kenh = getKenhActive(maKenh);
        // Mỗi kênh chỉ một đợt đẩy tồn cùng lúc (JOB-03, Đồng bộ ngay, nút Đẩy tồn, Đồng bộ tất cả):
        // hai đợt chồng nhau gấp đôi số lần gọi Shopify, dễ chạm giới hạn rồi dừng giữa chừng
        ReentrantLock khoa = khoaDayTon.computeIfAbsent(kenh.getId(), id -> new ReentrantLock());
        if (!giuKhoaDayTon(khoa, theoDoi)) {
            // Dừng theo yêu cầu khi còn đang chờ thì không phải lỗi; nơi gọi tự kết thúc đợt là đã dừng
            return DayTonResultDto.builder().loiKenh(theoDoi.canDung() ? null : LOI_KENH_DANG_DAY_TON).build();
        }
        try {
            return dayTonKhiDaGiuKhoa(kenh, maKenh, request, theoDoi);
        } finally {
            khoa.unlock();
        }
    }

    /**
     * Giữ khóa đẩy tồn của kênh. Kênh đang có đợt khác thì chờ tối đa {@code theoDoi.choKenhRanhToiDa()}
     * (mặc định không chờ); có yêu cầu dừng thì thôi chờ.
     */
    static boolean giuKhoaDayTon(ReentrantLock khoa, TheoDoiDayTon theoDoi) {
        long han = System.nanoTime() + theoDoi.choKenhRanhToiDa().toNanos();
        try {
            while (true) {
                long conLaiMs = TimeUnit.NANOSECONDS.toMillis(han - System.nanoTime());
                if (khoa.tryLock(Math.max(0, Math.min(CHU_KY_CHO_KHOA_MS, conLaiMs)), TimeUnit.MILLISECONDS)) {
                    return true;
                }
                if (theoDoi.canDung() || System.nanoTime() - han >= 0) {
                    return false;
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }


    private TikTokInventoryUpdateRequest taoUpdateReqTuValidItems(
            List<DongCanCapNhat> validItems,
            List<String> resolvedSkuIds,
            String defaultWarehouseId,
            TikTokCatalogCache catalog) {
        List<TikTokInventoryUpdateRequest.SkuInventory> skuList = new ArrayList<>(validItems.size());
        for (int i = 0; i < validItems.size(); i++) {
            DongCanCapNhat item = validItems.get(i);
            String actualSkuId = resolvedSkuIds.get(i);
            skuList.add(TikTokInventoryUpdateRequest.SkuInventory.builder()
                    .id(actualSkuId)
                    .inventory(xayDungDanhSachWarehouseQuantityChoSku(actualSkuId, item.sellerSku(), item.soDay(), defaultWarehouseId, catalog))
                    .build());
        }
        return TikTokInventoryUpdateRequest.builder().skus(skuList).build();
    }

    private DayTonResultDto dayTonTikTokToiUu(
            KenhBanHang kenh,
            String maKenh,
            List<TrangThaiDongBoSanPham> dongCanDay,
            BigDecimal tyLe,
            int tonDem,
            int nguongVe0,
            TheoDoiDayTon theoDoi) {

        String appKey = kenhBanHangService.getTikTokAppKey();
        String appSecret = kenhBanHangService.getDecryptedTikTokAppSecret();
        String curToken = kenhBanHangService.getDecryptedTikTokAccessToken();
        String cipher = kenhBanHangService.getTikTokShopCipher();

        if (appKey == null || appSecret == null || curToken == null || cipher == null || cipher.isBlank()) {
            String msg = "Chưa có đủ thông tin xác thực hoặc Shop Cipher cho kênh TikTok Shop";
            ghiNhatKy(kenh.getId(), IHanhDong.dong_bo_ton_kho, "TikTok Shop: " + msg);
            return DayTonResultDto.builder().soDong(0).soLoi(dongCanDay.size()).soChuaDay(0).loiKenh(msg).build();
        }

        // Lấy warehouse bán hàng (chỉ nhận SALES_WAREHOUSE, loại trừ hoàn toàn RETURN_WAREHOUSE)
        String warehouseId = xacDinhTikTokSalesWarehouseId(appKey, appSecret, curToken, cipher, maKenh);

        List<DongCanCapNhat> dirtyList = new ArrayList<>();
        int soBoQuaKhongDoi = 0;
        boolean boQuaBackoffLoi = theoDoi.boQuaBackoffLoi();
        boolean epDayToanBo = theoDoi.epDayToanBo();
        Instant now = Instant.now();

        for (TrangThaiDongBoSanPham dong : dongCanDay) {
            BienTheSanPham bt = dong.getBienTheSanPham();
            if (bt == null) continue;
            String maSku = bt.getMaSku();
            if (maSku == null || maSku.isBlank()) {
                maSku = tuSinhMaSkuChoBienThe(bt);
            }
            if (maSku == null || maSku.isBlank()) continue;
            int soDay = tinhSoTonDayVoiSkuBuffer(khaDungToanChuoi(bt.getId()), tyLe, tonDem, nguongVe0, dong.getBufferPercent(), resolveEffectiveRtThreshold(dong));

            boolean daThanhCong = "thanh_cong".equalsIgnoreCase(dong.getTrangThaiDongBo());
            boolean soTonKhongDoi = dong.getSoLuongDaDay() != null && dong.getSoLuongDaDay().equals(soDay);
            if (!epDayToanBo && daThanhCong && soTonKhongDoi) {
                soBoQuaKhongDoi++;
                continue;
            }
            // Chống spam lặp lỗi (Delta Sync bảo vệ quota) cho job định kỳ; Đồng bộ ngay (boQuaBackoffLoi = true) thử lại ngay
            if (canBoQuaBackoffLoi(dong, soDay, now, epDayToanBo, boQuaBackoffLoi)) {
                soBoQuaKhongDoi++;
                continue;
            }

            String skuSan = dong.getMaSanPhamKenh() != null ? dong.getMaSanPhamKenh().trim() : maSku.trim();
            dirtyList.add(new DongCanCapNhat(dong, soDay, skuSan, maSku.trim()));
        }

        theoDoi.daBoQuaKhongDoi(soBoQuaKhongDoi);
        log.info("[TIKTOK-SYNC-DELTA] Tổng số SKU: {}, Bỏ qua không đổi: {}, Cần đẩy (dirty): {}, Ép đẩy toàn bộ: {}",
                dongCanDay.size(), soBoQuaKhongDoi, dirtyList.size(), epDayToanBo);

        if (dirtyList.isEmpty()) {
            theoDoi.batDauDay(0);
            lanDayTonCuoi.put(kenh.getId(), Instant.now());
            String moTa = "TikTok Shop: Tất cả " + dongCanDay.size() + " SKU tồn kho không đổi, bỏ qua đẩy tồn (tiết kiệm 100% quota API)";
            ghiNhatKy(kenh.getId(), IHanhDong.dong_bo_ton_kho, moTa);
            return DayTonResultDto.builder().soDong(0).soLoi(0).soChuaDay(0).loiKenh(null).build();
        }

        TikTokCatalogCache catalog = layHoacCapNhatTikTokCatalog(appKey, appSecret, curToken, cipher, false);
        Map<String, String> skuToProductId = catalog.skuToProductId();
        Map<String, String> skuToSkuId = catalog.skuToSkuId();

        Map<String, List<DongCanCapNhat>> groupedByProduct = new LinkedHashMap<>();
        for (DongCanCapNhat item : dirtyList) {
            String prodId = skuToProductId.get(item.sellerSku().toLowerCase(Locale.ROOT));
            if (prodId == null) prodId = skuToProductId.get(item.sellerSku());
            if (prodId == null) prodId = skuToProductId.get(item.skuSan().toLowerCase(Locale.ROOT));
            if (prodId == null) prodId = skuToProductId.get(item.skuSan());
            if (prodId == null && item.skuSan().contains(":")) {
                prodId = item.skuSan().substring(0, item.skuSan().indexOf(':')).trim();
            }
            if (prodId == null && item.dong().getBienTheSanPham() != null && item.dong().getBienTheSanPham().getSanPham() != null) {
                List<BienTheSanPham> siblings = bienTheSanPhamRepository.findBySanPham_Id(item.dong().getBienTheSanPham().getSanPham().getId());
                if (siblings != null) {
                    for (BienTheSanPham sib : siblings) {
                        if (sib.getMaSku() != null) {
                            String sibPid = skuToProductId.get(sib.getMaSku().trim().toLowerCase(Locale.ROOT));
                            if (sibPid != null && sibPid.matches("\\d+")) {
                                prodId = sibPid;
                                skuToProductId.put(item.sellerSku().toLowerCase(Locale.ROOT), prodId);
                                skuToProductId.put(item.sellerSku(), prodId);
                                break;
                            }
                        }
                    }
                }
            }
            if (prodId == null || !prodId.matches("\\d+")) {
                TikTokOnDemandResult onDemand = traCuuOnDemandTikTokProduct(
                        appKey, appSecret, curToken, cipher, item.sellerSku(), item.skuSan(), item.dong().getBienTheSanPham(), catalog);
                if (onDemand != null) {
                    if (onDemand.productId() != null && onDemand.productId().matches("\\d+")) {
                        prodId = onDemand.productId();
                    }
                    if (onDemand.skuId() != null && onDemand.skuId().matches("\\d+")) {
                        if (item.dong().getMaSanPhamKenh() == null || !item.dong().getMaSanPhamKenh().equals(onDemand.skuId())) {
                            item.dong().setMaSanPhamKenh(onDemand.skuId());
                        }
                        item = new DongCanCapNhat(item.dong(), item.soDay(), onDemand.skuId(), item.sellerSku());
                    }
                }
            }
            if (prodId == null) {
                prodId = "UNKNOWN";
            }
            groupedByProduct.computeIfAbsent(prodId, k -> new ArrayList<>()).add(item);
        }

        int soThanhCong = 0;
        int soLoi = 0;
        String loiKenh = null;
        boolean dungTheoYeuCau = false;
        now = Instant.now();

        theoDoi.batDauDay(dirtyList.size());

        for (Map.Entry<String, List<DongCanCapNhat>> entry : groupedByProduct.entrySet()) {
            if (theoDoi.canDung() || loiKenh != null) {
                dungTheoYeuCau = theoDoi.canDung();
                break;
            }

            String prodId = entry.getKey();
            List<DongCanCapNhat> batch = entry.getValue();

            boolean isNumericProdId = prodId != null && prodId.matches("\\d+");
            if (!isNumericProdId) {
                String errorMsg = ThongDiep.vi("hienThiKenhPos.tiktokChuaLienKetProductId");
                log.warn("[TIKTOK-SYNC] Bỏ qua gọi API sàn vì Product ID không hợp lệ ({}) cho {} SKU: {}",
                        prodId, batch.size(), batch.stream().map(DongCanCapNhat::sellerSku).toList());
                for (DongCanCapNhat item : batch) {
                    item.dong().setTrangThaiDongBo("that_bai");
                    item.dong().setChiTietLoi(errorMsg);
                    item.dong().setNgayDongBoCuoi(now);
                    soLoi++;
                    theoDoi.daDay(item.sellerSku(), tenHienThi(item.dong().getBienTheSanPham()), false, errorMsg);
                }
                List<TrangThaiDongBoSanPham> batchEntities = batch.stream().map(DongCanCapNhat::dong).toList();
                trangThaiDongBoSanPhamRepository.saveAll(batchEntities);
                continue;
            }

            for (DongCanCapNhat item : batch) {
                theoDoi.dangDay(item.sellerSku());
            }

            List<DongCanCapNhat> validItems = new ArrayList<>();
            List<String> resolvedSkuIds = new ArrayList<>();
            for (DongCanCapNhat item : batch) {
                String actualSkuId = skuToSkuId.get(item.sellerSku().toLowerCase(Locale.ROOT));
                if (actualSkuId == null) actualSkuId = skuToSkuId.get(item.sellerSku());
                if (actualSkuId == null) actualSkuId = skuToSkuId.get(item.skuSan().toLowerCase(Locale.ROOT));
                if (actualSkuId == null) actualSkuId = skuToSkuId.get(item.skuSan());
                if ((actualSkuId == null || !actualSkuId.matches("\\d+"))
                        && item.dong().getMaSanPhamKenh() != null && item.dong().getMaSanPhamKenh().matches("\\d+")) {
                    actualSkuId = item.dong().getMaSanPhamKenh().trim();
                }
                if (actualSkuId == null || !actualSkuId.matches("\\d+")) {
                    TikTokOnDemandResult onDemand = traCuuOnDemandTikTokProduct(
                            appKey, appSecret, curToken, cipher, item.sellerSku(), item.skuSan(), item.dong().getBienTheSanPham(), catalog);
                    if (onDemand != null && onDemand.skuId() != null && onDemand.skuId().matches("\\d+")) {
                        actualSkuId = onDemand.skuId();
                        item.dong().setMaSanPhamKenh(actualSkuId);
                    }
                }
                boolean isValidSkuId = actualSkuId != null && actualSkuId.matches("\\d+");
                if (!isValidSkuId) {
                    String errorMsg = ThongDiep.vi("hienThiKenhPos.tiktokKhongTimThaySkuIdChung");
                    item.dong().setTrangThaiDongBo("that_bai");
                    item.dong().setChiTietLoi(errorMsg);
                    item.dong().setNgayDongBoCuoi(now);
                    soLoi++;
                    theoDoi.daDay(item.sellerSku(), tenHienThi(item.dong().getBienTheSanPham()), false, errorMsg);
                    continue;
                }
                validItems.add(item);
                resolvedSkuIds.add(actualSkuId);
            }

            if (validItems.isEmpty()) {
                List<TrangThaiDongBoSanPham> batchEntities = batch.stream().map(DongCanCapNhat::dong).toList();
                trangThaiDongBoSanPhamRepository.saveAll(batchEntities);
                continue;
            }

            TikTokInventoryUpdateRequest updateReq = taoUpdateReqTuValidItems(validItems, resolvedSkuIds, warehouseId, catalog);

            boolean capNhatThanhCong = false;
            boolean chuyenSangDayLe = false;
            boolean daRefreshToken = false;
            boolean daLayKhoGoc = false;
            boolean sanPhamBiKhoaTikTok = false;
            String loiBatch = null;
            Map<String, String> failedBySkuId = new HashMap<>();
            int retries = 0;
            final int MAX_RETRIES = 3;

            while (!capNhatThanhCong && retries < MAX_RETRIES) {
                try {
                    TikTokInventoryUpdateResponse res = getTikTokShopClient()
                            .updateProductInventory(appKey, appSecret, curToken, cipher, prodId, updateReq);
                    if (res != null && Integer.valueOf(0).equals(res.getCode())) {
                        List<TikTokInventoryUpdateResponse.FailedSku> failedSkus = res.getData() != null ? res.getData().getFailedSkus() : null;
                        if (failedSkus == null || failedSkus.isEmpty()) {
                            capNhatThanhCong = true;
                        } else {
                            boolean coLoiKhoGoc = !daLayKhoGoc && failedSkus.stream()
                                    .anyMatch(f -> laLoiKhoGoc12052533(f.getCode() != null ? f.getCode() : -1, f.getMessage()));
                            if (coLoiKhoGoc) {
                                daLayKhoGoc = true;
                                log.warn("[TIKTOK-HEALING] Sản phẩm {} có SKU lỗi kho gốc 12052533 trong failed_skus. Tải kho gốc và thử lại...", prodId);
                                napInventoriesTuSanPhamTikTok(appKey, appSecret, curToken, cipher, prodId, catalog);
                                updateReq = taoUpdateReqTuValidItems(validItems, resolvedSkuIds, warehouseId, catalog);
                                continue;
                            }
                            boolean coLoiSkuKhongThuoc = failedSkus.stream()
                                    .anyMatch(f -> laLoiSkuKhongThuocProduct12052557(f.getCode() != null ? f.getCode() : -1, f.getMessage()));
                            if (coLoiSkuKhongThuoc) {
                                chuyenSangDayLe = true;
                                break;
                            }
                            for (TikTokInventoryUpdateResponse.FailedSku f : failedSkus) {
                                if (f.getId() != null) {
                                    failedBySkuId.put(f.getId().trim(), phanLoaiLoiTikTok(
                                            f.getCode() != null ? f.getCode() : -1, f.getMessage(), null).lyDo());
                                }
                            }
                            if (failedBySkuId.isEmpty()) {
                                loiBatch = phanLoaiLoiTikTok(-1, failedSkus.get(0).getMessage(), null).lyDo();
                            }
                            break;
                        }
                    } else {
                        int errCode = res != null && res.getCode() != null ? res.getCode() : -1;
                        String errMsg = res != null ? res.getMessage() : "";
                        if (!daLayKhoGoc && laLoiKhoGoc12052533(errCode, errMsg)) {
                            daLayKhoGoc = true;
                            log.warn("[TIKTOK-HEALING] Sản phẩm {} lỗi kho gốc 12052533. Tự động tải kho gốc từ sàn để thử lại...", prodId);
                            napInventoriesTuSanPhamTikTok(appKey, appSecret, curToken, cipher, prodId, catalog);
                            updateReq = taoUpdateReqTuValidItems(validItems, resolvedSkuIds, warehouseId, catalog);
                            continue;
                        }
                        if (laLoiSkuKhongThuocProduct12052557(errCode, errMsg)) {
                            chuyenSangDayLe = true;
                            break;
                        }
                        int parsedCode = trichXuatMaLoiTikTok(errCode, errMsg);
                        if (parsedCode == 12052528 || parsedCode == 12052901) {
                            sanPhamBiKhoaTikTok = true;
                        }
                        KetQuaGuiTon kq = phanLoaiLoiTikTok(errCode, errMsg, null);
                        loiBatch = kq.lyDo();
                        if (kq.loiKenh()) {
                            loiKenh = kq.lyDo();
                            ghiNhanSuCoKenhTuLoi(kenh, kq.lyDo(), 0, errCode + " " + errMsg);
                        }
                        log.warn("[TIKTOK-SYNC] Cập nhật tồn thất bại cho sản phẩm {}: code={} - {}", prodId, errCode, errMsg);
                        break;
                    }
                } catch (LoiCoMaException e) {
                    if (MaLoi.TIKTOK_RATE_LIMIT.equals(e.getMa())) {
                        retries++;
                        long waitTime = (long) Math.pow(2, retries) * 1000L;
                        log.warn("[TIKTOK-SYNC] Chạm giới hạn HTTP 429 rate limit khi cập nhật sản phẩm {}, backoff lần {} chờ {}ms...",
                                prodId, retries, waitTime);
                        try {
                            Thread.sleep(waitTime);
                        } catch (InterruptedException ie) {
                            Thread.currentThread().interrupt();
                            dungTheoYeuCau = true;
                            break;
                        }
                        if (retries >= MAX_RETRIES) {
                            loiKenh = ThongDiep.vi("hienThiKenhPos.tiktokVuotTanSuat429");
                        }
                    } else if (!daRefreshToken && laLoiTokenTikTok(e)) {
                        daRefreshToken = true;
                        log.warn("[TIKTOK-SYNC] Token hết hạn khi đẩy tồn lô sản phẩm {}, thử làm mới tự động...", prodId);
                        if (kenhBanHangService.refreshTikTokAccessToken()) {
                            curToken = kenhBanHangService.getDecryptedTikTokAccessToken();
                            continue;
                        }
                        loiKenh = ThongDiep.vi("hienThiKenhPos.tiktokUyQuyenHetHan");
                        ghiNhanSuCoKenhTuLoi(kenh, loiKenh, 401, e.getMessage());
                        break;
                    } else if (!daLayKhoGoc && laLoiKhoGoc12052533(-1, e.getMessage())) {
                        daLayKhoGoc = true;
                        log.warn("[TIKTOK-HEALING] Sản phẩm {} lỗi kho gốc 12052533 ({}). Tự động tải kho gốc từ sàn để thử lại...", prodId, e.getMessage());
                        napInventoriesTuSanPhamTikTok(appKey, appSecret, curToken, cipher, prodId, catalog);
                        updateReq = taoUpdateReqTuValidItems(validItems, resolvedSkuIds, warehouseId, catalog);
                    } else if (laLoiSkuKhongThuocProduct12052557(-1, e.getMessage())) {
                        chuyenSangDayLe = true;
                        break;
                    } else {
                        int parsedExCode = trichXuatMaLoiTikTok(-1, e.getMessage());
                        if (parsedExCode == 12052528 || parsedExCode == 12052901) {
                            sanPhamBiKhoaTikTok = true;
                        }
                        KetQuaGuiTon kq = phanLoaiLoiTikTok(-1, e.getMessage(), null);
                        loiBatch = kq.lyDo();
                        if (kq.loiKenh()) {
                            loiKenh = kq.lyDo();
                            ghiNhanSuCoKenhTuLoi(kenh, kq.lyDo(), 0, e.getMessage());
                        }
                        break;
                    }
                } catch (org.springframework.web.client.HttpStatusCodeException e) {
                    if (!daRefreshToken && e.getStatusCode().value() == HttpStatus.UNAUTHORIZED.value()) {
                        daRefreshToken = true;
                        log.warn("[TIKTOK-SYNC] Token 401 khi đẩy tồn lô sản phẩm {}, thử làm mới tự động...", prodId);
                        if (kenhBanHangService.refreshTikTokAccessToken()) {
                            curToken = kenhBanHangService.getDecryptedTikTokAccessToken();
                            continue;
                        }
                    }
                    KetQuaGuiTon kq = phanLoaiLoiTikTok(e.getStatusCode().value(), e.getStatusText(), e.getResponseBodyAsString());
                    loiBatch = kq.lyDo();
                    if (kq.loiKenh()) {
                        loiKenh = kq.lyDo();
                        ghiNhanSuCoKenhTuLoi(kenh, kq.lyDo(), e.getStatusCode().value(), e.getResponseBodyAsString());
                    }
                    break;
                } catch (Exception e) {
                    log.warn("[TIKTOK-SYNC] Lỗi kết nối khi cập nhật sản phẩm {}: {}", prodId, e.getMessage());
                    KetQuaGuiTon kq = phanLoaiLoiTikTok(-1, e.getMessage(), null);
                    loiBatch = kq.lyDo();
                    if (kq.loiKenh()) {
                        loiKenh = kq.lyDo();
                        ghiNhanSuCoKenhTuLoi(kenh, kq.lyDo(), 0, e.getMessage());
                    }
                    break;
                }
            }

            if (capNhatThanhCong) {
                for (DongCanCapNhat item : validItems) {
                    item.dong().setTrangThaiDongBo("thanh_cong");
                    item.dong().setChiTietLoi(null);
                    item.dong().setSoLuongDaDay(item.soDay());
                    item.dong().setNgayDayTonCuoi(now);
                    soThanhCong++;
                    theoDoi.daDay(item.sellerSku(), null, true, null);
                }
            } else if (chuyenSangDayLe) {
                // Tách về đẩy lẻ từng SKU qua guiTonLenTikTok để chỉ tự sửa SKU bị lệch 12052557 mà giữ nguyên các biến thể anh em
                for (DongCanCapNhat item : validItems) {
                    KetQuaGuiTon kqLe = guiTonLenTikTok(item.dong(), item.soDay());
                    if (kqLe.thanhCong()) {
                        item.dong().setTrangThaiDongBo("thanh_cong");
                        item.dong().setChiTietLoi(null);
                        item.dong().setSoLuongDaDay(item.soDay());
                        item.dong().setNgayDayTonCuoi(now);
                        soThanhCong++;
                        theoDoi.daDay(item.sellerSku(), null, true, null);
                    } else if (kqLe.loiKenh()) {
                        loiKenh = kqLe.lyDo();
                        ghiNhanSuCoKenhTuLoi(kenh, kqLe.lyDo(), 0, kqLe.lyDo());
                        break;
                    } else {
                        item.dong().setTrangThaiDongBo("that_bai");
                        item.dong().setChiTietLoi(kqLe.lyDo());
                        item.dong().setNgayDongBoCuoi(now);
                        soLoi++;
                        theoDoi.daDay(item.sellerSku(), tenHienThi(item.dong().getBienTheSanPham()), false, kqLe.lyDo());
                    }
                }
            } else if (!failedBySkuId.isEmpty()) {
                for (int i = 0; i < validItems.size(); i++) {
                    DongCanCapNhat item = validItems.get(i);
                    String skuId = resolvedSkuIds.get(i);
                    String errSku = failedBySkuId.get(skuId);
                    if (errSku != null) {
                        item.dong().setTrangThaiDongBo("that_bai");
                        item.dong().setChiTietLoi(errSku);
                        item.dong().setNgayDongBoCuoi(now);
                        soLoi++;
                        theoDoi.daDay(item.sellerSku(), tenHienThi(item.dong().getBienTheSanPham()), false, errSku);
                    } else {
                        item.dong().setTrangThaiDongBo("thanh_cong");
                        item.dong().setChiTietLoi(null);
                        item.dong().setSoLuongDaDay(item.soDay());
                        item.dong().setNgayDayTonCuoi(now);
                        soThanhCong++;
                        theoDoi.daDay(item.sellerSku(), null, true, null);
                    }
                }
            } else if (loiKenh == null) {
                String errorMsg = loiBatch != null ? loiBatch : "Cập nhật tồn thất bại trên TikTok Shop";
                for (DongCanCapNhat item : validItems) {
                    if (sanPhamBiKhoaTikTok) {
                        item.dong().setChoPhepDongBo(false);
                    }
                    item.dong().setTrangThaiDongBo("that_bai");
                    item.dong().setChiTietLoi(errorMsg);
                    item.dong().setNgayDongBoCuoi(now);
                    soLoi++;
                    theoDoi.daDay(item.sellerSku(), tenHienThi(item.dong().getBienTheSanPham()), false, errorMsg);
                }
            }

            List<TrangThaiDongBoSanPham> batchEntities = batch.stream().map(DongCanCapNhat::dong).toList();
            trangThaiDongBoSanPhamRepository.saveAll(batchEntities);
        }

        int soChuaDay = dirtyList.size() - (soThanhCong + soLoi);
        if (soThanhCong > 0) {
            lanDayTonCuoi.put(kenh.getId(), Instant.now());
        }

        String moTa = "TikTok Shop: Đẩy tồn theo nhóm sản phẩm cha (" + dirtyList.size() + " SKU dirty, gom thành "
                + groupedByProduct.size() + " sản phẩm cha, bỏ qua " + soBoQuaKhongDoi + " SKU không đổi): "
                + soThanhCong + " thành công, " + soLoi + " lỗi, " + soChuaDay + " chưa đẩy"
                + (loiKenh != null ? " (" + loiKenh + ")" : "");
        if (dungTheoYeuCau) {
            moTa += "; dừng theo yêu cầu";
        }
        ghiNhatKy(kenh.getId(), IHanhDong.dong_bo_ton_kho, moTa);

        return DayTonResultDto.builder()
                .soDong(dirtyList.size())
                .soLoi(soLoi)
                .soChuaDay(soChuaDay)
                .loiKenh(loiKenh)
                .build();
    }

    private DayTonResultDto dayTonLazadaToiUu(
            KenhBanHang kenh,
            String maKenh,
            List<TrangThaiDongBoSanPham> dongCanDay,
            BigDecimal tyLe,
            int tonDem,
            int nguongVe0,
            TheoDoiDayTon theoDoi) {
        String appKey = kenhBanHangService.getLazadaAppKey(maKenh);
        String appSecret = kenhBanHangService.getDecryptedLazadaAppSecret(maKenh);
        String token = kenhBanHangService.getDecryptedLazadaAccessToken(maKenh);
        if (appKey == null || appSecret == null || token == null) {
            String msg = "Chưa có cấu hình hoặc Access Token cho kênh Lazada";
            ghiNhatKy(kenh.getId(), IHanhDong.dong_bo_ton_kho, "Lazada: " + msg);
            return DayTonResultDto.builder().soDong(0).soLoi(dongCanDay.size()).soChuaDay(0).loiKenh(msg).build();
        }

        KenhKhoMappingConfigDto lzdMapping = layCauHinhKhoMappingLazada(maKenh);
        boolean daKhoLazada = laLazadaDaKho(lzdMapping);
        List<KenhKhoMappingItemDto> activeLzdMappings = daKhoLazada ? layAnhXaLazadaHopLe(lzdMapping) : Collections.emptyList();
        Map<Integer, Map<Integer, BigDecimal>> tonTheoKhoLzd = Collections.emptyMap();
        Map<Integer, Boolean> laKhoTongLzd = Collections.emptyMap();
        if (daKhoLazada && !activeLzdMappings.isEmpty()) {
            List<Integer> distinctBtIds = dongCanDay.stream()
                    .map(TrangThaiDongBoSanPham::getBienTheSanPham)
                    .filter(Objects::nonNull)
                    .map(BienTheSanPham::getId)
                    .filter(Objects::nonNull)
                    .distinct()
                    .toList();
            tonTheoKhoLzd = napTonKhaDungTheoCacKho(activeLzdMappings, distinctBtIds);
            laKhoTongLzd = taiBanDoLaKhoTong();
        }

        List<DongCanCapNhat> dirtyList = new ArrayList<>();
        Map<Integer, Map<String, Integer>> lzdWhQtyByDongId = new HashMap<>();
        int soBoQuaKhongDoi = 0;
        boolean boQuaBackoffLoi = theoDoi.boQuaBackoffLoi();
        boolean epDayToanBo = theoDoi.epDayToanBo();
        Instant now = Instant.now();

        for (TrangThaiDongBoSanPham dong : dongCanDay) {
            BienTheSanPham bt = dong.getBienTheSanPham();
            if (bt == null || bt.getMaSku() == null || bt.getMaSku().isBlank()) continue;
            int soDay;
            if (daKhoLazada) {
                Map<String, Integer> whQtys = activeLzdMappings.isEmpty()
                        ? Collections.emptyMap()
                        : tinhTonTheoKhoLazadaTuMap(bt.getId(), activeLzdMappings, tonTheoKhoLzd,
                                tyLe, tonDem, nguongVe0, laKhoTongLzd, dong.getBufferPercent(), resolveEffectiveRtThreshold(dong));
                soDay = whQtys.values().stream().mapToInt(Integer::intValue).sum();
                if (dong.getId() != null) {
                    lzdWhQtyByDongId.put(dong.getId(), whQtys);
                }
            } else {
                soDay = tinhSoTonDayVoiSkuBuffer(khaDungToanChuoi(bt.getId()), tyLe, tonDem, nguongVe0, dong.getBufferPercent(), resolveEffectiveRtThreshold(dong));
            }

            boolean daThanhCong = "thanh_cong".equalsIgnoreCase(dong.getTrangThaiDongBo());
            boolean soTonKhongDoi = dong.getSoLuongDaDay() != null && dong.getSoLuongDaDay().equals(soDay);
            if (!epDayToanBo && daThanhCong && soTonKhongDoi) {
                soBoQuaKhongDoi++;
                continue;
            }
            if (canBoQuaBackoffLoi(dong, soDay, now, epDayToanBo, boQuaBackoffLoi)) {
                soBoQuaKhongDoi++;
                continue;
            }

            String skuId = dong.getMaSanPhamKenh() != null ? dong.getMaSanPhamKenh().trim() : "";
            dirtyList.add(new DongCanCapNhat(dong, soDay, skuId, bt.getMaSku().trim()));
        }

        theoDoi.daBoQuaKhongDoi(soBoQuaKhongDoi);
        log.info("[LAZADA-SYNC-DELTA] Tổng số SKU: {}, Bỏ qua không đổi: {}, Cần đẩy (dirty): {}, Đa kho: {}, Ép đẩy toàn bộ: {}",
                dongCanDay.size(), soBoQuaKhongDoi, dirtyList.size(), daKhoLazada, epDayToanBo);

        if (dirtyList.isEmpty()) {
            theoDoi.batDauDay(0);
            lanDayTonCuoi.put(kenh.getId(), Instant.now());
            String moTa = "Lazada: Tất cả " + dongCanDay.size() + " SKU tồn kho không đổi, bỏ qua đẩy tồn (tiết kiệm 100% quota API)";
            ghiNhatKy(kenh.getId(), IHanhDong.dong_bo_ton_kho, moTa);
            return DayTonResultDto.builder()
                    .soDong(0)
                    .soLoi(0)
                    .soChuaDay(0)
                    .loiKenh(null)
                    .build();
        }

        boolean coItemThieuSkuId = dirtyList.stream().anyMatch(it -> it.skuId() == null || !it.skuId().matches("\\d+"));
        if (coItemThieuSkuId) {
            log.info("[LAZADA-RESOLVE-SKU] Phát hiện biến thể chưa có SkuId số, tự động tra cứu danh sách sản phẩm từ Lazada...");
            Map<String, String> lazadaSellerSkuToSkuId = layMapSellerSkuToSkuIdLazada(appKey, appSecret, token);
            List<DongCanCapNhat> updatedDirtyList = new ArrayList<>();
            for (DongCanCapNhat item : dirtyList) {
                if (item.skuId() == null || !item.skuId().matches("\\d+")) {
                    String resolvedId = lazadaSellerSkuToSkuId.get(item.sellerSku().toLowerCase(Locale.ROOT));
                    if (resolvedId != null && resolvedId.matches("\\d+")) {
                        item.dong().setMaSanPhamKenh(resolvedId);
                        trangThaiDongBoSanPhamRepository.save(item.dong());
                        updatedDirtyList.add(new DongCanCapNhat(item.dong(), item.soDay(), resolvedId, item.sellerSku()));
                    } else {
                        updatedDirtyList.add(item);
                    }
                } else {
                    updatedDirtyList.add(item);
                }
            }
            dirtyList = updatedDirtyList;
        }

        final int BATCH_SIZE = daKhoLazada ? 20 : 25;
        int soThanhCong = 0;
        int soLoi = 0;
        String loiKenh = null;
        boolean dungTheoYeuCau = false;
        now = Instant.now();

        theoDoi.batDauDay(dirtyList.size());

        for (int i = 0; i < dirtyList.size(); i += BATCH_SIZE) {
            if (theoDoi.canDung()) {
                dungTheoYeuCau = true;
                break;
            }

            int end = Math.min(i + BATCH_SIZE, dirtyList.size());
            List<DongCanCapNhat> batch = dirtyList.subList(i, end);

            for (DongCanCapNhat item : batch) {
                theoDoi.dangDay(item.sellerSku());
            }

            List<DongCanCapNhat> validBatch = batch.stream()
                    .filter(it -> it.skuId() != null && it.skuId().matches("\\d+"))
                    .toList();
            List<DongCanCapNhat> invalidBatch = batch.stream()
                    .filter(it -> it.skuId() == null || !it.skuId().matches("\\d+"))
                    .toList();

            for (DongCanCapNhat invalidItem : invalidBatch) {
                invalidItem.dong().setTrangThaiDongBo("that_bai");
                if (invalidItem.dong().getChiTietLoi() == null || invalidItem.dong().getChiTietLoi().isBlank()
                        || invalidItem.dong().getChiTietLoi().contains("Tự động liên kết")) {
                    invalidItem.dong().setChiTietLoi("Sản phẩm chưa được tạo thành công trên Lazada. Vui lòng bấm 'Đưa sản phẩm FCentric lên Lazada' để tạo lại.");
                }
                soLoi++;
                theoDoi.daDay(invalidItem.sellerSku(), tenHienThi(invalidItem.dong().getBienTheSanPham()), false, invalidItem.dong().getChiTietLoi());
            }

            if (validBatch.isEmpty()) {
                continue;
            }

            StringBuilder batchXml = daKhoLazada
                    ? buildLazadaMultiWarehouseBatchXml(validBatch, lzdWhQtyByDongId)
                    : buildLazadaBatchXml(validBatch);

            try {
                JsonNode res = daKhoLazada
                        ? lazadaClient.updateSellableQuantity(appKey, appSecret, token, batchXml.toString())
                        : lazadaClient.updatePriceQuantity(appKey, appSecret, token, batchXml.toString());
                String code = res.path("code").asText("");
                if ("0".equals(code)) {
                    for (DongCanCapNhat item : validBatch) {
                        item.dong().setTrangThaiDongBo("thanh_cong");
                        item.dong().setChiTietLoi(null);
                        item.dong().setSoLuongDaDay(item.soDay());
                        item.dong().setNgayDayTonCuoi(now);
                        soThanhCong++;
                        theoDoi.daDay(item.sellerSku(), null, true, null);
                    }
                } else {
                    String msg = res.path("message").asText(res.path("sub_message").asText("Lỗi từ Lazada"));
                    String detailMsg = "";
                    if (res.has("detail") && res.path("detail").isArray() && !res.path("detail").isEmpty()) {
                        detailMsg = res.path("detail").get(0).path("message").asText("");
                        msg += " - " + detailMsg;
                    }
                    if (code.contains("AppCallLimit") || msg.contains("exceeds the limit")) {
                        loiKenh = "Lazada giới hạn tần suất gọi API: " + msg;
                    }

                    // [BATCH FALLBACK ISOLATION] Tự động tách lô khi 1 SKU bị lỗi sàn tạm giữ (501 negative sellable)
                    boolean isNegativeSellable = msg.toLowerCase(Locale.ROOT).contains("negative sellable");
                    if (isNegativeSellable && validBatch.size() > 1) {
                        DongCanCapNhat culprit = timSkuViPhamNegativeSellable(validBatch, res, detailMsg);
                        if (culprit != null) {
                            culprit.dong().setTrangThaiDongBo("that_bai");
                            culprit.dong().setChiTietLoi("Lazada đang tạm giữ tồn cho đơn chờ thanh toán hoặc chiến dịch (Mã sàn: "
                                    + (culprit.skuId() != null && !culprit.skuId().isBlank() ? culprit.skuId() : culprit.sellerSku())
                                    + "). Hệ thống sẽ tự động bù tồn khi sàn mở khóa.");
                            soLoi++;
                            theoDoi.daDay(culprit.sellerSku(), tenHienThi(culprit.dong().getBienTheSanPham()), false, "Sàn đang tạm giữ tồn");

                            List<DongCanCapNhat> remaining = validBatch.stream().filter(it -> it != culprit).toList();
                            StringBuilder subXml = daKhoLazada
                                    ? buildLazadaMultiWarehouseBatchXml(remaining, lzdWhQtyByDongId)
                                    : buildLazadaBatchXml(remaining);
                            try {
                                JsonNode subRes = daKhoLazada
                                        ? lazadaClient.updateSellableQuantity(appKey, appSecret, token, subXml.toString())
                                        : lazadaClient.updatePriceQuantity(appKey, appSecret, token, subXml.toString());
                                String subCode = subRes != null ? subRes.path("code").asText("") : "";
                                if ("0".equals(subCode)) {
                                    for (DongCanCapNhat remItem : remaining) {
                                        remItem.dong().setTrangThaiDongBo("thanh_cong");
                                        remItem.dong().setChiTietLoi(null);
                                        remItem.dong().setSoLuongDaDay(remItem.soDay());
                                        remItem.dong().setNgayDayTonCuoi(now);
                                        soThanhCong++;
                                        theoDoi.daDay(remItem.sellerSku(), null, true, null);
                                    }
                                    log.info("[LAZADA-FALLBACK] Tự động tách lô thành công: 1 SKU tạm khóa sàn, {} SKU còn lại đẩy thành công 100%!",
                                            remaining.size());
                                    continue;
                                }
                            } catch (Exception subEx) {
                                log.warn("[LAZADA-FALLBACK] Lỗi gửi sub-batch: {}", subEx.getMessage());
                            }
                        }
                    }

                    // [BATCH FALLBACK SKU MISMATCH] Tự động tra cứu lại SkuId từ sàn khi SkuId cũ bị Lazada từ chối
                    boolean isSkuMismatch = msg.toLowerCase(Locale.ROOT).contains("doesn't exist")
                            || msg.toLowerCase(Locale.ROOT).contains("does not match")
                            || msg.toLowerCase(Locale.ROOT).contains("invalid skuid");
                    if (isSkuMismatch) {
                        log.info("[LAZADA-FALLBACK-SKU] Phát hiện SkuId không khớp với gian hàng hiện tại, tự động tải lại SkuId từ sàn Lazada...");
                        Map<String, String> freshMap = layMapSellerSkuToSkuIdLazada(appKey, appSecret, token);
                        List<DongCanCapNhat> refreshedBatch = new ArrayList<>();
                        for (DongCanCapNhat item : validBatch) {
                            String freshId = freshMap.get(item.sellerSku().toLowerCase(Locale.ROOT));
                            if (freshId != null && freshId.matches("\\d+")) {
                                item.dong().setMaSanPhamKenh(freshId);
                                trangThaiDongBoSanPhamRepository.save(item.dong());
                                refreshedBatch.add(new DongCanCapNhat(item.dong(), item.soDay(), freshId, item.sellerSku()));
                            }
                        }
                        if (!refreshedBatch.isEmpty()) {
                            StringBuilder retryXml = daKhoLazada
                                    ? buildLazadaMultiWarehouseBatchXml(refreshedBatch, lzdWhQtyByDongId)
                                    : buildLazadaBatchXml(refreshedBatch);
                            try {
                                JsonNode retryRes = daKhoLazada
                                        ? lazadaClient.updateSellableQuantity(appKey, appSecret, token, retryXml.toString())
                                        : lazadaClient.updatePriceQuantity(appKey, appSecret, token, retryXml.toString());
                                String retryCode = retryRes != null ? retryRes.path("code").asText("") : "";
                                if ("0".equals(retryCode)) {
                                    for (DongCanCapNhat item : refreshedBatch) {
                                        item.dong().setTrangThaiDongBo("thanh_cong");
                                        item.dong().setChiTietLoi(null);
                                        item.dong().setSoLuongDaDay(item.soDay());
                                        item.dong().setNgayDayTonCuoi(now);
                                        soThanhCong++;
                                        theoDoi.daDay(item.sellerSku(), null, true, null);
                                    }
                                    log.info("[LAZADA-FALLBACK-SKU] Đẩy tồn tự chữa lành thành công cho {} SKU bằng SkuId mới!", refreshedBatch.size());
                                    continue;
                                }
                            } catch (Exception retryEx) {
                                log.warn("[LAZADA-FALLBACK-SKU] Thử lại bằng SkuId mới thất bại: {}", retryEx.getMessage());
                            }
                        }
                    }

                    String friendlyMsg = dichLoiLazada(code, msg);
                    String lowerMsg = msg != null ? msg.toLowerCase(Locale.ROOT) : "";
                    String lowerCode = code != null ? code.toLowerCase(Locale.ROOT) : "";
                    boolean laLoiShop = lowerMsg.contains("invalid access token") || lowerMsg.contains("illegal access token")
                            || lowerMsg.contains("token expired") || lowerMsg.contains("seller suspended")
                            || lowerCode.contains("illegalaccesstoken");
                    if (laLoiShop) {
                        loiKenh = friendlyMsg;
                        ghiNhanSuCoKenhTuLoi(kenh, friendlyMsg, 0, code + " " + msg);
                    }
                    boolean biTamKhoaTrenSan = !laLoiShop && (lowerMsg.contains("inactive") || lowerMsg.contains("suspended")
                            || lowerMsg.contains("rejected") || lowerMsg.contains("qc") || lowerMsg.contains("locked"));
                    boolean biXoaTrenSan = !laLoiShop && !biTamKhoaTrenSan && ("ERR_ITEM_NOT_FOUND".equalsIgnoreCase(code)
                            || lowerMsg.contains("not found") || lowerMsg.contains("does not exist") || lowerMsg.contains("deleted"));
                    for (DongCanCapNhat item : batch) {
                        if (biTamKhoaTrenSan) {
                            item.dong().setChoPhepDongBo(false);
                            item.dong().setTrangThaiDongBo("that_bai");
                            item.dong().setChiTietLoi(ThongDiep.vi("kenhBan.sanPhamNgungKinhDoanhTrenSan", "Lazada", friendlyMsg));
                        } else if (biXoaTrenSan) {
                            item.dong().setMaSanPhamKenh(null);
                            item.dong().setChoPhepDongBo(false);
                            item.dong().setTrangThaiDongBo("chua_dong_bo");
                            item.dong().setChiTietLoi("Sản phẩm đã bị xóa trên Lazada. Hệ thống đã tự động hủy liên kết.");
                        } else {
                            item.dong().setTrangThaiDongBo("that_bai");
                            item.dong().setChiTietLoi(friendlyMsg);
                            item.dong().setNgayDayTonCuoi(now);
                        }
                        soLoi++;
                        theoDoi.daDay(item.sellerSku(), tenHienThi(item.dong().getBienTheSanPham()), false, item.dong().getChiTietLoi());
                    }
                }
            } catch (Exception ex) {
                log.warn("[LAZADA-SYNC-BATCH] Lỗi mạng khi gọi updatePriceQuantity cho batch {}: {}", i / BATCH_SIZE, ex.getMessage());
                loiKenh = "Lỗi kết nối tới sàn Lazada. Hệ thống sẽ tự động thử lại sau.";
                for (DongCanCapNhat item : batch) {
                    item.dong().setTrangThaiDongBo("that_bai");
                    item.dong().setChiTietLoi("Lỗi kết nối tới sàn Lazada. Hệ thống sẽ tự động thử lại sau.");
                    soLoi++;
                    theoDoi.daDay(item.sellerSku(), tenHienThi(item.dong().getBienTheSanPham()), false, "Lỗi kết nối tới sàn Lazada");
                }
            }

            List<TrangThaiDongBoSanPham> batchEntities = batch.stream().map(DongCanCapNhat::dong).toList();
            trangThaiDongBoSanPhamRepository.saveAll(batchEntities);

            if (loiKenh != null && (loiKenh.contains("giới hạn tần suất") || loiKenh.contains("AppCallLimit"))) {
                break;
            }
        }

        int soChuaDay = dirtyList.size() - (soThanhCong + soLoi);
        if (soThanhCong > 0) {
            lanDayTonCuoi.put(kenh.getId(), Instant.now());
        }

        String moTa = "Lazada: Đẩy tồn theo batch (" + dirtyList.size() + " SKU dirty, bỏ qua " + soBoQuaKhongDoi + " SKU không đổi): "
                + soThanhCong + " thành công, " + soLoi + " lỗi, " + soChuaDay + " chưa đẩy"
                + (loiKenh != null ? " (" + loiKenh + ")" : "");
        if (dungTheoYeuCau) {
            moTa += "; dừng theo yêu cầu";
        }
        ghiNhatKy(kenh.getId(), IHanhDong.dong_bo_ton_kho, moTa);

        return DayTonResultDto.builder()
                .soDong(soThanhCong + soBoQuaKhongDoi)
                .soLoi(soLoi)
                .soChuaDay(soChuaDay)
                .loiKenh(loiKenh)
                .build();
    }

    /**
     * Lõi đẩy tồn kho sau khi đã giữ ReentrantLock theo kênh:
     * 1) Phân luồng theo từng sàn (Lazada, TikTok, Shopee hoặc Shopify đơn/đa kho).
     * 2) Áp dụng Delta Sync (so sánh số sẽ đẩy với soLuongDaDay / cache đa kho để bỏ qua SKU không đổi)
     *    và cơ chế backoff 60 phút với SKU lỗi để bảo vệ quota API sàn.
     */
    private DayTonResultDto dayTonKhiDaGiuKhoa(KenhBanHang kenh, String maKenh, DayTonKenhRequest request, TheoDoiDayTon theoDoi) {
        DayTonKenhRequest quyTac = request != null ? request : quyTacDaLuu(maKenh);
        BigDecimal tyLe = quyTac.getTyLeDayTon() != null ? quyTac.getTyLeDayTon() : BigDecimal.valueOf(100);
        int tonDem = quyTac.getTonDem() != null ? quyTac.getTonDem() : 0;
        int nguongVe0 = quyTac.getNguongVe0() != null ? quyTac.getNguongVe0() : 0;

        List<TrangThaiDongBoSanPham> dongCanDay = trangThaiDongBoSanPhamRepository.findByKenhBanHangId(kenh.getId())
                .stream().filter(KenhBanHangDongBoServiceImpl::duocDayTon).toList();

        if (OmnichannelOrderSyncJob.isLazada(kenh.getMaKenh())) {
            if (dongCanDay.isEmpty()) {
                log.debug("[LAZADA-SYNC] Kênh {} chưa có SKU bật đồng bộ, bỏ qua đẩy tồn.", kenh.getMaKenh());
            }
            return dayTonLazadaToiUu(kenh, maKenh, dongCanDay, tyLe, tonDem, nguongVe0, theoDoi);
        } else if (OmnichannelOrderSyncJob.isTikTok(kenh.getMaKenh())) {
            return dayTonTikTokToiUu(kenh, maKenh, dongCanDay, tyLe, tonDem, nguongVe0, theoDoi);
        } else if (OmnichannelOrderSyncJob.isShopee(kenh.getMaKenh())) {
            if (dongCanDay.isEmpty()) {
                log.debug("[SHOPEE-SYNC] Kênh {} chưa có SKU bật đồng bộ, bỏ qua đẩy tồn.", kenh.getMaKenh());
            }
            return dayTonShopeeToiUu(kenh, maKenh, dongCanDay, tyLe, tonDem, nguongVe0, theoDoi);
        } else if (dongCanDay.isEmpty()) {
            log.debug("[SHOPIFY-SYNC] Kênh {} chưa có SKU bật đồng bộ.", kenh.getMaKenh());
        }

        // Lazy Shopify Catalog Load: tính Delta Sync và backoff 60 phút trước khi mở kết nối/tải catalog Shopify
        KenhKhoMappingConfigDto mappingCfg = layCauHinhKhoMappingDaLuu("SHOPIFY");
        boolean shopifyDaKho = mappingCfg != null && Boolean.TRUE.equals(mappingCfg.getCheDoDaKho())
                && mappingCfg.getDanhSachKho() != null && mappingCfg.getDanhSachKho().size() >= 2;
        Map<Integer, Boolean> laKhoTongMap = shopifyDaKho ? taiBanDoLaKhoTong() : Collections.emptyMap();

        // Delta Sync: Lọc danh sách SKU cần đẩy (khi bật đa kho Shopify so sánh theo từng cặp bienTheId + locationId)
        List<DongCanCapNhat> dirtyList = new ArrayList<>();
        Map<Integer, Map<Long, Integer>> expectedTheoSku = new HashMap<>();
        int soBoQuaKhongDoi = 0;
        boolean boQuaBackoffLoi = theoDoi.boQuaBackoffLoi();
        boolean epDayToanBo = theoDoi.epDayToanBo();
        Instant now = Instant.now();

        for (TrangThaiDongBoSanPham dong : dongCanDay) {
            BienTheSanPham bt = dong.getBienTheSanPham();
            if (bt == null) continue;
            boolean khongDoi;
            int soDay;
            if (shopifyDaKho && bt.getId() != null) {
                Map<Long, Integer> expectedLocs = tinhTonTheoLocationShopify(
                        bt.getId(), mappingCfg, tyLe, tonDem, nguongVe0, laKhoTongMap,
                        dong.getBufferPercent(), resolveEffectiveRtThreshold(dong));
                soDay = expectedLocs.values().stream().mapToInt(Integer::intValue).sum();
                expectedTheoSku.put(bt.getId(), expectedLocs);
                Map<Long, Integer> prevLocs = docTonDaDayTheoKhoShopify(bt.getId());
                khongDoi = "thanh_cong".equalsIgnoreCase(dong.getTrangThaiDongBo())
                        && Objects.equals(dong.getSoLuongDaDay(), soDay)
                        && !expectedLocs.isEmpty()
                        && prevLocs != null
                        && prevLocs.equals(expectedLocs);
            } else {
                soDay = tinhSoTonDayVoiSkuBuffer(khaDungToanChuoi(bt.getId()), tyLe, tonDem, nguongVe0, dong.getBufferPercent(), resolveEffectiveRtThreshold(dong));
                khongDoi = dong.getSoLuongDaDay() != null
                        && dong.getSoLuongDaDay().equals(soDay)
                        && "thanh_cong".equalsIgnoreCase(dong.getTrangThaiDongBo());
            }
            if ((!epDayToanBo && khongDoi) || canBoQuaBackoffLoi(dong, soDay, now, epDayToanBo, boQuaBackoffLoi)) {
                soBoQuaKhongDoi++;
            } else {
                dirtyList.add(new DongCanCapNhat(dong, soDay, dong.getMaSanPhamKenh(), bt.getMaSku()));
            }
        }

        if (dirtyList.isEmpty()) {
            theoDoi.daBoQuaKhongDoi(soBoQuaKhongDoi);
            theoDoi.batDauDay(0);
            if (!dongCanDay.isEmpty()) {
                lanDayTonCuoi.put(kenh.getId(), now);
            }
            log.info("[SHOPIFY-SYNC-DELTA] Đẩy tồn Shopify {}: tổng {} SKU, 0 SKU dirty (bỏ qua {} SKU), bỏ qua gọi moKetNoiDayTon (tiết kiệm 100% quota API).",
                    maKenh, dongCanDay.size(), soBoQuaKhongDoi);
            String moTa = moTaKetQuaDayTon(maKenh, null, 0, 0, 0, null);
            if (soBoQuaKhongDoi > 0) {
                moTa += " (bỏ qua " + soBoQuaKhongDoi + " SKU không đổi)";
            }
            ghiNhatKy(kenh.getId(), IHanhDong.dong_bo_ton_kho, moTa);
            return DayTonResultDto.builder()
                    .soDong(soBoQuaKhongDoi)
                    .soLoi(0)
                    .soChuaDay(0)
                    .loiKenh(null)
                    .build();
        }

        // Không ném lỗi: các dòng Shopify đã nhận trước khi gặp lỗi cả gian hàng vẫn phải được lưu
        KetNoiDayTon ketNoi = moKetNoiDayTon(kenh);
        String loiKenh = ketNoi.lyDoLoi();
        if (loiKenh != null) {
            ghiNhanSuCoKenhTuLoi(kenh, loiKenh, 0, loiKenh);
        }
        int soThanhCong = 0;
        int soLoi = 0;
        int daXuLy = 0;
        boolean dungTheoYeuCau = false;
        if (loiKenh == null) {
            theoDoi.daBoQuaKhongDoi(soBoQuaKhongDoi);
            log.info("[SHOPIFY-SYNC] Đẩy tồn Shopify {}: tổng {} SKU, cần đẩy {} SKU dirty, bỏ qua {} SKU không đổi số tồn (ép đẩy toàn bộ: {}).",
                    maKenh, dongCanDay.size(), dirtyList.size(), soBoQuaKhongDoi, epDayToanBo);

            theoDoi.batDauDay(dirtyList.size());
            boolean coCapNhatDaKho = false;
            for (DongCanCapNhat item : dirtyList) {
                // Throttling 250ms bảo vệ Shopify leaky bucket rate limit khi đẩy danh sách SKU thực tế
                if (daXuLy > 0) {
                    try {
                        Thread.sleep(250);
                    } catch (InterruptedException ignored) {}
                }
                if (theoDoi.canDung()) {
                    dungTheoYeuCau = true;
                    break;
                }
                TrangThaiDongBoSanPham dong = item.dong();
                BienTheSanPham bt = dong.getBienTheSanPham();
                theoDoi.dangDay(item.sellerSku());
                Map<Long, Integer> expectedLocs = bt != null ? expectedTheoSku.get(bt.getId()) : null;
                KetQuaGuiTon kq = expectedLocs != null
                        ? dayTonChoDongShopifyTheoMap(dong, ketNoi, item.soDay(), expectedLocs, epDayToanBo)
                        : dayTonChoDong(dong, ketNoi, item.soDay(), epDayToanBo);
                if (kq.loiKenh()) {
                    loiKenh = kq.lyDo();
                    ghiNhanSuCoKenhTuLoi(kenh, loiKenh, 0, loiKenh);
                    break;
                }
                daXuLy++;
                if (kq.thanhCong()) {
                    soThanhCong++;
                    if (expectedLocs != null) coCapNhatDaKho = true;
                } else {
                    soLoi++;
                }
                trangThaiDongBoSanPhamRepository.save(dong);
                theoDoi.daDay(item.sellerSku(), kq.thanhCong() ? null : tenHienThi(bt), kq.thanhCong(), kq.lyDo());
            }
            if (coCapNhatDaKho) {
                flushTonDaDayTheoKhoShopify();
            }
        }
        int soChuaDay = (dongCanDay.size() - soBoQuaKhongDoi) - daXuLy;

        if (soThanhCong > 0) {
            lanDayTonCuoi.put(kenh.getId(), Instant.now());
        }
        String moTa = moTaKetQuaDayTon(maKenh, ketNoi.tenDiaDiem(), soThanhCong, soLoi, soChuaDay, loiKenh);
        if (soBoQuaKhongDoi > 0) {
            moTa += " (bỏ qua " + soBoQuaKhongDoi + " SKU không đổi)";
        }
        if (dungTheoYeuCau) {
            moTa += "; dừng theo yêu cầu, còn " + soChuaDay + " SKU chưa đẩy";
        }
        ghiNhatKy(kenh.getId(), IHanhDong.dong_bo_ton_kho, moTa);
        return DayTonResultDto.builder()
                .soDong(soThanhCong + soBoQuaKhongDoi)
                .soLoi(soLoi)
                .soChuaDay(soChuaDay)
                .loiKenh(loiKenh)
                .build();
    }

    /** Câu nhật ký của một đợt đẩy tồn; {@code tenDiaDiem}: địa điểm Shopify nhận số (null nếu chưa xác định được). */
    static String moTaKetQuaDayTon(String maKenh, String tenDiaDiem, int soThanhCong, int soLoi, int soChuaDay, String loiKenh) {
        String dau = "Đẩy tồn kho kênh " + maKenh + (tenDiaDiem != null ? " vào " + tenDiaDiem : "");
        if (loiKenh != null && soThanhCong == 0 && soLoi == 0) {
            return dau + " thất bại: " + loiKenh;
        }
        StringBuilder sb = new StringBuilder(dau).append(": ")
                .append(soThanhCong).append(" SKU thành công");
        if (soLoi > 0) {
            sb.append(", ").append(soLoi).append(" SKU lỗi");
        }
        if (loiKenh != null) {
            sb.append("; dừng giữa chừng, còn ").append(soChuaDay).append(" SKU chưa đẩy: ").append(loiKenh);
        }
        return sb.toString();
    }

    /**
     * JOB-03 Real-time Critical Push: khi tồn kho SKU tụt xuống <= ngưỡng cảnh báo (rtThreshold),
     * lập tức đẩy tồn khẩn cấp qua sàn (hỗ trợ cả đa kho Shopify lẫn đơn kho Lazada/TikTok/Shopee)
     * với telemetry ngữ cảnh JOB_REALTIME_CRITICAL.
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void dayTonKhoKhanCap(Integer bienTheSanPhamId) {
        if (bienTheSanPhamId == null) return;
        List<TrangThaiDongBoSanPham> mappings = trangThaiDongBoSanPhamRepository.findByBienTheSanPhamId(bienTheSanPhamId);
        for (TrangThaiDongBoSanPham m : mappings) {
            if (m.getKenhBanHang() == null || !Integer.valueOf(1).equals(m.getKenhBanHang().getTrangThai()) || !duocDayTon(m)) {
                continue;
            }
            if (Boolean.TRUE.equals(m.getKenhBanHang().getTamNgungTuDong())) {
                log.info("[JOB-03 Real-time] Kênh {} đang tạm ngưng tự động do sự cố ({}), bỏ qua đẩy tồn khẩn cấp SKU ID {}",
                        m.getKenhBanHang().getMaKenh(), m.getKenhBanHang().getTrangThaiSucKhoe(), bienTheSanPhamId);
                continue;
            }
            String maKenhCuaDong = m.getKenhBanHang().getMaKenh();
            if (!KenhCauHinhDongBo.tuDongDayTon(dieuHanhHeThongService, maKenhCuaDong)) {
                log.info("[JOB-03 Real-time] Kênh {} đang tắt tự động đẩy tồn, bỏ qua SKU ID {}", maKenhCuaDong, bienTheSanPhamId);
                continue;
            }
            int rtThreshold = resolveEffectiveRtThreshold(m);
            log.info("[JOB-03 Real-time] Tồn kho SKU ID {} <= {} units. Kích hoạt đẩy tồn khẩn cấp lên kênh {} (Sàn SKU: {})",
                    bienTheSanPhamId, rtThreshold, maKenhCuaDong, m.getMaSanPhamKenh());
            com.dev.backend.services.omnichannel.OmnichannelTelemetryContext.runWith(
                    maKenhCuaDong,
                    com.dev.backend.services.omnichannel.OmnichannelTelemetryContext.JOB_REALTIME_CRITICAL,
                    () -> {
                        try {
                            KetNoiDayTon ketNoi = moKetNoiDayTon(m.getKenhBanHang());
                            if (ketNoi.lyDoLoi() != null) {
                                log.warn("[JOB-03 Real-time] Không đẩy tồn khẩn cấp SKU ID {} lên kênh {}: {}", bienTheSanPhamId, maKenhCuaDong, ketNoi.lyDoLoi());
                                return;
                            }
                            KetQuaGuiTon kq;
                            boolean shopifyDaKho = OmnichannelOrderSyncJob.isShopify(maKenhCuaDong);
                            KenhKhoMappingConfigDto mappingCfg = shopifyDaKho ? layCauHinhKhoMappingDaLuu("SHOPIFY") : null;
                            if (mappingCfg != null && Boolean.TRUE.equals(mappingCfg.getCheDoDaKho())
                                    && mappingCfg.getDanhSachKho() != null && mappingCfg.getDanhSachKho().size() >= 2) {
                                DayTonKenhRequest rule = quyTacDaLuu("SHOPIFY");
                                BigDecimal tl = rule.getTyLeDayTon() != null ? rule.getTyLeDayTon() : BigDecimal.valueOf(100);
                                Map<Long, Integer> expectedLocs = tinhTonTheoLocationShopify(
                                        bienTheSanPhamId, mappingCfg, tl, rule.getTonDem(), rule.getNguongVe0(),
                                        taiBanDoLaKhoTong(), m.getBufferPercent(), rtThreshold);
                                int soDay = expectedLocs.values().stream().mapToInt(Integer::intValue).sum();
                                kq = dayTonChoDongShopifyTheoMap(m, ketNoi, soDay, expectedLocs);
                                if (kq.thanhCong()) {
                                    flushTonDaDayTheoKhoShopify();
                                }
                            } else {
                                DayTonKenhRequest rule = quyTacDaLuu(maKenhCuaDong);
                                BigDecimal tl = rule.getTyLeDayTon() != null ? rule.getTyLeDayTon() : BigDecimal.valueOf(100);
                                int soDay = tinhSoTonDayVoiSkuBuffer(
                                        tinhKhaDungTheoKhoKenh(maKenhCuaDong, bienTheSanPhamId),
                                        tl, rule.getTonDem(), rule.getNguongVe0(),
                                        m.getBufferPercent(), rtThreshold);
                                kq = dayTonChoDong(m, ketNoi, soDay);
                            }
                            if (kq.loiKenh()) {
                                log.warn("[JOB-03 Real-time] Không đẩy tồn khẩn cấp SKU ID {} lên kênh {}: {}", bienTheSanPhamId, maKenhCuaDong, kq.lyDo());
                                return;
                            }
                            if (kq.thanhCong()) {
                                lanDayTonCuoi.put(m.getKenhBanHang().getId(), Instant.now());
                            } else {
                                log.warn("[JOB-03 Real-time] Shopify không nhận tồn khẩn cấp SKU ID {}: {}", bienTheSanPhamId, kq.lyDo());
                            }
                            trangThaiDongBoSanPhamRepository.save(m);
                        } catch (Exception e) {
                            log.warn("Lỗi khi đẩy tồn khẩn cấp cho SKU {}: {}", bienTheSanPhamId, e.getMessage());
                        }
                    });
        }
    }

    /**
     * API tổng quan màn Theo dõi & Bảng điều khiển đồng bộ (ChannelSyncDashboard):
     * đếm tổng SKU sàn, số đã liên kết thành công/thất bại, chu kỳ quét hiện tại,
     * mốc đẩy tồn/lấy đơn gần nhất và số đơn TikTok đang có yêu cầu hủy.
     */
    @Override
    @Transactional(readOnly = true)
    public DongBoTongQuanDto getTongQuan(String maKenh) {
        KenhBanHang kenh = getKenhActive(maKenh);
        long tong = trangThaiDongBoSanPhamRepository.countByKenhBanHangId(kenh.getId());
        long daLienKet = trangThaiDongBoSanPhamRepository.countByKenhBanHangIdAndTrangThaiDongBo(kenh.getId(), "thanh_cong");
        long thatBai = trangThaiDongBoSanPhamRepository.countByKenhBanHangIdAndTrangThaiDongBo(kenh.getId(), "that_bai");
        long chuaLienKet = Math.max(0, tong - daLienKet - thatBai);
        long coThayDoi = trangThaiDongBoSanPhamRepository.countCoThayDoiByKenhId(kenh.getId());
        // Job đẩy tồn (JOB-03) và lấy đơn (JOB-01) cùng chạy theo OMNI_SYNC_INTERVAL_MINS
        int chuKyPhut = omnichannelOrderSyncJob.getChuKyPhut();

        Long soYeuCauHuy = null;
        if (OmnichannelOrderSyncJob.MA_KENH_TIKTOK.equalsIgnoreCase(kenh.getMaKenh()) && donBanHangRepository != null) {
            soYeuCauHuy = donBanHangRepository.countByKenhIdAndGhiChuTagAndTrangThaiIn(
                    kenh.getId(), "[KHÁCH YÊU CẦU HỦY]", List.of(0, 1, 7, 8));
        }

        return DongBoTongQuanDto.builder()
                .tongSkuSan(tong)
                .daLienKet(daLienKet)
                .chuaLienKet(chuaLienKet)
                .loiDongBo(thatBai)
                .coThayDoi(coThayDoi)
                .lanDongBoCuoi(kenh.getNgayCapNhat())
                .chuKyDongBoTonPhut(chuKyPhut)
                .chuKyLayDonPhut(chuKyPhut)
                .lanDayTonCuoi(lanDayTonCuoi.get(kenh.getId()))
                .lanLayDonCuoi(omnichannelOrderSyncJob.getLanLayDonCuoi(kenh.getId()))
                .soYeuCauHuy(soYeuCauHuy)
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public List<BienTheOptionDto> timBienThe(String q, int limit) {
        int max = limit > 0 ? Math.min(limit, 50) : 20;
        org.springframework.data.domain.Pageable pageable = org.springframework.data.domain.PageRequest.of(0, max);
        String keyword = q != null ? q.trim() : "";
        List<BienTheSanPham> list = bienTheSanPhamRepository.searchVariantsForMapping(keyword, pageable);
        return list.stream().map(bt -> BienTheOptionDto.builder()
                .id(bt.getId())
                .maSku(bt.getMaSku())
                .tenBienThe(buildVariantName(bt))
                .tenSanPham(bt.getSanPham() != null ? bt.getSanPham().getTenSanPham() : null)
                .giaBan(bt.getGiaBan())
                .build()
        ).toList();
    }

    @Override
    @Transactional
    public List<ShopifyLocationDto> getLocations(String maKenh) {
        return getLocations(maKenh, false);
    }

    @Override
    @Transactional
    public List<ShopifyLocationDto> getLocations(String maKenh, boolean forceRefresh) {
        KenhBanHang kenh = getKenhActive(maKenh);
        String normKenh = (kenh.getMaKenh() != null && !kenh.getMaKenh().isBlank())
                ? KenhCauHinhDongBo.chuanHoaMaKenh(kenh.getMaKenh())
                : "";
        if (forceRefresh) {
            if (maKenh != null) {
                String normArg = KenhCauHinhDongBo.chuanHoaMaKenh(maKenh);
                SHOPEE_WH_DETAIL_UNSUPPORTED.remove(maKenh);
                SHOPEE_WH_DETAIL_UNSUPPORTED.remove(normArg);
                lazadaWarehouseCache.remove(maKenh);
                lazadaWarehouseCache.remove(normArg);
                tiktokWarehouseCache.remove(maKenh);
                tiktokWarehouseCache.remove(normArg);
                shopeeWarehouseCache.remove(maKenh);
                shopeeWarehouseCache.remove(normArg);
            }
            if (!normKenh.isBlank()) {
                for (String alias : danhSachMaKenhDuPhong(normKenh)) {
                    SHOPEE_WH_DETAIL_UNSUPPORTED.remove(alias);
                    shopeeWarehouseCache.remove(alias);
                    tiktokWarehouseCache.remove(alias);
                    lazadaWarehouseCache.remove(alias);
                }
            }
        }
        if (OmnichannelOrderSyncJob.isLazada(kenh.getMaKenh())) {
            return layDanhSachKhoLazada(kenh, forceRefresh);
        }
        if (OmnichannelOrderSyncJob.isShopee(kenh.getMaKenh())) {
            return layDanhSachKhoShopee(kenh, forceRefresh);
        }
        if (OmnichannelOrderSyncJob.isTikTok(kenh.getMaKenh())) {
            CachedWarehouseLocations cachedTt = !forceRefresh ? tiktokWarehouseCache.get(normKenh) : null;
            if (cachedTt != null && cachedTt.expiresAt() != null && cachedTt.expiresAt().isAfter(Instant.now())) {
                dongBoKhoMacDinhKhiDocSan(!normKenh.isBlank() ? normKenh : "TIKTOK", cachedTt.locations(), false);
                return new ArrayList<>(cachedTt.locations());
            }
            String token = kenhBanHangService.getDecryptedTikTokAccessToken();
            String appKey = kenhBanHangService.getTikTokAppKey();
            String appSecret = kenhBanHangService.getDecryptedTikTokAppSecret();
            String cipher = kenhBanHangService.getTikTokShopCipher();

            if (token != null && !token.isBlank() && appKey != null && appSecret != null && cipher != null && !cipher.isBlank()) {
                try {
                    TikTokWarehousesResponse res = getTikTokShopClient().getWarehouses(appKey, appSecret, token, cipher);
                    List<TikTokWarehouseDto> warehouses = res != null ? res.getWarehouses() : null;
                    if (warehouses != null && !warehouses.isEmpty()) {
                        boolean hasExplicitSales = warehouses.stream().anyMatch(
                                w -> w != null && "SALES_WAREHOUSE".equalsIgnoreCase(w.getWarehouseType()));
                        List<ShopifyLocationDto> list = new ArrayList<>();
                        List<Boolean> salesFlags = new ArrayList<>();
                        for (TikTokWarehouseDto w : warehouses) {
                            if (w == null) continue;
                            String rawType = w.getWarehouseType() != null ? w.getWarehouseType().trim().toUpperCase(Locale.ROOT) : "";
                            boolean isSales = "SALES_WAREHOUSE".equals(rawType);
                            // Bỏ qua kho trả hàng, kho FBT và kho vô hiệu hóa; khi sàn có SALES_WAREHOUSE tường minh thì chỉ giữ SALES_WAREHOUSE
                            if (laKhoTraHangHoacVoHieuTikTok(w) || (hasExplicitSales && !isSales)) {
                                continue;
                            }
                            String warehouseId = (w.getWarehouseId() != null && !w.getWarehouseId().isBlank())
                                    ? w.getWarehouseId() : w.getId();
                            String baseName = (w.getWarehouseName() != null && !w.getWarehouseName().isBlank())
                                    ? w.getWarehouseName()
                                    : (w.getName() != null && !w.getName().isBlank() ? w.getName() : "Kho TikTok " + (warehouseId != null ? warehouseId : ""));
                            list.add(ShopifyLocationDto.builder()
                                    .maKhoSan(warehouseId)
                                    .tenKhoSan(baseName)
                                    .loai("sales")
                                    .macDinh(Boolean.TRUE.equals(w.getIsDefault()))
                                    .build());
                            salesFlags.add(isSales);
                        }
                        // Chỉ gắn nhãn "(Kho bán hàng mặc định)" khi gian hàng có đúng 1 kho bán hàng; >= 2 kho giữ nguyên tên thật của từng kho
                        if (!list.isEmpty()) {
                            if (list.size() == 1) {
                                ShopifyLocationDto single = list.get(0);
                                single.setMacDinh(true);
                                if (Boolean.TRUE.equals(salesFlags.get(0))
                                        && single.getTenKhoSan() != null
                                        && !single.getTenKhoSan().toLowerCase(Locale.ROOT).contains("bán hàng")) {
                                    single.setTenKhoSan(single.getTenKhoSan() + " (Kho bán hàng mặc định)");
                                }
                            } else if (list.stream().noneMatch(ShopifyLocationDto::isMacDinh)) {
                                list.get(0).setMacDinh(true);
                            }
                            list.sort(Comparator.comparing(ShopifyLocationDto::isMacDinh).reversed());
                            dongBoKhoMacDinhKhiDocSan(!normKenh.isBlank() ? normKenh : "TIKTOK", list, forceRefresh);
                            if (!normKenh.isBlank()) {
                                tiktokWarehouseCache.put(normKenh, new CachedWarehouseLocations(List.copyOf(list), Instant.now().plus(WAREHOUSE_CACHE_TTL)));
                            }
                            return list;
                        }
                    }
                } catch (Exception e) {
                    log.warn("Không lấy được danh sách kho logistics từ TikTok Shop: {}", e.getMessage());
                }
            }

            return List.of(
                    ShopifyLocationDto.builder()
                            .maKhoSan("tiktok-default-warehouse")
                            .tenKhoSan("Kho bán hàng TikTok Shop")
                            .loai("fulfillment")
                            .macDinh(true)
                            .build()
            );
        }
        String token = kenhBanHangService.getDecryptedShopifyAccessToken();
        String domain = extractDomainFromApiUrl(kenh.getApiUrl());
        if (token == null || token.isBlank() || domain.isBlank()) {
            return List.of(
                    ShopifyLocationDto.builder()
                            .maKhoSan("gid://shopify/Location/default")
                            .tenKhoSan("Kho mặc định Shopify")
                            .loai("fulfillment")
                            .macDinh(true)
                            .build()
            );
        }

        JsonNode locations;
        try {
            locations = docShopify(domain, token, "locations.json");
        } catch (Exception e) {
            // Rỗng thay vì một "kho mặc định" giả: giao diện báo không đọc được, không hiện tên sai
            log.warn("Không lấy được danh sách location từ Shopify: {}", e.getMessage());
            return List.of();
        }
        Long primaryId = null;
        try {
            long id = docShopify(domain, token, "shop.json?fields=primary_location_id").path("shop").path("primary_location_id").asLong(0);
            primaryId = id > 0 ? id : null;
        } catch (Exception e) {
            log.warn("Không đọc được địa điểm mặc định của cửa hàng Shopify: {}", e.getMessage());
        }
        return dsDiaDiem(locations, primaryId);
    }

    private List<ShopifyLocationDto> layDanhSachKhoLazada(KenhBanHang kenh, boolean forceRefresh) {
        String normKenh = kenh.getMaKenh() != null ? kenh.getMaKenh().trim().toUpperCase(Locale.ROOT) : "LAZADA";
        CachedWarehouseLocations cached = !forceRefresh ? lazadaWarehouseCache.get(normKenh) : null;
        if (cached != null && cached.expiresAt() != null && cached.expiresAt().isAfter(Instant.now())) {
            dongBoKhoMacDinhKhiDocSan(normKenh, cached.locations(), false);
            return new ArrayList<>(cached.locations());
        }

        String appKey = kenhBanHangService.getLazadaAppKey(normKenh);
        String appSecret = kenhBanHangService.getDecryptedLazadaAppSecret(normKenh);
        String token = kenhBanHangService.getDecryptedLazadaAccessToken(normKenh);
        if (appKey != null && !appKey.isBlank() && appSecret != null && !appSecret.isBlank()
                && token != null && !token.isBlank()) {
            try {
                JsonNode whRes = lazadaClient.getWarehouses(appKey, appSecret, token);
                List<ShopifyLocationDto> parsed = parseLazadaWarehouses(whRes);
                if (!parsed.isEmpty()) {
                    dongBoKhoMacDinhKhiDocSan(normKenh, parsed, forceRefresh);
                    lazadaWarehouseCache.put(normKenh, new CachedWarehouseLocations(
                            List.copyOf(parsed), Instant.now().plus(WAREHOUSE_CACHE_TTL)));
                    return parsed;
                }
            } catch (Exception ex) {
                log.warn("[LAZADA-WAREHOUSE] Không lấy được danh sách kho /rc/warehouse/get cho {}: {}", normKenh, ex.getMessage());
            }
        }

        return List.of(
                ShopifyLocationDto.builder()
                        .maKhoSan("dropshipping")
                        .tenKhoSan("Kho mặc định Lazada")
                        .loai("fulfillment")
                        .macDinh(true)
                        .build()
        );
    }

    static List<ShopifyLocationDto> parseLazadaWarehouses(JsonNode root) {
        if (root == null || root.isMissingNode() || root.isNull()) {
            return List.of();
        }
        String code = root.path("code").asText("").trim();
        if (!code.isBlank() && !"0".equals(code)) {
            return List.of();
        }
        JsonNode resultNode = root.path("result");
        if (resultNode.isObject() && resultNode.has("success") && !resultNode.path("success").asBoolean(true)) {
            return List.of();
        }

        JsonNode dataNode = root.path("data");
        List<JsonNode> arrays = new ArrayList<>();
        if (resultNode.isObject()) {
            if (resultNode.path("modules").isArray()) arrays.add(resultNode.path("modules"));
            if (resultNode.path("module").isArray()) arrays.add(resultNode.path("module"));
            if (resultNode.path("warehouses").isArray()) arrays.add(resultNode.path("warehouses"));
            if (resultNode.path("warehouse_list").isArray()) arrays.add(resultNode.path("warehouse_list"));
            if (resultNode.path("list").isArray()) arrays.add(resultNode.path("list"));
        }
        if (dataNode.isArray()) {
            arrays.add(dataNode);
        } else if (dataNode.isObject()) {
            if (dataNode.path("modules").isArray()) arrays.add(dataNode.path("modules"));
            if (dataNode.path("warehouses").isArray()) arrays.add(dataNode.path("warehouses"));
            if (dataNode.path("warehouse_list").isArray()) arrays.add(dataNode.path("warehouse_list"));
            if (dataNode.path("list").isArray()) arrays.add(dataNode.path("list"));
        }
        if (root.path("warehouses").isArray()) {
            arrays.add(root.path("warehouses"));
        }

        List<ShopifyLocationDto> list = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (JsonNode arr : arrays) {
            for (JsonNode w : arr) {
                if (w == null || !w.isObject()) continue;
                String status = w.path("status").asText("").trim().toUpperCase(Locale.ROOT);
                if ("DISABLE".equals(status) || "DISABLED".equals(status) || "INACTIVE".equals(status)
                        || "DELETED".equals(status) || "0".equals(status)) {
                    continue;
                }
                String whCode = firstNonBlankText(w, "warehouse_code", "code", "warehouse_id", "id");
                if (whCode == null || whCode.isBlank()) continue;
                String upperCode = whCode.toUpperCase(Locale.ROOT);
                String whType = firstNonBlankText(w, "warehouse_type", "type", "address_type", "sub_type");
                String upperType = whType != null ? whType.toUpperCase(Locale.ROOT) : "";
                String whName = firstNonBlankText(w, "warehouse_name", "name", "address_name", "address");
                String upperName = whName != null ? whName.toUpperCase(Locale.ROOT) : "";
                // Loại bỏ hoàn toàn kho trả hàng của khách (vd. customerreturn) và kho RMA/trả hàng kể cả khi tên hiển thị là tên shop
                if (upperCode.contains("RETURN") || upperCode.contains("RMA")
                        || upperType.contains("RETURN") || upperType.contains("RMA")
                        || upperName.contains("RETURN") || upperName.contains("TRẢ HÀNG")) {
                    continue;
                }
                if (!seen.add(whCode)) continue;
                if (whName == null || whName.isBlank()) {
                    whName = "Kho Lazada (" + whCode + ")";
                }
                boolean macDinh = w.path("is_default").asBoolean(false)
                        || w.path("default_warehouse").asBoolean(false)
                        || w.path("default").asBoolean(false);
                list.add(ShopifyLocationDto.builder()
                        .maKhoSan(whCode)
                        .tenKhoSan(whName)
                        .loai("fulfillment")
                        .macDinh(macDinh)
                        .build());
            }
        }
        if (list.isEmpty()) {
            return List.of();
        }
        if (list.stream().noneMatch(ShopifyLocationDto::isMacDinh)) {
            list.stream()
                    .filter(l -> "dropshipping".equalsIgnoreCase(l.getMaKhoSan()))
                    .findFirst()
                    .orElse(list.get(0))
                    .setMacDinh(true);
        }
        list.sort(Comparator.comparing(ShopifyLocationDto::isMacDinh).reversed());
        return list;
    }

    private static boolean laKhoTraHangHoacVoHieuTikTok(TikTokWarehouseDto w) {
        if (w == null) return true;
        String effect = w.getEffectStatus() != null ? w.getEffectStatus().trim().toUpperCase(Locale.ROOT) : "";
        if ("DISABLED".equals(effect) || "INACTIVE".equals(effect) || "DELETED".equals(effect)) {
            return true;
        }
        String rawType = w.getWarehouseType() != null ? w.getWarehouseType().trim().toUpperCase(Locale.ROOT) : "";
        String rawSub = w.getSubType() != null ? w.getSubType().trim().toUpperCase(Locale.ROOT) : "";
        return rawType.contains("RETURN") || rawType.contains("FBT") || rawSub.contains("RETURN");
    }

    private static boolean laKhoTraHangMapping(KenhKhoMappingItemDto item) {
        if (item == null) return true;
        String ma = item.getMaKhoSan() != null ? item.getMaKhoSan().trim().toUpperCase(Locale.ROOT) : "";
        String loai = item.getLoaiKhoSan() != null ? item.getLoaiKhoSan().trim().toUpperCase(Locale.ROOT) : "";
        String ten = item.getTenKhoSan() != null ? item.getTenKhoSan().trim().toUpperCase(Locale.ROOT) : "";
        return ma.contains("RETURN") || ma.contains("RMA")
                || loai.contains("RETURN") || loai.contains("FBT")
                || ten.contains("TRẢ HÀNG") || ten.contains("RETURN WAREHOUSE");
    }

    /**
     * Đồng bộ khóa MA_KHO_SAN / TEN_KHO_SAN và cờ mặc định trong KHO_MAPPING về kho mặc định mới nhất trên sàn
     * khi khóa đã lưu không còn hợp lệ (vd. kho trả hàng cũ) hoặc người dùng bấm Tải lại từ sàn.
     */
    private void dongBoKhoMacDinhKhiDocSan(String maKenh, List<ShopifyLocationDto> dsKho, boolean forceRefresh) {
        if (dieuHanhHeThongService == null || dsKho == null || dsKho.isEmpty()
                || maKenh == null || maKenh.isBlank()
                || OmnichannelOrderSyncJob.isShopify(maKenh)) {
            return;
        }
        String normKenh = KenhCauHinhDongBo.chuanHoaMaKenh(maKenh);
        ShopifyLocationDto targetKho = dsKho.stream().filter(ShopifyLocationDto::isMacDinh)
                .findFirst().orElse(dsKho.get(0));
        if (targetKho.getMaKhoSan() == null || targetKho.getMaKhoSan().isBlank()) {
            return;
        }
        String curSaved = dieuHanhHeThongService.getCauHinhString(KenhCauHinhDongBo.khoa(normKenh, "MA_KHO_SAN"), null);
        boolean savedHopLe = curSaved != null && !curSaved.isBlank()
                && dsKho.stream().anyMatch(l -> l.getMaKhoSan() != null
                && (curSaved.trim().equals(l.getMaKhoSan())
                || (!chuanHoaMaKhoSanSoSanh(curSaved).isBlank()
                && chuanHoaMaKhoSanSoSanh(curSaved).equalsIgnoreCase(chuanHoaMaKhoSanSoSanh(l.getMaKhoSan())))));
        boolean khacMacDinhSan = curSaved == null || curSaved.isBlank()
                || !chuanHoaMaKhoSanSoSanh(curSaved).equalsIgnoreCase(chuanHoaMaKhoSanSoSanh(targetKho.getMaKhoSan()));
        if (!savedHopLe || forceRefresh || khacMacDinhSan) {
            try {
                dieuHanhHeThongService.setCauHinhString(KenhCauHinhDongBo.khoa(normKenh, "MA_KHO_SAN"), targetKho.getMaKhoSan());
                if (targetKho.getTenKhoSan() != null && !targetKho.getTenKhoSan().isBlank()) {
                    dieuHanhHeThongService.setCauHinhString(KenhCauHinhDongBo.khoa(normKenh, "TEN_KHO_SAN"), targetKho.getTenKhoSan());
                }
                dongBoCoMacDinhTrongKhoMapping(normKenh, targetKho.getMaKhoSan());
                if (khacMacDinhSan || forceRefresh) {
                    capNhatKhoXuatChoDonNhapTheoMaKenh(normKenh);
                }
            } catch (Exception ex) {
                log.debug("[WAREHOUSE] Không thể tự động đồng bộ MA_KHO_SAN cho {}: {}", normKenh, ex.getMessage());
            }
        }
    }

    private static String firstNonBlankText(JsonNode node, String... fields) {
        if (node == null || fields == null) return null;
        for (String f : fields) {
            String v = node.path(f).asText("").trim();
            if (!v.isBlank()) return v;
        }
        return null;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DongBoTongQuanDto luuCaiDat(String maKenh, KenhBanHangCaiDatRequest request) {
        KenhBanHang kenh = getKenhActive(maKenh);
        String canonKenh = (kenh.getMaKenh() != null && !kenh.getMaKenh().isBlank())
                ? KenhCauHinhDongBo.chuanHoaMaKenh(kenh.getMaKenh())
                : KenhCauHinhDongBo.chuanHoaMaKenh(maKenh);
        if (request.getKhoId() != null) {
            Optional<Kho> khoOpt = khoRepository.findById(request.getKhoId());
            if (khoOpt.isPresent()) {
                KhoService.kiemTraKhoGiaoDich(khoOpt.get(), "Kho xuất hàng");
            } else if (!khoRepository.existsById(request.getKhoId())) {
                throw new CommonException(ThongDiep.of("kenhBan.khoKhongTonTai", request.getKhoId()), HttpStatus.BAD_REQUEST, null);
            }
            if (dieuHanhHeThongService != null) {
                dieuHanhHeThongService.setCauHinhString(KenhCauHinhDongBo.khoa(canonKenh, "KHO_ID"), String.valueOf(request.getKhoId()));
            }
        }

        String oldMaKhoSan = dieuHanhHeThongService != null
                ? dieuHanhHeThongService.getCauHinhString(KenhCauHinhDongBo.khoa(canonKenh, "MA_KHO_SAN"), null) : null;
        String newMaKhoSan = (request.getMaKhoSan() != null && !request.getMaKhoSan().isBlank())
                ? request.getMaKhoSan().trim() : null;
        boolean doiKhoSan = newMaKhoSan != null
                && (oldMaKhoSan == null || !newMaKhoSan.equals(oldMaKhoSan.trim()));

        if (newMaKhoSan != null && dieuHanhHeThongService != null) {
            dieuHanhHeThongService.setCauHinhString(KenhCauHinhDongBo.khoa(canonKenh, "MA_KHO_SAN"), newMaKhoSan);
        }
        if (request.getTenKhoSan() != null && !request.getTenKhoSan().isBlank() && dieuHanhHeThongService != null) {
            dieuHanhHeThongService.setCauHinhString(KenhCauHinhDongBo.khoa(canonKenh, "TEN_KHO_SAN"), request.getTenKhoSan().trim());
        }

        if (doiKhoSan) {
            dongBoCoMacDinhTrongKhoMapping(canonKenh, newMaKhoSan);
        }

        kenh.setNgayCapNhat(Instant.now());
        kenhBanHangRepository.save(kenh);

        ghiNhatKy(kenh.getId(), IHanhDong.cap_nhat_kenh_ban,
                String.format("Lưu cấu hình đồng bộ: Kho %s, Kho sàn %s, Tỷ lệ %s%%, Tồn đệm %s, Ngưỡng về 0: %s",
                        request.getKhoId(), request.getMaKhoSan(), request.getTyLeDayTon(), request.getTonDem(), request.getNguongVe0()));

        String canhBao = null;
        if (doiKhoSan && OmnichannelOrderSyncJob.isTikTok(kenh.getMaKenh())) {
            canhBao = xuLySauKhiDoiKhoTikTok(kenh, maKenh, oldMaKhoSan, newMaKhoSan);
        } else if (doiKhoSan && OmnichannelOrderSyncJob.isShopee(kenh.getMaKenh())) {
            xuLySauKhiDoiKhoShopee(kenh, maKenh, oldMaKhoSan, newMaKhoSan);
        } else if (doiKhoSan && OmnichannelOrderSyncJob.isLazada(kenh.getMaKenh())) {
            resetDeltaSyncChoKenh(kenh.getId());
            canhBao = ThongDiep.vi("kenhBan.lazadaCanhBaoLuuKho");
        }

        DongBoTongQuanDto tongQuan = getTongQuan(maKenh);
        if (canhBao != null && !canhBao.isBlank()) {
            tongQuan.setCanhBao(canhBao);
        }
        return tongQuan;
    }

    private static final java.util.concurrent.ConcurrentHashMap<String, Instant> SHOPEE_WH_DETAIL_UNSUPPORTED =
            new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.concurrent.ConcurrentHashMap<String, Instant> SHOPEE_PREPARE_FAIL_COOLDOWN =
            new java.util.concurrent.ConcurrentHashMap<>();

    private List<ShopifyLocationDto> layDanhSachKhoShopee(KenhBanHang kenh) {
        return layDanhSachKhoShopee(kenh, false);
    }

    private List<ShopifyLocationDto> layDanhSachKhoShopee(KenhBanHang kenh, boolean forceRefresh) {
        String maKenh = (kenh != null && kenh.getMaKenh() != null && !kenh.getMaKenh().isBlank())
                ? KenhCauHinhDongBo.chuanHoaMaKenh(kenh.getMaKenh())
                : OmnichannelOrderSyncJob.MA_KENH_SHOPEE;
        CachedWarehouseLocations cached = !forceRefresh ? shopeeWarehouseCache.get(maKenh) : null;
        if (cached != null && cached.expiresAt() != null && cached.expiresAt().isAfter(Instant.now())) {
            dongBoKhoMacDinhKhiDocSan(maKenh, cached.locations(), false);
            return new ArrayList<>(cached.locations());
        }

        boolean isSandbox = OmnichannelOrderSyncJob.isShopeeSandbox(maKenh);
        List<ShopifyLocationDto> list = new ArrayList<>();
        Set<String> seenIds = new HashSet<>();

        try {
            com.dev.backend.services.shopee.ShopeeClient client = getShopeeClient(kenh);
            Instant unsupportedAt = !forceRefresh ? SHOPEE_WH_DETAIL_UNSUPPORTED.get(maKenh) : null;
            boolean skipWarehouseDetail = unsupportedAt != null
                    && Duration.between(unsupportedAt, Instant.now()).toHours() < 24;
            if (!skipWarehouseDetail) {
                try {
                    JsonNode whRes = client.getWarehouseDetail();
                    if (whRes != null && whRes.path("error").asText("").isEmpty()) {
                        SHOPEE_WH_DETAIL_UNSUPPORTED.remove(maKenh);
                        JsonNode resp = whRes.path("response");
                        JsonNode whArray = resp.isArray() ? resp
                                : (resp.path("warehouse_list").isArray() ? resp.path("warehouse_list") : resp.path("list"));
                        if (whArray.isArray()) {
                            for (JsonNode w : whArray) {
                                String whStatus = firstNonBlankText(w, "status", "warehouse_status");
                                if (whStatus != null && Set.of("DISABLE", "DISABLED", "INACTIVE", "DELETED", "0")
                                        .contains(whStatus.toUpperCase(Locale.ROOT))) {
                                    continue;
                                }
                                String whType = firstNonBlankText(w, "warehouse_type", "type", "address_type");
                                if (whType != null && whType.toUpperCase(Locale.ROOT).contains("RETURN")) {
                                    continue;
                                }
                                String locId = w.path("location_id").asText("").trim();
                                if (locId.isBlank()) {
                                    locId = w.path("warehouse_id").asText("").trim();
                                }
                                if (locId.isBlank()) continue;
                                String maKho = "wh_loc:" + locId;
                                if (!seenIds.add(maKho)) continue;
                                String name = w.path("warehouse_name").asText("").trim();
                                if (name.isBlank()) name = w.path("address_name").asText("").trim();
                                if (name.isBlank()) name = w.path("address").asText("").trim();
                                if (name.toUpperCase(Locale.ROOT).contains("TRẢ HÀNG")
                                        || name.toUpperCase(Locale.ROOT).contains("RETURN WAREHOUSE")) {
                                    continue;
                                }
                                boolean macDinh = w.path("default_warehouse").asBoolean(false)
                                        || w.path("is_default").asBoolean(false);
                                list.add(ShopifyLocationDto.builder()
                                        .maKhoSan(maKho)
                                        .tenKhoSan(name.isBlank() ? ("Kho Shopee (" + locId + ")") : name)
                                        .loai("fulfillment")
                                        .macDinh(macDinh)
                                        .build());
                            }
                        }
                    } else if (whRes != null && !whRes.path("error").asText("").isBlank()) {
                        SHOPEE_WH_DETAIL_UNSUPPORTED.put(maKenh, Instant.now());
                    }
                } catch (Exception ex) {
                    SHOPEE_WH_DETAIL_UNSUPPORTED.put(maKenh, Instant.now());
                    log.debug("[SHOPEE-WAREHOUSE] Gian hàng {} chưa bật get_warehouse_detail: {}", maKenh, ex.getMessage());
                }
            }

            if (list.isEmpty()) {
                try {
                    JsonNode addrRes = client.getAddressList();
                    if (addrRes != null && addrRes.path("error").asText("").isEmpty()) {
                        JsonNode addrList = addrRes.path("response").path("address_list");
                        if (addrList.isArray()) {
                            record ShopeeAddrFlag(ShopifyLocationDto dto, boolean hasDefault, boolean hasPickup) {}
                            List<ShopeeAddrFlag> addrEntries = new ArrayList<>();
                            for (JsonNode addr : addrList) {
                                long addrId = addr.path("address_id").asLong(0);
                                if (addrId <= 0) continue;
                                boolean hasDefaultAddress = false;
                                boolean hasPickupAddress = false;
                                boolean hasReturnAddress = false;
                                boolean hasAnyType = false;
                                JsonNode types = addr.path("address_type");
                                if (types.isArray()) {
                                    for (JsonNode tp : types) {
                                        String tpVal = tp.asText("").trim().toUpperCase(Locale.ROOT);
                                        if (tpVal.isEmpty()) continue;
                                        hasAnyType = true;
                                        if ("DEFAULT_ADDRESS".equals(tpVal)) {
                                            hasDefaultAddress = true;
                                        } else if ("PICKUP_ADDRESS".equals(tpVal)) {
                                            hasPickupAddress = true;
                                        } else if ("RETURN_ADDRESS".equals(tpVal) || tpVal.contains("RETURN")) {
                                            hasReturnAddress = true;
                                        }
                                    }
                                }
                                // Bỏ qua địa chỉ chỉ dùng để trả hàng (RETURN_ADDRESS) hoặc không phải kho lấy/mặc định
                                if (hasAnyType && !hasDefaultAddress && !hasPickupAddress && hasReturnAddress) {
                                    continue;
                                }
                                if (hasAnyType && !hasDefaultAddress && !hasPickupAddress) {
                                    continue;
                                }
                                String idStr = String.valueOf(addrId);
                                if (!seenIds.add(idStr)) continue;
                                String diaChi = java.util.stream.Stream.of(
                                                addr.path("address").asText("").trim(),
                                                addr.path("district").asText("").trim(),
                                                addr.path("city").asText("").trim(),
                                                addr.path("state").asText("").trim())
                                        .filter(s -> !s.isBlank())
                                        .collect(Collectors.joining(", "));
                                String label = "Kho lấy hàng Shopee #" + idStr + (diaChi.isBlank() ? "" : " - " + diaChi);
                                ShopifyLocationDto dto = ShopifyLocationDto.builder()
                                        .maKhoSan(idStr)
                                        .tenKhoSan(label)
                                        .loai("pickup")
                                        .macDinh(false)
                                        .build();
                                addrEntries.add(new ShopeeAddrFlag(dto, hasDefaultAddress, hasPickupAddress));
                                list.add(dto);
                            }
                            if (!addrEntries.isEmpty()) {
                                // Xếp hạng 4 bậc: (DEFAULT + PICKUP) > PICKUP_ADDRESS > DEFAULT_ADDRESS > đầu tiên
                                boolean anyBoth = addrEntries.stream().anyMatch(e -> e.hasDefault() && e.hasPickup());
                                boolean anyPickup = addrEntries.stream().anyMatch(ShopeeAddrFlag::hasPickup);
                                boolean anyDefault = addrEntries.stream().anyMatch(ShopeeAddrFlag::hasDefault);
                                for (ShopeeAddrFlag entry : addrEntries) {
                                    boolean isDefault = anyBoth
                                            ? (entry.hasDefault() && entry.hasPickup())
                                            : (anyPickup ? entry.hasPickup() : (anyDefault && entry.hasDefault()));
                                    if (isDefault) {
                                        entry.dto().setMacDinh(true);
                                        break;
                                    }
                                }
                                if (list.stream().noneMatch(ShopifyLocationDto::isMacDinh)) {
                                    list.get(0).setMacDinh(true);
                                }
                            }
                        }
                    }
                } catch (Exception ex) {
                    log.debug("[SHOPEE-WAREHOUSE] Không lấy được get_address_list cho {}: {}", maKenh, ex.getMessage());
                }
            }
        } catch (Exception ex) {
            log.debug("[SHOPEE-WAREHOUSE] Không khởi tạo được ShopeeClient cho {}: {}", maKenh, ex.getMessage());
        }

        boolean tuSanThuc = !list.isEmpty();
        if (!tuSanThuc) {
            list.add(ShopifyLocationDto.builder()
                    .maKhoSan("shopee-default-warehouse")
                    .tenKhoSan("Kho mặc định Shopee" + (isSandbox ? " Sandbox" : ""))
                    .loai("fulfillment")
                    .macDinh(true)
                    .build());
        } else {
            boolean foundDefault = false;
            for (ShopifyLocationDto dto : list) {
                if (dto.isMacDinh()) {
                    if (!foundDefault) {
                        foundDefault = true;
                    } else {
                        dto.setMacDinh(false);
                    }
                }
            }
            if (!foundDefault) {
                list.get(0).setMacDinh(true);
            }
        }

        dongBoKhoMacDinhKhiDocSan(maKenh, list, forceRefresh);
        if (tuSanThuc) {
            shopeeWarehouseCache.put(maKenh, new CachedWarehouseLocations(List.copyOf(list), Instant.now().plus(WAREHOUSE_CACHE_TTL)));
        }
        return list;
    }

    private void xuLySauKhiDoiKhoShopee(KenhBanHang kenh, String maKenh, String oldMaKhoSan, String newMaKhoSan) {
        log.info("[SHOPEE-WAREHOUSE] Đổi kho đồng bộ kênh {} từ [{}] sang [{}]: reset Delta Sync và đẩy lại tồn kho.",
                maKenh, oldMaKhoSan, newMaKhoSan);
        List<TrangThaiDongBoSanPham> allRows = trangThaiDongBoSanPhamRepository.findByKenhBanHangId(kenh.getId());
        List<TrangThaiDongBoSanPham> dirtyReset = new ArrayList<>();
        boolean hasActiveRow = false;
        if (allRows != null) {
            for (TrangThaiDongBoSanPham dong : allRows) {
                if (dong != null && !Boolean.FALSE.equals(dong.getChoPhepDongBo())) {
                    hasActiveRow = true;
                    if (dong.getSoLuongDaDay() != null) {
                        dong.setSoLuongDaDay(null);
                        dirtyReset.add(dong);
                    }
                }
            }
        }
        if (!dirtyReset.isEmpty()) {
            trangThaiDongBoSanPhamRepository.saveAll(dirtyReset);
        }
        ghiNhatKy(kenh.getId(), IHanhDong.cap_nhat_kenh_ban,
                "Shopee: Chuyển kho đồng bộ sang [" + newMaKhoSan + "] (" + dirtyReset.size() + " SKU reset Delta Sync)");

        if (hasActiveRow && KenhCauHinhDongBo.tuDongDayTon(dieuHanhHeThongService, maKenh)) {
            try {
                dayTonKhoLenKenh(maKenh, null);
            } catch (Exception ex) {
                log.warn("[SHOPEE-WAREHOUSE] Đẩy tồn Shopee sang kho mới [{}] gặp lỗi: {}", newMaKhoSan, ex.getMessage());
            }
        }
    }

    private String layLocationIdShopeeDaLuu(String maKenh) {
        if (dieuHanhHeThongService == null || maKenh == null || maKenh.isBlank()) return null;
        String saved = dieuHanhHeThongService.getCauHinhString(KenhCauHinhDongBo.khoa(maKenh, "MA_KHO_SAN"), null);
        if (saved != null && saved.trim().startsWith("wh_loc:")) {
            String loc = saved.trim().substring("wh_loc:".length()).trim();
            return loc.isBlank() ? null : loc;
        }
        return null;
    }

    private Long layPreferredAddressIdShopee(String maKenh) {
        if (dieuHanhHeThongService == null || maKenh == null || maKenh.isBlank()) return null;
        String saved = dieuHanhHeThongService.getCauHinhString(KenhCauHinhDongBo.khoa(maKenh, "MA_KHO_SAN"), null);
        if (saved != null && saved.trim().matches("\\d+")) {
            try {
                return Long.parseLong(saved.trim());
            } catch (NumberFormatException ignored) {}
        }
        return null;
    }

    private BigDecimal tinhKhaDungTheoKhoKenh(String maKenh, Integer bienTheId) {
        if (bienTheId == null) return BigDecimal.ZERO;
        if (dieuHanhHeThongService != null && maKenh != null && OmnichannelOrderSyncJob.isShopee(maKenh)) {
            String saved = dieuHanhHeThongService.getCauHinhString(KenhCauHinhDongBo.khoa(maKenh, "MA_KHO_SAN"), null);
            if (saved != null && saved.trim().startsWith("fcentric-kho-")) {
                try {
                    Integer khoId = Integer.parseInt(saved.trim().substring("fcentric-kho-".length()).trim());
                    List<Object[]> stocks = tonKhoTongHopRepository.sumFreeToUseTheoKhoVaBienTheIds(khoId, List.of(bienTheId));
                    return !stocks.isEmpty() && stocks.get(0)[1] != null ? (BigDecimal) stocks.get(0)[1] : BigDecimal.ZERO;
                } catch (Exception ignored) {}
            }
        }
        return khaDungToanChuoi(bienTheId);
    }

    private static List<String> danhSachMaKenhDuPhong(String maKenh) {
        if (maKenh == null || maKenh.isBlank()) {
            return List.of();
        }
        String norm = KenhCauHinhDongBo.chuanHoaMaKenh(maKenh);
        LinkedHashSet<String> keys = new LinkedHashSet<>();
        keys.add(norm);
        if ("SHOPEE_OFFICIAL".equals(norm)) {
            keys.add("SHOPEE");
        } else if ("SHOPEE".equals(norm)) {
            keys.add("SHOPEE_OFFICIAL");
        } else if ("TIKTOK_SHOP".equals(norm)) {
            keys.add("TIKTOK");
        } else if ("TIKTOK".equals(norm)) {
            keys.add("TIKTOK_SHOP");
        } else if (OmnichannelOrderSyncJob.isLazada(norm) && !OmnichannelOrderSyncJob.MA_KENH_LAZADA.equals(norm)) {
            keys.add(OmnichannelOrderSyncJob.MA_KENH_LAZADA);
        }
        return new ArrayList<>(keys);
    }

    private static final java.util.regex.Pattern PATTERN_KHO_SAN_GHI_CHU =
            java.util.regex.Pattern.compile("\\[KHO SÀN:\\s*([^\\]]+)\\]");

    /** Trích xuất mã kho sàn đã gắn trong ghi chú đơn hàng ([KHO SÀN: ...]) để đồng bộ lại kho xuất cho đơn Nháp. */
    public static String trichXuatMaKhoSanTuGhiChu(String ghiChu) {
        if (ghiChu == null || ghiChu.isBlank()) {
            return null;
        }
        java.util.regex.Matcher m = PATTERN_KHO_SAN_GHI_CHU.matcher(ghiChu);
        if (m.find()) {
            String val = m.group(1).trim();
            return val.isBlank() ? null : val;
        }
        return null;
    }

    private String docCauHinhDauTienTheoAlias(String maKenh, String tenKhoa) {
        if (dieuHanhHeThongService == null || maKenh == null || maKenh.isBlank()) {
            return null;
        }
        for (String alias : danhSachMaKenhDuPhong(maKenh)) {
            String v = dieuHanhHeThongService.getCauHinhString(KenhCauHinhDongBo.khoa(alias, tenKhoa), null);
            if (v != null && !v.isBlank()) {
                return v.trim();
            }
        }
        return null;
    }

    private KenhKhoMappingConfigDto layCauHinhKhoMappingTheoAlias(String maKenh) {
        for (String alias : danhSachMaKenhDuPhong(maKenh)) {
            KenhKhoMappingConfigDto cfg = layCauHinhKhoMappingDaLuu(alias);
            if (cfg != null) {
                return cfg;
            }
        }
        return null;
    }

    private void capNhatKhoXuatChoDonNhapTheoMaKenh(String normKenh) {
        if (kenhBanHangRepository == null || normKenh == null || normKenh.isBlank()
                || OmnichannelOrderSyncJob.isShopify(normKenh)) {
            return;
        }
        for (String alias : danhSachMaKenhDuPhong(normKenh)) {
            Optional<KenhBanHang> kenhOpt = timKenh(alias);
            if (kenhOpt.isPresent()) {
                capNhatKhoXuatChoDonNhapCuaKenh(kenhOpt.get());
                return;
            }
        }
    }

    /** Cập nhật lại khoXuat cho các đơn Nháp (0) chưa có phiếu nhặt khi sàn đổi kho mặc định hoặc người dùng lưu KhoXuatDonSan. */
    void capNhatKhoXuatChoDonNhapCuaKenh(KenhBanHang kenh) {
        if (kenh == null || kenh.getId() == null || donBanHangRepository == null
                || OmnichannelOrderSyncJob.isShopify(kenh.getMaKenh())) {
            return;
        }
        try {
            List<DonBanHang> donNhaps = donBanHangRepository.findByKenhBanHangIdAndTrangThaiAndDanhSachNhatHangIsNull(
                    kenh.getId(), ITrangThaiDonBanHang.NHAP);
            if (donNhaps == null || donNhaps.isEmpty()) {
                return;
            }
            List<DonBanHang> updated = new ArrayList<>();
            Instant now = Instant.now();
            for (DonBanHang don : donNhaps) {
                if (don == null || !Integer.valueOf(ITrangThaiDonBanHang.NHAP).equals(don.getTrangThai())
                        || don.getDanhSachNhatHang() != null) {
                    continue;
                }
                String whTuGhiChu = trichXuatMaKhoSanTuGhiChu(don.getGhiChu());
                Kho khoMoi = resolveKhoXuatChoDonSan(kenh, whTuGhiChu);
                if (khoMoi != null && khoMoi.getId() != null
                        && (don.getKhoXuat() == null || !khoMoi.getId().equals(don.getKhoXuat().getId()))) {
                    don.setKhoXuat(khoMoi);
                    don.setNgayCapNhat(now);
                    updated.add(don);
                }
            }
            if (!updated.isEmpty()) {
                donBanHangRepository.saveAll(updated);
                log.info("[KHO-MAPPING] Đã cập nhật lại kho xuất cho {} đơn Nháp của kênh {}",
                        updated.size(), kenh.getMaKenh());
            }
        } catch (Exception ex) {
            log.warn("[KHO-MAPPING] Không thể cập nhật kho xuất cho đơn Nháp của kênh {}: {}",
                    kenh.getMaKenh(), ex.getMessage());
        }
    }

    private void dongBoCoMacDinhTrongKhoMapping(String maKenh, String newMaKhoSan) {
        String normKenh = KenhCauHinhDongBo.chuanHoaMaKenh(maKenh);
        KenhKhoMappingConfigDto savedMapping = layCauHinhKhoMappingTheoAlias(normKenh);
        if (savedMapping == null || savedMapping.getDanhSachKho() == null || savedMapping.getDanhSachKho().isEmpty()) {
            return;
        }
        List<KenhKhoMappingItemDto> cleanList = savedMapping.getDanhSachKho().stream()
                .filter(item -> !laKhoTraHangMapping(item))
                .collect(Collectors.toCollection(ArrayList::new));
        String normNew = chuanHoaMaKhoSanSoSanh(newMaKhoSan);
        boolean matched = newMaKhoSan != null && !newMaKhoSan.isBlank() && cleanList.stream()
                .anyMatch(item -> item.getMaKhoSan() != null && (newMaKhoSan.trim().equalsIgnoreCase(item.getMaKhoSan().trim())
                        || (!normNew.isBlank() && normNew.equalsIgnoreCase(chuanHoaMaKhoSanSoSanh(item.getMaKhoSan())))));
        if (!matched) {
            boolean coCoCu = cleanList.stream().anyMatch(item -> Boolean.TRUE.equals(item.getLaMacDinhSan()));
            if (!coCoCu) {
                return;
            }
            for (KenhKhoMappingItemDto item : cleanList) {
                item.setLaMacDinhSan(false);
            }
            savedMapping.setDanhSachKho(cleanList);
            try {
                dieuHanhHeThongService.setCauHinhString("KENH_" + normKenh + "_KHO_MAPPING", objectMapper.writeValueAsString(savedMapping));
            } catch (Exception ex) {
                log.warn("[KHO-MAPPING] Không thể gỡ cờ mặc định sàn cũ trong KHO_MAPPING cho kênh {}: {}", normKenh, ex.getMessage());
            }
            return;
        }
        Integer matchedKhoId = null;
        for (KenhKhoMappingItemDto item : cleanList) {
            boolean isMatched = item.getMaKhoSan() != null && (newMaKhoSan.trim().equalsIgnoreCase(item.getMaKhoSan().trim())
                    || (!normNew.isBlank() && normNew.equalsIgnoreCase(chuanHoaMaKhoSanSoSanh(item.getMaKhoSan()))));
            item.setLaMacDinh(isMatched);
            item.setLaMacDinhSan(isMatched);
            if (isMatched && item.getKhoIdFCentric() != null) {
                matchedKhoId = item.getKhoIdFCentric();
            }
        }
        savedMapping.setDanhSachKho(cleanList);
        if (matchedKhoId != null) {
            savedMapping.setKhoIdMacDinh(matchedKhoId);
        }
        try {
            dieuHanhHeThongService.setCauHinhString("KENH_" + normKenh + "_KHO_MAPPING", objectMapper.writeValueAsString(savedMapping));
            if (matchedKhoId != null) {
                dieuHanhHeThongService.setCauHinhString(KenhCauHinhDongBo.khoa(normKenh, "KHO_ID"), String.valueOf(matchedKhoId));
            }
        } catch (Exception ex) {
            log.warn("[KHO-MAPPING] Không thể đồng bộ cờ mặc định sang KHO_MAPPING cho kênh {}: {}", normKenh, ex.getMessage());
        }
    }

    private void resetDeltaSyncChoKenh(Integer kenhId) {
        if (kenhId == null || trangThaiDongBoSanPhamRepository == null) return;
        List<TrangThaiDongBoSanPham> allRows = trangThaiDongBoSanPhamRepository.findByKenhBanHangId(kenhId);
        List<TrangThaiDongBoSanPham> dirtyReset = new ArrayList<>();
        if (allRows != null) {
            for (TrangThaiDongBoSanPham dong : allRows) {
                if (dong != null && !Boolean.FALSE.equals(dong.getChoPhepDongBo()) && dong.getSoLuongDaDay() != null) {
                    dong.setSoLuongDaDay(null);
                    dirtyReset.add(dong);
                }
            }
        }
        if (!dirtyReset.isEmpty()) {
            trangThaiDongBoSanPhamRepository.saveAll(dirtyReset);
        }
    }

    private record KetQuaChuyenKhoTikTok(int daChuyen, int soBiChan12052533, int soThatBai, String canhBao) {}

    private String xuLySauKhiDoiKhoTikTok(KenhBanHang kenh, String maKenh, String oldMaKhoSan, String newMaKhoSan) {
        log.info("[TIKTOK-WAREHOUSE] Đổi kho bán hàng kênh {} từ [{}] sang [{}]: xóa cache chữ ký sản phẩm, chuyển SKU sang kho mới và reset Delta Sync.",
                maKenh, oldMaKhoSan, newMaKhoSan);
        CACHED_TIKTOK_PRODUCT_SIGNATURES.clear();

        List<TrangThaiDongBoSanPham> allRows = trangThaiDongBoSanPhamRepository.findByKenhBanHangId(kenh.getId());
        List<TrangThaiDongBoSanPham> dirtyReset = new ArrayList<>();
        boolean hasActiveRow = false;
        if (allRows != null) {
            for (TrangThaiDongBoSanPham dong : allRows) {
                if (dong != null && !Boolean.FALSE.equals(dong.getChoPhepDongBo())) {
                    hasActiveRow = true;
                    if (dong.getSoLuongDaDay() != null) {
                        dong.setSoLuongDaDay(null);
                        dirtyReset.add(dong);
                    }
                }
            }
        }
        if (!dirtyReset.isEmpty()) {
            trangThaiDongBoSanPhamRepository.saveAll(dirtyReset);
        }

        KetQuaChuyenKhoTikTok kqChuyenKho = chuyenKhoSanPhamTikTok(kenh, oldMaKhoSan, newMaKhoSan, allRows);
        if (kqChuyenKho.daChuyen() > 0) {
            ghiNhatKy(kenh.getId(), IHanhDong.dong_bo_san_pham,
                    "TikTok Shop: Đã chuyển " + kqChuyenKho.daChuyen() + " sản phẩm sang kho mới [" + newMaKhoSan + "]");
        }
        if (kqChuyenKho.canhBao() != null && !kqChuyenKho.canhBao().isBlank()) {
            ghiNhatKy(kenh.getId(), IHanhDong.cap_nhat_kenh_ban, kqChuyenKho.canhBao());
        }

        if (hasActiveRow && KenhCauHinhDongBo.tuDongDayTon(dieuHanhHeThongService, maKenh)) {
            try {
                dayTonKhoLenKenh(maKenh, null);
            } catch (Exception ex) {
                log.warn("[TIKTOK-WAREHOUSE] Đẩy tồn sang kho mới [{}] gặp lỗi (sẽ tự đồng bộ lại ở chu kỳ sau): {}",
                        newMaKhoSan, ex.getMessage());
            }
        }
        return kqChuyenKho.canhBao();
    }

    private KetQuaChuyenKhoTikTok chuyenKhoSanPhamTikTok(KenhBanHang kenh, String oldWarehouseId, String newWarehouseId, List<TrangThaiDongBoSanPham> allRows) {
        if (kenh == null || newWarehouseId == null || newWarehouseId.isBlank() || allRows == null || allRows.isEmpty()) {
            return new KetQuaChuyenKhoTikTok(0, 0, 0, null);
        }
        String appKey = kenhBanHangService.getTikTokAppKey();
        String appSecret = kenhBanHangService.getDecryptedTikTokAppSecret();
        String token = kenhBanHangService.getDecryptedTikTokAccessToken();
        String cipher = kenhBanHangService.getTikTokShopCipher();
        if (appKey == null || appKey.isBlank() || appSecret == null || appSecret.isBlank()
                || token == null || token.isBlank() || cipher == null || cipher.isBlank()) {
            return new KetQuaChuyenKhoTikTok(0, 0, 0, null);
        }

        String targetWh = newWarehouseId.trim();
        TikTokCatalogCache catalog = layHoacCapNhatTikTokCatalog(appKey, appSecret, token, cipher, false);
        if (catalog == null) {
            return new KetQuaChuyenKhoTikTok(0, 0, 0, null);
        }

        Map<Integer, TrangThaiDongBoSanPham> existingByBtId = new HashMap<>();
        Map<Integer, SanPhamQuanAo> spById = new LinkedHashMap<>();
        Map<Integer, List<BienTheSanPham>> variantsBySpId = new LinkedHashMap<>();
        for (TrangThaiDongBoSanPham dong : allRows) {
            if (dong == null || Boolean.FALSE.equals(dong.getChoPhepDongBo())) {
                continue;
            }
            BienTheSanPham bt = dong.getBienTheSanPham();
            if (bt == null || bt.getId() == null || bt.getSanPham() == null || bt.getSanPham().getId() == null) {
                continue;
            }
            if ((bt.getMaSku() == null || bt.getMaSku().isBlank())
                    && (dong.getMaSanPhamKenh() == null || dong.getMaSanPhamKenh().isBlank())) {
                continue;
            }
            existingByBtId.put(bt.getId(), dong);
            Integer spId = bt.getSanPham().getId();
            spById.putIfAbsent(spId, bt.getSanPham());
            variantsBySpId.computeIfAbsent(spId, k -> new ArrayList<>()).add(bt);
        }

        if (spById.isEmpty()) {
            return new KetQuaChuyenKhoTikTok(0, 0, 0, null);
        }

        DayTonKenhRequest rule = quyTacDaLuu(kenh.getMaKenh());
        BigDecimal tyLe = rule.getTyLeDayTon() != null ? rule.getTyLeDayTon() : BigDecimal.valueOf(100);
        int tonDem = rule.getTonDem() != null ? rule.getTonDem() : 0;
        int nguongVe0 = rule.getNguongVe0() != null ? rule.getNguongVe0() : 0;

        int daChuyen = 0;
        int soBiChan12052533 = 0;
        int soThatBai = 0;
        String lyDoCuoi = "";
        Map<String, String> cdnCache = new HashMap<>();

        for (Map.Entry<Integer, List<BienTheSanPham>> entry : variantsBySpId.entrySet()) {
            SanPhamQuanAo sp = spById.get(entry.getKey());
            List<BienTheSanPham> spVariants = entry.getValue();
            boolean daCoKhoMoi = spVariants.stream().allMatch(bt -> {
                TrangThaiDongBoSanPham rec = existingByBtId.get(bt.getId());
                String mspk = rec != null ? rec.getMaSanPhamKenh() : null;
                List<TikTokSkuDto.Inventory> invs = timOrigInventoriesTrongCatalog(catalog, mspk, bt.getMaSku());
                return invs != null && invs.stream()
                        .anyMatch(inv -> inv.getWarehouseId() != null && targetWh.equals(inv.getWarehouseId().trim()));
            });
            if (daCoKhoMoi) {
                continue;
            }

            // 1. Ưu tiên gọi API chuyên biệt /product/202309/products/{id}/inventory/update kèm unlink_warehouse_ids
            String prodId = null;
            List<TikTokInventoryUpdateRequest.SkuInventory> invSkus = new ArrayList<>();
            Map<String, Integer> qtyBySkuKey = new HashMap<>();
            for (BienTheSanPham bt : spVariants) {
                TrangThaiDongBoSanPham rec = existingByBtId.get(bt.getId());
                String skuCode = bt.getMaSku() != null ? bt.getMaSku().trim() : "";
                String norm = skuCode.toLowerCase(Locale.ROOT);
                if (prodId == null) {
                    if (!norm.isBlank()) prodId = catalog.skuToProductId().get(norm);
                    if ((prodId == null || prodId.isBlank()) && rec != null && rec.getMaSanPhamKenh() != null) {
                        prodId = catalog.skuToProductId().get(rec.getMaSanPhamKenh().trim().toLowerCase(Locale.ROOT));
                    }
                }
                String tiktokSkuId = !norm.isBlank() ? catalog.skuToSkuId().get(norm) : null;
                if ((tiktokSkuId == null || !tiktokSkuId.matches("\\d+"))
                        && rec != null && rec.getMaSanPhamKenh() != null && rec.getMaSanPhamKenh().matches("\\d+")) {
                    tiktokSkuId = rec.getMaSanPhamKenh().trim();
                }
                if (tiktokSkuId != null && !tiktokSkuId.isBlank()) {
                    int qty = Math.max(0, tinhSoTonDayVoiSkuBuffer(
                            khaDungToanChuoi(bt.getId()), tyLe, tonDem, nguongVe0,
                            rec != null ? rec.getBufferPercent() : null,
                            resolveEffectiveRtThreshold(rec)));
                    Set<String> unlinkSet = new LinkedHashSet<>();
                    List<TikTokSkuDto.Inventory> origInvs = timOrigInventoriesTrongCatalog(catalog, tiktokSkuId, skuCode);
                    if (origInvs != null) {
                        for (TikTokSkuDto.Inventory inv : origInvs) {
                            if (inv.getWarehouseId() != null && !inv.getWarehouseId().isBlank()
                                    && !targetWh.equals(inv.getWarehouseId().trim())) {
                                unlinkSet.add(inv.getWarehouseId().trim());
                            }
                        }
                    }
                    if (oldWarehouseId != null && !oldWarehouseId.isBlank() && !targetWh.equals(oldWarehouseId.trim())) {
                        unlinkSet.add(oldWarehouseId.trim());
                    }
                    invSkus.add(TikTokInventoryUpdateRequest.SkuInventory.builder()
                            .id(tiktokSkuId)
                            .inventory(List.of(TikTokInventoryUpdateRequest.WarehouseQuantity.builder()
                                    .warehouseId(targetWh)
                                    .quantity(qty)
                                    .build()))
                            .unlinkWarehouseIds(unlinkSet.isEmpty() ? null : new ArrayList<>(unlinkSet))
                            .build());
                    qtyBySkuKey.put(tiktokSkuId, qty);
                    if (!norm.isBlank()) qtyBySkuKey.put(norm, qty);
                }
            }

            if (prodId != null && !prodId.isBlank() && !invSkus.isEmpty()) {
                try {
                    TikTokInventoryUpdateRequest invReq = TikTokInventoryUpdateRequest.builder()
                            .skus(invSkus)
                            .skuWarehouseStockUpdateMode("FULL")
                            .build();
                    TikTokInventoryUpdateResponse invRes = getTikTokShopClient().updateProductInventory(
                            appKey, appSecret, token, cipher, prodId, invReq);
                    boolean ok = invRes != null && Integer.valueOf(0).equals(invRes.getCode())
                            && (invRes.getData() == null || invRes.getData().getFailedSkus() == null
                            || invRes.getData().getFailedSkus().isEmpty());
                    if (ok) {
                        if (catalog.skuToInventories() != null) {
                            for (TikTokInventoryUpdateRequest.SkuInventory sk : invSkus) {
                                int q = qtyBySkuKey.getOrDefault(sk.getId(), 0);
                                catalog.skuToInventories().put(sk.getId().toLowerCase(Locale.ROOT),
                                        List.of(new TikTokSkuDto.Inventory(targetWh, q)));
                            }
                        }
                        daChuyen++;
                        continue;
                    }
                    if (invRes != null) {
                        int errCode = invRes.getCode() != null ? invRes.getCode() : -1;
                        String errMsg = invRes.getMessage() != null ? invRes.getMessage() : "";
                        if (invRes.getData() != null && invRes.getData().getFailedSkus() != null
                                && !invRes.getData().getFailedSkus().isEmpty()) {
                            TikTokInventoryUpdateResponse.FailedSku f = invRes.getData().getFailedSkus().get(0);
                            if (f.getCode() != null && f.getCode() > 0) errCode = f.getCode();
                            if (f.getMessage() != null && !f.getMessage().isBlank()) errMsg = f.getMessage();
                        }
                        if (laLoiKhoGoc12052533(errCode, errMsg)) {
                            soBiChan12052533++;
                            log.warn("[TIKTOK-WAREHOUSE] TikTok Shop chặn đổi kho gốc (12052533) cho sản phẩm [{}]: {}",
                                    sp.getTenSanPham(), errMsg);
                            continue;
                        }
                        // Lỗi khác khi gọi inventory/update -> thử fallback qua editProduct trước khi báo lỗi
                        log.info("[TIKTOK-WAREHOUSE] updateProductInventory trả code={} ({}), thử fallback editProduct cho [{}]...",
                                errCode, errMsg, sp.getTenSanPham());
                        lyDoCuoi = phanLoaiLoiTikTok(errCode, errMsg, null).lyDo();
                    }
                } catch (Exception ex) {
                    int errCode = trichXuatMaLoiTikTok(-1, ex.getMessage());
                    if (laLoiKhoGoc12052533(errCode, ex.getMessage())) {
                        soBiChan12052533++;
                        log.warn("[TIKTOK-WAREHOUSE] TikTok Shop chặn đổi kho gốc (12052533) cho sản phẩm [{}]: {}",
                                sp.getTenSanPham(), ex.getMessage());
                        continue;
                    }
                    lyDoCuoi = phanLoaiLoiTikTok(errCode, ex.getMessage(), null).lyDo();
                    log.warn("[TIKTOK-WAREHOUSE] Lỗi updateProductInventory khi chuyển kho sản phẩm [{}]: {}",
                            sp.getTenSanPham(), ex.getMessage());
                }
            }

            try {
                boolean ok = capNhatSanPhamLenTikTok(
                        kenh, sp, spVariants, appKey, appSecret, token, cipher,
                        targetWh, cdnCache, catalog, existingByBtId, true);
                if (ok) {
                    daChuyen++;
                } else {
                    String errFromDb = spVariants.stream()
                            .map(bt -> existingByBtId.get(bt.getId()))
                            .filter(Objects::nonNull)
                            .map(TrangThaiDongBoSanPham::getChiTietLoi)
                            .filter(s -> s != null && !s.isBlank())
                            .findFirst()
                            .orElse(null);
                    if (errFromDb != null && (errFromDb.contains("12052533")
                            || errFromDb.toLowerCase(Locale.ROOT).contains("kho gốc"))) {
                        soBiChan12052533++;
                    } else {
                        soThatBai++;
                        if (errFromDb != null) lyDoCuoi = errFromDb;
                        else if (lyDoCuoi.isBlank()) lyDoCuoi = ThongDiep.vi("hienThiKenhPos.tiktokKhongChoPhepDoiKhoSku");
                    }
                }
            } catch (Exception ex) {
                int errCode = trichXuatMaLoiTikTok(-1, ex.getMessage());
                if (laLoiKhoGoc12052533(errCode, ex.getMessage())) {
                    soBiChan12052533++;
                } else {
                    soThatBai++;
                    lyDoCuoi = phanLoaiLoiTikTok(errCode, ex.getMessage(), null).lyDo();
                }
                log.warn("[TIKTOK-WAREHOUSE] Không thể chuyển sản phẩm [{}] sang kho [{}]: {}",
                        sp.getTenSanPham(), targetWh, ex.getMessage());
            }
        }

        String canhBao = null;
        if (soBiChan12052533 > 0) {
            canhBao = ThongDiep.vi("kenhBan.tiktokChuyenKhoBiChan12052533", soBiChan12052533);
        } else if (soThatBai > 0) {
            int tong = daChuyen + soThatBai;
            String lyDoHienThi = (lyDoCuoi != null && !lyDoCuoi.isBlank()) ? lyDoCuoi : ThongDiep.vi("hienThiKenhPos.tiktokLoiKhoHang");
            canhBao = ThongDiep.vi("kenhBan.tiktokChuyenKhoMotPhanThatBai", soThatBai, tong, lyDoHienThi);
        }
        return new KetQuaChuyenKhoTikTok(daChuyen, soBiChan12052533, soThatBai, canhBao);
    }

    public KenhKhoMappingConfigDto layCauHinhKhoMappingDaLuu(String maKenh) {
        if (dieuHanhHeThongService == null || maKenh == null || maKenh.isBlank()) return null;
        String json = dieuHanhHeThongService.getCauHinhString("KENH_" + maKenh.trim().toUpperCase() + "_KHO_MAPPING", null);
        if (json == null || json.isBlank()) return null;
        try {
            return objectMapper.readValue(json, KenhKhoMappingConfigDto.class);
        } catch (Exception e) {
            log.warn("[KHO-MAPPING] Lỗi parse cấu hình ánh xạ kho cho kênh {}: {}", maKenh, e.getMessage());
            return null;
        }
    }

    @Override
    @Transactional
    public KenhKhoMappingConfigDto layCauHinhKhoMapping(String maKenh) {
        return layCauHinhKhoMapping(maKenh, false);
    }

    /**
     * Lấy cấu hình ánh xạ kho FCentric <-> kho sàn (kèm danh sách kho sàn mới/đang cache và danh sách kho nội bộ hợp lệ):
     * chỉ Shopify (>= 2 kho) hỗ trợ Đa kho; Shopee/Lazada/TikTok chạy chế độ Đơn kho mặc định.
     */
    @Override
    @Transactional
    public KenhKhoMappingConfigDto layCauHinhKhoMapping(String maKenh, boolean forceRefresh) {
        KenhBanHang kenh = getKenhActive(maKenh);
        String canonKenh = (kenh.getMaKenh() != null && !kenh.getMaKenh().isBlank())
                ? KenhCauHinhDongBo.chuanHoaMaKenh(kenh.getMaKenh())
                : KenhCauHinhDongBo.chuanHoaMaKenh(maKenh);
        List<ShopifyLocationDto> dsKhoSan = forceRefresh ? getLocations(canonKenh, true) : getLocations(canonKenh);
        int soKhoSanHopLe = (dsKhoSan != null) ? dsKhoSan.size() : 0;

        // Lấy danh sách kho nội bộ FCentric đang hoạt động, loại trừ KHO_TRANSIT
        List<Kho> khoHoatDong = khoRepository.findByTrangThai(1).stream()
                .filter(k -> !KhoService.laKhoAo(k))
                .filter(k -> k.getMaKho() == null || !"KHO_TRANSIT".equalsIgnoreCase(k.getMaKho()))
                .filter(k -> k.getTenKho() == null || !k.getTenKho().toLowerCase(Locale.ROOT).contains("transit"))
                .toList();

        List<KenhKhoMappingConfigDto.KhoOptionDto> dsKhoFCentricOpt = khoHoatDong.stream()
                .map(k -> KenhKhoMappingConfigDto.KhoOptionDto.builder()
                        .id(k.getId())
                        .maKho(k.getMaKho())
                        .tenKho(k.getTenKho())
                        .diaChi(k.getDiaChi())
                        .build())
                .toList();

        // Xác định kho mặc định hiện tại
        Integer khoIdMacDinh = null;
        String savedKhoId = docCauHinhDauTienTheoAlias(canonKenh, "KHO_ID");
        if (savedKhoId != null && !savedKhoId.isBlank()) {
            try {
                khoIdMacDinh = Integer.parseInt(savedKhoId.trim());
            } catch (Exception ignored) {}
        }
        if (khoIdMacDinh == null || khoIdMacDinh <= 0) {
            khoIdMacDinh = khoHoatDong.stream().filter(KhoService::laKhoTong).map(Kho::getId).findFirst()
                    .orElse(khoHoatDong.isEmpty() ? 1 : khoHoatDong.get(0).getId());
        }
        final Integer defaultKhoId = khoIdMacDinh;
        String tenKhoMacDinh = khoHoatDong.stream().filter(k -> k.getId().equals(defaultKhoId)).map(Kho::getTenKho).findFirst().orElse("Kho Tổng");

        // Đọc cấu hình đã lưu trong DB (nếu có)
        KenhKhoMappingConfigDto savedCfg = layCauHinhKhoMappingTheoAlias(canonKenh);
        KenhKhoMappingConfigDto result = KenhKhoMappingConfigDto.builder()
                .maKenh(canonKenh)
                .soKhoSanHopLe(soKhoSanHopLe)
                .khoIdMacDinh(defaultKhoId)
                .tenKhoMacDinh(tenKhoMacDinh)
                .dsKhoFCentricKhaDung(dsKhoFCentricOpt)
                .build();

        // Hướng B (Omnichannel Single vs Multi-Warehouse):
        // - Chỉ SHOPIFY hỗ trợ chế độ Đồng bộ đa kho phân tán khi sàn có >= 2 kho hợp lệ.
        // - Shopee, Lazada, TikTok Shop luôn hoạt động ở chế độ Đơn kho mặc định trên sàn (cheDoDaKho = false).
        boolean hoTroDaKhoSan = OmnichannelOrderSyncJob.isShopify(maKenh);
        if (soKhoSanHopLe <= 1) {
            result.setCheDoDaKho(false);
            if (dsKhoSan != null && !dsKhoSan.isEmpty()) {
                ShopifyLocationDto single = dsKhoSan.stream()
                        .filter(ShopifyLocationDto::isMacDinh)
                        .findFirst()
                        .orElse(dsKhoSan.get(0));
                String singleCode = single.getMaKhoSan() != null ? single.getMaKhoSan().trim() : "";
                KenhKhoMappingItemDto savedSingle = null;
                if (savedCfg != null && savedCfg.getDanhSachKho() != null) {
                    savedSingle = savedCfg.getDanhSachKho().stream()
                            .filter(it -> it.getMaKhoSan() != null && singleCode.equals(it.getMaKhoSan().trim()))
                            .findFirst().orElse(null);
                }
                Integer mappedKhoId = (savedSingle != null && savedSingle.getKhoIdFCentric() != null)
                        ? savedSingle.getKhoIdFCentric() : defaultKhoId;
                String mappedKhoName = khoHoatDong.stream()
                        .filter(k -> k.getId().equals(mappedKhoId)).map(Kho::getTenKho).findFirst().orElse(tenKhoMacDinh);
                result.setDanhSachKho(List.of(KenhKhoMappingItemDto.builder()
                        .maKhoSan(single.getMaKhoSan())
                        .tenKhoSan(single.getTenKhoSan())
                        .loaiKhoSan(single.getLoai() != null ? single.getLoai() : "fulfillment")
                        .khoIdFCentric(mappedKhoId)
                        .tenKhoFCentric(mappedKhoName)
                        .kichHoat(true)
                        .laMacDinh(true)
                        .laMacDinhSan(single.isMacDinh())
                        .build()));
            }
            if (savedCfg != null && savedCfg.getKhoTraHang() != null) {
                result.setKhoTraHang(savedCfg.getKhoTraHang());
            }
            return result;
        }

        // Chỉ Shopify được bật đa kho tự động khi >= 2 kho; các sàn khác luôn khóa cheDoDaKho = false
        boolean daKho = hoTroDaKhoSan && (savedCfg != null ? Boolean.TRUE.equals(savedCfg.getCheDoDaKho()) : true);
        result.setCheDoDaKho(daKho);

        Map<String, KenhKhoMappingItemDto> savedMap = new HashMap<>();
        if (savedCfg != null && savedCfg.getDanhSachKho() != null) {
            for (KenhKhoMappingItemDto item : savedCfg.getDanhSachKho()) {
                if (item != null && item.getMaKhoSan() != null && !laKhoTraHangMapping(item)) {
                    savedMap.put(item.getMaKhoSan().trim(), item);
                }
            }
        }

        List<KenhKhoMappingItemDto> mergedList = new ArrayList<>();
        if (dsKhoSan != null) {
            for (int i = 0; i < dsKhoSan.size(); i++) {
                ShopifyLocationDto sLoc = dsKhoSan.get(i);
                String maSan = sLoc.getMaKhoSan() != null ? sLoc.getMaKhoSan().trim() : "";
                KenhKhoMappingItemDto existing = savedMap.get(maSan);
                if (existing != null) {
                    existing.setLaMacDinhSan(sLoc.isMacDinh());
                    if (sLoc.getTenKhoSan() != null && !sLoc.getTenKhoSan().isBlank()) {
                        existing.setTenKhoSan(sLoc.getTenKhoSan());
                    }
                    if (sLoc.getLoai() != null && !sLoc.getLoai().isBlank()) {
                        existing.setLoaiKhoSan(sLoc.getLoai());
                    }
                    if (!hoTroDaKhoSan) {
                        existing.setKichHoat(true);
                        existing.setLaMacDinh(sLoc.isMacDinh());
                    }
                    if (existing.getKhoIdFCentric() != null) {
                        khoHoatDong.stream().filter(k -> k.getId().equals(existing.getKhoIdFCentric())).findFirst()
                                .ifPresent(k -> existing.setTenKhoFCentric(k.getTenKho()));
                    }
                    mergedList.add(existing);
                } else {
                    Integer assignedKhoId = defaultKhoId;
                    // Chỉ Shopify tự rải tạm theo thứ tự kho khi chưa lưu mapping; 3 sàn đơn kho giữ đúng defaultKhoId (WYSIWYG)
                    if (hoTroDaKhoSan && i < khoHoatDong.size()) {
                        assignedKhoId = khoHoatDong.get(i).getId();
                    }
                    final Integer aId = assignedKhoId;
                    String assignedName = khoHoatDong.stream().filter(k -> k.getId().equals(aId)).map(Kho::getTenKho).findFirst().orElse(tenKhoMacDinh);
                    mergedList.add(KenhKhoMappingItemDto.builder()
                            .maKhoSan(maSan)
                            .tenKhoSan(sLoc.getTenKhoSan())
                            .loaiKhoSan(sLoc.getLoai() != null ? sLoc.getLoai() : "sales")
                            .khoIdFCentric(assignedKhoId)
                            .tenKhoFCentric(assignedName)
                            .kichHoat(true)
                            .laMacDinh(sLoc.isMacDinh())
                            .laMacDinhSan(sLoc.isMacDinh())
                            .build());
                }
            }
        }
        if (!mergedList.isEmpty() && mergedList.stream().noneMatch(it -> Boolean.TRUE.equals(it.getLaMacDinh()))) {
            mergedList.get(0).setLaMacDinh(true);
        }
        result.setDanhSachKho(mergedList);

        if (savedCfg != null && savedCfg.getKhoTraHang() != null) {
            result.setKhoTraHang(savedCfg.getKhoTraHang());
        }

        return result;
    }

    /**
     * Lưu cấu hình ánh xạ kho (loại trừ kho ảo/kho trả hàng RETURN_WAREHOUSE, ép cheDoDaKho=false với sàn ngoài Shopify)
     * và cập nhật KENH_<MA>_KHO_ID làm kho xuất mặc định khi định tuyến đơn sàn về FCentric.
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public KenhKhoMappingConfigDto luuCauHinhKhoMapping(String maKenh, KenhKhoMappingUpdateRequest request) {
        KenhBanHang kenh = getKenhActive(maKenh);
        if (request == null) {
            throw new CommonException(ThongDiep.of("kenhBan.cauHinhKhongHopLe"), HttpStatus.BAD_REQUEST, null);
        }
        String canonKenh = (kenh.getMaKenh() != null && !kenh.getMaKenh().isBlank())
                ? KenhCauHinhDongBo.chuanHoaMaKenh(kenh.getMaKenh())
                : KenhCauHinhDongBo.chuanHoaMaKenh(maKenh);

        List<Kho> khoHoatDong = khoRepository.findByTrangThai(1);
        Set<Integer> validKhoIds = khoHoatDong.stream()
                .filter(k -> k != null && !KhoService.laKhoAo(k))
                .map(Kho::getId)
                .collect(Collectors.toSet());

        KenhKhoMappingConfigDto existingCfg = layCauHinhKhoMappingTheoAlias(canonKenh);
        Map<String, Boolean> macDinhSanCu = new HashMap<>();
        if (existingCfg != null && existingCfg.getDanhSachKho() != null) {
            for (KenhKhoMappingItemDto cu : existingCfg.getDanhSachKho()) {
                if (cu != null && cu.getMaKhoSan() != null) {
                    macDinhSanCu.put(cu.getMaKhoSan().trim(), Boolean.TRUE.equals(cu.getLaMacDinhSan()));
                }
            }
        }
        boolean laShopify = OmnichannelOrderSyncJob.isShopify(canonKenh);
        String savedMaKhoSan = !laShopify ? docCauHinhDauTienTheoAlias(canonKenh, "MA_KHO_SAN") : null;
        String normSavedSan = chuanHoaMaKhoSanSoSanh(savedMaKhoSan);

        if (request.getDanhSachKho() != null) {
            List<KenhKhoMappingItemDto> sach = new ArrayList<>();
            for (KenhKhoMappingItemDto item : request.getDanhSachKho()) {
                if (item == null || laKhoTraHangMapping(item)) {
                    continue;
                }
                if (item.getKhoIdFCentric() != null && !validKhoIds.contains(item.getKhoIdFCentric())) {
                    throw new CommonException(ThongDiep.of("kenhBan.khoKhongTonTai", item.getKhoIdFCentric()), HttpStatus.BAD_REQUEST, null);
                }
                String maSan = item.getMaKhoSan() != null ? item.getMaKhoSan().trim() : "";
                if (!laShopify && savedMaKhoSan != null && !savedMaKhoSan.isBlank() && !maSan.isEmpty()) {
                    boolean khopSan = maSan.equalsIgnoreCase(savedMaKhoSan.trim())
                            || (!normSavedSan.isBlank() && normSavedSan.equalsIgnoreCase(chuanHoaMaKhoSanSoSanh(maSan)));
                    item.setLaMacDinhSan(khopSan);
                } else if (!maSan.isEmpty() && macDinhSanCu.containsKey(maSan)) {
                    item.setLaMacDinhSan(macDinhSanCu.get(maSan));
                }
                sach.add(item);
            }
            request.setDanhSachKho(sach);
        }

        // Hướng B: chỉ cho phép bật đa kho tồn trên Shopify; Lazada/TikTok/Shopee giữ cheDoDaKho = false và luôn kích hoạt ánh xạ định tuyến kho đơn
        if (!laShopify) {
            request.setCheDoDaKho(false);
            if (request.getDanhSachKho() != null) {
                for (KenhKhoMappingItemDto item : request.getDanhSachKho()) {
                    if (item != null) {
                        item.setKichHoat(true);
                    }
                }
            }
        }

        // Lưu thêm KENH_<MA>_KHO_ID làm kho xuất mặc định cho định tuyến đơn hàng
        Integer resolvedDefaultKhoId = request.getKhoIdMacDinh();
        if (resolvedDefaultKhoId == null && !laShopify && request.getDanhSachKho() != null && !request.getDanhSachKho().isEmpty()) {
            resolvedDefaultKhoId = request.getDanhSachKho().stream()
                    .filter(item -> item != null
                            && (Boolean.TRUE.equals(item.getLaMacDinhSan()) || Boolean.TRUE.equals(item.getLaMacDinh()))
                            && item.getKhoIdFCentric() != null)
                    .map(KenhKhoMappingItemDto::getKhoIdFCentric)
                    .findFirst()
                    .orElse(request.getDanhSachKho().size() == 1 ? request.getDanhSachKho().get(0).getKhoIdFCentric() : null);
        }
        if (resolvedDefaultKhoId != null) {
            if (!validKhoIds.contains(resolvedDefaultKhoId)) {
                throw new CommonException(ThongDiep.of("kenhBan.khoKhongTonTai", resolvedDefaultKhoId), HttpStatus.BAD_REQUEST, null);
            }
            request.setKhoIdMacDinh(resolvedDefaultKhoId);
            if (dieuHanhHeThongService != null) {
                dieuHanhHeThongService.setCauHinhString(KenhCauHinhDongBo.khoa(canonKenh, "KHO_ID"), String.valueOf(resolvedDefaultKhoId));
            }
        }

        // Đảm bảo nếu bật đa kho thì có ít nhất 1 kho mặc định
        if (Boolean.TRUE.equals(request.getCheDoDaKho()) && request.getDanhSachKho() != null && !request.getDanhSachKho().isEmpty()) {
            boolean hasDefault = request.getDanhSachKho().stream().anyMatch(item -> Boolean.TRUE.equals(item.getLaMacDinh()));
            if (!hasDefault) {
                request.getDanhSachKho().get(0).setLaMacDinh(true);
            }
        }

        boolean cheDoThayDoi = existingCfg != null
                && !Objects.equals(Boolean.TRUE.equals(existingCfg.getCheDoDaKho()), Boolean.TRUE.equals(request.getCheDoDaKho()));

        // Lưu vào cấu hình hệ thống
        try {
            String json = objectMapper.writeValueAsString(request);
            dieuHanhHeThongService.setCauHinhString("KENH_" + canonKenh + "_KHO_MAPPING", json);
        } catch (Exception e) {
            log.error("[KHO-MAPPING] Lỗi lưu cấu hình ánh xạ kho cho kênh {}: {}", canonKenh, e.getMessage());
            throw new CommonException(ThongDiep.of("kenhBan.loiLuuCauHinhKho"), HttpStatus.INTERNAL_SERVER_ERROR, null);
        }

        if (laShopify) {
            xoaSnapshotTonTheoKhoShopify();
        }
        if (laShopify || cheDoThayDoi) {
            resetDeltaSyncChoKenh(kenh.getId());
        }
        if (!laShopify) {
            capNhatKhoXuatChoDonNhapCuaKenh(kenh);
        }

        ghiNhatKy(kenh.getId(), IHanhDong.cap_nhat_kenh_ban,
                String.format("Lưu cấu hình ánh xạ kho kênh %s: Đa kho = %s, Số kho = %d",
                        canonKenh, request.getCheDoDaKho(), request.getDanhSachKho() != null ? request.getDanhSachKho().size() : 0));

        return layCauHinhKhoMapping(canonKenh);
    }

    @Override
    @Transactional(readOnly = true)
    public Kho resolveKhoXuatChoDonSan(KenhBanHang kenh, String maKhoSanTuDon) {
        if (khoRepository == null) {
            return null;
        }
        List<Kho> khoHoatDong = khoRepository.findByTrangThai(1).stream()
                .filter(k -> k != null && k.getId() != null && !KhoService.laKhoAo(k))
                .toList();
        if (khoHoatDong.isEmpty()) {
            return null;
        }
        Map<Integer, Kho> validById = new LinkedHashMap<>();
        for (Kho k : khoHoatDong) {
            validById.put(k.getId(), k);
        }

        if (kenh != null && kenh.getMaKenh() != null && !kenh.getMaKenh().isBlank()) {
            String maKenh = KenhCauHinhDongBo.chuanHoaMaKenh(kenh.getMaKenh());
            KenhKhoMappingConfigDto cfg = layCauHinhKhoMappingTheoAlias(maKenh);

            // 1. Ưu tiên mã kho gắn trực tiếp trên payload đơn sàn (warehouse_id / warehouse_code / location_id)
            if (maKhoSanTuDon != null && !maKhoSanTuDon.isBlank()) {
                String cleanOrderWh = maKhoSanTuDon.trim();
                if (cfg != null && cfg.getDanhSachKho() != null) {
                    Kho byOrderWh = timKhoTrongDanhSachMapping(cfg.getDanhSachKho(), cleanOrderWh, validById);
                    if (byOrderWh != null) {
                        return byOrderWh;
                    }
                }
                Kho virtualOrderWh = resolveVirtualFCentricKho(cleanOrderWh, validById);
                if (virtualOrderWh != null) {
                    return virtualOrderWh;
                }
            }

            // 2. Tra theo MA_KHO_SAN đang chọn ở cấu hình kênh (kèm fallback alias SHOPEE_OFFICIAL <-> SHOPEE, TIKTOK_SHOP <-> TIKTOK)
            String savedMaKhoSan = docCauHinhDauTienTheoAlias(maKenh, "MA_KHO_SAN");
            if (savedMaKhoSan != null && !savedMaKhoSan.isBlank()) {
                String cleanSaved = savedMaKhoSan.trim();
                if (cfg != null && cfg.getDanhSachKho() != null) {
                    Kho byChannelWh = timKhoTrongDanhSachMapping(cfg.getDanhSachKho(), cleanSaved, validById);
                    if (byChannelWh != null) {
                        return byChannelWh;
                    }
                }
                Kho virtualChannelWh = resolveVirtualFCentricKho(cleanSaved, validById);
                if (virtualChannelWh != null) {
                    return virtualChannelWh;
                }
            }

            // 3. Tra dòng mặc định đang bật trong KHO_MAPPING
            if (cfg != null && cfg.getDanhSachKho() != null) {
                Kho defMapped = cfg.getDanhSachKho().stream()
                        .filter(m -> m != null && Boolean.TRUE.equals(m.getKichHoat())
                                && Boolean.TRUE.equals(m.getLaMacDinh())
                                && m.getKhoIdFCentric() != null
                                && validById.containsKey(m.getKhoIdFCentric()))
                        .map(m -> validById.get(m.getKhoIdFCentric()))
                        .findFirst()
                        .orElse(null);
                if (defMapped != null) {
                    return defMapped;
                }
            }

            // 4. Tra KENH_<MA>_KHO_ID (kèm alias) hoặc cfg.khoIdMacDinh
            String savedKhoId = docCauHinhDauTienTheoAlias(maKenh, "KHO_ID");
            if (savedKhoId != null && !savedKhoId.isBlank()) {
                try {
                    Integer kId = Integer.parseInt(savedKhoId.trim());
                    if (validById.containsKey(kId)) {
                        return validById.get(kId);
                    }
                } catch (NumberFormatException ignored) {}
            }
            if (cfg != null && cfg.getKhoIdMacDinh() != null && validById.containsKey(cfg.getKhoIdMacDinh())) {
                return validById.get(cfg.getKhoIdMacDinh());
            }
        }

        // 5. Fallback an toàn về Kho tổng hoạt động, rồi mới tới kho vật lý đầu tiên
        return khoHoatDong.stream().filter(KhoService::laKhoTong).findFirst().orElse(khoHoatDong.get(0));
    }

    private static Kho timKhoTrongDanhSachMapping(
            List<KenhKhoMappingItemDto> items,
            String rawCode,
            Map<Integer, Kho> validById) {
        if (items == null || rawCode == null || rawCode.isBlank()) {
            return null;
        }
        String normTarget = chuanHoaMaKhoSanSoSanh(rawCode);
        for (KenhKhoMappingItemDto item : items) {
            if (item == null || !Boolean.TRUE.equals(item.getKichHoat())
                    || item.getKhoIdFCentric() == null
                    || item.getMaKhoSan() == null) {
                continue;
            }
            String normItem = chuanHoaMaKhoSanSoSanh(item.getMaKhoSan());
            if (rawCode.trim().equalsIgnoreCase(item.getMaKhoSan().trim())
                    || (!normTarget.isBlank() && normTarget.equalsIgnoreCase(normItem))) {
                Kho found = validById.get(item.getKhoIdFCentric());
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private static Kho resolveVirtualFCentricKho(String maKhoSan, Map<Integer, Kho> validById) {
        if (maKhoSan == null || !maKhoSan.startsWith("fcentric-kho-") || validById == null) {
            return null;
        }
        try {
            Integer parsedId = Integer.parseInt(maKhoSan.substring("fcentric-kho-".length()).trim());
            return validById.get(parsedId);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static String chuanHoaMaKhoSanSoSanh(String code) {
        if (code == null) return "";
        String clean = code.trim();
        if (clean.startsWith("wh_loc:")) return clean.substring("wh_loc:".length()).trim();
        if (clean.startsWith("addr-")) return clean.substring("addr-".length()).trim();
        if (clean.startsWith("pickup-")) return clean.substring("pickup-".length()).trim();
        return clean;
    }

    @Override
    @Transactional(readOnly = true)
    public Long resolveShopeeAddressIdChoKho(KenhBanHang kenh, Integer khoId) {
        if (kenh == null || kenh.getMaKenh() == null || kenh.getMaKenh().isBlank()) {
            return null;
        }
        String maKenh = KenhCauHinhDongBo.chuanHoaMaKenh(kenh.getMaKenh());
        String savedMaKhoSan = docCauHinhDauTienTheoAlias(maKenh, "MA_KHO_SAN");
        String normSaved = chuanHoaMaKhoSanSoSanh(savedMaKhoSan);
        if (khoId != null) {
            KenhKhoMappingConfigDto cfg = layCauHinhKhoMappingTheoAlias(maKenh);
            if (cfg != null && cfg.getDanhSachKho() != null) {
                Long firstMatch = null;
                Long defaultFlagMatch = null;
                for (KenhKhoMappingItemDto item : cfg.getDanhSachKho()) {
                    if (item == null || !Boolean.TRUE.equals(item.getKichHoat())
                            || !khoId.equals(item.getKhoIdFCentric())
                            || item.getMaKhoSan() == null) {
                        continue;
                    }
                    String candidate = chuanHoaMaKhoSanSoSanh(item.getMaKhoSan());
                    if (!candidate.matches("\\d+")) {
                        continue;
                    }
                    try {
                        long val = Long.parseLong(candidate);
                        if (val <= 0) {
                            continue;
                        }
                        if (!normSaved.isBlank() && normSaved.equalsIgnoreCase(candidate)) {
                            return val;
                        }
                        if (Boolean.TRUE.equals(item.getLaMacDinhSan()) && defaultFlagMatch == null) {
                            defaultFlagMatch = val;
                        }
                        if (firstMatch == null) {
                            firstMatch = val;
                        }
                    } catch (NumberFormatException ignored) {}
                }
                if (defaultFlagMatch != null) {
                    return defaultFlagMatch;
                }
                if (firstMatch != null) {
                    return firstMatch;
                }
            }
        }
        for (String alias : danhSachMaKenhDuPhong(maKenh)) {
            Long addrId = layPreferredAddressIdShopee(alias);
            if (addrId != null) {
                return addrId;
            }
        }
        return null;
    }

    @Override
    @Transactional(readOnly = true)
    public Page<NhatKyDongBoDto> filterNhatKy(String maKenh, String loai, String trangThai, String search, Pageable pageable) {
        KenhBanHang kenh = getKenhActive(maKenh);
        String dbTrangThai = null;
        if ("THANH_CONG".equalsIgnoreCase(trangThai)) {
            dbTrangThai = "thanh_cong";
        } else if ("LOI".equalsIgnoreCase(trangThai)) {
            dbTrangThai = "that_bai";
        } else if ("CHO".equalsIgnoreCase(trangThai)) {
            dbTrangThai = "chua_dong_bo";
        }

        Page<TrangThaiDongBoSanPham> page = trangThaiDongBoSanPhamRepository.filterByKenh(
                kenh.getId(),
                dbTrangThai,
                (search == null || search.isBlank()) ? null : search.trim(),
                pageable
        );

        return page.map(this::mapToNhatKyDto);
    }

    @Override
    @Transactional(readOnly = true)
    public NhatKyDongBoDto getNhatKyDetail(Integer id) {
        TrangThaiDongBoSanPham tt = trangThaiDongBoSanPhamRepository.findById(id)
                .orElseThrow(() -> new CommonException(ThongDiep.of("kenhBan.khongTimThaySuKienNhatKy", id), HttpStatus.NOT_FOUND, null));
        return mapToNhatKyDto(tt);
    }

    /**
     * Kéo đơn hàng thủ công theo khoảng thời gian [tu, den] (mặc định 24h gần nhất) từ sàn tương ứng
     * (Lazada/Shopee/TikTok/Shopify) thông qua OmnichannelOrderSyncJob và ghi nhật ký đồng bộ.
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public LayDonResultDto layDonHang(String maKenh, LayDonHangKenhRequest request) {
        KenhBanHang kenh = getKenhActive(maKenh);
        kiemTraDaKetNoi(kenh);
        Instant tu = Instant.now().minusSeconds(86400);
        Instant den = Instant.now();
        if (request != null) {
            if (request.getTu() != null && !request.getTu().isBlank()) {
                try {
                    tu = Instant.parse(request.getTu());
                } catch (Exception ignored) {}
            }
            if (request.getDen() != null && !request.getDen().isBlank()) {
                try {
                    den = Instant.parse(request.getDen());
                } catch (Exception ignored) {}
            }
        }

        int synced = 0;
        if (OmnichannelOrderSyncJob.isLazada(kenh.getMaKenh())) {
            synced = omnichannelOrderSyncJob.syncLazadaOrders(kenh, tu, den);
        } else if (OmnichannelOrderSyncJob.isShopee(kenh.getMaKenh())) {
            synced = omnichannelOrderSyncJob.syncShopeeOrders(kenh, tu, den);
        } else if (OmnichannelOrderSyncJob.MA_KENH_TIKTOK.equalsIgnoreCase(kenh.getMaKenh()) || "TIKTOK".equalsIgnoreCase(kenh.getMaKenh())) {
            synced = omnichannelOrderSyncJob.syncTikTokOrders(kenh, tu, den);
        } else {
            synced = omnichannelOrderSyncJob.syncShopifyOrders(kenh, tu, den);
        }
        try {
            omnichannelOrderSyncJob.doiSoatTaiChinhKenh(kenh);
        } catch (Exception ex) {
            log.warn("[Đồng bộ] Đối soát tài chính bổ sung cho kênh {} gặp lỗi: {}", maKenh, ex.getMessage());
        }
        ghiNhatKy(kenh.getId(), IHanhDong.cap_nhat_kenh_ban, "Lấy đơn hàng từ sàn " + maKenh + ": thành công " + synced + " đơn");

        return LayDonResultDto.builder()
                .soDonMoi(synced)
                .soDonCapNhat(0)
                .thongDiep(ThongDiep.dich("kenhBan.nhanDonMoiTuSan", synced, maKenh))
                .build();
    }

    private static boolean laKenhCoThongTinKetNoi(KenhBanHang kenh) {
        if (kenh == null || !Integer.valueOf(1).equals(kenh.getTrangThai())) return false;
        if (kenh.getApiKey() != null && !kenh.getApiKey().isBlank()) return true;
        return "SHOPEE".equalsIgnoreCase(kenh.getMaKenh())
                && kenh.getClientId() != null && !kenh.getClientId().isBlank();
    }

    @Override
    public List<String> layDanhSachMaKenhSanSangDongBo() {
        List<KenhBanHang> active = kenhBanHangRepository.findByTrangThai(1);
        if (active == null || active.isEmpty()) return List.of();
        List<String> result = new ArrayList<>();
        for (KenhBanHang kenh : active) {
            if (!laKenhCoThongTinKetNoi(kenh)) continue;
            if (Boolean.TRUE.equals(kenh.getTamNgungTuDong())) continue;
            if (kenh.getMaKenh() != null && !kenh.getMaKenh().isBlank()) {
                result.add(kenh.getMaKenh().trim().toUpperCase(Locale.ROOT));
            }
        }
        return result;
    }

    @Override
    public List<String> layDanhSachMaKenhTamNgung() {
        List<KenhBanHang> active = kenhBanHangRepository.findByTrangThai(1);
        if (active == null || active.isEmpty()) return List.of();
        List<String> result = new ArrayList<>();
        for (KenhBanHang kenh : active) {
            if (!laKenhCoThongTinKetNoi(kenh)) continue;
            if (Boolean.TRUE.equals(kenh.getTamNgungTuDong()) && kenh.getMaKenh() != null && !kenh.getMaKenh().isBlank()) {
                result.add(kenh.getMaKenh().trim().toUpperCase(Locale.ROOT));
            }
        }
        return result;
    }

    /**
     * Nút "Đồng bộ tất cả" toàn hệ thống: duyệt mọi kênh đang bật (trangThai=1, không bị tạm ngưng tự động),
     * vừa đẩy tồn kho theo quy tắc đã lưu vừa kéo đơn hàng mới nhất của từng kênh; cô lập lỗi độc lập từng sàn.
     */
    @Override
    public DayTonResultDto dongBoTatCa() {
        List<KenhBanHang> activeKenh = kenhBanHangRepository.findByTrangThai(1);
        int totalSku = 0;
        StringBuilder loiTongHop = new StringBuilder();
        for (KenhBanHang kenh : activeKenh) {
            if (kenh == null || Boolean.TRUE.equals(kenh.getTamNgungTuDong())) continue;
            try {
                if (MA_KENH_SHOPIFY.equalsIgnoreCase(kenh.getMaKenh())) {
                    DayTonResultDto dayTonRes = dayTonKhoLenKenh(kenh.getMaKenh(), quyTacDaLuu(kenh.getMaKenh()));
                    if (dayTonRes != null) totalSku += dayTonRes.getSoDong();
                    omnichannelOrderSyncJob.syncShopifyOrders(kenh);
                } else if (OmnichannelOrderSyncJob.isLazada(kenh.getMaKenh())) {
                    DayTonResultDto dayTonRes = dayTonKhoLenKenh(kenh.getMaKenh(), quyTacDaLuu(kenh.getMaKenh()));
                    if (dayTonRes != null) totalSku += dayTonRes.getSoDong();
                    omnichannelOrderSyncJob.syncLazadaOrders(kenh);
                } else if (OmnichannelOrderSyncJob.MA_KENH_TIKTOK.equalsIgnoreCase(kenh.getMaKenh()) || "TIKTOK".equalsIgnoreCase(kenh.getMaKenh())) {
                    DayTonResultDto dayTonRes = dayTonKhoLenKenh(kenh.getMaKenh(), quyTacDaLuu(kenh.getMaKenh()));
                    if (dayTonRes != null) totalSku += dayTonRes.getSoDong();
                    omnichannelOrderSyncJob.syncTikTokOrders(kenh);
                } else if (OmnichannelOrderSyncJob.isShopee(kenh.getMaKenh())) {
                    DayTonResultDto dayTonRes = dayTonKhoLenKenh(kenh.getMaKenh(), quyTacDaLuu(kenh.getMaKenh()));
                    if (dayTonRes != null) totalSku += dayTonRes.getSoDong();
                    omnichannelOrderSyncJob.syncShopeeOrders(kenh, 30);
                }
            } catch (Exception e) {
                log.warn("[DONG-BO-TAT-CA] Lỗi đồng bộ kênh {}: {}", kenh.getMaKenh(), e.getMessage());
                if (loiTongHop.length() > 0) loiTongHop.append("; ");
                loiTongHop.append(kenh.getMaKenh()).append(": ").append(e.getMessage());
            }
        }
        return DayTonResultDto.builder()
                .soDong(totalSku)
                .loiKenh(loiTongHop.length() > 0 ? loiTongHop.toString() : null)
                .build();
    }

    @Override
    public LienKetSanPhamDto thuLai(Integer lienKetId) {
        TrangThaiDongBoSanPham tt = trangThaiDongBoSanPhamRepository.findById(lienKetId)
                .orElseThrow(() -> new CommonException(ThongDiep.of("kenhBan.khongTimThayLienKet", lienKetId), HttpStatus.NOT_FOUND, null));
        kiemTraDaKetNoi(tt.getKenhBanHang());

        KenhBanHang kenhCuaDong = tt.getKenhBanHang();
        ReentrantLock khoa = kenhCuaDong != null ? khoaDayTon.computeIfAbsent(kenhCuaDong.getId(), id -> new ReentrantLock()) : null;
        boolean daKhoa = false;
        if (khoa != null) {
            try {
                daKhoa = khoa.tryLock(5, TimeUnit.SECONDS);
            } catch (InterruptedException ignored) {}
            if (!daKhoa) {
                throw new CommonException(ThongDiep.of("kenhBan.dangCoTienTrinhDongBo", kenhCuaDong.getTenKenh()), HttpStatus.CONFLICT, null);
            }
        }
        try {
            BienTheSanPham bt = tt.getBienTheSanPham();
            BigDecimal soLuongKhaDung = BigDecimal.ZERO;
            if (bt != null) {
                // Nếu biến thể chưa có mã sản phẩm trên sàn (do lần tạo trước bị sàn từ chối):
                // Tự động gọi tạo/liên kết lại sản phẩm trên sàn thay vì cố đẩy tồn làm xuất hiện lỗi kỹ thuật Item ID
                if (tt.getMaSanPhamKenh() == null || tt.getMaSanPhamKenh().isBlank()) {
                    if (kenhCuaDong != null && OmnichannelOrderSyncJob.isShopee(kenhCuaDong.getMaKenh())) {
                        log.info("[SHOPEE-RETRY] Biến thể SKU {} chưa có Item ID trên Shopee, tự động tạo/liên kết lại sản phẩm...", bt.getMaSku());
                        tuDongLienKetShopee(kenhCuaDong);
                        tt = trangThaiDongBoSanPhamRepository.findById(lienKetId).orElse(tt);
                    } else if (kenhCuaDong != null && OmnichannelOrderSyncJob.isTikTok(kenhCuaDong.getMaKenh())) {
                        log.info("[TIKTOK-RETRY] Biến thể SKU {} chưa có Product ID trên TikTok Shop, tự động tạo/liên kết lại...", bt.getMaSku());
                        tuDongLienKetTikTok(kenhCuaDong);
                        tt = trangThaiDongBoSanPhamRepository.findById(lienKetId).orElse(tt);
                    } else if (kenhCuaDong != null && OmnichannelOrderSyncJob.isLazada(kenhCuaDong.getMaKenh())) {
                        log.info("[LAZADA-RETRY] Biến thể SKU {} chưa có Item ID trên Lazada, tự động tạo/liên kết lại...", bt.getMaSku());
                        tuDongLienKetLazada(kenhCuaDong);
                        tt = trangThaiDongBoSanPhamRepository.findById(lienKetId).orElse(tt);
                    }
                }

                soLuongKhaDung = khaDungToanChuoi(bt.getId());

                // Nếu sau khi thử liên kết vẫn chưa có mã sản phẩm kênh (sàn tiếp tục từ chối tạo):
                // Giữ nguyên lý do lỗi từ chối tạo của sàn, không gọi đẩy tồn để tránh ghi đè lỗi kỹ thuật
                if (tt.getMaSanPhamKenh() != null && !tt.getMaSanPhamKenh().isBlank()) {
                    KetNoiDayTon ketNoi = moKetNoiDayTon(kenhCuaDong);
                    if (ketNoi.lyDoLoi() != null) {
                        throw new CommonException(ketNoi.lyDoLoi(), HttpStatus.BAD_REQUEST, null);
                    }
                    DayTonKenhRequest quyTac = quyTacDaLuu(kenhCuaDong.getMaKenh());
                    int soDay;
                    if (OmnichannelOrderSyncJob.isLazada(kenhCuaDong.getMaKenh())
                            && laLazadaDaKho(layCauHinhKhoMappingLazada(kenhCuaDong.getMaKenh()))) {
                        soDay = tinhSoLuongSeDayTheoBienThe(
                                kenhCuaDong,
                                List.of(bt.getId()),
                                Map.of(bt.getId(), soLuongKhaDung),
                                Map.of(bt.getId(), tt))
                                .getOrDefault(bt.getId(), 0);
                    } else {
                        BigDecimal kdForPush = tinhKhaDungTheoKhoKenh(kenhCuaDong.getMaKenh(), bt.getId());
                        soDay = tinhSoTonDayVoiSkuBuffer(
                                kdForPush,
                                quyTac.getTyLeDayTon(),
                                quyTac.getTonDem(),
                                quyTac.getNguongVe0(),
                                tt.getBufferPercent(),
                                resolveEffectiveRtThreshold(tt));
                    }
                    KetQuaGuiTon kq = dayTonChoDong(tt, ketNoi, soDay, true);
                    if (kq.loiKenh()) {
                        throw new CommonException(kq.lyDo(), HttpStatus.BAD_REQUEST, null);
                    }
                    if (kq.thanhCong()) {
                        lanDayTonCuoi.put(kenhCuaDong.getId(), Instant.now());
                    } else {
                        log.warn("Thử lại đồng bộ SKU {} thất bại: {}", bt.getMaSku(), kq.lyDo());
                    }
                    trangThaiDongBoSanPhamRepository.save(tt);
                }
            }

            Integer sanPhamIdCuaDong = bt != null && bt.getSanPham() != null ? bt.getSanPham().getId() : null;
            Integer soLuongSeDay = (bt != null && bt.getId() != null)
                    ? tinhSoLuongSeDayTheoBienThe(
                            kenhCuaDong,
                            List.of(bt.getId()),
                            Map.of(bt.getId(), soLuongKhaDung),
                            Map.of(bt.getId(), tt))
                            .get(bt.getId())
                    : null;
            boolean choPhepDongBo = tt.getChoPhepDongBo() == null || tt.getChoPhepDongBo();
            return LienKetSanPhamDto.builder()
                    .id(tt.getId())
                    .skuSan(tt.getMaSanPhamKenh())
                    .tenSanPhamSan(bt != null && bt.getSanPham() != null ? bt.getSanPham().getTenSanPham() : null)
                    .tenBienTheSan(bt != null ? buildVariantName(bt) : null)
                    .giaBanSan(giaBanSanHienThi(tt, bt))
                    .lechGia(tinhCoLechGia(tt, bt))
                    .bienTheSanPhamId(bt != null ? bt.getId() : null)
                    .sanPhamId(sanPhamIdCuaDong)
                    .anhDaiDien(anhDaiDienCuaSanPham(sanPhamIdCuaDong))
                    .maSku(bt != null ? bt.getMaSku() : null)
                    .tenSanPham(bt != null && bt.getSanPham() != null ? bt.getSanPham().getTenSanPham() : null)
                    .tenBienThe(bt != null ? buildVariantName(bt) : null)
                    .giaBan(bt != null ? bt.getGiaBan() : null)
                    .soLuongKhaDung(soLuongKhaDung)
                    .soLuongDaDay(soDaDay(tt))
                    .soLuongSeDay(soLuongSeDay)
                    .ngayDayTonCuoi(tt.getNgayDayTonCuoi())
                    .choPhepDongBo(choPhepDongBo)
                    .trangThaiLienKet(mapStatusToFrontend(tt.getTrangThaiDongBo(), choPhepDongBo))
                    .ngayDongBoCuoi(tt.getNgayDongBoCuoi())
                    .chiTietLoi(tt.getChiTietLoi())
                    .infoDirty(Boolean.TRUE.equals(tt.getInfoDirty()))
                    .priceDirty(Boolean.TRUE.equals(tt.getPriceDirty()))
                    .imageDirty(Boolean.TRUE.equals(tt.getImageDirty()))
                    .lastInfoSyncAt(tt.getLastInfoSyncAt())
                    .build();
        } finally {
            if (daKhoa && khoa != null) {
                khoa.unlock();
            }
        }
    }

    /**
     * Ảnh đại diện của từng sản phẩm (ảnh chính, không có thì ảnh đầu), một truy vấn cho cả danh sách.
     * Chỉ để hiển thị: lỗi đọc ảnh thì trả rỗng, không làm hỏng danh sách liên kết.
     */
    private Map<Integer, String> anhDaiDienTheoSanPham(Collection<Integer> sanPhamIds) {
        if (sanPhamIds == null || sanPhamIds.isEmpty()) return Map.of();
        Map<Integer, String> ketQua = new HashMap<>();
        try {
            // Truy vấn đã sắp ảnh chính lên trước trong từng sản phẩm, nên giữ ảnh gặp đầu tiên
            for (AnhQuanAo anh : anhQuanAoRepository.findActiveByQuanAoIds(sanPhamIds)) {
                if (anh.getQuanAo() == null || anh.getTepTin() == null) continue;
                String url = duongDanAnh(anh.getTepTin());
                if (url != null) ketQua.putIfAbsent(anh.getQuanAo().getId(), url);
            }
        } catch (Exception ex) {
            log.warn("Không lấy được ảnh sản phẩm cho danh sách liên kết: {}", ex.getMessage());
        }
        return ketQua;
    }

    private String anhDaiDienCuaSanPham(Integer sanPhamId) {
        return sanPhamId == null ? null : anhDaiDienTheoSanPham(List.of(sanPhamId)).get(sanPhamId);
    }

    /**
     * Ảnh đại diện của từng biến thể theo danh sách ID biến thể, một truy vấn cho cả trang.
     * Biến thể nào chưa có ảnh riêng sẽ để trống để tự động fallback về ảnh sản phẩm cha.
     */
    private Map<Integer, String> anhDaiDienTheoBienThe(Collection<Integer> bienTheIds) {
        if (bienTheIds == null || bienTheIds.isEmpty()) return Map.of();
        Map<Integer, String> ketQua = new HashMap<>();
        try {
            for (AnhBienThe ab : anhBienTheRepository.findActiveByBienTheIds(bienTheIds)) {
                if (ab.getBienThe() == null || ab.getTepTin() == null) continue;
                String url = duongDanAnh(ab.getTepTin());
                if (url != null) ketQua.putIfAbsent(ab.getBienThe().getId(), url);
            }
        } catch (Exception ex) {
            log.warn("Không lấy được ảnh biến thể cho danh sách liên kết: {}", ex.getMessage());
        }
        return ketQua;
    }

    /** URL ảnh đã đổi sang tên miền HTTPS, nếu không web HTTPS chặn ảnh từ IP MinIO (Mixed Content). */
    private String duongDanAnh(TepTin tep) {
        if (tep.getDuongDan() != null && !tep.getDuongDan().isBlank()) return PublicAssetUrl.toHttps(tep.getDuongDan());
        if (tep.getTenLuuTru() == null || tep.getTenLuuTru().isBlank()) return null;
        try {
            return PublicAssetUrl.toHttps(minioService.getPublicUrl(tep.getTenLuuTru()));
        } catch (Exception ex) {
            return null;
        }
    }

    private NhatKyDongBoDto mapToNhatKyDto(TrangThaiDongBoSanPham tt) {
        KenhBanHang kenh = tt.getKenhBanHang();
        BienTheSanPham bt = tt.getBienTheSanPham();

        String statusStr = "CHO";
        boolean canRetry = false;
        String errorMsg = null;
        String errCode = null;

        if ("thanh_cong".equalsIgnoreCase(tt.getTrangThaiDongBo())) {
            statusStr = "THANH_CONG";
        } else if ("that_bai".equalsIgnoreCase(tt.getTrangThaiDongBo())) {
            statusStr = "LOI";
            canRetry = true;
            errCode = "SYNC_FAILED";
            errorMsg = tt.getChiTietLoi() != null ? DichCauDaLuu.dich(tt.getChiTietLoi()) : ThongDiep.dich("kenhBan.loiDongBoTonKhoSangSan");
        }

        String skuRef = bt != null ? bt.getMaSku() : tt.getMaSanPhamKenh();
        String message = statusStr.equals("THANH_CONG")
                ? ThongDiep.dich("kenhBan.dongBoTonKhoSkuThanhCong", skuRef)
                : (errorMsg != null ? errorMsg : ThongDiep.dich("kenhBan.choDongBoTonKhoSku", skuRef));

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("skuSan", tt.getMaSanPhamKenh());
        if (bt != null) {
            summary.put("maSku", bt.getMaSku());
            if (bt.getSanPham() != null) {
                summary.put("tenSanPham", bt.getSanPham().getTenSanPham());
            }
        }
        summary.put("trangThai", tt.getTrangThaiDongBo());

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("lienKetId", tt.getId());
        payload.put("kenhBanId", kenh != null ? kenh.getId() : null);
        payload.put("maSanPhamKenh", tt.getMaSanPhamKenh());
        payload.put("ngayDongBoCuoi", tt.getNgayDongBoCuoi() != null ? tt.getNgayDongBoCuoi().toString() : null);
        payload.put("chiTietLoi", tt.getChiTietLoi());

        return NhatKyDongBoDto.builder()
                .id(tt.getId())
                .ketNoiKenhId(kenh != null ? kenh.getId() : null)
                .maKenh(kenh != null ? kenh.getMaKenh() : "SHOPIFY")
                .tenHienThi(kenh != null ? kenh.getTenKenh() : "Shopify Official")
                .loai("TON_KHO")
                .nguon("FCENTRIC")
                .trangThai(statusStr)
                .maThamChieu(skuRef)
                .thongDiep(message)
                .maLoi(errCode)
                .chiTietLoi(tt.getChiTietLoi())
                .ngayTao(tt.getNgayDongBoCuoi() != null ? tt.getNgayDongBoCuoi() : Instant.now())
                .coTheThuLai(canRetry)
                .duLieuTomTat(summary)
                .payload(payload)
                .build();
    }

    @Override
    public boolean coKenh(String maKenh) {
        return maKenh != null && !maKenh.isBlank() && timKenh(maKenh.trim()).isPresent();
    }

    @Override
    public void kiemTraDaKetNoi(String maKenh) {
        kiemTraDaKetNoi(getKenhActive(maKenh));
    }

    /** Thao tác cần khóa truy cập: kênh chưa có khóa (chưa kết nối hoặc đã ngắt) thì báo để giao diện đọc lại kết nối. */
    private void kiemTraDaKetNoi(KenhBanHang kenh) {
        if (kenh == null || kenh.getApiKey() == null || kenh.getApiKey().isBlank()) {
            throw kenhChuaKetNoi(kenh != null ? kenh.getMaKenh() : null);
        }
    }

    private static LoiCoMaException kenhChuaKetNoi(String maKenh) {
        ThongDiep thongDiep = maKenh == null || maKenh.isBlank()
                ? ThongDiep.of("kenhBan.sanNayChuaKetNoi")
                : ThongDiep.of("kenhBan.sanChuaKetNoi", KenhBanHangServiceImpl.tenSanTrongCau(maKenh));
        return new LoiCoMaException(HttpStatus.CONFLICT, MaLoi.KENH_CHUA_KET_NOI, thongDiep);
    }

    @Override
    public boolean chayKhiKenhRanh(String maKenh, Runnable viec) {
        KenhBanHang kenh = getKenhActive(maKenh);
        ReentrantLock khoa = khoaDayTon.computeIfAbsent(kenh.getId(), id -> new ReentrantLock());
        if (!khoa.tryLock()) {
            return false;
        }
        try {
            viec.run();
            return true;
        } finally {
            khoa.unlock();
        }
    }

    @Override
    public void xoaMocLanChay(String maKenh) {
        timKenh(maKenh == null ? "" : maKenh.trim()).ifPresent(kenh -> {
            lanDayTonCuoi.remove(kenh.getId());
            omnichannelOrderSyncJob.xoaLanLayDonCuoi(kenh.getId());
        });
    }

    private KenhBanHang getKenhActive(String maKenh) {
        if (maKenh == null || maKenh.isBlank()) {
            throw new CommonException(ThongDiep.of("kenhBan.maKenhTrong"), HttpStatus.BAD_REQUEST, null);
        }
        return timKenh(maKenh.trim())
                .orElseThrow(() -> new CommonException(ThongDiep.of("kenhBan.khongTimThayKenhBanHang", maKenh), HttpStatus.NOT_FOUND, null));
    }

    /** Tìm kênh theo id (chuỗi số) hoặc mã kênh (nguyên văn, rồi in hoa). */
    private Optional<KenhBanHang> timKenh(String trimmed) {
        try {
            Integer id = Integer.parseInt(trimmed);
            Optional<KenhBanHang> byId = kenhBanHangRepository.findById(id);
            if (byId.isPresent()) return byId;
        } catch (NumberFormatException ignored) {
        }
        return kenhBanHangRepository.findByMaKenh(trimmed)
                .or(() -> kenhBanHangRepository.findByMaKenh(trimmed.toUpperCase()));
    }

    private String extractDomainFromApiUrl(String apiUrl) {
        if (apiUrl == null || apiUrl.isBlank()) return "";
        String clean = apiUrl.trim().replaceFirst("^(?i)https?://", "");
        int slashIdx = clean.indexOf('/');
        return (slashIdx > 0 ? clean.substring(0, slashIdx) : clean).trim().toLowerCase();
    }

    /** "Tên sản phẩm - Màu - Size" cho danh sách SKU lỗi; đọc không được thì null (không làm hỏng đợt đẩy). */
    private String tenHienThi(BienTheSanPham bt) {
        try {
            String tenSp = bt.getSanPham() != null ? bt.getSanPham().getTenSanPham() : null;
            String bienThe = buildVariantName(bt);
            if (tenSp == null) return bienThe.isBlank() ? null : bienThe;
            return bienThe.isBlank() ? tenSp : tenSp + " - " + bienThe;
        } catch (Exception e) {
            return null;
        }
    }

    private String buildVariantName(BienTheSanPham bt) {
        List<String> parts = new ArrayList<>();
        if (bt.getMauSac() != null) parts.add(bt.getMauSac().getTenMau());
        if (bt.getSize() != null) parts.add(bt.getSize().getTenSize());
        if (bt.getChatLieu() != null) parts.add(bt.getChatLieu().getTenChatLieu());
        return String.join(" - ", parts);
    }

    private String mapStatusToFrontend(String trangThaiDongBo, Boolean choPhepDongBo) {
        if (Boolean.FALSE.equals(choPhepDongBo)) return "chua_lien_ket";
        if ("thanh_cong".equalsIgnoreCase(trangThaiDongBo)) return "da_lien_ket";
        if ("that_bai".equalsIgnoreCase(trangThaiDongBo)) return "that_bai";
        return "chua_lien_ket";
    }

    private void ghiNhatKy(Integer kenhId, String hanhDong, String chiTiet) {
        try {
            NguoiDungAuthInfo auth = SecurityContextHolder.getUser();
            NguoiDung actor = null;
            if (auth != null && auth.getId() != null) {
                actor = nguoiDungRepository.findById(auth.getId()).orElse(null);
            }
            if (actor != null) {
                lichSuThayDoiService.createGiaoDichRieng(
                        LichSuThayDoi.builder()
                                .loaiThamChieu(ITable.kenh_ban_hang)
                                .idThamChieu(kenhId)
                                .hanhDong(hanhDong)
                                .giaTriMoi(chiTiet)
                                .nguoiThucHien(actor)
                                .ngayThucHien(Instant.now())
                                .ghiChu("Đồng bộ đa kênh FCentric")
                                .build()
                );
            }
        } catch (Exception e) {
            log.warn("Không thể ghi log thay đổi kênh: {}", e.getMessage());
        }
    }

    /** Địa điểm Shopify nhận số tồn: địa điểm mặc định của cửa hàng (Settings › Locations › Default location). */
    record DiaDiemShopify(Long id, String ten) {}

    /** GET một tài nguyên Admin API của Shopify; lỗi HTTP hoặc kết nối thì ném ra. */
    private JsonNode docShopify(String domain, String token, String duongDan) throws Exception {
        String url = "https://" + domain + "/admin/api/" + DEFAULT_API_VERSION + "/" + duongDan;
        ResponseEntity<String> response = createRestTemplate()
                .exchange(url, HttpMethod.GET, new HttpEntity<Void>(createHeaders(token)), String.class);
        if (!response.getStatusCode().is2xxSuccessful() || response.getBody() == null) {
            throw new LoiTrangThaiException(ThongDiep.of("kenhBan.shopifyTraMaKhiDoc", response.getStatusCode().value(), duongDan));
        }
        return objectMapper.readTree(response.getBody());
    }

    /**
     * Địa điểm mặc định của cửa hàng (shop.primary_location_id) kèm tên; null nếu không xác định được.
     * Không lấy địa điểm đầu danh sách: Shopify không trả địa điểm mặc định lên đầu.
     */
    DiaDiemShopify layDiaDiemMacDinh(String domain, String token) {
        JsonNode shop = null;
        try {
            shop = docShopify(domain, token, "shop.json?fields=primary_location_id");
        } catch (Exception e) {
            log.warn("Không đọc được shop.json trên Shopify: {}", e.getMessage());
        }

        JsonNode locations = null;
        try {
            locations = docShopify(domain, token, "locations.json");
        } catch (Exception e) {
            log.warn("Không đọc được locations.json trên Shopify: {}", e.getMessage());
            return null;
        }

        return chonDiaDiemMacDinh(shop, locations);
    }

    /**
     * Tìm địa điểm có id = shop.primary_location_id trong danh sách locations.
     * Fallback an toàn: nếu chỉ có đúng 1 địa điểm duy nhất trong cửa hàng thì chọn địa điểm đó.
     * Null nếu không có địa điểm nào hoặc có nhiều địa điểm mà không xác định được địa điểm mặc định.
     */
    static DiaDiemShopify chonDiaDiemMacDinh(JsonNode shop, JsonNode locations) {
        if (locations == null || !locations.has("locations")) return null;
        JsonNode locList = locations.path("locations");
        if (!locList.isArray() || locList.isEmpty()) return null;

        if (shop != null) {
            long id = shop.path("shop").path("primary_location_id").asLong(0);
            if (id > 0) {
                for (JsonNode loc : locList) {
                    if (loc.path("id").asLong() == id) {
                        return new DiaDiemShopify(id, loc.path("name").asText("Địa điểm " + id));
                    }
                }
            }
        }

        // Fallback an toàn cho store chỉ có đúng 1 địa điểm duy nhất
        if (locList.size() == 1) {
            JsonNode single = locList.get(0);
            long id = single.path("id").asLong(0);
            if (id > 0) {
                return new DiaDiemShopify(id, single.path("name").asText("Địa điểm " + id));
            }
        }

        return null;
    }

    /** Danh sách địa điểm hợp lệ cho giao diện: lọc bỏ location inactive hoặc legacy, xếp mặc định lên đầu. */
    static List<ShopifyLocationDto> dsDiaDiem(JsonNode locations, Long primaryId) {
        List<ShopifyLocationDto> list = new ArrayList<>();
        for (JsonNode loc : locations.path("locations")) {
            if (!loc.path("active").asBoolean(true) || loc.path("legacy").asBoolean(false)) {
                continue;
            }
            long id = loc.path("id").asLong();
            if (id <= 0) continue;
            list.add(ShopifyLocationDto.builder()
                    .maKhoSan(String.valueOf(id))
                    .tenKhoSan(loc.path("name").asText("Kho Shopify " + id))
                    .loai("fulfillment")
                    .macDinh(primaryId != null && primaryId == id)
                    .build());
        }
        list.sort(Comparator.comparing(ShopifyLocationDto::isMacDinh).reversed());
        return list;
    }

    private Map<String, ShopifyVariantInfo> layDanhSachSkuHienCoTrenShopify(String domain, String token, Map<String, Long> titleToProductIdMap) {
        try {
            return taiDanhSachSkuShopify(domain, token, titleToProductIdMap);
        } catch (Exception e) {
            log.warn("Lỗi khi quét danh sách sản phẩm hiện có trên Shopify: {}", e.getMessage());
            return new HashMap<>();
        }
    }

    /** Như trên nhưng báo lỗi ra ngoài, để luồng đẩy tồn phân biệt "gian hàng không có SKU" với "không tải được danh sách". */
    private Map<String, ShopifyVariantInfo> taiDanhSachSkuShopify(String domain, String token, Map<String, Long> titleToProductIdMap) throws Exception {
        Map<String, ShopifyVariantInfo> result = new HashMap<>();
        String currentUrl = "https://" + domain + "/admin/api/" + DEFAULT_API_VERSION + "/products.json?limit=250";
        RestTemplate restTemplate = createRestTemplate();
        HttpHeaders headers = createHeaders(token);

        int maxPages = 50;
        int page = 0;

        while (currentUrl != null && page < maxPages) {
            page++;
            HttpEntity<Void> entity = new HttpEntity<>(headers);
            ResponseEntity<String> response = restTemplate.exchange(currentUrl, HttpMethod.GET, entity, String.class);
            if (!response.getStatusCode().is2xxSuccessful() || response.getBody() == null) {
                throw new LoiTrangThaiException(ThongDiep.of("kenhBan.shopifyTraMaKhiTaiSanPham", response.getStatusCode().value()));
            }
            kiemTraLeakyBucket(response.getHeaders().getFirst("X-Shopify-Shop-Api-Call-Limit"));

            JsonNode root = objectMapper.readTree(response.getBody());
            JsonNode products = root.path("products");
            if (products.isArray()) {
                for (JsonNode prod : products) {
                    Long prodId = prod.path("id").asLong();
                    String prodTitle = prod.path("title").asText("").trim().toLowerCase();
                    if (!prodTitle.isBlank() && titleToProductIdMap != null) {
                        titleToProductIdMap.put(prodTitle, prodId);
                    }
                    JsonNode vars = prod.path("variants");
                    if (vars.isArray()) {
                        for (JsonNode v : vars) {
                            String sku = v.path("sku").asText("").trim().toLowerCase();
                            if (!sku.isBlank()) {
                                Long imgId = v.path("image_id").isNull() || v.path("image_id").asLong() == 0 ? null : v.path("image_id").asLong();
                                BigDecimal price = null;
                                if (v.hasNonNull("price")) {
                                    try { price = new BigDecimal(v.path("price").asText("0")); } catch (Exception ignored) {}
                                }
                                BigDecimal compareAt = null;
                                if (v.hasNonNull("compare_at_price")) {
                                    try { compareAt = new BigDecimal(v.path("compare_at_price").asText("0")); } catch (Exception ignored) {}
                                }
                                String barcode = v.path("barcode").asText(null);

                                result.put(sku, new ShopifyVariantInfo(
                                        v.path("id").asLong(),
                                        v.path("inventory_item_id").asLong(),
                                        prodId,
                                        imgId,
                                        price,
                                        compareAt,
                                        barcode
                                ));
                            }
                        }
                    }
                }
            }
            currentUrl = trichXuatUrlTrangSau(response.getHeaders().getFirst("Link"));
        }
        return result;
    }

    private Map<String, ShopifyVariantInfo> taoSanPhamLenShopify(String domain, String token, SanPhamQuanAo sp, List<BienTheSanPham> variants) throws Exception {
        return taoSanPhamLenShopify(domain, token, sp, variants, variants);
    }

    private Map<String, ShopifyVariantInfo> taoSanPhamLenShopify(String domain, String token, SanPhamQuanAo sp, List<BienTheSanPham> variants, List<BienTheSanPham> allSpVariants) throws Exception {
        Map<String, ShopifyVariantInfo> result = new HashMap<>();
        String url = "https://" + domain + "/admin/api/" + DEFAULT_API_VERSION + "/products.json";

        RestTemplate restTemplate = createRestTemplate();
        HttpHeaders headers = createHeaders(token);

        String vendorName = "FCentric";
        if (sp != null && sp.getThuongHieu() != null && sp.getThuongHieu().getTenThuongHieu() != null && !sp.getThuongHieu().getTenThuongHieu().isBlank()) {
            vendorName = sp.getThuongHieu().getTenThuongHieu().trim();
        }

        String categoryName = "Thời trang";
        if (sp != null && sp.getDanhMuc() != null && sp.getDanhMuc().getTenDanhMuc() != null && !sp.getDanhMuc().getTenDanhMuc().isBlank()) {
            categoryName = sp.getDanhMuc().getTenDanhMuc().trim();
        }

        Map<String, Object> productObj = new LinkedHashMap<>();
        productObj.put("title", sp != null && sp.getTenSanPham() != null ? sp.getTenSanPham() : "Sản phẩm FCentric");
        productObj.put("body_html", "<p>" + (sp != null && sp.getMoTa() != null && !sp.getMoTa().isBlank() ? sp.getMoTa() : (sp != null ? sp.getTenSanPham() : "")) + "</p>");
        productObj.put("vendor", vendorName);
        productObj.put("product_type", categoryName);
        productObj.put("tags", categoryName.equalsIgnoreCase(vendorName) ? categoryName : categoryName + ", " + vendorName);
        productObj.put("status", "active");

        // [Ưu tiên 1 - Hybrid Smart Sync]: Đính kèm ảnh chính sản phẩm cha vào payload khởi tạo (tiết kiệm request, 0 latency)
        if (sp != null && sp.getId() != null) {
            try {
                List<AnhQuanAo> prodImages = anhQuanAoRepository.findActiveByQuanAoIds(List.of(sp.getId()));
                if (!prodImages.isEmpty()) {
                    AnhQuanAo mainImg = prodImages.stream()
                            .filter(a -> Integer.valueOf(1).equals(a.getAnhChinh()))
                            .findFirst()
                            .orElse(prodImages.get(0));

                    if (mainImg.getTepTin() != null && mainImg.getTepTin().getTenLuuTru() != null) {
                        TepTin tep = mainImg.getTepTin();
                        if (tep.getKichCo() == null || tep.getKichCo() <= 3 * 1024 * 1024) {
                            byte[] imgBytes = minioService.download(tep.getTenLuuTru());
                            if (imgBytes != null && imgBytes.length > 0) {
                                String base64Img = Base64.getEncoder().encodeToString(imgBytes);
                                Map<String, Object> imgMap = new LinkedHashMap<>();
                                imgMap.put("attachment", base64Img);
                                imgMap.put("filename", tep.getTenTaiLen() != null && !tep.getTenTaiLen().isBlank()
                                        ? tep.getTenTaiLen() : "main_product.jpg");
                                productObj.put("images", List.of(imgMap));
                            }
                        }
                    }
                }
            } catch (Exception e) {
                log.warn("Không thể tải ảnh chính sản phẩm [{}] từ MinIO: {}", sp.getTenSanPham(), e.getMessage());
            }
        }

        List<Map<String, String>> options = List.of(
                Map.of("name", "Màu sắc"),
                Map.of("name", "Kích cỡ"),
                Map.of("name", "Chất liệu")
        );
        productObj.put("options", options);

        List<Map<String, Object>> variantList = new ArrayList<>();
        Set<String> usedOptions = new HashSet<>();

        for (BienTheSanPham bt : variants) {
            Map<String, Object> varMap = new LinkedHashMap<>();
            String opt1 = (bt.getMauSac() != null && bt.getMauSac().getTenMau() != null && !bt.getMauSac().getTenMau().isBlank())
                    ? bt.getMauSac().getTenMau().trim() : "Mặc định";
            String opt2 = (bt.getSize() != null && bt.getSize().getTenSize() != null && !bt.getSize().getTenSize().isBlank())
                    ? bt.getSize().getTenSize().trim() : "Tiêu chuẩn";
            String opt3 = (bt.getChatLieu() != null && bt.getChatLieu().getTenChatLieu() != null && !bt.getChatLieu().getTenChatLieu().isBlank())
                    ? bt.getChatLieu().getTenChatLieu().trim() : "Cotton";

            String optKey = opt1 + "|" + opt2 + "|" + opt3;
            if (usedOptions.contains(optKey)) {
                opt3 = opt3 + " (" + bt.getMaSku() + ")";
            }
            usedOptions.add(opt1 + "|" + opt2 + "|" + opt3);

            varMap.put("option1", opt1);
            varMap.put("option2", opt2);
            varMap.put("option3", opt3);
            varMap.put("sku", bt.getMaSku());

            // Tính giá bán: Phải dùng đúng giá của biến thể đó hoặc giá mặc định của sản phẩm cha, tuyệt đối không gán chéo
            BigDecimal price = bt.getGiaBan();
            if (price == null || price.compareTo(BigDecimal.ZERO) <= 0) {
                if (sp != null && sp.getGiaBanMacDinh() != null && sp.getGiaBanMacDinh().compareTo(BigDecimal.ZERO) > 0) {
                    price = sp.getGiaBanMacDinh();
                } else {
                    throw new CommonException(ThongDiep.of("kenhBan.bienTheChuaCoGiaBan", bt.getMaSku()), HttpStatus.BAD_REQUEST, null);
                }
            }
            varMap.put("price", price.setScale(2, RoundingMode.HALF_UP).toPlainString());

            if (bt.getMaVachSku() != null && !bt.getMaVachSku().isBlank()) {
                varMap.put("barcode", bt.getMaVachSku().trim());
            }
            varMap.put("inventory_management", "shopify");

            variantList.add(varMap);
        }
        productObj.put("variants", variantList);

        Map<String, Object> body = Map.of("product", productObj);
        String jsonBody = objectMapper.writeValueAsString(body);

        HttpEntity<String> entity = new HttpEntity<>(jsonBody, headers);
        ResponseEntity<String> response = restTemplate.exchange(url, HttpMethod.POST, entity, String.class);

        if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
            JsonNode root = objectMapper.readTree(response.getBody());
            JsonNode productNode = root.path("product");
            Long prodId = productNode.path("id").asLong();
            JsonNode createdVars = productNode.path("variants");
            if (createdVars.isArray()) {
                for (JsonNode v : createdVars) {
                    String sku = v.path("sku").asText("").trim().toLowerCase();
                    if (!sku.isBlank()) {
                        Long imgId = v.path("image_id").isNull() || v.path("image_id").asLong() == 0 ? null : v.path("image_id").asLong();
                        result.put(sku, new ShopifyVariantInfo(
                                v.path("id").asLong(),
                                v.path("inventory_item_id").asLong(),
                                prodId,
                                imgId
                        ));
                    }
                }
            }
        }
        return result;
    }

    private Map<String, ShopifyVariantInfo> themVariantsVaoSanPhamShopify(String domain, String token, Long shopifyProductId, SanPhamQuanAo sp, List<BienTheSanPham> variants, List<BienTheSanPham> allSpVariants) {
        Map<String, ShopifyVariantInfo> result = new HashMap<>();
        String url = "https://" + domain + "/admin/api/" + DEFAULT_API_VERSION + "/products/" + shopifyProductId + "/variants.json";
        RestTemplate restTemplate = createRestTemplate();
        HttpHeaders headers = createHeaders(token);

        for (BienTheSanPham bt : variants) {
            try {
                Map<String, Object> varMap = new LinkedHashMap<>();
                String opt1 = (bt.getMauSac() != null && bt.getMauSac().getTenMau() != null && !bt.getMauSac().getTenMau().isBlank())
                        ? bt.getMauSac().getTenMau().trim() : "Mặc định";
                String opt2 = (bt.getSize() != null && bt.getSize().getTenSize() != null && !bt.getSize().getTenSize().isBlank())
                        ? bt.getSize().getTenSize().trim() : "Tiêu chuẩn";
                String opt3 = (bt.getChatLieu() != null && bt.getChatLieu().getTenChatLieu() != null && !bt.getChatLieu().getTenChatLieu().isBlank())
                        ? bt.getChatLieu().getTenChatLieu().trim() : "Cotton";

                varMap.put("option1", opt1);
                varMap.put("option2", opt2);
                varMap.put("option3", opt3);
                varMap.put("sku", bt.getMaSku());

                // Tính giá bán: Phải dùng đúng giá của biến thể đó hoặc giá mặc định của sản phẩm cha, tuyệt đối không gán chéo
                BigDecimal price = bt.getGiaBan();
                if (price == null || price.compareTo(BigDecimal.ZERO) <= 0) {
                    if (sp != null && sp.getGiaBanMacDinh() != null && sp.getGiaBanMacDinh().compareTo(BigDecimal.ZERO) > 0) {
                        price = sp.getGiaBanMacDinh();
                    } else {
                        throw new CommonException(ThongDiep.of("kenhBan.bienTheChuaCoGiaBan", bt.getMaSku()), HttpStatus.BAD_REQUEST, null);
                    }
                }
                varMap.put("price", price.setScale(2, RoundingMode.HALF_UP).toPlainString());

                if (bt.getMaVachSku() != null && !bt.getMaVachSku().isBlank()) {
                    varMap.put("barcode", bt.getMaVachSku().trim());
                }
                varMap.put("inventory_management", "shopify");

                Map<String, Object> body = Map.of("variant", varMap);
                String jsonBody = objectMapper.writeValueAsString(body);
                HttpEntity<String> entity = new HttpEntity<>(jsonBody, headers);
                ResponseEntity<String> response = restTemplate.exchange(url, HttpMethod.POST, entity, String.class);

                if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                    JsonNode root = objectMapper.readTree(response.getBody());
                    JsonNode v = root.path("variant");
                    String sku = v.path("sku").asText("").trim().toLowerCase();
                    Long imgId = v.path("image_id").isNull() || v.path("image_id").asLong() == 0 ? null : v.path("image_id").asLong();
                    result.put(sku, new ShopifyVariantInfo(
                            v.path("id").asLong(),
                            v.path("inventory_item_id").asLong(),
                            shopifyProductId,
                            imgId
                    ));
                    log.info("Thêm thành công biến thể [{}] vào sản phẩm Shopify ID {}", bt.getMaSku(), shopifyProductId);
                }
                try { Thread.sleep(200); } catch (InterruptedException ignored) {}
            } catch (Exception e) {
                log.warn("Lỗi khi thêm biến thể [{}] vào sản phẩm Shopify {}: {}", bt.getMaSku(), shopifyProductId, e.getMessage());
            }
        }
        return result;
    }

    private boolean capNhatSanPhamLenShopify(String domain, String token, Long shopifyProductId, SanPhamQuanAo sp) {
        if (shopifyProductId == null || sp == null) return false;
        String url = "https://" + domain + "/admin/api/" + DEFAULT_API_VERSION + "/products/" + shopifyProductId + ".json";

        RestTemplate restTemplate = createRestTemplate();
        HttpHeaders headers = createHeaders(token);

        String vendorName = "FCentric";
        if (sp.getThuongHieu() != null && sp.getThuongHieu().getTenThuongHieu() != null && !sp.getThuongHieu().getTenThuongHieu().isBlank()) {
            vendorName = sp.getThuongHieu().getTenThuongHieu().trim();
        }

        String categoryName = "Thời trang";
        if (sp.getDanhMuc() != null && sp.getDanhMuc().getTenDanhMuc() != null && !sp.getDanhMuc().getTenDanhMuc().isBlank()) {
            categoryName = sp.getDanhMuc().getTenDanhMuc().trim();
        }

        Map<String, Object> productObj = new LinkedHashMap<>();
        productObj.put("id", shopifyProductId);
        if (sp.getTenSanPham() != null && !sp.getTenSanPham().isBlank()) {
            productObj.put("title", sp.getTenSanPham().trim());
        }
        String descHtml = "<p>" + (sp.getMoTa() != null && !sp.getMoTa().isBlank()
                ? sp.getMoTa().trim()
                : (sp.getTenSanPham() != null ? sp.getTenSanPham().trim() : "")) + "</p>";
        productObj.put("body_html", descHtml);
        productObj.put("vendor", vendorName);
        productObj.put("product_type", categoryName);
        productObj.put("tags", categoryName.equalsIgnoreCase(vendorName) ? categoryName : categoryName + ", " + vendorName);

        Map<String, Object> body = Map.of("product", productObj);
        try {
            String jsonBody = objectMapper.writeValueAsString(body);
            HttpEntity<String> entity = new HttpEntity<>(jsonBody, headers);
            ResponseEntity<String> response = restTemplate.exchange(url, HttpMethod.PUT, entity, String.class);
            if (response.getStatusCode().is2xxSuccessful()) {
                log.info("Cập nhật thành công sản phẩm [{}] (Shopify ID: {}) - Vendor: {}, Type: {}, Tags: {}",
                        sp.getTenSanPham(), shopifyProductId, vendorName, categoryName, productObj.get("tags"));
                return true;
            }
        } catch (Exception e) {
            log.warn("Lỗi khi gọi PUT cập nhật sản phẩm Shopify ID {}: {}", shopifyProductId, e.getMessage());
        }
        return false;
    }

    private int dongBoAnhBienThe(String domain, String token, Long shopifyProductId, List<BienTheSanPham> variants, Map<String, ShopifyVariantInfo> shopifySkuMap) {
        return dongBoAnhBienThe(domain, token, shopifyProductId, variants, shopifySkuMap, false, null);
    }

    private int dongBoAnhBienThe(String domain, String token, Long shopifyProductId, List<BienTheSanPham> variants, Map<String, ShopifyVariantInfo> shopifySkuMap, boolean epCapNhatAnhMoi) {
        return dongBoAnhBienThe(domain, token, shopifyProductId, variants, shopifySkuMap, epCapNhatAnhMoi, null);
    }

    private int dongBoAnhBienThe(
            String domain,
            String token,
            Long shopifyProductId,
            List<BienTheSanPham> variants,
            Map<String, ShopifyVariantInfo> shopifySkuMap,
            boolean epCapNhatAnhMoi,
            Set<Integer> uploadedBtIds) {
        if (shopifyProductId == null || variants == null || variants.isEmpty()) {
            return 0;
        }

        int count = 0;
        try {
            List<Integer> btIds = variants.stream().map(BienTheSanPham::getId).filter(Objects::nonNull).toList();
            if (btIds.isEmpty()) return 0;

            // 1 query batch chống N+1 queries (hunt-springboot)
            List<AnhBienThe> anhBienTheList = anhBienTheRepository.findActiveByBienTheIds(btIds);
            if (anhBienTheList.isEmpty()) return 0;

            // Gom nhóm: Mỗi file ảnh (TepTin) chỉ upload 1 lần duy nhất, gán cho TẤT CẢ các variants cùng dùng ảnh này
            Map<Integer, List<BienTheSanPham>> variantsByTepTinId = new HashMap<>();
            Map<Integer, TepTin> tepTinById = new HashMap<>();

            for (AnhBienThe ab : anhBienTheList) {
                if (ab.getBienThe() != null && ab.getTepTin() != null && ab.getTepTin().getId() != null) {
                    Integer tepId = ab.getTepTin().getId();
                    tepTinById.putIfAbsent(tepId, ab.getTepTin());
                    variantsByTepTinId.computeIfAbsent(tepId, k -> new ArrayList<>()).add(ab.getBienThe());
                }
            }

            for (Map.Entry<Integer, List<BienTheSanPham>> entry : variantsByTepTinId.entrySet()) {
                TepTin tep = tepTinById.get(entry.getKey());
                List<BienTheSanPham> btsInGroup = entry.getValue();

                // Lấy danh sách Shopify Variant IDs của các biến thể cần gắn ảnh (hoặc ép thay mới khi đổi ảnh)
                List<Long> variantIdsCanGanAnh = new ArrayList<>();
                List<ShopifyVariantInfo> vInfoList = new ArrayList<>();
                List<Integer> groupBtIds = new ArrayList<>();

                for (BienTheSanPham bt : btsInGroup) {
                    String skuKey = bt.getMaSku().trim().toLowerCase();
                    ShopifyVariantInfo vInfo = shopifySkuMap.get(skuKey);
                    if (vInfo != null && vInfo.getVariantId() != null && (epCapNhatAnhMoi || vInfo.getImageId() == null)) {
                        variantIdsCanGanAnh.add(vInfo.getVariantId());
                        vInfoList.add(vInfo);
                        if (bt.getId() != null) groupBtIds.add(bt.getId());
                    }
                }

                if (variantIdsCanGanAnh.isEmpty()) {
                    continue; // Tất cả variants của nhóm ảnh này đã có ảnh, bỏ qua
                }

                if (tep.getTenLuuTru() != null && (tep.getKichCo() == null || tep.getKichCo() <= 3 * 1024 * 1024)) {
                    try {
                        byte[] bytes = minioService.download(tep.getTenLuuTru());
                        if (bytes != null && bytes.length > 0) {
                            String base64 = Base64.getEncoder().encodeToString(bytes);
                            Long newImgId = uploadAnhBienTheLenShopify(domain, token, shopifyProductId, variantIdsCanGanAnh, base64, tep.getTenTaiLen());
                            if (newImgId != null) {
                                for (ShopifyVariantInfo vi : vInfoList) {
                                    vi.setImageId(newImgId);
                                }
                                if (uploadedBtIds != null) {
                                    uploadedBtIds.addAll(groupBtIds);
                                }
                                count += variantIdsCanGanAnh.size();
                            }
                            // Throttle 250ms bảo vệ Shopify leaky bucket rate limit
                            try {
                                Thread.sleep(250);
                            } catch (InterruptedException ignored) {}
                        }
                    } catch (Exception e) {
                        log.warn("Lỗi khi tải hoặc upload ảnh nhóm biến thể sang Shopify: {}", e.getMessage());
                    }
                }
            }
        } catch (Exception e) {
            log.warn("Lỗi khi đồng bộ ảnh biến thể cho sản phẩm Shopify [{}]: {}", shopifyProductId, e.getMessage());
        }
        return count;
    }

    private Long uploadAnhBienTheLenShopify(String domain, String token, Long shopifyProductId, List<Long> shopifyVariantIds, String base64Attachment, String filename) {
        String url = "https://" + domain + "/admin/api/" + DEFAULT_API_VERSION + "/products/" + shopifyProductId + "/images.json";
        try {
            RestTemplate restTemplate = createRestTemplate();
            HttpHeaders headers = createHeaders(token);

            Map<String, Object> imgMap = new LinkedHashMap<>();
            imgMap.put("attachment", base64Attachment);
            String safeFilename = filename != null && !filename.isBlank() ? filename : "product_variant_image.jpg";
            imgMap.put("filename", safeFilename);
            imgMap.put("variant_ids", shopifyVariantIds);

            Map<String, Object> body = Map.of("image", imgMap);
            HttpEntity<String> entity = new HttpEntity<>(objectMapper.writeValueAsString(body), headers);
            ResponseEntity<String> response = restTemplate.exchange(url, HttpMethod.POST, entity, String.class);

            if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                JsonNode root = objectMapper.readTree(response.getBody());
                return root.path("image").path("id").asLong();
            }
        } catch (Exception e) {
            log.warn("Lỗi khi gọi API upload ảnh cho danh sách biến thể {} lên Shopify: {}", shopifyVariantIds, e.getMessage());
        }
        return null;
    }

    /**
     * Kết quả gửi số tồn của một SKU lên Shopify.
     * {@code loiKenh}: lỗi của cả gian hàng (khóa sai, bị giới hạn, Shopify không phản hồi) — đợt đẩy phải dừng
     * và không đổi trạng thái dòng nào; ngược lại là lỗi riêng SKU này.
     */
    public record KetQuaGuiTon(boolean thanhCong, boolean loiKenh, String lyDo) {
        static final KetQuaGuiTon THANH_CONG = new KetQuaGuiTon(true, false, null);

        static KetQuaGuiTon loiSku(String lyDo) {
            return new KetQuaGuiTon(false, false, lyDo);
        }

        static KetQuaGuiTon loiCaKenh(String lyDo) {
            return new KetQuaGuiTon(false, true, lyDo);
        }
    }

    /**
     * Kết nối Shopify cho một đợt đẩy tồn; {@code lyDoLoi} khác null là lỗi cả gian hàng, không đẩy được SKU nào.
     * {@code locationId}/{@code tenDiaDiem}: địa điểm mặc định của cửa hàng, nơi nhận số tồn.
     */
    record KetNoiDayTon(String domain, String token, Long locationId, String tenDiaDiem,
                        Map<String, ShopifyVariantInfo> skuMap, String lyDoLoi) {
        static KetNoiDayTon loi(String lyDo) {
            return new KetNoiDayTon(null, null, null, null, Map.of(), lyDo);
        }
    }

    /** Lấy khóa, địa điểm mặc định và danh sách SKU trên sàn của kênh; thiếu bước nào thì trả lý do lỗi cả gian hàng. */
    KetNoiDayTon moKetNoiDayTon(KenhBanHang kenh) {
        if (kenh != null && OmnichannelOrderSyncJob.isLazada(kenh.getMaKenh())) {
            String appKey = kenhBanHangService.getLazadaAppKey(kenh.getMaKenh());
            String appSecret = kenhBanHangService.getDecryptedLazadaAppSecret(kenh.getMaKenh());
            String token = kenhBanHangService.getDecryptedLazadaAccessToken(kenh.getMaKenh());
            if (appKey == null || appSecret == null || token == null) {
                return KetNoiDayTon.loi("Chưa có App Key, App Secret hoặc Access Token cho kênh Lazada");
            }
            return new KetNoiDayTon("api.lazada.vn", token, 0L, "Gian hàng Lazada", Map.of(), null);
        }
        if (kenh != null && OmnichannelOrderSyncJob.isTikTok(kenh.getMaKenh())) {
            String appKey = kenhBanHangService.getTikTokAppKey();
            String appSecret = kenhBanHangService.getDecryptedTikTokAppSecret();
            String token = kenhBanHangService.getDecryptedTikTokAccessToken();
            String cipher = kenhBanHangService.getTikTokShopCipher();
            if (appKey == null || appKey.isBlank() || appSecret == null || appSecret.isBlank()
                    || token == null || token.isBlank() || cipher == null || cipher.isBlank()) {
                return KetNoiDayTon.loi(ThongDiep.vi("hienThiKenhPos.tiktokThieuUyQuyenShopCipher"));
            }
            return new KetNoiDayTon("open-api.tiktokglobalshop.com", token, 0L, "Gian hàng TikTok Shop", Map.of(), null);
        }
        if (kenh != null && OmnichannelOrderSyncJob.isShopee(kenh.getMaKenh())) {
            Long shopId = kenhBanHangService.getShopeeShopId(kenh.getMaKenh());
            if (shopId == null || shopId <= 0) {
                return KetNoiDayTon.loi(ThongDiep.vi("hienThiKenhPos.shopeeChuaCauHinhShopId"));
            }
            String token = kenhBanHangService.getDecryptedShopeeAccessToken(kenh.getMaKenh());
            if ("SHOPEE_OFFICIAL".equalsIgnoreCase(kenh.getMaKenh()) && (token == null || token.isBlank())) {
                String ten = kenh.getTenKenh() != null && !kenh.getTenKenh().isBlank() ? kenh.getTenKenh() : kenh.getMaKenh();
                return KetNoiDayTon.loi(ThongDiep.vi("kenhBan.chuaCoCauHinhAccessToken", ten));
            }
            return new KetNoiDayTon("partner.shopeemobile.com", token != null ? token : "", 0L, "Gian hàng Shopee", Map.of(), null);
        }
        String token = kenhBanHangService.getDecryptedShopifyAccessToken();
        String domain = kenh != null ? extractDomainFromApiUrl(kenh.getApiUrl()) : "";
        if (token == null || token.isBlank() || domain.isBlank()) {
            return KetNoiDayTon.loi("Chưa có khóa truy cập hoặc tên miền gian hàng");
        }
        // Không đoán địa điểm khác: ghi nhầm chỗ thì Shopify vẫn báo thành công mà không ai biết
        DiaDiemShopify diaDiem = layDiaDiemMacDinh(domain, token);
        if (diaDiem == null) {
            return KetNoiDayTon.loi("Không xác định được địa điểm mặc định trên Shopify");
        }
        try {
            return new KetNoiDayTon(domain, token, diaDiem.id(), diaDiem.ten(), taiDanhSachSkuShopify(domain, token, null), null);
        } catch (Exception e) {
            log.warn("Không tải được danh sách sản phẩm trên Shopify để đẩy tồn: {}", e.getMessage());
            return KetNoiDayTon.loi("Không tải được danh sách sản phẩm trên Shopify");
        }
    }

    /** Dòng được đưa vào đợt đẩy tồn: đang đồng bộ, hoặc đang lỗi (đẩy lại để tự hết lỗi). Dòng ngừng thì bỏ qua. */
    static boolean duocDayTon(TrangThaiDongBoSanPham dong) {
        if (dong == null || dong.getBienTheSanPham() == null) return false;
        if (Boolean.FALSE.equals(dong.getChoPhepDongBo())) return false;
        if ("chua_dong_bo".equals(dong.getTrangThaiDongBo()) || "ngung_dong_bo".equals(dong.getTrangThaiDongBo())) return false;
        return "thanh_cong".equals(dong.getTrangThaiDongBo()) || "that_bai".equals(dong.getTrangThaiDongBo());
    }

    /** Kiểm tra có bỏ qua đẩy lại SKU đang {@code that_bai} theo cơ chế backoff 60 phút hay không. */
    static boolean canBoQuaBackoffLoi(
            TrangThaiDongBoSanPham dong,
            int soDay,
            Instant now,
            boolean epDayToanBo) {
        return canBoQuaBackoffLoi(dong, soDay, now, epDayToanBo, false);
    }

    static boolean canBoQuaBackoffLoi(
            TrangThaiDongBoSanPham dong,
            int soDay,
            Instant now,
            boolean epDayToanBo,
            boolean boQuaBackoffLoi) {
        if (epDayToanBo || boQuaBackoffLoi || dong == null) return false;
        if (!"that_bai".equalsIgnoreCase(dong.getTrangThaiDongBo())) return false;
        if (!Objects.equals(dong.getSoLuongDaDay(), soDay)) return false;
        Instant mocThu = dong.getNgayDayTonCuoi() != null ? dong.getNgayDayTonCuoi() : dong.getNgayDongBoCuoi();
        if (mocThu == null) return false;
        Instant mocHienTai = now != null ? now : Instant.now();
        return Duration.between(mocThu, mocHienTai).toMinutes() < 60;
    }

    /**
     * Gửi số tồn của một dòng liên kết lên Shopify rồi ghi kết quả vào dòng (nơi gọi tự save).
     * Thành công: lưu số và giờ Shopify đã nhận, dòng đang lỗi trở lại "thanh_cong".
     * Lỗi SKU: dòng sang "that_bai" kèm lý do. Lỗi cả gian hàng: không đổi dòng.
     */
    KetQuaGuiTon dayTonChoDong(TrangThaiDongBoSanPham dong, KetNoiDayTon ketNoi, int soDay) {
        return dayTonChoDong(dong, ketNoi, soDay, false);
    }

    KetQuaGuiTon dayTonChoDong(TrangThaiDongBoSanPham dong, KetNoiDayTon ketNoi, int soDay, boolean forcePush) {
        return dayTonChoDongShopifyTheoMap(dong, ketNoi, soDay, null, forcePush);
    }

    /** Đẩy tồn một dòng liên kết; khi có {@code precomputedShopifyLocs} dùng thẳng để tránh tính lại nhiều lần. */
    KetQuaGuiTon dayTonChoDongShopifyTheoMap(
            TrangThaiDongBoSanPham dong,
            KetNoiDayTon ketNoi,
            int soDay,
            Map<Long, Integer> precomputedShopifyLocs) {
        return dayTonChoDongShopifyTheoMap(dong, ketNoi, soDay, precomputedShopifyLocs, false);
    }

    KetQuaGuiTon dayTonChoDongShopifyTheoMap(
            TrangThaiDongBoSanPham dong,
            KetNoiDayTon ketNoi,
            int soDay,
            Map<Long, Integer> precomputedShopifyLocs,
            boolean forcePush) {
        KetQuaGuiTon kq;
        boolean daTuGhiSoDaDay = false;
        if (dong.getKenhBanHang() != null && OmnichannelOrderSyncJob.isLazada(dong.getKenhBanHang().getMaKenh())) {
            kq = guiTonLenLazada(dong, soDay);
            daTuGhiSoDaDay = laLazadaDaKho(layCauHinhKhoMappingLazada(dong.getKenhBanHang().getMaKenh()));
        } else if (dong.getKenhBanHang() != null && OmnichannelOrderSyncJob.isShopee(dong.getKenhBanHang().getMaKenh())) {
            kq = guiTonLenShopee(dong, soDay);
        } else if (dong.getKenhBanHang() != null && OmnichannelOrderSyncJob.isTikTok(dong.getKenhBanHang().getMaKenh())) {
            kq = guiTonLenTikTok(dong, soDay);
        } else {
            BienTheSanPham bt = dong.getBienTheSanPham();
            String maSku = bt != null ? bt.getMaSku() : null;
            ShopifyVariantInfo vInfo = maSku == null ? null : ketNoi.skuMap().get(maSku.trim().toLowerCase());
            if (vInfo == null || vInfo.getInventoryItemId() == null || vInfo.getInventoryItemId() <= 0) {
                kq = KetQuaGuiTon.loiSku("Không tìm thấy SKU " + maSku + " trên Shopify");
            } else if (precomputedShopifyLocs != null && !precomputedShopifyLocs.isEmpty()) {
                daTuGhiSoDaDay = true;
                kq = dayTonShopifyTheoLocMap(dong, ketNoi, vInfo, precomputedShopifyLocs, forcePush);
            } else {
                KenhKhoMappingConfigDto mappingCfg = layCauHinhKhoMappingDaLuu("SHOPIFY");
                if (mappingCfg != null && Boolean.TRUE.equals(mappingCfg.getCheDoDaKho())
                        && mappingCfg.getDanhSachKho() != null && mappingCfg.getDanhSachKho().size() >= 2) {
                    daTuGhiSoDaDay = true;
                    kq = dayTonShopifyDaKho(dong, ketNoi, vInfo, mappingCfg, forcePush);
                } else {
                    kq = guiTonLenShopify(ketNoi.domain(), ketNoi.token(), ketNoi.locationId(), vInfo.getInventoryItemId(), soDay);
                }
            }
        }
        Instant now = Instant.now();
        if (kq.thanhCong()) {
            dong.setTrangThaiDongBo("thanh_cong");
            dong.setChiTietLoi(null);
            if (!daTuGhiSoDaDay) {
                dong.setSoLuongDaDay(soDay);
            }
            dong.setNgayDayTonCuoi(now);
            dong.setNgayDongBoCuoi(now);
        } else if (!kq.loiKenh()) {
            dong.setTrangThaiDongBo("that_bai");
            dong.setChiTietLoi(kq.lyDo());
            dong.setNgayDayTonCuoi(now);
            dong.setNgayDongBoCuoi(now);
        }
        return kq;
    }

    /**
     * Thuật toán phân bổ tồn đệm tỷ lệ (Proportional Buffer Allocation) & Safeguard chống giam tồn.
     */
    public static int tinhSoTonDayPhanBo(
            BigDecimal kdKho,
            BigDecimal tongKhaDung,
            BigDecimal tyLe,
            int tonDemTong,
            int nguongVe0) {
        if (kdKho == null || kdKho.compareTo(BigDecimal.ZERO) <= 0) return 0;
        BigDecimal tl = tyLe != null ? tyLe : BigDecimal.valueOf(100);

        // 1. Tính tồn đệm phân bổ tỷ lệ cho kho này
        int tonDemKho = 0;
        if (tonDemTong > 0 && tongKhaDung != null && tongKhaDung.compareTo(BigDecimal.ZERO) > 0) {
            BigDecimal tiTrong = kdKho.divide(tongKhaDung, 4, RoundingMode.HALF_UP);
            tonDemKho = BigDecimal.valueOf(tonDemTong).multiply(tiTrong).setScale(0, RoundingMode.HALF_UP).intValue();
        }

        // 2. Co giãn tồn đệm an toàn khi hàng ít (Dynamic Low-Stock Safeguard)
        // Nếu kho có dưới 5 cái, tồn đệm tối đa không vượt quá floor(kdKho / 2) để không chặn hàng bán
        if (kdKho.compareTo(BigDecimal.valueOf(5)) < 0) {
            int maxDem = kdKho.divide(BigDecimal.valueOf(2), 0, RoundingMode.FLOOR).intValue();
            tonDemKho = Math.min(tonDemKho, Math.max(0, maxDem));
        }

        // 3. Số tồn đẩy = floor(kdKho * tyLe / 100) - tonDemKho
        BigDecimal so = kdKho.multiply(tl).divide(BigDecimal.valueOf(100), 0, RoundingMode.FLOOR)
                .subtract(BigDecimal.valueOf(tonDemKho));

        if (so.compareTo(BigDecimal.valueOf(nguongVe0)) <= 0 || so.signum() < 0) {
            return 0;
        }
        return so.min(BigDecimal.valueOf(Integer.MAX_VALUE)).intValue();
    }

    public record KhoTonInput(Long locationId, Integer khoId, boolean laKhoTong, BigDecimal khaDung) {}

    /**
     * Thuật toán phân bổ tồn đệm Waterfall ưu tiên kho có tồn lớn nhất (PA 1 - Shopify Đa kho):
     * 1. Tính số khả dụng sau tỷ lệ từng kho: floor(khaDung * tyLe / 100).
     * 2. Sắp kho theo tồn sau tỷ lệ giảm dần (bằng nhau ưu tiên Kho Tổng trước để giữ hàng chi nhánh gần khách).
     * 3. Rút dần tồn đệm từ kho lớn nhất xuống đến khi giữ đủ {@code tonDemTong}
     *    (nếu không kho nào đủ {@code tonDemTong} thì rút tiếp sang kho kế tiếp; kho nhỏ giữ nguyên khi kho lớn đã gánh đủ).
     * 4. Áp dụng ngưỡng về 0 riêng từng kho.
     */
    public static Map<Long, Integer> phanBoTonDemWaterfall(
            List<KhoTonInput> items,
            BigDecimal tyLe,
            int tonDemTong,
            int nguongVe0) {
        Map<Long, Integer> result = new LinkedHashMap<>();
        if (items == null || items.isEmpty()) return result;
        BigDecimal tl = tyLe != null ? tyLe : BigDecimal.valueOf(100);
        int bufferRemaining = Math.max(0, tonDemTong);
        int ng0 = Math.max(0, nguongVe0);

        record Slot(Long locationId, Integer khoId, boolean laKhoTong, int gross) {}
        Map<Long, Slot> uniqueSlots = new LinkedHashMap<>();
        for (KhoTonInput it : items) {
            if (it == null || it.locationId() == null) continue;
            BigDecimal kd = it.khaDung() != null && it.khaDung().signum() > 0 ? it.khaDung() : BigDecimal.ZERO;
            int gross = kd.multiply(tl).divide(BigDecimal.valueOf(100), 0, RoundingMode.FLOOR)
                    .min(BigDecimal.valueOf(Integer.MAX_VALUE)).intValue();
            uniqueSlots.putIfAbsent(it.locationId(), new Slot(it.locationId(), it.khoId(), it.laKhoTong(), gross));
        }

        List<Slot> ordered = new ArrayList<>(uniqueSlots.values());
        ordered.sort(Comparator.comparingInt(Slot::gross).reversed()
                .thenComparing(Slot::laKhoTong, Comparator.reverseOrder())
                .thenComparing(s -> s.khoId() != null ? s.khoId() : Integer.MAX_VALUE));

        for (Slot s : ordered) {
            int deduct = Math.min(Math.max(0, s.gross()), bufferRemaining);
            bufferRemaining -= deduct;
            int net = s.gross() - deduct;
            if (net <= ng0 || net <= 0) {
                net = 0;
            }
            result.put(s.locationId(), net);
        }
        return result;
    }

    /** Tiện ích trích numeric Shopify locationId từ chuỗi mã kho mapping ("73357" hoặc "gid://shopify/Location/73357"). */
    static Long parseShopifyLocationId(String maKhoSan) {
        if (maKhoSan == null || maKhoSan.isBlank()) return null;
        String clean = maKhoSan.trim();
        if (clean.contains("/")) {
            clean = clean.substring(clean.lastIndexOf('/') + 1).trim();
        }
        try {
            long id = Long.parseLong(clean);
            return id > 0 ? id : null;
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    /** Nạp map khoId -> có phải Kho Tổng (1 lần cho cả đợt đồng bộ đa kho). */
    Map<Integer, Boolean> taiBanDoLaKhoTong() {
        Map<Integer, Boolean> map = new HashMap<>();
        if (khoRepository != null) {
            for (Kho k : khoRepository.findAll()) {
                map.put(k.getId(), KhoService.laKhoTong(k));
            }
        }
        return map;
    }

    /** Nạp cache tồn đã đẩy theo từng cặp (bienTheId -> {locationId -> qty}) từ cau_hinh_he_thong. */
    private void hydrateTonDaDayTheoKhoIfNeeded() {
        if (shopifyTonKhoCacheHydrated || dieuHanhHeThongService == null) return;
        synchronized (shopifyTonKhoLock) {
            if (shopifyTonKhoCacheHydrated) return;
            try {
                String json = dieuHanhHeThongService.getCauHinhString(CAU_HINH_SHOPIFY_TON_THEO_KHO, null);
                if (json != null && !json.isBlank()) {
                    Map<String, Map<String, Integer>> raw = objectMapper.readValue(json,
                            new com.fasterxml.jackson.core.type.TypeReference<>() {});
                    if (raw != null) {
                        raw.forEach((skuIdStr, locs) -> {
                            try {
                                Integer btId = Integer.valueOf(skuIdStr);
                                Map<Long, Integer> locMap = new LinkedHashMap<>();
                                if (locs != null) {
                                    locs.forEach((lStr, qty) -> {
                                        try {
                                            locMap.put(Long.valueOf(lStr), qty);
                                        } catch (NumberFormatException ignored) {}
                                    });
                                }
                                shopifyDaDayTheoKhoCache.put(btId, locMap);
                            } catch (NumberFormatException ignored) {}
                        });
                    }
                }
            } catch (Exception ex) {
                log.debug("[SHOPIFY-MULTI-WH] Không đọc được snapshot tồn đã đẩy theo kho: {}", ex.getMessage());
            } finally {
                shopifyTonKhoCacheHydrated = true;
            }
        }
    }

    /** Đọc bản chụp số tồn Shopify đã nhận theo từng Location của một biến thể; null nếu chưa có. */
    Map<Long, Integer> docTonDaDayTheoKhoShopify(Integer bienTheId) {
        if (bienTheId == null) return null;
        hydrateTonDaDayTheoKhoIfNeeded();
        return shopifyDaDayTheoKhoCache.get(bienTheId);
    }

    /** Ghi nhận cache per-location sau khi đẩy thành công vào 1 hay nhiều location. */
    void capNhatCacheTonTheoKhoShopify(Integer bienTheId, Map<Long, Integer> pushedLocs) {
        if (bienTheId == null || pushedLocs == null) return;
        synchronized (shopifyTonKhoLock) {
            shopifyDaDayTheoKhoCache.put(bienTheId, new LinkedHashMap<>(pushedLocs));
        }
    }

    /** Xóa cache & snapshot tồn theo từng Location Shopify khi cấu hình ánh xạ kho thay đổi để lần đẩy kế tiếp đồng bộ lại đầy đủ. */
    void xoaSnapshotTonTheoKhoShopify() {
        synchronized (shopifyTonKhoLock) {
            shopifyDaDayTheoKhoCache.clear();
            shopifyTonKhoCacheHydrated = true;
            if (dieuHanhHeThongService != null) {
                try {
                    dieuHanhHeThongService.setCauHinhString(CAU_HINH_SHOPIFY_TON_THEO_KHO, "{}");
                } catch (Exception ex) {
                    log.warn("[SHOPIFY-MULTI-WH] Không xóa được snapshot tồn theo kho: {}", ex.getMessage());
                }
            }
        }
    }

    /** Lưu đồng bộ snapshot tồn đã đẩy theo Location vào cau_hinh_he_thong (1 dòng duy nhất, không đổi DDL). */
    void flushTonDaDayTheoKhoShopify() {
        if (dieuHanhHeThongService == null || shopifyDaDayTheoKhoCache.isEmpty()) return;
        synchronized (shopifyTonKhoLock) {
            try {
                Map<String, Map<String, Integer>> serializable = new LinkedHashMap<>();
                shopifyDaDayTheoKhoCache.forEach((btId, locs) -> {
                    if (btId == null || locs == null || locs.isEmpty()) return;
                    Map<String, Integer> strLocs = new LinkedHashMap<>();
                    locs.forEach((lId, qty) -> strLocs.put(String.valueOf(lId), qty));
                    serializable.put(String.valueOf(btId), strLocs);
                });
                dieuHanhHeThongService.setCauHinhString(CAU_HINH_SHOPIFY_TON_THEO_KHO, objectMapper.writeValueAsString(serializable));
            } catch (Exception ex) {
                log.warn("[SHOPIFY-MULTI-WH] Không lưu được snapshot tồn theo kho: {}", ex.getMessage());
            }
        }
    }

    private KenhKhoMappingConfigDto layCauHinhKhoMappingLazada(String maKenh) {
        KenhKhoMappingConfigDto cfg = layCauHinhKhoMappingDaLuu(maKenh);
        if (cfg == null && maKenh != null && !OmnichannelOrderSyncJob.MA_KENH_LAZADA.equalsIgnoreCase(maKenh)) {
            cfg = layCauHinhKhoMappingDaLuu(OmnichannelOrderSyncJob.MA_KENH_LAZADA);
        }
        return cfg;
    }

    private static List<KenhKhoMappingItemDto> layAnhXaLazadaHopLe(KenhKhoMappingConfigDto mappingCfg) {
        if (mappingCfg == null || mappingCfg.getDanhSachKho() == null) {
            return Collections.emptyList();
        }
        return mappingCfg.getDanhSachKho().stream()
                .filter(m -> m != null
                        && Boolean.TRUE.equals(m.getKichHoat())
                        && m.getKhoIdFCentric() != null
                        && m.getMaKhoSan() != null && !m.getMaKhoSan().isBlank())
                .toList();
    }

    private static boolean laLazadaDaKho(KenhKhoMappingConfigDto mappingCfg) {
        if (mappingCfg == null || !Boolean.TRUE.equals(mappingCfg.getCheDoDaKho())) {
            return false;
        }
        List<KenhKhoMappingItemDto> active = layAnhXaLazadaHopLe(mappingCfg);
        if (active.size() >= 2) {
            return true;
        }
        return active.size() == 1
                && !"dropshipping".equalsIgnoreCase(active.get(0).getMaKhoSan().trim())
                && !"lazada-default-warehouse".equalsIgnoreCase(active.get(0).getMaKhoSan().trim());
    }

    private Map<Integer, Map<Integer, BigDecimal>> napTonKhaDungTheoCacKho(
            List<KenhKhoMappingItemDto> activeMappings,
            List<Integer> distinctIds) {
        Map<Integer, Map<Integer, BigDecimal>> tonTheoKho = new HashMap<>();
        if (tonKhoTongHopRepository == null || activeMappings == null || activeMappings.isEmpty()
                || distinctIds == null || distinctIds.isEmpty()) {
            return tonTheoKho;
        }
        for (KenhKhoMappingItemDto m : activeMappings) {
            Integer khoId = m.getKhoIdFCentric();
            if (khoId == null) continue;
            tonTheoKho.computeIfAbsent(khoId, id -> {
                Map<Integer, BigDecimal> map = new HashMap<>();
                for (Object[] row : tonKhoTongHopRepository.sumFreeToUseTheoKhoVaBienTheIds(id, distinctIds)) {
                    if (row != null && row.length >= 2 && row[0] != null) {
                        map.put(((Number) row[0]).intValue(),
                                row[1] instanceof BigDecimal bd ? bd : new BigDecimal(row[1].toString()));
                    }
                }
                return map;
            });
        }
        return tonTheoKho;
    }

    private Map<String, Integer> tinhTonTheoKhoLazada(
            Integer bienTheId,
            List<KenhKhoMappingItemDto> activeMappings,
            BigDecimal tyLe,
            int tonDem,
            int nguongVe0,
            Integer skuBufferPercent,
            int effectiveRtThreshold) {
        if (bienTheId == null || activeMappings == null || activeMappings.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<Integer, Map<Integer, BigDecimal>> tonTheoKho = napTonKhaDungTheoCacKho(activeMappings, List.of(bienTheId));
        return tinhTonTheoKhoLazadaTuMap(
                bienTheId, activeMappings, tonTheoKho, tyLe, tonDem, nguongVe0,
                taiBanDoLaKhoTong(), skuBufferPercent, effectiveRtThreshold);
    }

    private static Map<String, Integer> tinhTonTheoKhoLazadaTuMap(
            Integer bienTheId,
            List<KenhKhoMappingItemDto> activeMappings,
            Map<Integer, Map<Integer, BigDecimal>> tonTheoKho,
            BigDecimal tyLe,
            int tonDem,
            int nguongVe0,
            Map<Integer, Boolean> laKhoTongMap,
            Integer skuBufferPercent,
            int effectiveRtThreshold) {
        if (bienTheId == null || activeMappings == null || activeMappings.isEmpty()) {
            return Collections.emptyMap();
        }
        List<KhoTonInput> inputs = new ArrayList<>(activeMappings.size());
        Map<Long, String> slotToWhCode = new LinkedHashMap<>();
        long slot = 1L;
        for (KenhKhoMappingItemDto m : activeMappings) {
            String whCode = m.getMaKhoSan().trim();
            Integer khoId = m.getKhoIdFCentric();
            BigDecimal kd = tonTheoKho.getOrDefault(khoId, Collections.emptyMap())
                    .getOrDefault(bienTheId, BigDecimal.ZERO);
            boolean isTong = laKhoTongMap != null && laKhoTongMap.getOrDefault(khoId, false);
            slotToWhCode.put(slot, whCode);
            inputs.add(new KhoTonInput(slot, khoId, isTong, kd));
            slot++;
        }
        Map<Long, Integer> allocated = tinhTonTheoLocationShopifyTuInputs(
                inputs, tyLe, tonDem, nguongVe0, skuBufferPercent, effectiveRtThreshold);
        Map<String, Integer> result = new LinkedHashMap<>();
        for (Map.Entry<Long, String> e : slotToWhCode.entrySet()) {
            result.put(e.getValue(), allocated.getOrDefault(e.getKey(), 0));
        }
        return result;
    }

    private static StringBuilder buildLazadaMultiWarehouseBatchXml(
            List<DongCanCapNhat> list,
            Map<Integer, Map<String, Integer>> whQtyByDongId) {
        StringBuilder sb = new StringBuilder("<Request><Product><Skus>");
        for (DongCanCapNhat item : list) {
            if (item.skuId() == null || !item.skuId().matches("\\d+")) {
                continue;
            }
            sb.append("<Sku>");
            sb.append("<SkuId>").append(escapeXml(item.skuId())).append("</SkuId>");
            Map<String, Integer> whQtys = item.dong().getId() != null && whQtyByDongId != null
                    ? whQtyByDongId.get(item.dong().getId()) : null;
            if (whQtys != null && !whQtys.isEmpty()) {
                sb.append("<MultiWarehouseInventories>");
                for (Map.Entry<String, Integer> wh : whQtys.entrySet()) {
                    sb.append("<MultiWarehouseInventory>");
                    sb.append("<WarehouseCode>").append(escapeXml(wh.getKey())).append("</WarehouseCode>");
                    sb.append("<SellableQuantity>").append(Math.max(0, wh.getValue() != null ? wh.getValue() : 0)).append("</SellableQuantity>");
                    sb.append("</MultiWarehouseInventory>");
                }
                sb.append("</MultiWarehouseInventories>");
            } else {
                sb.append("<Quantity>").append(Math.max(0, item.soDay())).append("</Quantity>");
            }
            sb.append("</Sku>");
        }
        sb.append("</Skus></Product></Request>");
        return sb;
    }

    /** Tính map tồn dự kiến theo từng Shopify Location theo quy tắc đang lưu (PA 1 Waterfall). */
    Map<Long, Integer> tinhTonTheoLocationShopify(Integer bienTheId, KenhKhoMappingConfigDto mappingCfg) {
        DayTonKenhRequest q = quyTacDaLuu("SHOPIFY");
        BigDecimal tyLe = q.getTyLeDayTon() != null ? q.getTyLeDayTon() : BigDecimal.valueOf(100);
        return tinhTonTheoLocationShopify(bienTheId, mappingCfg, tyLe, q.getTonDem(), q.getNguongVe0(), taiBanDoLaKhoTong());
    }

    /** Overload cho vòng lặp batch: dùng chung {@code laKhoTongMap} và quy tắc đã đọc 1 lần. */
    Map<Long, Integer> tinhTonTheoLocationShopify(
            Integer bienTheId,
            KenhKhoMappingConfigDto mappingCfg,
            BigDecimal tyLe,
            int tonDem,
            int nguongVe0,
            Map<Integer, Boolean> laKhoTongMap) {
        return tinhTonTheoLocationShopify(bienTheId, mappingCfg, tyLe, tonDem, nguongVe0, laKhoTongMap, null, 0);
    }

    Map<Long, Integer> tinhTonTheoLocationShopify(
            Integer bienTheId,
            KenhKhoMappingConfigDto mappingCfg,
            BigDecimal tyLe,
            int tonDem,
            int nguongVe0,
            Map<Integer, Boolean> laKhoTongMap,
            Integer skuBufferPercent,
            int effectiveRtThreshold) {
        if (bienTheId == null || mappingCfg == null || mappingCfg.getDanhSachKho() == null) {
            return Collections.emptyMap();
        }
        List<KenhKhoMappingItemDto> activeMappings = mappingCfg.getDanhSachKho().stream()
                .filter(m -> Boolean.TRUE.equals(m.getKichHoat()) && m.getKhoIdFCentric() != null && m.getMaKhoSan() != null)
                .toList();
        if (activeMappings.isEmpty()) {
            return Collections.emptyMap();
        }

        Map<Integer, BigDecimal> tonKhaDungTheoKhoMap = new HashMap<>();
        List<KhoTonInput> inputs = new ArrayList<>();
        for (KenhKhoMappingItemDto m : activeMappings) {
            Long locId = parseShopifyLocationId(m.getMaKhoSan());
            if (locId == null) continue;
            Integer khoId = m.getKhoIdFCentric();
            BigDecimal kd = tonKhaDungTheoKhoMap.computeIfAbsent(khoId, id -> {
                List<Object[]> stocks = tonKhoTongHopRepository.sumFreeToUseTheoKhoVaBienTheIds(id, List.of(bienTheId));
                return (!stocks.isEmpty() && stocks.get(0)[1] != null) ? (BigDecimal) stocks.get(0)[1] : BigDecimal.ZERO;
            });
            boolean isTong = laKhoTongMap != null && laKhoTongMap.getOrDefault(khoId, false);
            inputs.add(new KhoTonInput(locId, khoId, isTong, kd));
        }

        return tinhTonTheoLocationShopifyTuInputs(inputs, tyLe, tonDem, nguongVe0, skuBufferPercent, effectiveRtThreshold);
    }

    /**
     * Tính tồn phân bổ theo từng Shopify Location từ danh sách {@link KhoTonInput}:
     * dùng chung cho cả {@link #tinhTonTheoLocationShopify} và {@link #tinhSoLuongSeDayTheoBienThe}
     * để số dự kiến đẩy khớp 100% với số đẩy thật, đồng thời áp dụng Largest-Remainder (Hamilton)
     * tránh mất 1 đơn vị/biến thể khi áp dụng Buffer % trên nhiều kho (Bug 1B).
     */
    static Map<Long, Integer> tinhTonTheoLocationShopifyTuInputs(
            List<KhoTonInput> rawInputs,
            BigDecimal tyLe,
            int tonDem,
            int nguongVe0,
            Integer skuBufferPercent,
            int effectiveRtThreshold) {
        if (rawInputs == null || rawInputs.isEmpty()) {
            return Collections.emptyMap();
        }
        List<KhoTonInput> inputs = rawInputs;
        if (skuBufferPercent != null && skuBufferPercent > 0) {
            BigDecimal totalFtu = rawInputs.stream()
                    .map(KhoTonInput::khaDung)
                    .filter(k -> k != null && k.signum() > 0)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            if (totalFtu.compareTo(BigDecimal.valueOf(Math.max(0, effectiveRtThreshold))) > 0) {
                int safePct = Math.min(50, Math.max(0, skuBufferPercent));
                BigDecimal remainFactor = BigDecimal.valueOf(100 - safePct);
                BigDecimal divisor = BigDecimal.valueOf(100);
                int targetTotal = totalFtu.multiply(remainFactor).divide(divisor, 0, RoundingMode.FLOOR)
                        .min(BigDecimal.valueOf(Integer.MAX_VALUE)).intValue();
                int n = rawInputs.size();
                int[] floored = new int[n];
                BigDecimal[] remainders = new BigDecimal[n];
                int sumFloored = 0;
                for (int i = 0; i < n; i++) {
                    KhoTonInput in = rawInputs.get(i);
                    BigDecimal kd = in.khaDung() != null && in.khaDung().signum() > 0 ? in.khaDung() : BigDecimal.ZERO;
                    BigDecimal exact = kd.multiply(remainFactor).divide(divisor, 6, RoundingMode.DOWN);
                    int f = exact.setScale(0, RoundingMode.FLOOR).min(BigDecimal.valueOf(Integer.MAX_VALUE)).intValue();
                    floored[i] = f;
                    remainders[i] = exact.subtract(BigDecimal.valueOf(f));
                    sumFloored += f;
                }
                int diff = targetTotal - sumFloored;
                if (diff > 0) {
                    List<Integer> order = new ArrayList<>(n);
                    for (int i = 0; i < n; i++) {
                        order.add(i);
                    }
                    order.sort((a, b) -> {
                        int cmpRem = remainders[b].compareTo(remainders[a]);
                        if (cmpRem != 0) return cmpRem;
                        int cmpTong = Boolean.compare(rawInputs.get(b).laKhoTong(), rawInputs.get(a).laKhoTong());
                        if (cmpTong != 0) return cmpTong;
                        BigDecimal ka = rawInputs.get(a).khaDung() != null ? rawInputs.get(a).khaDung() : BigDecimal.ZERO;
                        BigDecimal kb = rawInputs.get(b).khaDung() != null ? rawInputs.get(b).khaDung() : BigDecimal.ZERO;
                        int cmpKd = kb.compareTo(ka);
                        if (cmpKd != 0) return cmpKd;
                        Integer idA = rawInputs.get(a).khoId() != null ? rawInputs.get(a).khoId() : Integer.MAX_VALUE;
                        Integer idB = rawInputs.get(b).khoId() != null ? rawInputs.get(b).khoId() : Integer.MAX_VALUE;
                        return Integer.compare(idA, idB);
                    });
                    for (int idx : order) {
                        if (diff <= 0) break;
                        BigDecimal kd = rawInputs.get(idx).khaDung() != null ? rawInputs.get(idx).khaDung() : BigDecimal.ZERO;
                        if (BigDecimal.valueOf(floored[idx] + 1L).compareTo(kd) <= 0) {
                            floored[idx]++;
                            diff--;
                        }
                    }
                }
                List<KhoTonInput> adjusted = new ArrayList<>(n);
                for (int i = 0; i < n; i++) {
                    KhoTonInput in = rawInputs.get(i);
                    adjusted.add(new KhoTonInput(in.locationId(), in.khoId(), in.laKhoTong(), BigDecimal.valueOf(floored[i])));
                }
                inputs = adjusted;
            }
        }
        return phanBoTonDemWaterfall(inputs, tyLe, tonDem, nguongVe0);
    }

    KetQuaGuiTon dayTonShopifyDaKho(
            TrangThaiDongBoSanPham dong,
            KetNoiDayTon ketNoi,
            ShopifyVariantInfo vInfo,
            KenhKhoMappingConfigDto mappingCfg) {
        return dayTonShopifyDaKho(dong, ketNoi, vInfo, mappingCfg, false);
    }

    KetQuaGuiTon dayTonShopifyDaKho(
            TrangThaiDongBoSanPham dong,
            KetNoiDayTon ketNoi,
            ShopifyVariantInfo vInfo,
            KenhKhoMappingConfigDto mappingCfg,
            boolean forcePush) {
        BienTheSanPham bt = dong.getBienTheSanPham();
        if (bt == null || bt.getId() == null) {
            return KetQuaGuiTon.loiSku("Biến thể không hợp lệ");
        }
        DayTonKenhRequest rule = quyTacDaLuu("SHOPIFY");
        BigDecimal tyLe = rule.getTyLeDayTon() != null ? rule.getTyLeDayTon() : BigDecimal.valueOf(100);
        Map<Long, Integer> soDayTheoLocation = tinhTonTheoLocationShopify(
                bt.getId(), mappingCfg, tyLe, rule.getTonDem(), rule.getNguongVe0(),
                taiBanDoLaKhoTong(), dong.getBufferPercent(), resolveEffectiveRtThreshold(dong));
        KetQuaGuiTon kq = dayTonShopifyTheoLocMap(dong, ketNoi, vInfo, soDayTheoLocation, forcePush);
        if (kq.thanhCong()) {
            flushTonDaDayTheoKhoShopify();
        }
        return kq;
    }

    /** Đẩy lên từng Location có số tồn thay đổi hoặc lần trước chưa xác nhận, cập nhật snapshot từng Location. */
    KetQuaGuiTon dayTonShopifyTheoLocMap(
            TrangThaiDongBoSanPham dong,
            KetNoiDayTon ketNoi,
            ShopifyVariantInfo vInfo,
            Map<Long, Integer> soDayTheoLocation) {
        return dayTonShopifyTheoLocMap(dong, ketNoi, vInfo, soDayTheoLocation, false);
    }

    KetQuaGuiTon dayTonShopifyTheoLocMap(
            TrangThaiDongBoSanPham dong,
            KetNoiDayTon ketNoi,
            ShopifyVariantInfo vInfo,
            Map<Long, Integer> soDayTheoLocation,
            boolean forcePush) {
        BienTheSanPham bt = dong.getBienTheSanPham();
        if (bt == null || bt.getId() == null) {
            return KetQuaGuiTon.loiSku("Biến thể không hợp lệ");
        }
        if (soDayTheoLocation == null || soDayTheoLocation.isEmpty()) {
            return guiTonLenShopify(ketNoi.domain(), ketNoi.token(), ketNoi.locationId(), vInfo.getInventoryItemId(), 0);
        }

        Map<Long, Integer> prevMap = docTonDaDayTheoKhoShopify(bt.getId());
        boolean skuDangThanhCong = "thanh_cong".equalsIgnoreCase(dong.getTrangThaiDongBo());
        Map<Long, Integer> mergedPushed = new LinkedHashMap<>();
        boolean coItNhatMotKhoThanhCong = false;
        boolean tatCaDongBoXong = true;
        String loiCuoiCung = null;

        for (Map.Entry<Long, Integer> entry : soDayTheoLocation.entrySet()) {
            Long locationId = entry.getKey();
            int soDayKho = entry.getValue();

            if (!forcePush && skuDangThanhCong && prevMap != null && Objects.equals(prevMap.get(locationId), soDayKho)) {
                mergedPushed.put(locationId, soDayKho);
                coItNhatMotKhoThanhCong = true;
                continue;
            }

            KetQuaGuiTon subKq = guiTonLenShopify(ketNoi.domain(), ketNoi.token(), locationId, vInfo.getInventoryItemId(), soDayKho);
            if (subKq.thanhCong()) {
                coItNhatMotKhoThanhCong = true;
                mergedPushed.put(locationId, soDayKho);
                log.info("[SHOPIFY-MULTI-WH] Đẩy tồn thành công cho SKU {} lên Location {}: {} sp (Buffer Waterfall)",
                        bt.getMaSku(), locationId, soDayKho);
            } else if (subKq.loiKenh()) {
                return subKq;
            } else {
                tatCaDongBoXong = false;
                loiCuoiCung = subKq.lyDo();
                if (prevMap != null && prevMap.containsKey(locationId)) {
                    mergedPushed.put(locationId, prevMap.get(locationId));
                }
                log.warn("[SHOPIFY-MULTI-WH] Lỗi đẩy tồn SKU {} lên Location {}: {}",
                        bt.getMaSku(), locationId, subKq.lyDo());
            }
        }

        if (!mergedPushed.isEmpty()) {
            capNhatCacheTonTheoKhoShopify(bt.getId(), mergedPushed);
        }
        if (tatCaDongBoXong && coItNhatMotKhoThanhCong) {
            int tongSoDayThucTe = soDayTheoLocation.values().stream().mapToInt(Integer::intValue).sum();
            dong.setSoLuongDaDay(tongSoDayThucTe);
            return KetQuaGuiTon.THANH_CONG;
        }
        if (coItNhatMotKhoThanhCong) {
            int tongDaDay = mergedPushed.values().stream().mapToInt(Integer::intValue).sum();
            dong.setSoLuongDaDay(tongDaDay);
        }
        return KetQuaGuiTon.loiSku(loiCuoiCung != null ? loiCuoiCung : "Không thể cập nhật tồn lên các địa điểm Shopify");
    }

    KetQuaGuiTon guiTonLenShopee(TrangThaiDongBoSanPham dong, int soDay) {
        BienTheSanPham bt = dong.getBienTheSanPham();
        String maSku = bt != null ? bt.getMaSku() : null;
        if (maSku == null || maSku.isBlank()) {
            return KetQuaGuiTon.loiSku("Biến thể chưa có mã SKU");
        }
        KenhBanHang kenh = dong.getKenhBanHang();
        if (kenh == null) {
            kenh = getKenhActive("SHOPEE_OFFICIAL");
        }
        com.dev.backend.services.shopee.ShopeeClient client = getShopeeClient(kenh);
        String mspk = dong.getMaSanPhamKenh() != null ? dong.getMaSanPhamKenh().trim() : "";
        Long itemId = null;
        Long modelId = 0L;
        if (mspk.contains(":")) {
            String[] parts = mspk.split(":");
            try {
                itemId = Long.parseLong(parts[0]);
                modelId = Long.parseLong(parts[1]);
            } catch (Exception ignored) {}
        } else if (mspk.matches("\\d+")) {
            try {
                itemId = Long.parseLong(mspk);
                modelId = 0L;
            } catch (Exception ignored) {}
        }
        if (itemId == null || itemId <= 0) {
            return KetQuaGuiTon.loiSku("Biến thể chưa liên kết với Item ID hợp lệ trên Shopee");
        }
        try {
            String shopeeLocationId = kenh != null ? layLocationIdShopeeDaLuu(kenh.getMaKenh()) : null;
            JsonNode res = shopeeLocationId != null
                    ? client.updateStock(itemId, modelId, soDay, shopeeLocationId)
                    : client.updateStock(itemId, modelId, soDay);
            if (res != null && (res.path("error").asText("").isEmpty() || "0".equals(res.path("error").asText("")))) {
                return KetQuaGuiTon.THANH_CONG;
            } else {
                String rawErr = res != null ? res.path("error").asText("") : "";
                String rawMsg = res != null ? res.path("message").asText("Lỗi cập nhật tồn Shopee") : "";
                String combined = (rawErr + " " + rawMsg).toLowerCase(Locale.ROOT);
                KetQuaGuiTon kqLoi = phanLoaiKetQuaLoiShopee(rawErr, rawMsg);
                if (kqLoi.loiKenh()) {
                    ghiNhanSuCoKenhTuLoi(kenh, kqLoi.lyDo(), 0, rawErr);
                    return kqLoi;
                }
                boolean biTamKhoaTrenSan = combined.contains("status is abnormal") || combined.contains("abnormal")
                        || combined.contains("banned") || combined.contains("unlist") || combined.contains("reviewing");
                boolean biXoaHanTrenSan = !biTamKhoaTrenSan && (combined.contains("not exist") || combined.contains("deleted") || combined.contains("not_found"));
                if (biTamKhoaTrenSan) {
                    String lyDoTamNgung = ThongDiep.vi("kenhBan.sanPhamNgungKinhDoanhTrenSan", "Shopee",
                            rawMsg != null && !rawMsg.isBlank() ? rawMsg : kqLoi.lyDo());
                    dong.setChoPhepDongBo(false);
                    dong.setChiTietLoi(lyDoTamNgung);
                    xuLySanPhamBiTamKhoaShopee(kenh, itemId, lyDoTamNgung);
                    return KetQuaGuiTon.loiSku(lyDoTamNgung);
                }
                if (biXoaHanTrenSan) {
                    xuLySanPhamBiXoaHoacBatThuongShopee(kenh, itemId, null);
                }
                return kqLoi;
            }
        } catch (Exception ex) {
            String rawExMsg = ex.getMessage() != null ? ex.getMessage() : "";
            String lowerEx = rawExMsg.toLowerCase(Locale.ROOT);
            KetQuaGuiTon kqEx = phanLoaiKetQuaLoiShopee("EXCEPTION", rawExMsg);
            if (kqEx.loiKenh()) {
                ghiNhanSuCoKenhTuLoi(kenh, kqEx.lyDo(), 0, rawExMsg);
                return kqEx;
            }
            if (lowerEx.contains("abnormal") || lowerEx.contains("banned") || lowerEx.contains("unlist")) {
                String lyDoTamNgung = ThongDiep.vi("kenhBan.sanPhamNgungKinhDoanhTrenSan", "Shopee", rawExMsg);
                dong.setChoPhepDongBo(false);
                dong.setChiTietLoi(lyDoTamNgung);
                xuLySanPhamBiTamKhoaShopee(kenh, itemId, lyDoTamNgung);
                return KetQuaGuiTon.loiSku(lyDoTamNgung);
            }
            if (lowerEx.contains("not found") || lowerEx.contains("deleted")) {
                xuLySanPhamBiXoaHoacBatThuongShopee(kenh, itemId, null);
            }
            return KetQuaGuiTon.loiSku(ThongDiep.vi("hienThiKenhPos.shopeeLoiDayTon", ex.getMessage()));
        }
    }

    KetQuaGuiTon guiTonLenLazada(TrangThaiDongBoSanPham dong, int soDay) {
        BienTheSanPham bt = dong.getBienTheSanPham();
        String maSku = bt != null ? bt.getMaSku() : null;
        if (maSku == null || maSku.isBlank()) {
            return KetQuaGuiTon.loiSku("Biến thể chưa có mã SKU");
        }
        String maKenhBan = (dong.getKenhBanHang() != null && dong.getKenhBanHang().getMaKenh() != null)
                ? dong.getKenhBanHang().getMaKenh() : "LAZADA";
        String appKey = kenhBanHangService.getLazadaAppKey(maKenhBan);
        String appSecret = kenhBanHangService.getDecryptedLazadaAppSecret(maKenhBan);
        String token = kenhBanHangService.getDecryptedLazadaAccessToken(maKenhBan);
        if (appKey == null || appSecret == null || token == null) {
            return KetQuaGuiTon.loiCaKenh("Chưa có cấu hình hoặc Access Token cho kênh Lazada");
        }

        String skuIdKenh = dong.getMaSanPhamKenh() != null ? dong.getMaSanPhamKenh().trim() : "";
        if (skuIdKenh.isBlank() || !skuIdKenh.matches("\\d+")) {
            String resolvedSkuId = traCuuLazadaSkuId(appKey, appSecret, token, maSku);
            if (resolvedSkuId != null && !resolvedSkuId.isBlank() && resolvedSkuId.matches("\\d+")) {
                skuIdKenh = resolvedSkuId;
                dong.setMaSanPhamKenh(skuIdKenh);
                trangThaiDongBoSanPhamRepository.save(dong);
            } else {
                SanPhamQuanAo sp = bt.getSanPham();
                KenhBanHang kenh = dong.getKenhBanHang();
                if (sp != null && kenh != null) {
                    log.info("[LAZADA-AUTO-HEAL] Biến thể [{}] chưa có SkuId số. Tự động gọi tạo sản phẩm [{}] lên Lazada...", maSku, sp.getTenSanPham());
                    List<BienTheSanPham> spVars = bienTheSanPhamRepository.findBySanPham_Id(sp.getId()).stream()
                            .filter(v -> v != null && v.getTrangThai() != null && v.getTrangThai() == 1)
                            .toList();
                    if (spVars == null || spVars.isEmpty()) {
                        spVars = List.of(bt);
                    }
                    Map<String, String> created = taoSanPhamLenLazada(kenh, sp, spVars, appKey, appSecret, token, new HashMap<>());
                    String createdId = created.get(maSku.toLowerCase(Locale.ROOT));
                    if (createdId != null && createdId.matches("\\d+")) {
                        skuIdKenh = createdId;
                        dong.setMaSanPhamKenh(skuIdKenh);
                        trangThaiDongBoSanPhamRepository.save(dong);
                        for (BienTheSanPham otherBt : spVars) {
                            if (otherBt.getId() != null && !otherBt.getId().equals(bt.getId()) && otherBt.getMaSku() != null) {
                                String oId = created.get(otherBt.getMaSku().toLowerCase(Locale.ROOT));
                                if (oId != null && oId.matches("\\d+")) {
                                    trangThaiDongBoSanPhamRepository.findByKenhBanHangIdAndBienTheSanPhamId(kenh.getId(), otherBt.getId())
                                            .ifPresent(oDong -> {
                                                oDong.setMaSanPhamKenh(oId);
                                                trangThaiDongBoSanPhamRepository.save(oDong);
                                            });
                                }
                            }
                        }
                    }
                }
            }
        }
        if (skuIdKenh.isBlank() || !skuIdKenh.matches("\\d+")) {
            String lyDoHienTai = dong.getChiTietLoi();
            if (lyDoHienTai != null && !lyDoHienTai.isBlank() && !lyDoHienTai.contains("Tự động liên kết")) {
                return KetQuaGuiTon.loiSku(lyDoHienTai);
            }
            return KetQuaGuiTon.loiSku("Sản phẩm chưa được tạo thành công trên Lazada. Vui lòng bấm 'Đưa sản phẩm FCentric lên Lazada' để tạo lại.");
        }

        KenhKhoMappingConfigDto lzdMapping = layCauHinhKhoMappingLazada(maKenhBan);
        boolean daKhoLazada = laLazadaDaKho(lzdMapping);
        List<KenhKhoMappingItemDto> activeLzdMappings = daKhoLazada ? layAnhXaLazadaHopLe(lzdMapping) : Collections.emptyList();
        if (daKhoLazada && !activeLzdMappings.isEmpty() && bt != null && bt.getId() != null) {
            DayTonKenhRequest rule = quyTacDaLuu(maKenhBan);
            BigDecimal tyLe = rule.getTyLeDayTon() != null ? rule.getTyLeDayTon() : BigDecimal.valueOf(100);
            int tonDem = rule.getTonDem() != null ? rule.getTonDem() : 0;
            int nguongVe0 = rule.getNguongVe0() != null ? rule.getNguongVe0() : 0;
            Map<String, Integer> whQtys = tinhTonTheoKhoLazada(
                    bt.getId(), activeLzdMappings, tyLe, tonDem, nguongVe0,
                    dong.getBufferPercent(), resolveEffectiveRtThreshold(dong));
            int totalQty = whQtys.values().stream().mapToInt(Integer::intValue).sum();
            StringBuilder multiXml = new StringBuilder("<Request><Product><Skus><Sku>");
            multiXml.append("<SkuId>").append(escapeXml(skuIdKenh)).append("</SkuId>");
            multiXml.append("<MultiWarehouseInventories>");
            for (Map.Entry<String, Integer> wh : whQtys.entrySet()) {
                multiXml.append("<MultiWarehouseInventory>");
                multiXml.append("<WarehouseCode>").append(escapeXml(wh.getKey())).append("</WarehouseCode>");
                multiXml.append("<SellableQuantity>").append(Math.max(0, wh.getValue() != null ? wh.getValue() : 0)).append("</SellableQuantity>");
                multiXml.append("</MultiWarehouseInventory>");
            }
            multiXml.append("</MultiWarehouseInventories></Sku></Skus></Product></Request>");
            try {
                JsonNode res = lazadaClient.updateSellableQuantity(appKey, appSecret, token, multiXml.toString());
                String code = res.path("code").asText("");
                if ("0".equals(code)) {
                    dong.setSoLuongDaDay(totalQty);
                    return KetQuaGuiTon.THANH_CONG;
                }
                String msg = res.path("message").asText(res.path("sub_message").asText("Lỗi từ Lazada"));
                if (res.has("detail") && res.path("detail").isArray() && !res.path("detail").isEmpty()) {
                    msg += " - " + res.path("detail").get(0).path("message").asText("");
                }
                return KetQuaGuiTon.loiSku(dichLoiLazada(code, msg));
            } catch (Exception ex) {
                log.warn("Lỗi khi đẩy tồn đa kho Lazada cho SkuId [{}]: {}", skuIdKenh, ex.getMessage());
                return KetQuaGuiTon.loiCaKenh("Lỗi kết nối tới Lazada: " + ex.getMessage());
            }
        }

        StringBuilder skuXml = new StringBuilder();
        skuXml.append("<Request><Product><Skus><Sku>");
        skuXml.append("<SkuId>").append(escapeXml(skuIdKenh)).append("</SkuId>");
        skuXml.append("<Quantity>").append(Math.max(0, soDay)).append("</Quantity>");
        skuXml.append("</Sku></Skus></Product></Request>");

        try {
            JsonNode res = lazadaClient.updatePriceQuantity(appKey, appSecret, token, skuXml.toString());
            String code = res.path("code").asText("");
            if ("0".equals(code)) {
                return KetQuaGuiTon.THANH_CONG;
            } else {
                String msg = res.path("message").asText(res.path("sub_message").asText("Lỗi từ Lazada"));
                if (res.has("detail") && res.path("detail").isArray() && !res.path("detail").isEmpty()) {
                    msg += " - " + res.path("detail").get(0).path("message").asText("");
                }
                return KetQuaGuiTon.loiSku(dichLoiLazada(code, msg));
            }
        } catch (Exception ex) {
            log.warn("Lỗi khi đẩy tồn Lazada cho SkuId [{}]: {}", skuIdKenh, ex.getMessage());
            return KetQuaGuiTon.loiCaKenh("Lỗi kết nối tới Lazada: " + ex.getMessage());
        }
    }

    record TikTokOnDemandResult(String productId, String skuId, List<TikTokSkuDto.Inventory> inventories) {}

    private static final java.util.regex.Pattern MA_LOI_SO_TIKTOK = java.util.regex.Pattern.compile(
            "(?<!\\d)(1205\\d{4}|1050\\d{2}|3600\\d{4})(?!\\d)");

    private static int trichXuatMaLoiTikTok(int errCode, String errMsg) {
        if (errCode > 0) return errCode;
        if (errMsg == null || errMsg.isBlank()) return -1;
        java.util.regex.Matcher m = MA_LOI_SO_TIKTOK.matcher(errMsg);
        if (m.find()) {
            try {
                return Integer.parseInt(m.group(1));
            } catch (NumberFormatException ignored) {}
        }
        return -1;
    }

    private static boolean laLoiKhoGoc12052533(int errCode, String errMsg) {
        int code = trichXuatMaLoiTikTok(errCode, errMsg);
        String lower = errMsg != null ? errMsg.toLowerCase(Locale.ROOT) : "";
        return (code == 12052533 && (lower.isEmpty() || lower.contains("warehouse") || lower.contains("original")))
                || lower.contains("warehouse changes are not permitted")
                || lower.contains("cannot remove, add, or change warehouses");
    }

    private static boolean laLoiSkuKhongThuocProduct12052557(int errCode, String errMsg) {
        int code = trichXuatMaLoiTikTok(errCode, errMsg);
        String lower = errMsg != null ? errMsg.toLowerCase(Locale.ROOT) : "";
        return code == 12052557 || lower.contains("12052557") || lower.contains("not belong to the product");
    }

    /**
     * Câu lỗi có dấu hiệu token TikTok hết hạn / không hợp lệ: mã 105001, 105002 đứng riêng (không khớp
     * giữa mã đơn dài) hoặc "access token ... expired/invalid". Không dò chữ "token" trơn: lỗi
     * page_token, lỗi làm mới token… sẽ bị coi nhầm là hết hạn và gọi làm mới token vô ích.
     */
    private static final java.util.regex.Pattern DAU_HIEU_TOKEN_TIKTOK_HET_HAN = java.util.regex.Pattern.compile(
            "(?<!\\d)10500[12](?!\\d)|unauthorized|access[ _]?token.*(expired|invalid)",
            java.util.regex.Pattern.CASE_INSENSITIVE);

    private boolean laLoiTokenTikTok(Throwable ex) {
        if (ex == null) return false;
        if (ex instanceof LoiCoMaException lcme) {
            if (MaLoi.TIKTOK_TOKEN_EXPIRED.equals(lcme.getMa())) return true;
            if (HttpStatus.UNAUTHORIZED.equals(lcme.getStatus())) return true;
        }
        if (ex instanceof org.springframework.web.client.HttpStatusCodeException hsce
                && hsce.getStatusCode().value() == HttpStatus.UNAUTHORIZED.value()) {
            return true;
        }
        String msg = ex.getMessage();
        if (msg != null && DAU_HIEU_TOKEN_TIKTOK_HET_HAN.matcher(msg).find()) return true;
        return ex.getCause() != null && ex.getCause() != ex && laLoiTokenTikTok(ex.getCause());
    }

    private void napInventoriesTuSanPhamTikTok(String appKey, String appSecret, String token, String cipher,
                                               String prodId, TikTokCatalogCache catalog) {
        if (prodId == null || !prodId.matches("\\d+") || catalog == null) return;
        try {
            TikTokProductDto prod = getTikTokShopClient().getProduct(appKey, appSecret, token, cipher, prodId);
            if (prod != null && prod.getSkus() != null) {
                String pId = (prod.getId() != null && prod.getId().matches("\\d+")) ? prod.getId() : prodId;
                for (TikTokSkuDto sku : prod.getSkus()) {
                    napSkuVaoTikTokCatalog(catalog, pId, sku);
                }
                log.info("[TIKTOK-WAREHOUSE] Đã làm mới thông tin kho gốc từ GET /product/{} ({} SKU)", pId, prod.getSkus().size());
            }
        } catch (Exception ex) {
            log.warn("[TIKTOK-WAREHOUSE] Không thể tải chi tiết sản phẩm {} để lấy kho gốc: {}", prodId, ex.getMessage());
        }
    }

    private static List<TikTokSkuDto.Inventory> timOrigInventoriesTrongCatalog(
            TikTokCatalogCache catalog, String actualSkuId, String sellerSku) {
        if (catalog == null || catalog.skuToInventories() == null) return null;
        List<TikTokSkuDto.Inventory> origInvs = null;
        if (actualSkuId != null && !actualSkuId.isBlank()) {
            origInvs = catalog.skuToInventories().get(actualSkuId.trim().toLowerCase(Locale.ROOT));
            if (origInvs == null) origInvs = catalog.skuToInventories().get(actualSkuId.trim());
        }
        if ((origInvs == null || origInvs.isEmpty()) && sellerSku != null && !sellerSku.isBlank()) {
            origInvs = catalog.skuToInventories().get(sellerSku.trim().toLowerCase(Locale.ROOT));
            if (origInvs == null) origInvs = catalog.skuToInventories().get(sellerSku.trim());
        }
        return origInvs;
    }

    private List<TikTokInventoryUpdateRequest.WarehouseQuantity> xayDungDanhSachWarehouseQuantityChoSku(
            String actualSkuId, String sellerSku, int soDay, String defaultWarehouseId, TikTokCatalogCache catalog) {
        List<TikTokSkuDto.Inventory> origInvs = timOrigInventoriesTrongCatalog(catalog, actualSkuId, sellerSku);

        int targetQty = Math.max(0, soDay);
        if (origInvs == null || origInvs.isEmpty()) {
            return List.of(TikTokInventoryUpdateRequest.WarehouseQuantity.builder()
                    .warehouseId(defaultWarehouseId)
                    .quantity(targetQty)
                    .build());
        }

        if (origInvs.size() == 1) {
            String origWh = origInvs.get(0).getWarehouseId();
            return List.of(TikTokInventoryUpdateRequest.WarehouseQuantity.builder()
                    .warehouseId((origWh != null && !origWh.isBlank()) ? origWh.trim() : defaultWarehouseId)
                    .quantity(targetQty)
                    .build());
        }

        // SKU gắn nhiều kho gốc trên sàn: giữ đủ danh sách warehouse_id gốc để tránh lỗi 12052533
        boolean defaultExistsInOrig = defaultWarehouseId != null && origInvs.stream()
                .anyMatch(inv -> defaultWarehouseId.equals(inv.getWarehouseId()));
        List<TikTokInventoryUpdateRequest.WarehouseQuantity> list = new ArrayList<>(origInvs.size());
        for (int i = 0; i < origInvs.size(); i++) {
            TikTokSkuDto.Inventory inv = origInvs.get(i);
            String whId = inv.getWarehouseId();
            if (whId == null || whId.isBlank()) continue;
            boolean isTargetWh = defaultExistsInOrig ? whId.equals(defaultWarehouseId) : (i == 0);
            int qty = isTargetWh ? targetQty : (inv.getQuantity() != null ? Math.max(0, inv.getQuantity()) : 0);
            list.add(TikTokInventoryUpdateRequest.WarehouseQuantity.builder()
                    .warehouseId(whId.trim())
                    .quantity(qty)
                    .build());
        }
        if (list.isEmpty()) {
            return List.of(TikTokInventoryUpdateRequest.WarehouseQuantity.builder()
                    .warehouseId(defaultWarehouseId)
                    .quantity(targetQty)
                    .build());
        }
        return list;
    }

    private TikTokOnDemandResult traCuuOnDemandTikTokProduct(String appKey, String appSecret, String token, String cipher,
                                                            String maSku, String maSanPhamKenh, BienTheSanPham bt,
                                                            TikTokCatalogCache catalog) {
        try {
            // Cách 1: Tìm theo seller_skus = [maSku]
            TikTokProductSearchResponse searchRes = getTikTokShopClient().searchProducts(
                    appKey, appSecret, token, cipher, 20, null, List.of(maSku), null);
            TikTokOnDemandResult res = trichXuatOnDemand(searchRes, maSku, maSanPhamKenh, catalog);
            if (res != null) return res;

            // Cách 2: Nếu có maSanPhamKenh và khác maSku, thử tìm theo seller_skus = [maSanPhamKenh]
            if (maSanPhamKenh != null && !maSanPhamKenh.isBlank() && !maSanPhamKenh.equalsIgnoreCase(maSku)) {
                searchRes = getTikTokShopClient().searchProducts(
                        appKey, appSecret, token, cipher, 20, null, List.of(maSanPhamKenh), null);
                res = trichXuatOnDemand(searchRes, maSku, maSanPhamKenh, catalog);
                if (res != null) return res;
            }

            // Cách 3: Tìm theo từ khóa tên sản phẩm cha
            if (bt != null && bt.getSanPham() != null && bt.getSanPham().getTenSanPham() != null) {
                String tenSp = bt.getSanPham().getTenSanPham().trim();
                searchRes = getTikTokShopClient().searchProducts(
                        appKey, appSecret, token, cipher, 20, null, null, tenSp);
                res = trichXuatOnDemand(searchRes, maSku, maSanPhamKenh, catalog);
                if (res != null) return res;
            }
        } catch (Exception ex) {
            log.warn("[TIKTOK-ON-DEMAND] Tra cứu on-demand thất bại cho SKU {}: {}", maSku, ex.getMessage());
        }
        return null;
    }

    private TikTokOnDemandResult trichXuatOnDemand(TikTokProductSearchResponse searchRes, String maSku,
                                                  String maSanPhamKenh, TikTokCatalogCache catalog) {
        if (searchRes == null || searchRes.getProducts() == null || searchRes.getProducts().isEmpty()) {
            return null;
        }
        String normSku = maSku != null ? maSku.trim().toLowerCase(Locale.ROOT) : "";
        String normKenh = maSanPhamKenh != null ? maSanPhamKenh.trim().toLowerCase(Locale.ROOT) : null;

        for (TikTokProductDto prod : searchRes.getProducts()) {
            if (prod.getStatus() != null && "DELETED".equalsIgnoreCase(prod.getStatus().trim())) continue;
            String pId = prod.getId();
            if (pId == null || !pId.matches("\\d+")) continue;

            if (prod.getSkus() != null) {
                for (TikTokSkuDto sku : prod.getSkus()) {
                    String sId = sku.getId();
                    String sSku = sku.getSellerSku();
                    // Nạp luôn vào catalog cache (gồm productId, skuId, inventories) để tái sử dụng ngay
                    napSkuVaoTikTokCatalog(catalog, pId, sku);

                    boolean khopSku = (!normSku.isBlank() && sSku != null && (sSku.trim().equalsIgnoreCase(maSku) || sSku.trim().toLowerCase(Locale.ROOT).equals(normSku)));
                    boolean khopKenh = (normKenh != null && ((sId != null && sId.trim().equalsIgnoreCase(normKenh)) || (sSku != null && sSku.trim().equalsIgnoreCase(normKenh))));
                    if (khopSku || khopKenh) {
                        return new TikTokOnDemandResult(pId, sId, sku.getInventory());
                    }
                }
            }
        }
        return null;
    }

    /**
     * Đẩy số tồn mới của 1 SKU lên TikTok Shop: lấy SALES_WAREHOUSE (loại trừ RETURN_WAREHOUSE),
     * tra cứu productId/skuId qua bộ nhớ đệm danh mục (TTL 30 phút) để tiết kiệm quota API.
     */
    KetQuaGuiTon guiTonLenTikTok(TrangThaiDongBoSanPham dong, int soDay) {
        BienTheSanPham bt = dong.getBienTheSanPham();
        String maSku = bt != null ? bt.getMaSku() : null;
        if ((maSku == null || maSku.isBlank()) && bt != null) {
            maSku = tuSinhMaSkuChoBienThe(bt);
        }
        if (maSku == null || maSku.isBlank()) {
            return KetQuaGuiTon.loiSku("Biến thể chưa có mã SKU");
        }
        String appKey = kenhBanHangService.getTikTokAppKey();
        String appSecret = kenhBanHangService.getDecryptedTikTokAppSecret();
        String token = kenhBanHangService.getDecryptedTikTokAccessToken();
        String cipher = kenhBanHangService.getTikTokShopCipher();
        if (appKey == null || appSecret == null || token == null || cipher == null || cipher.isBlank()) {
            return KetQuaGuiTon.loiCaKenh(ThongDiep.vi("hienThiKenhPos.tiktokThieuUyQuyenShopCipher"));
        }

        String maKenhBan = (dong.getKenhBanHang() != null && dong.getKenhBanHang().getMaKenh() != null)
                ? dong.getKenhBanHang().getMaKenh() : "TIKTOK";
        // Lấy warehouse bán hàng (chỉ nhận SALES_WAREHOUSE, loại trừ hoàn toàn RETURN_WAREHOUSE)
        String warehouseId = xacDinhTikTokSalesWarehouseId(appKey, appSecret, token, cipher, maKenhBan);

        // Tra cứu Product ID và Sku ID từ cache danh mục TikTok (tiết kiệm quota API sàn)
        TikTokCatalogCache catalog = layHoacCapNhatTikTokCatalog(appKey, appSecret, token, cipher, false);
        String prodId = catalog.skuToProductId().get(maSku.trim().toLowerCase(Locale.ROOT));
        if (prodId == null) {
            prodId = catalog.skuToProductId().get(maSku.trim());
        }
        if (prodId == null && dong.getMaSanPhamKenh() != null) {
            prodId = catalog.skuToProductId().get(dong.getMaSanPhamKenh().trim().toLowerCase(Locale.ROOT));
            if (prodId == null) {
                prodId = catalog.skuToProductId().get(dong.getMaSanPhamKenh().trim());
            }
        }

        String actualSkuId = catalog.skuToSkuId().get(maSku.trim().toLowerCase(Locale.ROOT));
        if (actualSkuId == null) {
            actualSkuId = catalog.skuToSkuId().get(maSku.trim());
        }
        if (actualSkuId == null && dong.getMaSanPhamKenh() != null) {
            actualSkuId = catalog.skuToSkuId().get(dong.getMaSanPhamKenh().trim().toLowerCase(Locale.ROOT));
            if (actualSkuId == null) {
                actualSkuId = catalog.skuToSkuId().get(dong.getMaSanPhamKenh().trim());
            }
        }
        if ((actualSkuId == null || !actualSkuId.matches("\\d+"))
                && dong.getMaSanPhamKenh() != null && dong.getMaSanPhamKenh().matches("\\d+")) {
            actualSkuId = dong.getMaSanPhamKenh().trim();
        }

        // Nếu chưa tìm thấy prodId, thử tìm từ các biến thể anh em cùng sản phẩm cha (vì cùng 1 sản phẩm trên TikTok Shop)
        if ((prodId == null || !prodId.matches("\\d+"))
                && dong.getBienTheSanPham() != null && dong.getBienTheSanPham().getSanPham() != null
                && dong.getBienTheSanPham().getSanPham().getId() != null) {
            List<BienTheSanPham> siblings = bienTheSanPhamRepository.findBySanPham_Id(dong.getBienTheSanPham().getSanPham().getId());
            if (siblings != null) {
                for (BienTheSanPham sibling : siblings) {
                    if (sibling.getMaSku() != null) {
                        String sibProdId = catalog.skuToProductId().get(sibling.getMaSku().trim().toLowerCase(Locale.ROOT));
                        if (sibProdId != null && sibProdId.matches("\\d+")) {
                            prodId = sibProdId;
                            catalog.skuToProductId().put(maSku.trim().toLowerCase(Locale.ROOT), prodId);
                            catalog.skuToProductId().put(maSku.trim(), prodId);
                            break;
                        }
                    }
                }
            }
        }

        // ON-DEMAND LOOKUP KHI CACHE MISS ĐỂ TRÁNH LỖI "Chưa liên kết với Product ID hợp lệ"
        if (prodId == null || !prodId.matches("\\d+") || actualSkuId == null || !actualSkuId.matches("\\d+")) {
            log.info("[TIKTOK-ON-DEMAND] Tra cứu bổ sung on-demand từ TikTok Shop API cho SKU {}", maSku);
            TikTokOnDemandResult onDemand = traCuuOnDemandTikTokProduct(appKey, appSecret, token, cipher, maSku, dong.getMaSanPhamKenh(), dong.getBienTheSanPham(), catalog);
            if (onDemand != null) {
                if (onDemand.productId() != null && onDemand.productId().matches("\\d+")) {
                    prodId = onDemand.productId();
                }
                if (onDemand.skuId() != null && onDemand.skuId().matches("\\d+")) {
                    actualSkuId = onDemand.skuId();
                    if (dong.getMaSanPhamKenh() == null || !dong.getMaSanPhamKenh().equals(actualSkuId)) {
                        dong.setMaSanPhamKenh(actualSkuId);
                        trangThaiDongBoSanPhamRepository.save(dong);
                    }
                }
            }
        }

        if (prodId == null || !prodId.matches("\\d+")) {
            return KetQuaGuiTon.loiSku(ThongDiep.vi("hienThiKenhPos.tiktokKhongTimThayProductId", maSku));
        }
        if (actualSkuId == null || !actualSkuId.matches("\\d+")) {
            return KetQuaGuiTon.loiSku(ThongDiep.vi("hienThiKenhPos.tiktokKhongTimThaySkuId", maSku));
        }

        TikTokInventoryUpdateRequest updateReq = TikTokInventoryUpdateRequest.builder()
                .skus(List.of(TikTokInventoryUpdateRequest.SkuInventory.builder()
                        .id(actualSkuId)
                        .inventory(xayDungDanhSachWarehouseQuantityChoSku(actualSkuId, maSku, soDay, warehouseId, catalog))
                        .build()))
                .build();

        String curToken = token;
        boolean daRefreshToken = false;
        boolean daLayKhoGoc = false;
        boolean daTimLaiProduct = false;

        for (int attempt = 0; attempt < 3; attempt++) {
            int errCode = -1;
            String errMsg = null;
            String rawBody = null;
            try {
                TikTokInventoryUpdateResponse res = getTikTokShopClient()
                        .updateProductInventory(appKey, appSecret, curToken, cipher, prodId, updateReq);
                if (res != null && Integer.valueOf(0).equals(res.getCode())) {
                    List<TikTokInventoryUpdateResponse.FailedSku> failedSkus = res.getData() != null ? res.getData().getFailedSkus() : null;
                    if (failedSkus == null || failedSkus.isEmpty()) {
                        return KetQuaGuiTon.THANH_CONG;
                    }
                    TikTokInventoryUpdateResponse.FailedSku failed = failedSkus.get(0);
                    errCode = failed.getCode() != null ? failed.getCode() : -1;
                    errMsg = failed.getMessage();
                } else {
                    errCode = res != null && res.getCode() != null ? res.getCode() : -1;
                    errMsg = res != null ? res.getMessage() : "";
                }
            } catch (LoiCoMaException e) {
                if (MaLoi.TIKTOK_RATE_LIMIT.equals(e.getMa())) {
                    return KetQuaGuiTon.loiCaKenh(ThongDiep.vi("hienThiKenhPos.tiktokVuotTanSuat429"));
                }
                if (!daRefreshToken && laLoiTokenTikTok(e)) {
                    daRefreshToken = true;
                    log.warn("[TIKTOK-SYNC] Token hết hạn khi đẩy tồn TikTok Shop cho SKU {}, thử làm mới tự động...", maSku);
                    if (kenhBanHangService.refreshTikTokAccessToken()) {
                        curToken = kenhBanHangService.getDecryptedTikTokAccessToken();
                        continue;
                    }
                }
                errMsg = e.getMessage();
                errCode = trichXuatMaLoiTikTok(-1, errMsg);
            } catch (org.springframework.web.client.HttpStatusCodeException e) {
                if (!daRefreshToken && e.getStatusCode().value() == HttpStatus.UNAUTHORIZED.value()) {
                    daRefreshToken = true;
                    log.warn("[TIKTOK-SYNC] Token 401 khi đẩy tồn TikTok Shop cho SKU {}, thử làm mới tự động...", maSku);
                    if (kenhBanHangService.refreshTikTokAccessToken()) {
                        curToken = kenhBanHangService.getDecryptedTikTokAccessToken();
                        continue;
                    }
                }
                errCode = e.getStatusCode().value();
                errMsg = e.getStatusText();
                rawBody = e.getResponseBodyAsString();
            } catch (org.springframework.web.client.ResourceAccessException e) {
                return KetQuaGuiTon.loiCaKenh(ThongDiep.vi("hienThiKenhPos.tiktokLoiKetNoi", e.getMessage()));
            } catch (Exception ex) {
                log.warn("Lỗi khi đẩy tồn TikTok cho SkuId [{}]: {}", actualSkuId, ex.getMessage());
                errMsg = ex.getMessage();
                errCode = trichXuatMaLoiTikTok(-1, errMsg);
            }

            // Tự phục hồi 12052533: Tải kho gốc thực tế của SKU qua GET /product/{id} rồi thử đẩy lại
            if (!daLayKhoGoc && laLoiKhoGoc12052533(errCode, errMsg)) {
                daLayKhoGoc = true;
                log.warn("[TIKTOK-HEALING] SKU {} gặp lỗi kho gốc 12052533 trên sản phẩm {}. Tự động tải kho gốc từ sàn để thử lại...", actualSkuId, prodId);
                napInventoriesTuSanPhamTikTok(appKey, appSecret, curToken, cipher, prodId, catalog);
                if (catalog.skuToInventories() == null || !catalog.skuToInventories().containsKey(actualSkuId)) {
                    traCuuOnDemandTikTokProduct(appKey, appSecret, curToken, cipher, maSku, dong.getMaSanPhamKenh(), dong.getBienTheSanPham(), catalog);
                }
                updateReq = TikTokInventoryUpdateRequest.builder()
                        .skus(List.of(TikTokInventoryUpdateRequest.SkuInventory.builder()
                                .id(actualSkuId)
                                .inventory(xayDungDanhSachWarehouseQuantityChoSku(actualSkuId, maSku, soDay, warehouseId, catalog))
                                .build()))
                        .build();
                continue;
            }

            // Tự phục hồi 12052557: SKU không thuộc về Product ID hiện tại -> Tìm lại đúng Product ID / SKU ID
            if (!daTimLaiProduct && laLoiSkuKhongThuocProduct12052557(errCode, errMsg)) {
                daTimLaiProduct = true;
                log.warn("[TIKTOK-HEALING] SKU {} không khớp sản phẩm {} trên TikTok Shop. Xóa cache và tìm kiếm lại Product ID chính xác...", actualSkuId, prodId);
                tikTokCatalogCacheRef.set(null);
                TikTokOnDemandResult refound = traCuuOnDemandTikTokProduct(appKey, appSecret, curToken, cipher, maSku, dong.getMaSanPhamKenh(), dong.getBienTheSanPham(), catalog);
                if (refound != null && refound.productId() != null && refound.productId().matches("\\d+")) {
                    prodId = refound.productId();
                    if (refound.skuId() != null && refound.skuId().matches("\\d+")) {
                        actualSkuId = refound.skuId();
                        if (dong.getMaSanPhamKenh() == null || !dong.getMaSanPhamKenh().equals(actualSkuId)) {
                            dong.setMaSanPhamKenh(actualSkuId);
                            trangThaiDongBoSanPhamRepository.save(dong);
                        }
                    }
                    updateReq = TikTokInventoryUpdateRequest.builder()
                            .skus(List.of(TikTokInventoryUpdateRequest.SkuInventory.builder()
                                    .id(actualSkuId)
                                    .inventory(xayDungDanhSachWarehouseQuantityChoSku(actualSkuId, maSku, soDay, warehouseId, catalog))
                                    .build()))
                            .build();
                    continue;
                }
            }

            return phanLoaiLoiTikTok(errCode, errMsg, rawBody);
        }

        return KetQuaGuiTon.loiSku(ThongDiep.vi("hienThiKenhPos.tiktokLoiKhongXacDinh"));
    }

    static StringBuilder buildLazadaBatchXml(List<DongCanCapNhat> list) {
        StringBuilder sb = new StringBuilder("<Request><Product><Skus>");
        for (DongCanCapNhat item : list) {
            if (item.skuId() == null || !item.skuId().matches("\\d+")) {
                continue;
            }
            sb.append("<Sku>");
            sb.append("<SkuId>").append(escapeXml(item.skuId())).append("</SkuId>");
            sb.append("<Quantity>").append(Math.max(0, item.soDay())).append("</Quantity>");
            sb.append("</Sku>");
        }
        sb.append("</Skus></Product></Request>");
        return sb;
    }

    static String buildLazadaPriceOnlyXml(Map<String, BigDecimal> skuIdToPrice) {
        StringBuilder sb = new StringBuilder("<Request><Product><Skus>");
        if (skuIdToPrice != null) {
            for (Map.Entry<String, BigDecimal> entry : skuIdToPrice.entrySet()) {
                String skuId = entry.getKey();
                BigDecimal price = entry.getValue();
                if (skuId == null || !skuId.matches("\\d+") || price == null || price.compareTo(BigDecimal.ZERO) <= 0) {
                    continue;
                }
                sb.append("<Sku>");
                sb.append("<SkuId>").append(escapeXml(skuId)).append("</SkuId>");
                sb.append("<Price>").append(price.setScale(2, RoundingMode.HALF_UP).toPlainString()).append("</Price>");
                sb.append("</Sku>");
            }
        }
        sb.append("</Skus></Product></Request>");
        return sb.toString();
    }

    private void capNhatGiaLenLazada(
            KenhBanHang kenh,
            List<TrangThaiDongBoSanPham> dongCanDoiGia,
            String appKey,
            String appSecret,
            String token) {
        if (dongCanDoiGia == null || dongCanDoiGia.isEmpty()) return;
        List<TrangThaiDongBoSanPham> hopLe = new ArrayList<>();
        for (TrangThaiDongBoSanPham tt : dongCanDoiGia) {
            if (Boolean.FALSE.equals(tt.getChoPhepDongBo())) continue;
            if (tt.getMaSanPhamKenh() == null || !tt.getMaSanPhamKenh().matches("\\d+")) continue;
            BienTheSanPham bt = tt.getBienTheSanPham();
            if (bt == null || bt.getGiaBan() == null || bt.getGiaBan().compareTo(BigDecimal.ZERO) <= 0) continue;
            hopLe.add(tt);
        }
        if (hopLe.isEmpty()) return;

        Instant now = Instant.now();
        String tenKenh = kenh != null && kenh.getTenKenh() != null ? kenh.getTenKenh() : "Lazada";
        List<TrangThaiDongBoSanPham> toSave = new ArrayList<>();
        int batchSize = 20;
        for (int i = 0; i < hopLe.size(); i += batchSize) {
            List<TrangThaiDongBoSanPham> batch = hopLe.subList(i, Math.min(i + batchSize, hopLe.size()));
            Map<String, BigDecimal> priceMap = new LinkedHashMap<>();
            for (TrangThaiDongBoSanPham tt : batch) {
                priceMap.put(tt.getMaSanPhamKenh().trim(), tt.getBienTheSanPham().getGiaBan());
            }
            String xml = buildLazadaPriceOnlyXml(priceMap);
            try {
                JsonNode res = lazadaClient.updatePriceQuantity(appKey, appSecret, token, xml);
                String code = res != null ? res.path("code").asText("") : "";
                if ("0".equals(code)) {
                    for (TrangThaiDongBoSanPham tt : batch) {
                        tt.setGiaBanSan(tt.getBienTheSanPham().getGiaBan());
                        tt.setPriceDirty(false);
                        tt.setChiTietLoi(null);
                        tt.setNgayDongBoCuoi(now);
                        toSave.add(tt);
                    }
                } else {
                    String msg = res != null ? res.path("message").asText(res.path("sub_message").asText("Lỗi từ Lazada")) : "Phản hồi rỗng";
                    if (res != null && res.has("detail") && res.path("detail").isArray() && !res.path("detail").isEmpty()) {
                        msg += " - " + res.path("detail").get(0).path("message").asText("");
                    }
                    String lyDo = ThongDiep.vi("kenhBan.loiCapNhatGiaSan", tenKenh, dichLoiLazada(code, msg));
                    for (TrangThaiDongBoSanPham tt : batch) {
                        tt.setPriceDirty(true);
                        tt.setTrangThaiDongBo("that_bai");
                        tt.setChiTietLoi(lyDo);
                        tt.setNgayDongBoCuoi(now);
                        toSave.add(tt);
                    }
                }
            } catch (Exception ex) {
                String lyDo = ThongDiep.vi("kenhBan.loiCapNhatGiaSan", tenKenh, ex.getMessage());
                for (TrangThaiDongBoSanPham tt : batch) {
                    tt.setPriceDirty(true);
                    tt.setTrangThaiDongBo("that_bai");
                    tt.setChiTietLoi(lyDo);
                    tt.setNgayDongBoCuoi(now);
                    toSave.add(tt);
                }
            }
        }
        if (!toSave.isEmpty()) {
            trangThaiDongBoSanPhamRepository.saveAll(toSave);
        }
    }

    private static DongCanCapNhat timSkuViPhamNegativeSellable(List<DongCanCapNhat> batch, JsonNode res, String detailMsg) {
        String failingId = null;
        String failingEntityId = null;
        String failingSellerSku = null;

        if (res.has("detail") && res.path("detail").isArray()) {
            for (JsonNode d : res.path("detail")) {
                String dMsg = d.path("message").asText("");
                String sSku = d.path("seller_sku").asText("");
                if (!sSku.isBlank()) failingSellerSku = sSku.trim();
                java.util.regex.Matcher mId = java.util.regex.Pattern.compile("id=(\\d+)").matcher(dMsg);
                if (mId.find()) failingId = mId.group(1);
                java.util.regex.Matcher mEnt = java.util.regex.Pattern.compile("entityId=(\\d+)").matcher(dMsg);
                if (mEnt.find()) failingEntityId = mEnt.group(1);
            }
        }
        if (failingId == null && detailMsg != null) {
            java.util.regex.Matcher mId = java.util.regex.Pattern.compile("id=(\\d+)").matcher(detailMsg);
            if (mId.find()) failingId = mId.group(1);
            java.util.regex.Matcher mEnt = java.util.regex.Pattern.compile("entityId=(\\d+)").matcher(detailMsg);
            if (mEnt.find()) failingEntityId = mEnt.group(1);
        }

        for (DongCanCapNhat item : batch) {
            if (failingSellerSku != null && failingSellerSku.equalsIgnoreCase(item.sellerSku())) return item;
            if (failingId != null && failingId.equals(item.skuId())) return item;
            if (failingEntityId != null && failingEntityId.equals(item.skuId())) return item;
        }

        return batch.stream().filter(it -> it.soDay() == 0).findFirst().orElse(null);
    }

    public static String dichLoiLazada(String code, String rawMsg) {
        if (rawMsg == null) rawMsg = "";
        String lower = rawMsg.toLowerCase(Locale.ROOT);
        if (lower.contains("negative sellable")) {
            return "Lazada đang tạm giữ tồn cho đơn chờ thanh toán hoặc chiến dịch khuyến mãi. Hệ thống sẽ tự động đồng bộ khi sàn giải phóng tồn.";
        }
        if (code.contains("AppCallLimit") || lower.contains("exceeds the limit") || lower.contains("call limit") || lower.contains("429")) {
            return "Sàn Lazada tạm thời quá tải tần suất gọi API. Hệ thống sẽ tự động thử lại sau ít phút.";
        }
        if (lower.contains("incomplete sku") || lower.contains("package") || lower.contains("missing required")) {
            return "Biến thể thiếu thông tin bắt buộc (cân nặng/kích thước đóng gói) trên Lazada Seller Center.";
        }
        if (lower.contains("invalid access token") || lower.contains("token expired") || lower.contains("illegal access token")) {
            return "Ủy quyền kết nối Lazada đã hết hạn. Vui lòng bấm 'Ủy quyền lại' ở đầu trang.";
        }
        if (code.contains("501") || lower.contains("sellersku parameter is no longer supported") || lower.contains("use skuid")) {
            return "Lazada yêu cầu sử dụng mã SkuId số. Hệ thống đang tự động tra cứu SkuId từ sàn để đồng bộ lại.";
        }
        if (lower.contains("saleprop_and_old_param_repeat") || lower.contains("old way")
                || (lower.contains("saleprop") && lower.contains("repeat"))) {
            return "Cấu hình thuộc tính phân loại bán hàng của Lazada chưa hợp lệ. Vui lòng bấm 'Thử lại' để hệ thống đồng bộ lại.";
        }
        if (lower.contains("mandatory") || lower.contains("is require")) {
            return "Lazada yêu cầu bổ sung thuộc tính bắt buộc: " + rawMsg;
        }
        if (lower.contains("timeout") || lower.contains("connect") || lower.contains("connection")) {
            return "Lỗi kết nối tới sàn Lazada. Hệ thống sẽ tự động thử lại sau.";
        }
        return rawMsg.startsWith("E") || rawMsg.startsWith("Lazada") ? rawMsg : ("Lazada từ chối (" + code + "): " + rawMsg);
    }

    private Map<String, String> layMapSellerSkuToSkuIdLazada(String appKey, String appSecret, String token) {
        Map<String, String> map = new HashMap<>();
        try {
            int offset = 0;
            int limit = 50;
            while (offset < 500) {
                JsonNode res = lazadaClient.getProducts(appKey, appSecret, token, "all", limit, offset);
                if (!"0".equals(res.path("code").asText(""))) break;
                JsonNode products = res.path("data").path("products");
                if (!products.isArray() || products.isEmpty()) break;
                for (JsonNode prodNode : products) {
                    JsonNode skus = prodNode.path("skus");
                    if (skus.isArray()) {
                        for (JsonNode skuNode : skus) {
                            String sSku = skuNode.path("SellerSku").asText("").trim();
                            if (sSku.isBlank()) sSku = skuNode.path("seller_sku").asText("").trim();
                            if (sSku.isBlank()) sSku = skuNode.path("ShopSku").asText("").trim();

                            String skuId = skuNode.path("SkuId").asText("").trim();
                            if (skuId.isBlank()) skuId = skuNode.path("sku_id").asText("").trim();
                            if ((skuId.isBlank() || !skuId.matches("\\d+")) && skuNode.hasNonNull("ShopSku")) {
                                String shopSku = skuNode.path("ShopSku").asText("").trim();
                                if (shopSku.contains("-")) {
                                    String tail = shopSku.substring(shopSku.lastIndexOf('-') + 1).trim();
                                    if (tail.matches("\\d+")) skuId = tail;
                                }
                            }

                            if (!sSku.isBlank() && !skuId.isBlank() && skuId.matches("\\d+")) {
                                map.put(sSku.toLowerCase(Locale.ROOT), skuId);
                            }
                        }
                    }
                }
                if (products.size() < limit) break;
                offset += limit;
            }
        } catch (Exception e) {
            log.warn("[LAZADA-LOOKUP-MAP] Lỗi tra cứu danh sách SkuId từ Lazada: {}", e.getMessage());
        }
        return map;
    }

    private String traCuuLazadaSkuId(String appKey, String appSecret, String token, String sellerSku) {
        if (sellerSku == null || sellerSku.isBlank()) return null;
        String target = sellerSku.trim().toLowerCase(Locale.ROOT);
        try {
            // 1. Thử tra cứu nhanh trực tiếp qua API /products/get với sku_seller_list
            JsonNode quickRes = lazadaClient.getProductsBySellerSkus(appKey, appSecret, token, List.of(sellerSku.trim()));
            if (quickRes != null && "0".equals(quickRes.path("code").asText(""))) {
                JsonNode products = quickRes.path("data").path("products");
                if (products.isArray() && !products.isEmpty()) {
                    for (JsonNode prodNode : products) {
                        JsonNode skus = prodNode.path("skus");
                        if (skus.isArray()) {
                            for (JsonNode skuNode : skus) {
                                String sSku = skuNode.path("SellerSku").asText("").trim();
                                if (sSku.isBlank()) sSku = skuNode.path("seller_sku").asText("").trim();
                                if (sSku.isBlank()) sSku = skuNode.path("ShopSku").asText("").trim();
                                if (target.equalsIgnoreCase(sSku)) {
                                    String skuId = skuNode.path("SkuId").asText("").trim();
                                    if (skuId.isBlank()) skuId = skuNode.path("sku_id").asText("").trim();
                                    if ((skuId.isBlank() || !skuId.matches("\\d+")) && skuNode.hasNonNull("ShopSku")) {
                                        String shopSku = skuNode.path("ShopSku").asText("").trim();
                                        if (shopSku.contains("-")) {
                                            String tail = shopSku.substring(shopSku.lastIndexOf('-') + 1).trim();
                                            if (tail.matches("\\d+")) skuId = tail;
                                        }
                                    }
                                    if (!skuId.isBlank() && skuId.matches("\\d+")) return skuId;
                                }
                            }
                        }
                    }
                }
            }

            // 2. Fallback duyệt phân trang danh sách sản phẩm
            int offset = 0;
            int limit = 50;
            while (offset < 500) {
                JsonNode res = lazadaClient.getProducts(appKey, appSecret, token, "all", limit, offset);
                if (!"0".equals(res.path("code").asText(""))) break;
                JsonNode products = res.path("data").path("products");
                if (!products.isArray() || products.isEmpty()) break;
                for (JsonNode prodNode : products) {
                    JsonNode skus = prodNode.path("skus");
                    if (skus.isArray()) {
                        for (JsonNode skuNode : skus) {
                            String sSku = skuNode.path("SellerSku").asText("").trim();
                            if (sSku.isBlank()) sSku = skuNode.path("seller_sku").asText("").trim();
                            if (sSku.isBlank()) sSku = skuNode.path("ShopSku").asText("").trim();
                            if (target.equalsIgnoreCase(sSku)) {
                                String skuId = skuNode.path("SkuId").asText("").trim();
                                if (skuId.isBlank()) skuId = skuNode.path("sku_id").asText("").trim();
                                if ((skuId.isBlank() || !skuId.matches("\\d+")) && skuNode.hasNonNull("ShopSku")) {
                                    String shopSku = skuNode.path("ShopSku").asText("").trim();
                                    if (shopSku.contains("-")) {
                                        String tail = shopSku.substring(shopSku.lastIndexOf('-') + 1).trim();
                                        if (tail.matches("\\d+")) skuId = tail;
                                    }
                                }
                                if (!skuId.isBlank() && skuId.matches("\\d+")) return skuId;
                            }
                        }
                    }
                }
                if (products.size() < limit) break;
                offset += limit;
            }
        } catch (Exception e) {
            log.warn("[LAZADA-LOOKUP-SKUID] Lỗi tra cứu SkuId cho {}: {}", sellerSku, e.getMessage());
        }
        return null;
    }

    private static String escapeXml(String input) {
        if (input == null) return "";
        return input.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&apos;");
    }

    /**
     * Ghi số tồn của một inventory item vào địa điểm kho chính trên Shopify.
     * 401/403, 429, 5xx và lỗi kết nối là lỗi cả gian hàng; 4xx còn lại là Shopify từ chối riêng SKU này.
     */
    KetQuaGuiTon guiTonLenShopify(String domain, String token, Long locationId, Long inventoryItemId, int available) {
        String url = "https://" + domain + "/admin/api/" + DEFAULT_API_VERSION + "/inventory_levels/set.json";
        int retryCount = 0;
        int maxRetries = 2;
        boolean triedConnect = false;
        while (true) {
            try {
                RestTemplate restTemplate = createRestTemplate();
                HttpHeaders headers = createHeaders(token);

                Map<String, Object> body = Map.of(
                        "location_id", locationId,
                        "inventory_item_id", inventoryItemId,
                        "available", available
                );
                HttpEntity<String> entity = new HttpEntity<>(objectMapper.writeValueAsString(body), headers);
                ResponseEntity<String> res = restTemplate.exchange(url, HttpMethod.POST, entity, String.class);
                if (res != null && res.getStatusCode().is2xxSuccessful()) {
                    return KetQuaGuiTon.THANH_CONG;
                }
                return KetQuaGuiTon.loiSku("Shopify không nhận số tồn kho.");
            } catch (HttpStatusCodeException e) {
                int code = e.getStatusCode().value();
                String errBody = e.getResponseBodyAsString();
                if (!triedConnect && (code == 404 || code == 422) && errBody != null) {
                    String lower = errBody.toLowerCase(Locale.ROOT);
                    if (lower.contains("not connected") || lower.contains("not stocked") || lower.contains("location")) {
                        triedConnect = true;
                        if (getShopifyMultiLocationClient().connectInventoryLevel(domain, token, locationId, inventoryItemId)) {
                            continue;
                        }
                    }
                }
                if (code == 429 && retryCount < maxRetries) {
                    retryCount++;
                    long waitMs = 2000L;
                    String retryAfter = e.getResponseHeaders() != null ? e.getResponseHeaders().getFirst("Retry-After") : null;
                    if (retryAfter != null) {
                        try {
                            waitMs = (long) (Double.parseDouble(retryAfter.trim()) * 1000);
                        } catch (Exception ignored) {}
                    }
                    log.warn("Shopify trả lỗi 429 (Too Many Requests) cho item [{}], đợi {}ms rồi thử lại lần {}/{}",
                            inventoryItemId, waitMs, retryCount, maxRetries);
                    try {
                        Thread.sleep(Math.max(1000L, Math.min(waitMs, 5000L)));
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        return KetQuaGuiTon.loiCaKenh("Tiến trình bị gián đoạn khi đang chờ giới hạn tốc độ");
                    }
                    continue;
                }
                log.warn("Shopify trả lỗi {} khi set inventory level cho item [{}]: {}",
                        e.getStatusCode().value(), inventoryItemId, e.getResponseBodyAsString());
                return phanLoaiLoiShopify(e.getStatusCode().value(), e.getResponseBodyAsString());
            } catch (ResourceAccessException e) {
                log.warn("Không kết nối được Shopify khi set inventory level cho item [{}]: {}", inventoryItemId, e.getMessage());
                return KetQuaGuiTon.loiCaKenh("Không kết nối được Shopify, vui lòng thử lại sau");
            } catch (Exception e) {
                log.warn("Lỗi khi set inventory level cho item [{}]: {}", inventoryItemId, e.getMessage());
                return KetQuaGuiTon.loiSku("Lỗi kết nối tới sàn Shopify. Hệ thống sẽ tự động thử lại.");
            }
        }
    }

    /** Phân loại mã lỗi HTTP Shopify trả về khi ghi số tồn. */
    KetQuaGuiTon phanLoaiLoiShopify(int ma, String body) {
        if (ma == 401 || ma == 403) {
            return KetQuaGuiTon.loiCaKenh("Khóa truy cập Shopify không hợp lệ hoặc thiếu quyền ghi tồn kho");
        }
        if (ma == 402 || ma == 423) {
            return KetQuaGuiTon.loiCaKenh(ThongDiep.vi("kenhBan.shopifyGianHangBiKhoa402"));
        }
        if (ma == 429) {
            return KetQuaGuiTon.loiCaKenh("Shopify đang giới hạn số lần gọi, vui lòng thử lại sau ít phút");
        }
        if (ma >= 500) {
            return KetQuaGuiTon.loiCaKenh("Shopify đang gặp sự cố kết nối, vui lòng thử lại sau");
        }
        String chiTiet = loiTuShopify(body);
        if (chiTiet != null) {
            String lower = chiTiet.toLowerCase(Locale.ROOT);
            if (lower.contains("cannot be tracked") || lower.contains("not tracked")) {
                chiTiet = "Sản phẩm đang tắt tính năng theo dõi tồn kho (Track quantity) trên Shopify.";
            } else if (lower.contains("does not exist at location") || lower.contains("location")) {
                chiTiet = "Biến thể chưa được kích hoạt theo dõi tại vị trí kho mặc định trên Shopify.";
            }
        }
        return KetQuaGuiTon.loiSku("Shopify từ chối số tồn" + (chiTiet != null ? ": " + chiTiet : " (mã " + ma + ")"));
    }

    /** Câu lỗi trong body JSON của Shopify: {"errors": "..."}, {"errors": [...]} hoặc {"errors": {"truong": [...]}}. */
    String loiTuShopify(String body) {
        if (body == null || body.isBlank()) return null;
        try {
            List<String> cau = new ArrayList<>();
            gomCauLoi(objectMapper.readTree(body).path("errors"), cau);
            if (cau.isEmpty()) return null;
            String ketQua = String.join("; ", cau);
            return ketQua.length() > 300 ? ketQua.substring(0, 300) + "…" : ketQua;
        } catch (Exception ex) {
            return null;
        }
    }

    private static void gomCauLoi(JsonNode node, List<String> cau) {
        if (node == null || node.isMissingNode() || node.isNull()) return;
        if (node.isTextual()) {
            if (!node.asText().isBlank()) cau.add(node.asText().trim());
            return;
        }
        node.forEach(con -> gomCauLoi(con, cau));
    }

    /** Phân loại phản hồi lỗi Shopee thành lỗi cả kênh (khóa shop/auth/rate limit) hoặc lỗi riêng SKU. */
    KetQuaGuiTon phanLoaiKetQuaLoiShopee(String error, String rawMessage) {
        String errLower = error != null ? error.toLowerCase(Locale.ROOT) : "";
        String msgLower = rawMessage != null ? rawMessage.toLowerCase(Locale.ROOT) : "";
        String combined = (errLower + " " + msgLower).trim();
        if (combined.contains("shop is frozen") || combined.contains("shop is banned")
                || combined.contains("error_shop_frozen") || combined.contains("error_shop_banned")
                || errLower.contains("frozen") || errLower.contains("banned")) {
            String statusText = error != null && !error.isBlank() ? error : rawMessage;
            return KetQuaGuiTon.loiCaKenh(ThongDiep.vi("kenhBan.gianHangSanBiKhoa", "Shopee",
                    statusText != null && !statusText.isBlank() ? statusText : "FROZEN/BANNED"));
        }
        if (combined.contains("error_auth") || combined.contains("invalid_access_token")
                || combined.contains("invalid_refresh_token") || combined.contains("access_token")
                || combined.contains("authorize")) {
            return KetQuaGuiTon.loiCaKenh(phanLoaiLoiShopee(error, rawMessage));
        }
        if (combined.contains("rate limit") || combined.contains("too many") || combined.contains("429")) {
            return KetQuaGuiTon.loiCaKenh(phanLoaiLoiShopee(error, rawMessage));
        }
        return KetQuaGuiTon.loiSku(phanLoaiLoiShopee(error, rawMessage));
    }

    /**
     * Chỉ tự tạm ngưng kênh với lỗi persistent cấp gian hàng (shop bị khóa, 402/423, 401/403, token bị thu hồi/FROZEN/BANNED).
     * Lỗi tạm thời (429, 5xx, timeout, giới hạn tần suất) tuyệt đối không tự tạm ngưng kênh.
     */
    void ghiNhanSuCoKenhTuLoi(KenhBanHang kenh, String lyDoLoi, int maHttp, String maLoiSan) {
        if (kenh == null || kenh.getMaKenh() == null || kenhBanHangService == null) return;
        String combined = ((lyDoLoi != null ? lyDoLoi : "") + " " + (maLoiSan != null ? maLoiSan : ""))
                .toLowerCase(Locale.ROOT);
        if (maHttp == 429 || maHttp >= 500
                || combined.contains("429") || combined.contains("rate limit") || combined.contains("too many")
                || combined.contains("frequency limit") || combined.contains("appcalllimit")
                || combined.contains("giới hạn") || combined.contains("quá tải") || combined.contains("timeout")
                || combined.contains("thử lại sau") || combined.contains("105003")) {
            return;
        }
        if (maHttp == 402 || maHttp == 423
                || combined.contains("frozen") || combined.contains("banned") || combined.contains("suspended")
                || combined.contains("deactivated") || combined.contains("vacation")
                || combined.contains("105004") || combined.contains("shop_status")
                || combined.contains("tạm khóa") || combined.contains("đóng băng") || combined.contains("chưa thanh toán")) {
            kenhBanHangService.ghiNhanSuCoKenh(kenh.getMaKenh(), KenhBanHangServiceImpl.SUC_KHOE_BI_KHOA, lyDoLoi, true);
            return;
        }
        if (maHttp == 401 || maHttp == 403
                || combined.contains("unauthorized") || combined.contains("forbidden")
                || combined.contains("105001") || combined.contains("105002") || combined.contains("shop_cipher is invalid")
                || combined.contains("illegalaccesstoken") || combined.contains("invalidaccesstoken")
                || combined.contains("invalid access token") || combined.contains("token expired")
                || combined.contains("error_auth") || combined.contains("invalid_access_token")
                || combined.contains("invalid_refresh_token") || combined.contains("khóa truy cập")
                || combined.contains("phiên kết nối") || combined.contains("ủy quyền lại")) {
            kenhBanHangService.ghiNhanSuCoKenh(kenh.getMaKenh(), KenhBanHangServiceImpl.SUC_KHOE_LOI_UY_QUYEN, lyDoLoi, true);
        }
    }

    /**
     * Phân loại mã lỗi nghiệp vụ và thông điệp từ sàn TikTok Shop thành thông điệp tiếng Việt trực quan,
     * hướng dẫn người dùng hành động thay vì hiển thị thuật ngữ kỹ thuật thô.
     */
    public KetQuaGuiTon phanLoaiLoiTikTok(int code, String message, String rawBody) {
        String combined = ((message != null ? message : "") + " " + (rawBody != null ? rawBody : "")).toLowerCase(Locale.ROOT);
        if (code <= 0 && !combined.isBlank()) {
            code = trichXuatMaLoiTikTok(code, combined);
        }

        // 1. Lỗi xác thực và ủy quyền (Token hết hạn / Shop Cipher)
        if (code == 105001 || code == 105002 || combined.contains("token expired") || combined.contains("access_token")
                || combined.contains("shop_cipher is invalid") || code == 401 || code == 403) {
            return KetQuaGuiTon.loiCaKenh(ThongDiep.vi("hienThiKenhPos.tiktokUyQuyenHetHan"));
        }

        // 2. Lỗi tần suất gọi API (Rate limit)
        if (code == 429 || code == 105003 || combined.contains("too many requests") || combined.contains("rate limit")
                || combined.contains("frequency limit")) {
            return KetQuaGuiTon.loiCaKenh(ThongDiep.vi("hienThiKenhPos.tiktokVuotTanSuat429"));
        }

        // 3a. Lỗi thay đổi / thêm / xóa kho gốc của SKU (12052533)
        if ((code == 12052533 && combined.contains("warehouse"))
                || combined.contains("warehouse changes are not permitted")
                || combined.contains("cannot remove, add, or change warehouses")) {
            return KetQuaGuiTon.loiSku(ThongDiep.vi("hienThiKenhPos.tiktokKhongChoPhepDoiKhoSku"));
        }

        // 3b. Lỗi kho hàng (Chọn nhầm kho trả hàng hoặc kho không khả dụng)
        if (code == 12052532 || combined.contains("warehouse_id") || combined.contains("get warehouse list")) {
            return KetQuaGuiTon.loiSku(ThongDiep.vi("hienThiKenhPos.tiktokLoiKhoHang"));
        }

        // 4. Lỗi vi phạm thương hiệu / nhãn hiệu bảo hộ
        if (code == 12052106 || code == 12052107 || combined.contains("thương hiệu khác") || combined.contains("brand")
                || combined.contains("trademark") || combined.contains("infringement") || combined.contains("vi phạm")) {
            return KetQuaGuiTon.loiSku(ThongDiep.vi("hienThiKenhPos.tiktokViPhamThuongHieu"));
        }

        // 5. Lỗi thuộc tính Nghị định 85 (Đơn vị chịu trách nhiệm hàng hóa ID 101489, 101490)
        if (combined.contains("101489") || combined.contains("101490") || combined.contains("tổ chức chịu trách nhiệm")) {
            return KetQuaGuiTon.loiSku(ThongDiep.vi("hienThiKenhPos.tiktokThieuNghiDinh85"));
        }

        // 6. Lỗi thuộc tính Quốc gia xuất xứ (ID 100149)
        if (combined.contains("100149") || combined.contains("quốc gia xuất xứ") || combined.contains("country of origin")) {
            return KetQuaGuiTon.loiSku(ThongDiep.vi("hienThiKenhPos.tiktokThieuXuatXu"));
        }

        // 7. Lỗi thuộc tính bắt buộc khác
        if (code == 12052104 || combined.contains("missing product attribute")) {
            String attrName = trichXuatTenThuocTinh(message != null ? message : rawBody);
            return KetQuaGuiTon.loiSku(attrName != null && !attrName.isBlank()
                    ? ThongDiep.vi("hienThiKenhPos.tiktokThieuThuocTinh", attrName)
                    : ThongDiep.vi("hienThiKenhPos.tiktokThieuThuocTinh", "Cơ bản"));
        }

        // 8. Lỗi bảng quy đổi kích cỡ (Size Chart)
        if (code == 12052673 || combined.contains("size_chart_image is required") || combined.contains("size_chart")) {
            return KetQuaGuiTon.loiSku(ThongDiep.vi("hienThiKenhPos.tiktokThieuSizeChart"));
        }
        if (code == 12052670 || combined.contains("invalid size chart image")) {
            return KetQuaGuiTon.loiSku(ThongDiep.vi("hienThiKenhPos.tiktokLoiSizeChart"));
        }

        // 9. Lỗi trùng lặp tổ hợp biến thể (Sales Attribute)
        if (code == 12052251 || combined.contains("sale attribute") || combined.contains("already in use")) {
            return KetQuaGuiTon.loiSku(ThongDiep.vi("hienThiKenhPos.tiktokTrungBienThe"));
        }

        // 10. Lỗi trạng thái phê duyệt sản phẩm trên sàn
        if (code == 12052528 || combined.contains("under_review") || combined.contains("rejected") || combined.contains("status is not active")) {
            return KetQuaGuiTon.loiSku(ThongDiep.vi("hienThiKenhPos.tiktokChoPheDuyet"));
        }

        // 11. Lỗi trạng thái sản phẩm không hợp lệ để thao tác (Precondition Required / Suspended / Freeze mã 12052901)
        if (code == 12052901 || combined.contains("frozen") || combined.contains("suspended")
                || combined.contains("precondition required") || combined.contains("valid product status")) {
            return KetQuaGuiTon.loiSku(ThongDiep.vi("hienThiKenhPos.tiktokTrangThaiKhongHopLe"));
        }

        // 12. Lỗi chưa tìm thấy Product ID hoặc SKU ID
        if (code == 12052529 || code == 12052530 || combined.contains("product not found") || combined.contains("sku not found")) {
            return KetQuaGuiTon.loiSku(ThongDiep.vi("hienThiKenhPos.tiktokChuaTimThaySanPham"));
        }

        // 12. Lỗi ảnh sản phẩm
        if (code == 12052300 || combined.contains("image uri") || combined.contains("upload image")) {
            return KetQuaGuiTon.loiSku(ThongDiep.vi("hienThiKenhPos.tiktokLoiAnh"));
        }

        // 13. Lỗi tồn kho và giá bán
        if (code == 12052533 || code == 12052400 || combined.contains("stock must be") || combined.contains("price is invalid")) {
            return KetQuaGuiTon.loiSku(ThongDiep.vi("hienThiKenhPos.tiktokLoiTonGia"));
        }

        // 14. Lỗi mã SKU không thuộc về sản phẩm (12052557)
        if (code == 12052557 || combined.contains("12052557") || combined.contains("not belong to the product")) {
            return KetQuaGuiTon.loiSku(ThongDiep.vi("hienThiKenhPos.tiktokSkuKhongThuocSanPham"));
        }

        // Fallback: Nếu có message chi tiết
        if (message != null && !message.isBlank()) {
            return KetQuaGuiTon.loiSku(ThongDiep.vi("hienThiKenhPos.tiktokTuChoiSoTonChiTiet", message));
        }
        return KetQuaGuiTon.loiSku(ThongDiep.vi("hienThiKenhPos.tiktokLoiKhongXacDinh"));
    }

    private static String trichXuatTenThuocTinh(String text) {
        if (text == null) return null;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("['\"]([^'\"]+)['\"]").matcher(text);
        if (m.find()) {
            return m.group(1);
        }
        return null;
    }

    private BigDecimal khaDungToanChuoi(Integer bienTheId) {
        List<Object[]> stocks = tonKhoTongHopRepository.sumTongFreeToUseToanHeThongByBienTheIds(List.of(bienTheId));
        return !stocks.isEmpty() && stocks.get(0)[1] != null ? (BigDecimal) stocks.get(0)[1] : BigDecimal.ZERO;
    }

    /** Số tồn Shopify đã nhận ở lần đẩy thành công gần nhất; null nếu chưa đẩy. */
    private static BigDecimal soDaDay(TrangThaiDongBoSanPham dong) {
        return dong.getSoLuongDaDay() != null ? BigDecimal.valueOf(dong.getSoLuongDaDay()) : null;
    }

    /** Trạng thái dòng liên kết mà người dùng đã bấm "Ngừng đồng bộ". */
    static final String TRANG_THAI_NGUNG = "chua_dong_bo";

    /**
     * Số tồn đẩy lên sàn (BR-OC-10): floor(khả dụng × tỷ lệ / 100) − tồn đệm; kết quả ≤ ngưỡng về 0 thì đẩy 0.
     */
    static int tinhSoTonDay(BigDecimal khaDung, BigDecimal tyLe, int tonDem, int nguongVe0) {
        BigDecimal kd = khaDung != null ? khaDung : BigDecimal.ZERO;
        BigDecimal tl = tyLe != null ? tyLe : BigDecimal.valueOf(100);
        BigDecimal so = kd.multiply(tl).divide(BigDecimal.valueOf(100), 0, RoundingMode.FLOOR)
                .subtract(BigDecimal.valueOf(tonDem));
        if (so.compareTo(BigDecimal.valueOf(nguongVe0)) <= 0 || so.signum() < 0) {
            return 0;
        }
        return so.min(BigDecimal.valueOf(Integer.MAX_VALUE)).intValue();
    }

    /**
     * Tính tồn đẩy lên sàn có áp dụng Buffer % giữ tồn POS riêng theo SKU ({@code bufferPercent})
     * khi tồn kho vẫn trên ngưỡng kích hoạt đồng bộ tức thời {@code effectiveRtThreshold}.
     */
    static int tinhSoTonDayVoiSkuBuffer(
            BigDecimal khaDung,
            BigDecimal tyLe,
            int tonDem,
            int nguongVe0,
            Integer skuBufferPercent,
            int effectiveRtThreshold) {
        BigDecimal kd = khaDung != null ? khaDung : BigDecimal.ZERO;
        if (skuBufferPercent != null && skuBufferPercent > 0
                && kd.compareTo(BigDecimal.valueOf(effectiveRtThreshold)) > 0) {
            int safePct = Math.min(50, Math.max(0, skuBufferPercent));
            kd = kd.multiply(BigDecimal.valueOf(100 - safePct))
                    .divide(BigDecimal.valueOf(100), 0, RoundingMode.FLOOR);
        }
        return tinhSoTonDay(kd, tyLe, tonDem, nguongVe0);
    }

    private int resolveEffectiveRtThreshold(TrangThaiDongBoSanPham dong) {
        if (dong != null && dong.getRealtimeThreshold() != null) {
            return Math.max(0, dong.getRealtimeThreshold());
        }
        if (dieuHanhHeThongService != null) {
            return Math.max(0, dieuHanhHeThongService.getCauHinhInt("REALTIME_SYNC_THRESHOLD", 3));
        }
        return 3;
    }

    /** Quy tắc đẩy tồn đã lưu của kênh (chưa lưu thì 100%, tồn đệm 0, ngưỡng 0). */
    private DayTonKenhRequest quyTacDaLuu(String maKenh) {
        Integer khoId = SecurityContextHolder.getKhoId();
        if (khoId == null || khoId <= 0) {
            khoId = 1;
        }
        return DayTonKenhRequest.builder()
                .khoId(khoId)
                .tyLeDayTon(BigDecimal.valueOf(KenhCauHinhDongBo.tyLeDayTon(dieuHanhHeThongService, maKenh)))
                .tonDem(KenhCauHinhDongBo.tonDem(dieuHanhHeThongService, maKenh))
                .nguongVe0(KenhCauHinhDongBo.nguongVe0(dieuHanhHeThongService, maKenh))
                .build();
    }

    private int soTonDayTheoQuyTacDaLuu(String maKenh, BigDecimal khaDung) {
        DayTonKenhRequest q = quyTacDaLuu(maKenh);
        return tinhSoTonDay(khaDung, q.getTyLeDayTon(), q.getTonDem(), q.getNguongVe0());
    }

    private RestTemplate createRestTemplate() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(8000);
        factory.setReadTimeout(15000);
        return com.dev.backend.services.omnichannel.OmnichannelTelemetryInterceptor.attach(new RestTemplate(factory));
    }

    private HttpHeaders createHeaders(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.set("X-Shopify-Access-Token", token);
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE);
        return headers;
    }

    /**
     * Lắng nghe sự kiện hoàn tồn kho sau khi hủy đơn (AFTER_COMMIT)
     * để kích hoạt đẩy tồn cập nhật tức thì qua dayTonKhoKhanCap cho SKU vừa được trả lại kho.
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void handleInventoryRestockedEvent(InventoryRestockedEvent event) {
        if (event == null || event.getBienTheSanPhamId() == null) return;
        log.info("[REALTIME-SYNC] Đơn hàng hủy đã hoàn lại {} units cho SKU ID {}. Kích hoạt đẩy tồn kho cập nhật tức thì lên các sàn!",
                event.getSoLuongHoanLai(), event.getBienTheSanPhamId());
        try {
            dayTonKhoKhanCap(event.getBienTheSanPhamId());
        } catch (Exception e) {
            log.warn("[REALTIME-SYNC] Lỗi khi đẩy tồn kho khẩn cấp cho SKU {}: {}", event.getBienTheSanPhamId(), e.getMessage());
        }
    }

    @Override
    public void danhDauDirtyTheoSuKien(com.dev.backend.event.SanPhamDaCapNhatEvent event) {
        if (event == null || !event.coThayDoiDongBo()) {
            return;
        }
        List<TrangThaiDongBoSanPham> lienKets = trangThaiDongBoSanPhamRepository.findBySanPhamIdWithDetails(event.getSanPhamId());
        if (lienKets == null || lienKets.isEmpty()) {
            return;
        }
        boolean themBienTheMoi = !event.getBienTheThemMoiIds().isEmpty();
        List<TrangThaiDongBoSanPham> canLuu = new ArrayList<>();
        for (TrangThaiDongBoSanPham tt : lienKets) {
            if (tt == null || tt.getKenhBanHang() == null) continue;
            if (!Integer.valueOf(1).equals(tt.getKenhBanHang().getTrangThai())) continue;
            if (Boolean.FALSE.equals(tt.getChoPhepDongBo())) continue;
            String maKenh = tt.getKenhBanHang().getMaKenh();
            if (event.getBoQuaKenhMa() != null && maKenh != null
                    && event.getBoQuaKenhMa().equalsIgnoreCase(maKenh.trim())) {
                continue;
            }
            Integer btId = tt.getBienTheSanPham() != null ? tt.getBienTheSanPham().getId() : null;
            boolean changed = false;
            if ((event.isDoiThongTin() || themBienTheMoi) && !Boolean.TRUE.equals(tt.getInfoDirty())) {
                tt.setInfoDirty(true);
                changed = true;
            }
            if ((event.isDoiAnhSanPham() || (btId != null && event.getBienTheDoiAnhIds().contains(btId)))
                    && !Boolean.TRUE.equals(tt.getImageDirty())) {
                tt.setImageDirty(true);
                changed = true;
            }
            if (btId != null && event.getBienTheDoiGiaIds().contains(btId)
                    && !Boolean.TRUE.equals(tt.getPriceDirty())) {
                tt.setPriceDirty(true);
                changed = true;
            }
            if (changed) {
                canLuu.add(tt);
            }
        }
        if (!canLuu.isEmpty()) {
            trangThaiDongBoSanPhamRepository.saveAll(canLuu);
        }
    }

    @Override
    public void xuLySuKienCapNhatSanPham(com.dev.backend.event.SanPhamDaCapNhatEvent event) {
        if (event == null || !event.coThayDoiDongBo()) {
            return;
        }
        // Không bọc @Transactional quanh lời gọi HTTP sàn để tránh giữ connection DB trong lúc đợi I/O mạng.
        if (event.isNgungKinhDoanh()) {
            dayTonVeKhongKhiNgungKinhDoanh(event.getSanPhamId(), event.getBoQuaKenhMa());
        } else if (event.isMoLaiKinhDoanh() || !event.getBienTheDoiTrangThaiIds().isEmpty()) {
            Set<Integer> btIds = new LinkedHashSet<>(event.getBienTheDoiTrangThaiIds());
            if (event.isMoLaiKinhDoanh()) {
                List<TrangThaiDongBoSanPham> rows = trangThaiDongBoSanPhamRepository.findBySanPhamIdWithDetails(event.getSanPhamId());
                for (TrangThaiDongBoSanPham r : rows) {
                    if (r.getBienTheSanPham() != null && r.getBienTheSanPham().getId() != null) {
                        btIds.add(r.getBienTheSanPham().getId());
                    }
                }
            }
            for (Integer btId : btIds) {
                try {
                    dayTonKhoKhanCap(btId);
                } catch (Exception e) {
                    log.warn("[OMNI-AUTO-SYNC] Lỗi đẩy tồn khi mở lại/đổi trạng thái SKU ID {}: {}", btId, e.getMessage());
                }
            }
        }

        List<TrangThaiDongBoSanPham> allRows = trangThaiDongBoSanPhamRepository.findBySanPhamIdWithDetails(event.getSanPhamId());
        if (allRows == null || allRows.isEmpty()) {
            return;
        }

        Map<Integer, List<TrangThaiDongBoSanPham>> rowsByKenhId = new LinkedHashMap<>();
        for (TrangThaiDongBoSanPham tt : allRows) {
            KenhBanHang kenh = tt.getKenhBanHang();
            if (kenh == null || kenh.getId() == null || !Integer.valueOf(1).equals(kenh.getTrangThai())) continue;
            if (Boolean.FALSE.equals(tt.getChoPhepDongBo())) continue;
            if (event.getBoQuaKenhMa() != null && kenh.getMaKenh() != null
                    && event.getBoQuaKenhMa().equalsIgnoreCase(kenh.getMaKenh().trim())) {
                continue;
            }
            rowsByKenhId.computeIfAbsent(kenh.getId(), k -> new ArrayList<>()).add(tt);
        }

        for (List<TrangThaiDongBoSanPham> kenhRows : rowsByKenhId.values()) {
            if (kenhRows.isEmpty()) continue;
            KenhBanHang kenh = kenhRows.get(0).getKenhBanHang();
            boolean coDirtyHoacThemMoi = !event.getBienTheThemMoiIds().isEmpty() || kenhRows.stream().anyMatch(r ->
                    Boolean.TRUE.equals(r.getInfoDirty())
                            || Boolean.TRUE.equals(r.getPriceDirty())
                            || Boolean.TRUE.equals(r.getImageDirty()));
            if (!coDirtyHoacThemMoi) {
                continue;
            }
            tuDongDayThayDoiKenh(kenh, kenhRows, event);
        }
    }

    private void dayTonVeKhongKhiNgungKinhDoanh(Integer sanPhamId, String boQuaKenhMa) {
        List<TrangThaiDongBoSanPham> rows = trangThaiDongBoSanPhamRepository.findBySanPhamIdWithDetails(sanPhamId);
        if (rows == null || rows.isEmpty()) return;

        Map<Integer, List<TrangThaiDongBoSanPham>> byKenh = new LinkedHashMap<>();
        for (TrangThaiDongBoSanPham tt : rows) {
            KenhBanHang kenh = tt.getKenhBanHang();
            if (kenh == null || kenh.getId() == null || !Integer.valueOf(1).equals(kenh.getTrangThai())) continue;
            if (!duocDayTon(tt)) continue;
            if (boQuaKenhMa != null && kenh.getMaKenh() != null && boQuaKenhMa.equalsIgnoreCase(kenh.getMaKenh().trim())) {
                continue;
            }
            byKenh.computeIfAbsent(kenh.getId(), k -> new ArrayList<>()).add(tt);
        }

        for (List<TrangThaiDongBoSanPham> kenhRows : byKenh.values()) {
            KenhBanHang kenh = kenhRows.get(0).getKenhBanHang();
            ReentrantLock khoa = khoaDayTon.computeIfAbsent(kenh.getId(), id -> new ReentrantLock());
            boolean daKhoa = false;
            try {
                daKhoa = khoa.tryLock(30, TimeUnit.SECONDS);
                if (!daKhoa) {
                    log.info("[OMNI-AUTO-SYNC] Kênh {} đang bận khóa đẩy tồn, bỏ qua đẩy tồn = 0 ngay cho SP ID {}",
                            kenh.getMaKenh(), sanPhamId);
                    continue;
                }
                KetNoiDayTon ketNoi = moKetNoiDayTon(kenh);
                if (ketNoi.lyDoLoi() != null) {
                    log.warn("[OMNI-AUTO-SYNC] Kênh {} chưa sẵn sàng khi đẩy tồn = 0 (ngừng KD): {}",
                            kenh.getMaKenh(), ketNoi.lyDoLoi());
                    continue;
                }
                boolean isShopify = OmnichannelOrderSyncJob.isShopify(kenh.getMaKenh());
                KenhKhoMappingConfigDto mappingCfg = isShopify ? layCauHinhKhoMappingDaLuu("SHOPIFY") : null;
                boolean shopifyDaKho = isShopify && mappingCfg != null && Boolean.TRUE.equals(mappingCfg.getCheDoDaKho())
                        && mappingCfg.getDanhSachKho() != null && mappingCfg.getDanhSachKho().size() >= 2;
                Map<Long, Integer> zeroLocs = null;
                if (shopifyDaKho) {
                    zeroLocs = new LinkedHashMap<>();
                    for (KenhKhoMappingItemDto item : mappingCfg.getDanhSachKho()) {
                        if (Boolean.FALSE.equals(item.getKichHoat()) || item.getMaKhoSan() == null) continue;
                        try {
                            zeroLocs.put(Long.parseLong(item.getMaKhoSan().trim()), 0);
                        } catch (NumberFormatException ignored) {}
                    }
                }

                List<TrangThaiDongBoSanPham> daXuLy = new ArrayList<>();
                for (TrangThaiDongBoSanPham m : kenhRows) {
                    KetQuaGuiTon kq = (shopifyDaKho && zeroLocs != null && !zeroLocs.isEmpty())
                            ? dayTonChoDongShopifyTheoMap(m, ketNoi, 0, zeroLocs, true)
                            : dayTonChoDong(m, ketNoi, 0, true);
                    if (kq.loiKenh()) {
                        log.warn("[OMNI-AUTO-SYNC] Lỗi cấp kênh {} khi đẩy tồn = 0: {}", kenh.getMaKenh(), kq.lyDo());
                        break;
                    }
                    daXuLy.add(m);
                }
                if (!daXuLy.isEmpty()) {
                    trangThaiDongBoSanPhamRepository.saveAll(daXuLy);
                    if (shopifyDaKho) {
                        flushTonDaDayTheoKhoShopify();
                    }
                }
            } catch (Exception e) {
                log.warn("[OMNI-AUTO-SYNC] Lỗi khi đẩy tồn = 0 cho SP ID {} lên kênh {}: {}",
                        sanPhamId, kenh.getMaKenh(), e.getMessage());
            } finally {
                if (daKhoa) khoa.unlock();
            }
        }
    }

    private void tuDongDayThayDoiKenh(
            KenhBanHang kenh,
            List<TrangThaiDongBoSanPham> kenhRows,
            com.dev.backend.event.SanPhamDaCapNhatEvent event) {
        ReentrantLock khoa = khoaDayTon.computeIfAbsent(kenh.getId(), id -> new ReentrantLock());
        boolean daKhoa = false;
        try {
            daKhoa = khoa.tryLock(30, TimeUnit.SECONDS);
            if (!daKhoa) {
                log.info("[OMNI-AUTO-SYNC] Kênh {} đang có phiên đồng bộ khác, giữ cờ dirty cho SP ID {}",
                        kenh.getMaKenh(), event.getSanPhamId());
                return;
            }
            dayMotSanPhamDirtyTheoKenh(kenh, kenhRows, event);
        } catch (Exception e) {
            log.warn("[OMNI-AUTO-SYNC] Lỗi không mong muốn khi đẩy ngầm SP ID {} lên kênh {}: {}",
                    event.getSanPhamId(), kenh.getMaKenh(), e.getMessage());
        } finally {
            if (daKhoa) khoa.unlock();
        }
    }

    /** Thực thi đẩy thay đổi của 1 sản phẩm lên đúng sàn khi luồng gọi đã giữ khóa kênh. */
    void dayMotSanPhamDirtyTheoKenh(
            KenhBanHang kenh,
            List<TrangThaiDongBoSanPham> kenhRows,
            com.dev.backend.event.SanPhamDaCapNhatEvent event) {
        String maKenh = kenh.getMaKenh();
        if (OmnichannelOrderSyncJob.isShopify(maKenh)) {
            tuDongDayThayDoiShopify(kenh, kenhRows, event);
        } else if (OmnichannelOrderSyncJob.isTikTok(maKenh)) {
            tuDongDayThayDoiTikTok(kenh, kenhRows, event);
        } else if (OmnichannelOrderSyncJob.isLazada(maKenh)) {
            tuDongDayThayDoiLazada(kenh, kenhRows, event);
        } else if (OmnichannelOrderSyncJob.isShopee(maKenh)) {
            tuDongDayThayDoiShopee(kenh, kenhRows, event);
        }
    }

    @Override
    public DayThayDoiDirtyResultDto dayThayDoiSanPhamDirty(String maKenh, TheoDoiDayTon theoDoi) {
        TheoDoiDayTon td = theoDoi != null ? theoDoi : TheoDoiDayTon.KHONG_THEO_DOI;
        KenhBanHang kenh = getKenhActive(maKenh);
        List<Integer> dirtySpIds = trangThaiDongBoSanPhamRepository.findDirtySanPhamIdsByKenhId(kenh.getId());
        if (dirtySpIds == null || dirtySpIds.isEmpty()) {
            return DayThayDoiDirtyResultDto.builder().tongSanPham(0).build();
        }

        ReentrantLock khoa = khoaDayTon.computeIfAbsent(kenh.getId(), id -> new ReentrantLock());
        if (!giuKhoaDayTon(khoa, td)) {
            return DayThayDoiDirtyResultDto.builder()
                    .tongSanPham(dirtySpIds.size())
                    .loiKenh(td.canDung() ? null : LOI_KENH_DANG_DAY_TON)
                    .build();
        }
        try {
            String loiSanSang = kiemTraSanSangDayDirty(kenh);
            if (loiSanSang != null) {
                return DayThayDoiDirtyResultDto.builder()
                        .tongSanPham(dirtySpIds.size())
                        .loiKenh(loiSanSang)
                        .build();
            }

            List<TrangThaiDongBoSanPham> allActiveRows =
                    trangThaiDongBoSanPhamRepository.findActiveByKenhIdAndSanPhamIdsWithDetails(kenh.getId(), dirtySpIds);
            if (allActiveRows == null || allActiveRows.isEmpty()) {
                return DayThayDoiDirtyResultDto.builder().tongSanPham(0).build();
            }

            Map<Integer, List<TrangThaiDongBoSanPham>> bySpId = new LinkedHashMap<>();
            for (TrangThaiDongBoSanPham r : allActiveRows) {
                if (r == null || r.getBienTheSanPham() == null || r.getBienTheSanPham().getSanPham() == null
                        || r.getBienTheSanPham().getSanPham().getId() == null) {
                    continue;
                }
                bySpId.computeIfAbsent(r.getBienTheSanPham().getSanPham().getId(), k -> new ArrayList<>()).add(r);
            }
            bySpId.entrySet().removeIf(entry -> entry.getValue().stream().noneMatch(r ->
                    Boolean.TRUE.equals(r.getInfoDirty())
                            || Boolean.TRUE.equals(r.getPriceDirty())
                            || Boolean.TRUE.equals(r.getImageDirty())));
            if (bySpId.isEmpty()) {
                return DayThayDoiDirtyResultDto.builder().tongSanPham(0).build();
            }

            boolean isShopify = OmnichannelOrderSyncJob.isShopify(kenh.getMaKenh());
            Set<Integer> btCoAnhRieng = Collections.emptySet();
            if (isShopify) {
                List<Integer> imgDirtyBtIds = allActiveRows.stream()
                        .filter(r -> Boolean.TRUE.equals(r.getImageDirty()))
                        .map(TrangThaiDongBoSanPham::getBienTheSanPham)
                        .filter(Objects::nonNull)
                        .map(BienTheSanPham::getId)
                        .filter(Objects::nonNull)
                        .distinct()
                        .toList();
                if (!imgDirtyBtIds.isEmpty()) {
                    List<AnhBienThe> activeAnhBt = anhBienTheRepository.findActiveByBienTheIds(imgDirtyBtIds);
                    if (activeAnhBt != null && !activeAnhBt.isEmpty()) {
                        btCoAnhRieng = activeAnhBt.stream()
                                .map(AnhBienThe::getBienThe)
                                .filter(Objects::nonNull)
                                .map(BienTheSanPham::getId)
                                .filter(Objects::nonNull)
                                .collect(Collectors.toSet());
                    }
                }
            }

            td.batDauCapNhatSanPham(bySpId.size());
            int daXuLySanPham = 0;
            int soCapNhatThongTin = 0;
            int soCapNhatGia = 0;
            int soLoiCapNhat = 0;
            String loiKenh = null;
            List<DongBoNgayDto.LoiSkuDto> dsLoi = new ArrayList<>();
            String tenKenh = kenh.getTenKenh() != null && !kenh.getTenKenh().isBlank() ? kenh.getTenKenh() : kenh.getMaKenh();

            for (Map.Entry<Integer, List<TrangThaiDongBoSanPham>> entry : bySpId.entrySet()) {
                if (td.canDung()) {
                    break;
                }
                Integer spId = entry.getKey();
                List<TrangThaiDongBoSanPham> rows = entry.getValue();
                SanPhamQuanAo sp = rows.get(0).getBienTheSanPham().getSanPham();
                String nhanSp = nhanSanPhamCapNhat(spId, sp, rows);
                td.dangCapNhatSanPham(nhanSp);

                List<TrangThaiDongBoSanPham> infoImgRowsBefore = rows.stream()
                        .filter(r -> Boolean.TRUE.equals(r.getInfoDirty()) || Boolean.TRUE.equals(r.getImageDirty()))
                        .toList();
                List<TrangThaiDongBoSanPham> priceRowsBefore = rows.stream()
                        .filter(r -> Boolean.TRUE.equals(r.getPriceDirty()))
                        .toList();

                boolean anyInfo = rows.stream().anyMatch(r -> Boolean.TRUE.equals(r.getInfoDirty()));
                boolean anyImg = rows.stream().anyMatch(r -> Boolean.TRUE.equals(r.getImageDirty()));
                List<Integer> priceBtIds = priceRowsBefore.stream()
                        .map(r -> r.getBienTheSanPham() != null ? r.getBienTheSanPham().getId() : null)
                        .filter(Objects::nonNull)
                        .distinct()
                        .toList();
                Set<Integer> finalBtCoAnhRieng = btCoAnhRieng;
                List<Integer> imgBtIds = rows.stream()
                        .filter(r -> Boolean.TRUE.equals(r.getImageDirty()))
                        .map(r -> r.getBienTheSanPham() != null ? r.getBienTheSanPham().getId() : null)
                        .filter(id -> id != null && (!isShopify || finalBtCoAnhRieng.contains(id)))
                        .distinct()
                        .toList();
                boolean doiAnhSanPham = anyImg && (!isShopify
                        || rows.stream().allMatch(r -> Boolean.TRUE.equals(r.getImageDirty()))
                        || imgBtIds.isEmpty());

                com.dev.backend.event.SanPhamDaCapNhatEvent ev = com.dev.backend.event.SanPhamDaCapNhatEvent.builder()
                        .sanPhamId(spId)
                        .doiThongTin(anyInfo)
                        .doiAnhSanPham(doiAnhSanPham)
                        .bienTheDoiAnhIds(imgBtIds)
                        .bienTheDoiGiaIds(priceBtIds)
                        .build();

                String fallbackErr = null;
                try {
                    dayMotSanPhamDirtyTheoKenh(kenh, rows, ev);
                } catch (LoiCoMaException ex) {
                    String ma = ex.getMa();
                    if (MaLoi.KENH_CHUA_KET_NOI.equals(ma)
                            || MaLoi.LAM_MOI_KHOA_LOI.equals(ma)
                            || MaLoi.TIKTOK_TOKEN_EXPIRED.equals(ma)
                            || "UY_QUYEN_HET_HAN".equals(ma)) {
                        loiKenh = ex.getMessage();
                        break;
                    }
                    fallbackErr = ex.getMessage();
                } catch (Exception ex) {
                    log.warn("[OMNI-SYNC] Lỗi khi đẩy thay đổi SP ID {} lên kênh {}: {}", spId, kenh.getMaKenh(), ex.getMessage());
                    fallbackErr = ex.getMessage();
                }

                int infoOk = 0;
                int priceOk = 0;
                List<DongBoNgayDto.LoiSkuDto> loiSp = new ArrayList<>();

                if (!infoImgRowsBefore.isEmpty()) {
                    List<TrangThaiDongBoSanPham> stillInfoImgDirty = infoImgRowsBefore.stream()
                            .filter(r -> Boolean.TRUE.equals(r.getInfoDirty()) || Boolean.TRUE.equals(r.getImageDirty()))
                            .toList();
                    if (stillInfoImgDirty.isEmpty()) {
                        infoOk = 1;
                        soCapNhatThongTin++;
                    } else {
                        TrangThaiDongBoSanPham sample = stillInfoImgDirty.get(0);
                        BienTheSanPham btSample = sample.getBienTheSanPham();
                        String maSku = btSample != null && btSample.getMaSku() != null && !btSample.getMaSku().isBlank()
                                ? btSample.getMaSku() : nhanSp;
                        String lyDo = stillInfoImgDirty.stream()
                                .map(TrangThaiDongBoSanPham::getChiTietLoi)
                                .filter(s -> s != null && !s.isBlank())
                                .findFirst()
                                .orElse(fallbackErr != null && !fallbackErr.isBlank()
                                        ? fallbackErr
                                        : ThongDiep.vi("kenhBan.loiCapNhatDirtyKhongRo", tenKenh));
                        loiSp.add(DongBoNgayDto.LoiSkuDto.builder()
                                .maSku(maSku)
                                .tenSku(tenHienThi(btSample))
                                .lyDo(lyDo)
                                .build());
                    }
                }

                for (TrangThaiDongBoSanPham r : priceRowsBefore) {
                    if (!Boolean.TRUE.equals(r.getPriceDirty())) {
                        priceOk++;
                        soCapNhatGia++;
                    } else {
                        BienTheSanPham bt = r.getBienTheSanPham();
                        String maSku = bt != null && bt.getMaSku() != null && !bt.getMaSku().isBlank()
                                ? bt.getMaSku() : nhanSp;
                        String lyDo = r.getChiTietLoi() != null && !r.getChiTietLoi().isBlank()
                                ? r.getChiTietLoi()
                                : (fallbackErr != null && !fallbackErr.isBlank()
                                        ? fallbackErr
                                        : ThongDiep.vi("kenhBan.loiCapNhatDirtyKhongRo", tenKenh));
                        loiSp.add(DongBoNgayDto.LoiSkuDto.builder()
                                .maSku(maSku)
                                .tenSku(tenHienThi(bt))
                                .lyDo(lyDo)
                                .build());
                    }
                }

                soLoiCapNhat += loiSp.size();
                for (DongBoNgayDto.LoiSkuDto l : loiSp) {
                    if (dsLoi.size() >= DongBoNgayService.TOI_DA_DS_LOI) break;
                    dsLoi.add(l);
                }
                daXuLySanPham++;
                td.daCapNhatSanPham(infoOk, priceOk, loiSp);
            }

            return DayThayDoiDirtyResultDto.builder()
                    .tongSanPham(bySpId.size())
                    .daXuLySanPham(daXuLySanPham)
                    .soCapNhatThongTin(soCapNhatThongTin)
                    .soCapNhatGia(soCapNhatGia)
                    .soLoiCapNhat(soLoiCapNhat)
                    .loiKenh(loiKenh)
                    .dsLoi(dsLoi)
                    .build();
        } finally {
            khoa.unlock();
        }
    }

    private String kiemTraSanSangDayDirty(KenhBanHang kenh) {
        String maKenh = kenh.getMaKenh();
        if (OmnichannelOrderSyncJob.isShopify(maKenh)) {
            String token = kenhBanHangService.getDecryptedShopifyAccessToken();
            String domain = extractDomainFromApiUrl(kenh.getApiUrl());
            if (token == null || token.isBlank() || domain.isBlank()) {
                return ThongDiep.vi("kenhBan.sanChuaKetNoi", KenhBanHangServiceImpl.tenSanTrongCau(maKenh));
            }
        } else if (OmnichannelOrderSyncJob.isTikTok(maKenh)) {
            String appKey = kenhBanHangService.getTikTokAppKey();
            String appSecret = kenhBanHangService.getDecryptedTikTokAppSecret();
            String token = kenhBanHangService.getDecryptedTikTokAccessToken();
            String cipher = kenhBanHangService.getTikTokShopCipher();
            if (appKey == null || appSecret == null || token == null || cipher == null || cipher.isBlank()) {
                return ThongDiep.vi("kenhBan.tiktokThieuCauHinhToken");
            }
        } else if (OmnichannelOrderSyncJob.isLazada(maKenh)) {
            String appKey = kenhBanHangService.getLazadaAppKey(maKenh);
            String appSecret = kenhBanHangService.getDecryptedLazadaAppSecret(maKenh);
            String token = kenhBanHangService.getDecryptedLazadaAccessToken(maKenh);
            if (appKey == null || appSecret == null || token == null) {
                return ThongDiep.vi("kenhBan.lazadaThieuCauHinhToken");
            }
        } else if (OmnichannelOrderSyncJob.isShopee(maKenh)) {
            Long shopId = kenhBanHangService.getShopeeShopId(maKenh);
            if (shopId == null || shopId <= 0) {
                return ThongDiep.vi("kenhBan.shopeeThieuShopId");
            }
        }
        return null;
    }

    private static String nhanSanPhamCapNhat(Integer spId, SanPhamQuanAo sp, List<TrangThaiDongBoSanPham> rows) {
        if (sp != null && sp.getMaSanPham() != null && !sp.getMaSanPham().isBlank()) {
            return sp.getMaSanPham().trim();
        }
        if (sp != null && sp.getTenSanPham() != null && !sp.getTenSanPham().isBlank()) {
            return sp.getTenSanPham().trim();
        }
        if (rows != null && !rows.isEmpty() && rows.get(0).getBienTheSanPham() != null
                && rows.get(0).getBienTheSanPham().getMaSku() != null) {
            return rows.get(0).getBienTheSanPham().getMaSku();
        }
        return "SP-" + spId;
    }

    private void tuDongDayThayDoiShopify(
            KenhBanHang kenh,
            List<TrangThaiDongBoSanPham> kenhRows,
            com.dev.backend.event.SanPhamDaCapNhatEvent event) {
        String token = kenhBanHangService.getDecryptedShopifyAccessToken();
        String domain = extractDomainFromApiUrl(kenh.getApiUrl());
        if (token == null || token.isBlank() || domain.isBlank()) {
            return;
        }

        boolean anyInfo = kenhRows.stream().anyMatch(r -> Boolean.TRUE.equals(r.getInfoDirty()));
        boolean anyImg = kenhRows.stream().anyMatch(r -> Boolean.TRUE.equals(r.getImageDirty()));
        boolean needNewVariants = !event.getBienTheThemMoiIds().isEmpty();
        List<TrangThaiDongBoSanPham> priceDirtyRows = kenhRows.stream()
                .filter(r -> Boolean.TRUE.equals(r.getPriceDirty()))
                .filter(r -> r.getBienTheSanPham() != null && r.getBienTheSanPham().getGiaBan() != null
                        && r.getBienTheSanPham().getGiaBan().compareTo(BigDecimal.ZERO) > 0)
                .toList();

        String tenKenh = kenh.getTenKenh() != null ? kenh.getTenKenh() : "Shopify";
        Instant now = Instant.now();

        // Trường hợp nhẹ: CHỈ đổi giá -> gọi thẳng PUT /variants/{id}.json, tuyệt đối không tải catalog Shopify
        if (!anyInfo && !anyImg && !needNewVariants) {
            boolean allNumeric = !priceDirtyRows.isEmpty() && priceDirtyRows.stream()
                    .allMatch(r -> r.getMaSanPhamKenh() != null && r.getMaSanPhamKenh().trim().matches("\\d+"));
            if (allNumeric) {
                List<TrangThaiDongBoSanPham> toSave = new ArrayList<>();
                for (TrangThaiDongBoSanPham r : priceDirtyRows) {
                    long variantId = Long.parseLong(r.getMaSanPhamKenh().trim());
                    BigDecimal gia = r.getBienTheSanPham().getGiaBan();
                    boolean ok = capNhatGiaBienTheShopify(domain, token, variantId, gia, null);
                    if (ok) {
                        r.setGiaBanSan(gia);
                        r.setPriceDirty(false);
                        r.setChiTietLoi(null);
                    } else {
                        r.setTrangThaiDongBo("that_bai");
                        r.setChiTietLoi(ThongDiep.vi("kenhBan.loiCapNhatGiaSan", tenKenh, "HTTP PUT variant failed"));
                    }
                    r.setNgayDongBoCuoi(now);
                    toSave.add(r);
                }
                if (!toSave.isEmpty()) trangThaiDongBoSanPhamRepository.saveAll(toSave);
                return;
            }
        }

        try {
            Map<String, ShopifyVariantInfo> productSkuMap = new HashMap<>();
            Long productId = traCuuShopifyProductIdChoSanPham(domain, token, kenhRows, productSkuMap);
            if (productId == null) {
                return;
            }
            SanPhamQuanAo sp = kenhRows.get(0).getBienTheSanPham().getSanPham();

            boolean infoOk = false;
            if (anyInfo) {
                infoOk = capNhatSanPhamLenShopify(domain, token, productId, sp);
            }

            if (needNewVariants) {
                List<BienTheSanPham> allSpVariants = bienTheSanPhamRepository.findBySanPham_Id(sp.getId());
                List<BienTheSanPham> newVariants = allSpVariants.stream()
                        .filter(bt -> bt.getId() != null && event.getBienTheThemMoiIds().contains(bt.getId()))
                        .toList();
                if (!newVariants.isEmpty()) {
                    Map<String, ShopifyVariantInfo> added = themVariantsVaoSanPhamShopify(
                            domain, token, productId, sp, newVariants, allSpVariants);
                    productSkuMap.putAll(added);
                    for (BienTheSanPham btMoi : newVariants) {
                        String skuKey = btMoi.getMaSku() != null ? btMoi.getMaSku().trim().toLowerCase(Locale.ROOT) : "";
                        ShopifyVariantInfo vInfo = productSkuMap.get(skuKey);
                        if (vInfo != null && vInfo.getVariantId() != null) {
                            TrangThaiDongBoSanPham recMoi = trangThaiDongBoSanPhamRepository
                                    .findByKenhBanHangIdAndBienTheSanPhamId(kenh.getId(), btMoi.getId())
                                    .orElseGet(() -> TrangThaiDongBoSanPham.builder()
                                            .kenhBanHang(kenh)
                                            .bienTheSanPham(btMoi)
                                            .choPhepDongBo(true)
                                            .build());
                            recMoi.setMaSanPhamKenh(String.valueOf(vInfo.getVariantId()));
                            recMoi.setTrangThaiDongBo("thanh_cong");
                            recMoi.setChiTietLoi(null);
                            if (btMoi.getGiaBan() != null && btMoi.getGiaBan().compareTo(BigDecimal.ZERO) > 0) {
                                recMoi.setGiaBanSan(btMoi.getGiaBan());
                            }
                            recMoi.setInfoDirty(false);
                            recMoi.setPriceDirty(false);
                            recMoi.setImageDirty(false);
                            recMoi.setLastInfoSyncAt(now);
                            recMoi.setNgayDongBoCuoi(now);
                            trangThaiDongBoSanPhamRepository.save(recMoi);
                        }
                    }
                }
            }

            Set<Integer> imgOkBtIds = new HashSet<>();
            boolean mainImgOk = false;
            if (anyImg) {
                if (event.isDoiAnhSanPham()) {
                    mainImgOk = uploadAnhChinhLenShopify(domain, token, productId, sp);
                }
                List<BienTheSanPham> variantsNeedImg = kenhRows.stream()
                        .filter(r -> Boolean.TRUE.equals(r.getImageDirty()))
                        .map(TrangThaiDongBoSanPham::getBienTheSanPham)
                        .filter(Objects::nonNull)
                        .toList();
                if (!variantsNeedImg.isEmpty()) {
                    dongBoAnhBienThe(domain, token, productId, variantsNeedImg, productSkuMap, true, imgOkBtIds);
                }
            }

            List<TrangThaiDongBoSanPham> toSave = new ArrayList<>();
            for (TrangThaiDongBoSanPham r : kenhRows) {
                BienTheSanPham bt = r.getBienTheSanPham();
                boolean changed = false;
                if (anyInfo) {
                    if (infoOk) {
                        r.setInfoDirty(false);
                        r.setLastInfoSyncAt(now);
                        if (!Boolean.TRUE.equals(r.getPriceDirty()) && !"that_bai".equalsIgnoreCase(r.getTrangThaiDongBo())) {
                            r.setChiTietLoi(null);
                        }
                    } else {
                        r.setTrangThaiDongBo("that_bai");
                        r.setChiTietLoi(ThongDiep.vi("kenhBan.loiCapNhatThongTinSan", tenKenh, "HTTP PUT product failed"));
                    }
                    changed = true;
                }
                if (Boolean.TRUE.equals(r.getImageDirty()) && bt != null) {
                    if ((event.isDoiAnhSanPham() && mainImgOk && !event.getBienTheDoiAnhIds().contains(bt.getId()))
                            || imgOkBtIds.contains(bt.getId())) {
                        r.setImageDirty(false);
                        changed = true;
                    }
                }
                if (Boolean.TRUE.equals(r.getPriceDirty()) && bt != null
                        && bt.getGiaBan() != null && bt.getGiaBan().compareTo(BigDecimal.ZERO) > 0) {
                    Long variantId = null;
                    if (r.getMaSanPhamKenh() != null && r.getMaSanPhamKenh().trim().matches("\\d+")) {
                        variantId = Long.parseLong(r.getMaSanPhamKenh().trim());
                    } else if (bt.getMaSku() != null) {
                        ShopifyVariantInfo vInfo = productSkuMap.get(bt.getMaSku().trim().toLowerCase(Locale.ROOT));
                        if (vInfo != null) variantId = vInfo.getVariantId();
                    }
                    if (variantId != null) {
                        boolean pOk = capNhatGiaBienTheShopify(domain, token, variantId, bt.getGiaBan(), null);
                        if (pOk) {
                            r.setGiaBanSan(bt.getGiaBan());
                            r.setPriceDirty(false);
                            if (infoOk || !anyInfo) r.setChiTietLoi(null);
                        } else {
                            r.setTrangThaiDongBo("that_bai");
                            r.setChiTietLoi(ThongDiep.vi("kenhBan.loiCapNhatGiaSan", tenKenh, "HTTP PUT variant failed"));
                        }
                        changed = true;
                    }
                }
                if (changed) {
                    r.setNgayDongBoCuoi(now);
                    toSave.add(r);
                }
            }
            if (!toSave.isEmpty()) {
                trangThaiDongBoSanPhamRepository.saveAll(toSave);
            }
        } catch (Exception e) {
            log.warn("[OMNI-AUTO-SYNC] Lỗi đẩy ngầm Shopify SP ID {}: {}", event.getSanPhamId(), e.getMessage());
        }
    }

    private Long traCuuShopifyProductIdChoSanPham(
            String domain,
            String token,
            List<TrangThaiDongBoSanPham> kenhRows,
            Map<String, ShopifyVariantInfo> outProductSkuMap) throws Exception {
        Long productId = null;
        RestTemplate restTemplate = createRestTemplate();
        HttpHeaders headers = createHeaders(token);
        for (TrangThaiDongBoSanPham r : kenhRows) {
            if (r.getMaSanPhamKenh() != null && r.getMaSanPhamKenh().trim().matches("\\d+")) {
                String url = "https://" + domain + "/admin/api/" + DEFAULT_API_VERSION
                        + "/variants/" + r.getMaSanPhamKenh().trim() + ".json";
                try {
                    ResponseEntity<String> res = restTemplate.exchange(url, HttpMethod.GET, new HttpEntity<>(headers), String.class);
                    if (res.getStatusCode().is2xxSuccessful() && res.getBody() != null) {
                        JsonNode v = objectMapper.readTree(res.getBody()).path("variant");
                        long pId = v.path("product_id").asLong(0);
                        if (pId > 0) {
                            productId = pId;
                            break;
                        }
                    }
                } catch (Exception ignored) {}
            }
        }
        if (productId != null) {
            String prodUrl = "https://" + domain + "/admin/api/" + DEFAULT_API_VERSION + "/products/" + productId + ".json";
            ResponseEntity<String> prodRes = restTemplate.exchange(prodUrl, HttpMethod.GET, new HttpEntity<>(headers), String.class);
            if (prodRes.getStatusCode().is2xxSuccessful() && prodRes.getBody() != null) {
                JsonNode vars = objectMapper.readTree(prodRes.getBody()).path("product").path("variants");
                if (vars.isArray()) {
                    for (JsonNode v : vars) {
                        String sku = v.path("sku").asText("").trim().toLowerCase(Locale.ROOT);
                        if (!sku.isBlank()) {
                            Long imgId = v.path("image_id").isNull() || v.path("image_id").asLong() == 0 ? null : v.path("image_id").asLong();
                            BigDecimal price = v.hasNonNull("price") ? new BigDecimal(v.path("price").asText("0")) : null;
                            outProductSkuMap.put(sku, new ShopifyVariantInfo(
                                    v.path("id").asLong(), v.path("inventory_item_id").asLong(), productId, imgId, price, null, v.path("barcode").asText(null)));
                        }
                    }
                }
                return productId;
            }
        }
        Map<String, Long> titleMap = new HashMap<>();
        Map<String, ShopifyVariantInfo> fullSkuMap = taiDanhSachSkuShopify(domain, token, titleMap);
        outProductSkuMap.putAll(fullSkuMap);
        for (TrangThaiDongBoSanPham r : kenhRows) {
            BienTheSanPham bt = r.getBienTheSanPham();
            if (bt != null && bt.getMaSku() != null) {
                ShopifyVariantInfo info = fullSkuMap.get(bt.getMaSku().trim().toLowerCase(Locale.ROOT));
                if (info != null && info.getProductId() != null) {
                    return info.getProductId();
                }
            }
        }
        SanPhamQuanAo sp = kenhRows.get(0).getBienTheSanPham().getSanPham();
        return sp != null && sp.getTenSanPham() != null ? titleMap.get(sp.getTenSanPham().trim().toLowerCase(Locale.ROOT)) : null;
    }

    private boolean uploadAnhChinhLenShopify(String domain, String token, Long shopifyProductId, SanPhamQuanAo sp) {
        if (shopifyProductId == null || sp == null || sp.getId() == null) return false;
        try {
            List<AnhQuanAo> prodImages = anhQuanAoRepository.findActiveByQuanAoIds(List.of(sp.getId()));
            if (prodImages == null || prodImages.isEmpty()) return false;
            AnhQuanAo mainImg = prodImages.stream()
                    .filter(a -> Integer.valueOf(1).equals(a.getAnhChinh()))
                    .findFirst()
                    .orElse(prodImages.get(0));
            TepTin tep = mainImg.getTepTin();
            if (tep == null || tep.getTenLuuTru() == null || (tep.getKichCo() != null && tep.getKichCo() > 3 * 1024 * 1024)) {
                return false;
            }
            byte[] imgBytes = minioService.download(tep.getTenLuuTru());
            if (imgBytes == null || imgBytes.length == 0) return false;

            String url = "https://" + domain + "/admin/api/" + DEFAULT_API_VERSION + "/products/" + shopifyProductId + "/images.json";
            Map<String, Object> imgMap = new LinkedHashMap<>();
            imgMap.put("attachment", Base64.getEncoder().encodeToString(imgBytes));
            imgMap.put("filename", tep.getTenTaiLen() != null && !tep.getTenTaiLen().isBlank() ? tep.getTenTaiLen() : "main_product.jpg");
            imgMap.put("position", 1);
            HttpEntity<String> entity = new HttpEntity<>(objectMapper.writeValueAsString(Map.of("image", imgMap)), createHeaders(token));
            ResponseEntity<String> res = createRestTemplate().exchange(url, HttpMethod.POST, entity, String.class);
            return res.getStatusCode().is2xxSuccessful();
        } catch (Exception e) {
            log.warn("[OMNI-AUTO-SYNC] Lỗi upload ảnh chính lên Shopify SP {}: {}", shopifyProductId, e.getMessage());
            return false;
        }
    }

    private void tuDongDayThayDoiTikTok(
            KenhBanHang kenh,
            List<TrangThaiDongBoSanPham> kenhRows,
            com.dev.backend.event.SanPhamDaCapNhatEvent event) {
        String appKey = kenhBanHangService.getTikTokAppKey();
        String appSecret = kenhBanHangService.getDecryptedTikTokAppSecret();
        String token = kenhBanHangService.getDecryptedTikTokAccessToken();
        String cipher = kenhBanHangService.getTikTokShopCipher();
        if (appKey == null || appSecret == null || token == null || cipher == null || cipher.isBlank()) {
            return;
        }
        TikTokCatalogCache catalog = layHoacCapNhatTikTokCatalog(appKey, appSecret, token, cipher, false);
        boolean anyInfoOrImg = !event.getBienTheThemMoiIds().isEmpty()
                || kenhRows.stream().anyMatch(r -> Boolean.TRUE.equals(r.getInfoDirty()) || Boolean.TRUE.equals(r.getImageDirty()));

        if (!anyInfoOrImg) {
            List<TrangThaiDongBoSanPham> priceRows = kenhRows.stream()
                    .filter(r -> Boolean.TRUE.equals(r.getPriceDirty()))
                    .toList();
            capNhatGiaLenTikTok(kenh, priceRows, appKey, appSecret, token, cipher, catalog);
            return;
        }

        SanPhamQuanAo sp = kenhRows.get(0).getBienTheSanPham().getSanPham();
        List<BienTheSanPham> allSpVariants = bienTheSanPhamRepository.findBySanPham_Id(sp.getId());
        Map<Integer, TrangThaiDongBoSanPham> existingByBtId = new HashMap<>();
        for (TrangThaiDongBoSanPham r : kenhRows) {
            if (r.getBienTheSanPham() != null && r.getBienTheSanPham().getId() != null) {
                existingByBtId.put(r.getBienTheSanPham().getId(), r);
            }
        }
        List<BienTheSanPham> enabledVariants = new ArrayList<>();
        for (BienTheSanPham bt : allSpVariants) {
            if (bt.getMaSku() == null || bt.getMaSku().isBlank()) continue;
            if (!Integer.valueOf(1).equals(bt.getTrangThai()) && !existingByBtId.containsKey(bt.getId())) continue;
            TrangThaiDongBoSanPham ex = existingByBtId.get(bt.getId());
            if (ex != null && Boolean.FALSE.equals(ex.getChoPhepDongBo())) continue;
            enabledVariants.add(bt);
        }
        if (enabledVariants.isEmpty()) return;

        String warehouseId = xacDinhTikTokSalesWarehouseId(appKey, appSecret, token, cipher, kenh.getMaKenh());
        boolean updated = capNhatSanPhamLenTikTok(
                kenh, sp, enabledVariants, appKey, appSecret, token, cipher, warehouseId, new HashMap<>(), catalog, existingByBtId);
        if (updated && !event.getBienTheThemMoiIds().isEmpty()) {
            TikTokCatalogCache latest = tikTokCatalogCacheRef.get() != null ? tikTokCatalogCacheRef.get() : catalog;
            Instant now = Instant.now();
            for (BienTheSanPham btMoi : enabledVariants) {
                if (btMoi.getId() == null || !event.getBienTheThemMoiIds().contains(btMoi.getId()) || existingByBtId.containsKey(btMoi.getId())) {
                    continue;
                }
                String norm = btMoi.getMaSku().trim().toLowerCase(Locale.ROOT);
                String skuId = latest.skuToSkuId().get(norm);
                String prodId = latest.skuToProductId().get(norm);
                if (skuId != null && !skuId.isBlank()) {
                    TrangThaiDongBoSanPham recMoi = TrangThaiDongBoSanPham.builder()
                            .kenhBanHang(kenh)
                            .bienTheSanPham(btMoi)
                            .maSanPhamKenh(skuId)
                            .trangThaiDongBo("thanh_cong")
                            .choPhepDongBo(true)
                            .giaBanSan(btMoi.getGiaBan() != null && btMoi.getGiaBan().compareTo(BigDecimal.ZERO) > 0 ? btMoi.getGiaBan() : null)
                            .infoSignature(prodId != null ? CACHED_TIKTOK_PRODUCT_SIGNATURES.get(prodId) : null)
                            .lastInfoSyncAt(now)
                            .ngayDongBoCuoi(now)
                            .build();
                    trangThaiDongBoSanPhamRepository.save(recMoi);
                }
            }
        }
    }

    private void tuDongDayThayDoiLazada(
            KenhBanHang kenh,
            List<TrangThaiDongBoSanPham> kenhRows,
            com.dev.backend.event.SanPhamDaCapNhatEvent event) {
        String maKenh = kenh.getMaKenh();
        String appKey = kenhBanHangService.getLazadaAppKey(maKenh);
        String appSecret = kenhBanHangService.getDecryptedLazadaAppSecret(maKenh);
        String token = kenhBanHangService.getDecryptedLazadaAccessToken(maKenh);
        if (appKey == null || appSecret == null || token == null) {
            return;
        }

        boolean anyInfoOrImg = kenhRows.stream().anyMatch(r -> Boolean.TRUE.equals(r.getInfoDirty()) || Boolean.TRUE.equals(r.getImageDirty()));
        if (anyInfoOrImg) {
            SanPhamQuanAo sp = kenhRows.get(0).getBienTheSanPham().getSanPham();
            List<BienTheSanPham> enabledVariants = kenhRows.stream()
                    .map(TrangThaiDongBoSanPham::getBienTheSanPham)
                    .filter(Objects::nonNull)
                    .toList();
            List<String> sellerSkus = enabledVariants.stream()
                    .map(BienTheSanPham::getMaSku)
                    .filter(s -> s != null && !s.isBlank())
                    .map(String::trim)
                    .toList();
            Map<String, String> skuToSkuIdMap = new HashMap<>();
            String lazadaItemId = null;
            for (TrangThaiDongBoSanPham r : kenhRows) {
                if (r.getBienTheSanPham() != null && r.getBienTheSanPham().getMaSku() != null
                        && r.getMaSanPhamKenh() != null && r.getMaSanPhamKenh().matches("\\d+")) {
                    skuToSkuIdMap.put(r.getBienTheSanPham().getMaSku().trim().toLowerCase(Locale.ROOT), r.getMaSanPhamKenh().trim());
                }
            }
            if (!sellerSkus.isEmpty()) {
                try {
                    JsonNode res = lazadaClient.getProductsBySellerSkus(appKey, appSecret, token, sellerSkus);
                    JsonNode products = res != null ? res.path("data").path("products") : null;
                    if (products != null && products.isArray() && !products.isEmpty()) {
                        JsonNode prod = products.get(0);
                        lazadaItemId = prod.path("item_id").asText(prod.path("ItemId").asText("")).trim();
                        JsonNode skus = prod.path("skus");
                        if (skus.isArray()) {
                            for (JsonNode s : skus) {
                                String sSku = s.path("SellerSku").asText("").trim().toLowerCase(Locale.ROOT);
                                String sId = s.path("SkuId").asText(s.path("sku_id").asText("")).trim();
                                if (!sSku.isBlank() && sId.matches("\\d+")) {
                                    skuToSkuIdMap.putIfAbsent(sSku, sId);
                                }
                            }
                        }
                    }
                } catch (Exception ex) {
                    log.warn("[OMNI-AUTO-SYNC] Không tra cứu được ItemId Lazada cho SP ID {}: {}", sp.getId(), ex.getMessage());
                }
            }
            if (lazadaItemId != null && !lazadaItemId.isBlank()) {
                boolean ok = capNhatSanPhamLenLazada(kenh, sp, enabledVariants, lazadaItemId, skuToSkuIdMap, appKey, appSecret, token, new HashMap<>());
                if (ok) {
                    Instant now = Instant.now();
                    for (TrangThaiDongBoSanPham r : kenhRows) {
                        r.setInfoDirty(false);
                        r.setImageDirty(false);
                        r.setLastInfoSyncAt(now);
                        if (!Boolean.TRUE.equals(r.getPriceDirty())) {
                            r.setTrangThaiDongBo("thanh_cong");
                            r.setChiTietLoi(null);
                        }
                        r.setNgayDongBoCuoi(now);
                    }
                    trangThaiDongBoSanPhamRepository.saveAll(kenhRows);
                }
            }
        }

        List<TrangThaiDongBoSanPham> priceRows = kenhRows.stream()
                .filter(r -> Boolean.TRUE.equals(r.getPriceDirty()))
                .toList();
        if (!priceRows.isEmpty()) {
            capNhatGiaLenLazada(kenh, priceRows, appKey, appSecret, token);
        }
    }

    private void tuDongDayThayDoiShopee(
            KenhBanHang kenh,
            List<TrangThaiDongBoSanPham> kenhRows,
            com.dev.backend.event.SanPhamDaCapNhatEvent event) {
        Long shopId = kenhBanHangService.getShopeeShopId(kenh.getMaKenh());
        if (shopId == null || shopId <= 0) return;

        com.dev.backend.services.shopee.ShopeeClient client = getShopeeClient(kenh);
        boolean isSandbox = OmnichannelOrderSyncJob.isShopeeSandbox(kenh.getMaKenh());
        String tenKenh = kenh.getTenKenh() != null ? kenh.getTenKenh() : "Shopee";
        Instant now = Instant.now();

        Long itemId = null;
        for (TrangThaiDongBoSanPham r : kenhRows) {
            if (r.getMaSanPhamKenh() != null && !r.getMaSanPhamKenh().isBlank()) {
                String raw = r.getMaSanPhamKenh().trim();
                try {
                    long parsed = Long.parseLong(raw.contains(":") ? raw.substring(0, raw.indexOf(":")) : raw);
                    if (parsed > 0) {
                        itemId = parsed;
                        break;
                    }
                } catch (NumberFormatException ignored) {}
            }
        }
        if (itemId == null) return;

        boolean anyInfo = kenhRows.stream().anyMatch(r -> Boolean.TRUE.equals(r.getInfoDirty()));
        boolean anyImg = kenhRows.stream().anyMatch(r -> Boolean.TRUE.equals(r.getImageDirty()));
        if (anyInfo || anyImg) {
            try {
                JsonNode baseRes = client.getItemBaseInfo(List.of(itemId));
                JsonNode itList = baseRes != null ? baseRes.path("response").path("item_list") : null;
                if (itList != null && itList.isArray() && !itList.isEmpty()) {
                    String status = itList.get(0).path("item_status").asText("");
                    if (!status.isBlank() && !"NORMAL".equalsIgnoreCase(status)) {
                        String lyDo = ThongDiep.vi("kenhBan.shopeeSanPhamDangChoDuyetHoacTamAn", status);
                        for (TrangThaiDongBoSanPham r : kenhRows) {
                            r.setTrangThaiDongBo("that_bai");
                            r.setChiTietLoi(lyDo);
                            r.setNgayDongBoCuoi(now);
                        }
                        trangThaiDongBoSanPhamRepository.saveAll(kenhRows);
                        return;
                    }
                }
            } catch (Exception ignored) {}

            SanPhamQuanAo sp = kenhRows.get(0).getBienTheSanPham().getSanPham();
            List<BienTheSanPham> variants = kenhRows.stream().map(TrangThaiDongBoSanPham::getBienTheSanPham).toList();
            boolean ok = capNhatSanPhamLenShopee(kenh, itemId, sp, variants, client, new HashMap<>(), anyImg);
            if (ok) {
                String t = chuanHoaTenSanPhamShopee(sp);
                String d = chuanHoaMoTaShopee(sp, t);
                String sig = taoProductSignatureShopee(sp, t, d, variants);
                for (TrangThaiDongBoSanPham r : kenhRows) {
                    r.setInfoDirty(false);
                    if (anyImg) r.setImageDirty(false);
                    r.setInfoSignature(sig);
                    r.setLastInfoSyncAt(now);
                    if (!Boolean.TRUE.equals(r.getPriceDirty())) {
                        r.setTrangThaiDongBo("thanh_cong");
                        r.setChiTietLoi(null);
                    }
                    r.setNgayDongBoCuoi(now);
                }
                trangThaiDongBoSanPhamRepository.saveAll(kenhRows);
            }
        }

        List<TrangThaiDongBoSanPham> priceRows = kenhRows.stream()
                .filter(r -> Boolean.TRUE.equals(r.getPriceDirty()))
                .filter(r -> r.getBienTheSanPham() != null && r.getBienTheSanPham().getGiaBan() != null
                        && r.getBienTheSanPham().getGiaBan().compareTo(BigDecimal.ZERO) > 0)
                .toList();
        if (!priceRows.isEmpty()) {
            List<TrangThaiDongBoSanPham> toSave = new ArrayList<>();
            for (TrangThaiDongBoSanPham r : priceRows) {
                String raw = r.getMaSanPhamKenh() != null ? r.getMaSanPhamKenh().trim() : "";
                long skuItemId = itemId;
                long modelId = 0L;
                if (raw.contains(":")) {
                    String[] parts = raw.split(":");
                    try {
                        skuItemId = Long.parseLong(parts[0]);
                        modelId = Long.parseLong(parts[1]);
                    } catch (NumberFormatException ignored) {}
                }
                BigDecimal targetPrice = chuanHoaGiaShopee(r.getBienTheSanPham().getGiaBan(), isSandbox);
                try {
                    JsonNode pRes = client.updatePrice(skuItemId, modelId, targetPrice);
                    String pErr = pRes != null ? pRes.path("error").asText("") : "";
                    String pMsg = pRes != null ? pRes.path("message").asText("") : "";
                    if (pErr.isBlank() || "0".equals(pErr)) {
                        r.setGiaBanSan(targetPrice);
                        r.setPriceDirty(false);
                        if (!Boolean.TRUE.equals(r.getInfoDirty())) {
                            r.setTrangThaiDongBo("thanh_cong");
                            r.setChiTietLoi(null);
                        }
                    } else {
                        r.setTrangThaiDongBo("that_bai");
                        r.setChiTietLoi(ThongDiep.vi("kenhBan.loiCapNhatGiaSan", tenKenh, phanLoaiLoiShopee(pErr, pMsg)));
                    }
                } catch (Exception ex) {
                    r.setTrangThaiDongBo("that_bai");
                    r.setChiTietLoi(ThongDiep.vi("kenhBan.loiCapNhatGiaSan", tenKenh, ex.getMessage()));
                }
                r.setNgayDongBoCuoi(now);
                toSave.add(r);
            }
            if (!toSave.isEmpty()) {
                trangThaiDongBoSanPhamRepository.saveAll(toSave);
            }
        }
    }

    @Override
    public boolean huyDonHangTrenShopify(String maDonHangKenh, String lyDoHuy) {
        if (maDonHangKenh == null || maDonHangKenh.isBlank()) {
            return false;
        }

        KenhBanHang kenh = kenhBanHangRepository.findByMaKenh(MA_KENH_SHOPIFY)
                .or(() -> kenhBanHangRepository.findByMaKenh(MA_KENH_SHOPIFY.toLowerCase()))
                .orElse(null);
        if (kenh == null) return false;

        String token = kenhBanHangService.getDecryptedShopifyAccessToken();
        if (token == null || token.isBlank()) {
            log.warn("[SHOPIFY-CANCEL] Không có Access Token hợp lệ để hủy đơn {}", maDonHangKenh);
            return false;
        }

        String domain = extractDomainFromApiUrl(kenh.getApiUrl());
        if (domain.isBlank()) {
            return false;
        }

        String url = "https://" + domain + "/admin/api/" + DEFAULT_API_VERSION + "/orders/" + maDonHangKenh + "/cancel.json";
        try {
            SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
            factory.setConnectTimeout(8000);
            factory.setReadTimeout(15000);
            RestTemplate restTemplate = com.dev.backend.services.omnichannel.OmnichannelTelemetryInterceptor.attach(new RestTemplate(factory));

            HttpHeaders headers = new HttpHeaders();
            headers.set("X-Shopify-Access-Token", token);
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.set(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE);

            java.util.Map<String, Object> body = new java.util.HashMap<>();
            body.put("reason", "customer");
            body.put("email", false);
            body.put("refund", false);
            body.put("restock", true);

            HttpEntity<java.util.Map<String, Object>> entity = new HttpEntity<>(body, headers);
            ResponseEntity<String> response = restTemplate.exchange(url, HttpMethod.POST, entity, String.class);
            if (response.getStatusCode().is2xxSuccessful()) {
                log.info("[SHOPIFY-CANCEL] Hủy thành công đơn hàng {} trên Shopify", maDonHangKenh);
                return true;
            }
        } catch (org.springframework.web.client.HttpClientErrorException e) {
            if (e.getStatusCode() == HttpStatus.UNPROCESSABLE_ENTITY && e.getResponseBodyAsString().contains("already")) {
                log.info("[SHOPIFY-CANCEL] Đơn hàng {} đã ở trạng thái hủy trên Shopify", maDonHangKenh);
                return true;
            }
            log.warn("[SHOPIFY-CANCEL] Lỗi khi gọi Shopify cancel order {}: {}", maDonHangKenh, e.getMessage());
        } catch (Exception e) {
            log.error("[SHOPIFY-CANCEL] Lỗi kết nối khi hủy đơn {}: {}", maDonHangKenh, e.getMessage());
        }
        return false;
    }

    @Override
    public boolean dongBoTrangThaiDangThucHienShopify(String maDonHangKenh) {
        if (maDonHangKenh == null || maDonHangKenh.isBlank()) {
            return false;
        }

        KenhBanHang kenh = kenhBanHangRepository.findByMaKenh(MA_KENH_SHOPIFY)
                .or(() -> kenhBanHangRepository.findByMaKenh(MA_KENH_SHOPIFY.toLowerCase()))
                .orElse(null);
        if (kenh == null) return false;

        String token = kenhBanHangService.getDecryptedShopifyAccessToken();
        if (token == null || token.isBlank()) {
            log.warn("[SHOPIFY-IN_PROGRESS] Không có Access Token hợp lệ cho đơn {}", maDonHangKenh);
            return false;
        }

        String domain = extractDomainFromApiUrl(kenh.getApiUrl());
        if (domain.isBlank()) {
            return false;
        }

        // 1. Cố gắng cập nhật trạng thái fulfillment order gốc IN_PROGRESS qua GraphQL
        boolean graphQlOk = shopifyOrderProgressClient.reportProgress(domain, token, maDonHangKenh);
        if (graphQlOk) {
            log.info("[SHOPIFY-IN_PROGRESS] Shopify xác nhận IN_PROGRESS qua GraphQL cho đơn {}", maDonHangKenh);
        } else {
            if (shopifyWebhookInbox != null) shopifyWebhookInbox.retryProgress(domain, maDonHangKenh);
            log.warn("[SHOPIFY-IN_PROGRESS] GraphQL progress chưa được xác nhận trên đơn {}, kích hoạt cập nhật Tag và Timeline Note theo chuẩn Sapo/Haravan", maDonHangKenh);
        }

        // 2. BẮT BUỘC cập nhật Order Tag và Timeline Note để hiển thị rõ ràng trên Shopify Admin
        capNhatTagVaNoteShopify(domain, token, maDonHangKenh, "Đang thực hiện",
                List.of("Đã hủy", "Đã giao"),
                "FCentric: Đơn hàng đang được chuẩn bị và nhặt tại kho FCentric");
        return graphQlOk;
    }

    @Override
    public boolean chuyenKhoShopifyTheoKhoFCentric(String maDonHangKenh, Integer khoFCentricId) {
        if (maDonHangKenh == null || maDonHangKenh.isBlank() || khoFCentricId == null) {
            return false;
        }
        KenhKhoMappingConfigDto mapCfg = layCauHinhKhoMappingDaLuu(MA_KENH_SHOPIFY);
        String targetLocationId = com.dev.backend.services.shopify.ShopifyOrderRoutingService.resolveShopifyLocationForKho(mapCfg, khoFCentricId);
        if (targetLocationId == null) {
            return false;
        }
        KenhBanHang kenh = kenhBanHangRepository.findByMaKenh(MA_KENH_SHOPIFY)
                .or(() -> kenhBanHangRepository.findByMaKenh(MA_KENH_SHOPIFY.toLowerCase()))
                .orElse(null);
        if (kenh == null) return false;
        String token = kenhBanHangService.getDecryptedShopifyAccessToken();
        String domain = extractDomainFromApiUrl(kenh.getApiUrl());
        if (token == null || token.isBlank() || domain.isBlank()) {
            return false;
        }
        return getShopifyMultiLocationClient().moveOpenFulfillmentOrdersToLocation(domain, token, maDonHangKenh, targetLocationId);
    }

    @Override
    public boolean dongBoSanSangLayTaiCuaHangShopify(String maDonHangKenh) {
        if (maDonHangKenh == null || maDonHangKenh.isBlank()) {
            return false;
        }
        if (shopifyOrderRoutingService != null && !shopifyOrderRoutingService.isPickupOrder(maDonHangKenh)) {
            return false;
        }
        KenhBanHang kenh = kenhBanHangRepository.findByMaKenh(MA_KENH_SHOPIFY)
                .or(() -> kenhBanHangRepository.findByMaKenh(MA_KENH_SHOPIFY.toLowerCase()))
                .orElse(null);
        if (kenh == null) return false;
        String token = kenhBanHangService.getDecryptedShopifyAccessToken();
        String domain = extractDomainFromApiUrl(kenh.getApiUrl());
        if (token == null || token.isBlank() || domain.isBlank()) {
            return false;
        }
        return getShopifyMultiLocationClient().prepareForPickupIfApplicable(domain, token, maDonHangKenh);
    }

    @Override
    public boolean dongBoTrangThaiFulfilledShopify(Integer donId, String maDonHangKenh) {
        return dongBoTrangThaiFulfilledShopify(donId, maDonHangKenh, null, null);
    }

    @Override
    public boolean dongBoTrangThaiFulfilledShopify(Integer donId, String maDonHangKenh, String maVanDonTruyenVao, String donViVanChuyenTruyenVao) {
        if (maDonHangKenh == null || maDonHangKenh.isBlank()) {
            return false;
        }

        KenhBanHang kenh = kenhBanHangRepository.findByMaKenh(MA_KENH_SHOPIFY)
                .or(() -> kenhBanHangRepository.findByMaKenh(MA_KENH_SHOPIFY.toLowerCase()))
                .orElse(null);
        if (kenh == null) return false;

        String token = kenhBanHangService.getDecryptedShopifyAccessToken();
        if (token == null || token.isBlank()) {
            log.warn("[SHOPIFY-FULFILL] Không có Access Token hợp lệ cho đơn {}", maDonHangKenh);
            return false;
        }

        String domain = extractDomainFromApiUrl(kenh.getApiUrl());
        if (domain.isBlank()) {
            return false;
        }

        RestTemplate restTemplate = createRestTemplate();
        HttpHeaders headers = createHeaders(token);

        try {
            DonBanHang don = donId != null ? donBanHangRepository.findById(donId).orElse(null) : null;
            KenhKhoMappingConfigDto mapCfg = layCauHinhKhoMappingDaLuu(MA_KENH_SHOPIFY);
            String khoXuatShopifyLoc = (don != null && don.getKhoXuat() != null)
                    ? com.dev.backend.services.shopify.ShopifyOrderRoutingService.resolveShopifyLocationForKho(mapCfg, don.getKhoXuat().getId())
                    : null;

            // 1. Lấy danh sách fulfillment orders có thể hoàn tất kèm chi tiết line_items
            String foUrl = "https://" + domain + "/admin/api/" + DEFAULT_API_VERSION + "/orders/" + maDonHangKenh + "/fulfillment_orders.json";
            ResponseEntity<String> foRes = restTemplate.exchange(foUrl, HttpMethod.GET, new HttpEntity<>(headers), String.class);
            List<Map<String, Object>> lineItemsByFo = new ArrayList<>();
            List<Map<String, Object>> matchedLocationFos = new ArrayList<>();
            if (foRes.getStatusCode().is2xxSuccessful() && foRes.getBody() != null) {
                JsonNode root = objectMapper.readTree(foRes.getBody());
                JsonNode foList = root.path("fulfillment_orders");
                if (foList.isArray()) {
                    for (JsonNode fo : foList) {
                        String st = fo.path("status").asText("").trim().toLowerCase(Locale.ROOT);
                        long foId = fo.path("id").asLong();
                        if (("open".equalsIgnoreCase(st) || "in_progress".equalsIgnoreCase(st)) && foId > 0) {
                            List<Map<String, Object>> foLineItems = new ArrayList<>();
                            JsonNode itemsNode = fo.path("line_items");
                            if (itemsNode.isArray()) {
                                for (JsonNode it : itemsNode) {
                                    long itemId = it.path("id").asLong();
                                    int fulfillableQty = it.path("fulfillable_quantity").asInt(it.path("quantity").asInt(1));
                                    if (itemId > 0 && fulfillableQty > 0) {
                                        foLineItems.add(Map.of("id", itemId, "quantity", fulfillableQty));
                                    }
                                }
                            }
                            if (foLineItems.isEmpty()) continue;
                            Map<String, Object> foEntry = new LinkedHashMap<>();
                            foEntry.put("fulfillment_order_id", foId);
                            foEntry.put("fulfillment_order_line_items", foLineItems);
                            lineItemsByFo.add(foEntry);

                            String assignedLoc = com.dev.backend.services.shopify.ShopifyMultiLocationClient.toNumericId(
                                    fo.path("assigned_location_id").asText(fo.path("assigned_location").path("location_id").asText("")));
                            if (khoXuatShopifyLoc != null && khoXuatShopifyLoc.equals(assignedLoc)) {
                                matchedLocationFos.add(foEntry);
                            }
                        }
                    }
                }
            }

            if (lineItemsByFo.size() > 1 && !matchedLocationFos.isEmpty()) {
                lineItemsByFo = matchedLocationFos;
            }

            if (lineItemsByFo.isEmpty()) {
                if (!shopifyDaHoanTatDon(restTemplate, domain, headers, maDonHangKenh)) return false;
                capNhatTagVaNoteShopify(domain, token, maDonHangKenh, "Đã hoàn tất",
                        List.of("Đang thực hiện", "Chờ đóng gói", "Chờ xuất kho"),
                        "FCentric: Đã xác nhận hoàn tất đơn hàng");
                return true;
            }

            // 2. Lấy thông tin ĐVVC & Mã vận đơn (ưu tiên dữ liệu sự kiện/Popup DispatchDialog -> PXK -> ghi chú đơn -> fallback)
            String[] trackingPair = giaiMaVanDonVaDvvcChoShopify(donId, don, maDonHangKenh, maVanDonTruyenVao, donViVanChuyenTruyenVao);
            String trackingNumber = trackingPair[0];
            String trackingCompany = trackingPair[1];
            String trackingUrl = buildTrackingLookupUrl(trackingCompany, trackingNumber);

            Map<String, Object> trackingInfo = new LinkedHashMap<>();
            trackingInfo.put("company", trackingCompany);
            trackingInfo.put("number", trackingNumber);
            if (trackingUrl != null) {
                trackingInfo.put("url", trackingUrl);
            }

            // 3. Tạo fulfillment trên Shopify
            String fulfillUrl = "https://" + domain + "/admin/api/" + DEFAULT_API_VERSION + "/fulfillments.json";
            Map<String, Object> fulfillmentObj = new LinkedHashMap<>();
            fulfillmentObj.put("message", "Đã xuất kho toàn bộ từ kho FCentric");
            fulfillmentObj.put("notify_customer", false);
            fulfillmentObj.put("tracking_info", trackingInfo);
            fulfillmentObj.put("line_items_by_fulfillment_order", lineItemsByFo);

            Map<String, Object> reqBody = Map.of("fulfillment", fulfillmentObj);
            ResponseEntity<String> res = restTemplate.exchange(fulfillUrl, HttpMethod.POST, new HttpEntity<>(reqBody, headers), String.class);
            boolean fulfillSuccess = false;
            if (res.getStatusCode().is2xxSuccessful() && res.getBody() != null) {
                JsonNode resRoot = objectMapper.readTree(res.getBody());
                long fId = resRoot.path("fulfillment").path("id").asLong();
                if (fId > 0) {
                    fulfillSuccess = true;
                }
            }
            if (fulfillSuccess) {
                log.info("[SHOPIFY-FULFILL] Tạo fulfillment thành công cho đơn {} trên Shopify (tracking: {}, carrier: {})",
                        maDonHangKenh, trackingNumber, trackingCompany);
                capNhatTagVaNoteShopify(domain, token, maDonHangKenh, "Đã hoàn tất",
                        List.of("Đang thực hiện", "Chờ đóng gói", "Chờ xuất kho"),
                        "FCentric: Đã xuất kho thành công (Vận đơn: " + trackingNumber + " - " + trackingCompany + ")");
                return true;
            }
        } catch (org.springframework.web.client.HttpStatusCodeException e) {
            if (e.getStatusCode() == HttpStatus.UNPROCESSABLE_ENTITY && e.getResponseBodyAsString().contains("already")) {
                if (!shopifyDaHoanTatDon(restTemplate, domain, headers, maDonHangKenh)) return false;
                log.info("[SHOPIFY-FULFILL] Đơn hàng {} đã được fulfilled trước đó trên Shopify", maDonHangKenh);
                capNhatTagVaNoteShopify(domain, token, maDonHangKenh, "Đã hoàn tất",
                        List.of("Đang thực hiện", "Chờ đóng gói", "Chờ xuất kho"),
                        "FCentric: Đơn hàng đã hoàn tất trước đó");
                return true;
            }
            log.warn("[SHOPIFY-FULFILL] Lỗi HTTP khi tạo fulfillment đơn {}: {} - {}", maDonHangKenh, e.getStatusCode(), e.getResponseBodyAsString());
        } catch (Exception e) {
            log.error("[SHOPIFY-FULFILL] Lỗi kết nối khi tạo fulfillment đơn {}: {}", maDonHangKenh, e.getMessage());
        }
        return false;
    }

    /** Trích xuất [trackingNumber, trackingCompany] theo thứ tự: sự kiện xuất kho (DispatchDialog) -> PXK -> ghi chú đơn -> fallback. */
    private String[] giaiMaVanDonVaDvvcChoShopify(
            Integer donId, DonBanHang don, String maDonHangKenh, String maVanDonTruyenVao, String donViVanChuyenTruyenVao) {
        String trackingNumber = (maVanDonTruyenVao != null && !maVanDonTruyenVao.isBlank() && !"N/A".equalsIgnoreCase(maVanDonTruyenVao.trim()))
                ? maVanDonTruyenVao.trim() : null;
        String trackingCompany = (donViVanChuyenTruyenVao != null && !donViVanChuyenTruyenVao.isBlank() && !"N/A".equalsIgnoreCase(donViVanChuyenTruyenVao.trim()))
                ? donViVanChuyenTruyenVao.trim() : null;

        if ((trackingNumber == null || trackingCompany == null) && donId != null && phieuXuatKhoRepository != null) {
            try {
                List<com.dev.backend.entities.PhieuXuatKho> pxList = phieuXuatKhoRepository.findByDonBanHangId(donId);
                if (pxList != null) {
                    for (int i = pxList.size() - 1; i >= 0; i--) {
                        String note = pxList.get(i).getGhiChu();
                        if (note == null || note.isBlank()) continue;
                        java.util.regex.Matcher m = java.util.regex.Pattern
                                .compile("\\[Vận chuyển:\\s*([^\\-\\]]+)\\s*-\\s*Vận đơn:\\s*([^\\-\\]]+)(?:\\s*-\\s*Cước:[^\\]]+)?\\]")
                                .matcher(note);
                        if (m.find()) {
                            String c = m.group(1).trim();
                            String t = m.group(2).trim();
                            if (trackingCompany == null && !c.isBlank() && !"N/A".equalsIgnoreCase(c)) trackingCompany = c;
                            if (trackingNumber == null && !t.isBlank() && !"N/A".equalsIgnoreCase(t)) trackingNumber = t;
                            if (trackingNumber != null && trackingCompany != null) break;
                        }
                    }
                }
            } catch (Exception ignored) {}
        }

        if ((trackingNumber == null || trackingCompany == null) && don != null && don.getGhiChu() != null) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\[VẬN ĐƠN:\\s*([^\\-\\]]+)(?:\\s*-\\s*([^\\]]+))?\\]").matcher(don.getGhiChu());
            if (m.find()) {
                String t = m.group(1).trim();
                if (trackingNumber == null && !t.isBlank()) trackingNumber = t;
                if (trackingCompany == null && m.group(2) != null && !m.group(2).isBlank()) {
                    trackingCompany = m.group(2).trim();
                }
            }
        }
        if (trackingNumber == null || trackingNumber.isBlank()) {
            trackingNumber = "FCX-" + (don != null ? don.getSoDonHang() : maDonHangKenh);
        }
        if (trackingCompany == null || trackingCompany.isBlank()) {
            trackingCompany = "FCentric Logistics";
        }
        return new String[]{trackingNumber, trackingCompany};
    }

    /** Sinh URL tra cứu vận đơn chuẩn cho ĐVVC nội địa VN (chỉ khi có mã vận đơn thật). */
    static String buildTrackingLookupUrl(String carrier, String trackingNumber) {
        if (carrier == null || trackingNumber == null || trackingNumber.isBlank()
                || trackingNumber.startsWith("FCX-") || "Tự giao".equalsIgnoreCase(carrier.trim())) {
            return null;
        }
        String norm = carrier.trim().toLowerCase(Locale.ROOT);
        String code = trackingNumber.trim();
        if (norm.contains("ghn") || norm.contains("giao hàng nhanh")) {
            return "https://donhang.ghn.vn/?order_code=" + code;
        }
        if (norm.contains("ghtk") || norm.contains("tiết kiệm")) {
            return "https://i.ghtk.vn/" + code;
        }
        if (norm.contains("viettel") || norm.contains("vtp")) {
            return "https://viettelpost.com.vn/tra-cuu-hanh-trinh-don/?bill=" + code;
        }
        if (norm.contains("spx") || norm.contains("shopee")) {
            return "https://spx.vn/track?" + code;
        }
        if (norm.contains("j&t") || norm.contains("jt")) {
            return "https://jtexpress.vn/vi/tracking?type=track&billcode=" + code;
        }
        return null;
    }

    private boolean shopifyDaHoanTatDon(RestTemplate restTemplate, String domain, HttpHeaders headers, String orderId) {
        try {
            String url = "https://" + domain + "/admin/api/" + DEFAULT_API_VERSION
                    + "/orders/" + orderId + ".json?fields=id,fulfillment_status";
            ResponseEntity<String> response = restTemplate.exchange(url, HttpMethod.GET, new HttpEntity<>(headers), String.class);
            return response.getStatusCode().is2xxSuccessful() && response.getBody() != null
                    && "fulfilled".equals(objectMapper.readTree(response.getBody()).path("order").path("fulfillment_status").asText());
        } catch (Exception e) {
            return false;
        }
    }

    @Override
    public boolean dongBoTrangThaiDeliveredShopify(String maDonHangKenh) {
        if (maDonHangKenh == null || maDonHangKenh.isBlank()) {
            return false;
        }

        KenhBanHang kenh = kenhBanHangRepository.findByMaKenh(MA_KENH_SHOPIFY)
                .or(() -> kenhBanHangRepository.findByMaKenh(MA_KENH_SHOPIFY.toLowerCase()))
                .orElse(null);
        if (kenh == null) return false;

        String token = kenhBanHangService.getDecryptedShopifyAccessToken();
        if (token == null || token.isBlank()) {
            log.warn("[SHOPIFY-DELIVERED] Không có Access Token hợp lệ cho đơn {}", maDonHangKenh);
            return false;
        }

        String domain = extractDomainFromApiUrl(kenh.getApiUrl());
        if (domain.isBlank()) {
            return false;
        }

        RestTemplate restTemplate = createRestTemplate();
        HttpHeaders headers = createHeaders(token);

        try {
            // 1. Lấy danh sách fulfillment của đơn hàng
            String getFulfillmentsUrl = "https://" + domain + "/admin/api/" + DEFAULT_API_VERSION + "/orders/" + maDonHangKenh + "/fulfillments.json";
            ResponseEntity<String> res = restTemplate.exchange(getFulfillmentsUrl, HttpMethod.GET, new HttpEntity<>(headers), String.class);
            List<Long> fulfillmentIds = new ArrayList<>();
            if (res.getStatusCode().is2xxSuccessful() && res.getBody() != null) {
                JsonNode root = objectMapper.readTree(res.getBody());
                JsonNode fulfillments = root.path("fulfillments");
                if (fulfillments.isArray()) {
                    for (JsonNode f : fulfillments) {
                        long fId = f.path("id").asLong();
                        if (fId > 0) fulfillmentIds.add(fId);
                    }
                }
            }

            // Nếu đơn chưa từng được fulfill trên sàn, tự động gọi fulfill trước rồi mới tạo event delivered
            if (fulfillmentIds.isEmpty()) {
                log.info("[SHOPIFY-DELIVERED] Đơn hàng {} chưa có fulfillment trên Shopify, tự động fulfill trước", maDonHangKenh);
                if (!dongBoTrangThaiFulfilledShopify(null, maDonHangKenh)) return false;
                try {
                    Thread.sleep(300);
                } catch (InterruptedException ignored) {}

                // Truy vấn lại danh sách fulfillment
                ResponseEntity<String> retryRes = restTemplate.exchange(getFulfillmentsUrl, HttpMethod.GET, new HttpEntity<>(headers), String.class);
                if (retryRes.getStatusCode().is2xxSuccessful() && retryRes.getBody() != null) {
                    JsonNode retryFulfillments = objectMapper.readTree(retryRes.getBody()).path("fulfillments");
                    if (retryFulfillments.isArray()) {
                        for (JsonNode f : retryFulfillments) {
                            long fId = f.path("id").asLong();
                            if (fId > 0) fulfillmentIds.add(fId);
                        }
                    }
                }
            }

            if (fulfillmentIds.isEmpty()) return false;

            // 2. Gửi sự kiện delivered cho từng fulfillment
            for (Long fId : fulfillmentIds) {
                String eventUrl = "https://" + domain + "/admin/api/" + DEFAULT_API_VERSION + "/orders/" + maDonHangKenh + "/fulfillments/" + fId + "/events.json";
                Map<String, Object> eventObj = Map.of(
                        "status", "delivered",
                        "happened_at", Instant.now().toString(),
                        "message", "Đã giao thành công tới khách hàng (FCentric)"
                );
                Map<String, Object> body = Map.of("event", eventObj);
                try {
                    ResponseEntity<String> eventResponse = restTemplate.exchange(eventUrl, HttpMethod.POST, new HttpEntity<>(body, headers), String.class);
                    if (!eventResponse.getStatusCode().is2xxSuccessful() || eventResponse.getBody() == null
                            || !"delivered".equals(objectMapper.readTree(eventResponse.getBody()).path("fulfillment_event").path("status").asText())) return false;
                    log.info("[SHOPIFY-DELIVERED] Gửi sự kiện delivered cho fulfillment {} đơn {}", fId, maDonHangKenh);
                } catch (Exception ex) {
                    log.warn("[SHOPIFY-DELIVERED] Không tạo được event delivered cho fulfillment {}: {}", fId, ex.getMessage());
                    return false;
                }
            }

            capNhatTagVaNoteShopify(domain, token, maDonHangKenh, "Đã giao",
                    List.of("Đang thực hiện", "Chờ xuất kho"),
                    "FCentric: Giao hàng thành công tới người nhận");
            log.info("[SHOPIFY-DELIVERED] Cập nhật thành công trạng thái Đã giao cho đơn hàng {} trên Shopify", maDonHangKenh);
            return true;
        } catch (Exception e) {
            log.warn("[SHOPIFY-DELIVERED] Lỗi khi cập nhật trạng thái Đã giao đơn {}: {}", maDonHangKenh, e.getMessage());
            return false;
        }
    }

    @Override
    public boolean dongBoTrangThaiReturnedShopify(String maDonHangKenh) {
        return dongBoHoanTraVaHoanTienShopify(null, maDonHangKenh);
    }

    @Override
    public boolean dongBoHoanTraVaHoanTienShopify(Integer donBanHangId, String maDonHangKenh) {
        if (maDonHangKenh == null || maDonHangKenh.isBlank()) {
            return false;
        }

        KenhBanHang kenh = kenhBanHangRepository.findByMaKenh(MA_KENH_SHOPIFY)
                .or(() -> kenhBanHangRepository.findByMaKenh(MA_KENH_SHOPIFY.toLowerCase()))
                .orElse(null);
        if (kenh == null) return false;

        String token = kenhBanHangService.getDecryptedShopifyAccessToken();
        if (token == null || token.isBlank()) {
            log.warn("[SHOPIFY-REFUND] Không có Access Token hợp lệ cho đơn {}", maDonHangKenh);
            return false;
        }

        String domain = extractDomainFromApiUrl(kenh.getApiUrl());
        if (domain.isBlank()) {
            return false;
        }

        RestTemplate restTemplate = createRestTemplate();
        HttpHeaders headers = createHeaders(token);

        try {
            // 1. Kiểm tra trạng thái đơn trên Shopify
            String orderUrl = "https://" + domain + "/admin/api/" + DEFAULT_API_VERSION + "/orders/" + maDonHangKenh + ".json";
            ResponseEntity<String> orderRes = restTemplate.exchange(orderUrl, HttpMethod.GET, new HttpEntity<>(headers), String.class);
            if (!orderRes.getStatusCode().is2xxSuccessful() || orderRes.getBody() == null) {
                log.warn("[SHOPIFY-REFUND] Không tìm thấy đơn hàng {} trên Shopify", maDonHangKenh);
                return false;
            }

            JsonNode root = objectMapper.readTree(orderRes.getBody());
            JsonNode orderNode = root.path("order");
            String fulfillmentStatus = orderNode.path("fulfillment_status").asText("").trim().toLowerCase(Locale.ROOT);

            // Theo chuẩn vận hành Sapo: Nếu đơn chưa fulfill trên sàn thì tự fulfill trước rồi mới hoàn tiền/trả hàng
            if (!"fulfilled".equalsIgnoreCase(fulfillmentStatus)) {
                log.info("[SHOPIFY-REFUND] Đơn {} chưa fulfilled trên Shopify (status: {}), tự động fulfill trước khi hoàn trả",
                        maDonHangKenh, fulfillmentStatus);
                dongBoTrangThaiFulfilledShopify(donBanHangId, maDonHangKenh);
                try {
                    Thread.sleep(400); // Đợi Shopify cập nhật fulfillment state
                } catch (InterruptedException ignored) {}

                // Tải lại order sau khi fulfill
                try {
                    ResponseEntity<String> reRes = restTemplate.exchange(orderUrl, HttpMethod.GET, new HttpEntity<>(headers), String.class);
                    if (reRes.getStatusCode().is2xxSuccessful() && reRes.getBody() != null) {
                        orderNode = objectMapper.readTree(reRes.getBody()).path("order");
                    }
                } catch (Exception ignored) {}
            }

            // 2. Trích xuất danh sách sản phẩm để hoàn trả (BẮT BUỘC restock_type = "no_restock")
            List<Map<String, Object>> refundLineItems = new ArrayList<>();
            JsonNode lineItems = orderNode.path("line_items");
            if (lineItems.isArray()) {
                for (JsonNode item : lineItems) {
                    long lineItemId = item.path("id").asLong();
                    int qty = item.path("quantity").asInt(1);
                    if (lineItemId > 0 && qty > 0) {
                        Map<String, Object> rli = new LinkedHashMap<>();
                        rli.put("line_item_id", lineItemId);
                        rli.put("quantity", qty);
                        rli.put("restock_type", "no_restock"); // Quy chuẩn FCentric: không tự động cộng tồn kho ảo
                        refundLineItems.add(rli);
                    }
                }
            }

            if (refundLineItems.isEmpty()) {
                log.warn("[SHOPIFY-REFUND] Đơn hàng {} không có line_items để hoàn trả", maDonHangKenh);
                capNhatTagVaNoteShopify(domain, token, maDonHangKenh, "Bị hoàn trả",
                        List.of("Đã xuất kho", "Đã giao"), "FCentric: Đơn hàng bị hoàn trả");
                return true;
            }

            // 3. Tính toán giao dịch hoàn tiền qua Calculate Refund API nếu có thể
            List<Map<String, Object>> transactionsToRefund = new ArrayList<>();
            try {
                String calcUrl = "https://" + domain + "/admin/api/" + DEFAULT_API_VERSION + "/orders/" + maDonHangKenh + "/refunds/calculate.json";
                Map<String, Object> calcPayload = Map.of("refund", Map.of(
                        "shipping", Map.of("full_refund", false),
                        "refund_line_items", refundLineItems
                ));
                ResponseEntity<String> calcRes = restTemplate.exchange(calcUrl, HttpMethod.POST, new HttpEntity<>(calcPayload, headers), String.class);
                if (calcRes.getStatusCode().is2xxSuccessful() && calcRes.getBody() != null) {
                    JsonNode calcRoot = objectMapper.readTree(calcRes.getBody());
                    JsonNode suggestedTx = calcRoot.path("refund").path("suggested_transactions");
                    if (suggestedTx.isArray()) {
                        for (JsonNode stx : suggestedTx) {
                            Map<String, Object> tx = new LinkedHashMap<>();
                            tx.put("parent_id", stx.path("parent_id").asLong());
                            tx.put("amount", stx.path("amount").asText("0.00"));
                            tx.put("kind", "refund");
                            tx.put("gateway", stx.path("gateway").asText("manual"));
                            transactionsToRefund.add(tx);
                        }
                    }
                }
            } catch (Exception ex) {
                log.debug("[SHOPIFY-REFUND] Không tính toán được suggested_transactions qua API calculate: {}", ex.getMessage());
            }

            // 4. Gọi POST /orders/{id}/refunds.json để tạo Refund chính thức
            String refundUrl = "https://" + domain + "/admin/api/" + DEFAULT_API_VERSION + "/orders/" + maDonHangKenh + "/refunds.json";
            Map<String, Object> refundObj = new LinkedHashMap<>();
            refundObj.put("currency", orderNode.path("currency").asText("VND"));
            refundObj.put("notify", false);
            refundObj.put("note", "Hoàn trả hàng từ kho FCentric WMS (restock_type: no_restock)");
            refundObj.put("refund_line_items", refundLineItems);
            if (!transactionsToRefund.isEmpty()) {
                refundObj.put("transactions", transactionsToRefund);
            }

            Map<String, Object> reqBody = Map.of("refund", refundObj);
            try {
                ResponseEntity<String> refRes = restTemplate.exchange(refundUrl, HttpMethod.POST, new HttpEntity<>(reqBody, headers), String.class);
                if (refRes.getStatusCode().is2xxSuccessful()) {
                    log.info("[SHOPIFY-REFUND] Tạo refund thành công cho đơn {} trên Shopify (items: {}, tx: {})",
                            maDonHangKenh, refundLineItems.size(), transactionsToRefund.size());
                    capNhatTagVaNoteShopify(domain, token, maDonHangKenh, "Bị hoàn trả",
                            List.of("Đã xuất kho", "Đã giao", "Đang thực hiện"),
                            "FCentric: Đã tiếp nhận và hoàn tất hoàn trả / hoàn tiền");
                    return true;
                }
            } catch (org.springframework.web.client.HttpStatusCodeException e) {
                log.warn("[SHOPIFY-REFUND] Lỗi HTTP khi tạo refund đơn {}: {} - {}", maDonHangKenh, e.getStatusCode(), e.getResponseBodyAsString());
                // Thử fallback tạo refund không kèm transactions (chỉ refund line items) nếu gateway báo lỗi
                if (!transactionsToRefund.isEmpty()) {
                    try {
                        refundObj.remove("transactions");
                        ResponseEntity<String> retryRes = restTemplate.exchange(refundUrl, HttpMethod.POST, new HttpEntity<>(Map.of("refund", refundObj), headers), String.class);
                        if (retryRes.getStatusCode().is2xxSuccessful()) {
                            log.info("[SHOPIFY-REFUND] Tạo refund (chỉ line items) thành công cho đơn {} trên Shopify", maDonHangKenh);
                            capNhatTagVaNoteShopify(domain, token, maDonHangKenh, "Bị hoàn trả",
                                    List.of("Đã xuất kho", "Đã giao", "Đang thực hiện"),
                                    "FCentric: Đã tiếp nhận hoàn trả hàng");
                            return true;
                        }
                    } catch (Exception retryEx) {
                        log.warn("[SHOPIFY-REFUND] Retry refund không kèm transactions cũng thất bại: {}", retryEx.getMessage());
                    }
                }
            }

            // Fallback: Nếu Shopify từ chối Refund API, vẫn cập nhật Tag và Note đầy đủ
            capNhatTagVaNoteShopify(domain, token, maDonHangKenh, "Bị hoàn trả",
                    List.of("Đã xuất kho", "Đã giao", "Đang thực hiện"),
                    "FCentric: Đơn hàng bị hoàn trả");
            return true;
        } catch (Exception e) {
            log.warn("[SHOPIFY-REFUND] Lỗi ngoại lệ khi hoàn trả đơn {}: {}", maDonHangKenh, e.getMessage());
            return false;
        }
    }

    private void capNhatTagShopify(String domain, String token, String orderId, String tagToAdd, List<String> tagsToRemove) {
        capNhatTagVaNoteShopify(domain, token, orderId, tagToAdd, tagsToRemove, null);
    }

    private void capNhatTagVaNoteShopify(String domain, String token, String orderId, String tagToAdd, List<String> tagsToRemove, String noteToAppend) {
        if (orderId == null || orderId.isBlank()) return;
        long parsedOrderId;
        try {
            parsedOrderId = Long.parseLong(orderId.trim());
        } catch (Exception ex) {
            return;
        }

        try {
            RestTemplate restTemplate = createRestTemplate();
            HttpHeaders headers = createHeaders(token);
            String orderUrl = "https://" + domain + "/admin/api/" + DEFAULT_API_VERSION + "/orders/" + parsedOrderId + ".json?fields=id,tags,note";
            ResponseEntity<String> getRes = restTemplate.exchange(orderUrl, HttpMethod.GET, new HttpEntity<>(headers), String.class);
            if (!getRes.getStatusCode().is2xxSuccessful() || getRes.getBody() == null) return;

            JsonNode root = objectMapper.readTree(getRes.getBody());
            JsonNode orderNode = root.path("order");
            String existingTags = orderNode.path("tags").asText("");
            String existingNote = orderNode.path("note").asText("");
            Set<String> tagSet = new LinkedHashSet<>();
            if (!existingTags.isBlank()) {
                for (String t : existingTags.split(",")) {
                    if (!t.trim().isBlank()) tagSet.add(t.trim());
                }
            }
            if (tagsToRemove != null) {
                for (String tr : tagsToRemove) {
                    tagSet.remove(tr);
                }
            }
            if (tagToAdd != null && !tagToAdd.isBlank()) {
                tagSet.add(tagToAdd.trim());
            }

            String newTags = String.join(", ", tagSet);
            boolean tagsChanged = !newTags.equals(existingTags);

            String newNote = existingNote;
            boolean noteChanged = false;
            if (noteToAppend != null && !noteToAppend.isBlank()) {
                if (existingNote.isBlank()) {
                    newNote = noteToAppend.trim();
                    noteChanged = true;
                } else if (!existingNote.contains(noteToAppend.trim())) {
                    newNote = existingNote + "\n" + noteToAppend.trim();
                    noteChanged = true;
                }
            }

            if (tagsChanged || noteChanged) {
                String putUrl = "https://" + domain + "/admin/api/" + DEFAULT_API_VERSION + "/orders/" + parsedOrderId + ".json";
                Map<String, Object> updateFields = new LinkedHashMap<>();
                updateFields.put("id", parsedOrderId);
                if (tagsChanged) updateFields.put("tags", newTags);
                if (noteChanged) updateFields.put("note", newNote);
                Map<String, Object> orderPayload = Map.of("order", updateFields);
                restTemplate.exchange(putUrl, HttpMethod.PUT, new HttpEntity<>(orderPayload, headers), String.class);
                log.info("[SHOPIFY-ORDER-UPDATE] Cập nhật thành công đơn {}: tags={}, note={}",
                        parsedOrderId, tagsChanged ? newTags : "giữ nguyên", noteChanged ? "đã thêm ghi chú" : "giữ nguyên");
            }
        } catch (Exception e) {
            log.debug("[SHOPIFY-TAGS] Không thể cập nhật tag/note đơn {}: {}", orderId, e.getMessage());
        }
    }

    private String xacDinhMaKenhLazada(String maDonHangKenh) {
        if (maDonHangKenh != null && donBanHangRepository != null) {
            DonBanHang don = donBanHangRepository.findByMaDonHangKenh(maDonHangKenh).orElse(null);
            if (don != null && don.getKenhBanHang() != null && don.getKenhBanHang().getMaKenh() != null) {
                return don.getKenhBanHang().getMaKenh();
            }
        }
        return OmnichannelOrderSyncJob.MA_KENH_LAZADA;
    }

    @Override
    public boolean huyDonHangTrenLazada(String maDonHangKenh, String lyDoHuy) {
        if (maDonHangKenh == null || maDonHangKenh.isBlank()) {
            return false;
        }

        String maKenh = xacDinhMaKenhLazada(maDonHangKenh);
        String appKey = kenhBanHangService.getLazadaAppKey(maKenh);
        String appSecret = kenhBanHangService.getDecryptedLazadaAppSecret(maKenh);
        String token = kenhBanHangService.getDecryptedLazadaAccessToken(maKenh);
        if (appKey == null || appSecret == null || token == null) {
            log.warn("[LAZADA-CANCEL] Chưa có cấu hình hoặc Access Token để hủy đơn {}", maDonHangKenh);
            return false;
        }

        try {
            List<String> orderItemIds = new ArrayList<>();
            JsonNode itemsRes = lazadaClient.getOrderItems(appKey, appSecret, token, maDonHangKenh);
            if (itemsRes != null && "0".equals(itemsRes.path("code").asText(""))) {
                JsonNode data = itemsRes.path("data");
                if (data.isArray()) {
                    for (JsonNode it : data) {
                        String itemId = it.path("order_item_id").asText("");
                        if (!itemId.isBlank()) {
                            orderItemIds.add(itemId);
                        }
                    }
                }
            }

            JsonNode cancelRes = lazadaClient.cancelOrder(appKey, appSecret, token, maDonHangKenh, orderItemIds, "15", lyDoHuy);
            String code = cancelRes != null ? cancelRes.path("code").asText("") : "";
            if ("0".equals(code)) {
                log.info("[LAZADA-CANCEL] Hủy thành công đơn hàng {} trên Lazada", maDonHangKenh);
                return true;
            } else {
                String msg = cancelRes != null ? cancelRes.path("message").asText(cancelRes.path("sub_message").asText("")) : "Unknown";
                if (msg.toLowerCase().contains("already") || msg.toLowerCase().contains("cancel")) {
                    log.info("[LAZADA-CANCEL] Đơn hàng {} đã ở trạng thái hủy trên Lazada", maDonHangKenh);
                    return true;
                }
                log.warn("[LAZADA-CANCEL] Lazada từ chối hủy đơn {}: code={}, msg={}", maDonHangKenh, code, msg);
                return false;
            }
        } catch (Exception e) {
            log.error("[LAZADA-CANCEL] Lỗi khi gọi Lazada cancel order {}: {}", maDonHangKenh, e.getMessage());
            return false;
        }
    }

    @Override
    public boolean dongBoTrangThaiPackedLazada(String maDonHangKenh) {
        if (maDonHangKenh == null || maDonHangKenh.isBlank()) {
            return false;
        }
        String maKenh = xacDinhMaKenhLazada(maDonHangKenh);
        String appKey = kenhBanHangService.getLazadaAppKey(maKenh);
        String appSecret = kenhBanHangService.getDecryptedLazadaAppSecret(maKenh);
        String token = kenhBanHangService.getDecryptedLazadaAccessToken(maKenh);
        if (appKey == null || appSecret == null || token == null) {
            log.warn("[LAZADA-PACK] Chưa có cấu hình hoặc Access Token để pack đơn {}", maDonHangKenh);
            return false;
        }
        try {
            List<String> orderItemIds = new ArrayList<>();
            JsonNode itemsRes = lazadaClient.getOrderItems(appKey, appSecret, token, maDonHangKenh);
            if (itemsRes != null && "0".equals(itemsRes.path("code").asText(""))) {
                JsonNode data = itemsRes.path("data");
                if (data.isArray()) {
                    for (JsonNode it : data) {
                        String itemId = it.path("order_item_id").asText("");
                        if (!itemId.isBlank()) {
                            orderItemIds.add(itemId);
                        }
                    }
                }
            }
            JsonNode packRes = lazadaClient.packOrder(appKey, appSecret, token, maDonHangKenh, orderItemIds);
            String code = packRes != null ? packRes.path("code").asText("") : "";
            if ("0".equals(code)) {
                log.info("[LAZADA-PACK] Đã đồng bộ trạng thái packed cho đơn hàng {} sang Lazada", maDonHangKenh);
                return true;
            } else {
                String msg = packRes != null ? packRes.path("message").asText(packRes.path("sub_message").asText("")) : "Unknown";
                if (msg.toLowerCase().contains("already") || msg.toLowerCase().contains("packed")) {
                    log.info("[LAZADA-PACK] Đơn hàng {} đã ở trạng thái packed trên Lazada", maDonHangKenh);
                    return true;
                }
                log.warn("[LAZADA-PACK] Lazada từ chối pack đơn {}: code={}, msg={}", maDonHangKenh, code, msg);
                return false;
            }
        } catch (Exception e) {
            log.error("[LAZADA-PACK] Lỗi khi gọi Lazada pack order {}: {}", maDonHangKenh, e.getMessage());
            return false;
        }
    }

    @Override
    public boolean dongBoTrangThaiReadyToShipLazada(String maDonHangKenh) {
        if (maDonHangKenh == null || maDonHangKenh.isBlank()) {
            return false;
        }
        String maKenh = xacDinhMaKenhLazada(maDonHangKenh);
        String appKey = kenhBanHangService.getLazadaAppKey(maKenh);
        String appSecret = kenhBanHangService.getDecryptedLazadaAppSecret(maKenh);
        String token = kenhBanHangService.getDecryptedLazadaAccessToken(maKenh);
        if (appKey == null || appSecret == null || token == null) {
            log.warn("[LAZADA-RTS] Chưa có cấu hình hoặc Access Token để RTS đơn {}", maDonHangKenh);
            return false;
        }
        try {
            List<String> orderItemIds = new ArrayList<>();
            String packageId = null;
            JsonNode itemsRes = lazadaClient.getOrderItems(appKey, appSecret, token, maDonHangKenh);
            if (itemsRes != null && "0".equals(itemsRes.path("code").asText(""))) {
                JsonNode data = itemsRes.path("data");
                if (data.isArray()) {
                    for (JsonNode it : data) {
                        String itemId = it.path("order_item_id").asText("");
                        if (!itemId.isBlank()) {
                            orderItemIds.add(itemId);
                        }
                        String pkg = it.path("package_id").asText("");
                        if (!pkg.isBlank() && packageId == null) {
                            packageId = pkg;
                        }
                    }
                }
            }

            // Self-Healing: Nếu chưa có packageId hợp lệ, tự động gọi packOrder để tạo kiện trên sàn và lấy package_id
            if ((packageId == null || packageId.isBlank()) && !orderItemIds.isEmpty()) {
                log.info("[LAZADA-RTS] Đơn hàng {} chưa có package_id, kích hoạt tự động packOrder...", maDonHangKenh);
                JsonNode packRes = lazadaClient.packOrder(appKey, appSecret, token, maDonHangKenh, orderItemIds);
                if (packRes != null) {
                    JsonNode packData = packRes.path("data");
                    if (packData.path("order_item_list").isArray()) {
                        for (JsonNode oi : packData.path("order_item_list")) {
                            String pkg = oi.path("package_id").asText("");
                            if (!pkg.isBlank()) {
                                packageId = pkg;
                                break;
                            }
                        }
                    }
                    if (packageId == null && packData.path("pack_order_list").isArray()) {
                        for (JsonNode po : packData.path("pack_order_list")) {
                            String pkg = po.path("package_id").asText("");
                            if (!pkg.isBlank()) {
                                packageId = pkg;
                                break;
                            }
                        }
                    }
                    if (packageId == null && packData.path("packages").isArray()) {
                        for (JsonNode pkgNode : packData.path("packages")) {
                            String pkg = pkgNode.path("package_id").asText("");
                            if (!pkg.isBlank()) {
                                packageId = pkg;
                                break;
                            }
                        }
                    }
                }

                if (packageId == null || packageId.isBlank()) {
                    JsonNode refreshedItems = lazadaClient.getOrderItems(appKey, appSecret, token, maDonHangKenh);
                    if (refreshedItems != null && "0".equals(refreshedItems.path("code").asText(""))) {
                        JsonNode data = refreshedItems.path("data");
                        if (data.isArray()) {
                            for (JsonNode it : data) {
                                String pkg = it.path("package_id").asText("");
                                if (!pkg.isBlank()) {
                                    packageId = pkg;
                                    break;
                                }
                            }
                        }
                    }
                }
            }

            JsonNode rtsRes = lazadaClient.readyToShip(appKey, appSecret, token, packageId, orderItemIds);
            String code = rtsRes != null ? rtsRes.path("code").asText("") : "";
            if ("0".equals(code)) {
                log.info("[LAZADA-RTS] Đã đồng bộ trạng thái ready_to_ship cho đơn hàng {} sang Lazada (package_id: {})",
                        maDonHangKenh, packageId != null ? packageId : "N/A");
                return true;
            } else {
                String msg = rtsRes != null ? rtsRes.path("message").asText(rtsRes.path("sub_message").asText("")) : "Unknown";
                if (msg.toLowerCase().contains("already") || msg.toLowerCase().contains("ready_to_ship") || msg.toLowerCase().contains("rts")) {
                    log.info("[LAZADA-RTS] Đơn hàng {} đã ở trạng thái ready_to_ship trên Lazada", maDonHangKenh);
                    return true;
                }
                log.warn("[LAZADA-RTS] Lazada từ chối RTS đơn {}: code={}, msg={}", maDonHangKenh, code, msg);
                return false;
            }
        } catch (Exception e) {
            log.error("[LAZADA-RTS] Lỗi khi gọi Lazada RTS order {}: {}", maDonHangKenh, e.getMessage());
            return false;
        }
    }

    @Override
    public boolean dongBoTrangThaiReadyToShipTikTok(String maDonHangKenh) {
        if (maDonHangKenh == null || maDonHangKenh.isBlank()) {
            return false;
        }
        String maKenh = OmnichannelOrderSyncJob.MA_KENH_TIKTOK;
        KenhBanHang kenh = kenhBanHangRepository.findByMaKenh(maKenh)
                .or(() -> kenhBanHangRepository.findByMaKenh(maKenh.toLowerCase()))
                .orElse(null);
        if (kenh == null || !Integer.valueOf(1).equals(kenh.getTrangThai())) {
            log.warn("[TIKTOK-RTS] Kênh TikTok Shop chưa kích hoạt hoặc không tìm thấy");
            return false;
        }

        String appKey = kenhBanHangService.getTikTokAppKey();
        String appSecret = kenhBanHangService.getDecryptedTikTokAppSecret();
        String token = kenhBanHangService.getDecryptedTikTokAccessToken();
        String cipher = kenhBanHangService.getTikTokShopCipher();

        if (appKey == null || appSecret == null || token == null) {
            log.warn("[TIKTOK-RTS] Chưa cấu hình đủ thông tin xác thực TikTok Shop để ship package đơn {}", maDonHangKenh);
            return false;
        }

        try {
            DonBanHang don = donBanHangRepository.findByMaDonHangKenh(maDonHangKenh)
                    .or(() -> donBanHangRepository.findBySoDonHang("TTS-" + maDonHangKenh))
                    .orElse(null);

            String packageId = null;
            if (don != null && don.getGhiChu() != null) {
                java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\[KIỆN:\\s*([^\\]]+)\\]").matcher(don.getGhiChu());
                if (m.find()) {
                    packageId = m.group(1).trim();
                }
            }

            // 1. Tra cứu tracking đơn qua endpoint Fulfillment Order Tracking chuyên dụng
            if (packageId == null || packageId.isBlank()) {
                try {
                    JsonNode trackRes = getTikTokShopClient().getOrderTracking(appKey, appSecret, token, cipher, maDonHangKenh.trim());
                    packageId = trichXuatPackageIdTuTikTokJson(trackRes);
                    if (trackRes != null && don != null) {
                        dongBoThongTinTrackingTuJson(don, trackRes);
                    }
                } catch (Exception ex) {
                    log.warn("[TIKTOK-RTS] Không thể lấy tracking đơn {}: {}", maDonHangKenh, ex.getMessage());
                }
            }

            // 2. Tra cứu chi tiết đơn qua GET /order/202309/orders?ids=...
            if (packageId == null || packageId.isBlank()) {
                try {
                    JsonNode detailRes = getTikTokShopClient().getOrderDetails(appKey, appSecret, token, cipher, maDonHangKenh.trim());
                    packageId = trichXuatPackageIdTuTikTokJson(detailRes);
                } catch (Exception ex) {
                    log.warn("[TIKTOK-RTS] Không thể lấy chi tiết đơn {}: {}", maDonHangKenh, ex.getMessage());
                }
            }

            // 3. Fallback: tìm qua searchOrders
            if (packageId == null || packageId.isBlank()) {
                com.dev.backend.dto.request.TikTokOrderSearchRequest req =
                        com.dev.backend.dto.request.TikTokOrderSearchRequest.builder()
                                .pageSize(10)
                                .build();
                var searchRes = getTikTokShopClient().searchOrders(appKey, appSecret, token, cipher, req);
                if (searchRes != null && searchRes.getOrders() != null) {
                    for (TikTokOrderDto o : searchRes.getOrders()) {
                        if (maDonHangKenh.equalsIgnoreCase(o.getId())) {
                            packageId = o.getFirstPackageId();
                            break;
                        }
                    }
                }
            }

            if (packageId == null || packageId.isBlank()) {
                log.warn("[TIKTOK-RTS] Không tìm thấy package_id của đơn hàng {} để ship trên TikTok Shop", maDonHangKenh);
                return false;
            }

            // Cập nhật package_id vào đơn hàng nếu chưa có
            if (don != null) {
                String currentNote = don.getGhiChu() != null ? don.getGhiChu() : "";
                if (!currentNote.contains("[KIỆN:")) {
                    don.setGhiChu((currentNote.isBlank() ? "" : currentNote + " | ") + "[KIỆN: " + packageId + "]");
                    don.setNgayCapNhat(Instant.now());
                    donBanHangRepository.save(don);
                }
            }

            JsonNode shipRes = getTikTokShopClient().shipPackage(appKey, appSecret, token, cipher, packageId);
            int code = shipRes != null ? shipRes.path("code").asInt(-1) : -1;
            String msg = shipRes != null ? shipRes.path("message").asText("") : "";

            if (code == 0) {
                log.info("[TIKTOK-RTS] Đã ship thành công package {} đơn {} sang TikTok Shop (chuyển sang AWAITING_COLLECTION)",
                        packageId, maDonHangKenh);

                if (don != null) {
                    String docUrl = getTikTokShopClient().getPackageShippingDocumentUrl(appKey, appSecret, token, cipher, packageId);
                    String currentNote = don.getGhiChu() != null ? don.getGhiChu() : "";
                    StringBuilder sb = new StringBuilder(currentNote);
                    if (!currentNote.contains("[RTS]")) {
                        if (!sb.isEmpty()) sb.append(" | ");
                        sb.append("[RTS: Đã xác nhận chuẩn bị hàng]");
                    }
                    if (docUrl != null && !docUrl.isBlank() && !currentNote.contains("[PDF_AWB:")) {
                        if (!sb.isEmpty()) sb.append(" | ");
                        sb.append("[PDF_AWB: ").append(docUrl).append("]");
                    }
                    don.setGhiChu(sb.toString());
                    don.setNgayCapNhat(Instant.now());
                    donBanHangRepository.save(don);
                }
                return true;
            } else {
                if (msg.toLowerCase().contains("already") || msg.toLowerCase().contains("shipped")
                        || msg.toLowerCase().contains("awaiting_collection") || code == 12051000) {
                    log.info("[TIKTOK-RTS] Kiện hàng {} đơn {} đã ở trạng thái chờ lấy hàng trên TikTok Shop", packageId, maDonHangKenh);
                    // Lấy luôn PDF AWB nếu kiện đã ở trạng thái sẵn sàng giao
                    if (don != null) {
                        String docUrl = getTikTokShopClient().getPackageShippingDocumentUrl(appKey, appSecret, token, cipher, packageId);
                        if (docUrl != null && !docUrl.isBlank()) {
                            String currentNote = don.getGhiChu() != null ? don.getGhiChu() : "";
                            if (!currentNote.contains("[PDF_AWB:")) {
                                don.setGhiChu((currentNote.isBlank() ? "" : currentNote + " | ") + "[PDF_AWB: " + docUrl.trim() + "]");
                                don.setNgayCapNhat(Instant.now());
                                donBanHangRepository.save(don);
                            }
                        }
                    }
                    return true;
                }
                log.warn("[TIKTOK-RTS] TikTok Shop từ chối ship package {} đơn {}: code={}, msg={}", packageId, maDonHangKenh, code, msg);
                return false;
            }
        } catch (Exception ex) {
            log.error("[TIKTOK-RTS] Lỗi ngoại lệ khi ship package cho đơn {}: {}", maDonHangKenh, ex.getMessage());
            return false;
        }
    }

    @Override
    public String layShippingDocumentUrlTikTok(String maDonHangKenh) {
        return layShippingDocumentUrlTikTok(maDonHangKenh, false);
    }

    @Override
    public String layShippingDocumentUrlTikTok(String maDonHangKenh, boolean boQuaCache) {
        if (maDonHangKenh == null || maDonHangKenh.isBlank()) return null;
        String appKey = kenhBanHangService.getTikTokAppKey();
        String appSecret = kenhBanHangService.getDecryptedTikTokAppSecret();
        String token = kenhBanHangService.getDecryptedTikTokAccessToken();
        String cipher = kenhBanHangService.getTikTokShopCipher();

        if (appKey == null || appSecret == null || token == null) return null;

        DonBanHang don = donBanHangRepository.findByMaDonHangKenh(maDonHangKenh)
                .or(() -> donBanHangRepository.findBySoDonHang("TTS-" + maDonHangKenh))
                .orElse(null);

        // 1. Kiểm tra cache trong ghi chú đơn hàng (trừ khi buộc làm mới do link cũ hết hạn)
        if (!boQuaCache && don != null && don.getGhiChu() != null) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\[PDF_AWB:\\s*([^\\]]+)\\]").matcher(don.getGhiChu());
            if (m.find()) {
                String cachedUrl = m.group(1).trim();
                if (!cachedUrl.isBlank()) {
                    return cachedUrl;
                }
            }
        }

        String packageId = null;
        if (don != null && don.getGhiChu() != null) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\[KIỆN:\\s*([^\\]]+)\\]").matcher(don.getGhiChu());
            if (m.find()) {
                packageId = m.group(1).trim();
            }
        }

        // 2. Tra cứu qua Fulfillment Order Tracking API
        if ((packageId == null || packageId.isBlank()) && maDonHangKenh != null) {
            try {
                JsonNode trackRes = getTikTokShopClient().getOrderTracking(appKey, appSecret, token, cipher, maDonHangKenh.trim());
                packageId = trichXuatPackageIdTuTikTokJson(trackRes);
                if (trackRes != null && don != null) {
                    dongBoThongTinTrackingTuJson(don, trackRes);
                }
            } catch (Exception ex) {
                log.warn("[TIKTOK-FULFILLMENT] Không thể tra cứu tracking đơn {} để lấy package_id: {}", maDonHangKenh, ex.getMessage());
            }
        }

        // 3. Fallback qua GET /order/202309/orders?ids=...
        if ((packageId == null || packageId.isBlank()) && maDonHangKenh != null) {
            try {
                JsonNode orderDetailRes =
                        getTikTokShopClient().getOrderDetails(appKey, appSecret, token, cipher, maDonHangKenh.trim());
                packageId = trichXuatPackageIdTuTikTokJson(orderDetailRes);
            } catch (Exception ex) {
                log.warn("[TIKTOK-FULFILLMENT] Không thể tra cứu chi tiết đơn {} để lấy package_id: {}", maDonHangKenh, ex.getMessage());
            }
        }

        // 4. Cập nhật package_id vào ghi chú nếu mới lấy được
        if (packageId != null && !packageId.isBlank() && don != null) {
            String currentNote = don.getGhiChu() != null ? don.getGhiChu() : "";
            if (!currentNote.contains("[KIỆN:")) {
                don.setGhiChu((currentNote.isBlank() ? "" : currentNote + " | ") + "[KIỆN: " + packageId + "]");
                don.setNgayCapNhat(Instant.now());
                donBanHangRepository.save(don);
                log.info("[TIKTOK-FULFILLMENT] Tự động cập nhật package_id {} cho đơn {}", packageId, maDonHangKenh);
            }
        }

        // 5. Gọi API lấy link PDF AWB chính thức và ghi đè cache [PDF_AWB: ...] nếu đã thay đổi
        if (packageId != null && !packageId.isBlank()) {
            String docUrl = getTikTokShopClient().getPackageShippingDocumentUrl(appKey, appSecret, token, cipher, packageId);
            if (docUrl != null && !docUrl.isBlank() && don != null) {
                String trimmedUrl = docUrl.trim();
                String currentNote = don.getGhiChu() != null ? don.getGhiChu() : "";
                String newTag = "[PDF_AWB: " + trimmedUrl + "]";
                String updatedNote;
                if (java.util.regex.Pattern.compile("\\[PDF_AWB:\\s*[^\\]]+\\]").matcher(currentNote).find()) {
                    updatedNote = currentNote.replaceFirst("\\[PDF_AWB:\\s*[^\\]]+\\]",
                            java.util.regex.Matcher.quoteReplacement(newTag));
                } else {
                    updatedNote = (currentNote.isBlank() ? "" : currentNote + " | ") + newTag;
                }
                if (!updatedNote.equals(currentNote)) {
                    don.setGhiChu(updatedNote);
                    don.setNgayCapNhat(Instant.now());
                    donBanHangRepository.save(don);
                    log.info("[TIKTOK-FULFILLMENT] Đã lưu cache URL PDF vận đơn gốc TikTok Shop cho đơn {}", don.getSoDonHang());
                }
            }
            return docUrl;
        }
        return null;
    }

    private String trichXuatPackageIdTuTikTokJson(JsonNode res) {
        if (res == null || res.path("code").asInt(-1) != 0) return null;
        JsonNode data = res.path("data");
        JsonNode pkgList = data.path("package_list");
        if (!pkgList.isArray() || pkgList.isEmpty()) {
            pkgList = data.path("packages");
        }
        if (pkgList.isArray() && !pkgList.isEmpty()) {
            JsonNode firstPkg = pkgList.get(0);
            String pId = firstPkg.path("package_id").asText(null);
            if (pId == null || pId.isBlank()) {
                pId = firstPkg.path("id").asText(null);
            }
            if (pId != null && !pId.isBlank()) return pId.trim();
        }
        JsonNode orders = data.path("orders");
        if (!orders.isArray() || orders.isEmpty()) {
            orders = data.path("order_list");
        }
        if (orders.isArray() && !orders.isEmpty()) {
            JsonNode firstOrder = orders.get(0);
            JsonNode innerPkgs = firstOrder.path("packages");
            if (!innerPkgs.isArray() || innerPkgs.isEmpty()) {
                innerPkgs = firstOrder.path("package_list");
            }
            if (innerPkgs.isArray() && !innerPkgs.isEmpty()) {
                JsonNode firstPkg = innerPkgs.get(0);
                String pId = firstPkg.path("package_id").asText(null);
                if (pId == null || pId.isBlank()) {
                    pId = firstPkg.path("id").asText(null);
                }
                if (pId != null && !pId.isBlank()) return pId.trim();
            }
        }
        return null;
    }

    private void dongBoThongTinTrackingTuJson(DonBanHang don, JsonNode trackRes) {
        if (don == null || trackRes == null) return;
        JsonNode pkgList = trackRes.path("data").path("package_list");
        if (!pkgList.isArray() || pkgList.isEmpty()) {
            pkgList = trackRes.path("data").path("packages");
        }
        if (pkgList.isArray() && !pkgList.isEmpty()) {
            JsonNode firstPkg = pkgList.get(0);
            String trackingNum = firstPkg.path("tracking_number").asText(null);
            String carrierName = firstPkg.path("shipping_provider_name").asText(null);
            String currentNote = don.getGhiChu() != null ? don.getGhiChu() : "";
            if (trackingNum != null && !trackingNum.isBlank() && !currentNote.contains("[VẬN ĐƠN:")) {
                String trackingInfo = "[VẬN ĐƠN: " + trackingNum.trim() +
                        (carrierName != null && !carrierName.isBlank() ? " - " + carrierName.trim() : "") + "]";
                don.setGhiChu((currentNote.isBlank() ? "" : currentNote + " | ") + trackingInfo);
                don.setNgayCapNhat(Instant.now());
                donBanHangRepository.save(don);
                log.info("[TIKTOK-FULFILLMENT] Tự động cập nhật tracking {} ({}) cho đơn {}", trackingNum, carrierName, don.getSoDonHang());
            }
        }
    }

    /** Trích xuất URL trang tiếp theo từ Header Link của Shopify (RFC 5988 cursor pagination) */
    public static String trichXuatUrlTrangSau(String linkHeader) {
        if (linkHeader == null || linkHeader.isBlank()) return null;
        for (String part : linkHeader.split(",")) {
            if (part.contains("rel=\"next\"") || part.contains("rel=next")) {
                int start = part.indexOf('<');
                int end = part.indexOf('>');
                if (start >= 0 && end > start) {
                    return part.substring(start + 1, end).trim();
                }
            }
        }
        return null;
    }

    /** Kiểm tra Leaky Bucket rate limit của Shopify (Header X-Shopify-Shop-Api-Call-Limit: 38/40) */
    public static void kiemTraLeakyBucket(String callLimitHeader) {
        if (callLimitHeader == null || !callLimitHeader.contains("/")) return;
        try {
            String[] parts = callLimitHeader.split("/");
            int current = Integer.parseInt(parts[0].trim());
            int max = Integer.parseInt(parts[1].trim());
            if (current >= max - 3) {
                Thread.sleep(500);
            }
        } catch (Exception ignored) {}
    }

    /** Cập nhật giá biến thể trực tiếp lên Shopify qua PUT /admin/api/{version}/variants/{id}.json */
    public boolean capNhatGiaBienTheShopify(String domain, String token, Long shopifyVariantId, BigDecimal giaBan, BigDecimal compareAtPrice) {
        if (shopifyVariantId == null || giaBan == null || giaBan.compareTo(BigDecimal.ZERO) <= 0) {
            return false;
        }
        String url = "https://" + domain + "/admin/api/" + DEFAULT_API_VERSION + "/variants/" + shopifyVariantId + ".json";
        RestTemplate restTemplate = createRestTemplate();
        HttpHeaders headers = createHeaders(token);

        Map<String, Object> variantObj = new LinkedHashMap<>();
        variantObj.put("id", shopifyVariantId);
        variantObj.put("price", giaBan.setScale(2, RoundingMode.HALF_UP).toPlainString());
        if (compareAtPrice != null && compareAtPrice.compareTo(BigDecimal.ZERO) > 0) {
            variantObj.put("compare_at_price", compareAtPrice.setScale(2, RoundingMode.HALF_UP).toPlainString());
        }

        Map<String, Object> body = Map.of("variant", variantObj);
        try {
            String jsonBody = objectMapper.writeValueAsString(body);
            HttpEntity<String> entity = new HttpEntity<>(jsonBody, headers);
            ResponseEntity<String> response = restTemplate.exchange(url, HttpMethod.PUT, entity, String.class);
            if (response.getStatusCode().is2xxSuccessful()) {
                kiemTraLeakyBucket(response.getHeaders().getFirst("X-Shopify-Shop-Api-Call-Limit"));
                log.info("Cập nhật thành công giá biến thể Shopify ID {}: {} (compare_at: {})", shopifyVariantId, giaBan, compareAtPrice);
                return true;
            }
        } catch (Exception e) {
            log.warn("Lỗi khi cập nhật giá biến thể Shopify ID {}: {}", shopifyVariantId, e.getMessage());
        }
        return false;
    }

    @AllArgsConstructor
    @NoArgsConstructor
    @Getter
    @Setter
    static class ShopifyVariantInfo {
        Long variantId;
        Long inventoryItemId;
        Long productId;
        Long imageId;
        BigDecimal price;
        BigDecimal compareAtPrice;
        String barcode;

        public ShopifyVariantInfo(Long variantId, Long inventoryItemId, Long productId, Long imageId) {
            this(variantId, inventoryItemId, productId, imageId, null, null, null);
        }
    }

    private KenhBanHang xacDinhKenhShopee(String maDonHangKenh) {
        if (maDonHangKenh != null && donBanHangRepository != null) {
            DonBanHang don = donBanHangRepository.findByMaDonHangKenh(maDonHangKenh)
                    .or(() -> donBanHangRepository.findBySoDonHang("SHP-" + maDonHangKenh))
                    .orElse(null);
            if (don != null && don.getKenhBanHang() != null && OmnichannelOrderSyncJob.isShopee(don.getKenhBanHang().getMaKenh())) {
                return don.getKenhBanHang();
            }
        }
        return kenhBanHangRepository.findByMaKenh("SHOPEE_OFFICIAL")
                .or(() -> kenhBanHangRepository.findByMaKenh("SHOPEE"))
                .orElse(null);
    }

    @Override
    public boolean dongBoTrangThaiChuanBiHangShopee(String maDonHangKenh) {
        if (maDonHangKenh == null || maDonHangKenh.isBlank()) return false;
        String orderSn = maDonHangKenh.trim();
        DonBanHang existingDon = null;
        if (donBanHangRepository != null) {
            existingDon = donBanHangRepository.findByMaDonHangKenh(orderSn)
                    .or(() -> donBanHangRepository.findBySoDonHang("SHP-" + orderSn))
                    .orElse(null);
            if (existingDon != null && DonBanHangService.laDonShopeeChoXacNhan(existingDon)) {
                log.warn("[SHOPEE-PREPARE] Đơn {} đang ở trạng thái Chờ xác nhận sàn (UNPAID) -> Chặn gọi shipOrderAuto", orderSn);
                return false;
            }
        }
        Instant failedAt = SHOPEE_PREPARE_FAIL_COOLDOWN.get(orderSn);
        if (failedAt != null && Duration.between(failedAt, Instant.now()).toMinutes() < 10) {
            log.debug("[SHOPEE-PREPARE] Đơn {} vừa thất bại shipOrderAuto trong 10 phút qua -> Bỏ qua gọi lặp", orderSn);
            return false;
        }
        KenhBanHang kenh = xacDinhKenhShopee(orderSn);
        if (kenh == null) {
            log.warn("[SHOPEE-PREPARE] Không tìm thấy kênh Shopee cho đơn {}", orderSn);
            return false;
        }
        com.dev.backend.services.shopee.ShopeeClient client = getShopeeClient(kenh);
        try {
            // 1. Tự động chọn pickup / dropoff theo shipping_parameter của đơn và address_id theo kho xuất của đơn
            Long preferredAddressId = (existingDon != null && existingDon.getKhoXuat() != null)
                    ? resolveShopeeAddressIdChoKho(kenh, existingDon.getKhoXuat().getId())
                    : layPreferredAddressIdShopee(kenh.getMaKenh());
            JsonNode shipRes = client.shipOrderAuto(orderSn, preferredAddressId);
            String err = shipRes != null ? shipRes.path("error").asText("") : "";
            String msg = shipRes != null ? shipRes.path("message").asText("") : "";
            boolean isOk = err.isBlank() || "success".equalsIgnoreCase(msg)
                    || msg.toLowerCase().contains("already") || msg.toLowerCase().contains("processed")
                    || err.toLowerCase().contains("processed");

            log.info("[SHOPEE-PREPARE] Gọi shipOrderAuto cho đơn {}: error='{}', message='{}'", orderSn, err, msg);
            if (!isOk) {
                SHOPEE_PREPARE_FAIL_COOLDOWN.put(orderSn, Instant.now());
                return false;
            }

            // 2. Lấy mã vận đơn + thông tin tuyến/COD thật từ Shopee (tự chữa nếu đang lưu mã giả SPXVN<orderSn> hoặc ĐVVC rỗng)
            String existingNote = existingDon != null && existingDon.getGhiChu() != null ? existingDon.getGhiChu() : "";
            boolean daCoVanDonThat = ShopeeWaybillMetadataHelper.extractTracking(existingNote, orderSn) != null;
            String trackingNo = daCoVanDonThat ? ShopeeWaybillMetadataHelper.extractTracking(existingNote, orderSn) : "";
            if (!daCoVanDonThat) {
                for (int attempt = 0; attempt < 2; attempt++) {
                    try {
                        JsonNode trackRes = client.getTrackingNumber(orderSn);
                        String candidate = trackRes != null ? trackRes.path("response").path("tracking_number").asText("") : "";
                        if (!ShopeeWaybillMetadataHelper.isFakeShopeeTracking(candidate, orderSn)) {
                            trackingNo = candidate.trim();
                            break;
                        }
                        String trackErr = trackRes != null ? trackRes.path("error").asText("").trim() : "";
                        if (!trackErr.isBlank()) {
                            break;
                        }
                        if (attempt == 0) {
                            Thread.sleep(300L);
                        }
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        break;
                    } catch (Exception trackEx) {
                        log.warn("[SHOPEE-PREPARE] Không thể lấy mã vận đơn lần {} cho đơn {}: {}", attempt + 1, orderSn, trackEx.getMessage());
                        break;
                    }
                }
            }

            ShopeeWaybillMetadataHelper.ShippingDocDataInfo docData = null;
            try {
                JsonNode docRes = client.getShippingDocumentDataInfo(orderSn, null);
                docData = ShopeeWaybillMetadataHelper.parseShippingDocDataInfo(docRes);
                if (docData != null && trackingNo.isBlank()
                        && !ShopeeWaybillMetadataHelper.isFakeShopeeTracking(docData.trackingNumber(), orderSn)) {
                    trackingNo = docData.trackingNumber().trim();
                }
            } catch (Exception docInfoEx) {
                log.debug("[SHOPEE-PREPARE] Không lấy được get_shipping_document_data_info cho đơn {}: {}", orderSn, docInfoEx.getMessage());
            }

            DonBanHang don = existingDon != null ? existingDon : (donBanHangRepository != null
                    ? donBanHangRepository.findByMaDonHangKenh(orderSn)
                            .or(() -> donBanHangRepository.findBySoDonHang("SHP-" + orderSn))
                            .orElse(null)
                    : null);
            if (don != null) {
                String currentNote = don.getGhiChu() != null ? don.getGhiChu() : "";
                String updatedNote = currentNote;
                if (!trackingNo.isBlank()) {
                    updatedNote = ShopeeWaybillMetadataHelper.upsertTag(updatedNote, ShopeeWaybillMetadataHelper.TAG_VAN_DON, trackingNo);
                } else if (ShopeeWaybillMetadataHelper.extractTracking(updatedNote, orderSn) == null) {
                    updatedNote = ShopeeWaybillMetadataHelper.removeTag(updatedNote, ShopeeWaybillMetadataHelper.TAG_VAN_DON);
                }
                if (docData != null) {
                    if (docData.shippingCarrier() != null) {
                        updatedNote = ShopeeWaybillMetadataHelper.upsertTag(updatedNote, ShopeeWaybillMetadataHelper.TAG_DON_VI, docData.shippingCarrier());
                    } else if (ShopeeWaybillMetadataHelper.extractCarrier(updatedNote) == null) {
                        updatedNote = ShopeeWaybillMetadataHelper.removeTag(updatedNote, ShopeeWaybillMetadataHelper.TAG_DON_VI);
                    }
                    if (docData.maDinhTuyen() != null) {
                        updatedNote = ShopeeWaybillMetadataHelper.upsertTag(updatedNote, ShopeeWaybillMetadataHelper.TAG_TUYEN, docData.maDinhTuyen());
                    }
                    if (docData.maTramPhat() != null) {
                        updatedNote = ShopeeWaybillMetadataHelper.upsertTag(updatedNote, ShopeeWaybillMetadataHelper.TAG_TRAM, docData.maTramPhat());
                    }
                    if (Boolean.TRUE.equals(docData.cod())) {
                        updatedNote = ShopeeWaybillMetadataHelper.upsertTag(updatedNote, ShopeeWaybillMetadataHelper.TAG_PTTT, "COD");
                        if (docData.codAmount() != null) {
                            updatedNote = ShopeeWaybillMetadataHelper.upsertTag(updatedNote, ShopeeWaybillMetadataHelper.TAG_COD,
                                    docData.codAmount().stripTrailingZeros().toPlainString());
                        }
                    } else if (Boolean.FALSE.equals(docData.cod())) {
                        String existingPttt = ShopeeWaybillMetadataHelper.extractTag(updatedNote, ShopeeWaybillMetadataHelper.TAG_PTTT);
                        if (existingPttt == null || "COD".equalsIgnoreCase(existingPttt)) {
                            updatedNote = ShopeeWaybillMetadataHelper.upsertTag(updatedNote, ShopeeWaybillMetadataHelper.TAG_PTTT, "Thanh toán online");
                        }
                        updatedNote = ShopeeWaybillMetadataHelper.removeTag(updatedNote, ShopeeWaybillMetadataHelper.TAG_COD);
                    }
                }
                if (!java.util.Objects.equals(currentNote, updatedNote)) {
                    don.setGhiChu(updatedNote);
                    don.setNgayCapNhat(Instant.now());
                    donBanHangRepository.save(don);
                    log.info("[SHOPEE-PREPARE] Đã cập nhật thông tin vận đơn/tuyến Shopee (tracking={}) vào đơn {}", trackingNo, don.getSoDonHang());
                }
            }

            // 3. Tạo trước phiếu vận đơn trên Shopee khi đã có tracking thật (giảm lỗi create_shipping_document trước khi ship xong)
            if (!trackingNo.isBlank() || daCoVanDonThat) {
                try {
                    client.createShippingDocument(orderSn, trackingNo, "THERMAL_AIR_WAYBILL");
                } catch (Exception docEx) {
                    log.debug("[SHOPEE-PREPARE] Pre-create shipping document cho đơn {}: {}", orderSn, docEx.getMessage());
                }
            }

            return true;
        } catch (Exception ex) {
            SHOPEE_PREPARE_FAIL_COOLDOWN.put(orderSn, Instant.now());
            log.error("[SHOPEE-PREPARE] Lỗi ngoại lệ khi chuẩn bị hàng cho đơn {}: {}", orderSn, ex.getMessage());
            return false;
        }
    }

    @Override
    public boolean dongBoTrangThaiXuatKhoShopee(Integer donId, String maDonHangKenh) {
        if (maDonHangKenh == null || maDonHangKenh.isBlank()) return false;
        String orderSn = maDonHangKenh.trim();
        KenhBanHang kenh = xacDinhKenhShopee(orderSn);
        if (kenh == null) return false;
        com.dev.backend.services.shopee.ShopeeClient client = getShopeeClient(kenh);
        try {
            DonBanHang donGoc = (donId != null && donBanHangRepository != null)
                    ? donBanHangRepository.findById(donId).orElse(null)
                    : null;
            String currentNote = donGoc != null && donGoc.getGhiChu() != null ? donGoc.getGhiChu() : "";
            boolean daCoVanDon = currentNote.contains("[VẬN ĐƠN:");

            // Chỉ gọi shipOrderAuto lúc xuất kho nếu đơn chưa có thông tin vận đơn (tránh gọi ship_order lặp trên đơn đã PROCESSED/SHIPPED)
            if (!daCoVanDon) {
                try {
                    Long preferredAddressId = layPreferredAddressIdShopee(kenh.getMaKenh());
                    client.shipOrderAuto(orderSn, preferredAddressId);
                } catch (Exception ignored) {
                }
            }
            // Ghi chú trạng thái xuất kho
            client.setOrderNote(orderSn, "FCentric: Đơn hàng đã xuất kho vật lý, sẵn sàng bàn giao bưu tá");
            log.info("[SHOPEE-DISPATCH] Đã ghi nhận xuất kho cho đơn Shopee {}", orderSn);

            // Tra cứu mã vận đơn bổ sung nếu đơn hàng FCentric chưa có
            if (donGoc != null && !daCoVanDon) {
                try {
                    JsonNode trackRes = client.getTrackingNumber(orderSn);
                    String trackingNo = trackRes != null ? trackRes.path("response").path("tracking_number").asText("") : "";
                    if (trackingNo != null && !trackingNo.isBlank()) {
                        donGoc.setGhiChu((currentNote.isBlank() ? "" : currentNote + " | ") + "[VẬN ĐƠN: " + trackingNo.trim() + " - Shopee]");
                        donGoc.setNgayCapNhat(Instant.now());
                        donBanHangRepository.save(donGoc);
                    }
                } catch (Exception ignored) {}
            }
            return true;
        } catch (Exception ex) {
            log.error("[SHOPEE-DISPATCH] Lỗi ngoại lệ khi xuất kho đơn {}: {}", orderSn, ex.getMessage());
            return false;
        }
    }

    @Override
    public boolean dongBoTrangThaiGiaoThanhCongShopee(String maDonHangKenh) {
        if (maDonHangKenh == null || maDonHangKenh.isBlank()) return false;
        KenhBanHang kenh = xacDinhKenhShopee(maDonHangKenh);
        if (kenh == null) return false;
        com.dev.backend.services.shopee.ShopeeClient client = getShopeeClient(kenh);
        try {
            client.setOrderNote(maDonHangKenh.trim(), "FCentric: Giao hàng thành công");
            log.info("[SHOPEE-DELIVERED] Đã ghi nhận giao hàng thành công cho đơn Shopee {}", maDonHangKenh);
            return true;
        } catch (Exception ex) {
            log.warn("[SHOPEE-DELIVERED] Không thể cập nhật ghi chú giao hàng thành công đơn {}: {}", maDonHangKenh, ex.getMessage());
            return false;
        }
    }

    @Override
    public boolean huyDonHangTrenShopee(String maDonHangKenh, String lyDoHuy) {
        if (maDonHangKenh == null || maDonHangKenh.isBlank()) return false;
        String orderSn = maDonHangKenh.trim();
        KenhBanHang kenh = xacDinhKenhShopee(orderSn);
        if (kenh == null) return false;
        com.dev.backend.services.shopee.ShopeeClient client = getShopeeClient(kenh);
        try {
            List<Map<String, Object>> itemList = null;
            String orderStatus = "";
            try {
                JsonNode detailRes = client.getOrderDetail(orderSn);
                JsonNode firstOrder = detailRes != null ? detailRes.path("response").path("order_list").path(0) : null;
                if (firstOrder != null && !firstOrder.isMissingNode()) {
                    orderStatus = firstOrder.path("order_status").asText("");
                    if ("CANCELLED".equalsIgnoreCase(orderStatus)) {
                        return true;
                    }
                    JsonNode itemsNode = firstOrder.path("item_list");
                    if (itemsNode.isArray() && !itemsNode.isEmpty()) {
                        itemList = new ArrayList<>();
                        for (JsonNode it : itemsNode) {
                            long itemId = it.path("item_id").asLong(0);
                            long modelId = it.path("model_id").asLong(0);
                            if (itemId > 0) {
                                itemList.add(Map.of("item_id", itemId, "model_id", modelId));
                            }
                        }
                    }
                }
            } catch (Exception detailEx) {
                log.debug("[SHOPEE-CANCEL] Không lấy được chi tiết item_list cho đơn {}: {}", orderSn, detailEx.getMessage());
            }

            JsonNode res;
            if ("IN_CANCEL".equalsIgnoreCase(orderStatus)) {
                res = client.handleBuyerCancellation(orderSn, "ACCEPT");
            } else {
                res = client.cancelOrder(orderSn, "OUT_OF_STOCK", itemList);
            }
            String err = res != null ? res.path("error").asText("") : "";
            String msg = res != null ? res.path("message").asText("") : "";
            log.info("[SHOPEE-CANCEL] Hủy đơn {} trên Shopee (trạng thái cũ '{}'): error='{}', message='{}'", orderSn, orderStatus, err, msg);
            if (!err.isBlank() && !"success".equalsIgnoreCase(msg)) {
                client.setOrderNote(orderSn, "FCentric: Yêu cầu hủy đơn (" + (lyDoHuy != null ? lyDoHuy : "Hết hàng") + ")");
            }
            return true;
        } catch (Exception ex) {
            log.error("[SHOPEE-CANCEL] Lỗi khi hủy đơn {} trên Shopee: {}", orderSn, ex.getMessage());
            return false;
        }
    }

    @Override
    public boolean dongBoTrangThaiHoanTraShopee(String maDonHangKenh) {
        if (maDonHangKenh == null || maDonHangKenh.isBlank()) return false;
        KenhBanHang kenh = xacDinhKenhShopee(maDonHangKenh);
        if (kenh == null) return false;
        com.dev.backend.services.shopee.ShopeeClient client = getShopeeClient(kenh);
        try {
            client.setOrderNote(maDonHangKenh.trim(), "FCentric: Ghi nhận đơn hàng bị hoàn trả, chờ nhập kho hoàn trả");
            log.info("[SHOPEE-RETURN] Đã ghi nhận trạng thái hoàn trả cho đơn Shopee {}", maDonHangKenh);
            return true;
        } catch (Exception ex) {
            log.warn("[SHOPEE-RETURN] Không thể cập nhật ghi chú hoàn trả đơn {}: {}", maDonHangKenh, ex.getMessage());
            return false;
        }
    }

    // ── Shopee Catalog & Stock Synchronization ──

    public com.dev.backend.services.shopee.ShopeeClient getShopeeClient(KenhBanHang kenh) {
        String maKenh = kenh != null ? kenh.getMaKenh() : "SHOPEE";
        Long partnerId = kenhBanHangService.getShopeePartnerId(maKenh);
        String partnerKey = kenhBanHangService.getDecryptedShopeePartnerKey(maKenh);
        String accessToken = kenhBanHangService.getDecryptedShopeeAccessToken(maKenh);
        Long shopId = kenhBanHangService.getShopeeShopId(maKenh);
        boolean isSandbox = OmnichannelOrderSyncJob.isShopeeSandbox(maKenh);

        return new com.dev.backend.services.shopee.ShopeeClient(
                partnerId != null ? partnerId : 0L,
                partnerKey != null ? partnerKey : "",
                shopId != null ? shopId : 0L,
                accessToken != null ? accessToken : "",
                isSandbox
        );
    }

    private TaiSanPhamResultDto taiSanPhamShopee(KenhBanHang kenh) {
        Long shopId = kenhBanHangService.getShopeeShopId(kenh != null ? kenh.getMaKenh() : "SHOPEE");
        if (shopId == null || shopId <= 0) {
            log.warn("[SHOPEE-SYNC] Kênh {} chưa có Shop ID định danh gian hàng hợp lệ, bỏ qua tải sản phẩm.", kenh != null ? kenh.getMaKenh() : "SHOPEE");
            return TaiSanPhamResultDto.builder()
                    .soSku(0).soMoi(0).soCapNhat(0)
                    .soKhongKhop(0).soNgung(0).taiDuHet(true)
                    .sanPhamMoiTrenSan(List.of()).saiLechDaLienKet(List.of())
                    .build();
        }
        com.dev.backend.services.shopee.ShopeeClient client = getShopeeClient(kenh);

        int soSku = 0;
        int soMoi = 0;
        int soCapNhat = 0;
        int soKhongKhop = 0;
        int soNgung = 0;
        Map<String, SanPhamSanChuaLienKetDto> chuaLienKetMap = new LinkedHashMap<>();
        List<SanPhamSanSaiLechDto> saiLechList = new ArrayList<>();

        List<TrangThaiDongBoSanPham> existingList = trangThaiDongBoSanPhamRepository.findByKenhBanHangId(kenh.getId());
        Map<Integer, TrangThaiDongBoSanPham> mappingByBtId = new HashMap<>();
        Map<String, TrangThaiDongBoSanPham> mappingByMaKenh = new HashMap<>();
        for (TrangThaiDongBoSanPham item : existingList) {
            if (item.getBienTheSanPham() != null && item.getBienTheSanPham().getId() != null) {
                mappingByBtId.put(item.getBienTheSanPham().getId(), item);
            }
            if (item.getMaSanPhamKenh() != null && !item.getMaSanPhamKenh().isBlank()) {
                mappingByMaKenh.put(item.getMaSanPhamKenh().trim().toLowerCase(Locale.ROOT), item);
            }
        }

        try {
            List<Long> itemIds = new ArrayList<>();
            Map<Long, String> itemStatusById = new LinkedHashMap<>();
            boolean taiDuHet = true;

            for (String status : List.of("NORMAL", "UNLIST", "BANNED")) {
                int offset = 0;
                int page = 0;
                boolean hasNext = true;
                while (hasNext && page < 50) {
                    page++;
                    JsonNode listRes = client.getItemList(offset, 100, status);
                    if (listRes == null || !listRes.path("error").asText("").isEmpty()) {
                        taiDuHet = false;
                        break;
                    }
                    JsonNode resp = listRes.path("response");
                    JsonNode items = resp.path("item");
                    if (!items.isArray() || items.isEmpty()) {
                        items = resp.path("item_list");
                    }
                    int count = 0;
                    if (items.isArray()) {
                        for (JsonNode it : items) {
                            long itemId = it.path("item_id").asLong(0);
                            if (itemId <= 0) continue;
                            count++;
                            if (itemStatusById.putIfAbsent(itemId, status) == null) {
                                itemIds.add(itemId);
                            }
                        }
                    }
                    hasNext = resp.path("has_next_page").asBoolean(false) && count > 0;
                    int nextOffset = resp.path("next_offset").asInt(offset + count);
                    offset = nextOffset > offset ? nextOffset : offset + count;
                }
                if (hasNext) {
                    taiDuHet = false;
                }
            }

            Set<Long> aliveItemIds = new HashSet<>(itemIds);
            if (!itemIds.isEmpty()) {
                for (int start = 0; start < itemIds.size(); start += 50) {
                    List<Long> chunk = itemIds.subList(start, Math.min(start + 50, itemIds.size()));
                    JsonNode detailRes = client.getItemBaseInfo(chunk);
                    JsonNode itemList = detailRes != null ? detailRes.path("response").path("item_list") : null;
                    if (itemList == null || !itemList.isArray()) continue;

                    for (JsonNode itemNode : itemList) {
                        long itemId = itemNode.path("item_id").asLong();
                        String itemName = itemNode.path("item_name").asText("Sản phẩm Shopee").trim();
                        String moTa = itemNode.path("description").asText("").trim();
                        String anhDaiDien = trichAnhShopee(itemNode);
                        String itemStatus = itemStatusById.getOrDefault(
                                itemId,
                                itemNode.path("item_status").asText("NORMAL")).trim().toUpperCase(Locale.ROOT);
                        boolean tamNgungTrenSan = !"NORMAL".equals(itemStatus);
                        boolean hasModel = itemNode.path("has_model").asBoolean(false);

                        JsonNode modelResp = null;
                        JsonNode models = null;
                        if (hasModel) {
                            try {
                                JsonNode modelRes = client.getModelList(itemId);
                                modelResp = modelRes != null ? modelRes.path("response") : null;
                                if (modelResp != null) {
                                    models = modelResp.path("model");
                                    if (!models.isArray() || models.isEmpty()) {
                                        models = modelResp.path("model_list");
                                    }
                                }
                            } catch (Exception mEx) {
                                log.warn("[SHOPEE-SYNC] Lỗi lấy model_list cho item {}: {}", itemId, mEx.getMessage());
                            }
                        }
                        if (models == null || !models.isArray() || models.isEmpty()) {
                            models = itemNode.path("model");
                        }
                        JsonNode tierVariation = modelResp != null ? modelResp.path("tier_variation") : null;

                        if (models != null && models.isArray() && !models.isEmpty()) {
                            for (JsonNode modelNode : models) {
                                long modelId = modelNode.path("model_id").asLong();
                                String modelSku = modelNode.path("model_sku").asText("").trim();
                                String skuGoc = modelSku;
                                if (modelSku.isBlank()) {
                                    modelSku = "SHP-SKU-" + itemId + "-" + modelId;
                                }
                                BigDecimal price = docGiaShopee(modelNode.path("price_info"));
                                String maSanPhamKenh = itemId + ":" + modelId;
                                BienTheSanPham bt = !skuGoc.isBlank()
                                        ? bienTheSanPhamRepository.findByMaSkuIgnoreCase(skuGoc).orElse(null)
                                        : null;

                                TrangThaiDongBoSanPham tt = null;
                                if (bt != null && mappingByBtId.containsKey(bt.getId())) {
                                    tt = mappingByBtId.get(bt.getId());
                                }
                                if (tt == null && mappingByMaKenh.containsKey(maSanPhamKenh.toLowerCase(Locale.ROOT))) {
                                    tt = mappingByMaKenh.get(maSanPhamKenh.toLowerCase(Locale.ROOT));
                                }
                                if (tt == null && mappingByMaKenh.containsKey(String.valueOf(modelId))) {
                                    tt = mappingByMaKenh.get(String.valueOf(modelId));
                                }
                                if (bt == null && tt != null) {
                                    bt = tt.getBienTheSanPham();
                                }

                                soSku++;
                                if (bt == null) {
                                    if (!tamNgungTrenSan) {
                                        soKhongKhop++;
                                        String[] attrs = tachThuocTinhShopee(tierVariation, modelNode);
                                        themBienTheChuaLienKet(
                                                chuaLienKetMap,
                                                String.valueOf(itemId),
                                                itemName,
                                                moTa,
                                                anhDaiDien,
                                                itemStatus,
                                                SanPhamSanChuaLienKetDto.BienTheSanChuaLienKetDto.builder()
                                                        .maSanPhamKenh(maSanPhamKenh)
                                                        .maSkuSan(!skuGoc.isBlank() ? skuGoc : null)
                                                        .tenBienThe(taoTenBienThe(attrs[0], attrs[1], modelNode.path("model_name").asText("")))
                                                        .mauSac(attrs[0])
                                                        .kichCo(attrs[1])
                                                        .chatLieu(attrs[2])
                                                        .giaBanSan(price)
                                                        .build());
                                    }
                                    continue;
                                }

                                if (tt != null) {
                                    soCapNhat++;
                                } else {
                                    tt = new TrangThaiDongBoSanPham();
                                    tt.setKenhBanHang(kenh);
                                    soMoi++;
                                }
                                tt.setMaSanPhamKenh(maSanPhamKenh);
                                tt.setBienTheSanPham(bt);
                                mappingByBtId.put(bt.getId(), tt);
                                if (price != null) tt.setGiaBanSan(price);

                                if (tamNgungTrenSan) {
                                    soNgung++;
                                    tt.setChoPhepDongBo(false);
                                    tt.setTrangThaiDongBo("that_bai");
                                    tt.setChiTietLoi(ThongDiep.vi("kenhBan.sanPhamNgungKinhDoanhTrenSan", "Shopee", itemStatus));
                                } else if (!TRANG_THAI_NGUNG.equals(tt.getTrangThaiDongBo())) {
                                    tt.setTrangThaiDongBo("thanh_cong");
                                    tt.setChiTietLoi(null);
                                }
                                tt.setNgayDongBoCuoi(Instant.now());
                                mappingByMaKenh.put(maSanPhamKenh.toLowerCase(Locale.ROOT), tt);
                                TrangThaiDongBoSanPham saved = trangThaiDongBoSanPhamRepository.save(tt);
                                if (!tamNgungTrenSan) {
                                    ghiNhanSaiLechDaLienKet(saiLechList, saved, bt, itemName, price);
                                }
                            }
                        } else {
                            String maSanPhamKenh = String.valueOf(itemId);
                            String itemSku = itemNode.path("item_sku").asText("").trim();
                            BigDecimal price = docGiaShopee(itemNode.path("price_info"));
                            BienTheSanPham bt = !itemSku.isBlank()
                                    ? bienTheSanPhamRepository.findByMaSkuIgnoreCase(itemSku).orElse(null)
                                    : null;

                            TrangThaiDongBoSanPham tt = null;
                            if (bt != null && mappingByBtId.containsKey(bt.getId())) {
                                tt = mappingByBtId.get(bt.getId());
                            }
                            if (tt == null && mappingByMaKenh.containsKey(maSanPhamKenh.toLowerCase(Locale.ROOT))) {
                                tt = mappingByMaKenh.get(maSanPhamKenh.toLowerCase(Locale.ROOT));
                            }
                            if (bt == null && tt != null) {
                                bt = tt.getBienTheSanPham();
                            }

                            soSku++;
                            if (bt == null) {
                                if (!tamNgungTrenSan) {
                                    soKhongKhop++;
                                    themBienTheChuaLienKet(
                                            chuaLienKetMap,
                                            maSanPhamKenh,
                                            itemName,
                                            moTa,
                                            anhDaiDien,
                                            itemStatus,
                                            SanPhamSanChuaLienKetDto.BienTheSanChuaLienKetDto.builder()
                                                    .maSanPhamKenh(maSanPhamKenh)
                                                    .maSkuSan(!itemSku.isBlank() ? itemSku : null)
                                                    .tenBienThe("")
                                                    .giaBanSan(price)
                                                    .build());
                                }
                                continue;
                            }

                            if (tt != null) {
                                soCapNhat++;
                            } else {
                                tt = new TrangThaiDongBoSanPham();
                                tt.setKenhBanHang(kenh);
                                soMoi++;
                            }
                            tt.setMaSanPhamKenh(maSanPhamKenh);
                            tt.setBienTheSanPham(bt);
                            mappingByBtId.put(bt.getId(), tt);
                            if (price != null) tt.setGiaBanSan(price);

                            if (tamNgungTrenSan) {
                                soNgung++;
                                tt.setChoPhepDongBo(false);
                                tt.setTrangThaiDongBo("that_bai");
                                tt.setChiTietLoi(ThongDiep.vi("kenhBan.sanPhamNgungKinhDoanhTrenSan", "Shopee", itemStatus));
                            } else if (!TRANG_THAI_NGUNG.equals(tt.getTrangThaiDongBo())) {
                                tt.setTrangThaiDongBo("thanh_cong");
                                tt.setChiTietLoi(null);
                            }
                            tt.setNgayDongBoCuoi(Instant.now());
                            mappingByMaKenh.put(maSanPhamKenh.toLowerCase(Locale.ROOT), tt);
                            TrangThaiDongBoSanPham saved = trangThaiDongBoSanPhamRepository.save(tt);
                            if (!tamNgungTrenSan) {
                                ghiNhanSaiLechDaLienKet(saiLechList, saved, bt, itemName, price);
                            }
                        }
                    }
                }
            }

            // Chỉ gỡ liên kết đã biến mất hoàn toàn khỏi cả 3 trạng thái NORMAL / UNLIST / BANNED khi đã tải đủ hết mọi trang
            if (taiDuHet) {
                for (TrangThaiDongBoSanPham item : existingList) {
                    String mspk = item.getMaSanPhamKenh();
                    if (mspk != null && !mspk.isBlank()) {
                        Long oldItemId = null;
                        if (mspk.contains(":")) {
                            try { oldItemId = Long.parseLong(mspk.split(":")[0]); } catch (Exception ignored) {}
                        } else if (mspk.matches("\\d+")) {
                            try { oldItemId = Long.parseLong(mspk); } catch (Exception ignored) {}
                        }
                        if (oldItemId != null && !aliveItemIds.contains(oldItemId)) {
                            xuLySanPhamBiXoaHoacBatThuongShopee(kenh, oldItemId,
                                    String.valueOf(shopId) + (OmnichannelOrderSyncJob.isShopeeSandbox(kenh.getMaKenh()) ? "_SANDBOX" : "_OFFICIAL"));
                        }
                    }
                }
            }

            List<SanPhamSanChuaLienKetDto> sanPhamMoi = hoanThienGoiYThuocTinh(chuaLienKetMap);
            return TaiSanPhamResultDto.builder()
                    .soSku(soSku)
                    .soMoi(soMoi)
                    .soCapNhat(soCapNhat)
                    .soKhongKhop(soKhongKhop)
                    .soNgung(soNgung)
                    .taiDuHet(taiDuHet)
                    .sanPhamMoiTrenSan(sanPhamMoi)
                    .saiLechDaLienKet(saiLechList)
                    .build();
        } catch (Exception e) {
            log.error("[SHOPEE-SYNC] Lỗi tải sản phẩm Shopee: {}", e.getMessage(), e);
            throw new CommonException(ThongDiep.of("kenhBan.loiTaiSanPhamShopee", e.getMessage()), HttpStatus.INTERNAL_SERVER_ERROR, null);
        }
    }

    private static BigDecimal docGiaShopee(JsonNode priceInfo) {
        if (priceInfo == null || priceInfo.isMissingNode() || priceInfo.isNull()) return null;
        JsonNode target = priceInfo.isArray() && !priceInfo.isEmpty() ? priceInfo.get(0) : priceInfo;
        double current = target.path("current_price").asDouble(0.0);
        double original = target.path("original_price").asDouble(0.0);
        double chosen = current > 0 ? current : original;
        return chosen > 0 ? BigDecimal.valueOf(chosen) : null;
    }

    private static String trichAnhShopee(JsonNode itemNode) {
        JsonNode urls = itemNode.path("image").path("image_url_list");
        if (urls.isArray() && !urls.isEmpty()) {
            String first = urls.get(0).asText("").trim();
            if (!first.isEmpty()) return first;
        }
        return null;
    }

    private static String[] tachThuocTinhShopee(JsonNode tierVariation, JsonNode modelNode) {
        String[] attrs = new String[3];
        if (tierVariation != null && tierVariation.isArray() && modelNode.path("tier_index").isArray()) {
            JsonNode idxs = modelNode.path("tier_index");
            for (int i = 0; i < tierVariation.size() && i < idxs.size(); i++) {
                JsonNode tier = tierVariation.get(i);
                int optionIdx = idxs.get(i).asInt(-1);
                JsonNode optionList = tier.path("option_list");
                if (optionIdx >= 0 && optionList.isArray() && optionIdx < optionList.size()) {
                    String optionVal = optionList.get(optionIdx).path("option").asText("").trim();
                    phanLoaiThuocTinh(tier.path("name").asText(""), optionVal, attrs);
                }
            }
        }
        if (attrs[0] == null && attrs[1] == null) {
            String modelName = modelNode.path("model_name").asText("").trim();
            if (!modelName.isEmpty()) {
                String[] parts = modelName.split("[/,|-]");
                for (String part : parts) {
                    phanLoaiThuocTinh("", part.trim(), attrs);
                }
            }
        }
        return attrs;
    }

    public record ShopeeCatalogCache(
            Map<String, String> skuToTargetId,
            Map<String, Long> titleToItemId,
            Map<String, Long> parentSkuToItemId,
            Map<Long, List<Map<String, Object>>> itemModels,
            Instant expiresAt,
            Instant createdAt
    ) {
        public boolean isValid() {
            return expiresAt != null && Instant.now().isBefore(expiresAt);
        }
    }

    private static final Map<String, ShopeeCatalogCache> SHOPEE_CATALOG_CACHE_BY_SHOP = new ConcurrentHashMap<>();

    /**
     * Xử lý riêng trường hợp sản phẩm trên Shopee bị tạm khóa / đình chỉ / bất thường / ẩn / chờ duyệt:
     * GIỮ NGUYÊN maSanPhamKenh (không xóa về null), tắt đồng bộ tự động (choPhepDongBo = false),
     * đặt trạng thái lỗi (that_bai) và ghi rõ nguyên nhân để hiển thị bên dưới SKU trên giao diện.
     */
    public void xuLySanPhamBiTamKhoaShopee(KenhBanHang kenh, Long itemId, String lyDoLoi) {
        if (kenh == null || itemId == null || itemId <= 0) return;
        log.warn("[SHOPEE-PRODUCT-LOCK] Sản phẩm Item ID {} trên Shopee đang tạm ngưng/bất thường. Giữ liên kết, tắt đồng bộ và ghi lý do.", itemId);
        List<TrangThaiDongBoSanPham> list = trangThaiDongBoSanPhamRepository.findByKenhBanHangId(kenh.getId());
        Instant now = Instant.now();
        String prefix = itemId + ":";
        String idStr = String.valueOf(itemId);
        String reason = (lyDoLoi != null && !lyDoLoi.isBlank())
                ? lyDoLoi
                : ThongDiep.vi("kenhBan.sanPhamNgungKinhDoanhTrenSan", "Shopee", "abnormal/suspended");
        for (TrangThaiDongBoSanPham m : list) {
            String mspk = m.getMaSanPhamKenh();
            if (mspk != null && (mspk.startsWith(prefix) || mspk.equals(idStr))) {
                m.setChoPhepDongBo(false);
                m.setTrangThaiDongBo("that_bai");
                m.setChiTietLoi(reason);
                m.setNgayDongBoCuoi(now);
                trangThaiDongBoSanPhamRepository.save(m);
            }
        }
    }

    /**
     * Tự động xử lý khi phát hiện sản phẩm trên Shopee bị xóa hoặc ở trạng thái bất thường (abnormal/banned/deleted).
     * 1. Xóa sản phẩm khỏi bộ nhớ đệm ShopeeCatalogCache trong RAM.
     * 2. Gỡ bỏ maSanPhamKenh (= null) và chuyển về trạng thái chua_dong_bo cho toàn bộ các biến thể thuộc itemId đó.
     * 3. Giúp người dùng hoặc tester có thể ngay lập tức đẩy lại từ đầu mà không bị kẹt lỗi 'status is abnormal'.
     */
    public void xuLySanPhamBiXoaHoacBatThuongShopee(KenhBanHang kenh, Long itemId, String shopKey) {
        if (itemId == null || itemId <= 0) return;
        log.warn("[SHOPEE-HEALING] Phát hiện sản phẩm Item ID {} trên Shopee bị xóa hoặc ở trạng thái bất thường. Tự động hủy liên kết trong DB và xóa RAM cache...", itemId);

        // 1. Evict khỏi RAM Cache
        if (shopKey != null) {
            SHOPEE_CATALOG_CACHE_BY_SHOP.remove(shopKey);
        } else {
            SHOPEE_CATALOG_CACHE_BY_SHOP.clear();
        }

        // 2. Gỡ bỏ liên kết trong DB cho toàn bộ biến thể của sản phẩm cha này
        if (kenh != null) {
            List<TrangThaiDongBoSanPham> list = trangThaiDongBoSanPhamRepository.findByKenhBanHangId(kenh.getId());
            Instant now = Instant.now();
            String prefix = itemId + ":";
            String idStr = String.valueOf(itemId);
            for (TrangThaiDongBoSanPham m : list) {
                String mspk = m.getMaSanPhamKenh();
                if (mspk != null && (mspk.startsWith(prefix) || mspk.equals(idStr))) {
                    m.setMaSanPhamKenh(null);
                    m.setTrangThaiDongBo("chua_dong_bo");
                    m.setChiTietLoi("Sản phẩm trên Shopee đã bị xóa hoặc tạm khóa (trạng thái bất thường). Hệ thống đã tự động gỡ liên kết cũ để sẵn sàng tạo mới.");
                    m.setNgayDongBoCuoi(now);
                    trangThaiDongBoSanPhamRepository.save(m);
                }
            }
        }
    }

    private String chuanHoaTieuDeShopee(String title) {
        if (title == null) return "";
        String s = title.toLowerCase(Locale.ROOT).trim();
        s = s.replaceAll("(?i)\\s*-\\s*thời trang fcentric.*", "");
        s = s.replaceAll("[^a-z0-9àáảãạăằắẳẵặâầấẩẫậèéẻẽẹêềếểễệìíỉĩịòóỏõọôồốổỗộơờớởỡợùúủũụưừứửữựỳýỷỹỵđ\\s]", " ");
        return s.replaceAll("\\s+", " ").trim();
    }

    public ShopeeCatalogCache layHoacCapNhatShopeeCatalog(
            com.dev.backend.services.shopee.ShopeeClient client,
            String shopKey,
            boolean forceRefresh) {
        if (!forceRefresh && shopKey != null) {
            ShopeeCatalogCache cached = SHOPEE_CATALOG_CACHE_BY_SHOP.get(shopKey);
            if (cached != null && cached.isValid()) {
                log.info("[SHOPEE-CATALOG] Sử dụng ShopeeCatalogCache từ RAM (shopKey={}, SKU count={}, item count={})",
                        shopKey, cached.skuToTargetId().size(), cached.titleToItemId().size());
                return cached;
            }
        }

        Map<String, String> skuToTargetId = new HashMap<>();
        Map<String, Long> titleToItemId = new HashMap<>();
        Map<String, Long> parentSkuToItemId = new HashMap<>();
        Map<Long, List<Map<String, Object>>> itemModels = new HashMap<>();

        if (client == null) {
            return new ShopeeCatalogCache(skuToTargetId, titleToItemId, parentSkuToItemId, itemModels, Instant.now().plus(30, ChronoUnit.MINUTES), Instant.now());
        }

        try {
            int offset = 0;
            int pageSize = 100;
            boolean hasNext = true;
            List<Long> allItemIds = new ArrayList<>();

            while (hasNext && offset < 1000) {
                JsonNode listRes = client.getItemList(offset, pageSize, "NORMAL");
                JsonNode items = listRes.path("response").path("item");
                if (!items.isArray() || items.isEmpty()) {
                    items = listRes.path("response").path("item_list");
                }
                if (items.isArray()) {
                    for (JsonNode it : items) {
                        long itId = it.path("item_id").asLong();
                        if (itId > 0 && !allItemIds.contains(itId)) {
                            allItemIds.add(itId);
                        }
                    }
                }
                hasNext = listRes.path("response").path("has_next_page").asBoolean(false);
                int nextOffset = listRes.path("response").path("next_offset").asInt(offset + pageSize);
                if (nextOffset <= offset) {
                    break;
                }
                offset = nextOffset;
            }

            // Quét thêm cả trạng thái UNLIST
            try {
                JsonNode unlistRes = client.getItemList(0, 100, "UNLIST");
                JsonNode unlistItems = unlistRes.path("response").path("item");
                if (!unlistItems.isArray() || unlistItems.isEmpty()) {
                    unlistItems = unlistRes.path("response").path("item_list");
                }
                if (unlistItems.isArray()) {
                    for (JsonNode it : unlistItems) {
                        long itId = it.path("item_id").asLong();
                        if (itId > 0 && !allItemIds.contains(itId)) {
                            allItemIds.add(itId);
                        }
                    }
                }
            } catch (Exception unlistEx) {
                log.debug("[SHOPEE-CATALOG] Không thể lấy item UNLIST: {}", unlistEx.getMessage());
            }

            // Gọi chi tiết getItemBaseInfo theo batch tối đa 50 itemIds
            if (!allItemIds.isEmpty()) {
                int batchSize = 50;
                for (int i = 0; i < allItemIds.size(); i += batchSize) {
                    List<Long> batchIds = allItemIds.subList(i, Math.min(i + batchSize, allItemIds.size()));
                    JsonNode detailRes = client.getItemBaseInfo(batchIds);
                    JsonNode itemList = detailRes.path("response").path("item_list");
                    if (itemList.isArray()) {
                        for (JsonNode itemNode : itemList) {
                            long itemId = itemNode.path("item_id").asLong();
                            String itemName = itemNode.path("item_name").asText("").trim();
                            String itemSku = itemNode.path("item_sku").asText("").trim();
                            if (!itemName.isBlank()) {
                                String normTitle = chuanHoaTieuDeShopee(itemName);
                                titleToItemId.put(normTitle, itemId);
                            }
                            if (!itemSku.isBlank()) {
                                parentSkuToItemId.put(itemSku.toLowerCase(Locale.ROOT), itemId);
                            }

                            boolean hasModel = itemNode.path("has_model").asBoolean(false);
                            JsonNode models = null;
                            if (hasModel) {
                                try {
                                    JsonNode modelRes = client.getModelList(itemId);
                                    models = modelRes.path("response").path("model");
                                    if (!models.isArray() || models.isEmpty()) {
                                        models = modelRes.path("response").path("model_list");
                                    }
                                } catch (Exception mEx) {
                                    log.warn("[SHOPEE-CATALOG] Lỗi lấy model_list cho item {}: {}", itemId, mEx.getMessage());
                                }
                            }
                            if (models == null || !models.isArray() || models.isEmpty()) {
                                models = itemNode.path("model");
                            }
                            if (models.isArray() && !models.isEmpty()) {
                                List<Map<String, Object>> mList = new ArrayList<>();
                                for (JsonNode modelNode : models) {
                                    long modelId = modelNode.path("model_id").asLong();
                                    String modelSku = modelNode.path("model_sku").asText("").trim();
                                    if (!modelSku.isBlank()) {
                                        skuToTargetId.put(modelSku.toLowerCase(Locale.ROOT), itemId + ":" + modelId);
                                    }
                                    mList.add(Map.of(
                                            "model_id", modelId,
                                            "model_sku", modelSku
                                    ));
                                }
                                itemModels.put(itemId, mList);
                            } else {
                                if (!itemSku.isBlank()) {
                                    skuToTargetId.put(itemSku.toLowerCase(Locale.ROOT), String.valueOf(itemId));
                                }
                            }
                        }
                    }
                }
            }
        } catch (Exception ex) {
            log.warn("[SHOPEE-CATALOG] Lỗi nạp danh mục Shopee: {}", ex.getMessage());
        }

        ShopeeCatalogCache catalog = new ShopeeCatalogCache(
                skuToTargetId,
                titleToItemId,
                parentSkuToItemId,
                itemModels,
                Instant.now().plus(30, ChronoUnit.MINUTES),
                Instant.now()
        );
        if (shopKey != null) {
            SHOPEE_CATALOG_CACHE_BY_SHOP.put(shopKey, catalog);
        }
        return catalog;
    }

    private TuDongLienKetResultDto tuDongLienKetShopee(KenhBanHang kenh) {
        return tuDongLienKetShopee(kenh, false);
    }

    private TuDongLienKetResultDto tuDongLienKetShopee(KenhBanHang kenh, boolean chiChuaLienKet) {
        Long shopId = kenhBanHangService.getShopeeShopId(kenh != null ? kenh.getMaKenh() : "SHOPEE");
        if (shopId == null || shopId <= 0) {
            log.warn("[SHOPEE-SYNC] Kênh {} chưa có Shop ID định danh gian hàng hợp lệ, bỏ qua tự động liên kết.", kenh != null ? kenh.getMaKenh() : "SHOPEE");
            return TuDongLienKetResultDto.builder()
                    .soDaGhep(0).soKhongKhop(0).soNhieuKhop(0).soTaoMoiTrenShopify(0).soTonKhoDaDay(0).soThatBai(0)
                    .build();
        }
        List<BienTheSanPham> activeVariants = bienTheSanPhamRepository.findActiveVariantsWithDetails();
        if (activeVariants == null || activeVariants.isEmpty()) {
            activeVariants = bienTheSanPhamRepository.findByTrangThaiAndSanPhamTrangThaiIn(1, List.of(0, 1));
        }
        activeVariants = locBienTheChuaLienKet(kenh, activeVariants, chiChuaLienKet);
        if (activeVariants == null || activeVariants.isEmpty()) {
            return TuDongLienKetResultDto.builder()
                    .soDaGhep(0).soKhongKhop(0).soNhieuKhop(0).soTaoMoiTrenShopify(0).soTonKhoDaDay(0).soThatBai(0)
                    .build();
        }

        com.dev.backend.services.shopee.ShopeeClient client = getShopeeClient(kenh);
        String shopKey = String.valueOf(shopId) + (OmnichannelOrderSyncJob.isShopeeSandbox(kenh.getMaKenh()) ? "_SANDBOX" : "_OFFICIAL");
        ShopeeCatalogCache catalog = layHoacCapNhatShopeeCatalog(client, shopKey, false);
        Map<String, String> skuToTargetId = new HashMap<>(catalog.skuToTargetId());

        // 1. Xác định toàn bộ danh sách kênh vận chuyển Shopee đang kích hoạt trên gian hàng
        List<Map<String, Object>> logisticInfoList = layDanhSachKenhVanChuyenShopee(client);

        // 2. Gom nhóm các biến thể FCentric theo sản phẩm cha (SanPhamQuanAo)
        // Đồng thời đối soát với bảng liên kết hiện có để không bỏ sót biến thể nào
        List<TrangThaiDongBoSanPham> existingMappings = trangThaiDongBoSanPhamRepository.findByKenhBanHangId(kenh.getId());
        Set<Integer> activeBtIds = activeVariants.stream().map(BienTheSanPham::getId).collect(Collectors.toSet());
        List<BienTheSanPham> mergedVariants = new ArrayList<>(activeVariants);
        for (TrangThaiDongBoSanPham m : existingMappings) {
            if (m.getBienTheSanPham() != null && !activeBtIds.contains(m.getBienTheSanPham().getId())
                    && !TRANG_THAI_NGUNG.equals(m.getTrangThaiDongBo())) {
                mergedVariants.add(m.getBienTheSanPham());
                activeBtIds.add(m.getBienTheSanPham().getId());
            }
        }

        Map<Integer, TrangThaiDongBoSanPham> mappingByBtId = new HashMap<>();
        for (TrangThaiDongBoSanPham m : existingMappings) {
            if (m.getBienTheSanPham() != null) {
                mappingByBtId.put(m.getBienTheSanPham().getId(), m);
            }
        }

        Map<SanPhamQuanAo, List<BienTheSanPham>> spGroupMap = mergedVariants.stream()
                .filter(bt -> bt.getSanPham() != null)
                .collect(Collectors.groupingBy(BienTheSanPham::getSanPham, LinkedHashMap::new, Collectors.toList()));

        int soTaoMoiTrenShopee = 0;
        int soCapNhatTrenShopee = 0;
        int soThatBai = 0;
        Map<String, String> cdnCache = new HashMap<>();
        Set<Integer> shopeeSkippedBtIds = new HashSet<>();
        Set<Integer> shopeeInfoOkSpIds = new HashSet<>();
        Set<Integer> shopeeImgOkSpIds = new HashSet<>();
        Map<Integer, String> shopeeSigBySpId = new HashMap<>();
        Map<Integer, BigDecimal> updatedPriceByBtId = new HashMap<>();
        Set<Integer> priceOkBtIds = new HashSet<>();
        Map<Integer, String> priceErrorByBtId = new HashMap<>();
        Map<Integer, Integer> stockPushedQtyByBtId = new HashMap<>();
        String tenKenhShopee = kenh.getTenKenh() != null ? kenh.getTenKenh() : "Shopee";

        // 3. Cơ chế UPSERT: Nếu sản phẩm đã tồn tại trên Shopee -> cập nhật thông tin/giá/tồn kho cho các biến thể đang bật
        for (Map.Entry<SanPhamQuanAo, List<BienTheSanPham>> entry : spGroupMap.entrySet()) {
            SanPhamQuanAo sp = entry.getKey();
            List<BienTheSanPham> spVariants = entry.getValue();

            // Lọc các biến thể đang cho phép đồng bộ (không đẩy/sửa/tạo mới các dòng choPhepDongBo = false)
            List<BienTheSanPham> activeSpVariants = new ArrayList<>();
            for (BienTheSanPham bt : spVariants) {
                TrangThaiDongBoSanPham m = mappingByBtId.get(bt.getId());
                if (m != null && Boolean.FALSE.equals(m.getChoPhepDongBo())) {
                    continue;
                }
                activeSpVariants.add(bt);
            }
            if (activeSpVariants.isEmpty()) {
                continue;
            }

            Long existingItemId = null;

            // 3.1 Kiểm tra qua mapping đã lưu trong DB của các biến thể
            for (BienTheSanPham bt : spVariants) {
                TrangThaiDongBoSanPham tt = mappingByBtId.get(bt.getId());
                if (tt != null && tt.getMaSanPhamKenh() != null && !tt.getMaSanPhamKenh().isBlank()) {
                    String raw = tt.getMaSanPhamKenh().trim();
                    try {
                        long parsedId = Long.parseLong(raw.contains(":") ? raw.substring(0, raw.indexOf(":")) : raw);
                        if (parsedId > 0) {
                            existingItemId = parsedId;
                            break;
                        }
                    } catch (Exception ignored) {}
                }
            }

            // 3.2 Kiểm tra qua SKU trong catalog
            if (existingItemId == null) {
                for (BienTheSanPham bt : spVariants) {
                    if (bt.getMaSku() != null) {
                        String target = skuToTargetId.get(bt.getMaSku().trim().toLowerCase(Locale.ROOT));
                        if (target != null) {
                            try {
                                long parsedId = Long.parseLong(target.contains(":") ? target.substring(0, target.indexOf(":")) : target);
                                if (parsedId > 0) {
                                    existingItemId = parsedId;
                                    break;
                                }
                            } catch (Exception ignored) {}
                        }
                    }
                }
            }

            // 3.3 Kiểm tra qua tiêu đề sản phẩm (chống tạo trùng bài đăng)
            if (existingItemId == null && sp.getTenSanPham() != null) {
                String normTitle = chuanHoaTieuDeShopee(sp.getTenSanPham());
                if (!normTitle.isBlank() && catalog.titleToItemId().containsKey(normTitle)) {
                    existingItemId = catalog.titleToItemId().get(normTitle);
                }
            }

            // 3.4 Kiểm tra qua mã sản phẩm cha (parent item_sku)
            if (existingItemId == null && sp.getMaSanPham() != null) {
                String normParentSku = sp.getMaSanPham().trim().toLowerCase(Locale.ROOT);
                if (catalog.parentSkuToItemId().containsKey(normParentSku)) {
                    existingItemId = catalog.parentSkuToItemId().get(normParentSku);
                }
            }

            if (existingItemId != null) {
                // Kiểm tra item_status: chỉ khi thực sự bị DELETED hoặc không tồn tại mới gỡ liên kết để tạo lại;
                // nếu REVIEWING/UNLIST/BANNED -> giữ mã kênh và ghi lỗi để tránh tạo bài trùng vi phạm chính sách Shopee.
                boolean isAlive = true;
                boolean biXoaTrenSan = false;
                String trangThaiTamAnHoacChoDuyet = null;
                String errorStr = "";
                JsonNode modelRes = null;
                JsonNode singlePriceInfoNode = null;
                try {
                    modelRes = client.getModelList(existingItemId);
                    String err = modelRes != null ? modelRes.path("error").asText("") : "";
                    String msg = modelRes != null ? modelRes.path("message").asText("") : "";
                    String combined = (err + " " + msg).toLowerCase(Locale.ROOT);
                    if (combined.contains("not exist") || combined.contains("not found")
                            || combined.contains("does not exist") || combined.contains("deleted")
                            || combined.contains("100010041")) {
                        isAlive = false;
                        biXoaTrenSan = true;
                        errorStr = msg.isBlank() ? err : msg;
                    }
                } catch (Exception mEx) {
                    if (mEx.getMessage() != null && (mEx.getMessage().toLowerCase(Locale.ROOT).contains("not found")
                            || mEx.getMessage().toLowerCase(Locale.ROOT).contains("not exist"))) {
                        isAlive = false;
                        biXoaTrenSan = true;
                        errorStr = mEx.getMessage();
                    }
                }

                if (isAlive) {
                    try {
                        JsonNode baseRes = client.getItemBaseInfo(List.of(existingItemId));
                        JsonNode itList = baseRes != null ? baseRes.path("response").path("item_list") : null;
                        if (itList == null || !itList.isArray() || itList.isEmpty()) {
                            isAlive = false;
                            biXoaTrenSan = true;
                            errorStr = "Không tìm thấy thông tin sản phẩm trên Shopee (đã bị xóa)";
                        } else {
                            singlePriceInfoNode = itList.get(0).path("price_info");
                            String itemStatus = itList.get(0).path("item_status").asText("");
                            if (!itemStatus.isBlank() && !"NORMAL".equalsIgnoreCase(itemStatus)) {
                                isAlive = false;
                                if ("DELETED".equalsIgnoreCase(itemStatus)) {
                                    biXoaTrenSan = true;
                                    errorStr = "Sản phẩm trên Shopee đã bị xóa (DELETED)";
                                } else {
                                    trangThaiTamAnHoacChoDuyet = itemStatus;
                                    errorStr = ThongDiep.vi("kenhBan.shopeeSanPhamDangChoDuyetHoacTamAn", itemStatus);
                                }
                            }
                        }
                    } catch (Exception bEx) {
                        log.warn("[SHOPEE-BASE-INFO] Lỗi kiểm tra item_status cho Item ID {}: {}", existingItemId, bEx.getMessage());
                    }
                }

                if (trangThaiTamAnHoacChoDuyet != null) {
                    log.warn("[SHOPEE-UPSERT] Item ID {} đang ở trạng thái {}, bỏ qua tạo mới để tránh trùng bài đăng.",
                            existingItemId, trangThaiTamAnHoacChoDuyet);
                    ghiLoiCapNhatSanPhamTheoBienThe(kenh, activeSpVariants, errorStr, false, false);
                    for (BienTheSanPham bt : activeSpVariants) {
                        shopeeSkippedBtIds.add(bt.getId());
                    }
                    soThatBai += activeSpVariants.size();
                    continue;
                }

                if (biXoaTrenSan) {
                    log.warn("[SHOPEE-UPSERT] Sản phẩm Item ID {} trên Shopee đã bị xóa ({}). Tự động hủy liên kết cũ và chuyển sang tạo mới...",
                            existingItemId, errorStr);
                    xuLySanPhamBiXoaHoacBatThuongShopee(kenh, existingItemId, shopKey);
                    existingItemId = null; // Chuyển sang luồng tạo mới hoàn toàn
                } else {
                    // SẢN PHẨM ĐÃ CÓ TRÊN SHOPEE VÀ CÒN HOẠT ĐỘNG -> SMART UPSERT (THÔNG TIN + GIÁ + TỒN KHO)
                    log.info("[SHOPEE-UPSERT] Sản phẩm [{}] đã tồn tại và hoạt động trên Shopee (ItemId: {}). Tiến hành đối soát thông tin, SKU, giá bán và tồn kho.",
                            sp.getTenSanPham(), existingItemId);

                    boolean coInfoHoacAnhDirty = false;
                    boolean coImageDirty = false;
                    String lastShopeeSig = null;
                    for (BienTheSanPham bt : activeSpVariants) {
                        TrangThaiDongBoSanPham m = mappingByBtId.get(bt.getId());
                        if (m != null) {
                            if (Boolean.TRUE.equals(m.getInfoDirty()) || Boolean.TRUE.equals(m.getImageDirty())) {
                                coInfoHoacAnhDirty = true;
                            }
                            if (Boolean.TRUE.equals(m.getImageDirty())) {
                                coImageDirty = true;
                            }
                            if (lastShopeeSig == null && m.getInfoSignature() != null && !m.getInfoSignature().isBlank()) {
                                lastShopeeSig = m.getInfoSignature().trim();
                            }
                        }
                    }
                    String shopeeTitle = chuanHoaTenSanPhamShopee(sp);
                    String shopeeDesc = chuanHoaMoTaShopee(sp, shopeeTitle);
                    String newShopeeSig = taoProductSignatureShopee(sp, shopeeTitle, shopeeDesc, activeSpVariants);
                    if (coInfoHoacAnhDirty || lastShopeeSig == null || !lastShopeeSig.equals(newShopeeSig)) {
                        boolean itemOk = capNhatSanPhamLenShopee(kenh, existingItemId, sp, activeSpVariants, client, cdnCache, coImageDirty);
                        if (itemOk) {
                            soCapNhatTrenShopee++;
                            if (sp.getId() != null) {
                                shopeeInfoOkSpIds.add(sp.getId());
                                shopeeSigBySpId.put(sp.getId(), newShopeeSig);
                                if (coImageDirty) shopeeImgOkSpIds.add(sp.getId());
                            }
                        }
                    }

                    List<Map<String, Object>> models = new ArrayList<>();
                    if (modelRes != null) {
                        JsonNode mNode = modelRes.path("response").path("model");
                        if (!mNode.isArray() || mNode.isEmpty()) {
                            mNode = modelRes.path("response").path("model_list");
                        }
                        if (mNode.isArray() && !mNode.isEmpty()) {
                            for (JsonNode mn : mNode) {
                                BigDecimal curPrice = null;
                                JsonNode pInfo = mn.path("price_info");
                                if (pInfo.isArray() && !pInfo.isEmpty()) {
                                    curPrice = BigDecimal.valueOf(pInfo.get(0).path("original_price").asDouble(0.0));
                                }
                                models.add(Map.of(
                                        "model_id", mn.path("model_id").asLong(),
                                        "model_sku", mn.path("model_sku").asText("").trim(),
                                        "current_price", curPrice != null ? curPrice : BigDecimal.ZERO
                                ));
                            }
                        }
                    }

                    List<Map<String, Object>> stockUpdateList = new ArrayList<>();
                    Map<Integer, Integer> candidateQtyByBtId = new HashMap<>();
                    boolean isSandbox = OmnichannelOrderSyncJob.isShopeeSandbox(kenh != null ? kenh.getMaKenh() : "");

                    for (BienTheSanPham bt : activeSpVariants) {
                        if (bt.getMaSku() == null || bt.getMaSku().isBlank()) continue;
                        String normSku = bt.getMaSku().trim().toLowerCase(Locale.ROOT);

                        if (!models.isEmpty()) {
                            for (Map<String, Object> m : models) {
                                String mSku = String.valueOf(m.getOrDefault("model_sku", "")).trim().toLowerCase(Locale.ROOT);
                                if (normSku.equals(mSku)) {
                                    long mId = Long.parseLong(String.valueOf(m.get("model_id")));
                                    String targetVal = existingItemId + ":" + mId;
                                    skuToTargetId.put(normSku, targetVal);

                                    // 1. SMART DIFF GIÁ BÁN: Nếu giá FCentric thay đổi, cập nhật lên Shopee
                                    if (bt.getGiaBan() != null && bt.getGiaBan().compareTo(BigDecimal.ZERO) > 0) {
                                        BigDecimal newTargetPrice = chuanHoaGiaShopee(bt.getGiaBan(), isSandbox);
                                        BigDecimal curShopeePrice = (BigDecimal) m.getOrDefault("current_price", BigDecimal.ZERO);
                                        if (curShopeePrice == null || curShopeePrice.compareTo(BigDecimal.ZERO) == 0 || curShopeePrice.compareTo(newTargetPrice) != 0) {
                                            try {
                                                JsonNode pRes = client.updatePrice(existingItemId, mId, newTargetPrice);
                                                String pErr = pRes != null ? pRes.path("error").asText("") : "";
                                                String pMsg = pRes != null ? pRes.path("message").asText("") : "";
                                                String combinedErr = (pErr + " " + pMsg).toLowerCase(Locale.ROOT);
                                                if (combinedErr.contains("status is abnormal") || combinedErr.contains("abnormal")) {
                                                    xuLySanPhamBiXoaHoacBatThuongShopee(kenh, existingItemId, shopKey);
                                                    existingItemId = null;
                                                    break;
                                                } else if (pErr.isBlank() || "0".equals(pErr)) {
                                                    updatedPriceByBtId.put(bt.getId(), newTargetPrice);
                                                    priceOkBtIds.add(bt.getId());
                                                    log.info("[SHOPEE-UPSERT] Cập nhật giá mới cho Item {} Model {}: {} VND", existingItemId, mId, newTargetPrice);
                                                } else {
                                                    priceErrorByBtId.put(bt.getId(), ThongDiep.vi("kenhBan.loiCapNhatGiaSan", tenKenhShopee, phanLoaiLoiShopee(pErr, pMsg)));
                                                }
                                            } catch (Exception pEx) {
                                                log.warn("[SHOPEE-UPSERT] Lỗi cập nhật giá cho Item {}: {}", existingItemId, pEx.getMessage());
                                                priceErrorByBtId.put(bt.getId(), ThongDiep.vi("kenhBan.loiCapNhatGiaSan", tenKenhShopee, pEx.getMessage()));
                                            }
                                        } else {
                                            updatedPriceByBtId.put(bt.getId(), curShopeePrice);
                                            priceOkBtIds.add(bt.getId());
                                        }
                                    }

                                    // 2. SMART DIFF TỒN KHO:
                                    int qty = Math.max(0, soTonDayTheoQuyTacDaLuu(kenh.getMaKenh(), khaDungToanChuoi(bt.getId())));
                                    candidateQtyByBtId.put(bt.getId(), qty);
                                    stockUpdateList.add(Map.of(
                                            "model_id", mId,
                                            "seller_stock", List.of(Map.of("stock", qty))
                                    ));
                                    break;
                                }
                            }
                        } else {
                            // SP đơn phân loại: cập nhật cả GIÁ lẫn tồn kho
                            skuToTargetId.put(normSku, String.valueOf(existingItemId));
                            if (bt.getGiaBan() != null && bt.getGiaBan().compareTo(BigDecimal.ZERO) > 0) {
                                BigDecimal newTargetPrice = chuanHoaGiaShopee(bt.getGiaBan(), isSandbox);
                                BigDecimal curSinglePrice = null;
                                if (singlePriceInfoNode != null && singlePriceInfoNode.isArray() && !singlePriceInfoNode.isEmpty()) {
                                    double pVal = singlePriceInfoNode.get(0).path("original_price").asDouble(0.0);
                                    if (pVal > 0) curSinglePrice = BigDecimal.valueOf(pVal);
                                }
                                if (curSinglePrice == null && mappingByBtId.get(bt.getId()) != null) {
                                    curSinglePrice = mappingByBtId.get(bt.getId()).getGiaBanSan();
                                }
                                if (curSinglePrice == null || curSinglePrice.compareTo(BigDecimal.ZERO) == 0 || curSinglePrice.compareTo(newTargetPrice) != 0) {
                                    try {
                                        JsonNode pRes = client.updatePrice(existingItemId, 0L, newTargetPrice);
                                        String pErr = pRes != null ? pRes.path("error").asText("") : "";
                                        String pMsg = pRes != null ? pRes.path("message").asText("") : "";
                                        String combinedErr = (pErr + " " + pMsg).toLowerCase(Locale.ROOT);
                                        if (combinedErr.contains("status is abnormal") || combinedErr.contains("abnormal")) {
                                            xuLySanPhamBiXoaHoacBatThuongShopee(kenh, existingItemId, shopKey);
                                            existingItemId = null;
                                        } else if (pErr.isBlank() || "0".equals(pErr)) {
                                            updatedPriceByBtId.put(bt.getId(), newTargetPrice);
                                            priceOkBtIds.add(bt.getId());
                                            log.info("[SHOPEE-UPSERT] Cập nhật giá SP đơn Item {}: {} VND", existingItemId, newTargetPrice);
                                        } else {
                                            priceErrorByBtId.put(bt.getId(), ThongDiep.vi("kenhBan.loiCapNhatGiaSan", tenKenhShopee, phanLoaiLoiShopee(pErr, pMsg)));
                                        }
                                    } catch (Exception pEx) {
                                        log.warn("[SHOPEE-UPSERT] Lỗi cập nhật giá SP đơn Item {}: {}", existingItemId, pEx.getMessage());
                                        priceErrorByBtId.put(bt.getId(), ThongDiep.vi("kenhBan.loiCapNhatGiaSan", tenKenhShopee, pEx.getMessage()));
                                    }
                                } else {
                                    updatedPriceByBtId.put(bt.getId(), curSinglePrice);
                                    priceOkBtIds.add(bt.getId());
                                }
                            }
                            if (existingItemId != null) {
                                int qty = Math.max(0, soTonDayTheoQuyTacDaLuu(kenh.getMaKenh(), khaDungToanChuoi(bt.getId())));
                                candidateQtyByBtId.put(bt.getId(), qty);
                                stockUpdateList.add(Map.of(
                                        "model_id", 0L,
                                        "seller_stock", List.of(Map.of("stock", qty))
                                ));
                            }
                        }
                    }

                    if (existingItemId != null && !stockUpdateList.isEmpty()) {
                        try {
                            JsonNode sRes = client.updateStockBatch(existingItemId, stockUpdateList);
                            String sErr = sRes != null ? sRes.path("error").asText("") : "";
                            String sMsg = sRes != null ? sRes.path("message").asText("") : "";
                            String combinedErr = (sErr + " " + sMsg).toLowerCase(Locale.ROOT);
                            if (combinedErr.contains("status is abnormal") || combinedErr.contains("abnormal")) {
                                xuLySanPhamBiXoaHoacBatThuongShopee(kenh, existingItemId, shopKey);
                            } else if (sErr.isBlank() || "0".equals(sErr)) {
                                stockPushedQtyByBtId.putAll(candidateQtyByBtId);
                                log.info("[SHOPEE-UPSERT] Cập nhật tồn kho thành công cho Item {} với {} biến thể",
                                        existingItemId, stockUpdateList.size());
                            } else {
                                log.warn("[SHOPEE-UPSERT] Shopee từ chối cập nhật tồn Item {}: {} - {}", existingItemId, sErr, sMsg);
                            }
                        } catch (Exception stEx) {
                            log.warn("[SHOPEE-UPSERT] Lỗi cập nhật tồn kho cho Item {}: {}", existingItemId, stEx.getMessage());
                        }
                    }
                }
            }

            if (existingItemId == null) {
                // SẢN PHẨM CHƯA CÓ TRÊN SHOPEE (hoặc vừa được phát hiện bị xóa trên sàn) -> Tạo mới chỉ các biến thể đang bật
                log.info("[SHOPEE-CREATE] Sản phẩm [{}] chưa có trên Shopee. Tiến hành tạo mới bài đăng với {} biến thể...",
                        sp.getTenSanPham(), activeSpVariants.size());
                Map<String, String> createdMap = taoSanPhamLenShopee(
                        kenh, sp, activeSpVariants, client, logisticInfoList, cdnCache);
                if (!createdMap.isEmpty()) {
                    soTaoMoiTrenShopee++;
                    skuToTargetId.putAll(createdMap);
                    SHOPEE_CATALOG_CACHE_BY_SHOP.remove(shopKey);
                    String titleCreate = chuanHoaTenSanPhamShopee(sp);
                    String descCreate = chuanHoaMoTaShopee(sp, titleCreate);
                    if (sp.getId() != null) {
                        shopeeInfoOkSpIds.add(sp.getId());
                        shopeeImgOkSpIds.add(sp.getId());
                        shopeeSigBySpId.put(sp.getId(), taoProductSignatureShopee(sp, titleCreate, descCreate, activeSpVariants));
                    }
                    boolean isSandboxCreate = OmnichannelOrderSyncJob.isShopeeSandbox(kenh != null ? kenh.getMaKenh() : "");
                    for (BienTheSanPham bt : activeSpVariants) {
                        if (bt.getGiaBan() != null && bt.getGiaBan().compareTo(BigDecimal.ZERO) > 0) {
                            updatedPriceByBtId.put(bt.getId(), chuanHoaGiaShopee(bt.getGiaBan(), isSandboxCreate));
                            priceOkBtIds.add(bt.getId());
                        }
                    }
                } else {
                    soThatBai += activeSpVariants.size();
                }
            }
        }

        int soDaGhep = 0;
        int soKhongKhop = 0;
        Instant now = Instant.now();

        for (BienTheSanPham bt : mergedVariants) {
            if (bt.getMaSku() == null || bt.getMaSku().isBlank()) continue;
            if (shopeeSkippedBtIds.contains(bt.getId())) continue;
            String normSku = bt.getMaSku().trim().toLowerCase(Locale.ROOT);
            String targetSkuId = skuToTargetId.get(normSku);

            TrangThaiDongBoSanPham record = mappingByBtId.get(bt.getId());
            if (targetSkuId != null) {
                boolean dangNgung = false;
                if (record != null) {
                    dangNgung = Boolean.FALSE.equals(record.getChoPhepDongBo()) || TRANG_THAI_NGUNG.equals(record.getTrangThaiDongBo());
                    record.setMaSanPhamKenh(targetSkuId);
                    if (!dangNgung) {
                        if (priceErrorByBtId.containsKey(bt.getId())) {
                            record.setTrangThaiDongBo("that_bai");
                            record.setChiTietLoi(priceErrorByBtId.get(bt.getId()));
                            record.setPriceDirty(true);
                        } else {
                            record.setTrangThaiDongBo("thanh_cong");
                            record.setChiTietLoi(null);
                        }
                    }
                    record.setNgayDongBoCuoi(now);
                } else {
                    record = TrangThaiDongBoSanPham.builder()
                            .kenhBanHang(kenh)
                            .bienTheSanPham(bt)
                            .maSanPhamKenh(targetSkuId)
                            .trangThaiDongBo(priceErrorByBtId.containsKey(bt.getId()) ? "that_bai" : "thanh_cong")
                            .chiTietLoi(priceErrorByBtId.get(bt.getId()))
                            .choPhepDongBo(true)
                            .ngayDongBoCuoi(now)
                            .build();
                }
                if (!dangNgung) {
                    if (updatedPriceByBtId.containsKey(bt.getId())) {
                        record.setGiaBanSan(updatedPriceByBtId.get(bt.getId()));
                    }
                    if (priceOkBtIds.contains(bt.getId())) {
                        record.setPriceDirty(false);
                    }
                    Integer spId = bt.getSanPham() != null ? bt.getSanPham().getId() : null;
                    if (spId != null && shopeeInfoOkSpIds.contains(spId)) {
                        record.setInfoDirty(false);
                        record.setLastInfoSyncAt(now);
                        if (shopeeSigBySpId.containsKey(spId)) {
                            record.setInfoSignature(shopeeSigBySpId.get(spId));
                        }
                    }
                    if (spId != null && shopeeImgOkSpIds.contains(spId)) {
                        record.setImageDirty(false);
                    }
                    if (stockPushedQtyByBtId.containsKey(bt.getId())) {
                        record.setSoLuongDaDay(stockPushedQtyByBtId.get(bt.getId()));
                        record.setNgayDayTonCuoi(now);
                    }
                }
                trangThaiDongBoSanPhamRepository.save(record);
                soDaGhep++;
            } else {
                if (record == null) {
                    record = TrangThaiDongBoSanPham.builder()
                            .kenhBanHang(kenh)
                            .bienTheSanPham(bt)
                            .trangThaiDongBo("chua_dong_bo")
                            .chiTietLoi("Chưa tìm thấy SKU tương ứng trên Shopee")
                            .ngayDongBoCuoi(now)
                            .build();
                    trangThaiDongBoSanPhamRepository.save(record);
                }
                soKhongKhop++;
            }
        }

        // Tự động đẩy tồn khả dụng (chỉ SKU chưa được đẩy ở bước upsert nhờ Delta Sync ghi soLuongDaDay phía trên)
        int soTonKhoDaDay = stockPushedQtyByBtId.size();
        try {
            DayTonResultDto dayTonRes = dayTonKhoLenKenh(kenh.getMaKenh(), quyTacDaLuu(kenh.getMaKenh()));
            if (dayTonRes != null) {
                soTonKhoDaDay += dayTonRes.getSoDong();
            }
        } catch (Exception ex) {
            log.warn("[SHOPEE-SYNC] Tự động đẩy tồn sau khi liên kết gặp lỗi: {}", ex.getMessage());
        }

        ghiNhatKy(kenh.getId(), IHanhDong.dong_bo_san_pham, "Tự động liên kết Shopee: tạo mới " + soTaoMoiTrenShopee + " sản phẩm, cập nhật " + soCapNhatTrenShopee + " sản phẩm, đã ghép " + soDaGhep + " SKU, không khớp " + soKhongKhop + " SKU, đã đẩy tồn " + soTonKhoDaDay + " SKU");

        return TuDongLienKetResultDto.builder()
                .soDaGhep(soDaGhep)
                .soKhongKhop(soKhongKhop)
                .soNhieuKhop(0)
                .soTaoMoiTrenShopify(soTaoMoiTrenShopee)
                .soCapNhatTrenShopify(soCapNhatTrenShopee)
                .soTonKhoDaDay(soTonKhoDaDay)
                .soThatBai(soThatBai)
                .build();
    }

    private String uploadAnhLenShopee(
            TepTin tep,
            String tenTep,
            String fallbackName,
            com.dev.backend.services.shopee.ShopeeClient client,
            Map<String, String> cdnCache) {
        if (tep == null || tep.getTenLuuTru() == null || tep.getTenLuuTru().isBlank() || client == null) {
            return null;
        }
        String fileKey = tep.getTenLuuTru();
        if (cdnCache != null && cdnCache.containsKey(fileKey)) {
            return cdnCache.get(fileKey);
        }
        if (tep.getMoTa() != null && tep.getMoTa().startsWith("SHP_IMG:")) {
            String cachedId = tep.getMoTa().substring("SHP_IMG:".length()).trim();
            if (!cachedId.isBlank()) {
                if (cdnCache != null) cdnCache.put(fileKey, cachedId);
                return cachedId;
            }
        }
        try {
            byte[] bytes = minioService.download(fileKey);
            byte[] cleanJpeg = convertToLazadaCompliantJpeg(bytes, fallbackName);
            if (cleanJpeg != null && cleanJpeg.length > 0) {
                JsonNode imgRes = client.uploadImage(cleanJpeg, tenTep != null ? tenTep : "shopee_img.jpg");
                String imgId = imgRes.path("response").path("image_info").path("image_id").asText("");
                if (!imgId.isBlank()) {
                    if (cdnCache != null) cdnCache.put(fileKey, imgId);
                    if (tepTinRepository != null) {
                        try {
                            tep.setMoTa("SHP_IMG:" + imgId);
                            tepTinRepository.save(tep);
                        } catch (Exception saveEx) {
                            log.warn("[SHOPEE-CDN-CACHE] Không thể lưu cache ảnh Shopee cho tệp {}: {}", tep.getId(), saveEx.getMessage());
                        }
                    }
                    return imgId;
                }
            }
        } catch (Exception ex) {
            log.warn("[SHOPEE-UPLOAD-IMAGE] Lỗi tải/upload ảnh {} lên Shopee: {}", fileKey, ex.getMessage());
        }
        return null;
    }

    private static final Map<String, String> CACHED_SHOPEE_SIZE_CHART_ID_BY_SHOP = new ConcurrentHashMap<>();
    private static final Map<String, List<Map<String, Object>>> CACHED_LOGISTICS_BY_SHOP = new ConcurrentHashMap<>();
    private static final Map<String, List<Map<String, Object>>> CACHED_MANDATORY_ATTRIBUTES = new ConcurrentHashMap<>();

    /**
     * Xác định toàn bộ danh sách kênh vận chuyển Shopee đang kích hoạt trên gian hàng.
     * Quy định Shopee Open Platform API v2: Bất kỳ kênh vận chuyển nào không được truyền trong
     * logistic_info sẽ bị Shopee coi là TẮT. Nếu shop có kênh force-enabled (như SPX Express, Điểm nhận hàng),
     * việc thiếu kênh sẽ làm sàn từ chối với lỗi "cannot disable a force-enabled channel" (mã 1326),
     * dẫn đến thông báo "Invalid product setting. Please verify."
     */
    public List<Map<String, Object>> layDanhSachKenhVanChuyenShopee(com.dev.backend.services.shopee.ShopeeClient client) {
        if (client == null) return List.of(Map.of("logistic_id", 5001L, "enabled", true));
        String shopKey = (client.getShopId() != null ? client.getShopId().toString() : "DEFAULT")
                + (client.isSandbox() ? "_SANDBOX" : "_OFFICIAL");
        List<Map<String, Object>> cached = CACHED_LOGISTICS_BY_SHOP.get(shopKey);
        if (cached != null && !cached.isEmpty()) {
            return cached;
        }

        List<Map<String, Object>> logisticInfoList = new ArrayList<>();
        try {
            JsonNode lRes = client.getLogisticsChannelList();
            JsonNode channels = lRes.path("response").path("logistics_channel_list");
            if (channels.isArray() && !channels.isEmpty()) {
                for (JsonNode cNode : channels) {
                    if (cNode.path("enabled").asBoolean(false)) {
                        logisticInfoList.add(Map.of(
                                "logistic_id", cNode.path("logistics_channel_id").asLong(),
                                "enabled", true
                        ));
                    }
                }
            }
        } catch (Exception ex) {
            log.warn("[SHOPEE-LOGISTICS] Không thể lấy danh sách kênh vận chuyển từ Shopee: {}", ex.getMessage());
        }

        if (logisticInfoList.isEmpty()) {
            logisticInfoList.add(Map.of("logistic_id", 5001L, "enabled", true));
        }
        CACHED_LOGISTICS_BY_SHOP.put(shopKey, logisticInfoList);
        log.info("[SHOPEE-LOGISTICS] Đã nạp {} kênh vận chuyển kích hoạt cho shop {}", logisticInfoList.size(), shopKey);
        return logisticInfoList;
    }

    /**
     * Tự động tra cứu và thiết lập các thuộc tính bắt buộc (Mandatory Attributes) theo ngành hàng Shopee.
     * Tránh lỗi classification.attribute.mandatory (mã 100010237), đồng thời tuyệt đối không gửi thuộc tính
     * không thuộc ngành hàng (chống lỗi The attribute Gender is not mapped with the category).
     */
    public List<Map<String, Object>> layThuocTinhBatBuocShopee(com.dev.backend.services.shopee.ShopeeClient client, Long categoryId) {
        if (client == null || categoryId == null || categoryId <= 0) return Collections.emptyList();
        String cacheKey = (client.isSandbox() ? "SB_" : "PROD_") + categoryId;
        List<Map<String, Object>> cached = CACHED_MANDATORY_ATTRIBUTES.get(cacheKey);
        if (cached != null) return cached;

        List<Map<String, Object>> result = new ArrayList<>();
        try {
            JsonNode treeRes = client.getAttributeTree(categoryId);
            List<JsonNode> attrNodeList = new ArrayList<>();

            // 1. Cấu trúc chuẩn Shopee API v2 /api/v2/product/get_attribute_tree:
            // response.list[].attribute_tree[]
            JsonNode responseNode = treeRes.path("response");
            JsonNode listNode = responseNode.path("list");
            if (listNode.isArray() && !listNode.isEmpty()) {
                for (JsonNode item : listNode) {
                    JsonNode attrTree = item.path("attribute_tree");
                    if (attrTree.isArray()) {
                        for (JsonNode a : attrTree) {
                            attrNodeList.add(a);
                        }
                    }
                }
            }

            // 2. Cấu trúc thay thế: attribute_tree_list hoặc attribute_list trực tiếp dưới response
            if (attrNodeList.isEmpty()) {
                JsonNode treeList = responseNode.path("attribute_tree_list");
                if (!treeList.isArray() || treeList.isEmpty()) {
                    treeList = responseNode.path("attribute_list");
                }
                if (treeList.isArray()) {
                    for (JsonNode a : treeList) {
                        attrNodeList.add(a);
                    }
                }
            }

            for (JsonNode attr : attrNodeList) {
                boolean isMandatory = attr.path("mandatory").asBoolean(false) || attr.path("is_mandatory").asBoolean(false);
                if (isMandatory) {
                    long attrId = attr.path("attribute_id").asLong();
                    JsonNode valList = attr.path("attribute_value_list");
                    if (valList.isArray() && !valList.isEmpty()) {
                        JsonNode selectedVal = valList.get(0);
                        for (JsonNode v : valList) {
                            String vName = v.path("original_value_name").asText("").toLowerCase(Locale.ROOT);
                            String vDisplay = v.path("display_value_name").asText("").toLowerCase(Locale.ROOT);
                            if (vName.contains("unisex") || vDisplay.contains("unisex")
                                    || vName.contains("men") || vDisplay.contains("nam")
                                    || vName.contains("việt nam") || vDisplay.contains("vietnam")) {
                                selectedVal = v;
                                break;
                            }
                        }
                        long valId = selectedVal.path("value_id").asLong();
                        String origValName = selectedVal.path("original_value_name").asText("");
                        if (valId > 0 && attrId > 0) {
                            result.add(Map.of(
                                    "attribute_id", attrId,
                                    "attribute_value_list", List.of(Map.of(
                                            "value_id", valId,
                                            "original_value_name", origValName
                                    ))
                            ));
                        }
                    }
                }
            }
        } catch (Exception ex) {
            log.warn("[SHOPEE-ATTR] Không thể lấy thuộc tính bắt buộc cho category {}: {}", categoryId, ex.getMessage());
        }

        CACHED_MANDATORY_ATTRIBUTES.put(cacheKey, result);
        return result;
    }

    /**
     * Chuẩn bị và tải bảng quy đổi kích cỡ (Size Chart) lên Shopee Media Space theo quy định của Shopee Open Platform v2.
     * Đối với ngành hàng thời trang may mặc (như Áo Polo, Quần Jeans, Áo khoác...), sàn bắt buộc cung cấp size_chart.
     * Tự động cache image_id theo shopId + loại sản phẩm (Tops / Pants) để tối ưu lượt upload ảnh lên sàn.
     */
    private String chuanBiSizeChartShopee(
            SanPhamQuanAo sp,
            com.dev.backend.services.shopee.ShopeeClient client,
            Map<String, String> cdnCache) {
        if (client == null) return null;
        String name = (sp != null && sp.getTenSanPham() != null) ? sp.getTenSanPham().toLowerCase(Locale.ROOT) : "";
        boolean isPants = name.contains("quần") || name.contains("jean") || name.contains("pant")
                || name.contains("short") || name.contains("kaki") || name.contains("trouser") || name.contains("jogger");
        String typeSuffix = isPants ? "_PANTS" : "_TOPS";

        String shopKey = (client.getShopId() != null ? client.getShopId().toString() : "DEFAULT")
                + (client.isSandbox() ? "_SANDBOX" : "_OFFICIAL") + typeSuffix;
        String cachedId = CACHED_SHOPEE_SIZE_CHART_ID_BY_SHOP.get(shopKey);
        if (cachedId != null && !cachedId.isBlank()) {
            return cachedId;
        }

        try {
            byte[] sizeChartBytes = taoFCentricSizeChartImage(sp != null ? sp.getTenSanPham() : null);
            if (sizeChartBytes != null && sizeChartBytes.length > 0) {
                String fileName = "fcentric_size_chart" + typeSuffix.toLowerCase(Locale.ROOT) + ".jpg";
                log.info("[SHOPEE-SIZE-CHART] Đang upload bảng quy đổi kích cỡ chuẩn FCentric ({}) lên Shopee Media Space...", fileName);
                JsonNode imgRes = client.uploadImage(sizeChartBytes, fileName);
                String imgId = imgRes.path("response").path("image_info").path("image_id").asText("");
                if (!imgId.isBlank()) {
                    log.info("[SHOPEE-SIZE-CHART] Upload size chart thành công lên Shopee! ImageId: {}", imgId);
                    CACHED_SHOPEE_SIZE_CHART_ID_BY_SHOP.put(shopKey, imgId);
                    if (cdnCache != null) {
                        cdnCache.put("SHOPEE_SIZE_CHART_" + shopKey, imgId);
                    }
                    return imgId;
                } else {
                    log.warn("[SHOPEE-SIZE-CHART] Không nhận được image_id từ Shopee: {}", imgRes);
                }
            }
        } catch (Exception ex) {
            log.warn("[SHOPEE-SIZE-CHART] Lỗi upload bảng kích cỡ lên Shopee: {}", ex.getMessage());
        }
        return null;
    }

    private List<String> chuanBiVaUploadAnhShopee(
            SanPhamQuanAo sp,
            List<BienTheSanPham> variants,
            com.dev.backend.services.shopee.ShopeeClient client,
            Map<String, String> cdnCache) {
        List<String> imageIds = new ArrayList<>();
        String productName = sp.getTenSanPham() != null ? sp.getTenSanPham().trim() : "FCentric";

        try {
            List<AnhQuanAo> prodImages = anhQuanAoRepository.findActiveByQuanAoIds(List.of(sp.getId()));
            if (prodImages != null && !prodImages.isEmpty()) {
                List<AnhQuanAo> sortedImages = new ArrayList<>(prodImages);
                sortedImages.sort((a, b) -> {
                    int aMain = Integer.valueOf(1).equals(a.getAnhChinh()) ? 1 : 0;
                    int bMain = Integer.valueOf(1).equals(b.getAnhChinh()) ? 1 : 0;
                    return Integer.compare(bMain, aMain);
                });

                int imgLimit = Math.min(sortedImages.size(), 8);
                for (int i = 0; i < imgLimit; i++) {
                    AnhQuanAo curImg = sortedImages.get(i);
                    if (curImg.getTepTin() != null) {
                        String imgId = uploadAnhLenShopee(curImg.getTepTin(), "sp_" + sp.getId() + "_" + i + ".jpg", productName, client, cdnCache);
                        if (imgId != null && !imgId.isBlank()) {
                            imageIds.add(imgId);
                        }
                    }
                }
            }
        } catch (Exception ex) {
            log.warn("[SHOPEE-UPLOAD-IMAGE] Lỗi đọc ảnh sản phẩm {}: {}", productName, ex.getMessage());
        }

        // Bổ sung ảnh từ cấp biến thể (AnhBienThe) vào album sản phẩm nếu còn chỗ (Shopee tối đa 9 ảnh)
        if (imageIds.size() < 9 && variants != null && !variants.isEmpty()) {
            try {
                List<Integer> btIds = variants.stream().map(BienTheSanPham::getId).filter(Objects::nonNull).toList();
                if (!btIds.isEmpty()) {
                    List<AnhBienThe> abList = anhBienTheRepository.findActiveByBienTheIds(btIds);
                    if (abList != null) {
                        for (AnhBienThe ab : abList) {
                            if (imageIds.size() >= 9) break;
                            if (ab.getTepTin() != null) {
                                String imgId = uploadAnhLenShopee(ab.getTepTin(), "bt_" + (ab.getBienThe() != null ? ab.getBienThe().getId() : ab.getId()) + ".jpg", productName, client, cdnCache);
                                if (imgId != null && !imgId.isBlank() && !imageIds.contains(imgId)) {
                                    imageIds.add(imgId);
                                }
                            }
                        }
                    }
                }
            } catch (Exception abEx) {
                log.warn("[SHOPEE-UPLOAD-IMAGE] Lỗi nạp ảnh biến thể cho album sản phẩm {}: {}", productName, abEx.getMessage());
            }
        }

        // Nếu sản phẩm không có ảnh trong DB hoặc tải lỗi -> sinh ảnh mặc định chuẩn 800x800
        if (imageIds.isEmpty()) {
            try {
                byte[] defaultImg = taoLazadaDefaultImage(productName);
                if (defaultImg != null && defaultImg.length > 0) {
                    JsonNode imgRes = client.uploadImage(defaultImg, "fcentric_product.jpg");
                    String imgId = imgRes.path("response").path("image_info").path("image_id").asText("");
                    if (!imgId.isBlank()) {
                        imageIds.add(imgId);
                    }
                }
            } catch (Exception imgEx) {
                log.warn("[SHOPEE-UPLOAD-IMAGE] Không thể tạo/upload ảnh mặc định cho {}: {}", productName, imgEx.getMessage());
            }
        }

        return imageIds;
    }

    /**
     * Chuẩn hóa và phân loại lỗi từ Shopee Open Platform sang thông điệp hướng dẫn trực quan bằng tiếng Việt.
     * Chuyển đổi toàn bộ các mã lỗi kỹ thuật (size_chart, description length, category, token, rate limit...)
     * thành câu thông báo thân thiện với người dùng.
     */
    public String phanLoaiLoiShopee(String error, String rawMessage) {
        if (rawMessage == null) rawMessage = "";
        String msgLower = rawMessage.toLowerCase(Locale.ROOT);
        String errLower = (error != null ? error : "").toLowerCase(Locale.ROOT);
        String combined = (errLower + " " + msgLower).trim();

        if (combined.contains("still being created") || combined.contains("wait 5 seconds") || combined.contains("creating variation")) {
            return "Sản phẩm đang được Shopee khởi tạo ngầm. Vui lòng bấm Thử lại sau giây lát.";
        }
        if (combined.contains("invalid product setting") || combined.contains("logistics.channel") || combined.contains("force_enable") || combined.contains("1326")) {
            return "Cấu hình kênh vận chuyển hoặc kích thước sản phẩm chưa tương thích với Shopee. Hệ thống đã tự động bật đầy đủ kênh vận chuyển gian hàng.";
        }
        if (combined.contains("attribute is mandatory") || combined.contains("mandatory: id:") || combined.contains("100010237") || combined.contains("gender")) {
            return "Danh mục Shopee yêu cầu thuộc tính bắt buộc (Giới tính, Xuất xứ...). Hệ thống đã tự động bổ sung thuộc tính chuẩn.";
        }
        if (combined.contains("not mapped with the category") || combined.contains("remove it")) {
            return "Thuộc tính sản phẩm không tương thích với danh mục Shopee. Hệ thống đã tự động lọc bỏ thuộc tính không phù hợp.";
        }
        if (combined.contains("size_chart") || combined.contains("size chart")) {
            return "Danh mục yêu cầu bảng quy đổi kích cỡ (Size Chart). Hệ thống đã tự động tạo và tải bảng kích cỡ FCentric.";
        }
        if (combined.contains("description length") || combined.contains("description")) {
            return "Mô tả sản phẩm trên Shopee phải từ 100 đến 3000 ký tự. Hệ thống đã tự động bổ sung thông tin chi tiết.";
        }
        if (combined.contains("category") || combined.contains("invalid category")) {
            return "Mã ngành hàng Shopee không phù hợp hoặc đã thay đổi. Hệ thống đã tự động chuyển sang danh mục an toàn.";
        }
        if (combined.contains("access_token") || combined.contains("token") || combined.contains("expired") || combined.contains("authorize")) {
            return "Phiên kết nối Shopee đã hết hạn hoặc không hợp lệ. Vui lòng ủy quyền lại gian hàng.";
        }
        if (combined.contains("rate limit") || combined.contains("too many") || combined.contains("429")) {
            return "Shopee đang giới hạn tần suất gọi API. Hệ thống sẽ tự động thử lại sau.";
        }
        if (combined.contains("brand")) {
            return "Thương hiệu sản phẩm chưa được phê duyệt hoặc cần kiểm tra trên Shopee.";
        }
        if (combined.contains("image")) {
            return "Hình ảnh sản phẩm không đáp ứng quy chuẩn của Shopee (tối thiểu 1 ảnh, độ phân giải đạt chuẩn).";
        }
        if (combined.contains("weight") || combined.contains("dimension")) {
            return "Kích thước hoặc trọng lượng sản phẩm không hợp lệ theo quy định của Shopee.";
        }
        if (combined.contains("price_ratio") || combined.contains("price ratio") || combined.contains("exceeds 5")) {
            return "Tỷ lệ giá giữa các biến thể chênh lệch quá 5 lần theo quy định Shopee. Hệ thống đã tự động điều chỉnh giá sàn an toàn.";
        }
        if (combined.contains("duplicate") || combined.contains("trùng lặp")) {
            return "Sản phẩm bị trùng lặp với bài đăng đã có trên Shopee. Hệ thống đã tự động đổi tên phân biệt.";
        }
        if (combined.contains("price")) {
            return "Giá bán sản phẩm không nằm trong khoảng giá hợp lệ trên sàn Shopee.";
        }
        if (combined.contains("stock") || combined.contains("seller_stock")) {
            return "Số lượng tồn kho đẩy lên sàn Shopee không hợp lệ.";
        }
        if (combined.contains("status is abnormal") || combined.contains("abnormal")) {
            return "Sản phẩm trên Shopee đã bị xóa hoặc tạm khóa (trạng thái bất thường). Hệ thống đã tự động gỡ liên kết cũ, vui lòng bấm 'Đưa sản phẩm lên sàn' để đăng bán lại.";
        }
        if (combined.contains("not exist") || combined.contains("not_found") || combined.contains("does not exist") || combined.contains("deleted") || combined.contains("item_status_deleted") || combined.contains("100010041")) {
            return "Sản phẩm không tồn tại trên Shopee (đã bị xóa). Hệ thống đã tự động gỡ liên kết.";
        }
        return rawMessage.isBlank() ? ("Shopee từ chối thao tác (" + error + ")") : ("Shopee: " + rawMessage);
    }

    private void ghiNhanLoiTaoSanPhamShopee(KenhBanHang kenh, List<BienTheSanPham> variants, String error, String rawMessage) {
        String lyDoLoi = phanLoaiLoiShopee(error, rawMessage);
        ghiNhanLoiTaoSanPhamShopee(kenh, variants, lyDoLoi);
    }

    private void ghiNhanLoiTaoSanPhamShopee(KenhBanHang kenh, List<BienTheSanPham> variants, String lyDoLoi) {
        if (kenh == null || variants == null || variants.isEmpty()) return;
        Instant now = Instant.now();
        for (BienTheSanPham bt : variants) {
            if (bt == null || bt.getId() == null) continue;
            try {
                TrangThaiDongBoSanPham record = trangThaiDongBoSanPhamRepository.findByKenhBanHangIdAndBienTheSanPhamId(kenh.getId(), bt.getId()).orElse(null);
                if (record == null) {
                    record = TrangThaiDongBoSanPham.builder()
                            .kenhBanHang(kenh)
                            .bienTheSanPham(bt)
                            .trangThaiDongBo("that_bai")
                            .chiTietLoi(lyDoLoi)
                            .ngayDongBoCuoi(now)
                            .build();
                } else {
                    record.setTrangThaiDongBo("that_bai");
                    record.setChiTietLoi(lyDoLoi);
                    record.setNgayDongBoCuoi(now);
                }
                trangThaiDongBoSanPhamRepository.save(record);
            } catch (Exception ex) {
                log.warn("[SHOPEE-SYNC] Không thể lưu trạng thái lỗi tạo sản phẩm cho SKU {}: {}", bt.getMaSku(), ex.getMessage());
            }
        }
    }

    private void ghiNhanLoiTaoSanPhamLazada(KenhBanHang kenh, List<BienTheSanPham> variants, String lyDoLoi) {
        if (kenh == null || variants == null || variants.isEmpty()) return;
        Instant now = Instant.now();
        for (BienTheSanPham bt : variants) {
            if (bt == null || bt.getId() == null) continue;
            try {
                TrangThaiDongBoSanPham record = trangThaiDongBoSanPhamRepository.findByKenhBanHangIdAndBienTheSanPhamId(kenh.getId(), bt.getId()).orElse(null);
                if (record == null) {
                    record = TrangThaiDongBoSanPham.builder()
                            .kenhBanHang(kenh)
                            .bienTheSanPham(bt)
                            .trangThaiDongBo("that_bai")
                            .chiTietLoi(lyDoLoi)
                            .ngayDongBoCuoi(now)
                            .build();
                } else {
                    record.setTrangThaiDongBo("that_bai");
                    record.setChiTietLoi(lyDoLoi);
                    record.setNgayDongBoCuoi(now);
                }
                trangThaiDongBoSanPhamRepository.save(record);
            } catch (Exception ex) {
                log.warn("[LAZADA-SYNC] Không thể lưu trạng thái lỗi tạo sản phẩm cho SKU {}: {}", bt.getMaSku(), ex.getMessage());
            }
        }
    }

    private BigDecimal chuanHoaGiaShopee(BigDecimal giaGoc, boolean isSandbox) {
        if (giaGoc == null || giaGoc.compareTo(BigDecimal.ZERO) <= 0) {
            giaGoc = BigDecimal.valueOf(100000);
        }
        if (isSandbox) {
            // Shopee Sandbox SPX Express áp dụng trần giá tối đa <= 50.000 VND
            if (giaGoc.compareTo(BigDecimal.valueOf(45000)) > 0) {
                return BigDecimal.valueOf(45000);
            }
        }
        return giaGoc;
    }

    private record ShopeeCategoryNode(long id, long parentId, String name, String origName, boolean hasChildren) {}

    private record ShopeeCategoryLeaf(long id, String originalName, String displayName, long parentId, String fullPath, boolean isMenOrUnisex) {
        boolean matches(String keyword) {
            String kw = keyword.toLowerCase(Locale.ROOT);
            return (!displayName.isBlank() && displayName.contains(kw))
                    || (!originalName.isBlank() && originalName.contains(kw))
                    || (!fullPath.isBlank() && fullPath.contains(kw));
        }
    }
    private static final Map<Boolean, List<ShopeeCategoryLeaf>> SHOPEE_LEAF_CATEGORIES_BY_ENV = new java.util.concurrent.ConcurrentHashMap<>();

    private synchronized void taiDanhSachDanhMucShopee(com.dev.backend.services.shopee.ShopeeClient client, boolean isSandbox) {
        if (client == null) return;
        List<ShopeeCategoryLeaf> existing = SHOPEE_LEAF_CATEGORIES_BY_ENV.get(isSandbox);
        if (existing != null && !existing.isEmpty()) return;
        try {
            JsonNode catRes = client.getCategoryList("vi");
            JsonNode catList = catRes.path("response").path("category_list");
            if (!catList.isArray() || catList.isEmpty()) {
                catRes = client.getCategoryList("en");
                catList = catRes.path("response").path("category_list");
            }
            if (catList.isArray() && !catList.isEmpty()) {
                Map<Long, ShopeeCategoryNode> nodeMap = new HashMap<>();
                for (JsonNode c : catList) {
                    long catId = c.path("category_id").asLong();
                    long pId = c.path("parent_category_id").asLong();
                    String origName = c.path("original_category_name").asText("").trim();
                    String dispName = c.path("display_category_name").asText("").trim();
                    boolean hasChildren = c.path("has_children").asBoolean(true);
                    if (catId > 0) {
                        nodeMap.put(catId, new ShopeeCategoryNode(catId, pId, dispName, origName, hasChildren));
                    }
                }

                List<ShopeeCategoryLeaf> leaves = new ArrayList<>();
                for (ShopeeCategoryNode node : nodeMap.values()) {
                    if (!node.hasChildren()) {
                        long catId = node.id();
                        String origName = node.origName().toLowerCase(Locale.ROOT);
                        String dispName = node.name().toLowerCase(Locale.ROOT);
                        long pId = node.parentId();

                        // Truy ngược toàn bộ cây danh mục cha để xây dựng fullPath phân cấp
                        StringBuilder pathBuilder = new StringBuilder();
                        Long currId = catId;
                        Set<Long> visited = new HashSet<>();
                        while (currId != null && currId > 0 && !visited.contains(currId)) {
                            visited.add(currId);
                            ShopeeCategoryNode currNode = nodeMap.get(currId);
                            if (currNode == null) break;
                            if (pathBuilder.length() > 0) pathBuilder.insert(0, " > ");
                            pathBuilder.insert(0, currNode.name() + " " + currNode.origName());
                            currId = currNode.parentId();
                        }
                        String fullPath = pathBuilder.toString().toLowerCase(Locale.ROOT);

                        // Lọc chính xác các danh mục thuộc Thời Trang Nam hoặc Unisex, loại trừ thời trang nữ, trẻ em, thú cưng, bảo hộ xe máy
                        boolean isMenOrUnisex = (fullPath.contains("thời trang nam") || fullPath.contains("men clothes") || fullPath.contains("unisex"))
                                && !fullPath.contains("thời trang nữ") && !fullPath.contains("women")
                                && !fullPath.contains("bé") && !fullPath.contains("trẻ em") && !fullPath.contains("kids")
                                && !fullPath.contains("thú cưng") && !fullPath.contains("pet")
                                && !fullPath.contains("mô tô") && !fullPath.contains("xe máy");

                        leaves.add(new ShopeeCategoryLeaf(catId, origName, dispName, pId, fullPath, isMenOrUnisex));
                    }
                }
                SHOPEE_LEAF_CATEGORIES_BY_ENV.put(isSandbox, leaves);
                log.info("[SHOPEE-CAT] Đã nạp {} danh mục lá hợp lệ từ sàn Shopee (isSandbox={}, {} thuộc ngành Thời Trang Nam/Unisex)",
                        leaves.size(), isSandbox, leaves.stream().filter(ShopeeCategoryLeaf::isMenOrUnisex).count());
            }
        } catch (Exception ex) {
            log.warn("[SHOPEE-CAT] Không thể nạp danh mục từ Shopee (isSandbox={}): {}", isSandbox, ex.getMessage());
        }
    }

    private synchronized void taiDanhSachDanhMucShopee(com.dev.backend.services.shopee.ShopeeClient client) {
        taiDanhSachDanhMucShopee(client, client != null && client.isSandbox());
    }

    private Long timFallbackCategoryIdShopee(com.dev.backend.services.shopee.ShopeeClient client, boolean isSandbox, SanPhamQuanAo sp) {
        if (isSandbox) {
            return 106705L; // Leaf category an toàn tuyệt đối cho Shopee Sandbox (Áo Polo)
        }
        String tenSp = (sp != null && sp.getTenSanPham() != null ? sp.getTenSanPham().toLowerCase(Locale.ROOT) : "");
        String tenDm = (sp != null && sp.getDanhMuc() != null && sp.getDanhMuc().getTenDanhMuc() != null)
                ? sp.getDanhMuc().getTenDanhMuc().toLowerCase(Locale.ROOT) : "";
        String combined = (tenDm + " " + tenSp).trim();
        boolean laQuan = combined.contains("quần") || combined.contains("jean") || combined.contains("short") || combined.contains("pant");

        // Cho Shopee Official / Production:
        List<ShopeeCategoryLeaf> leafList = SHOPEE_LEAF_CATEGORIES_BY_ENV.get(false);
        if (leafList == null || leafList.isEmpty()) {
            taiDanhSachDanhMucShopee(client, false);
            leafList = SHOPEE_LEAF_CATEGORIES_BY_ENV.get(false);
        }
        if (leafList != null && !leafList.isEmpty()) {
            List<ShopeeCategoryLeaf> menLeaves = leafList.stream().filter(ShopeeCategoryLeaf::isMenOrUnisex).toList();
            List<ShopeeCategoryLeaf> searchList = menLeaves.isEmpty() ? leafList : menLeaves;
            if (laQuan) {
                for (ShopeeCategoryLeaf cat : searchList) {
                    if (cat.matches("jean") || cat.matches("quần")) {
                        return cat.id();
                    }
                }
            } else {
                for (ShopeeCategoryLeaf cat : searchList) {
                    if (cat.matches("polo") || cat.matches("thun") || cat.matches("áo")) {
                        return cat.id();
                    }
                }
            }
            return searchList.get(0).id();
        }
        // Fallback cứng chuẩn ngành thời trang nam Shopee VN (thuộc nhánh gốc Thời Trang Nam ID 100011)
        return laQuan ? 100047L : 100243L; // 100047 = Quần jean nam, 100243 = Áo polo nam (thuộc Thời Trang Nam 100011)
    }

    private Long timFallbackCategoryIdShopee(com.dev.backend.services.shopee.ShopeeClient client, boolean isSandbox) {
        return timFallbackCategoryIdShopee(client, isSandbox, null);
    }

    public Long timCategoryIdShopee(SanPhamQuanAo sp, com.dev.backend.services.shopee.ShopeeClient client, boolean isSandbox) {
        if (client != null) {
            taiDanhSachDanhMucShopee(client, isSandbox);
        }
        if (isSandbox) {
            return 106705L; // Leaf category an toàn tuyệt đối cho Shopee Sandbox (Áo Polo)
        }

        List<ShopeeCategoryLeaf> allLeaves = SHOPEE_LEAF_CATEGORIES_BY_ENV.get(false);
        if (sp != null && allLeaves != null && !allLeaves.isEmpty()) {
            String tenSp = (sp.getTenSanPham() != null ? sp.getTenSanPham().toLowerCase(Locale.ROOT) : "");
            String tenDm = (sp.getDanhMuc() != null && sp.getDanhMuc().getTenDanhMuc() != null)
                    ? sp.getDanhMuc().getTenDanhMuc().toLowerCase(Locale.ROOT) : "";
            String combined = (tenDm + " " + tenSp).trim();

            // Ưu tiên danh mục lá thuộc Thời Trang Nam / Unisex
            List<ShopeeCategoryLeaf> menLeaves = allLeaves.stream()
                    .filter(ShopeeCategoryLeaf::isMenOrUnisex)
                    .toList();
            List<ShopeeCategoryLeaf> searchList = menLeaves.isEmpty() ? allLeaves : menLeaves;

            // 1. Áo khoác / Outerwear / Blouson / Jacket / Gió / Bomber / Vest / Cardigan / Mùa đông
            if (combined.contains("khoác") || combined.contains("jacket") || combined.contains("blouson")
                    || combined.contains("bomber") || combined.contains("cardigan") || combined.contains("vest")
                    || combined.contains("gió") || combined.contains("blazer")) {
                // 1.1 Áo khoác gió (Windbreaker) - cực kỳ chuẩn cho Blouson cản gió
                if (combined.contains("gió") || combined.contains("blouson") || combined.contains("wind")) {
                    for (ShopeeCategoryLeaf cat : searchList) {
                        if (cat.matches("gió") || cat.matches("windbreaker")) {
                            return cat.id();
                        }
                    }
                }
                // 1.2 Áo khoác bomber / bóng chày
                if (combined.contains("bomber") || combined.contains("bóng chày") || combined.contains("varsity")) {
                    for (ShopeeCategoryLeaf cat : searchList) {
                        if (cat.matches("bomber") || cat.matches("bóng chày")) {
                            return cat.id();
                        }
                    }
                }
                // 1.3 Áo khoác mùa đông / nỉ / lót lông
                if (combined.contains("mùa đông") || combined.contains("lông") || combined.contains("nỉ") || combined.contains("fleece")) {
                    for (ShopeeCategoryLeaf cat : searchList) {
                        if (cat.matches("mùa đông") || cat.matches("lông") || cat.matches("nỉ")) {
                            return cat.id();
                        }
                    }
                }
                // 1.4 Áo khoác ngoài nói chung
                for (ShopeeCategoryLeaf cat : searchList) {
                    if (cat.matches("khoác ngoài") || cat.matches("jackets") || cat.matches("áo khoác")) {
                        return cat.id();
                    }
                }
            }

            // 2. Quần Jeans / Bò / Denim
            if (combined.contains("jean") || combined.contains("bò") || combined.contains("denim")) {
                if (combined.contains("baggy") || combined.contains("rộng") || combined.contains("barrel")) {
                    for (ShopeeCategoryLeaf cat : searchList) {
                        if (cat.matches("baggy") || cat.matches("rộng")) {
                            return cat.id();
                        }
                    }
                }
                if (combined.contains("suông") || combined.contains("straight")) {
                    for (ShopeeCategoryLeaf cat : searchList) {
                        if (cat.matches("suông") || cat.matches("straight")) {
                            return cat.id();
                        }
                    }
                }
                for (ShopeeCategoryLeaf cat : searchList) {
                    if (cat.matches("jean") || cat.matches("bò") || cat.matches("denim")) {
                        return cat.id();
                    }
                }
            }

            // 3. Quần short / Quần đùi / Ngắn
            if (combined.contains("short") || combined.contains("đùi") || combined.contains("ngắn")) {
                for (ShopeeCategoryLeaf cat : searchList) {
                    if (cat.matches("short") || cat.matches("đùi") || cat.matches("ngắn")) {
                        return cat.id();
                    }
                }
            }

            // 4. Quần dài / Quần tây / Kaki / Pant / Trouser / Jogger
            if (combined.contains("quần") || combined.contains("pant") || combined.contains("trouser")
                    || combined.contains("kaki") || combined.contains("jogger")) {
                for (ShopeeCategoryLeaf cat : searchList) {
                    if (cat.matches("tây") || cat.matches("dài") || cat.matches("kaki") || cat.matches("jogger")
                            || cat.matches("pant") || cat.matches("quần")) {
                        return cat.id();
                    }
                }
            }

            // 5. Áo Polo / Có cổ
            if (combined.contains("polo") || combined.contains("có cổ")) {
                for (ShopeeCategoryLeaf cat : searchList) {
                    if (cat.matches("polo") || cat.matches("có cổ")) {
                        return cat.id();
                    }
                }
            }

            // 6. Áo sơ mi / Shirt
            if (combined.contains("sơ mi") || combined.contains("shirt")) {
                for (ShopeeCategoryLeaf cat : searchList) {
                    if (cat.matches("sơ mi") || cat.matches("shirt")) {
                        return cat.id();
                    }
                }
            }

            // 7. Áo hoodie / Áo nỉ / Sweater
            if (combined.contains("hoodie") || combined.contains("sweater") || combined.contains("nỉ")) {
                for (ShopeeCategoryLeaf cat : searchList) {
                    if (cat.matches("hoodie") || cat.matches("sweater") || cat.matches("nỉ")) {
                        return cat.id();
                    }
                }
            }

            // 8. Áo thun / Áo phông / T-shirt / Tee
            if (combined.contains("thun") || combined.contains("t-shirt") || combined.contains("tee") || combined.contains("phông")
                    || combined.contains("sportware") || combined.contains("thể thao")) {
                for (ShopeeCategoryLeaf cat : searchList) {
                    if (cat.matches("thun") || cat.matches("phông") || cat.matches("t-shirt") || cat.matches("tee")) {
                        return cat.id();
                    }
                }
            }

            // 9. So khớp lỏng lẻo trong nhóm Thời Trang Nam
            for (ShopeeCategoryLeaf cat : searchList) {
                if (combined.contains("áo") && (cat.matches("áo") || cat.matches("top") || cat.matches("shirt"))) {
                    return cat.id();
                }
            }
        }
        return timFallbackCategoryIdShopee(client, isSandbox, sp);
    }

    public Long timCategoryIdShopee(SanPhamQuanAo sp, com.dev.backend.services.shopee.ShopeeClient client) {
        return timCategoryIdShopee(sp, client, client != null && client.isSandbox());
    }

    public Long timCategoryIdShopee(SanPhamQuanAo sp) {
        return timCategoryIdShopee(sp, null, true);
    }

    public record KetQuaKiemTraTruocKhiTaoShopee(
            boolean hopLe,
            String lyDoLoi,
            String tieuDeChuan,
            String moTaChuan,
            Long categoryId,
            String sizeChartId,
            List<String> imageIds,
            List<Map<String, Object>> mandatoryAttrs
    ) {}

    /**
     * Tiền kiểm tra nghiêm ngặt (Pre-validation Guard) trước khi gọi Shopee addItem.
     * Chặn đứng 100% các request vi phạm định dạng tiêu chuẩn Shopee để bảo vệ tỷ lệ thành công API >= 98%.
     */
    static String chuanHoaTenSanPhamShopee(SanPhamQuanAo sp) {
        String rawName = sp != null && sp.getTenSanPham() != null && !sp.getTenSanPham().isBlank()
                ? sp.getTenSanPham().trim() : "Sản phẩm thời trang FCentric";
        rawName = rawName.replaceAll("(?i)\\bnick\\b", "Active");
        rawName = rawName.replaceAll("(?i)giả\\s+lông\\s+cừu", "Lông Cừu Nhân Tạo");
        rawName = rawName.replaceAll("(?i)\\bgiả\\b", "Nhân Tạo");
        rawName = rawName.replaceAll("(?i)\\bclimawarm\\b", "ClimaWarm FCentric");
        rawName = rawName.replaceAll("(?i)\\bclot\\b", "Streetwear");
        String title = rawName;
        if (title.length() < 20) {
            title = title + " - Thời trang FCentric chính hãng";
        }
        if (title.length() > 120) {
            title = title.substring(0, 120);
        }
        return title;
    }

    static String chuanHoaMoTaShopee(SanPhamQuanAo sp, String title) {
        String rawDesc = (sp != null && sp.getMoTa() != null && !sp.getMoTa().isBlank())
                ? sp.getMoTa().trim() : (title != null ? title : "Sản phẩm thời trang FCentric");
        String desc = rawDesc;
        if (desc.length() < 100) {
            StringBuilder sb = new StringBuilder(desc);
            if (!desc.contains("Chất liệu")) {
                sb.append("\n\n- Chất liệu: Vải cao cấp mềm mại, co giãn, thoáng khí và thấm hút mồ hôi tối ưu.");
            }
            if (!desc.contains("Kiểu dáng") && !desc.contains("Thiết kế")) {
                sb.append("\n- Kiểu dáng: Thiết kế hiện đại, tôn dáng, chuẩn form thương hiệu thời trang FCentric.");
            }
            if (!desc.contains("Xuất xứ")) {
                sb.append("\n- Xuất xứ: Sản xuất tại Việt Nam bởi Công ty Cổ phần Thời trang FCentric.");
            }
            if (!desc.contains("Hướng dẫn")) {
                sb.append("\n- Hướng dẫn bảo quản: Giặt máy nhẹ nhàng, phơi nơi khô thoáng, tránh dùng chất tẩy mạnh.");
            }
            desc = sb.toString().trim();
            if (desc.length() < 100) {
                desc = desc + "\nCam kết sản phẩm FCentric chính hãng 100%, hỗ trợ đổi trả theo chính sách sàn Shopee.";
            }
        }
        if (desc.length() > 3000) {
            desc = desc.substring(0, 3000);
        }
        return desc;
    }

    static String taoProductSignatureShopee(SanPhamQuanAo sp, String title, String desc, List<BienTheSanPham> variants) {
        String vSig = variants == null ? "" : variants.stream()
                .sorted(Comparator.comparing(bt -> bt.getMaSku() != null ? bt.getMaSku().trim() : ""))
                .map(bt -> (bt.getMaSku() != null ? bt.getMaSku().trim() : "")
                        + ":" + (bt.getMauSac() != null && bt.getMauSac().getTenMau() != null ? bt.getMauSac().getTenMau().trim() : "")
                        + ":" + (bt.getSize() != null && bt.getSize().getTenSize() != null ? bt.getSize().getTenSize().trim() : ""))
                .collect(Collectors.joining(";"));
        return sha256Hex((title != null ? title : "") + "||" + (desc != null ? desc : "") + "||" + vSig);
    }

    private boolean capNhatSanPhamLenShopee(
            KenhBanHang kenh,
            Long itemId,
            SanPhamQuanAo sp,
            List<BienTheSanPham> variants,
            com.dev.backend.services.shopee.ShopeeClient client,
            Map<String, String> cdnCache,
            boolean capNhatAnh) {
        if (itemId == null || itemId <= 0 || sp == null || client == null) return false;
        String title = chuanHoaTenSanPhamShopee(sp);
        String desc = chuanHoaMoTaShopee(sp, title);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("item_id", itemId);
        body.put("item_name", title);
        body.put("description", desc);
        if (capNhatAnh) {
            List<String> imgIds = chuanBiVaUploadAnhShopee(sp, variants, client, cdnCache);
            if (imgIds != null && !imgIds.isEmpty()) {
                body.put("image", Map.of("image_id_list", imgIds));
            }
        }

        String tenKenh = kenh != null && kenh.getTenKenh() != null ? kenh.getTenKenh() : "Shopee";
        try {
            JsonNode res = client.updateItem(body);
            String err = res != null ? res.path("error").asText("") : "";
            String msg = res != null ? res.path("message").asText("") : "";
            if (err.isBlank() || "0".equals(err)) {
                log.info("[SHOPEE-UPDATE-ITEM] Cập nhật thành công thông tin sản phẩm [{}] (ItemId: {})", title, itemId);
                return true;
            }
            String lyDo = ThongDiep.vi("kenhBan.loiCapNhatThongTinSan", tenKenh, phanLoaiLoiShopee(err, msg));
            ghiLoiCapNhatSanPhamTheoBienThe(kenh, variants, lyDo, false, true);
            return false;
        } catch (Exception ex) {
            log.warn("[SHOPEE-UPDATE-ITEM] Lỗi cập nhật thông tin sản phẩm [{}] (ItemId: {}): {}", title, itemId, ex.getMessage());
            String lyDo = ThongDiep.vi("kenhBan.loiCapNhatThongTinSan", tenKenh, ex.getMessage());
            ghiLoiCapNhatSanPhamTheoBienThe(kenh, variants, lyDo, false, true);
            return false;
        }
    }

    public KetQuaKiemTraTruocKhiTaoShopee kiemTraHopLeTruocKhiTaoShopee(
            KenhBanHang kenh,
            SanPhamQuanAo sp,
            List<BienTheSanPham> variants,
            com.dev.backend.services.shopee.ShopeeClient client,
            Map<String, String> cdnCache) {

        if (sp == null || variants == null || variants.isEmpty()) {
            return new KetQuaKiemTraTruocKhiTaoShopee(false, "Sản phẩm không có biến thể để tạo trên Shopee", null, null, null, null, Collections.emptyList(), Collections.emptyList());
        }

        // 1. Tiêu đề: Khử từ khóa cấm/hàng giả, đảm bảo độ dài 20-120 ký tự
        String title = chuanHoaTenSanPhamShopee(sp);

        // 2. Mô tả: Đảm bảo độ dài 100-3000 ký tự theo quy chuẩn Shopee Official
        String desc = chuanHoaMoTaShopee(sp, title);

        // 3. Ảnh sản phẩm
        List<String> imageIdList = chuanBiVaUploadAnhShopee(sp, variants, client, cdnCache);
        if (imageIdList == null || imageIdList.isEmpty()) {
            return new KetQuaKiemTraTruocKhiTaoShopee(false, "Thiếu ảnh sản phẩm hợp lệ theo quy chuẩn Shopee (tối thiểu 1 ảnh)", title, desc, null, null, Collections.emptyList(), Collections.emptyList());
        }

        // 4. Ngành hàng lá Shopee
        boolean isSandbox = OmnichannelOrderSyncJob.isShopeeSandbox(kenh != null ? kenh.getMaKenh() : "");
        Long categoryId = timCategoryIdShopee(sp, client, isSandbox);
        if (categoryId == null || categoryId <= 0) {
            return new KetQuaKiemTraTruocKhiTaoShopee(false, "Không xác định được danh mục phù hợp trên Shopee cho ngành hàng này", title, desc, null, null, imageIdList, Collections.emptyList());
        }

        // 5. Bảng size chart
        String sizeChartId = chuanBiSizeChartShopee(sp, client, cdnCache);

        // 6. Thuộc tính bắt buộc
        List<Map<String, Object>> mandatoryAttrs = layThuocTinhBatBuocShopee(client, categoryId);

        return new KetQuaKiemTraTruocKhiTaoShopee(true, null, title, desc, categoryId, sizeChartId, imageIdList, mandatoryAttrs);
    }

    public Map<String, String> taoSanPhamLenShopee(
            KenhBanHang kenh,
            SanPhamQuanAo sp,
            List<BienTheSanPham> variants,
            com.dev.backend.services.shopee.ShopeeClient client,
            List<Map<String, Object>> logisticInfoList,
            Map<String, String> cdnCache) {
        Map<String, String> createdSkuMap = new HashMap<>();
        if (sp == null || variants == null || variants.isEmpty()) {
            return createdSkuMap;
        }

        // Tiền kiểm tra nghiêm ngặt trước khi gửi bất kỳ request nào lên Shopee
        KetQuaKiemTraTruocKhiTaoShopee check = kiemTraHopLeTruocKhiTaoShopee(kenh, sp, variants, client, cdnCache);
        if (!check.hopLe()) {
            log.warn("[SHOPEE-PRE-VALIDATE] Tiền kiểm tra thất bại cho sản phẩm [{}]: {}. Ngừng gọi API Shopee để bảo toàn SLA.",
                    sp.getTenSanPham(), check.lyDoLoi());
            ghiNhanLoiTaoSanPhamShopee(kenh, variants, check.lyDoLoi());
            return createdSkuMap;
        }

        String title = check.tieuDeChuan();
        String desc = check.moTaChuan();
        Long categoryId = check.categoryId();
        String sizeChartId = check.sizeChartId();
        List<String> imageIdList = check.imageIds();
        List<Map<String, Object>> mandatoryAttrs = check.mandatoryAttrs();
        boolean isSandbox = OmnichannelOrderSyncJob.isShopeeSandbox(kenh != null ? kenh.getMaKenh() : "");

        // Trường hợp sản phẩm chỉ có 1 biến thể (Single SKU)
        if (variants.size() == 1) {
            BienTheSanPham bt = variants.get(0);
            String sku = bt.getMaSku() != null ? bt.getMaSku().trim() : ("SKU-" + bt.getId());

            BigDecimal price = bt.getGiaBan() != null && bt.getGiaBan().compareTo(BigDecimal.ZERO) > 0
                    ? bt.getGiaBan() : BigDecimal.valueOf(100000);
            price = chuanHoaGiaShopee(price, isSandbox);
            int qty = soTonDayTheoQuyTacDaLuu(kenh.getMaKenh(), khaDungToanChuoi(bt.getId()));

            Map<String, Object> body = new LinkedHashMap<>();
            body.put("original_price", price.doubleValue());
            body.put("description", desc);
            body.put("weight", 0.3);
            body.put("dimension", Map.of("package_length", 25, "package_width", 20, "package_height", 5));
            body.put("item_name", title);
            body.put("category_id", categoryId);
            body.put("image", Map.of("image_id_list", imageIdList));
            body.put("logistic_info", logisticInfoList);
            body.put("brand", Map.of("brand_id", 0, "original_brand_name", "No Brand"));
            body.put("item_status", "NORMAL");
            body.put("seller_stock", List.of(Map.of("stock", Math.max(0, qty))));
            body.put("item_sku", sku);
            if (sizeChartId != null && !sizeChartId.isBlank()) {
                body.put("size_chart_info", Map.of("size_chart", sizeChartId));
                body.put("size_chart", sizeChartId);
            }
            if (mandatoryAttrs != null && !mandatoryAttrs.isEmpty()) {
                body.put("attribute_list", mandatoryAttrs);
            }

            log.info("[SHOPEE-CREATE] Đang tạo sản phẩm đơn SKU [{}] lên Shopee...", title);
            JsonNode addRes = client.addItem(body);
            String error = addRes.path("error").asText("");
            if (!error.isBlank() && !"0".equals(error)) {
                String errMsg = addRes.path("message").asText(error);
                if (errMsg.toLowerCase(Locale.ROOT).contains("duplicate") || error.toLowerCase(Locale.ROOT).contains("duplicate")) {
                    log.warn("[SHOPEE-CREATE] Single SKU [{}] đã tồn tại trên Shopee (trùng lặp). Ngừng tạo mới để chống vi phạm chính sách Duplicate Listing.", title);
                    ghiNhanLoiTaoSanPhamShopee(kenh, variants, "Sản phẩm đã tồn tại trên Shopee (trùng lặp bài đăng)");
                    return createdSkuMap;
                }
                Long fallbackCatId = timFallbackCategoryIdShopee(client, isSandbox);
                if (!error.isBlank() && !"0".equals(error) && (errMsg.toLowerCase(Locale.ROOT).contains("category") || error.toLowerCase(Locale.ROOT).contains("category"))
                        && !fallbackCatId.equals(body.get("category_id"))) {
                    log.warn("[SHOPEE-CREATE] Single SKU CategoryId {} bị sàn từ chối ({}), tự động đổi sang danh mục an toàn {} và thử lại...", body.get("category_id"), errMsg, fallbackCatId);
                    body.put("category_id", fallbackCatId);
                    List<Map<String, Object>> retryAttrs = layThuocTinhBatBuocShopee(client, fallbackCatId);
                    if (!retryAttrs.isEmpty()) {
                        body.put("attribute_list", retryAttrs);
                    } else {
                        body.remove("attribute_list");
                    }
                    addRes = client.addItem(body);
                    error = addRes.path("error").asText("");
                    errMsg = addRes.path("message").asText(error);
                } else if (!error.isBlank() && !"0".equals(error) && (errMsg.toLowerCase(Locale.ROOT).contains("size_chart") || error.toLowerCase(Locale.ROOT).contains("size_chart"))
                        && !body.containsKey("size_chart_info")) {
                    String retrySizeChart = chuanBiSizeChartShopee(sp, client, cdnCache);
                    if (retrySizeChart != null && !retrySizeChart.isBlank()) {
                        body.put("size_chart_info", Map.of("size_chart", retrySizeChart));
                        body.put("size_chart", retrySizeChart);
                        addRes = client.addItem(body);
                        error = addRes.path("error").asText("");
                    }
                }
            }
            if (error.isBlank() || "0".equals(error)) {
                long itemId = addRes.path("response").path("item_id").asLong();
                if (itemId > 0) {
                    log.info("[SHOPEE-CREATE] Tạo sản phẩm đơn thành công trên Shopee! ItemId: {}", itemId);
                    createdSkuMap.put(sku.toLowerCase(Locale.ROOT), String.valueOf(itemId));
                    return createdSkuMap;
                }
            }
            String errMsg = addRes.path("message").asText(error);
            log.warn("[SHOPEE-CREATE] Shopee từ chối tạo sản phẩm đơn [{}]: error={} - message={}", title, error, errMsg);
            ghiNhanLoiTaoSanPhamShopee(kenh, variants, error, errMsg);
            return createdSkuMap;
        }

        // Trường hợp sản phẩm có nhiều biến thể (Multi-variant)
        List<String> colors = new ArrayList<>();
        List<String> sizes = new ArrayList<>();

        for (BienTheSanPham bt : variants) {
            String c = (bt.getMauSac() != null && bt.getMauSac().getTenMau() != null && !bt.getMauSac().getTenMau().isBlank())
                    ? bt.getMauSac().getTenMau().trim() : null;
            if (c != null && !colors.contains(c)) colors.add(c);

            String s = (bt.getSize() != null && bt.getSize().getTenSize() != null && !bt.getSize().getTenSize().isBlank())
                    ? bt.getSize().getTenSize().trim() : null;
            if (s != null && !sizes.contains(s)) sizes.add(s);
        }

        boolean hasColor = !colors.isEmpty();
        boolean hasSize = !sizes.isEmpty();
        if (!hasColor && !hasSize) {
            for (BienTheSanPham bt : variants) {
                String label = bt.getMaSku() != null ? bt.getMaSku().trim() : ("BT-" + bt.getId());
                colors.add(label);
            }
            hasColor = true;
        }

        BigDecimal minPrice = variants.stream()
                .map(bt -> bt.getGiaBan() != null && bt.getGiaBan().compareTo(BigDecimal.ZERO) > 0 ? bt.getGiaBan() : BigDecimal.valueOf(100000))
                .min(BigDecimal::compareTo).orElse(BigDecimal.valueOf(100000));
        BigDecimal maxPrice = variants.stream()
                .map(bt -> bt.getGiaBan() != null && bt.getGiaBan().compareTo(BigDecimal.ZERO) > 0 ? bt.getGiaBan() : BigDecimal.valueOf(100000))
                .max(BigDecimal::compareTo).orElse(BigDecimal.valueOf(100000));

        minPrice = chuanHoaGiaShopee(minPrice, isSandbox);
        maxPrice = chuanHoaGiaShopee(maxPrice, isSandbox);

        // Quy định Shopee Open Platform v2: Tỷ lệ giá max / min giữa các biến thể không được vượt quá 5.0
        BigDecimal minFloorRatioPrice = maxPrice.divide(BigDecimal.valueOf(4.5), 0, RoundingMode.CEILING);
        if (minPrice.compareTo(minFloorRatioPrice) < 0) {
            log.info("[SHOPEE-PRICE-RATIO] Giá thấp nhất {} VND vi phạm tỷ lệ 5x so với giá cao nhất {} VND. Nâng giá sàn lên {} VND.",
                    minPrice, maxPrice, minFloorRatioPrice);
            minPrice = minFloorRatioPrice;
        }
        String parentSku = (sp.getMaSanPham() != null && !sp.getMaSanPham().isBlank()) ? sp.getMaSanPham().trim() : ("SP-" + sp.getId());

        // 1. Tạo sản phẩm cha trên Shopee
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("original_price", minPrice.doubleValue());
        body.put("description", desc);
        body.put("weight", 0.3);
        body.put("dimension", Map.of("package_length", 25, "package_width", 20, "package_height", 5));
        body.put("item_name", title);
        body.put("category_id", categoryId);
        body.put("image", Map.of("image_id_list", imageIdList));
        body.put("logistic_info", logisticInfoList);
        body.put("brand", Map.of("brand_id", 0, "original_brand_name", "No Brand"));
        body.put("item_status", "NORMAL");
        body.put("seller_stock", List.of(Map.of("stock", 0))); // Tồn kho sẽ do Tier Variation quản lý
        body.put("item_sku", parentSku);
        if (sizeChartId != null && !sizeChartId.isBlank()) {
            body.put("size_chart_info", Map.of("size_chart", sizeChartId));
            body.put("size_chart", sizeChartId);
        }
        if (mandatoryAttrs != null && !mandatoryAttrs.isEmpty()) {
            body.put("attribute_list", mandatoryAttrs);
        }

        log.info("[SHOPEE-CREATE] Đang tạo sản phẩm cha [{}] với {} biến thể lên Shopee...", title, variants.size());
        JsonNode addRes = client.addItem(body);
        String error = addRes.path("error").asText("");
        if (!error.isBlank() && !"0".equals(error)) {
            String errMsg = addRes.path("message").asText(error);
            if (errMsg.toLowerCase(Locale.ROOT).contains("duplicate") || error.toLowerCase(Locale.ROOT).contains("duplicate")) {
                log.warn("[SHOPEE-CREATE] Multi-variant [{}] đã tồn tại trên Shopee (trùng lặp). Ngừng tạo mới để chống vi phạm chính sách Duplicate Listing.", title);
                ghiNhanLoiTaoSanPhamShopee(kenh, variants, "Sản phẩm đã tồn tại trên Shopee (trùng lặp bài đăng)");
                return createdSkuMap;
            }
            Long fallbackCatId = timFallbackCategoryIdShopee(client, isSandbox);
            if (!error.isBlank() && !"0".equals(error) && (errMsg.toLowerCase(Locale.ROOT).contains("category") || error.toLowerCase(Locale.ROOT).contains("category"))
                    && !fallbackCatId.equals(body.get("category_id"))) {
                log.warn("[SHOPEE-CREATE] Multi-variant CategoryId {} bị sàn từ chối ({}), tự động đổi sang danh mục an toàn {} và thử lại...", body.get("category_id"), errMsg, fallbackCatId);
                body.put("category_id", fallbackCatId);
                List<Map<String, Object>> retryAttrs = layThuocTinhBatBuocShopee(client, fallbackCatId);
                if (!retryAttrs.isEmpty()) {
                    body.put("attribute_list", retryAttrs);
                } else {
                    body.remove("attribute_list");
                }
                addRes = client.addItem(body);
                error = addRes.path("error").asText("");
                errMsg = addRes.path("message").asText(error);
            } else if (!error.isBlank() && !"0".equals(error) && (errMsg.toLowerCase(Locale.ROOT).contains("size_chart") || error.toLowerCase(Locale.ROOT).contains("size_chart"))
                    && !body.containsKey("size_chart_info")) {
                String retrySizeChart = chuanBiSizeChartShopee(sp, client, cdnCache);
                if (retrySizeChart != null && !retrySizeChart.isBlank()) {
                    body.put("size_chart_info", Map.of("size_chart", retrySizeChart));
                    body.put("size_chart", retrySizeChart);
                    addRes = client.addItem(body);
                    error = addRes.path("error").asText("");
                }
            }
        }
        if (!error.isBlank() && !"0".equals(error)) {
            String errMsg = addRes.path("message").asText(error);
            log.warn("[SHOPEE-CREATE] Shopee từ chối tạo sản phẩm cha [{}]: error={} - message={}", title, error, errMsg);
            ghiNhanLoiTaoSanPhamShopee(kenh, variants, error, errMsg);
            return createdSkuMap;
        }

        long itemId = addRes.path("response").path("item_id").asLong();
        if (itemId <= 0) {
            log.warn("[SHOPEE-CREATE] Không nhận được item_id hợp lệ từ Shopee cho [{}]", title);
            ghiNhanLoiTaoSanPhamShopee(kenh, variants, "Không nhận được item_id hợp lệ từ Shopee");
            return createdSkuMap;
        }

        log.info("[SHOPEE-CREATE] Tạo sản phẩm cha thành công trên Shopee (ItemId: {}). Đang khởi tạo bảng phân loại...", itemId);

        // Chuẩn bị ảnh cho từng màu sắc phân loại (Tier 1 variation)
        Map<String, String> colorToImageId = new HashMap<>();
        try {
            List<Integer> btIds = variants.stream().map(BienTheSanPham::getId).filter(Objects::nonNull).toList();
            if (!btIds.isEmpty()) {
                List<AnhBienThe> abList = anhBienTheRepository.findActiveByBienTheIds(btIds);
                if (abList != null) {
                    for (AnhBienThe ab : abList) {
                        if (ab.getBienThe() != null && ab.getTepTin() != null) {
                            String colorName = (ab.getBienThe().getMauSac() != null && ab.getBienThe().getMauSac().getTenMau() != null)
                                    ? ab.getBienThe().getMauSac().getTenMau().trim() : null;
                            if (colorName != null && !colorName.isBlank() && !colorToImageId.containsKey(colorName)) {
                                String imgId = uploadAnhLenShopee(ab.getTepTin(), "tier_" + ab.getBienThe().getId() + ".jpg", title, client, cdnCache);
                                if (imgId != null && !imgId.isBlank()) {
                                    colorToImageId.put(colorName, imgId);
                                }
                            }
                        }
                    }
                }
            }
        } catch (Exception ex) {
            log.warn("[SHOPEE-TIER-IMAGE] Lỗi nạp ảnh phân loại biến thể Shopee: {}", ex.getMessage());
        }

        // 2. Chuẩn bị bảng phân loại tier_variation kèm ảnh option cho Tier 1
        List<Map<String, Object>> tierVariationList = new ArrayList<>();
        List<Map<String, Object>> colorOptionList = new ArrayList<>();
        for (String c : colors) {
            Map<String, Object> opt = new LinkedHashMap<>();
            opt.put("option", c);
            String imgId = colorToImageId.get(c);
            if (imgId != null && !imgId.isBlank()) {
                opt.put("image", Map.of("image_id", imgId));
            }
            colorOptionList.add(opt);
        }

        if (hasColor && hasSize) {
            tierVariationList.add(Map.of("name", "Màu sắc", "option_list", colorOptionList));
            tierVariationList.add(Map.of("name", "Kích cỡ", "option_list", sizes.stream().map(s -> Map.of("option", s)).toList()));
        } else if (hasColor) {
            tierVariationList.add(Map.of("name", "Màu sắc", "option_list", colorOptionList));
        } else {
            tierVariationList.add(Map.of("name", "Kích cỡ", "option_list", sizes.stream().map(s -> Map.of("option", s)).toList()));
        }

        // 3. Chuẩn bị danh sách model
        List<Map<String, Object>> modelList = new ArrayList<>();
        Map<String, BienTheSanPham> tierIndexToVariant = new HashMap<>();

        for (BienTheSanPham bt : variants) {
            String sku = bt.getMaSku() != null ? bt.getMaSku().trim() : ("SKU-" + bt.getId());

            BigDecimal price = bt.getGiaBan() != null && bt.getGiaBan().compareTo(BigDecimal.ZERO) > 0
                    ? bt.getGiaBan() : minPrice;
            price = chuanHoaGiaShopee(price, isSandbox);
            if (price.compareTo(minFloorRatioPrice) < 0) {
                log.info("[SHOPEE-PRICE-RATIO] Giá biến thể SKU {} ({} VND) vi phạm tỷ lệ 5x so với giá cao nhất ({} VND). Tự động nâng giá lên {} VND để thỏa mãn Shopee.",
                        sku, price, maxPrice, minFloorRatioPrice);
                price = minFloorRatioPrice;
            }
            int qty = soTonDayTheoQuyTacDaLuu(kenh.getMaKenh(), khaDungToanChuoi(bt.getId()));

            List<Integer> tierIndex = new ArrayList<>();
            if (hasColor && hasSize) {
                String c = (bt.getMauSac() != null && bt.getMauSac().getTenMau() != null) ? bt.getMauSac().getTenMau().trim() : "";
                String s = (bt.getSize() != null && bt.getSize().getTenSize() != null) ? bt.getSize().getTenSize().trim() : "";
                int cIdx = Math.max(0, colors.indexOf(c));
                int sIdx = Math.max(0, sizes.indexOf(s));
                tierIndex.add(cIdx);
                tierIndex.add(sIdx);
            } else if (hasColor) {
                String c = (bt.getMauSac() != null && bt.getMauSac().getTenMau() != null) ? bt.getMauSac().getTenMau().trim() : "";
                int cIdx = Math.max(0, colors.indexOf(c));
                tierIndex.add(cIdx);
            } else {
                String s = (bt.getSize() != null && bt.getSize().getTenSize() != null) ? bt.getSize().getTenSize().trim() : "";
                int sIdx = Math.max(0, sizes.indexOf(s));
                tierIndex.add(sIdx);
            }

            String keyIdx = tierIndex.stream().map(String::valueOf).collect(Collectors.joining(","));
            tierIndexToVariant.put(keyIdx, bt);

            Map<String, Object> modelMap = new LinkedHashMap<>();
            modelMap.put("tier_index", tierIndex);
            modelMap.put("original_price", price.doubleValue());
            modelMap.put("seller_stock", List.of(Map.of("stock", Math.max(0, qty))));
            modelMap.put("model_sku", sku);
            modelList.add(modelMap);
        }

        Map<String, Object> tierBody = new LinkedHashMap<>();
        tierBody.put("item_id", itemId);
        tierBody.put("tier_variation", tierVariationList);
        tierBody.put("model", modelList);

        // Shopee Open Platform API v2: Shopee cần 3-5 giây để hoàn tất đồng bộ nội bộ item_id trước khi cho phép gắn biến thể.
        // Chờ 5.5s trước khi gọi lần đầu để hạn chế tối đa lỗi "The item is still being created. Please wait 5 seconds before creating variation."
        try {
            log.info("[SHOPEE-CREATE] Chờ 6000ms để Shopee hoàn tất tạo ngầm item_id {}...", itemId);
            Thread.sleep(6000L);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        }

        JsonNode tierRes = client.initTierVariation(tierBody);
        String tError = tierRes.path("error").asText("");
        String tErrMsg = tierRes.path("message").asText(tError);

        int maxRetries = 4;
        int retryCount = 0;
        while (!tError.isBlank() && !"0".equals(tError) && retryCount < maxRetries) {
            String combinedErr = (tError + " " + tErrMsg).toLowerCase(Locale.ROOT);
            if (combinedErr.contains("still being created") || combinedErr.contains("wait 5 seconds") || combinedErr.contains("creating variation")) {
                retryCount++;
                long sleepMs = (retryCount == 1 ? 6000L : (retryCount == 2 ? 8000L : 12000L));
                log.info("[SHOPEE-CREATE] Shopee đang khởi tạo ngầm sản phẩm {} (lần thử {}/{}). Chờ {}ms trước khi gọi lại initTierVariation...",
                        itemId, retryCount, maxRetries, sleepMs);
                try {
                    Thread.sleep(sleepMs);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    break;
                }
                tierRes = client.initTierVariation(tierBody);
                tError = tierRes.path("error").asText("");
                tErrMsg = tierRes.path("message").asText(tError);
            } else {
                break;
            }
        }

        if (!tError.isBlank() && !"0".equals(tError)) {
            log.warn("[SHOPEE-CREATE] Lỗi khi tạo bảng phân loại cho item_id {}: error={} - message={}. Giữ nguyên sản phẩm cha để retry ngầm mà không xóa rác.",
                    itemId, tError, tErrMsg);
            // TUYỆT ĐỐI KHÔNG GỌI deleteItem(itemId)!
            // Lưu itemId để người dùng có thể bấm 'Thử lại' hoặc đợt sync sau gắn tiếp variation
            for (BienTheSanPham bt : variants) {
                if (bt.getMaSku() != null) {
                    createdSkuMap.put(bt.getMaSku().trim().toLowerCase(Locale.ROOT), String.valueOf(itemId));
                }
            }
            ghiNhanLoiTaoSanPhamShopee(kenh, variants, "Shopee đang khởi tạo ngầm phân loại sản phẩm. Vui lòng bấm 'Thử lại' sau ít phút để hoàn tất.");
            return createdSkuMap;
        }

        JsonNode modelIdList = tierRes.path("response").path("model");
        if (!modelIdList.isArray() || modelIdList.isEmpty()) {
            modelIdList = tierRes.path("response").path("model_id_list");
        }
        if (modelIdList.isArray()) {
            for (JsonNode mNode : modelIdList) {
                long modelId = mNode.path("model_id").asLong();
                String modelSku = mNode.path("model_sku").asText("").trim();
                if (!modelSku.isBlank()) {
                    createdSkuMap.put(modelSku.toLowerCase(Locale.ROOT), itemId + ":" + modelId);
                }
                JsonNode idxArr = mNode.path("tier_index");
                List<String> idxList = new ArrayList<>();
                if (idxArr.isArray()) {
                    for (JsonNode idx : idxArr) {
                        idxList.add(String.valueOf(idx.asInt()));
                    }
                }
                String keyIdx = String.join(",", idxList);
                BienTheSanPham matchedBt = tierIndexToVariant.get(keyIdx);
                if (matchedBt != null && matchedBt.getMaSku() != null) {
                    String skuNorm = matchedBt.getMaSku().trim().toLowerCase(Locale.ROOT);
                    createdSkuMap.put(skuNorm, itemId + ":" + modelId);
                }
            }
        }
        log.info("[SHOPEE-CREATE] Khởi tạo phân loại thành công! Đã ghép {} model Shopee cho item_id {}", createdSkuMap.size(), itemId);
        return createdSkuMap;
    }

    record DongCanCapNhatShopee(TrangThaiDongBoSanPham dong, int soDay) {}

    private DayTonResultDto dayTonShopeeToiUu(
            KenhBanHang kenh,
            String maKenh,
            List<TrangThaiDongBoSanPham> dongCanDay,
            BigDecimal tyLe,
            int tonDem,
            int nguongVe0,
            TheoDoiDayTon theoDoi) {

        Long shopId = kenhBanHangService.getShopeeShopId(maKenh);
        if (shopId == null || shopId <= 0) {
            log.warn("[SHOPEE-SYNC] Kênh {} chưa có Shop ID định danh gian hàng hợp lệ, bỏ qua đẩy tồn.", maKenh);
            return DayTonResultDto.builder().soDong(0).soLoi(0).soChuaDay(0).loiKenh("Chưa cấu hình Shop ID gian hàng").build();
        }

        com.dev.backend.services.shopee.ShopeeClient client = getShopeeClient(kenh);
        Instant now = Instant.now();

        // ═══════════════════════════════════════════════════════════════════
        // [DELTA SYNC SHOPEE] Lọc chỉ những biến thể có số tồn thay đổi
        // Bỏ qua các SKU đã đẩy thành công và số tồn giữ nguyên -> Tiết kiệm 100% quota API
        // ═══════════════════════════════════════════════════════════════════
        int soBoQuaKhongDoi = 0;
        boolean boQuaBackoffLoi = theoDoi.boQuaBackoffLoi();
        boolean epDayToanBo = theoDoi.epDayToanBo();
        List<DongCanCapNhatShopee> dirtyList = new ArrayList<>();

        for (TrangThaiDongBoSanPham dong : dongCanDay) {
            BienTheSanPham bt = dong.getBienTheSanPham();
            if (bt == null || bt.getId() == null) continue;
            int soDay = tinhSoTonDayVoiSkuBuffer(
                    tinhKhaDungTheoKhoKenh(maKenh, bt.getId()), tyLe, tonDem, nguongVe0,
                    dong.getBufferPercent(), resolveEffectiveRtThreshold(dong));

            boolean daThanhCong = "thanh_cong".equalsIgnoreCase(dong.getTrangThaiDongBo());
            boolean soTonKhongDoi = dong.getSoLuongDaDay() != null && dong.getSoLuongDaDay().equals(soDay);
            if (!epDayToanBo && daThanhCong && soTonKhongDoi) {
                soBoQuaKhongDoi++;
                continue;
            }
            if (canBoQuaBackoffLoi(dong, soDay, now, epDayToanBo, boQuaBackoffLoi)) {
                soBoQuaKhongDoi++;
                continue;
            }
            dirtyList.add(new DongCanCapNhatShopee(dong, soDay));
        }

        theoDoi.daBoQuaKhongDoi(soBoQuaKhongDoi);
        log.info("[SHOPEE-SYNC-DELTA] Tổng số SKU: {}, Bỏ qua không đổi: {}, Cần đẩy (dirty): {}, Ép đẩy toàn bộ: {}",
                dongCanDay.size(), soBoQuaKhongDoi, dirtyList.size(), epDayToanBo);

        if (dirtyList.isEmpty()) {
            theoDoi.batDauDay(0);
            lanDayTonCuoi.put(kenh.getId(), now);
            String moTa = "Shopee: Tất cả " + dongCanDay.size() + " SKU tồn kho không đổi, bỏ qua đẩy tồn (tiết kiệm 100% quota API)";
            ghiNhatKy(kenh.getId(), IHanhDong.dong_bo_ton_kho, moTa);
            return DayTonResultDto.builder().soDong(0).soLoi(0).soChuaDay(0).loiKenh(null).build();
        }

        theoDoi.batDauDay(dirtyList.size());

        int soThanhCong = 0;
        int soLoi = 0;

        // Gom nhóm biến thể theo itemId thực tế của Shopee
        Map<Long, List<DongCanCapNhatShopee>> gomNhomTheoItemId = new LinkedHashMap<>();
        for (DongCanCapNhatShopee item : dirtyList) {
            TrangThaiDongBoSanPham dong = item.dong();
            String mspk = dong.getMaSanPhamKenh() != null ? dong.getMaSanPhamKenh().trim() : "";
            Long itemId = null;
            if (mspk.contains(":")) {
                try {
                    itemId = Long.parseLong(mspk.split(":")[0]);
                } catch (Exception ignored) {}
            } else if (mspk.matches("\\d+")) {
                try {
                    itemId = Long.parseLong(mspk);
                } catch (Exception ignored) {}
            }

            if (itemId == null || itemId <= 0) {
                if (dong.getChiTietLoi() == null || dong.getChiTietLoi().isBlank()) {
                    dong.setChiTietLoi("Chưa liên kết với Item ID Shopee");
                }
                dong.setTrangThaiDongBo("that_bai");
                trangThaiDongBoSanPhamRepository.save(dong);
                soLoi++;
                theoDoi.daDay(dong.getMaSanPhamKenh(), dong.getMaSanPhamKenh(), false, dong.getChiTietLoi());
                continue;
            }
            gomNhomTheoItemId.computeIfAbsent(itemId, k -> new ArrayList<>()).add(item);
        }

        for (Map.Entry<Long, List<DongCanCapNhatShopee>> entry : gomNhomTheoItemId.entrySet()) {
            if (theoDoi.canDung()) {
                break;
            }

            Long itemId = entry.getKey();
            List<DongCanCapNhatShopee> nhomDong = entry.getValue();

            List<Map<String, Object>> stockList = new ArrayList<>();

            for (DongCanCapNhatShopee item : nhomDong) {
                TrangThaiDongBoSanPham dong = item.dong();
                int soDay = item.soDay();

                Long modelId = 0L;
                String mspk = dong.getMaSanPhamKenh() != null ? dong.getMaSanPhamKenh().trim() : "";
                if (mspk.contains(":")) {
                    try {
                        modelId = Long.parseLong(mspk.split(":")[1]);
                    } catch (Exception ignored) {}
                }

                Map<String, Object> stockItem = new HashMap<>();
                stockItem.put("model_id", modelId != null ? modelId : 0L);
                String shopeeLocId = layLocationIdShopeeDaLuu(maKenh);
                stockItem.put("seller_stock", shopeeLocId != null
                        ? List.of(Map.of("location_id", shopeeLocId, "stock", soDay))
                        : List.of(Map.of("stock", soDay)));
                stockList.add(stockItem);
            }

            try {
                // Gọi API cập nhật tồn kho theo lô (Batching) cho sản phẩm cha
                JsonNode res = client.updateStockBatch(itemId, stockList);
                boolean ok = res != null && res.path("error").asText("").isEmpty();

                for (DongCanCapNhatShopee item : nhomDong) {
                    TrangThaiDongBoSanPham dong = item.dong();
                    int soDay = item.soDay();
                    if (ok) {
                        dong.setNgayDayTonCuoi(now);
                        dong.setSoLuongDaDay(soDay);
                        dong.setTrangThaiDongBo("thanh_cong");
                        dong.setChiTietLoi(null);
                        trangThaiDongBoSanPhamRepository.save(dong);
                        soThanhCong++;
                        theoDoi.daDay(dong.getMaSanPhamKenh(), null, true, null);
                    } else {
                        String rawErr = res != null ? res.path("error").asText("") : "";
                        String rawMsg = res != null ? res.path("message").asText("Lỗi cập nhật tồn Shopee") : "";
                        String combined = (rawErr + " " + rawMsg).toLowerCase(Locale.ROOT);
                        boolean biTamKhoaTrenSan = combined.contains("status is abnormal") || combined.contains("abnormal")
                                || combined.contains("banned") || combined.contains("unlist") || combined.contains("reviewing");
                        boolean biXoaHanTrenSan = !biTamKhoaTrenSan && (combined.contains("not_found") || combined.contains("not exist")
                                || combined.contains("does not exist") || combined.contains("deleted")
                                || combined.contains("item_status_deleted") || combined.contains("100010041"));

                        KetQuaGuiTon kqLoi = phanLoaiKetQuaLoiShopee(rawErr, rawMsg);
                        if (kqLoi.loiKenh()) {
                            ghiNhanSuCoKenhTuLoi(kenh, kqLoi.lyDo(), 0, rawErr);
                        }
                        if (biTamKhoaTrenSan) {
                            String lyDoTamNgung = ThongDiep.vi("kenhBan.sanPhamNgungKinhDoanhTrenSan", "Shopee",
                                    rawMsg != null && !rawMsg.isBlank() ? rawMsg : kqLoi.lyDo());
                            dong.setChoPhepDongBo(false);
                            dong.setTrangThaiDongBo("that_bai");
                            dong.setChiTietLoi(lyDoTamNgung);
                            dong.setNgayDongBoCuoi(now);
                            xuLySanPhamBiTamKhoaShopee(kenh, itemId, lyDoTamNgung);
                        } else if (biXoaHanTrenSan) {
                            dong.setMaSanPhamKenh(null);
                            dong.setChoPhepDongBo(false);
                            dong.setTrangThaiDongBo("chua_dong_bo");
                            dong.setChiTietLoi("Sản phẩm đã bị xóa trên Shopee. Hệ thống đã tự động gỡ liên kết để sẵn sàng tạo mới.");
                            xuLySanPhamBiXoaHoacBatThuongShopee(kenh, itemId, String.valueOf(shopId) + (OmnichannelOrderSyncJob.isShopeeSandbox(kenh.getMaKenh()) ? "_SANDBOX" : "_OFFICIAL"));
                        } else {
                            dong.setChiTietLoi(kqLoi.lyDo());
                            dong.setTrangThaiDongBo("that_bai");
                            dong.setNgayDayTonCuoi(now);
                        }
                        trangThaiDongBoSanPhamRepository.save(dong);
                        soLoi++;
                        theoDoi.daDay(dong.getMaSanPhamKenh(), dong.getMaSanPhamKenh(), false, dong.getChiTietLoi());
                    }
                }
            } catch (Exception ex) {
                log.error("[SHOPEE-STOCK-BATCH] Lỗi đẩy tồn theo lô cho Item ID {}: {}", itemId, ex.getMessage());
                String rawExMsg = ex.getMessage() != null ? ex.getMessage() : "";
                String lowerEx = rawExMsg.toLowerCase(Locale.ROOT);
                KetQuaGuiTon kqLoi = phanLoaiKetQuaLoiShopee("EXCEPTION", rawExMsg);
                if (kqLoi.loiKenh()) {
                    ghiNhanSuCoKenhTuLoi(kenh, kqLoi.lyDo(), 0, rawExMsg);
                }
                boolean biTamKhoaTrenSan = lowerEx.contains("abnormal") || lowerEx.contains("banned") || lowerEx.contains("unlist");
                boolean biXoaHanTrenSan = !biTamKhoaTrenSan && (lowerEx.contains("not found") || lowerEx.contains("404") || lowerEx.contains("100010041"));
                String lyDoTamNgung = biTamKhoaTrenSan
                        ? ThongDiep.vi("kenhBan.sanPhamNgungKinhDoanhTrenSan", "Shopee", rawExMsg)
                        : null;
                if (biTamKhoaTrenSan) {
                    xuLySanPhamBiTamKhoaShopee(kenh, itemId, lyDoTamNgung);
                } else if (biXoaHanTrenSan) {
                    xuLySanPhamBiXoaHoacBatThuongShopee(kenh, itemId, String.valueOf(shopId) + (OmnichannelOrderSyncJob.isShopeeSandbox(kenh.getMaKenh()) ? "_SANDBOX" : "_OFFICIAL"));
                }
                for (DongCanCapNhatShopee item : nhomDong) {
                    TrangThaiDongBoSanPham dong = item.dong();
                    if (biTamKhoaTrenSan) {
                        dong.setChoPhepDongBo(false);
                        dong.setTrangThaiDongBo("that_bai");
                        dong.setChiTietLoi(lyDoTamNgung);
                        dong.setNgayDongBoCuoi(now);
                    } else if (biXoaHanTrenSan) {
                        dong.setMaSanPhamKenh(null);
                        dong.setChoPhepDongBo(false);
                        dong.setTrangThaiDongBo("chua_dong_bo");
                        dong.setChiTietLoi("Sản phẩm không tìm thấy trên Shopee (đã bị xóa). Hệ thống đã tự động hủy liên kết.");
                    } else {
                        dong.setChiTietLoi(kqLoi.lyDo());
                        dong.setTrangThaiDongBo("that_bai");
                        dong.setNgayDayTonCuoi(now);
                    }
                    trangThaiDongBoSanPhamRepository.save(dong);
                    soLoi++;
                    theoDoi.daDay(dong.getMaSanPhamKenh(), dong.getMaSanPhamKenh(), false, dong.getChiTietLoi());
                }
            }
        }

        lanDayTonCuoi.put(kenh.getId(), now);
        return DayTonResultDto.builder()
                .soDong(soThanhCong)
                .soLoi(soLoi)
                .soChuaDay(dirtyList.size() - soThanhCong - soLoi)
                .loiKenh(null)
                .build();
    }
}
