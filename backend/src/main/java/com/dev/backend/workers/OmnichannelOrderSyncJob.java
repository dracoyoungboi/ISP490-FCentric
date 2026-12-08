package com.dev.backend.workers;

import com.dev.backend.entities.*;
import com.dev.backend.exception.customize.LoiCoMaException;
import com.dev.backend.repository.*;
import com.dev.backend.services.KenhBanHangService;
import com.dev.backend.services.lazada.LazadaClient;
import com.dev.backend.services.multitable.DieuHanhHeThongService;
import com.dev.backend.services.multitable.NhatHangService;
import com.dev.backend.services.KenhBanHangDongBoService;
import com.dev.backend.utils.SauCommit;
import com.dev.backend.constant.variables.ITrangThaiDonBanHang;
import com.dev.backend.constant.variables.ITrangThaiPhieuXuat;
import com.dev.backend.constant.variables.IHanhDong;
import com.dev.backend.constant.variables.INguonNhatKy;
import com.dev.backend.constant.variables.ITable;
import com.dev.backend.services.impl.utils.NhatKyNghiepVu;
import com.dev.backend.services.impl.entities.DonBanHangService;
import com.dev.backend.services.impl.entities.KhoService;
import com.dev.backend.services.impl.entities.ThongBaoHeThongService;
import com.dev.backend.services.impl.entities.ThongBaoXuatKhoService;
import com.dev.backend.utils.KenhCauHinhDongBo;
import com.dev.backend.utils.ShopeeWaybillMetadataHelper;
import com.dev.backend.utils.TaiChinhDonSanHelper;
import com.dev.backend.dto.response.customize.ShopeeOrderDto;
import com.dev.backend.dto.response.customize.TikTokOrderDto;
import com.dev.backend.dto.response.customize.TikTokOrderItemDto;
import com.dev.backend.dto.response.customize.TikTokRecipientAddressDto;
import com.dev.backend.utils.TikTokOrderMapper;
import com.dev.backend.services.tiktok.TikTokShopClient;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.AccessLevel;
import lombok.experimental.FieldDefaults;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.*;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestTemplate;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Objects;
import java.util.Set;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

/**
 * JOB-01 (SRS 12.1): Sync Omnichannel Orders.
 * Quét đơn hàng mới và cập nhật vòng đời đơn từ 4 sàn (Shopify, TikTok Shop, Lazada, Shopee)
 * đưa vào bảng don_ban_hang (tiền tố SHP-, TKT-, LZD-, SHO-) với cơ chế cô lập lỗi từng kênh
 * và định tuyến kho xuất tự động. Chu kỳ chạy động theo OMNI_SYNC_INTERVAL_MINS (mặc định 10 phút).
 */
@Component
@Slf4j

@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class OmnichannelOrderSyncJob {

    public static final String MA_KENH_SHOPIFY = "SHOPIFY";
    public static final String DEFAULT_API_VERSION = "2024-01";
    public static final String MA_KENH_LAZADA = "LAZADA";
    public static final String MA_KENH_TIKTOK = "TIKTOK";

    public static final String MA_KENH_SHOPEE = "SHOPEE";
    /** Cờ nội bộ đánh dấu đơn Shopee đang ở UNPAID (Chờ xác nhận) — chỉ cho phép xem, chưa gửi kho/in vận đơn. */
    public static final String TAG_SHOPEE_CHO_XAC_NHAN = "[SHOPEE_CHO_XAC_NHAN]";

    public static String ganTagShopeeChoXacNhan(String ghiChu) {
        if (ghiChu != null && ghiChu.contains(TAG_SHOPEE_CHO_XAC_NHAN)) {
            return ghiChu;
        }
        return (ghiChu == null || ghiChu.isBlank())
                ? TAG_SHOPEE_CHO_XAC_NHAN
                : ghiChu.trim() + " " + TAG_SHOPEE_CHO_XAC_NHAN;
    }

    public static String xoaTagShopeeChoXacNhan(String ghiChu) {
        if (ghiChu == null || !ghiChu.contains(TAG_SHOPEE_CHO_XAC_NHAN)) {
            return ghiChu;
        }
        String cleaned = ghiChu.replace(TAG_SHOPEE_CHO_XAC_NHAN, "")
                .replaceAll("\\s*\\|\\s*\\|\\s*", " | ")
                .replaceAll("^\\s*\\|\\s*|\\s*\\|\\s*$", "")
                .replaceAll("\\s{2,}", " ")
                .trim();
        return cleaned.isEmpty() ? null : cleaned;
    }

    /** Nhận diện mọi biến thể phương thức COD của Shopee OpenAPI (CASH_ON_DELIVERY, Cash on Delivery, COD). */
    public static boolean laPhuongThucCodShopee(String paymentMethod) {
        return ShopeeWaybillMetadataHelper.isShopeeCodPayment(paymentMethod);
    }

    /**
     * Trạng thái thanh toán chuẩn hóa theo vòng đời Shopee:
     * - UNPAID: luôn chưa thanh toán (kể cả ví điện tử/chuyển khoản đang chờ khách quét thanh toán).
     * - COD (không phải COMPLETED): giữ chưa thanh toán tới khi hoàn tất đối soát giao hàng (COMPLETED).
     * - Ví điện tử / online payment từ READY_TO_SHIP trở đi: đã thanh toán.
     */
    public static String xacDinhTrangThaiThanhToanShopee(String shopeeStatus, String paymentMethod) {
        String st = shopeeStatus != null ? shopeeStatus.trim().toUpperCase(Locale.ROOT) : "";
        if ("UNPAID".equals(st)) {
            return "chua_thanh_toan";
        }
        if (laPhuongThucCodShopee(paymentMethod) && !"COMPLETED".equals(st)) {
            return "chua_thanh_toan";
        }
        return "da_thanh_toan";
    }

    public static boolean isShopify(String maKenh) {
        return MA_KENH_SHOPIFY.equalsIgnoreCase(maKenh);
    }

    public static boolean isLazada(String maKenh) {
        return MA_KENH_LAZADA.equalsIgnoreCase(maKenh);
    }

    public static boolean isShopee(String maKenh) {
        return MA_KENH_SHOPEE.equalsIgnoreCase(maKenh)
                || "SHOPEE_OFFICIAL".equalsIgnoreCase(maKenh);
    }

    public static boolean isTikTok(String maKenh) {
        return MA_KENH_TIKTOK.equalsIgnoreCase(maKenh) || "TIKTOK_SHOP".equalsIgnoreCase(maKenh);
    }

    public static boolean isShopeeSandbox(String maKenh) {
        return maKenh != null && (maKenh.toUpperCase().contains("MOCK") || maKenh.toUpperCase().contains("SANDBOX"));
    }

    KenhBanHangRepository kenhBanHangRepository;
    DonBanHangRepository donBanHangRepository;
    ChiTietDonBanHangRepository chiTietDonBanHangRepository;
    KhachHangRepository khachHangRepository;
    BienTheSanPhamRepository bienTheSanPhamRepository;
    TrangThaiDongBoSanPhamRepository trangThaiDongBoSanPhamRepository;
    KenhBanHangService kenhBanHangService;
    KhoRepository khoRepository;
    @SuppressWarnings("unused")
    NhatHangService nhatHangService;
    @SuppressWarnings("unused")
    PhieuXuatKhoRepository phieuXuatKhoRepository;
    DieuHanhHeThongService dieuHanhHeThongService;
    DonBanHangService donBanHangService;
    @lombok.experimental.NonFinal
    LazadaClient lazadaClient;

    public void setLazadaClient(LazadaClient lazadaClient) {
        this.lazadaClient = lazadaClient;
    }
    @lombok.experimental.NonFinal
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    TikTokShopClient tiktokShopClient;
    @lombok.experimental.NonFinal
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    com.dev.backend.services.shopee.ShopeeClient shopeeClient;
    @lombok.experimental.NonFinal
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    com.dev.backend.services.shopify.ShopifyMultiLocationClient shopifyMultiLocationClient;
    @lombok.experimental.NonFinal
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    com.dev.backend.services.shopify.ShopifyOrderRoutingService shopifyOrderRoutingService;

    com.dev.backend.services.shopify.ShopifyMultiLocationClient getShopifyMultiLocationClient() {
        if (shopifyMultiLocationClient == null) {
            shopifyMultiLocationClient = new com.dev.backend.services.shopify.ShopifyMultiLocationClient(objectMapper);
        }
        return shopifyMultiLocationClient;
    }

    com.dev.backend.services.shopify.ShopifyOrderRoutingService getShopifyOrderRoutingService() {
        if (shopifyOrderRoutingService == null) {
            shopifyOrderRoutingService = new com.dev.backend.services.shopify.ShopifyOrderRoutingService();
        }
        return shopifyOrderRoutingService;
    }
    /** Nhật ký "Thêm khách hàng" khi đơn sàn tự tạo khách (test dựng tay không có thì bỏ qua). */
    @lombok.experimental.NonFinal
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    NhatKyNghiepVu nhatKy;
    /** Tiêm kiểu @Lazy vì KenhBanHangDongBoService nhận job này qua constructor, tiêm thẳng thì Spring báo vòng phụ thuộc khi khởi động. */
    @lombok.experimental.NonFinal
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    @org.springframework.context.annotation.Lazy
    KenhBanHangDongBoService kenhBanHangDongBoService;
    /** Thông báo đơn sàn: mới chờ gửi sang kho, thiếu dòng, khách yêu cầu hủy (test dựng tay không có thì bỏ qua). */
    @lombok.experimental.NonFinal
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    ThongBaoXuatKhoService thongBaoXuatKhoService;
    /** Báo quản trị viên ủy quyền lại khi sàn từ chối khóa (test dựng tay không có thì bỏ qua). */
    @lombok.experimental.NonFinal
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    ThongBaoHeThongService thongBaoHeThongService;
    /** Đơn thiếu dòng của lượt lấy đơn đang chạy trên luồng này: gộp thành một thông báo mỗi lượt. */
    ThreadLocal<List<ThongBaoXuatKhoService.DonThieuDong>> donThieuDongLuot = new ThreadLocal<>();
    /** Đơn mới trong lượt có dòng thuộc sản phẩm đã ngừng kinh doanh: báo một lần ở cuối lượt. */
    ThreadLocal<List<ThongBaoXuatKhoService.DonCoSanPhamNgung>> donSpNgungLuot = new ThreadLocal<>();
    /** Số đơn Nháp (chờ gửi sang kho) vừa tạo trong lượt lấy đơn đang chạy trên luồng này. */
    ThreadLocal<int[]> donNhapMoiLuot = new ThreadLocal<>();
    ObjectMapper objectMapper = new ObjectMapper();
    AtomicReference<Instant> lastSyncTime = new AtomicReference<>(Instant.EPOCH);
    static final long SHOPEE_LOGISTICS_COOLDOWN_MINUTES = 15L;
    Map<String, Instant> shopeeLogisticsCooldown = new ConcurrentHashMap<>();
    static final long FINANCE_SYNC_COOLDOWN_MINUTES = 15L;
    Map<String, Instant> financeSyncCooldown = new ConcurrentHashMap<>();
    // Lần gọi API đơn hàng của sàn thành công gần nhất, theo id kênh (màn Theo dõi đồng bộ)
    Map<Integer, Instant> lanLayDonCuoi = new ConcurrentHashMap<>();
    // Cooldown 10 phút giữa các lượt đối soát đơn mở nằm ngoài cửa sổ quét gần nhất
    final Map<Integer, Instant> lanDoiSoatDonMo = new ConcurrentHashMap<>();
    private static final List<Integer> TRANG_THAI_DON_MO = List.of(
            ITrangThaiDonBanHang.CHO_NHAT_HANG,
            ITrangThaiDonBanHang.DA_XUAT_TOAN_BO,
            ITrangThaiDonBanHang.CHO_DONG_GOI,
            ITrangThaiDonBanHang.DA_DONG_GOI);
    private static final Duration OPEN_ORDER_RECONCILE_COOLDOWN = Duration.ofMinutes(10);

    @org.springframework.beans.factory.annotation.Autowired
    public OmnichannelOrderSyncJob(
            KenhBanHangRepository kenhBanHangRepository,
            DonBanHangRepository donBanHangRepository,
            ChiTietDonBanHangRepository chiTietDonBanHangRepository,
            KhachHangRepository khachHangRepository,
            BienTheSanPhamRepository bienTheSanPhamRepository,
            TrangThaiDongBoSanPhamRepository trangThaiDongBoSanPhamRepository,
            KenhBanHangService kenhBanHangService,
            KhoRepository khoRepository,
            NhatHangService nhatHangService,
            PhieuXuatKhoRepository phieuXuatKhoRepository,
            DieuHanhHeThongService dieuHanhHeThongService,
            DonBanHangService donBanHangService,
            @org.springframework.beans.factory.annotation.Autowired(required = false) LazadaClient lazadaClient) {
        this.kenhBanHangRepository = kenhBanHangRepository;
        this.donBanHangRepository = donBanHangRepository;
        this.chiTietDonBanHangRepository = chiTietDonBanHangRepository;
        this.khachHangRepository = khachHangRepository;
        this.bienTheSanPhamRepository = bienTheSanPhamRepository;
        this.trangThaiDongBoSanPhamRepository = trangThaiDongBoSanPhamRepository;
        this.kenhBanHangService = kenhBanHangService;
        this.khoRepository = khoRepository;
        this.nhatHangService = nhatHangService;
        this.phieuXuatKhoRepository = phieuXuatKhoRepository;
        this.dieuHanhHeThongService = dieuHanhHeThongService;
        this.donBanHangService = donBanHangService;
        this.lazadaClient = lazadaClient != null ? lazadaClient : new LazadaClient();
    }

    public OmnichannelOrderSyncJob(
            KenhBanHangRepository kenhBanHangRepository,
            DonBanHangRepository donBanHangRepository,
            ChiTietDonBanHangRepository chiTietDonBanHangRepository,
            KhachHangRepository khachHangRepository,
            BienTheSanPhamRepository bienTheSanPhamRepository,
            TrangThaiDongBoSanPhamRepository trangThaiDongBoSanPhamRepository,
            KenhBanHangService kenhBanHangService,
            KhoRepository khoRepository,
            NhatHangService nhatHangService,
            PhieuXuatKhoRepository phieuXuatKhoRepository,
            DieuHanhHeThongService dieuHanhHeThongService,
            DonBanHangService donBanHangService) {
        this(kenhBanHangRepository, donBanHangRepository, chiTietDonBanHangRepository,
                khachHangRepository, bienTheSanPhamRepository, trangThaiDongBoSanPhamRepository,
                kenhBanHangService, khoRepository, nhatHangService, phieuXuatKhoRepository,
                dieuHanhHeThongService, donBanHangService, null);
    }

    /** Chu kỳ quét đơn (phút) theo cấu hình OMNI_SYNC_INTERVAL_MINS, giới hạn 1..1440. */
    public int getChuKyPhut() {
        int intervalMins = 10;
        if (dieuHanhHeThongService != null) {
            intervalMins = dieuHanhHeThongService.getCauHinhInt("OMNI_SYNC_INTERVAL_MINS", 10);
        }
        return Math.max(1, Math.min(intervalMins, 1440));
    }

    /** Thời điểm lấy đơn thành công gần nhất của kênh; null nếu chưa lấy được lần nào từ khi khởi động. */
    public Instant getLanLayDonCuoi(Integer kenhId) {
        return kenhId == null ? null : lanLayDonCuoi.get(kenhId);
    }

    /** Quên mốc lấy đơn của kênh (sau khi ngắt kết nối), để Tổng quan không hiện giờ của cửa hàng cũ. */
    public void xoaLanLayDonCuoi(Integer kenhId) {
        if (kenhId != null) {
            lanLayDonCuoi.remove(kenhId);
        }
    }

    @Scheduled(fixedDelay = 60_000, initialDelay = 30_000)
    public void scheduledOrderSync() {
        int intervalMins = getChuKyPhut();

        Instant last = lastSyncTime.get();
        Instant now = Instant.now();
        if (last != Instant.EPOCH && Duration.between(last, now).toMinutes() < intervalMins) {
            return;
        }

        lastSyncTime.set(now);
        List<KenhBanHang> activeChannels = kenhBanHangRepository.findByTrangThai(1);
        if (activeChannels.isEmpty()) {
            return;
        }

        log.info("[JOB-01 Heartbeat] Bắt đầu quét đơn hàng mới từ các kênh bán (Chu kỳ cấu hình: {} phút)", intervalMins);
        for (KenhBanHang kenh : activeChannels) {
            String maKenh = kenh.getMaKenh();
            if (Boolean.TRUE.equals(kenh.getTamNgungTuDong())) {
                log.info("[JOB-01] Kênh {} đang tạm ngưng tự động do sự cố ({}), bỏ qua quét đơn",
                        maKenh, kenh.getTrangThaiSucKhoe());
                continue;
            }
            try {
                if (MA_KENH_SHOPIFY.equalsIgnoreCase(maKenh)) {
                    // Cấu hình theo kênh; chưa lưu thì mặc định bật như trước
                    if (!KenhCauHinhDongBo.tuDongLayDon(dieuHanhHeThongService, maKenh)) {
                        log.info("[JOB-01] Kênh {} đang tắt tự động lấy đơn, bỏ qua", maKenh);
                        continue;
                    }
                    com.dev.backend.services.omnichannel.OmnichannelTelemetryContext.callWith(
                            maKenh, com.dev.backend.services.omnichannel.OmnichannelTelemetryContext.JOB_SCHEDULED_BATCH,
                            () -> syncShopifyOrders(kenh, intervalMins));
                } else if (isLazada(maKenh)) {
                    if (!KenhCauHinhDongBo.tuDongLayDon(dieuHanhHeThongService, maKenh)) {
                        log.info("[JOB-01] Kênh {} đang tắt tự động lấy đơn, bỏ qua", maKenh);
                        continue;
                    }
                    com.dev.backend.services.omnichannel.OmnichannelTelemetryContext.callWith(
                            maKenh, com.dev.backend.services.omnichannel.OmnichannelTelemetryContext.JOB_SCHEDULED_BATCH,
                            () -> syncLazadaOrders(kenh, intervalMins));
                } else if (isTikTok(maKenh)) {
                    if (!KenhCauHinhDongBo.tuDongLayDon(dieuHanhHeThongService, maKenh)) {
                        log.info("[JOB-01] Kênh {} đang tắt tự động lấy đơn, bỏ qua", maKenh);
                        continue;
                    }
                    com.dev.backend.services.omnichannel.OmnichannelTelemetryContext.callWith(
                            maKenh, com.dev.backend.services.omnichannel.OmnichannelTelemetryContext.JOB_SCHEDULED_BATCH,
                            () -> syncTikTokOrders(kenh, intervalMins));
                } else if (isShopee(maKenh)) {
                    if (!KenhCauHinhDongBo.tuDongLayDon(dieuHanhHeThongService, maKenh)) {
                        log.info("[JOB-01] Kênh {} đang tắt tự động lấy đơn, bỏ qua", maKenh);
                        continue;
                    }
                    com.dev.backend.services.omnichannel.OmnichannelTelemetryContext.callWith(
                            maKenh, com.dev.backend.services.omnichannel.OmnichannelTelemetryContext.JOB_SCHEDULED_BATCH,
                            () -> syncShopeeOrders(kenh, intervalMins));
                }
            } catch (LoiCoMaException e) {
                log.warn("[JOB-01] Kênh {} bỏ qua đợt lấy đơn: {}", maKenh, e.getMessage());
            } catch (Exception ex) {
                log.error("[JOB-01 Error] Lỗi bất ngờ khi quét đơn kênh {} (cô lập để không ảnh hưởng kênh khác): {}",
                        maKenh, ex.getMessage(), ex);
            }
        }
    }

    public int syncShopifyOrders(KenhBanHang kenh) {
        return syncShopifyOrders(kenh, getChuKyPhut());
    }

    public int syncShopifyOrders(KenhBanHang kenh, int intervalMins) {
        int bufferMinutes = Math.max(intervalMins + 5, 10);
        return syncShopifyOrders(kenh, Instant.now().minus(Duration.ofMinutes(bufferMinutes)), null);
    }

    /**
     * Gọi REST Admin API Shopify (/orders.json?status=any&limit=50) theo cửa sổ updated_at,
     * đồng thời gọi GraphQL bổ sung trạng thái hoàn trả và cập nhật/tạo đơn nội bộ FCentric.
     */
    public int syncShopifyOrders(KenhBanHang kenh, Instant tuNgay, Instant denNgay) {
        String token = kenhBanHangService.getDecryptedShopifyAccessToken();
        if (token == null || token.isBlank()) {
            log.warn("[JOB-01] Kênh {} chưa có Access Token hợp lệ, bỏ qua đợt sync", kenh.getMaKenh());
            return 0;
        }

        String domain = extractDomainFromApiUrl(kenh.getApiUrl());
        if (domain.isBlank()) {
            return 0;
        }

        StringBuilder urlBuilder = new StringBuilder("https://")
                .append(domain)
                .append("/admin/api/")
                .append(DEFAULT_API_VERSION)
                .append("/orders.json?status=any&limit=50");

        if (tuNgay != null) {
            urlBuilder.append("&updated_at_min=").append(tuNgay.toString());
        }
        if (denNgay != null) {
            urlBuilder.append("&updated_at_max=").append(denNgay.toString());
        }
        String url = urlBuilder.toString();

        int syncedCount = 0;
        try {
            SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
            factory.setConnectTimeout(8000);
            factory.setReadTimeout(15000);
            RestTemplate restTemplate = com.dev.backend.services.omnichannel.OmnichannelTelemetryInterceptor.attach(new RestTemplate(factory));

            HttpHeaders headers = new HttpHeaders();
            headers.set("X-Shopify-Access-Token", token);
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.set(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE);

            HttpEntity<Void> entity = new HttpEntity<>(headers);
            ResponseEntity<String> response = restTemplate.exchange(url, HttpMethod.GET, entity, String.class);

            if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                if (kenh.getId() != null) {
                    lanLayDonCuoi.put(kenh.getId(), Instant.now());
                }
                JsonNode root = objectMapper.readTree(response.getBody());
                JsonNode orders = root.path("orders");
                if (orders.isArray()) {
                    boSungTrangThaiHoanTraShopifyQuaGraphQL(domain, token, orders, restTemplate);
                    batDauLuot();
                    for (JsonNode orderNode : orders) {
                        try {
                            if (processSingleOrder(orderNode, kenh)) {
                                syncedCount++;
                            }
                        } catch (Exception ex) {
                            log.error("[JOB-01] Lỗi xử lý đơn hàng Shopify ID {}: {}", orderNode.path("id").asText(), ex.getMessage());
                        }
                    }
                    if (syncedCount > 0) {
                        log.info("[JOB-01] Đã đồng bộ thành công {} đơn hàng mới từ Shopify", syncedCount);
                    }
                    ketThucLuot(kenh, syncedCount);
                }
            }
        } catch (HttpClientErrorException.TooManyRequests e) {
            log.warn("[JOB-01 Rate Limit] Shopify rate limit vượt ngưỡng. Bỏ qua kênh {} và thử lại đợt 5 phút sau.", kenh.getMaKenh());
        } catch (HttpClientErrorException.Unauthorized e) {
            log.error("[JOB-01 Token Expired] Token kênh {} hết hạn hoặc không hợp lệ. Vô hiệu hóa sync tự động.", kenh.getMaKenh());
            if (thongBaoHeThongService != null) thongBaoHeThongService.kenhCanUyQuyenLai(kenh);
        } catch (Exception e) {
            log.warn("[JOB-01 Error] Lỗi kết nối API đơn hàng Shopify: {}", e.getMessage());
        }
        return syncedCount;
    }

    @Transactional(rollbackFor = Exception.class)
    public boolean processSingleOrder(JsonNode orderNode, KenhBanHang kenh) {
        return processSingleOrder(orderNode, kenh, true);
    }

    /** Authenticated webhook path: failures must roll back and be retried; do not echo Shopify updates back to Shopify. */
    @Transactional(rollbackFor = Exception.class)
    public void processShopifyWebhookOrder(JsonNode orderNode, KenhBanHang kenh, boolean inProgress) {
        // Network reads are finished before entering this transaction. Serialize with warehouse actions,
        // and load the existing row under lock before any payment/status update can flush a stale entity.
        donBanHangRepository.khoaDonShopify(kenh.getId(), orderNode.path("id").asText());
        processSingleOrder(orderNode, kenh, false);
        if (inProgress && !orderNode.hasNonNull("cancelled_at") && !coYeuCauHoanTraTuShopify(orderNode)) {
            donBanHangService.batDauXuLyTuShopify(kenh.getId(), orderNode.path("id").asText());
        }
    }

    private void boSungTrangThaiHoanTraShopifyQuaGraphQL(String domain, String token, JsonNode orders, RestTemplate restTemplate) {
        if (orders == null || !orders.isArray() || orders.isEmpty()) return;
        List<String> numericIds = new ArrayList<>();
        Map<String, com.fasterxml.jackson.databind.node.ObjectNode> byId = new HashMap<>();
        for (JsonNode n : orders) {
            if (!(n instanceof com.fasterxml.jackson.databind.node.ObjectNode obj)) continue;
            if (n.hasNonNull("cancelled_at")) continue;
            String id = n.path("id").asText("").trim();
            if (!id.matches("[1-9][0-9]*")) continue;
            numericIds.add(id);
            byId.put(id, obj);
        }
        if (numericIds.isEmpty()) return;
        try {
            Map<String, com.dev.backend.services.shopify.ShopifyMultiLocationClient.OrderGraphMeta> batchMeta =
                    getShopifyMultiLocationClient().fetchOrderBatchMeta(domain, token, numericIds);
            batchMeta.forEach((numId, meta) -> {
                com.fasterxml.jackson.databind.node.ObjectNode target = byId.get(numId);
                if (target == null || meta == null) return;
                String fin = target.path("financial_status").asText("").trim().toLowerCase();
                boolean daHoanTien = "refunded".equals(fin) || "partially_refunded".equals(fin);
                if (!daHoanTien && meta.returnStatus() != null && !meta.returnStatus().isBlank()
                        && !"NO_RETURN".equalsIgnoreCase(meta.returnStatus())) {
                    target.put("return_status", meta.returnStatus());
                }
                if (meta.fulfillmentOrders() != null && !meta.fulfillmentOrders().isEmpty()) {
                    target.set("fulfillment_orders_gql", objectMapper.valueToTree(meta.fulfillmentOrders()));
                }
            });
        } catch (Exception ex) {
            log.debug("[JOB-01] Không tra cứu được batch GraphQL Shopify (sẽ dùng dữ liệu REST): {}", ex.getMessage());
        }
    }

    static boolean coYeuCauHoanTraTuShopify(JsonNode orderNode) {
        if (orderNode == null) return false;
        String financialStatus = orderNode.path("financial_status").asText("").trim().toLowerCase();
        if ("refunded".equals(financialStatus) || "partially_refunded".equals(financialStatus)) {
            return true;
        }
        if (orderNode.path("refunds").isArray() && !orderNode.path("refunds").isEmpty()) {
            return true;
        }
        String returnStatus = orderNode.path("return_status").asText("").trim().toUpperCase();
        if (returnStatus.isBlank()) {
            returnStatus = orderNode.path("returnStatus").asText("").trim().toUpperCase();
        }
        if ("RETURN_REQUESTED".equals(returnStatus) || "IN_PROGRESS".equals(returnStatus)
                || "INSPECTION_COMPLETE".equals(returnStatus) || "RETURNED".equals(returnStatus)
                || "RETURN_APPROVED".equals(returnStatus)) {
            return true;
        }
        JsonNode returnsNode = orderNode.path("returns");
        if (returnsNode.isObject() && returnsNode.path("nodes").isArray()) {
            returnsNode = returnsNode.path("nodes");
        }
        if (returnsNode.isArray() && !returnsNode.isEmpty()) {
            for (JsonNode r : returnsNode) {
                String st = r.path("status").asText("").trim().toUpperCase();
                if (!"CANCELED".equals(st) && !"CANCELLED".equals(st)
                        && !"DECLINED".equals(st) && !"REJECTED".equals(st)) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean processSingleOrder(JsonNode orderNode, KenhBanHang kenh, boolean reconcileOutbound) {
        String orderId = orderNode.path("id").asText();
        String orderNumber = orderNode.path("order_number").asText(orderId);
        String soDonHang = "SHP-" + orderNumber;

        // External IDs are unique within their channel, not across marketplaces. Never fall back to a global ID lookup.
        Optional<DonBanHang> existingOpt = kenh.getId() != null
                ? donBanHangRepository.findByKenhBanHangIdAndMaDonHangKenh(kenh.getId(), orderId)
                : Optional.empty();
        if (existingOpt.isEmpty()) {
            Optional<DonBanHang> trungSo = donBanHangRepository.findBySoDonHang(soDonHang);
            if (trungSo.isPresent()) {
                String maCu = trungSo.get().getMaDonHangKenh();
                KenhBanHang kenhCu = trungSo.get().getKenhBanHang();
                boolean cungKenh = kenhCu != null && isShopify(kenhCu.getMaKenh())
                        && java.util.Objects.equals(kenhCu.getId(), kenh.getId());
                if (cungKenh && (maCu == null || maCu.isBlank() || maCu.equals(orderId))) {
                    // Only adopt a legacy display number when its Shopify channel is known to match.
                    existingOpt = trungSo;
                } else {
                    soDonHang = soDonHangKhongTrung(soDonHang, orderId);
                    log.info("[JOB-01] Display number {} belongs to another order/channel; Shopify order {} uses {}", "SHP-" + orderNumber, orderId, soDonHang);
                }
            }
        }

        if (existingOpt.isPresent()) {
            DonBanHang existing = existingOpt.get();
            String financialStatus = orderNode.path("financial_status").asText("").trim().toLowerCase();
            String fulfillmentStatus = orderNode.path("fulfillment_status").asText("").trim().toLowerCase();
            boolean isCancelled = "cancelled".equalsIgnoreCase(financialStatus) || orderNode.hasNonNull("cancelled_at");

            if (isCancelled) {
                // Xử lý trong giao dịch riêng của DonBanHangService (nạp lại đơn, phiếu nhặt, phiếu xuất) — không
                // truyền entity tách rời. Đơn đã xuất / hoàn thành / hoàn trả được giữ nguyên, chỉ ghi nhật ký.
                if (existing.getTrangThai() != null && existing.getTrangThai() != ITrangThaiDonBanHang.DA_HUY) {
                    try {
                        boolean daHuy = donBanHangService.huyDonTuSan(existing.getId(),
                                "Hủy từ sàn Shopify: " + orderNode.path("cancel_reason").asText(""));
                        if (daHuy) {
                            getShopifyOrderRoutingService().remove(orderId);
                            log.info("[JOB-01] Đơn {} đã bị hủy trên Shopify -> Cập nhật trạng thái FCentric = 4", soDonHang);
                        }
                    } catch (Exception ex) {
                        if (!reconcileOutbound) throw new IllegalStateException("Shopify cancellation pending retry", ex);
                        log.error("[JOB-01] Lỗi khi hủy đơn {} theo sàn (giữ nguyên, thử lại lượt sau): {}", soDonHang, ex.getMessage());
                    }
                }
            } else {
                String rawSubExisting = orderNode.path("total_line_items_price").asText("").trim();
                BigDecimal subExisting = !rawSubExisting.isEmpty()
                        ? soTien(rawSubExisting)
                        : soTien(orderNode.path("current_subtotal_price").asText("0.00"));
                boolean shouldSaveExisting = suaDonGiaSanChoDonCuShopify(existing, orderNode, kenh, subExisting);

                // 1. Đồng bộ trạng thái thanh toán nếu sàn đổi sang "paid"
                if ("paid".equalsIgnoreCase(financialStatus) && !"da_thanh_toan".equals(existing.getTrangThaiThanhToan())) {
                    existing.setTrangThaiThanhToan("da_thanh_toan");
                    shouldSaveExisting = true;
                    log.info("[JOB-01] Đơn {} trên Shopify đã thanh toán -> Cập nhật trạng thái thanh toán = da_thanh_toan", soDonHang);
                }

                // 2. Đồng bộ trạng thái giao hàng / xuất kho / hoàn trả theo sàn Shopify
                boolean coHoanTra = coYeuCauHoanTraTuShopify(orderNode);
                String rawCurTotalExisting = orderNode.path("current_total_price").asText("").trim();
                BigDecimal curTotalExisting = !rawCurTotalExisting.isEmpty()
                        ? soTien(rawCurTotalExisting)
                        : soTien(orderNode.path("total_price").asText("0.00"));
                BigDecimal shipExisting = soTien(orderNode.path("total_shipping_price_set").path("shop_money").path("amount").asText("0.00"));

                if (curTotalExisting.compareTo(BigDecimal.ZERO) > 0 && !curTotalExisting.equals(existing.getTongCong())
                        && ("paid".equalsIgnoreCase(financialStatus) || coHoanTra)) {
                    existing.setTongCong(curTotalExisting);
                    shouldSaveExisting = true;
                }
                if (TaiChinhDonSanHelper.extract(existing.getGhiChu()).isEmpty()
                        || "paid".equalsIgnoreCase(financialStatus)
                        || coHoanTra) {
                    String ttTtMoi = "paid".equalsIgnoreCase(financialStatus) ? "da_thanh_toan" : existing.getTrangThaiThanhToan();
                    var tcShopify = TaiChinhDonSanHelper.mergeGiuMetadataCu(
                            TaiChinhDonSanHelper.extract(existing.getGhiChu()).orElse(null),
                            buildShopifyTaiChinh(orderNode, subExisting, shipExisting, curTotalExisting, ttTtMoi));
                    String noteSauTc = TaiChinhDonSanHelper.upsert(existing.getGhiChu(), tcShopify);
                    if (!Objects.equals(noteSauTc, existing.getGhiChu())) {
                        existing.setGhiChu(noteSauTc);
                        shouldSaveExisting = true;
                    }
                }
                if (shouldSaveExisting) {
                    existing.setNgayCapNhat(Instant.now());
                    donBanHangRepository.save(existing);
                }

                JsonNode fulfillments = orderNode.path("fulfillments");
                boolean hasDeliveredFulfillment = false;
                if (fulfillments.isArray() && !fulfillments.isEmpty()) {
                    for (JsonNode f : fulfillments) {
                        String shipmentStatus = f.path("shipment_status").asText("").trim().toLowerCase();
                        if ("delivered".equals(shipmentStatus)) {
                            hasDeliveredFulfillment = true;
                            break;
                        }
                    }
                }

                if (hasDeliveredFulfillment) {
                    try {
                        donBanHangService.capNhatTrangThaiGiaoHangTuSan(existing.getId(), "delivered");
                    } catch (Exception ex) {
                        if (!reconcileOutbound) throw new IllegalStateException("Shopify delivery pending retry", ex);
                        log.error("[JOB-01] Lỗi khi cập nhật giao hàng đơn {} theo Shopify: {}", soDonHang, ex.getMessage());
                    }
                } else if ("fulfilled".equalsIgnoreCase(fulfillmentStatus)) {
                    try {
                        donBanHangService.capNhatTrangThaiGiaoHangTuSan(existing.getId(), "fulfilled");
                    } catch (Exception ex) {
                        if (!reconcileOutbound) throw new IllegalStateException("Shopify fulfillment pending retry", ex);
                        log.error("[JOB-01] Lỗi khi cập nhật xuất kho đơn {} theo Shopify: {}", soDonHang, ex.getMessage());
                    }
                }

                // 2.1 Kiểm tra trả hàng / yêu cầu trả hàng / hoàn tiền từ Shopify (nhảy ngay khi buyer gửi return request)
                if (coHoanTra) {
                    try {
                        donBanHangService.capNhatTrangThaiGiaoHangTuSan(existing.getId(), "return_requested");
                    } catch (Exception ex) {
                        if (!reconcileOutbound) throw new IllegalStateException("Shopify return pending retry", ex);
                        log.error("[JOB-01] Lỗi khi cập nhật hoàn tiền/trả hàng đơn {} theo Shopify: {}", soDonHang, ex.getMessage());
                    }
                }

                // Đối soát tiến trình: chỉ gọi khi đơn ở kho FCentric và Shopify vẫn còn ở trạng thái unfulfilled / chưa xử lý.
                // Tránh gọi lặp lại GraphQL làm nghẽn Shopify rate limit.
                Integer trangThaiKho = existing.getTrangThai();
                if (reconcileOutbound && kenhBanHangDongBoService != null
                        && List.of(ITrangThaiDonBanHang.CHO_NHAT_HANG,
                                ITrangThaiDonBanHang.CHO_DONG_GOI, ITrangThaiDonBanHang.DA_DONG_GOI).contains(trangThaiKho == null ? -1 : trangThaiKho)
                        && !hasDeliveredFulfillment && !"fulfilled".equalsIgnoreCase(fulfillmentStatus)
                        && !"in_progress".equalsIgnoreCase(fulfillmentStatus)
                        && !coHoanTra) {
                    SauCommit.chay("Đối soát tiến trình đơn Shopify đang xử lý tại kho",
                            () -> kenhBanHangDongBoService.dongBoTrangThaiDangThucHienShopify(orderId));
                }

                // Cập nhật lại metadata gợi ý FulfillmentOrder khi đơn Shopify còn đang xử lý
                if (orderNode.has("fulfillment_orders_gql") || orderNode.has("fulfillment_orders")) {
                    if (hasDeliveredFulfillment || "fulfilled".equalsIgnoreCase(fulfillmentStatus)) {
                        getShopifyOrderRoutingService().remove(orderId);
                    } else {
                        try {
                            String mappingJson = dieuHanhHeThongService != null
                                    ? dieuHanhHeThongService.getCauHinhString("KENH_SHOPIFY_KHO_MAPPING", null) : null;
                            com.dev.backend.dto.channel.warehouse.KenhKhoMappingConfigDto mapCfg = (mappingJson != null && !mappingJson.isBlank())
                                    ? objectMapper.readValue(mappingJson, com.dev.backend.dto.channel.warehouse.KenhKhoMappingConfigDto.class) : null;
                            var meta = getShopifyOrderRoutingService().buildFromOrderNode(orderId, orderNode, mapCfg, khoRepository.findByTrangThai(1));
                            if (meta != null) getShopifyOrderRoutingService().save(meta);
                        } catch (Exception ignored) {}
                    }
                }

                // 3. Trích xuất mã vận đơn và đơn vị vận chuyển từ fulfillments nếu chưa có
                if (fulfillments.isArray() && !fulfillments.isEmpty()) {
                    for (JsonNode f : fulfillments) {
                        String trackingNum = f.path("tracking_number").asText("").trim();
                        if (trackingNum.isBlank() && f.path("tracking_numbers").isArray() && !f.path("tracking_numbers").isEmpty()) {
                            trackingNum = f.path("tracking_numbers").get(0).asText("").trim();
                        }
                        String trackingCompany = f.path("tracking_company").asText("").trim();

                        if (!trackingNum.isBlank()) {
                            String currentNote = existing.getGhiChu() != null ? existing.getGhiChu() : "";
                            if (!currentNote.contains("[VẬN ĐƠN:")) {
                                String trackingInfo = "[VẬN ĐƠN: " + trackingNum + (!trackingCompany.isBlank() ? " - " + trackingCompany : "") + "]";
                                existing.setGhiChu((currentNote.isBlank() ? "" : currentNote + " | ") + trackingInfo);
                                existing.setNgayCapNhat(Instant.now());
                                donBanHangRepository.save(existing);
                                log.info("[JOB-01] Cập nhật mã vận đơn Shopify {} ({}) cho đơn {}", trackingNum, trackingCompany, soDonHang);
                            }
                            break;
                        }
                    }
                }
            }
            return false;
        }

        // Tạo đơn hàng mới
        KhachHang khachHang = resolveCustomer(orderNode.path("customer"), orderNode.path("shipping_address"));
        String rawLineItemsPrice = orderNode.path("total_line_items_price").asText("").trim();
        BigDecimal subtotal = new BigDecimal(!rawLineItemsPrice.isEmpty()
                ? rawLineItemsPrice
                : orderNode.path("current_subtotal_price").asText("0.00"));
        BigDecimal shippingFee = new BigDecimal(orderNode.path("total_shipping_price_set").path("shop_money").path("amount").asText("0.00"));
        if (shippingFee.compareTo(BigDecimal.ZERO) == 0 && orderNode.path("shipping_lines").isArray()) {
            for (JsonNode sl : orderNode.path("shipping_lines")) {
                String p = sl.path("price").asText("").trim();
                if (!p.isEmpty()) {
                    try {
                        shippingFee = shippingFee.add(new BigDecimal(p));
                    } catch (Exception ignored) {}
                }
            }
        }
        String rawCurrentTotal = orderNode.path("current_total_price").asText("").trim();
        BigDecimal totalPrice = new BigDecimal(!rawCurrentTotal.isEmpty()
                ? rawCurrentTotal
                : orderNode.path("total_price").asText("0.00"));

        String diaChi = extractShippingAddress(orderNode.path("shipping_address"));
        String financialStatus = orderNode.path("financial_status").asText("pending");
        String ttThanhToan = "paid".equalsIgnoreCase(financialStatus) ? "da_thanh_toan" : "chua_thanh_toan";
        boolean isNewShopifyCancelled = "cancelled".equalsIgnoreCase(financialStatus) || orderNode.hasNonNull("cancelled_at");
        int trangThaiShopifyMoi = isNewShopifyCancelled ? ITrangThaiDonBanHang.DA_HUY : ITrangThaiDonBanHang.NHAP;
        if (isNewShopifyCancelled) {
            totalPrice = BigDecimal.ZERO;
        }

        // Chọn kho xuất mặc định: giữ nguyên đơn Shopify ở Kho Tổng khi còn Nháp (0) để Admin & Quản lý Kho Tổng điều tiết;
        // Location từ Shopify chỉ lưu làm gợi ý định tuyến trong metadata và ghi chú đơn.
        List<Kho> khoHoatDong = khoRepository.findByTrangThai(1);
        Kho defaultKho = khoHoatDong.stream().filter(KhoService::laKhoTong).findFirst()
                .orElse(khoHoatDong.stream().filter(k -> !KhoService.laKhoAo(k)).findFirst().orElse(null));

        Kho khoXuatDonHang = defaultKho;
        com.dev.backend.dto.channel.warehouse.ShopifyOrderRoutingMeta routingMeta = null;
        try {
            String mappingJson = dieuHanhHeThongService != null
                    ? dieuHanhHeThongService.getCauHinhString("KENH_SHOPIFY_KHO_MAPPING", null) : null;
            com.dev.backend.dto.channel.warehouse.KenhKhoMappingConfigDto mapCfg = null;
            if (mappingJson != null && !mappingJson.isBlank()) {
                mapCfg = objectMapper.readValue(mappingJson, com.dev.backend.dto.channel.warehouse.KenhKhoMappingConfigDto.class);
            }
            routingMeta = getShopifyOrderRoutingService().buildFromOrderNode(orderId, orderNode, mapCfg, khoHoatDong);
            if (routingMeta != null) {
                getShopifyOrderRoutingService().save(routingMeta);
                if (routingMeta.getTenKhoDeXuat() != null) {
                    log.info("[JOB-01] Lưu gợi ý kho Shopify đơn {} -> {} (đơn Nháp giữ tại {})",
                            soDonHang, routingMeta.getTenKhoDeXuat(), khoXuatDonHang != null ? khoXuatDonHang.getTenKho() : "Kho Tổng");
                }
            }
        } catch (Exception ex) {
            log.warn("[JOB-01] Lỗi phân tích gợi ý định tuyến kho cho đơn Shopify {}: {}", soDonHang, ex.getMessage());
        }

        String initTracking = null;
        String initCarrier = null;
        JsonNode newFulfillments = orderNode.path("fulfillments");
        if (newFulfillments.isArray() && !newFulfillments.isEmpty()) {
            for (JsonNode f : newFulfillments) {
                String tn = f.path("tracking_number").asText("").trim();
                if (tn.isBlank() && f.path("tracking_numbers").isArray() && !f.path("tracking_numbers").isEmpty()) {
                    tn = f.path("tracking_numbers").get(0).asText("").trim();
                }
                if (!tn.isBlank()) {
                    initTracking = tn;
                    initCarrier = f.path("tracking_company").asText("").trim();
                    break;
                }
            }
        }

        String shopifyNote = "Đơn hàng đồng bộ tự động từ Shopify #" + orderNumber;
        if (routingMeta != null && routingMeta.getTenKhoDeXuat() != null) {
            String tenLoc = routingMeta.getShopifyLocationName() != null && !routingMeta.getShopifyLocationName().isBlank()
                    ? routingMeta.getShopifyLocationName() : "Shopify";
            shopifyNote += " | [GỢI Ý KHO: " + tenLoc + " -> " + routingMeta.getTenKhoDeXuat() + "]";
        }
        if (routingMeta != null && ("PICK_UP".equalsIgnoreCase(routingMeta.getDeliveryMethodType())
                || "PICKUP".equalsIgnoreCase(routingMeta.getDeliveryMethodType()))) {
            shopifyNote += " | [NHẬN TẠI CỬA HÀNG]";
        }
        if (routingMeta != null && routingMeta.isSplitMultiLocation()) {
            shopifyNote += " | [ĐƠN TÁCH NHIỀU KHO TRÊN SHOPIFY]";
        }
        if (initTracking != null && !initTracking.isBlank()) {
            shopifyNote += " | [VẬN ĐƠN: " + initTracking + (initCarrier != null && !initCarrier.isBlank() ? " - " + initCarrier : "") + "]";
        }
        com.dev.backend.dto.response.customize.TaiChinhDonSanDto shopifyTaiChinh =
                buildShopifyTaiChinh(orderNode, subtotal, shippingFee, totalPrice, ttThanhToan);
        if (isNewShopifyCancelled) {
            shopifyTaiChinh.setTrangThaiQuyetToan(com.dev.backend.dto.response.customize.TaiChinhDonSanDto.TRANG_THAI_DA_QUYET_TOAN);
            shopifyTaiChinh.setDoanhThuThucNhan(BigDecimal.ZERO);
        }
        shopifyNote = com.dev.backend.utils.TaiChinhDonSanHelper.upsert(shopifyNote, shopifyTaiChinh);

        DonBanHang don = DonBanHang.builder()
                .soDonHang(soDonHang)
                .maDonHangKenh(orderId)
                .kenhBanHang(kenh)
                .khachHang(khachHang)
                .khoXuat(khoXuatDonHang)
                .loaiChungTu("don_ban_hang")
                .ngayDatHang(Instant.now())
                .trangThai(trangThaiShopifyMoi)
                .tienHang(subtotal)
                .phiVanChuyen(shippingFee)
                .tongCong(totalPrice)
                .trangThaiThanhToan(ttThanhToan)
                .diaChiGiaoHang(diaChi)
                .ghiChu(shopifyNote)
                .build();

        DonBanHang savedOrder = donBanHangRepository.save(don);
        if (trangThaiShopifyMoi == ITrangThaiDonBanHang.NHAP) {
            demDonNhapMoi(kenh);
        }

        // Lưu chi tiết các dòng sản phẩm; dòng chưa liên kết SKU bị bỏ → báo quản trị viên
        Map<String, Integer> skuThieu = new LinkedHashMap<>();
        BigDecimal tongTienHangHeThong = BigDecimal.ZERO;
        int soDongDaMap = 0;
        JsonNode lineItems = orderNode.path("line_items");
        if (lineItems.isArray()) {
            for (JsonNode itemNode : lineItems) {
                String sku = itemNode.path("sku").asText("");
                String variantId = itemNode.path("variant_id").asText("");
                BigDecimal qty = new BigDecimal(itemNode.path("quantity").asText("1"));
                BigDecimal price = resolveShopifyLineItemUnitPrice(itemNode);

                // Tìm biến thể tương ứng
                BienTheSanPham bt = null;
                if (!sku.isBlank()) {
                    bt = bienTheSanPhamRepository.findByMaSkuIgnoreCase(sku.trim()).orElse(null);
                }
                if (bt == null && !variantId.isBlank()) {
                    var mapping = trangThaiDongBoSanPhamRepository.findByKenhBanHangIdAndMaSanPhamKenh(kenh.getId(), variantId);
                    if (mapping.isPresent()) {
                        bt = mapping.get().getBienTheSanPham();
                    }
                }

                if (bt != null) {
                    BigDecimal donGiaSan = resolveDonGiaSan(price, bt);
                    BigDecimal thanhTienDong = qty.multiply(donGiaSan);
                    tongTienHangHeThong = tongTienHangHeThong.add(thanhTienDong);
                    soDongDaMap++;
                    ChiTietDonBanHang chiTiet = ChiTietDonBanHang.builder()
                            .donBanHang(savedOrder)
                            .bienTheSanPham(bt)
                            .soLuongDat(qty)
                            .soLuongDaGiao(BigDecimal.ZERO)
                            .donGia(donGiaSan)
                            .tienGiamGia(clampGiamGia(giamGiaCuaDong(itemNode, thanhTienDong), thanhTienDong))
                            .ghiChu(itemNode.path("title").asText(""))
                            .build();
                    chiTietDonBanHangRepository.save(chiTiet);
                    if (kenhBanHangDongBoService != null && bt.getId() != null) {
                        Integer btId = bt.getId();
                        SauCommit.chay("Đẩy tồn cập nhật tức thì sau đơn Shopify mới",
                                () -> kenhBanHangDongBoService.dayTonKhoKhanCap(btId));
                    }
                } else {
                    skuThieu.merge(maDongThieu(sku, variantId, itemNode.path("title").asText("")), qty.intValue(), Integer::sum);
                }
            }
        }
        if (skuThieu.isEmpty() && soDongDaMap > 0 && tongTienHangHeThong.compareTo(BigDecimal.ZERO) > 0
                && (savedOrder.getTienHang() == null || savedOrder.getTienHang().compareTo(BigDecimal.ZERO) <= 0)) {
            savedOrder.setTienHang(tongTienHangHeThong);
            donBanHangRepository.save(savedOrder);
        }
        ghiNhanDonThieuDong(kenh, savedOrder.getSoDonHang(), skuThieu, false);
        ghiNhanDonCoSanPhamNgung(kenh, savedOrder);
        return true;
    }

    /** Bắt đầu một lượt lấy đơn của kênh: gom đơn thiếu dòng để báo một lần ở cuối lượt. */
    private void batDauLuot() {
        donThieuDongLuot.set(new ArrayList<>());
        donSpNgungLuot.set(new ArrayList<>());
        donNhapMoiLuot.set(new int[1]);
    }

    /** Vừa tạo một đơn Nháp: trong lượt thì đếm (báo ở cuối lượt), gọi lẻ thì báo ngay. */
    private void demDonNhapMoi(KenhBanHang kenh) {
        int[] dem = donNhapMoiLuot.get();
        if (dem != null) dem[0]++;
        else if (thongBaoXuatKhoService != null) thongBaoXuatKhoService.donSanMoi(kenh);
    }

    /**
     * Cuối lượt lấy đơn: có đơn mới thì báo quản trị viên số đơn chờ gửi sang kho (đếm lại từ dữ liệu, đơn TikTok tạo thẳng
     * ở trạng thái khác không tính); có đơn thiếu dòng thì báo một lần cho cả lượt.
     */
    private void ketThucLuot(KenhBanHang kenh, int soDonMoi) {
        List<ThongBaoXuatKhoService.DonThieuDong> thieu = donThieuDongLuot.get();
        int[] nhapMoi = donNhapMoiLuot.get();
        donThieuDongLuot.remove();
        List<ThongBaoXuatKhoService.DonCoSanPhamNgung> coSpNgung = donSpNgungLuot.get();
        donSpNgungLuot.remove();
        donNhapMoiLuot.remove();
        if (thongBaoXuatKhoService == null) return;
        // Chỉ đơn mới ở Nháp (đơn TikTok tạo thẳng ở Đã giao / Hoàn thành không cần gửi sang kho)
        if (nhapMoi != null && nhapMoi[0] > 0) thongBaoXuatKhoService.donSanMoi(kenh);
        if (thieu != null && !thieu.isEmpty()) thongBaoXuatKhoService.donSanThieuDong(kenh, thieu);
        if (coSpNgung != null && !coSpNgung.isEmpty()) thongBaoXuatKhoService.donSanCoSanPhamNgung(kenh, coSpNgung);
    }

    /** Đơn vừa tạo thiếu dòng: trong lượt thì gom, gọi lẻ (ngoài lượt) thì báo ngay. */
    private void ghiNhanDonThieuDong(KenhBanHang kenh, String soDon, Map<String, Integer> skuThieu, boolean khongLayDuocDong) {
        if (skuThieu.isEmpty() && !khongLayDuocDong) return;
        ThongBaoXuatKhoService.DonThieuDong d = new ThongBaoXuatKhoService.DonThieuDong(soDon, skuThieu, khongLayDuocDong);
        List<ThongBaoXuatKhoService.DonThieuDong> luot = donThieuDongLuot.get();
        if (luot != null) luot.add(d);
        else if (thongBaoXuatKhoService != null) thongBaoXuatKhoService.donSanThieuDong(kenh, List.of(d));
    }

    /**
     * Đơn sàn vừa tạo có dòng thuộc sản phẩm đã ngừng kinh doanh (liên kết sàn còn, khách đặt trước khi tồn về 0…): vẫn
     * nhận đơn vì khách đã đặt, nhưng báo quản trị viên kiểm tra trước khi gửi sang kho. Trong lượt thì gom, gọi lẻ thì báo ngay.
     */
    private void ghiNhanDonCoSanPhamNgung(KenhBanHang kenh, DonBanHang don) {
        if (don == null || don.getId() == null || chiTietDonBanHangRepository == null) return;
        Map<String, Integer> sku = new LinkedHashMap<>();
        for (Object[] r : chiTietDonBanHangRepository.skuSanPhamNgungTrongDon(don.getId())) {
            if (r[0] == null) continue;
            sku.merge(r[0].toString(), r[1] == null ? 0 : ((Number) r[1]).intValue(), Integer::sum);
        }
        if (sku.isEmpty()) return;
        ThongBaoXuatKhoService.DonCoSanPhamNgung d = new ThongBaoXuatKhoService.DonCoSanPhamNgung(don.getSoDonHang(), sku);
        List<ThongBaoXuatKhoService.DonCoSanPhamNgung> luot = donSpNgungLuot.get();
        if (luot != null) luot.add(d);
        else if (thongBaoXuatKhoService != null) thongBaoXuatKhoService.donSanCoSanPhamNgung(kenh, List.of(d));
    }

    /** Mã hiển thị của dòng chưa liên kết: SKU, không có thì mã biến thể / mã của sàn, cuối cùng là tên. */
    private static String maDongThieu(String... ung) {
        for (String m : ung) {
            if (m != null && !m.isBlank()) return m.trim();
        }
        return "?";
    }

    /**
     * Giảm giá của một dòng Shopify (tiền shop, đã gồm thuế như giá dòng): cộng discount_allocations của dòng; đơn cũ
     * không có mảng này thì lấy total_discount. Giữ trong [0, tiền dòng] để xuất kế toán tách được thuế.
     */
    static BigDecimal giamGiaCuaDong(JsonNode itemNode, BigDecimal tienDong) {
        BigDecimal giam = BigDecimal.ZERO;
        JsonNode phanBo = itemNode.path("discount_allocations");
        if (phanBo.isArray() && !phanBo.isEmpty()) {
            for (JsonNode a : phanBo) {
                giam = giam.add(soTien(a.path("amount").asText("0")));
            }
        } else {
            giam = soTien(itemNode.path("total_discount").asText("0"));
        }
        if (giam.signum() < 0) {
            return BigDecimal.ZERO;
        }
        return giam.min(tienDong).setScale(2, java.math.RoundingMode.HALF_UP);
    }

    private static BigDecimal soTien(String chu) {
        try {
            return new BigDecimal(chu.trim());
        } catch (NumberFormatException e) {
            return BigDecimal.ZERO;
        }
    }

    /** Số đơn khi SHP-&lt;số&gt; đã thuộc đơn khác: thêm 4 số cuối id đơn Shopify, vẫn trùng thì thêm cả id (cột UNIQUE, 50 ký tự). */
    String soDonHangKhongTrung(String soDonHang, String orderId) {
        String duoi = orderId.length() > 4 ? orderId.substring(orderId.length() - 4) : orderId;
        String ung = soDonHang + "-" + duoi;
        if (donBanHangRepository.findBySoDonHang(ung).isEmpty()) {
            return ung;
        }
        return soDonHang + "-" + orderId;
    }

    /**
     * Khách của đơn Shopify:
     * 1. Có SĐT / email: tìm khách theo SĐT rồi email; chưa có thì tạo khách mới.
     * 2. Không có SĐT lẫn email (app chưa được Shopify cho xem hai trường này, đơn nhân viên tạo tay…) nhưng có
     *    customer.id: một người mua là một khách mã KH-SP-&lt;customer.id&gt;, giữ tên, mua lại vẫn về đúng khách đó.
     * 3. Không có cả customer.id: khách lẻ mặc định KHLE.
     * Không ghi SĐT / email giả: trường nào sàn không gửi thì để trống.
     */
    KhachHang resolveCustomer(JsonNode customerNode, JsonNode shippingNode) {
        String phone = customerNode.path("phone").asText("").trim();
        if (phone.isBlank()) {
            phone = shippingNode.path("phone").asText("").trim();
        }
        String email = customerNode.path("email").asText("").trim();
        String shopifyKhachId = customerNode.path("id").asText("").trim();
        String name = (customerNode.path("first_name").asText("") + " " + customerNode.path("last_name").asText("")).trim();
        if (name.isBlank()) {
            name = shippingNode.path("name").asText("").trim();
        }

        if (!phone.isBlank()) {
            Optional<KhachHang> khOpt = khachHangRepository.findFirstBySoDienThoai(phone);
            if (khOpt.isPresent()) return khOpt.get();
        }
        if (!email.isBlank()) {
            Optional<KhachHang> khOpt = khachHangRepository.findFirstByEmail(email);
            if (khOpt.isPresent()) return khOpt.get();
        }

        boolean coLienHe = !phone.isBlank() || !email.isBlank();
        if (!coLienHe && shopifyKhachId.isBlank()) {
            // Tìm theo MÃ khách — KHLE không có số điện thoại
            Optional<KhachHang> khLeOpt = khachHangRepository.findByMaKhachHang(KhachHang.MA_KHACH_LE);
            if (khLeOpt.isPresent()) return khLeOpt.get();
        }

        String suffix;
        if (!phone.isBlank()) {
            suffix = phone.replaceAll("\\D", "");
        } else if (!shopifyKhachId.isBlank()) {
            suffix = shopifyKhachId;
        } else {
            suffix = String.valueOf(System.currentTimeMillis() % 1000000);
        }
        String maKh = "KH-SP-" + suffix;
        if (maKh.length() > 30) maKh = maKh.substring(0, 30);
        // Mã đã có (người mua này từ đơn trước, hoặc cùng dãy số SĐT viết khác kiểu): dùng lại, không tạo trùng mã
        Optional<KhachHang> khTheoMa = khachHangRepository.findByMaKhachHang(maKh);
        if (khTheoMa.isPresent()) return khTheoMa.get();

        return luuKhachTuSan(KhachHang.builder()
                .maKhachHang(maKh)
                .tenKhachHang(name.isBlank() ? "Khách hàng Shopify" : name)
                .soDienThoai(phone.isBlank() ? null : phone)
                .email(email.isBlank() ? null : email)
                .trangThai(1)
                .build(), INguonNhatKy.shopify);
    }

    private String extractShippingAddress(JsonNode shipNode) {
        if (shipNode.isMissingNode() || shipNode.isNull()) return "";
        return String.join(", ",
                shipNode.path("address1").asText(""),
                shipNode.path("city").asText(""),
                shipNode.path("province").asText(""),
                shipNode.path("country").asText("")
        ).replaceAll("^, |, $", "").trim();
    }

    // ═══════════════════════════════════════════════════════════════════
    // LAZADA ORDER SYNCING
    // ═══════════════════════════════════════════════════════════════════

    public int syncLazadaOrders(KenhBanHang kenh) {
        return syncLazadaOrders(kenh, getChuKyPhut());
    }

    public int syncLazadaOrders(KenhBanHang kenh, int intervalMins) {
        int bufferMinutes = Math.max(intervalMins + 5, 10);
        return syncLazadaOrders(kenh, Instant.now().minus(Duration.ofMinutes(bufferMinutes)), null);
    }

    /**
     * Kéo đơn Lazada theo cửa sổ [tuNgay, denNgay]:
     * gọi lazadaClient.getOrders -> xử lý từng đơn (`processSingleLazadaOrder` tạo/cập nhật `don_ban_hang`) -> đối soát đơn mở.
     */
    public int syncLazadaOrders(KenhBanHang kenh, Instant tuNgay, Instant denNgay) {
        String maKenh = kenh.getMaKenh();
        String appKey = kenhBanHangService.getLazadaAppKey(maKenh);
        String appSecret = kenhBanHangService.getDecryptedLazadaAppSecret(maKenh);
        String accessToken = kenhBanHangService.getDecryptedLazadaAccessToken(maKenh);

        if (appKey == null || appSecret == null || accessToken == null) {
            log.warn("[JOB-01] Kênh {} chưa có credential đầy đủ (AppKey/Secret/Token), bỏ qua đợt sync", kenh.getMaKenh());
            return 0;
        }

        int syncedCount = 0;
        try {
            JsonNode root = lazadaClient.getOrders(appKey, appSecret, accessToken, tuNgay, 50, 0);
            if (kenh.getId() != null) {
                lanLayDonCuoi.put(kenh.getId(), Instant.now());
            }

            String code = root.path("code").asText("");
            if ("0".equals(code)) {
                Set<String> daXuLy = new HashSet<>();
                JsonNode orders = root.path("data").path("orders");
                if (orders.isArray()) {
                    batDauLuot();
                    for (JsonNode orderNode : orders) {
                        String oid = orderNode.path("order_id").asText("").trim();
                        if (!oid.isBlank()) daXuLy.add(oid);
                        try {
                            if (processSingleLazadaOrder(orderNode, kenh, appKey, appSecret, accessToken)) {
                                syncedCount++;
                            }
                        } catch (Exception ex) {
                            log.error("[JOB-01] Lỗi xử lý đơn hàng Lazada ID {}: {}", orderNode.path("order_id").asText(), ex.getMessage());
                        }
                    }
                    if (syncedCount > 0) {
                        log.info("[JOB-01] Đã đồng bộ thành công {} đơn hàng mới từ Lazada", syncedCount);
                    }
                    ketThucLuot(kenh, syncedCount);
                }
                doiSoatDonMoLazada(kenh, appKey, appSecret, accessToken, tuNgay, daXuLy);
            } else {
                log.warn("[JOB-01] Lazada trả mã lỗi khi lấy đơn: {} - {}", code, root.path("message").asText());
            }
        } catch (Exception e) {
            log.warn("[JOB-01 Error] Lỗi kết nối API đơn hàng Lazada: {}", e.getMessage());
        }
        return syncedCount;
    }

    public int syncTikTokOrders(KenhBanHang kenh) {
        return syncTikTokOrders(kenh, getChuKyPhut());
    }

    public int syncTikTokOrders(KenhBanHang kenh, int intervalMins) {
        int bufferMinutes = Math.max(intervalMins + 5, 10);
        return syncTikTokOrders(kenh, Instant.now().minus(Duration.ofMinutes(bufferMinutes)), Instant.now());
    }

    /**
     * Kéo đơn TikTok Shop (v202309): đảm bảo cache danh mục kho sẵn có -> gọi searchOrders (page_size ở Query Param)
     * -> tạo đơn mới tiền tố TKT-/cập nhật trạng thái hủy & giao vận vào `don_ban_hang`.
     */
    public int syncTikTokOrders(KenhBanHang kenh, Instant tu, Instant den) {
        String appKey = kenhBanHangService.getTikTokAppKey();
        String appSecret = kenhBanHangService.getDecryptedTikTokAppSecret();
        String accessToken = kenhBanHangService.getDecryptedTikTokAccessToken();
        String shopCipher = kenhBanHangService.getTikTokShopCipher();

        // =========================================================================
        // [PRODUCTION FLOW] - Quét đơn hàng thật qua API open-api.tiktokglobalshop.com
        // =========================================================================
        if (appKey == null || appSecret == null || accessToken == null || shopCipher == null || shopCipher.isBlank()) {
            log.warn("[JOB-01] Thiếu thông tin ủy quyền hoặc shopCipher cho TikTok Shop");
            return 0;
        }

        if (kenhBanHangDongBoService != null && kenh != null && kenh.getMaKenh() != null) {
            try {
                kenhBanHangDongBoService.getLocations(kenh.getMaKenh(), false);
            } catch (Exception ignored) {}
        }

        com.dev.backend.dto.request.TikTokOrderSearchRequest req = com.dev.backend.dto.request.TikTokOrderSearchRequest.builder()
                .updateTimeFrom(tu.getEpochSecond())
                .updateTimeTo(den.getEpochSecond())
                .pageSize(50)
                .build();

        int synced = 0;
        try {
            TikTokShopClient client = tiktokShopClient != null ? tiktokShopClient : new TikTokShopClient();
            com.dev.backend.dto.response.customize.TikTokOrderSearchResponse response =
                    client.searchOrders(appKey, appSecret, accessToken, shopCipher, req);

            Set<String> daXuLy = new HashSet<>();
            if (response != null && response.getOrders() != null) {
                batDauLuot();
                try {
                    for (TikTokOrderDto order : response.getOrders()) {
                        if (order != null && order.getId() != null && !order.getId().isBlank()) {
                            daXuLy.add(order.getId().trim());
                        }
                        boolean ok = processSingleTikTokOrder(order, kenh);
                        if (ok) synced++;
                    }
                } finally {
                    ketThucLuot(kenh, synced);
                }
            }
            doiSoatDonMoTikTok(kenh, appKey, appSecret, accessToken, shopCipher, daXuLy);
            lanLayDonCuoi.put(kenh.getId(), Instant.now());
            log.info("[JOB-01] Quét đơn TikTok Shop hoàn tất: {} đơn mới", synced);
        } catch (Exception ex) {
            if (laLoiTokenTikTok(ex)) {
                log.warn("[JOB-01] Access Token TikTok Shop hết hạn hoặc không hợp lệ (401). Tự động làm mới token...");
                boolean refreshed = kenhBanHangService.refreshTikTokAccessToken();
                if (refreshed) {
                    String newAccessToken = kenhBanHangService.getDecryptedTikTokAccessToken();
                    if (newAccessToken != null && !newAccessToken.isBlank()) {
                        try {
                            TikTokShopClient client = tiktokShopClient != null ? tiktokShopClient : new TikTokShopClient();
                            com.dev.backend.dto.response.customize.TikTokOrderSearchResponse retryRes =
                                    client.searchOrders(appKey, appSecret, newAccessToken, shopCipher, req);
                            if (retryRes != null && retryRes.getOrders() != null) {
                                batDauLuot();
                                try {
                                    for (TikTokOrderDto order : retryRes.getOrders()) {
                                        boolean ok = processSingleTikTokOrder(order, kenh);
                                        if (ok) synced++;
                                    }
                                } finally {
                                    ketThucLuot(kenh, synced);
                                }
                            }
                            lanLayDonCuoi.put(kenh.getId(), Instant.now());
                            log.info("[JOB-01] Quét đơn TikTok Shop hoàn tất sau khi refresh token: {} đơn mới", synced);
                            return synced;
                        } catch (Exception retryEx) {
                            log.error("[JOB-01] Quét lại đơn TikTok Shop sau khi refresh token thất bại: {}", retryEx.getMessage());
                        }
                    }
                } else {
                    log.error("[JOB-01] Tự động làm mới Access Token TikTok Shop thất bại. Vui lòng ủy quyền lại gian hàng.");
                }
            } else {
                log.error("[JOB-01] Lỗi khi quét đơn hàng từ TikTok Shop: {}", ex.getMessage());
            }
        }
        return synced;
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
        if (ex instanceof com.dev.backend.exception.customize.LoiCoMaException lcme) {
            if (com.dev.backend.exception.customize.MaLoi.TIKTOK_TOKEN_EXPIRED.equals(lcme.getMa())) return true;
            if (org.springframework.http.HttpStatus.UNAUTHORIZED.equals(lcme.getStatus())) return true;
        }
        if (ex instanceof org.springframework.web.client.HttpStatusCodeException hsce
                && hsce.getStatusCode().value() == org.springframework.http.HttpStatus.UNAUTHORIZED.value()) {
            return true;
        }
        String msg = ex.getMessage();
        if (msg != null && DAU_HIEU_TOKEN_TIKTOK_HET_HAN.matcher(msg).find()) return true;
        return ex.getCause() != null && ex.getCause() != ex && laLoiTokenTikTok(ex.getCause());
    }

    @Transactional(rollbackFor = Exception.class)
    public boolean processSingleTikTokOrder(TikTokOrderDto order, KenhBanHang kenh) {
        if (order == null || order.getId() == null || order.getId().isBlank()) return false;
        String orderId = order.getId().trim();
        String soDonHang = "TTS-" + orderId;

        Optional<DonBanHang> existingOpt = donBanHangRepository.findBySoDonHang(soDonHang);
        if (existingOpt.isEmpty()) {
            existingOpt = donBanHangRepository.findByMaDonHangKenh(orderId);
        }

        if (existingOpt.isPresent()) {
            DonBanHang existing = existingOpt.get();
            if ("CANCELLED".equalsIgnoreCase(order.getStatus())) {
                if (existing.getTrangThai() != null && existing.getTrangThai() != ITrangThaiDonBanHang.DA_HUY) {
                    try {
                        String lyDoHuy = order.getCancelReason() != null && !order.getCancelReason().isBlank()
                                ? order.getCancelReason() : "Hủy từ sàn TikTok Shop";
                        donBanHangService.huyDonTuSan(existing.getId(), lyDoHuy);
                        log.info("[JOB-01] Đơn {} đã bị hủy trên TikTok Shop -> Cập nhật trạng thái FCentric = 4", soDonHang);
                    } catch (Exception ex) {
                        log.error("[JOB-01] Lỗi khi hủy đơn {} theo sàn TikTok Shop: {}", soDonHang, ex.getMessage());
                    }
                }
            } else if (order.laYeuCauHuy()) {
                String ghiChuCu = existing.getGhiChu() != null ? existing.getGhiChu() : "";
                if (!ghiChuCu.contains("[KHÁCH YÊU CẦU HỦY]")) {
                    String lyDo = order.getCancelReason() != null && !order.getCancelReason().isBlank()
                            ? order.getCancelReason() : "Khách yêu cầu hủy đơn trên TikTok Shop";
                    existing.setGhiChu("[KHÁCH YÊU CẦU HỦY] " + lyDo + " | " + ghiChuCu);
                    existing.setNgayCapNhat(Instant.now());
                    donBanHangRepository.save(existing);
                    log.warn("[JOB-01] Đơn {} có cờ khách yêu cầu hủy từ TikTok Shop: {}", soDonHang, lyDo);
                    if (thongBaoXuatKhoService != null) {
                        thongBaoXuatKhoService.khachYeuCauHuy(existing, kenh);
                        // Đơn có cờ không gom phiếu nhặt được: số "đơn chờ xuất" của kho giảm
                        if (existing.getKhoXuat() != null) thongBaoXuatKhoService.lamMoiDonChoXuat(existing.getKhoXuat().getId());
                    }
                }
            } else {
                // 1. Đồng bộ trạng thái thanh toán nếu sàn đổi sang đã thanh toán
                String ttThanhToanMoi = TikTokOrderMapper.mapTrangThaiThanhToan(order.getStatus(), order.getPaidTime(), order.getPaymentMethodName());
                if ("da_thanh_toan".equals(ttThanhToanMoi) && !"da_thanh_toan".equals(existing.getTrangThaiThanhToan())) {
                    existing.setTrangThaiThanhToan("da_thanh_toan");
                    existing.setNgayCapNhat(Instant.now());
                    donBanHangRepository.save(existing);
                    log.info("[JOB-01] Đơn {} trên TikTok Shop đã thanh toán -> Cập nhật trạng thái thanh toán = da_thanh_toan", soDonHang);
                }

                // 2. Đồng bộ trạng thái giao hàng / hoàn thành theo sàn TikTok Shop
                if (order.getStatus() != null && !order.getStatus().isBlank()) {
                    try {
                        donBanHangService.capNhatTrangThaiGiaoHangTuSan(existing.getId(), order.getStatus());
                    } catch (Exception ex) {
                        log.error("[JOB-01] Lỗi khi cập nhật trạng thái giao hàng đơn {} theo TikTok Shop: {}", soDonHang, ex.getMessage());
                    }
                }

                // 3. Đồng bộ bổ sung mã vận đơn và đơn vị vận chuyển nếu có
                String currentNote = existing.getGhiChu() != null ? existing.getGhiChu() : "";
                if (!currentNote.contains("[VẬN ĐƠN:") && order.getTrackingNumber() != null && !order.getTrackingNumber().isBlank()) {
                    String trackingInfo = "[VẬN ĐƠN: " + order.getTrackingNumber().trim() +
                            (order.getShippingProvider() != null && !order.getShippingProvider().isBlank() ? " - " + order.getShippingProvider().trim() : "") + "]";
                    existing.setGhiChu((currentNote.isBlank() ? "" : currentNote + " | ") + trackingInfo);
                    existing.setNgayCapNhat(Instant.now());
                    donBanHangRepository.save(existing);
                    log.info("[JOB-01] Cập nhật mã vận đơn TikTok Shop {} ({}) cho đơn {}", order.getTrackingNumber(), order.getShippingProvider(), soDonHang);
                }

                // 4. Tự động khắc phục tổng tiền & đơn giá cho các đơn cũ từng bị lưu sai theo giá hệ thống
                BigDecimal hNiemYet = resolveTikTokTienHangNiemYet(order, kenh);
                boolean daChuaDonGiaTt = suaDonGiaSanChoDonCuTikTok(existing, order, kenh, hNiemYet);
                if (!TaiChinhDonSanHelper.isDaQuyetToanThucSu(existing.getGhiChu(), existing.getTrangThai())) {
                    try {
                        com.dev.backend.dto.response.customize.TaiChinhDonSanDto taiChinh =
                                TaiChinhDonSanHelper.mergeGiuMetadataCu(
                                        TaiChinhDonSanHelper.extract(existing.getGhiChu()).orElse(null),
                                        layTaiChinhTikTokChoDon(order, kenh, false));
                        BigDecimal hTotal = parseTikTokDecimal(order.layTongTienThanhToan());
                        BigDecimal hSf = taiChinh != null && taiChinh.getPhiVanChuyenNguoiMua() != null
                                ? taiChinh.getPhiVanChuyenNguoiMua()
                                : parseTikTokDecimal(order.layPhiVanChuyen());
                        BigDecimal hThucNhan = taiChinh != null && taiChinh.getDoanhThuThucNhan() != null
                                ? taiChinh.getDoanhThuThucNhan()
                                : tinhDoanhThuTamTinhTuTaiChinh(taiChinh, hNiemYet);

                        boolean changed = daChuaDonGiaTt;
                        if (hNiemYet.compareTo(BigDecimal.ZERO) > 0
                                && (existing.getTienHang() == null || existing.getTienHang().compareTo(BigDecimal.ZERO) <= 0)) {
                            existing.setTienHang(hNiemYet);
                            changed = true;
                        }
                        if (!hSf.equals(existing.getPhiVanChuyen())) {
                            existing.setPhiVanChuyen(hSf);
                            changed = true;
                        }
                        if (hThucNhan.compareTo(BigDecimal.ZERO) > 0 && !hThucNhan.equals(existing.getTongCong())) {
                            existing.setTongCong(hThucNhan);
                            changed = true;
                        }
                        String updatedNote = existing.getGhiChu();
                        if (updatedNote != null && updatedNote.contains("[COD:") && hTotal.compareTo(BigDecimal.ZERO) > 0) {
                            updatedNote = ShopeeWaybillMetadataHelper.upsertTag(
                                    updatedNote, ShopeeWaybillMetadataHelper.TAG_COD,
                                    hTotal.stripTrailingZeros().toPlainString());
                        }
                        if (taiChinh != null) {
                            updatedNote = com.dev.backend.utils.TaiChinhDonSanHelper.upsert(updatedNote, taiChinh);
                        }
                        if (!Objects.equals(updatedNote, existing.getGhiChu())) {
                            existing.setGhiChu(updatedNote);
                            changed = true;
                        }
                        if (changed) {
                            existing.setNgayCapNhat(Instant.now());
                            donBanHangRepository.save(existing);
                        }
                    } catch (Exception ex) {
                        log.warn("[JOB-01] Không thể cập nhật tài chính cho đơn TikTok {}: {}", soDonHang, ex.getMessage());
                    }
                } else if (daChuaDonGiaTt) {
                    existing.setNgayCapNhat(Instant.now());
                    donBanHangRepository.save(existing);
                }

                // 5. Lưu package_id vào ghi chú nếu chưa có
                String pkgId = order.getFirstPackageId();
                String noteToCheck = existing.getGhiChu() != null ? existing.getGhiChu() : "";
                if (pkgId != null && !pkgId.isBlank() && !noteToCheck.contains("[KIỆN:")) {
                    existing.setGhiChu((noteToCheck.isBlank() ? "" : noteToCheck + " | ") + "[KIỆN: " + pkgId + "]");
                    existing.setNgayCapNhat(Instant.now());
                    donBanHangRepository.save(existing);
                }
            }

            if (!"CANCELLED".equalsIgnoreCase(order.getStatus())
                    && Integer.valueOf(ITrangThaiDonBanHang.NHAP).equals(existing.getTrangThai())
                    && existing.getDanhSachNhatHang() == null) {
                String whTuDon = order.resolveWarehouseId();
                String curNote = existing.getGhiChu() != null ? existing.getGhiChu() : "";
                boolean dirty = false;
                if (whTuDon != null && !curNote.contains("[KHO SÀN:")) {
                    existing.setGhiChu((curNote.isBlank() ? "" : curNote + " | ") + "[KHO SÀN: " + whTuDon + "]");
                    dirty = true;
                }
                String maKhoTra = whTuDon != null ? whTuDon
                        : com.dev.backend.services.impl.entities.KenhBanHangDongBoServiceImpl.trichXuatMaKhoSanTuGhiChu(existing.getGhiChu());
                Kho khoDung = resolveKhoXuatDonSan(kenh, maKhoTra);
                if (khoDung != null && khoDung.getId() != null
                        && (existing.getKhoXuat() == null || !khoDung.getId().equals(existing.getKhoXuat().getId()))) {
                    existing.setKhoXuat(khoDung);
                    dirty = true;
                    log.info("[JOB-01] Đồng bộ lại kho xuất đơn Nháp TikTok {} -> {}", soDonHang, khoDung.getTenKho());
                }
                if (dirty) {
                    existing.setNgayCapNhat(Instant.now());
                    donBanHangRepository.save(existing);
                }
            }
            return false;
        }

        TikTokRecipientAddressDto addr = order.getRecipientAddress();
        String phone = addr != null && addr.getPhoneNumber() != null ? addr.getPhoneNumber().trim() : "";
        KhachHang khachHang = resolveTikTokCustomer(order, addr, phone);

        BigDecimal totalPrice = parseTikTokDecimal(order.layTongTienThanhToan());
        com.dev.backend.dto.response.customize.TaiChinhDonSanDto taiChinh =
                layTaiChinhTikTokChoDon(order, kenh, false);
        BigDecimal shippingFee = taiChinh != null && taiChinh.getPhiVanChuyenNguoiMua() != null
                ? taiChinh.getPhiVanChuyenNguoiMua()
                : parseTikTokDecimal(order.layPhiVanChuyen());
        BigDecimal price = resolveTikTokTienHangNiemYet(order, kenh);
        BigDecimal netTotal = taiChinh != null && taiChinh.getDoanhThuThucNhan() != null
                ? taiChinh.getDoanhThuThucNhan()
                : tinhDoanhThuTamTinhTuTaiChinh(taiChinh, price);

        String address = addr != null && addr.getFullAddress() != null ? addr.getFullAddress() : "";
        String whTuDon = order.resolveWarehouseId();
        Kho defaultKho = resolveKhoXuatDonSan(kenh, whTuDon);

        Instant ngayDat = Instant.now();
        if (order.getCreateTime() != null) {
            long ctVal = order.getCreateTime();
            ngayDat = ctVal > 1_000_000_000_000L ? Instant.ofEpochMilli(ctVal) : Instant.ofEpochSecond(ctVal);
        }
        int trangThai = TikTokOrderMapper.mapTrangThaiDonHang(order.getStatus());
        String ttThanhToan = TikTokOrderMapper.mapTrangThaiThanhToan(order.getStatus(), order.getPaidTime(), order.getPaymentMethodName());

        StringBuilder noteBuilder = new StringBuilder();
        if (order.laYeuCauHuy()) {
            noteBuilder.append("[KHÁCH YÊU CẦU HỦY] ").append(order.getCancelReason() != null ? order.getCancelReason() : "").append(" | ");
        }
        noteBuilder.append("Đơn hàng đồng bộ tự động từ TikTok Shop #").append(orderId);
        if (whTuDon != null) {
            noteBuilder.append(" | [KHO SÀN: ").append(whTuDon).append("]");
        }
        if (order.getFirstPackageId() != null && !order.getFirstPackageId().isBlank()) {
            noteBuilder.append(" | [KIỆN: ").append(order.getFirstPackageId().trim()).append("]");
        }
        if (order.getTrackingNumber() != null && !order.getTrackingNumber().isBlank()) {
            noteBuilder.append(" | [VẬN ĐƠN: ").append(order.getTrackingNumber().trim());
            if (order.getShippingProvider() != null && !order.getShippingProvider().isBlank()) {
                noteBuilder.append(" - ").append(order.getShippingProvider().trim());
            }
            noteBuilder.append("]");
        }

        String finalTikTokNote = com.dev.backend.utils.TaiChinhDonSanHelper.upsert(noteBuilder.toString(), taiChinh);
        if (trangThai == ITrangThaiDonBanHang.DA_HUY) {
            netTotal = BigDecimal.ZERO;
            if (taiChinh != null) {
                taiChinh.setTrangThaiQuyetToan(com.dev.backend.dto.response.customize.TaiChinhDonSanDto.TRANG_THAI_DA_QUYET_TOAN);
                taiChinh.setDoanhThuThucNhan(BigDecimal.ZERO);
                finalTikTokNote = com.dev.backend.utils.TaiChinhDonSanHelper.upsert(finalTikTokNote, taiChinh);
            }
        }

        DonBanHang don = DonBanHang.builder()
                .soDonHang(soDonHang)
                .maDonHangKenh(orderId)
                .kenhBanHang(kenh)
                .khachHang(khachHang)
                .khoXuat(defaultKho)
                .loaiChungTu("don_ban_hang")
                .ngayDatHang(ngayDat)
                .trangThai(trangThai)
                .tienHang(price)
                .phiVanChuyen(shippingFee)
                .tongCong(netTotal)
                .trangThaiThanhToan(ttThanhToan)
                .diaChiGiaoHang(address)
                .ghiChu(finalTikTokNote)
                .build();

        DonBanHang savedOrder = donBanHangRepository.save(don);
        if (order.laYeuCauHuy() && thongBaoXuatKhoService != null) thongBaoXuatKhoService.khachYeuCauHuy(savedOrder, kenh);
        if (Integer.valueOf(0).equals(savedOrder.getTrangThai())) demDonNhapMoi(kenh);

        Map<String, Integer> skuThieu = new LinkedHashMap<>();
        BigDecimal tongTienHangHeThongTt = BigDecimal.ZERO;
        int soDongDaMapTt = 0;
        if (order.getLineItems() != null) {
            for (TikTokOrderItemDto it : order.getLineItems()) {
                String sellerSku = it.getSellerSku() != null ? it.getSellerSku().trim() : "";
                String skuId = it.getSkuId() != null ? it.getSkuId().trim() : "";

                BienTheSanPham bt = null;
                if (!sellerSku.isBlank()) {
                    bt = bienTheSanPhamRepository.findByMaSkuIgnoreCase(sellerSku).orElse(null);
                }
                if (bt == null && !skuId.isBlank()) {
                    bt = bienTheSanPhamRepository.findByMaSkuIgnoreCase(skuId).orElse(null);
                }
                if (bt == null && !sellerSku.isBlank()) {
                    var mapping = trangThaiDongBoSanPhamRepository.findByKenhBanHangIdAndMaSanPhamKenh(kenh.getId(), sellerSku);
                    if (mapping.isPresent()) {
                        bt = mapping.get().getBienTheSanPham();
                    }
                }

                BigDecimal salePrice = parseTikTokDecimal(it.getSalePrice());
                BigDecimal itemPrice = resolveTikTokLineItemUnitPrice(it, order);
                BigDecimal sl = (it.getQuantity() != null && it.getQuantity() > 0)
                        ? BigDecimal.valueOf(it.getQuantity()) : BigDecimal.ONE;
                BigDecimal giamGiaDong = itemPrice.compareTo(salePrice) > 0 && salePrice.compareTo(BigDecimal.ZERO) > 0
                        ? itemPrice.subtract(salePrice).multiply(sl)
                        : BigDecimal.ZERO;

                if (bt != null) {
                    BigDecimal donGiaSan = resolveDonGiaSan(itemPrice, bt);
                    BigDecimal thanhTienDong = donGiaSan.multiply(sl);
                    tongTienHangHeThongTt = tongTienHangHeThongTt.add(thanhTienDong);
                    soDongDaMapTt++;
                    ChiTietDonBanHang chiTiet = ChiTietDonBanHang.builder()
                            .donBanHang(savedOrder)
                            .bienTheSanPham(bt)
                            .soLuongDat(sl)
                            .soLuongDaGiao(BigDecimal.ZERO)
                            .donGia(donGiaSan)
                            .tienGiamGia(clampGiamGia(giamGiaDong, thanhTienDong))
                            .ghiChu(it.getProductName() != null ? it.getProductName() : "")
                            .build();
                    chiTietDonBanHangRepository.save(chiTiet);
                    if (kenhBanHangDongBoService != null && bt.getId() != null) {
                        Integer btId = bt.getId();
                        SauCommit.chay("Đẩy tồn cập nhật tức thì sau đơn TikTok mới",
                                () -> kenhBanHangDongBoService.dayTonKhoKhanCap(btId));
                    }
                } else {
                    skuThieu.merge(maDongThieu(sellerSku, skuId, it.getProductName()), sl.intValue(), Integer::sum);
                }
            }
        }
        if (skuThieu.isEmpty() && soDongDaMapTt > 0 && tongTienHangHeThongTt.compareTo(BigDecimal.ZERO) > 0
                && (savedOrder.getTienHang() == null || savedOrder.getTienHang().compareTo(BigDecimal.ZERO) <= 0)) {
            savedOrder.setTienHang(tongTienHangHeThongTt);
            donBanHangRepository.save(savedOrder);
        }
        ghiNhanDonThieuDong(kenh, savedOrder.getSoDonHang(), skuThieu, false);
        ghiNhanDonCoSanPhamNgung(kenh, savedOrder);

        return true;
    }

    @Transactional(rollbackFor = Exception.class)
    public boolean processSingleLazadaOrder(JsonNode orderNode, KenhBanHang kenh, String appKey, String appSecret, String accessToken) {
        String orderId = orderNode.path("order_id").asText();
        String orderNumber = orderNode.path("order_number").asText(orderId);
        String prefix = "LZD-";
        String soDonHang = prefix + orderNumber;

        Optional<DonBanHang> existingOpt = donBanHangRepository.findBySoDonHang(soDonHang);
        if (existingOpt.isEmpty()) {
            existingOpt = donBanHangRepository.findByMaDonHangKenh(orderId);
        }

        String address = extractLazadaAddress(orderNode);

        if (existingOpt.isPresent()) {
            DonBanHang existing = existingOpt.get();
            // Khắc phục đơn cũ từng bị gán nhầm sang khách hàng ID 1 hoặc khách hàng dùng chung sai người
            boolean canKhacPhuc = false;
            if (existing.getKhachHang() == null || Objects.equals(existing.getKhachHang().getId(), 1)) {
                canKhacPhuc = true;
            } else {
                String lzdCustomerName = extractLazadaCustomerName(orderNode);
                String currentKhName = existing.getKhachHang().getTenKhachHang();
                if (!lzdCustomerName.isBlank() && currentKhName != null && !currentKhName.isBlank()
                        && !lzdCustomerName.equalsIgnoreCase(currentKhName)) {
                    canKhacPhuc = true;
                }
            }

            if (canKhacPhuc) {
                KhachHang correctKh = resolveLazadaCustomer(orderNode, orderNumber, address);
                if (correctKh != null && !Objects.equals(correctKh.getId(), 1)) {
                    existing.setKhachHang(correctKh);
                    if (orderNode.has("created_at") && !orderNode.path("created_at").asText("").isBlank()) {
                        existing.setNgayDatHang(parseLazadaDate(orderNode.path("created_at").asText("")));
                    }
                    if (existing.getDiaChiGiaoHang() == null || existing.getDiaChiGiaoHang().isBlank()) {
                        existing.setDiaChiGiaoHang(address);
                    }
                    donBanHangRepository.save(existing);
                    log.info("[JOB-01] Khắc phục đơn Lazada {} bị gán nhầm khách -> chuyển sang khách {} (ID {}, Mã {})",
                            soDonHang, correctKh.getTenKhachHang(), correctKh.getId(), correctKh.getMaKhachHang());
                }
            }

            String statuses = orderNode.path("statuses").toString().toLowerCase();
            String orderStatus = orderNode.path("status").asText("").toLowerCase();
            String combinedStatus = statuses + " " + orderStatus;

            if (combinedStatus.contains("canceled") || combinedStatus.contains("cancelled")) {
                if (existing.getTrangThai() != null && existing.getTrangThai() != ITrangThaiDonBanHang.DA_HUY) {
                    try {
                        donBanHangService.huyDonTuSan(existing.getId(), "Hủy từ sàn Lazada");
                        log.info("[JOB-01] Đơn {} đã bị hủy trên Lazada -> Cập nhật trạng thái FCentric = 4", soDonHang);
                    } catch (Exception ex) {
                        log.error("[JOB-01] Lỗi khi hủy đơn {} theo sàn Lazada: {}", soDonHang, ex.getMessage());
                    }
                }
            } else {
                try {
                    donBanHangService.capNhatTrangThaiGiaoHangTuSan(existing.getId(), combinedStatus);
                } catch (Exception ex) {
                    log.error("[JOB-01] Lỗi khi cập nhật trạng thái giao hàng đơn {} theo sàn Lazada: {}", soDonHang, ex.getMessage());
                }
            }

            // Đồng bộ bổ sung mã vận đơn nếu đơn hàng trước đó chưa kịp lưu
            String currentLzdNote = existing.getGhiChu() != null ? existing.getGhiChu() : "";
            if (!currentLzdNote.contains("[VẬN ĐƠN:")) {
                try {
                    com.dev.backend.dto.response.customize.LazadaOrderTrackingDto tracking =
                            lazadaClient.getOrderTracking(appKey, appSecret, accessToken, orderId);
                    if (tracking != null && tracking.getTrackingCode() != null && !tracking.getTrackingCode().isBlank()) {
                        String trackingInfo = "[VẬN ĐƠN: " + tracking.getTrackingCode().trim() +
                                (tracking.getShipmentProvider() != null && !tracking.getShipmentProvider().isBlank() ? " - " + tracking.getShipmentProvider().trim() : "") + "]";
                        existing.setGhiChu((currentLzdNote.isBlank() ? "" : currentLzdNote + " | ") + trackingInfo);
                        existing.setNgayCapNhat(Instant.now());
                        donBanHangRepository.save(existing);
                        log.info("[JOB-01] Cập nhật mã vận đơn Lazada {} ({}) cho đơn {}", tracking.getTrackingCode(), tracking.getShipmentProvider(), soDonHang);
                    }
                } catch (Exception ex) {
                    log.warn("[JOB-01] Không thể lấy mã vận đơn bổ sung cho đơn {}: {}", soDonHang, ex.getMessage());
                }
            }
            var cuLzdTc = TaiChinhDonSanHelper.extract(existing.getGhiChu()).orElse(null);
            BigDecimal tienHangSanLzd = (cuLzdTc != null && cuLzdTc.getTienHangNiemYet() != null
                    && cuLzdTc.getTienHangNiemYet().compareTo(BigDecimal.ZERO) > 0)
                    ? cuLzdTc.getTienHangNiemYet()
                    : parseLazadaDecimal(orderNode.get("price"));
            List<JsonNode> existingLzdItems = null;
            if (existing.getTrangThai() != null && ITrangThaiDonBanHang.DANG_GIU_HANG.contains(existing.getTrangThai())
                    && lazadaClient != null
                    && (tienHangSanLzd.compareTo(BigDecimal.ZERO) <= 0
                            || existing.getTienHang() == null
                            || existing.getTienHang().compareTo(tienHangSanLzd) != 0)) {
                try {
                    JsonNode itemsExistingRes = lazadaClient.getOrderItems(appKey, appSecret, accessToken, orderId);
                    if (itemsExistingRes != null && "0".equals(itemsExistingRes.path("code").asText(""))
                            && itemsExistingRes.path("data").isArray()) {
                        existingLzdItems = new ArrayList<>();
                        BigDecimal sumNiemYet = BigDecimal.ZERO;
                        for (JsonNode itNode : itemsExistingRes.path("data")) {
                            existingLzdItems.add(itNode);
                            BigDecimal ip = parseLazadaDecimal(itNode.get("item_price"));
                            if (ip.compareTo(BigDecimal.ZERO) <= 0) {
                                ip = parseLazadaDecimal(itNode.get("paid_price"));
                            }
                            BigDecimal iq = parseLazadaDecimal(itNode.get("quantity"));
                            if (iq.compareTo(BigDecimal.ZERO) <= 0) iq = BigDecimal.ONE;
                            if (ip.compareTo(BigDecimal.ZERO) > 0) {
                                sumNiemYet = sumNiemYet.add(ip.multiply(iq));
                            }
                        }
                        if (sumNiemYet.compareTo(BigDecimal.ZERO) > 0) {
                            tienHangSanLzd = sumNiemYet;
                        }
                    }
                } catch (Exception ex) {
                    log.debug("[JOB-01] Không lấy được line items để chữa đơn giá Lazada {}: {}", soDonHang, ex.getMessage());
                }
            }
            boolean daChuaDonGiaLzd = existingLzdItems != null
                    ? suaDonGiaSanChoDonCuLazada(existing, existingLzdItems, kenh, tienHangSanLzd)
                    : suaDonGiaSanChoDonCu(existing, Map.of(), Map.of(), tienHangSanLzd);
            if (!TaiChinhDonSanHelper.isDaQuyetToanThucSu(existing.getGhiChu(), existing.getTrangThai())) {
                com.dev.backend.dto.response.customize.TaiChinhDonSanDto lzdTaiChinh =
                        TaiChinhDonSanHelper.mergeGiuMetadataCu(
                                cuLzdTc,
                                layTaiChinhLazadaChoDon(orderId, orderNode, existingLzdItems, kenh, appKey, appSecret, accessToken, false));
                if (lzdTaiChinh != null) {
                    boolean changed = daChuaDonGiaLzd;
                    if (lzdTaiChinh.getDoanhThuThucNhan() != null
                            && !lzdTaiChinh.getDoanhThuThucNhan().equals(existing.getTongCong())) {
                        existing.setTongCong(lzdTaiChinh.getDoanhThuThucNhan());
                        changed = true;
                    }
                    String updatedNote = com.dev.backend.utils.TaiChinhDonSanHelper.upsert(existing.getGhiChu(), lzdTaiChinh);
                    if (!Objects.equals(updatedNote, existing.getGhiChu())) {
                        existing.setGhiChu(updatedNote);
                        changed = true;
                    }
                    if (changed) {
                        existing.setNgayCapNhat(Instant.now());
                        donBanHangRepository.save(existing);
                    }
                } else if (daChuaDonGiaLzd) {
                    existing.setNgayCapNhat(Instant.now());
                    donBanHangRepository.save(existing);
                }
            } else if (daChuaDonGiaLzd) {
                existing.setNgayCapNhat(Instant.now());
                donBanHangRepository.save(existing);
            }
            return false;
        }

        KhachHang khachHang = resolveLazadaCustomer(orderNode, orderNumber, address);

        JsonNode itemsRes = null;
        List<JsonNode> itemNodes = new ArrayList<>();
        boolean layDuocDong = false;
        try {
            itemsRes = lazadaClient.getOrderItems(appKey, appSecret, accessToken, orderId);
            if (itemsRes != null && "0".equals(itemsRes.path("code").asText(""))) {
                JsonNode items = itemsRes.path("data");
                if (items.isArray()) {
                    layDuocDong = true;
                    for (JsonNode it : items) {
                        itemNodes.add(it);
                    }
                }
            }
        } catch (Exception ex) {
            log.error("[JOB-01] Lỗi lấy line items cho đơn Lazada {}: {}", orderId, ex.getMessage());
        }

        BigDecimal shippingFee = parseLazadaDecimal(orderNode.get("shipping_fee"));
        com.dev.backend.dto.response.customize.TaiChinhDonSanDto lzdTaiChinh =
                layTaiChinhLazadaChoDon(orderId, orderNode, itemNodes, kenh, appKey, appSecret, accessToken, false);
        BigDecimal price = lzdTaiChinh != null && lzdTaiChinh.getTienHangNiemYet() != null
                ? lzdTaiChinh.getTienHangNiemYet()
                : parseLazadaDecimal(orderNode.get("price"));
        BigDecimal netTotal = lzdTaiChinh != null && lzdTaiChinh.getDoanhThuThucNhan() != null
                ? lzdTaiChinh.getDoanhThuThucNhan()
                : tinhDoanhThuTamTinhTuTaiChinh(lzdTaiChinh, price);

        String whTuDon = orderNode.path("warehouse_code").asText("").trim();
        if (whTuDon.isBlank()) {
            whTuDon = orderNode.path("warehouse_id").asText("").trim();
        }
        Kho defaultKho = resolveKhoXuatDonSan(kenh, whTuDon.isBlank() ? null : whTuDon);

        String paymentMethod = orderNode.path("payment_method").asText("").trim();
        boolean daThanhToan = isPaidMethod(paymentMethod);
        int trangThaiLzd = mapLazadaOrderStatus(orderNode);
        if (trangThaiLzd == ITrangThaiDonBanHang.DA_HUY) {
            netTotal = BigDecimal.ZERO;
            if (lzdTaiChinh != null) {
                lzdTaiChinh.setTrangThaiQuyetToan(com.dev.backend.dto.response.customize.TaiChinhDonSanDto.TRANG_THAI_DA_QUYET_TOAN);
                lzdTaiChinh.setDoanhThuThucNhan(BigDecimal.ZERO);
            }
        }

        String remarks = orderNode.path("remarks").asText("").trim();
        String channelName = "Lazada";
        String ghiChu = "Đơn hàng đồng bộ tự động từ " + channelName + " #" + orderNumber;
        if (!whTuDon.isBlank()) {
            ghiChu += " | [KHO SÀN: " + whTuDon + "]";
        }
        if (!remarks.isBlank()) {
            ghiChu += " | Lời nhắn người mua: " + remarks;
        }
        if (!daThanhToan && lzdTaiChinh != null && lzdTaiChinh.getTongKhachTra() != null
                && lzdTaiChinh.getTongKhachTra().compareTo(BigDecimal.ZERO) > 0) {
            ghiChu = ShopeeWaybillMetadataHelper.upsertTag(ghiChu, ShopeeWaybillMetadataHelper.TAG_COD,
                    lzdTaiChinh.getTongKhachTra().stripTrailingZeros().toPlainString());
        }
        ghiChu = com.dev.backend.utils.TaiChinhDonSanHelper.upsert(ghiChu, lzdTaiChinh);

        Instant ngayDat = parseLazadaDate(orderNode.path("created_at").asText(""));

        DonBanHang don = DonBanHang.builder()
                .soDonHang(soDonHang)
                .maDonHangKenh(orderId)
                .kenhBanHang(kenh)
                .khachHang(khachHang)
                .khoXuat(defaultKho)
                .loaiChungTu("don_ban_hang")
                .ngayDatHang(ngayDat)
                .trangThai(trangThaiLzd)
                .tienHang(price)
                .phiVanChuyen(shippingFee)
                .tongCong(netTotal)
                .trangThaiThanhToan(daThanhToan ? "da_thanh_toan" : "chua_thanh_toan")
                .diaChiGiaoHang(address)
                .ghiChu(ghiChu)
                .build();

        DonBanHang savedOrder = donBanHangRepository.save(don);
        if (trangThaiLzd == ITrangThaiDonBanHang.NHAP) {
            demDonNhapMoi(kenh);
        }

        // Dòng chưa liên kết SKU bị bỏ, hoặc không lấy được dòng hàng nào: báo quản trị viên
        Map<String, Integer> skuThieu = new LinkedHashMap<>();
        BigDecimal tongTienHangHeThongLzd = BigDecimal.ZERO;
        int soDongDaMapLzd = 0;
        if (layDuocDong) {
            for (JsonNode it : itemNodes) {
                        String trackingCode = it.path("tracking_code").asText("").trim();
                        String shipmentProvider = it.path("shipment_provider").asText("").trim();
                        String curNote = savedOrder.getGhiChu() != null ? savedOrder.getGhiChu() : "";
                        if (!trackingCode.isBlank() && !curNote.contains("[VẬN ĐƠN:")) {
                            String trackingInfo = "[VẬN ĐƠN: " + trackingCode + (!shipmentProvider.isBlank() ? " - " + shipmentProvider : "") + "]";
                            savedOrder.setGhiChu((curNote.isBlank() ? "" : curNote + " | ") + trackingInfo);
                            donBanHangRepository.save(savedOrder);
                        }
                        String sellerSku = it.path("seller_sku").asText("").trim();
                        String shopSku = it.path("shop_sku").asText("").trim();
                        String sku = it.path("sku").asText("").trim();
                        BigDecimal itemPrice = parseLazadaDecimal(it.get("item_price"));
                        BigDecimal paidPrice = itemPrice;
                        BigDecimal paid = parseLazadaDecimal(it.get("paid_price"));
                        if (paid.compareTo(BigDecimal.ZERO) > 0) {
                            paidPrice = paid;
                            if (itemPrice.compareTo(BigDecimal.ZERO) <= 0) {
                                itemPrice = paid;
                            }
                        }

                        BienTheSanPham bt = null;
                        // 1. Ưu tiên cao nhất: tìm trực tiếp bằng Seller SKU do người bán cấu hình trên sàn
                        if (!sellerSku.isBlank()) {
                            bt = bienTheSanPhamRepository.findByMaSkuIgnoreCase(sellerSku).orElse(null);
                        }
                        // 2. Tiếp theo: tìm theo shop_sku hoặc sku của sàn
                        if (bt == null && !shopSku.isBlank()) {
                            bt = bienTheSanPhamRepository.findByMaSkuIgnoreCase(shopSku).orElse(null);
                        }
                        if (bt == null && !sku.isBlank()) {
                            bt = bienTheSanPhamRepository.findByMaSkuIgnoreCase(sku).orElse(null);
                        }
                        // 3. Tra bảng mapping liên kết sản phẩm sàn nếu có
                        if (bt == null && !sellerSku.isBlank()) {
                            var mapping = trangThaiDongBoSanPhamRepository.findByKenhBanHangIdAndMaSanPhamKenh(kenh.getId(), sellerSku);
                            if (mapping.isPresent()) {
                                bt = mapping.get().getBienTheSanPham();
                            }
                        }
                        if (bt == null && !shopSku.isBlank()) {
                            var mapping = trangThaiDongBoSanPhamRepository.findByKenhBanHangIdAndMaSanPhamKenh(kenh.getId(), shopSku);
                            if (mapping.isPresent()) {
                                bt = mapping.get().getBienTheSanPham();
                            }
                        }

                        BigDecimal soLuong = BigDecimal.ONE;
                        if (it.has("quantity") && !it.path("quantity").asText("").isBlank()) {
                            try {
                                soLuong = new BigDecimal(it.path("quantity").asText("1"));
                            } catch (Exception ignored) {}
                        }

                        if (bt != null) {
                            BigDecimal donGiaSan = resolveDonGiaSan(itemPrice, bt);
                            BigDecimal thanhTienDong = donGiaSan.multiply(soLuong);
                            tongTienHangHeThongLzd = tongTienHangHeThongLzd.add(thanhTienDong);
                            soDongDaMapLzd++;
                            BigDecimal giamGiaDong = itemPrice.compareTo(paidPrice) > 0
                                    ? itemPrice.subtract(paidPrice).multiply(soLuong)
                                    : BigDecimal.ZERO;
                            ChiTietDonBanHang chiTiet = ChiTietDonBanHang.builder()
                                    .donBanHang(savedOrder)
                                    .bienTheSanPham(bt)
                                    .soLuongDat(soLuong)
                                    .soLuongDaGiao(BigDecimal.ZERO)
                                    .donGia(donGiaSan)
                                    .tienGiamGia(clampGiamGia(giamGiaDong, thanhTienDong))
                                    .ghiChu(it.path("name").asText(""))
                                    .build();
                            chiTietDonBanHangRepository.save(chiTiet);
                            if (kenhBanHangDongBoService != null && bt.getId() != null) {
                                Integer btId = bt.getId();
                                SauCommit.chay("Đẩy tồn cập nhật tức thì sau đơn Lazada mới",
                                        () -> kenhBanHangDongBoService.dayTonKhoKhanCap(btId));
                            }
                        } else {
                            skuThieu.merge(maDongThieu(sellerSku, shopSku, sku, it.path("name").asText("")), soLuong.intValue(), Integer::sum);
                        }
            }
        }
        if (skuThieu.isEmpty() && soDongDaMapLzd > 0 && tongTienHangHeThongLzd.compareTo(BigDecimal.ZERO) > 0
                && (savedOrder.getTienHang() == null || savedOrder.getTienHang().compareTo(BigDecimal.ZERO) <= 0)) {
            savedOrder.setTienHang(tongTienHangHeThongLzd);
            donBanHangRepository.save(savedOrder);
        }
        ghiNhanDonThieuDong(kenh, savedOrder.getSoDonHang(), skuThieu, !layDuocDong);
        ghiNhanDonCoSanPhamNgung(kenh, savedOrder);

        return true;
    }

    private String extractLazadaCustomerName(JsonNode orderNode) {
        if (orderNode == null || orderNode.isMissingNode() || orderNode.isNull()) {
            return "Khách hàng Lazada";
        }
        String firstName = orderNode.path("customer_first_name").asText("").trim();
        String lastName = orderNode.path("customer_last_name").asText("").trim();
        String customerName = (firstName + " " + lastName).trim();
        if (customerName.isBlank()) {
            String shipFirst = orderNode.path("address_shipping").path("first_name").asText("").trim();
            String shipLast = orderNode.path("address_shipping").path("last_name").asText("").trim();
            customerName = (shipFirst + " " + shipLast).trim();
        }
        if (customerName.isBlank()) {
            String billFirst = orderNode.path("address_billing").path("first_name").asText("").trim();
            String billLast = orderNode.path("address_billing").path("last_name").asText("").trim();
            customerName = (billFirst + " " + billLast).trim();
        }
        if (customerName.isBlank()) {
            customerName = "Khách hàng Lazada";
        }
        return customerName;
    }

    private KhachHang resolveLazadaCustomer(JsonNode orderNode, String orderNumber, String fullAddress) {
        String customerName = extractLazadaCustomerName(orderNode);

        String phone = orderNode.path("address_shipping").path("phone").asText("").trim();
        if (phone.isBlank()) {
            phone = orderNode.path("address_billing").path("phone").asText("").trim();
        }
        if (phone.isBlank()) {
            phone = orderNode.path("address_shipping").path("phone2").asText("").trim();
        }
        if (phone.isBlank()) {
            phone = orderNode.path("address_billing").path("phone2").asText("").trim();
        }

        String email = orderNode.path("customer_email").asText("").trim();
        if (email.isBlank()) {
            email = orderNode.path("address_billing").path("email").asText("").trim();
        }
        if (email.isBlank()) {
            email = orderNode.path("address_shipping").path("email").asText("").trim();
        }

        // 1. Chỉ tìm kiếm khách hàng theo số điện thoại nếu là số thực (không che mờ, không chứa '*')
        if (!phone.isBlank() && !phone.contains("*")) {
            Optional<KhachHang> khOpt = khachHangRepository.findFirstBySoDienThoai(phone);
            if (khOpt.isPresent()) {
                return khOpt.get();
            }
        }

        // 2. Chỉ tìm kiếm khách hàng theo email nếu là email thực (không phải mặc định và không chứa '*')
        if (!email.isBlank() && !"lazada@customer.com".equalsIgnoreCase(email) && !email.contains("*")) {
            Optional<KhachHang> khOpt = khachHangRepository.findFirstByEmail(email);
            if (khOpt.isPresent()) {
                return khOpt.get();
            }
        }

        // 3. Tra cứu khách hàng theo mã định danh kênh Lazada
        // Nếu số điện thoại chuẩn không che thì lấy số điện thoại, ngược lại dùng mã đơn hàng orderNumber
        String suffix = (!phone.isBlank() && !phone.contains("*"))
                ? phone.replaceAll("\\D", "")
                : orderNumber;
        if (suffix.isBlank()) suffix = orderNumber;
        String maKh = "KH-LZD-" + suffix;
        if (maKh.length() > 30) {
            maKh = maKh.substring(0, 30);
        }

        Optional<KhachHang> khByMaOpt = khachHangRepository.findByMaKhachHang(maKh);
        if (khByMaOpt.isPresent()) {
            return khByMaOpt.get();
        }

        // 4. Tạo mới khách hàng riêng biệt, lưu thông tin thực tế từ sàn; trường sàn không gửi thì để trống
        //    (không ghi SĐT / email giả)
        KhachHang moi = KhachHang.builder()
                .maKhachHang(maKh)
                .tenKhachHang(customerName)
                .soDienThoai(phone.isBlank() ? null : phone)
                .email(email.isBlank() ? null : email)
                .diaChi(fullAddress)
                .trangThai(1)
                .build();
        return luuKhachTuSan(moi, INguonNhatKy.lazada);
    }

    private KhachHang resolveTikTokCustomer(TikTokOrderDto order, TikTokRecipientAddressDto addr, String phone) {
        String name = addr != null && addr.getName() != null && !addr.getName().isBlank()
                ? addr.getName().trim() : "Khách hàng TikTok Shop";
        String fullAddress = addr != null && addr.getFullAddress() != null ? addr.getFullAddress().trim() : "";

        // Chỉ tìm theo số điện thoại nếu là số thực không chứa *
        if (!phone.isBlank() && !phone.contains("*")) {
            Optional<KhachHang> khOpt = khachHangRepository.findFirstBySoDienThoai(phone);
            if (khOpt.isPresent()) {
                return khOpt.get();
            }
        }

        String orderId = order.getId() != null ? order.getId().trim() : "";
        String buyerUid = order.getBuyerUid() != null && !order.getBuyerUid().isBlank()
                ? order.getBuyerUid().trim() : orderId;
        String suffix = (!phone.isBlank() && !phone.contains("*"))
                ? phone.replaceAll("\\D", "")
                : buyerUid;
        if (suffix.isBlank()) suffix = orderId;
        String maKh = "KH-TTS-" + suffix;
        if (maKh.length() > 30) {
            maKh = maKh.substring(0, 30);
        }

        Optional<KhachHang> khByMaOpt = khachHangRepository.findByMaKhachHang(maKh);
        if (khByMaOpt.isPresent()) {
            return khByMaOpt.get();
        }

        // Sàn không gửi SĐT thì để trống (không ghi số giả)
        KhachHang moi = KhachHang.builder()
                .maKhachHang(maKh)
                .tenKhachHang(name)
                .soDienThoai(phone.isBlank() ? null : phone)
                .diaChi(fullAddress)
                .trangThai(1)
                .build();
        return luuKhachTuSan(moi, INguonNhatKy.tiktok);
    }

    /**
     * Lưu khách do đơn sàn tự tạo và ghi nhật ký "Thêm khách hàng" với nguồn là sàn (không có người thực hiện), cùng
     * các khóa như KhachHangService để thẻ Lịch sử khách hàng đọc giống nhau.
     */
    private KhachHang luuKhachTuSan(KhachHang moi, String nguon) {
        KhachHang daLuu = khachHangRepository.save(moi);
        if (nhatKy != null && daLuu != null) {
            String ten = daLuu.getTenKhachHang() == null ? daLuu.getMaKhachHang() : daLuu.getTenKhachHang();
            nhatKy.ghi(NhatKyNghiepVu.dong(ITable.khach_hang, daLuu.getId(), IHanhDong.them_khach_hang)
                    .ma(daLuu.getSoDienThoai() == null ? ten : ten + " · " + daLuu.getSoDienThoai())
                    .moi(NhatKyNghiepVu.anh(
                            "maKhachHang", daLuu.getMaKhachHang(),
                            "tenKhachHang", daLuu.getTenKhachHang(),
                            "soDienThoai", daLuu.getSoDienThoai(),
                            "email", daLuu.getEmail(),
                            "diaChi", daLuu.getDiaChi(),
                            "trangThai", daLuu.getTrangThai()))
                    .nguon(nguon)
                    .ghiChu("Tự tạo từ đơn sàn"));
        }
        return daLuu;
    }

    private Instant parseLazadaDate(String dateStr) {
        if (dateStr == null || dateStr.isBlank()) {
            return Instant.now();
        }
        try {
            DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss Z");
            return ZonedDateTime.parse(dateStr.trim(), formatter).toInstant();
        } catch (Exception e1) {
            try {
                return Instant.parse(dateStr.trim());
            } catch (Exception e2) {
                try {
                    DateTimeFormatter isoFormatter = DateTimeFormatter.ISO_OFFSET_DATE_TIME;
                    return ZonedDateTime.parse(dateStr.trim(), isoFormatter).toInstant();
                } catch (Exception e3) {
                    try {
                        DateTimeFormatter noTzFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
                                .withZone(java.time.ZoneId.of("Asia/Ho_Chi_Minh"));
                        return ZonedDateTime.parse(dateStr.trim(), noTzFormatter).toInstant();
                    } catch (Exception e4) {
                        log.warn("[JOB-01] Không thể parse created_at từ Lazada: '{}'. Dùng Instant.now()", dateStr);
                        return Instant.now();
                    }
                }
            }
        }
    }

    private boolean isPaidMethod(String paymentMethod) {
        if (paymentMethod == null || paymentMethod.isBlank()) return false;
        String pm = paymentMethod.toLowerCase();
        return pm.contains("paid") || pm.contains("wallet") || pm.contains("online")
                || pm.contains("card") || pm.contains("banking") || pm.contains("prepaid")
                || pm.contains("cyber");
    }

    private String extractLazadaAddress(JsonNode orderNode) {
        if (orderNode == null || orderNode.isMissingNode() || orderNode.isNull()) return "";
        String addr = extractAddressFromNode(orderNode.path("address_shipping"));
        if (addr.isBlank()) {
            addr = extractAddressFromNode(orderNode.path("address_billing"));
        }
        return addr;
    }

    private String extractAddressFromNode(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) return "";
        List<String> parts = new ArrayList<>();
        addAddressPart(parts, node.path("address1").asText(""));
        addAddressPart(parts, node.path("address2").asText(""));
        addAddressPart(parts, node.path("address3").asText(""));
        addAddressPart(parts, node.path("address4").asText(""));
        addAddressPart(parts, node.path("address5").asText(""));
        addAddressPart(parts, node.path("city").asText(""));
        addAddressPart(parts, node.path("country").asText(""));
        return String.join(", ", parts);
    }

    private void addAddressPart(List<String> parts, String val) {
        if (val != null && !val.trim().isBlank() && !"null".equalsIgnoreCase(val.trim())) {
            String trimmed = val.trim();
            if (parts.isEmpty() || !parts.get(parts.size() - 1).equalsIgnoreCase(trimmed)) {
                parts.add(trimmed);
            }
        }
    }

    public int syncShopeeOrders(KenhBanHang kenh, int intervalMins) {
        int bufferMinutes = Math.max(intervalMins + 5, 10);
        return syncShopeeOrders(kenh, Instant.now().minus(Duration.ofMinutes(bufferMinutes)), null);
    }

    public int syncShopeeOrders(KenhBanHang kenh, Instant tuNgay, Instant denNgay) {
        return syncRealShopeeOrders(kenh, tuNgay, denNgay);
    }

    public int syncRealShopeeOrders(KenhBanHang kenh, Instant tuNgay, Instant denNgay) {
        String maKenh = kenh != null ? kenh.getMaKenh() : MA_KENH_SHOPEE;
        Long shopId = kenhBanHangService.getShopeeShopId(maKenh);
        Long partnerId = kenhBanHangService.getShopeePartnerId(maKenh);
        String partnerKey = kenhBanHangService.getDecryptedShopeePartnerKey(maKenh);
        String accessToken = kenhBanHangService.getDecryptedShopeeAccessToken(maKenh);

        if (partnerId == null || partnerKey == null || accessToken == null || shopId == null) {
            log.warn("[JOB-01] Kênh {} chưa có credential Shopee đầy đủ (ShopId hoặc PartnerId/Key/Token), bỏ qua đợt sync", maKenh);
            return 0;
        }

        if (kenhBanHangDongBoService != null && maKenh != null && !maKenh.isBlank()) {
            try {
                kenhBanHangDongBoService.getLocations(maKenh, false);
            } catch (Exception ignored) {}
        }

        int synced = 0;
        try {
            // Khối 1 (Shopee 90-day guard): Tự chặn mốc bắt đầu không vượt quá 90 ngày lưu trữ của Shopee
            long timeFrom = tuNgay != null ? tuNgay.getEpochSecond() : (Instant.now().getEpochSecond() - 86400L);
            long timeTo = denNgay != null ? denNgay.getEpochSecond() : Instant.now().getEpochSecond();
            long ninetyDaysAgo = Instant.now().getEpochSecond() - (90L * 86400L);
            if (timeFrom < ninetyDaysAgo) {
                log.info("[JOB-01] Mốc thời gian quét đơn Shopee vượt quá giới hạn 90 ngày của sàn, tự động điều chỉnh về 90 ngày");
                timeFrom = ninetyDaysAgo;
            }
            boolean isSandbox = isShopeeSandbox(maKenh);

            // Khối 2 (Phân trang cursor & Lấy chi tiết lô 50 đơn): getOrderList lấy danh sách order_sn -> getOrderDetail nạp đủ item/vận đơn
            List<String> orderSnList = new ArrayList<>();
            String cursor = null;
            boolean hasMore = true;
            int pageCount = 0;

            while (hasMore && pageCount < 5) {
                pageCount++;
                com.fasterxml.jackson.databind.JsonNode listRes = shopeeClient.getOrderList(
                        String.valueOf(partnerId), partnerKey, accessToken, String.valueOf(shopId),
                        timeFrom, timeTo, "update_time", null, 50, cursor, isSandbox);

                com.fasterxml.jackson.databind.JsonNode orderListNode = listRes.path("response").path("order_list");
                if (orderListNode.isArray()) {
                    for (com.fasterxml.jackson.databind.JsonNode oNode : orderListNode) {
                        String sn = oNode.path("order_sn").asText("");
                        if (!sn.isBlank() && !orderSnList.contains(sn)) orderSnList.add(sn);
                    }
                }
                hasMore = listRes.path("response").path("more").asBoolean(false);
                cursor = listRes.path("response").path("next_cursor").asText(null);
                if (cursor == null || cursor.isBlank()) break;
            }

            if (!orderSnList.isEmpty()) {
                batDauLuot();
                try {
                    for (int i = 0; i < orderSnList.size(); i += 50) {
                        List<String> batch = orderSnList.subList(i, Math.min(i + 50, orderSnList.size()));
                        com.fasterxml.jackson.databind.JsonNode detailRes = shopeeClient.getOrderDetail(
                                String.valueOf(partnerId), partnerKey, accessToken, String.valueOf(shopId),
                                batch, isSandbox);
                        List<String> batchCanEscrow = batch.stream()
                                .filter(sn -> donBanHangRepository.findBySoDonHang("SHP-" + sn)
                                        .map(d -> !TaiChinhDonSanHelper.isDaQuyetToanThucSu(d.getGhiChu(), d.getTrangThai()))
                                        .orElse(true))
                                .toList();
                        Map<String, JsonNode> escrowBatch = batchCanEscrow.isEmpty()
                                ? java.util.Collections.emptyMap()
                                : shopeeClient.getEscrowDetailBatch(
                                        String.valueOf(partnerId), partnerKey, accessToken, String.valueOf(shopId),
                                        batchCanEscrow, isSandbox);

                        com.fasterxml.jackson.databind.JsonNode details = detailRes.path("response").path("order_list");
                        if (details.isArray()) {
                            for (com.fasterxml.jackson.databind.JsonNode dNode : details) {
                                ShopeeOrderDto dto = objectMapper.convertValue(dNode, ShopeeOrderDto.class);
                                if (dto != null) {
                                    boSungThongTinVanDonShopee(dto, String.valueOf(partnerId), partnerKey, accessToken, String.valueOf(shopId), isSandbox);
                                    JsonNode escrowNode = escrowBatch != null ? escrowBatch.get(dto.getOrderSn()) : null;
                                    if (processSingleShopeeOrder(dto, kenh, escrowNode)) {
                                        synced++;
                                    }
                                }
                            }
                        }
                    }
                } finally {
                    ketThucLuot(kenh, synced);
                }
            }
            if (kenh.getId() != null) {
                doiSoatDonMoShopee(kenh, partnerId, partnerKey, accessToken, shopId, isSandbox, new HashSet<>(orderSnList));
                lanLayDonCuoi.put(kenh.getId(), Instant.now());
            }
            log.info("[JOB-01] Quét đơn Shopee hoàn tất: {} đơn mới / cập nhật", synced);
        } catch (Exception ex) {
            log.error("[JOB-01] Lỗi khi quét đơn hàng Shopee: {}", ex.getMessage());
        }
        return synced;
    }

    private void boSungThongTinVanDonShopee(ShopeeOrderDto dto, String partnerId, String partnerKey,
                                            String accessToken, String shopId, boolean isSandbox) {
        if (dto == null || shopeeClient == null || dto.getOrderSn() == null || dto.getOrderSn().isBlank()) {
            return;
        }
        String orderSn = dto.getOrderSn().trim();
        String st = dto.getOrderStatus() != null ? dto.getOrderStatus().trim().toUpperCase(Locale.ROOT) : "";
        boolean trangThaiCoVanDon = "PROCESSED".equals(st) || "SHIPPED".equals(st)
                || "TO_CONFIRM_RECEIVE".equals(st) || "COMPLETED".equals(st)
                || ("READY_TO_SHIP".equals(st) && dto.resolveFirstPackageNumber() != null);
        if (!trangThaiCoVanDon) {
            return;
        }

        DonBanHang existing = donBanHangRepository != null
                ? donBanHangRepository.findBySoDonHang("SHP-" + orderSn).orElse(null)
                : null;
        if (existing != null) {
            String ghiChu = existing.getGhiChu();
            boolean duVanDon = ShopeeWaybillMetadataHelper.extractTracking(ghiChu, orderSn) != null;
            boolean duDonVi = ShopeeWaybillMetadataHelper.extractCarrier(ghiChu) != null;
            boolean duTuyen = ShopeeWaybillMetadataHelper.extractTag(ghiChu, ShopeeWaybillMetadataHelper.TAG_TUYEN) != null;
            boolean duPttt = ShopeeWaybillMetadataHelper.extractTag(ghiChu, ShopeeWaybillMetadataHelper.TAG_PTTT) != null;
            if (duVanDon && duDonVi && duTuyen && duPttt) {
                return;
            }
        }

        Instant lastAttempt = shopeeLogisticsCooldown.get(orderSn);
        if (lastAttempt != null && Duration.between(lastAttempt, Instant.now()).toMinutes() < SHOPEE_LOGISTICS_COOLDOWN_MINUTES) {
            return;
        }
        shopeeLogisticsCooldown.put(orderSn, Instant.now());

        if (ShopeeWaybillMetadataHelper.isFakeShopeeTracking(dto.getTrackingNumber(), orderSn)) {
            try {
                JsonNode trackRes = shopeeClient.getTrackingNumber(partnerId, partnerKey, accessToken, shopId, orderSn, isSandbox);
                String candidate = trackRes != null ? trackRes.path("response").path("tracking_number").asText("") : "";
                if (!ShopeeWaybillMetadataHelper.isFakeShopeeTracking(candidate, orderSn)) {
                    dto.setTrackingNumber(candidate.trim());
                }
            } catch (Exception ex) {
                log.debug("[JOB-01] Không lấy được get_tracking_number Shopee cho {}: {}", orderSn, ex.getMessage());
            }
        }

        try {
            JsonNode docRes = shopeeClient.getShippingDocumentDataInfo(
                    partnerId, partnerKey, accessToken, shopId, orderSn, dto.resolveFirstPackageNumber(), isSandbox);
            ShopeeWaybillMetadataHelper.ShippingDocDataInfo info = ShopeeWaybillMetadataHelper.parseShippingDocDataInfo(docRes);
            if (info != null) {
                if (ShopeeWaybillMetadataHelper.isFakeShopeeTracking(dto.getTrackingNumber(), orderSn)
                        && !ShopeeWaybillMetadataHelper.isFakeShopeeTracking(info.trackingNumber(), orderSn)) {
                    dto.setTrackingNumber(info.trackingNumber().trim());
                }
                if (dto.resolveShippingCarrier() == null && info.shippingCarrier() != null) {
                    dto.setShippingCarrier(info.shippingCarrier());
                }
                if (info.maDinhTuyen() != null) {
                    dto.setMaDinhTuyen(info.maDinhTuyen());
                }
                if (info.maTramPhat() != null) {
                    dto.setMaTramPhat(info.maTramPhat());
                }
                if (info.cod() != null) {
                    dto.setCodFlag(info.cod());
                }
                if (info.codAmount() != null) {
                    dto.setCodAmount(info.codAmount());
                }
            }
        } catch (Exception ex) {
            log.debug("[JOB-01] Không lấy được get_shipping_document_data_info Shopee cho {}: {}", orderSn, ex.getMessage());
        }
    }

    private String capNhatMetadataVanDonShopeeVaoGhiChu(String currentNote, ShopeeOrderDto order, String orderId, BigDecimal totalPrice) {
        String note = currentNote;
        String incomingTracking = !ShopeeWaybillMetadataHelper.isFakeShopeeTracking(order.getTrackingNumber(), orderId)
                ? order.getTrackingNumber().trim() : null;
        if (incomingTracking != null) {
            note = ShopeeWaybillMetadataHelper.upsertTag(note, ShopeeWaybillMetadataHelper.TAG_VAN_DON, incomingTracking);
        } else if (ShopeeWaybillMetadataHelper.extractTracking(note, orderId) == null) {
            note = ShopeeWaybillMetadataHelper.removeTag(note, ShopeeWaybillMetadataHelper.TAG_VAN_DON);
        }

        String incomingCarrier = order.resolveShippingCarrier();
        if (incomingCarrier != null) {
            note = ShopeeWaybillMetadataHelper.upsertTag(note, ShopeeWaybillMetadataHelper.TAG_DON_VI, incomingCarrier);
        } else if (ShopeeWaybillMetadataHelper.extractCarrier(note) == null) {
            note = ShopeeWaybillMetadataHelper.removeTag(note, ShopeeWaybillMetadataHelper.TAG_DON_VI);
        }

        String pkgNo = order.resolveFirstPackageNumber();
        if (pkgNo != null) {
            note = ShopeeWaybillMetadataHelper.upsertTag(note, ShopeeWaybillMetadataHelper.TAG_KIEN, pkgNo);
        }
        if (order.getMaDinhTuyen() != null && !order.getMaDinhTuyen().isBlank()) {
            note = ShopeeWaybillMetadataHelper.upsertTag(note, ShopeeWaybillMetadataHelper.TAG_TUYEN, order.getMaDinhTuyen());
        }
        if (order.getMaTramPhat() != null && !order.getMaTramPhat().isBlank()) {
            note = ShopeeWaybillMetadataHelper.upsertTag(note, ShopeeWaybillMetadataHelper.TAG_TRAM, order.getMaTramPhat());
        }

        String pttt = ShopeeWaybillMetadataHelper.normalizeShopeePaymentMethod(order.getPaymentMethod(), order.getCodFlag());
        if (pttt != null) {
            note = ShopeeWaybillMetadataHelper.upsertTag(note, ShopeeWaybillMetadataHelper.TAG_PTTT, pttt);
            if ("COD".equalsIgnoreCase(pttt)) {
                BigDecimal codVal = (order.getCodAmount() != null && order.getCodAmount().compareTo(BigDecimal.ZERO) > 0)
                        ? order.getCodAmount() : totalPrice;
                if (codVal != null && codVal.compareTo(BigDecimal.ZERO) > 0) {
                    note = ShopeeWaybillMetadataHelper.upsertTag(note, ShopeeWaybillMetadataHelper.TAG_COD,
                            codVal.stripTrailingZeros().toPlainString());
                }
            } else {
                note = ShopeeWaybillMetadataHelper.removeTag(note, ShopeeWaybillMetadataHelper.TAG_COD);
            }
        }
        return note;
    }

    public boolean processSingleShopeeOrder(com.dev.backend.dto.response.customize.ShopeeOrderDto order, KenhBanHang kenh) {
        return processSingleShopeeOrder(order, kenh, null);
    }

    public boolean processSingleShopeeOrder(com.dev.backend.dto.response.customize.ShopeeOrderDto order,
                                            KenhBanHang kenh, JsonNode escrowNode) {
        if (order == null || order.getOrderSn() == null) return false;
        String orderId = order.getOrderSn().trim();
        String soDonHang = "SHP-" + orderId;

        BigDecimal itemOriginalSubtotal = BigDecimal.ZERO;
        if (order.getItemList() != null) {
            for (com.dev.backend.dto.response.customize.ShopeeOrderDto.ShopeeOrderItemDto it : order.getItemList()) {
                double p = (it.getModelOriginalPrice() != null && it.getModelOriginalPrice() > 0)
                        ? it.getModelOriginalPrice()
                        : (it.getModelDiscountedPrice() != null ? it.getModelDiscountedPrice() : 0.0);
                int q = it.getModelQuantityPurchased() != null ? it.getModelQuantityPurchased() : 1;
                itemOriginalSubtotal = itemOriginalSubtotal.add(BigDecimal.valueOf(p).multiply(BigDecimal.valueOf(q)));
            }
        }

        BigDecimal buyerTotal = order.getTotalAmount() != null ? BigDecimal.valueOf(order.getTotalAmount()) : BigDecimal.ZERO;
        String shopeeStatus = order.getOrderStatus() != null ? order.getOrderStatus().trim().toUpperCase() : "";
        boolean laChoXacNhan = "UNPAID".equals(shopeeStatus);
        boolean daQuyetToan = "COMPLETED".equals(shopeeStatus);

        JsonNode resolvedEscrow = escrowNode;
        if (resolvedEscrow == null && shopeeClient != null && kenh != null
                && kenhBanHangService != null
                && choPhepGoiTaiChinh(soDonHang)) {
            try {
                Long partnerId = kenhBanHangService.getShopeePartnerId(kenh.getMaKenh());
                Long shopId = kenhBanHangService.getShopeeShopId(kenh.getMaKenh());
                String pKey = kenhBanHangService.getDecryptedShopeePartnerKey(kenh.getMaKenh());
                String aToken = kenhBanHangService.getDecryptedShopeeAccessToken(kenh.getMaKenh());
                if (partnerId != null && shopId != null && pKey != null && aToken != null) {
                    boolean isSb = kenh.getApiUrl() != null && kenh.getApiUrl().toLowerCase().contains("sandbox");
                    JsonNode singleRes = shopeeClient.getEscrowDetail(
                            String.valueOf(partnerId), pKey, aToken, String.valueOf(shopId), orderId, isSb);
                    if (singleRes != null && singleRes.has("response")) {
                        resolvedEscrow = singleRes.get("response");
                    }
                }
            } catch (Exception ex) {
                log.debug("[JOB-01] Không lấy được escrow lẻ Shopee {}: {}", orderId, ex.getMessage());
            }
        }

        com.dev.backend.dto.response.customize.TaiChinhDonSanDto taiChinh =
                com.dev.backend.services.shopee.ShopeeClient.parseEscrowToTaiChinh(resolvedEscrow, order, daQuyetToan);

        BigDecimal price;
        if (itemOriginalSubtotal.compareTo(BigDecimal.ZERO) > 0) {
            price = (taiChinh != null && taiChinh.getTienHangNiemYet() != null
                    && taiChinh.getTienHangNiemYet().compareTo(itemOriginalSubtotal) > 0)
                    ? taiChinh.getTienHangNiemYet()
                    : itemOriginalSubtotal;
        } else if (taiChinh != null && taiChinh.getTienHangNiemYet() != null
                && taiChinh.getTienHangNiemYet().compareTo(BigDecimal.ZERO) > 0) {
            price = taiChinh.getTienHangNiemYet();
        } else {
            price = resolveShopeeTienHangTuBienThe(order, kenh);
        }

        BigDecimal shippingFee = (taiChinh != null && taiChinh.getPhiVanChuyenNguoiMua() != null)
                ? taiChinh.getPhiVanChuyenNguoiMua()
                : BigDecimal.ZERO;

        BigDecimal netTotal;
        if (taiChinh != null && taiChinh.getDoanhThuThucNhan() != null) {
            netTotal = taiChinh.getDoanhThuThucNhan();
        } else if (buyerTotal.compareTo(BigDecimal.ZERO) > 0) {
            netTotal = buyerTotal;
        } else {
            netTotal = price;
        }

        if (taiChinh == null) {
            taiChinh = com.dev.backend.dto.response.customize.TaiChinhDonSanDto.builder()
                    .kenh("SHOPEE")
                    .trangThaiQuyetToan(com.dev.backend.dto.response.customize.TaiChinhDonSanDto.TRANG_THAI_TAM_TINH)
                    .tienHangNiemYet(price)
                    .phiVanChuyenNguoiMua(shippingFee)
                    .doanhThuThucNhan(null)
                    .tongKhachTra(buyerTotal.compareTo(BigDecimal.ZERO) > 0 ? buyerTotal : null)
                    .capNhatLuc(Instant.now().toString())
                    .build();
        }

        Optional<DonBanHang> existingOpt = donBanHangRepository.findBySoDonHang(soDonHang);
        if (existingOpt.isPresent()) {
            DonBanHang existing = existingOpt.get();

            boolean daChuaDonGiaShp = suaDonGiaSanChoDonCuShopee(existing, order, kenh, price);
            boolean existingDaQuyetToan = TaiChinhDonSanHelper.isDaQuyetToanThucSu(existing.getGhiChu(), existing.getTrangThai());
            boolean incomingDaQuyetToan = com.dev.backend.dto.response.customize.TaiChinhDonSanDto.TRANG_THAI_DA_QUYET_TOAN
                    .equals(taiChinh.getTrangThaiQuyetToan());
            if (!existingDaQuyetToan || incomingDaQuyetToan) {
                var mergedTaiChinh = TaiChinhDonSanHelper.mergeGiuMetadataCu(
                        TaiChinhDonSanHelper.extract(existing.getGhiChu()).orElse(null), taiChinh);
                boolean changed = daChuaDonGiaShp;
                if (price.compareTo(BigDecimal.ZERO) > 0
                        && (existing.getTienHang() == null || existing.getTienHang().compareTo(BigDecimal.ZERO) <= 0)) {
                    existing.setTienHang(price);
                    changed = true;
                }
                if (!Objects.equals(shippingFee, existing.getPhiVanChuyen())) {
                    existing.setPhiVanChuyen(shippingFee);
                    changed = true;
                }
                if (netTotal.compareTo(BigDecimal.ZERO) > 0 && !Objects.equals(netTotal, existing.getTongCong())) {
                    existing.setTongCong(netTotal);
                    changed = true;
                }
                String updatedNote = existing.getGhiChu();
                if (laPhuongThucCodShopee(order.getPaymentMethod()) && buyerTotal.compareTo(BigDecimal.ZERO) > 0) {
                    updatedNote = ShopeeWaybillMetadataHelper.upsertTag(
                            updatedNote, ShopeeWaybillMetadataHelper.TAG_COD,
                            buyerTotal.stripTrailingZeros().toPlainString());
                }
                updatedNote = com.dev.backend.utils.TaiChinhDonSanHelper.upsert(updatedNote, mergedTaiChinh);
                if (!Objects.equals(updatedNote, existing.getGhiChu())) {
                    existing.setGhiChu(updatedNote);
                    changed = true;
                }
                if (changed) {
                    existing.setNgayCapNhat(Instant.now());
                    donBanHangRepository.save(existing);
                }
            } else if (daChuaDonGiaShp) {
                existing.setNgayCapNhat(Instant.now());
                donBanHangRepository.save(existing);
            }

            // Tự động căn chỉnh trạng thái đơn bán theo phiếu xuất kho nếu bị nhảy sớm sang Đã xuất kho
            if (existing.getTrangThai() != null && existing.getTrangThai() == ITrangThaiDonBanHang.DA_XUAT_TOAN_BO) {
                List<PhieuXuatKho> phieuList = phieuXuatKhoRepository.findByDonBanHangId(existing.getId());
                boolean coPhieuChoXuat = phieuList != null && phieuList.stream()
                        .anyMatch(p -> p.getTrangThai() != null && p.getTrangThai() == ITrangThaiPhieuXuat.CHO_XUAT);
                boolean coPhieuDaXuat = phieuList != null && phieuList.stream()
                        .anyMatch(p -> p.getTrangThai() != null && p.getTrangThai() == ITrangThaiPhieuXuat.DA_XUAT);
                if (coPhieuChoXuat && !coPhieuDaXuat) {
                    existing.setTrangThai(ITrangThaiDonBanHang.DA_DONG_GOI);
                    existing.setNgayCapNhat(Instant.now());
                    donBanHangRepository.save(existing);
                    log.info("[JOB-01] Đơn {} có phiếu xuất kho đang chờ xác nhận -> Hiệu chỉnh lại trạng thái về Chờ xuất kho (8)", soDonHang);
                }
            }

            // Khối 3 (Vòng đời đơn Shopee đã tồn tại trong DB):
            // - CANCELLED/IN_CANCEL -> gọi huyDonTuSan trả giữ chỗ
            // - TO_RETURN/RETURNED -> cập nhật Bị hoàn trả (trạng thái 6)
            // - Còn lại: gắn/gỡ [SHOPEE_CHO_XAC_NHAN], gắn cờ [KHÁCH YÊU CẦU HỦY], cập nhật đã thanh toán & vận đơn
            boolean laHuy = "CANCELLED".equals(shopeeStatus) || "IN_CANCEL".equals(shopeeStatus);
            boolean laHoanTra = "TO_RETURN".equals(shopeeStatus) || "RETURNED".equals(shopeeStatus) || "RETURN_REFUND".equals(shopeeStatus);

            if (laHuy) {
                if (existing.getGhiChu() != null && existing.getGhiChu().contains(TAG_SHOPEE_CHO_XAC_NHAN)) {
                    existing.setGhiChu(xoaTagShopeeChoXacNhan(existing.getGhiChu()));
                    existing.setNgayCapNhat(Instant.now());
                    donBanHangRepository.save(existing);
                }
                if (existing.getTrangThai() != null && existing.getTrangThai() != ITrangThaiDonBanHang.DA_HUY) {
                    try {
                        String lyDoHuy = order.getCancelReason() != null && !order.getCancelReason().isBlank()
                                ? order.getCancelReason() : ("Hủy từ sàn Shopee (" + shopeeStatus + ")");
                        donBanHangService.huyDonTuSan(existing.getId(), lyDoHuy);
                        log.info("[JOB-01] Đơn {} đã bị hủy trên Shopee -> Cập nhật trạng thái FCentric qua huyDonTuSan", soDonHang);
                    } catch (Exception ex) {
                        log.error("[JOB-01] Lỗi khi hủy đơn {} theo sàn Shopee: {}", soDonHang, ex.getMessage());
                    }
                }
            } else if (laHoanTra) {
                if (existing.getGhiChu() != null && existing.getGhiChu().contains(TAG_SHOPEE_CHO_XAC_NHAN)) {
                    existing.setGhiChu(xoaTagShopeeChoXacNhan(existing.getGhiChu()));
                    existing.setNgayCapNhat(Instant.now());
                    donBanHangRepository.save(existing);
                }
                try {
                    donBanHangService.capNhatTrangThaiGiaoHangTuSan(existing.getId(), shopeeStatus);
                    log.info("[JOB-01] Đơn {} có trạng thái hoàn trả trên Shopee ({}) -> Cập nhật Bị hoàn trả (6)", soDonHang, shopeeStatus);
                } catch (Exception ex) {
                    log.error("[JOB-01] Lỗi khi cập nhật hoàn trả đơn {} theo Shopee: {}", soDonHang, ex.getMessage());
                }
            } else {
                // Giữ hoặc gỡ cờ [SHOPEE_CHO_XAC_NHAN] tùy theo Shopee còn UNPAID hay đã xác nhận (READY_TO_SHIP+)
                String currentGhiChu = existing.getGhiChu() != null ? existing.getGhiChu() : "";
                boolean dangCoTagCho = currentGhiChu.contains(TAG_SHOPEE_CHO_XAC_NHAN);
                if (laChoXacNhan && !dangCoTagCho) {
                    existing.setGhiChu(ganTagShopeeChoXacNhan(currentGhiChu));
                    existing.setNgayCapNhat(Instant.now());
                    donBanHangRepository.save(existing);
                } else if (!laChoXacNhan && dangCoTagCho) {
                    existing.setGhiChu(xoaTagShopeeChoXacNhan(currentGhiChu));
                    existing.setNgayCapNhat(Instant.now());
                    donBanHangRepository.save(existing);
                    if ("READY_TO_SHIP".equals(shopeeStatus)
                            && Integer.valueOf(ITrangThaiDonBanHang.NHAP).equals(existing.getTrangThai())) {
                        demDonNhapMoi(kenh);
                        log.info("[JOB-01] Đơn Shopee {} chuyển từ UNPAID sang READY_TO_SHIP -> Mở khóa Gửi sang kho", soDonHang);
                    }
                }

                if (order.getCancelReason() != null && !order.getCancelReason().isBlank()) {
                    String ghiChuCu = existing.getGhiChu() != null ? existing.getGhiChu() : "";
                    if (!ghiChuCu.contains("[KHÁCH YÊU CẦU HỦY]")) {
                        String lyDo = order.getCancelReason();
                        existing.setGhiChu("[KHÁCH YÊU CẦU HỦY] " + lyDo + " | " + ghiChuCu);
                        existing.setNgayCapNhat(Instant.now());
                        donBanHangRepository.save(existing);
                        log.warn("[JOB-01] Đơn {} có cờ khách yêu cầu hủy từ Shopee: {}", soDonHang, lyDo);
                        if (thongBaoXuatKhoService != null) {
                            thongBaoXuatKhoService.khachYeuCauHuy(existing, kenh);
                            if (existing.getKhoXuat() != null) thongBaoXuatKhoService.lamMoiDonChoXuat(existing.getKhoXuat().getId());
                        }
                    }
                }

                // 1. Đồng bộ & hiệu chỉnh trạng thái thanh toán theo đúng UNPAID / COD / Ví điện tử
                String ttThanhToanDung = xacDinhTrangThaiThanhToanShopee(shopeeStatus, order.getPaymentMethod());
                if ("da_thanh_toan".equals(ttThanhToanDung) && !"da_thanh_toan".equals(existing.getTrangThaiThanhToan())) {
                    existing.setTrangThaiThanhToan("da_thanh_toan");
                    existing.setNgayCapNhat(Instant.now());
                    donBanHangRepository.save(existing);
                    log.info("[JOB-01] Đơn {} trên Shopee đã thanh toán -> Cập nhật trạng thái thanh toán = da_thanh_toan", soDonHang);
                } else if ("chua_thanh_toan".equals(ttThanhToanDung)
                        && "da_thanh_toan".equals(existing.getTrangThaiThanhToan())
                        && !Integer.valueOf(ITrangThaiDonBanHang.HOAN_THANH).equals(existing.getTrangThai())) {
                    existing.setTrangThaiThanhToan("chua_thanh_toan");
                    existing.setNgayCapNhat(Instant.now());
                    donBanHangRepository.save(existing);
                    log.info("[JOB-01] Hiệu chỉnh đơn Shopee {} ({}/{}) về chua_thanh_toan", soDonHang, shopeeStatus, order.getPaymentMethod());
                }

                // 2. Đồng bộ trạng thái giao hàng / hoàn thành theo sàn Shopee
                if (!shopeeStatus.isBlank()) {
                    try {
                        donBanHangService.capNhatTrangThaiGiaoHangTuSan(existing.getId(), shopeeStatus);
                    } catch (Exception ex) {
                        log.error("[JOB-01] Lỗi khi cập nhật trạng thái giao hàng đơn {} theo Shopee: {}", soDonHang, ex.getMessage());
                    }
                }

                // 2.1 Đối soát tiến trình: đơn đã gửi sang kho trên FCentric (1, 7, 8) nhưng Shopee vẫn READY_TO_SHIP -> đồng bộ sang PROCESSED (có cooldown 15p/đơn tránh gọi ship_order liên tục)
                Integer trangThaiKho = existing.getTrangThai();
                if (kenhBanHangDongBoService != null
                        && "READY_TO_SHIP".equalsIgnoreCase(shopeeStatus)
                        && trangThaiKho != null
                        && List.of(ITrangThaiDonBanHang.CHO_NHAT_HANG,
                                ITrangThaiDonBanHang.CHO_DONG_GOI, ITrangThaiDonBanHang.DA_DONG_GOI).contains(trangThaiKho)
                        && choPhepDoiSoatChuanBiShopee(orderId)) {
                    SauCommit.chay("Đối soát tiến trình đơn Shopee đã gửi sang kho",
                            () -> kenhBanHangDongBoService.dongBoTrangThaiChuanBiHangShopee(orderId));
                }

                // 3. Đồng bộ & tự chữa vận đơn, ĐVVC, mã chia chọn tuyến và PTTT (COD vs Ví điện tử)
                String currentNote = existing.getGhiChu() != null ? existing.getGhiChu() : "";
                String updatedNote = capNhatMetadataVanDonShopeeVaoGhiChu(currentNote, order, orderId, buyerTotal);
                boolean updatedChanged = !Objects.equals(existing.getGhiChu(), updatedNote);
                if (updatedChanged) {
                    existing.setGhiChu(updatedNote);
                    log.info("[JOB-01] Cập nhật vận đơn/tuyến Shopee ({}) cho đơn {}", order.getTrackingNumber(), soDonHang);
                }

                // 4. Đồng bộ lại kho xuất cho đơn Nháp (0) chưa gửi kho nếu kho mặc định sàn hoặc ánh xạ mới đổi
                if (Integer.valueOf(ITrangThaiDonBanHang.NHAP).equals(existing.getTrangThai())
                        && existing.getDanhSachNhatHang() == null) {
                    String whTuDon = order.resolveLocationId();
                    String curAfter = existing.getGhiChu() != null ? existing.getGhiChu() : "";
                    if (whTuDon != null && !whTuDon.isBlank() && !curAfter.contains("[KHO SÀN:")) {
                        existing.setGhiChu((curAfter.isBlank() ? "" : curAfter + " | ") + "[KHO SÀN: " + whTuDon + "]");
                        updatedChanged = true;
                    }
                    String maKhoTra = (whTuDon != null && !whTuDon.isBlank()) ? whTuDon
                            : com.dev.backend.services.impl.entities.KenhBanHangDongBoServiceImpl.trichXuatMaKhoSanTuGhiChu(existing.getGhiChu());
                    Kho khoDung = resolveKhoXuatDonSan(kenh, maKhoTra);
                    if (khoDung != null && khoDung.getId() != null
                            && (existing.getKhoXuat() == null || !khoDung.getId().equals(existing.getKhoXuat().getId()))) {
                        existing.setKhoXuat(khoDung);
                        updatedChanged = true;
                        log.info("[JOB-01] Đồng bộ lại kho xuất đơn Nháp Shopee {} -> {}", soDonHang, khoDung.getTenKho());
                    }
                }
                if (updatedChanged) {
                    existing.setNgayCapNhat(Instant.now());
                    donBanHangRepository.save(existing);
                }
            }
            return false;
        }

        com.dev.backend.dto.response.customize.ShopeeOrderDto.ShopeeRecipientAddressDto addr = order.getRecipientAddress();
        String phone = addr != null && addr.getPhone() != null ? addr.getPhone().trim() : "";
        KhachHang khachHang = resolveShopeeCustomer(order, addr, phone);

        String address = addr != null && addr.getFullAddress() != null ? addr.getFullAddress() : "";
        String whTuDon = order.resolveLocationId();
        Kho defaultKho = resolveKhoXuatDonSan(kenh, whTuDon);

        Instant ngayDat = Instant.now();
        if (order.getCreateTime() != null) {
            long ctVal = order.getCreateTime();
            ngayDat = ctVal > 1_000_000_000_000L ? Instant.ofEpochMilli(ctVal) : Instant.ofEpochSecond(ctVal);
        }
        int trangThai = mapShopeeOrderStatus(order.getOrderStatus());
        if (trangThai == ITrangThaiDonBanHang.DA_HUY) {
            netTotal = BigDecimal.ZERO;
            taiChinh.setTrangThaiQuyetToan(com.dev.backend.dto.response.customize.TaiChinhDonSanDto.TRANG_THAI_DA_QUYET_TOAN);
            taiChinh.setDoanhThuThucNhan(BigDecimal.ZERO);
        }
        String ttThanhToan = xacDinhTrangThaiThanhToanShopee(shopeeStatus, order.getPaymentMethod());

        boolean coYeuCauHuy = order.getCancelReason() != null && !order.getCancelReason().isBlank();
        String ghiChu = coYeuCauHuy
                ? "[KHÁCH YÊU CẦU HỦY] " + order.getCancelReason() + " | Đơn hàng đồng bộ từ Shopee #" + orderId
                : "Đơn hàng đồng bộ tự động từ Shopee #" + orderId;
        if (whTuDon != null && !whTuDon.isBlank()) {
            ghiChu += " | [KHO SÀN: " + whTuDon + "]";
        }

        String fullGhiChu = capNhatMetadataVanDonShopeeVaoGhiChu(ghiChu, order, orderId, buyerTotal);
        if (laChoXacNhan) {
            fullGhiChu = ganTagShopeeChoXacNhan(fullGhiChu);
        }
        fullGhiChu = com.dev.backend.utils.TaiChinhDonSanHelper.upsert(fullGhiChu, taiChinh);

        DonBanHang don = DonBanHang.builder()
                .soDonHang(soDonHang)
                .maDonHangKenh(orderId)
                .kenhBanHang(kenh)
                .khachHang(khachHang)
                .khoXuat(defaultKho)
                .loaiChungTu("don_ban_hang")
                .ngayDatHang(ngayDat)
                .trangThai(trangThai)
                .tienHang(price)
                .phiVanChuyen(shippingFee)
                .tongCong(netTotal)
                .trangThaiThanhToan(ttThanhToan)
                .diaChiGiaoHang(address)
                .ghiChu(fullGhiChu)
                .build();

        DonBanHang savedOrder = donBanHangRepository.save(don);
        if (coYeuCauHuy && thongBaoXuatKhoService != null) thongBaoXuatKhoService.khachYeuCauHuy(savedOrder, kenh);
        if (!laChoXacNhan && Integer.valueOf(0).equals(savedOrder.getTrangThai())) demDonNhapMoi(kenh);

        Map<String, Integer> skuThieu = new LinkedHashMap<>();
        BigDecimal tongTienHangHeThongShp = BigDecimal.ZERO;
        int soDongDaMapShp = 0;
        if (order.getItemList() != null) {
            for (com.dev.backend.dto.response.customize.ShopeeOrderDto.ShopeeOrderItemDto it : order.getItemList()) {
                String modelSku = it.getModelSku() != null ? it.getModelSku().trim() : "";
                String itemSku = it.getItemSku() != null ? it.getItemSku().trim() : "";

                BienTheSanPham bt = null;
                if (!modelSku.isBlank()) {
                    bt = bienTheSanPhamRepository.findByMaSkuIgnoreCase(modelSku).orElse(null);
                }
                if (bt == null && !itemSku.isBlank()) {
                    bt = bienTheSanPhamRepository.findByMaSkuIgnoreCase(itemSku).orElse(null);
                }
                if (bt == null && it.getItemId() != null && kenh != null && kenh.getId() != null) {
                    String strItemId = String.valueOf(it.getItemId());
                    String strModelId = (it.getModelId() != null && it.getModelId() > 0) ? String.valueOf(it.getModelId()) : null;
                    if (strModelId != null) {
                        Optional<TrangThaiDongBoSanPham> mapping = trangThaiDongBoSanPhamRepository.findByKenhBanHangIdAndMaSanPhamKenh(kenh.getId(), strItemId + "_" + strModelId);
                        if (mapping.isPresent() && mapping.get().getBienTheSanPham() != null) {
                            bt = mapping.get().getBienTheSanPham();
                        }
                    }
                    if (bt == null) {
                        Optional<TrangThaiDongBoSanPham> mapping = trangThaiDongBoSanPhamRepository.findByKenhBanHangIdAndMaSanPhamKenh(kenh.getId(), strItemId);
                        if (mapping.isPresent() && mapping.get().getBienTheSanPham() != null) {
                            bt = mapping.get().getBienTheSanPham();
                        }
                    }
                }

                BigDecimal discountedPrice = it.getModelDiscountedPrice() != null
                        ? BigDecimal.valueOf(it.getModelDiscountedPrice()) : BigDecimal.ZERO;
                int qty = (it.getModelQuantityPurchased() != null && it.getModelQuantityPurchased() > 0)
                        ? it.getModelQuantityPurchased() : 1;
                BigDecimal origPrice = (it.getModelOriginalPrice() != null && it.getModelOriginalPrice() > 0)
                        ? BigDecimal.valueOf(it.getModelOriginalPrice()) : BigDecimal.ZERO;
                if (origPrice.compareTo(BigDecimal.ZERO) <= 0
                        && order.getItemList().size() == 1
                        && price.compareTo(BigDecimal.ZERO) > 0) {
                    BigDecimal chia = chiaChanDonGia(price, BigDecimal.valueOf(qty));
                    if (chia != null) {
                        origPrice = chia;
                    }
                }
                if (origPrice.compareTo(BigDecimal.ZERO) <= 0) {
                    origPrice = discountedPrice;
                }
                BigDecimal giamGiaDong = origPrice.compareTo(discountedPrice) > 0 && discountedPrice.compareTo(BigDecimal.ZERO) > 0
                        ? origPrice.subtract(discountedPrice).multiply(BigDecimal.valueOf(qty))
                        : BigDecimal.ZERO;

                if (bt != null) {
                    BigDecimal donGiaSan = resolveDonGiaSan(origPrice, bt);
                    BigDecimal thanhTienDong = donGiaSan.multiply(BigDecimal.valueOf(qty));
                    tongTienHangHeThongShp = tongTienHangHeThongShp.add(thanhTienDong);
                    soDongDaMapShp++;
                    ChiTietDonBanHang ct = ChiTietDonBanHang.builder()
                            .donBanHang(savedOrder)
                            .bienTheSanPham(bt)
                            .soLuongDat(BigDecimal.valueOf(qty))
                            .soLuongDaGiao(BigDecimal.ZERO)
                            .donGia(donGiaSan)
                            .tienGiamGia(clampGiamGia(giamGiaDong, thanhTienDong))
                            .ghiChu(null)
                            .build();
                    chiTietDonBanHangRepository.save(ct);
                } else {
                    skuThieu.put(!modelSku.isBlank() ? modelSku : itemSku, qty);
                }
            }
        }
        if (skuThieu.isEmpty() && soDongDaMapShp > 0 && tongTienHangHeThongShp.compareTo(BigDecimal.ZERO) > 0
                && (savedOrder.getTienHang() == null || savedOrder.getTienHang().compareTo(BigDecimal.ZERO) <= 0)) {
            savedOrder.setTienHang(tongTienHangHeThongShp);
            donBanHangRepository.save(savedOrder);
        }
        ghiNhanDonThieuDong(kenh, savedOrder.getSoDonHang(), skuThieu, false);
        ghiNhanDonCoSanPhamNgung(kenh, savedOrder);
        return true;
    }

    private static int mapShopeeOrderStatus(String status) {
        if (status == null) return ITrangThaiDonBanHang.NHAP;
        return switch (status.toUpperCase()) {
            case "UNPAID", "READY_TO_SHIP" -> ITrangThaiDonBanHang.NHAP;
            case "PROCESSED" -> ITrangThaiDonBanHang.CHO_NHAT_HANG;
            case "SHIPPED", "TO_CONFIRM_RECEIVE" -> ITrangThaiDonBanHang.DA_XUAT_TOAN_BO;
            case "COMPLETED" -> ITrangThaiDonBanHang.HOAN_THANH;
            case "CANCELLED", "IN_CANCEL" -> ITrangThaiDonBanHang.DA_HUY;
            case "TO_RETURN", "RETURNED", "RETURN_REFUND" -> ITrangThaiDonBanHang.BI_HOAN_TRA;
            default -> ITrangThaiDonBanHang.NHAP;
        };
    }

    private KhachHang resolveShopeeCustomer(com.dev.backend.dto.response.customize.ShopeeOrderDto order,
                                           com.dev.backend.dto.response.customize.ShopeeOrderDto.ShopeeRecipientAddressDto addr,
                                           String phone) {
        String name = (addr != null && addr.getName() != null && !addr.getName().isBlank())
                ? addr.getName().trim() : ("Khách Shopee #" + (order.getOrderSn() != null ? order.getOrderSn() : ""));
        String fullAddress = (addr != null && addr.getFullAddress() != null) ? addr.getFullAddress().trim() : "";

        // Áp dụng bảo vệ dữ liệu cá nhân (PII Masking) cho khách Shopee
        String maskedPhone = null;
        if (phone != null && !phone.isBlank()) {
            String p = phone.trim();
            if (p.contains("***")) {
                maskedPhone = p;
            } else if (p.length() >= 7) {
                maskedPhone = p.substring(0, 2) + "***" + p.substring(p.length() - 3);
            } else {
                maskedPhone = p;
            }
        }

        // 1. Chỉ tìm theo số điện thoại nếu là số thực không chứa *
        if (phone != null && !phone.isBlank() && !phone.contains("*")) {
            Optional<KhachHang> khOpt = khachHangRepository.findFirstBySoDienThoai(phone.trim());
            if (khOpt.isPresent()) return khOpt.get();
        }

        String orderId = order.getOrderSn() != null ? order.getOrderSn().trim() : "";
        String suffix = (phone != null && !phone.isBlank() && !phone.contains("*"))
                ? phone.replaceAll("\\D", "") : orderId;
        if (suffix.isBlank()) suffix = orderId;
        String maKh = "KH-SHP-" + suffix;
        if (maKh.length() > 30) maKh = maKh.substring(0, 30);

        Optional<KhachHang> khByMa = khachHangRepository.findByMaKhachHang(maKh);
        if (khByMa.isPresent()) return khByMa.get();

        KhachHang kh = KhachHang.builder()
                .maKhachHang(maKh)
                .tenKhachHang(name)
                .soDienThoai(maskedPhone)
                .diaChi(fullAddress)
                .trangThai(1)
                .build();
        return luuKhachTuSan(kh, INguonNhatKy.shopee);
    }

    boolean choPhepDoiSoatDonMo(Integer kenhId) {
        if (kenhId == null) return false;
        Instant prev = lanDoiSoatDonMo.get(kenhId);
        return prev == null || !Duration.between(prev, Instant.now()).minus(OPEN_ORDER_RECONCILE_COOLDOWN).isNegative();
    }

    private List<DonBanHang> layDonMoCanDoiSoat(KenhBanHang kenh, int maxDays, Set<String> daXuLyTrongLuot) {
        if (kenh == null || kenh.getId() == null || donBanHangRepository == null) {
            return List.of();
        }
        Instant tuNgay = Instant.now().minus(Duration.ofDays(Math.min(Math.max(1, maxDays), 90)));
        List<DonBanHang> openOrders = donBanHangRepository.findOpenChannelOrders(
                kenh.getId(),
                TRANG_THAI_DON_MO,
                tuNgay,
                org.springframework.data.domain.PageRequest.of(0, 50));
        if (openOrders == null || openOrders.isEmpty()) {
            return List.of();
        }
        Set<String> daXuLy = daXuLyTrongLuot != null ? daXuLyTrongLuot : Set.of();
        return openOrders.stream()
                .filter(d -> d != null && d.getMaDonHangKenh() != null && !d.getMaDonHangKenh().isBlank())
                .filter(d -> !daXuLy.contains(d.getMaDonHangKenh().trim()))
                .toList();
    }

    int doiSoatDonMoShopee(
            KenhBanHang kenh,
            Long partnerId,
            String partnerKey,
            String accessToken,
            Long shopId,
            boolean isSandbox,
            Set<String> daXuLyTrongLuot) {
        if (kenh == null || kenh.getId() == null || shopeeClient == null
                || partnerId == null || partnerKey == null || accessToken == null || shopId == null) {
            return 0;
        }
        if (!choPhepDoiSoatDonMo(kenh.getId())) {
            return 0;
        }
        List<DonBanHang> canDoiSoat = layDonMoCanDoiSoat(kenh, 90, daXuLyTrongLuot);
        if (canDoiSoat.isEmpty()) {
            return 0;
        }
        lanDoiSoatDonMo.put(kenh.getId(), Instant.now());
        List<String> orderSns = canDoiSoat.stream()
                .map(d -> d.getMaDonHangKenh().trim())
                .distinct()
                .toList();
        int reconciled = 0;
        try {
            for (int i = 0; i < orderSns.size(); i += 50) {
                List<String> batch = orderSns.subList(i, Math.min(i + 50, orderSns.size()));
                JsonNode detailRes = shopeeClient.getOrderDetail(
                        String.valueOf(partnerId), partnerKey, accessToken, String.valueOf(shopId), batch, isSandbox);
                if (detailRes == null) continue;
                JsonNode details = detailRes.path("response").path("order_list");
                if (details.isArray()) {
                    for (JsonNode dNode : details) {
                        com.dev.backend.dto.response.customize.ShopeeOrderDto dto =
                                objectMapper.convertValue(dNode, com.dev.backend.dto.response.customize.ShopeeOrderDto.class);
                        if (dto != null) {
                            processSingleShopeeOrder(dto, kenh);
                            reconciled++;
                        }
                    }
                }
            }
        } catch (Exception ex) {
            log.warn("[JOB-01] Đối soát đơn mở Shopee kênh {} gặp lỗi: {}", kenh.getMaKenh(), ex.getMessage());
        }
        return reconciled;
    }

    int doiSoatDonMoTikTok(
            KenhBanHang kenh,
            String appKey,
            String appSecret,
            String accessToken,
            String shopCipher,
            Set<String> daXuLyTrongLuot) {
        if (kenh == null || kenh.getId() == null || tiktokShopClient == null
                || appKey == null || appSecret == null || accessToken == null
                || shopCipher == null || shopCipher.isBlank()) {
            return 0;
        }
        if (!choPhepDoiSoatDonMo(kenh.getId())) {
            return 0;
        }
        List<DonBanHang> canDoiSoat = layDonMoCanDoiSoat(kenh, 90, daXuLyTrongLuot);
        if (canDoiSoat.isEmpty()) {
            return 0;
        }
        lanDoiSoatDonMo.put(kenh.getId(), Instant.now());
        List<String> orderIds = canDoiSoat.stream()
                .map(d -> d.getMaDonHangKenh().trim())
                .distinct()
                .toList();
        int reconciled = 0;
        try {
            for (int i = 0; i < orderIds.size(); i += 50) {
                List<String> batch = orderIds.subList(i, Math.min(i + 50, orderIds.size()));
                JsonNode res = tiktokShopClient.getOrderDetails(appKey, appSecret, accessToken, shopCipher, String.join(",", batch));
                if (res == null) continue;
                JsonNode orders = res.path("data").path("orders");
                if (orders.isArray()) {
                    for (JsonNode oNode : orders) {
                        TikTokOrderDto dto = objectMapper.convertValue(oNode, TikTokOrderDto.class);
                        if (dto != null) {
                            processSingleTikTokOrder(dto, kenh);
                            reconciled++;
                        }
                    }
                }
            }
        } catch (Exception ex) {
            log.warn("[JOB-01] Đối soát đơn mở TikTok Shop kênh {} gặp lỗi: {}", kenh.getMaKenh(), ex.getMessage());
        }
        return reconciled;
    }

    int doiSoatDonMoLazada(
            KenhBanHang kenh,
            String appKey,
            String appSecret,
            String accessToken,
            Instant windowTuNgay,
            Set<String> daXuLyTrongLuot) {
        if (kenh == null || kenh.getId() == null || lazadaClient == null
                || appKey == null || appSecret == null || accessToken == null) {
            return 0;
        }
        if (!choPhepDoiSoatDonMo(kenh.getId())) {
            return 0;
        }
        List<DonBanHang> canDoiSoat = layDonMoCanDoiSoat(kenh, 90, daXuLyTrongLuot);
        if (canDoiSoat.isEmpty()) {
            return 0;
        }
        Instant oldest = canDoiSoat.stream()
                .map(DonBanHang::getNgayDatHang)
                .filter(Objects::nonNull)
                .min(Instant::compareTo)
                .orElse(Instant.now().minus(Duration.ofDays(30)));
        if (windowTuNgay != null && !oldest.isBefore(windowTuNgay)) {
            return 0;
        }
        lanDoiSoatDonMo.put(kenh.getId(), Instant.now());
        Set<String> targetIds = new HashSet<>();
        for (DonBanHang d : canDoiSoat) {
            targetIds.add(d.getMaDonHangKenh().trim());
        }
        int reconciled = 0;
        try {
            JsonNode recRoot = lazadaClient.getOrders(appKey, appSecret, accessToken, oldest.minusSeconds(60), 50, 0, false);
            if (recRoot != null && "0".equals(recRoot.path("code").asText(""))) {
                JsonNode orders = recRoot.path("data").path("orders");
                if (orders.isArray()) {
                    for (JsonNode oNode : orders) {
                        String oid = oNode.path("order_id").asText("").trim();
                        if (!oid.isBlank() && targetIds.contains(oid)) {
                            processSingleLazadaOrder(oNode, kenh, appKey, appSecret, accessToken);
                            reconciled++;
                        }
                    }
                }
            }
        } catch (Exception ex) {
            log.warn("[JOB-01] Đối soát đơn mở Lazada kênh {} gặp lỗi: {}", kenh.getMaKenh(), ex.getMessage());
        }
        return reconciled;
    }

    private Kho resolveKhoXuatDonSan(KenhBanHang kenh, String maKhoSanTuDon) {
        if (kenhBanHangDongBoService != null && kenh != null) {
            Kho routed = kenhBanHangDongBoService.resolveKhoXuatChoDonSan(kenh, maKhoSanTuDon);
            if (routed != null && Integer.valueOf(1).equals(routed.getTrangThai()) && !KhoService.laKhoAo(routed)) {
                return routed;
            }
        }
        List<Kho> khoHoatDong = khoRepository.findByTrangThai(1);
        return khoHoatDong.stream().filter(KhoService::laKhoTong).findFirst()
                .orElse(khoHoatDong.stream().filter(k -> !KhoService.laKhoAo(k)).findFirst().orElse(null));
    }

    private String extractDomainFromApiUrl(String apiUrl) {
        if (apiUrl == null || apiUrl.isBlank()) return "";
        String clean = apiUrl.trim().replaceFirst("^(?i)https?://", "");
        int slashIdx = clean.indexOf('/');
        return (slashIdx > 0 ? clean.substring(0, slashIdx) : clean).trim().toLowerCase();
    }

    private final ConcurrentHashMap<String, Instant> shopeePrepareCooldown = new ConcurrentHashMap<>();

    private boolean choPhepDoiSoatChuanBiShopee(String orderId) {
        if (orderId == null || orderId.isBlank()) return false;
        Instant now = Instant.now();
        Instant prev = shopeePrepareCooldown.get(orderId);
        if (prev != null && Duration.between(prev, now).toMinutes() < 15) {
            return false;
        }
        shopeePrepareCooldown.put(orderId, now);
        return true;
    }

    private boolean choPhepGoiTaiChinh(String key) {
        if (key == null || key.isBlank()) return false;
        Instant now = Instant.now();
        Instant prev = financeSyncCooldown.get(key);
        if (prev != null && Duration.between(prev, now).toMinutes() < FINANCE_SYNC_COOLDOWN_MINUTES) {
            return false;
        }
        financeSyncCooldown.put(key, now);
        return true;
    }

    private com.dev.backend.dto.response.customize.TaiChinhDonSanDto buildShopifyTaiChinh(
            JsonNode orderNode, BigDecimal subtotal, BigDecimal shippingFee, BigDecimal totalPrice, String ttThanhToan) {
        BigDecimal totalDiscounts = BigDecimal.ZERO;
        String rawDisc = orderNode.path("total_discounts").asText("").trim();
        if (!rawDisc.isEmpty()) {
            try {
                totalDiscounts = new BigDecimal(rawDisc).abs();
            } catch (Exception ignored) {}
        }
        BigDecimal tienHoanTra = null;
        BigDecimal origTotal = soTien(orderNode.path("total_price").asText("0.00"));
        if (origTotal.compareTo(totalPrice) > 0 && coYeuCauHoanTraTuShopify(orderNode)) {
            tienHoanTra = origTotal.subtract(totalPrice).negate();
        }
        return com.dev.backend.dto.response.customize.TaiChinhDonSanDto.builder()
                .kenh("SHOPIFY")
                .trangThaiQuyetToan("da_thanh_toan".equals(ttThanhToan)
                        ? com.dev.backend.dto.response.customize.TaiChinhDonSanDto.TRANG_THAI_DA_QUYET_TOAN
                        : com.dev.backend.dto.response.customize.TaiChinhDonSanDto.TRANG_THAI_TAM_TINH)
                .tienHangNiemYet(subtotal)
                .giamGiaShop(totalDiscounts.compareTo(BigDecimal.ZERO) > 0 ? totalDiscounts.negate() : null)
                .phiVanChuyenNguoiMua(shippingFee)
                .tienHoanTra(tienHoanTra)
                .doanhThuThucNhan(totalPrice)
                .tongKhachTra(totalPrice)
                .capNhatLuc(Instant.now().toString())
                .build();
    }

    private static BigDecimal parseTikTokDecimal(String raw) {
        if (raw == null || raw.isBlank()) return BigDecimal.ZERO;
        try {
            return new BigDecimal(raw.trim());
        } catch (Exception e) {
            return BigDecimal.ZERO;
        }
    }

    private BigDecimal resolveTikTokTienHangNiemYet(TikTokOrderDto order, KenhBanHang kenh) {
        if (order == null) return BigDecimal.ZERO;
        BigDecimal tuSan = order.layTienHangNiemYet();
        if (tuSan != null && tuSan.compareTo(BigDecimal.ZERO) > 0) {
            return tuSan;
        }
        if (order.getLineItems() == null) return BigDecimal.ZERO;
        BigDecimal sum = BigDecimal.ZERO;
        for (TikTokOrderItemDto it : order.getLineItems()) {
            String sellerSku = it.getSellerSku() != null ? it.getSellerSku().trim() : "";
            String skuId = it.getSkuId() != null ? it.getSkuId().trim() : "";
            BienTheSanPham bt = null;
            if (!sellerSku.isBlank()) bt = bienTheSanPhamRepository.findByMaSkuIgnoreCase(sellerSku).orElse(null);
            if (bt == null && !skuId.isBlank()) bt = bienTheSanPhamRepository.findByMaSkuIgnoreCase(skuId).orElse(null);
            if (bt == null && !sellerSku.isBlank() && kenh != null && kenh.getId() != null) {
                bt = trangThaiDongBoSanPhamRepository.findByKenhBanHangIdAndMaSanPhamKenh(kenh.getId(), sellerSku)
                        .map(TrangThaiDongBoSanPham::getBienTheSanPham).orElse(null);
            }
            if (bt != null && bt.getGiaBan() != null && bt.getGiaBan().compareTo(BigDecimal.ZERO) > 0) {
                BigDecimal sl = it.getQuantity() != null ? BigDecimal.valueOf(it.getQuantity()) : BigDecimal.ONE;
                sum = sum.add(bt.getGiaBan().multiply(sl));
            }
        }
        return sum;
    }

    private com.dev.backend.dto.response.customize.TaiChinhDonSanDto layTaiChinhTikTokChoDon(
            TikTokOrderDto order, KenhBanHang kenh, boolean force) {
        com.dev.backend.dto.response.customize.TaiChinhDonSanDto tamTinh =
                TikTokShopClient.buildProvisionalTaiChinhFromOrder(order);
        if (order == null || order.getId() == null || kenhBanHangService == null) {
            return tamTinh;
        }
        String st = order.getStatus() != null ? order.getStatus().trim().toUpperCase(Locale.ROOT) : "";
        boolean nenGoiFinance = force || "COMPLETED".equals(st) || "DELIVERED".equals(st) || "IN_TRANSIT".equals(st);
        if (!nenGoiFinance) {
            return tamTinh;
        }
        String key = "TTS-" + order.getId().trim();
        if (!force && !choPhepGoiTaiChinh(key)) {
            return tamTinh;
        }
        try {
            String appKey = resolveTikTokAppKey(kenh);
            String appSecret = kenhBanHangService.getDecryptedTikTokAppSecret();
            String accessToken = kenhBanHangService.getDecryptedTikTokAccessToken();
            String shopCipher = resolveTikTokShopCipher(kenh);
            if (appKey == null || appKey.isBlank() || appSecret == null || accessToken == null || shopCipher == null || shopCipher.isBlank()) {
                return tamTinh;
            }
            TikTokShopClient client = tiktokShopClient != null ? tiktokShopClient : new TikTokShopClient();
            JsonNode res;
            try {
                res = client.getOrderStatementTransactions(appKey, appSecret, accessToken, shopCipher, order.getId());
            } catch (Exception ex) {
                if (laLoiTokenTikTok(ex) && kenhBanHangService.refreshTikTokAccessToken()) {
                    String newToken = kenhBanHangService.getDecryptedTikTokAccessToken();
                    res = (newToken != null && !newToken.isBlank())
                            ? client.getOrderStatementTransactions(appKey, appSecret, newToken, shopCipher, order.getId())
                            : null;
                } else {
                    throw ex;
                }
            }
            com.dev.backend.dto.response.customize.TaiChinhDonSanDto settled =
                    TikTokShopClient.parseStatementToTaiChinh(res, order);
            return settled != null ? settled : tamTinh;
        } catch (Exception ex) {
            log.warn("[JOB-01] Không lấy được statement_transactions TikTok {}: {}", order.getId(), ex.getMessage());
            return tamTinh;
        }
    }

    private String resolveTikTokAppKey(KenhBanHang kenh) {
        if (kenhBanHangService != null) {
            String k = kenhBanHangService.getTikTokAppKey();
            if (k != null && !k.isBlank()) {
                return k.trim();
            }
        }
        return (kenh != null && kenh.getClientId() != null && !kenh.getClientId().isBlank())
                ? kenh.getClientId().trim() : null;
    }

    private String resolveTikTokShopCipher(KenhBanHang kenh) {
        if (kenhBanHangService != null) {
            String c = kenhBanHangService.getTikTokShopCipher();
            if (c != null && !c.isBlank()) {
                return c.trim();
            }
        }
        return (kenh != null && kenh.getShopCipher() != null && !kenh.getShopCipher().isBlank())
                ? kenh.getShopCipher().trim() : null;
    }

    private com.dev.backend.dto.response.customize.TaiChinhDonSanDto layTaiChinhLazadaChoDon(
            String orderId, JsonNode orderNode, List<JsonNode> itemNodes, KenhBanHang kenh,
            String appKey, String appSecret, String accessToken, boolean force) {
        com.dev.backend.dto.response.customize.TaiChinhDonSanDto tamTinh =
                LazadaClient.buildProvisionalTaiChinhFromOrder(orderNode, itemNodes);
        if (lazadaClient == null || orderId == null || orderId.isBlank() || appKey == null || accessToken == null) {
            return tamTinh;
        }
        String st = orderNode != null ? orderNode.path("statuses").toString().toLowerCase(Locale.ROOT) : "";
        boolean nenGoiFinance = force || st.contains("delivered") || st.contains("shipped");
        if (!nenGoiFinance) {
            return tamTinh;
        }
        String key = "LZD-" + orderId.trim();
        if (!force && !choPhepGoiTaiChinh(key)) {
            return tamTinh;
        }
        try {
            Instant created = orderNode != null && orderNode.has("created_at")
                    ? parseLazadaDate(orderNode.path("created_at").asText("")) : Instant.now().minusSeconds(30L * 86400);
            JsonNode txRes = lazadaClient.getTransactionDetails(
                    appKey, appSecret, accessToken, orderId, created.minusSeconds(86400), Instant.now());
            com.dev.backend.dto.response.customize.TaiChinhDonSanDto settled =
                    LazadaClient.parseFinanceToTaiChinh(txRes, orderNode, itemNodes);
            return settled != null ? settled : tamTinh;
        } catch (Exception ex) {
            log.debug("[JOB-01] Không lấy được tài chính Lazada {}: {}", orderId, ex.getMessage());
            return tamTinh;
        }
    }

    private BigDecimal resolveShopeeTienHangTuBienThe(
            com.dev.backend.dto.response.customize.ShopeeOrderDto order, KenhBanHang kenh) {
        if (order == null || order.getItemList() == null) return BigDecimal.ZERO;
        BigDecimal sum = BigDecimal.ZERO;
        for (com.dev.backend.dto.response.customize.ShopeeOrderDto.ShopeeOrderItemDto it : order.getItemList()) {
            String modelSku = it.getModelSku() != null ? it.getModelSku().trim() : "";
            String itemSku = it.getItemSku() != null ? it.getItemSku().trim() : "";
            BienTheSanPham bt = null;
            if (!modelSku.isBlank()) bt = bienTheSanPhamRepository.findByMaSkuIgnoreCase(modelSku).orElse(null);
            if (bt == null && !itemSku.isBlank()) bt = bienTheSanPhamRepository.findByMaSkuIgnoreCase(itemSku).orElse(null);
            if (bt == null && it.getItemId() != null && kenh != null && kenh.getId() != null) {
                bt = trangThaiDongBoSanPhamRepository
                        .findByKenhBanHangIdAndMaSanPhamKenh(kenh.getId(), String.valueOf(it.getItemId()))
                        .map(TrangThaiDongBoSanPham::getBienTheSanPham).orElse(null);
            }
            if (bt != null && bt.getGiaBan() != null && bt.getGiaBan().compareTo(BigDecimal.ZERO) > 0) {
                int qty = it.getModelQuantityPurchased() != null ? it.getModelQuantityPurchased() : 1;
                sum = sum.add(bt.getGiaBan().multiply(BigDecimal.valueOf(qty)));
            }
        }
        return sum;
    }

    /**
     * Làm mới dữ liệu đối soát tài chính từ sàn cho 1 đơn hàng cụ thể (gọi từ nút "Cập nhật đối soát").
     */
    @Transactional(rollbackFor = Exception.class)
    public com.dev.backend.dto.response.customize.TaiChinhDonSanDto lamMoiTaiChinhMotDon(DonBanHang don) {
        if (don == null || don.getKenhBanHang() == null || don.getMaDonHangKenh() == null) {
            return com.dev.backend.utils.TaiChinhDonSanHelper.extract(don != null ? don.getGhiChu() : null).orElse(null);
        }
        KenhBanHang kenh = don.getKenhBanHang();
        String maKenh = kenh.getMaKenh() != null ? kenh.getMaKenh().trim().toUpperCase(Locale.ROOT) : "";
        if (Integer.valueOf(ITrangThaiDonBanHang.DA_HUY).equals(don.getTrangThai())) {
            com.dev.backend.dto.response.customize.TaiChinhDonSanDto huyDto =
                    com.dev.backend.utils.TaiChinhDonSanHelper.extract(don.getGhiChu())
                            .orElseGet(() -> com.dev.backend.dto.response.customize.TaiChinhDonSanDto.builder()
                                    .kenh(maKenh)
                                    .tienHangNiemYet(don.getTienHang())
                                    .phiVanChuyenNguoiMua(don.getPhiVanChuyen())
                                    .build());
            huyDto.setTrangThaiQuyetToan(com.dev.backend.dto.response.customize.TaiChinhDonSanDto.TRANG_THAI_DA_QUYET_TOAN);
            huyDto.setDoanhThuThucNhan(BigDecimal.ZERO);
            huyDto.setCapNhatLuc(Instant.now().toString());
            don.setTongCong(BigDecimal.ZERO);
            don.setGhiChu(com.dev.backend.utils.TaiChinhDonSanHelper.upsert(don.getGhiChu(), huyDto));
            don.setNgayCapNhat(Instant.now());
            donBanHangRepository.save(don);
            return huyDto;
        }

        boolean daChuaDonGia = false;
        com.dev.backend.dto.response.customize.TaiChinhDonSanDto cu =
                com.dev.backend.utils.TaiChinhDonSanHelper.extract(don.getGhiChu()).orElse(null);
        String maDonSan = don.getMaDonHangKenh().trim();
        com.dev.backend.dto.response.customize.TaiChinhDonSanDto ketQua = null;

        if (maKenh.startsWith("SHOPEE") && shopeeClient != null) {
            Long partnerId = kenhBanHangService.getShopeePartnerId(kenh.getMaKenh());
            Long shopId = kenhBanHangService.getShopeeShopId(kenh.getMaKenh());
            String pKey = kenhBanHangService.getDecryptedShopeePartnerKey(kenh.getMaKenh());
            String aToken = kenhBanHangService.getDecryptedShopeeAccessToken(kenh.getMaKenh());
            boolean isSb = kenh.getApiUrl() != null && kenh.getApiUrl().toLowerCase(Locale.ROOT).contains("sandbox");
            if (partnerId != null && shopId != null && pKey != null && aToken != null) {
                JsonNode res = shopeeClient.getEscrowDetail(
                        String.valueOf(partnerId), pKey, aToken, String.valueOf(shopId), maDonSan, isSb);
                JsonNode resp = res != null && res.has("response") ? res.get("response") : null;
                boolean daQuyetToan = Integer.valueOf(ITrangThaiDonBanHang.HOAN_THANH).equals(don.getTrangThai());
                ketQua = com.dev.backend.services.shopee.ShopeeClient.parseEscrowToTaiChinh(resp, null, daQuyetToan);
                BigDecimal tienHangSanShp = (ketQua != null && ketQua.getTienHangNiemYet() != null)
                        ? ketQua.getTienHangNiemYet()
                        : (cu != null ? cu.getTienHangNiemYet() : null);
                daChuaDonGia = suaDonGiaSanChoDonCu(don, Map.of(), Map.of(), tienHangSanShp);
                if (!daChuaDonGia && don.getTrangThai() != null
                        && ITrangThaiDonBanHang.DANG_GIU_HANG.contains(don.getTrangThai())
                        && tienHangSanShp != null && tienHangSanShp.compareTo(BigDecimal.ZERO) > 0
                        && (don.getTienHang() == null || don.getTienHang().compareTo(tienHangSanShp) != 0)) {
                    try {
                        JsonNode detailResShp = shopeeClient.getOrderDetail(
                                String.valueOf(partnerId), pKey, aToken, String.valueOf(shopId),
                                List.of(maDonSan), isSb);
                        JsonNode ordList = detailResShp != null ? detailResShp.path("response").path("order_list") : null;
                        if (ordList != null && ordList.isArray() && !ordList.isEmpty()) {
                            ShopeeOrderDto shpDto = objectMapper.treeToValue(ordList.get(0), ShopeeOrderDto.class);
                            daChuaDonGia = suaDonGiaSanChoDonCuShopee(don, shpDto, kenh, tienHangSanShp);
                        }
                    } catch (Exception ex) {
                        log.debug("[JOB-01] Không lấy được chi tiết đơn Shopee {} khi đối soát: {}", maDonSan, ex.getMessage());
                    }
                }
            }
        } else if (maKenh.startsWith("TIKTOK")) {
            String cleanOrderId = maDonSan.replaceFirst("^(?i)TTS-", "").trim();
            TikTokShopClient client = tiktokShopClient != null ? tiktokShopClient : new TikTokShopClient();
            String appKey = resolveTikTokAppKey(kenh);
            String appSecret = kenhBanHangService.getDecryptedTikTokAppSecret();
            String accessToken = kenhBanHangService.getDecryptedTikTokAccessToken();
            String shopCipher = resolveTikTokShopCipher(kenh);
            if (appKey != null && !appKey.isBlank() && appSecret != null && accessToken != null
                    && shopCipher != null && !shopCipher.isBlank()) {
                JsonNode detailRes = null;
                try {
                    detailRes = client.getOrderDetails(appKey, appSecret, accessToken, shopCipher, cleanOrderId);
                } catch (Exception ex) {
                    if (laLoiTokenTikTok(ex) && kenhBanHangService.refreshTikTokAccessToken()) {
                        String newToken = kenhBanHangService.getDecryptedTikTokAccessToken();
                        if (newToken != null && !newToken.isBlank()) {
                            accessToken = newToken;
                            detailRes = client.getOrderDetails(appKey, appSecret, accessToken, shopCipher, cleanOrderId);
                        }
                    }
                }
                TikTokOrderDto orderDto = null;
                if (detailRes != null && detailRes.path("data").path("orders").isArray()
                        && !detailRes.path("data").path("orders").isEmpty()) {
                    orderDto = objectMapper.convertValue(detailRes.path("data").path("orders").get(0), TikTokOrderDto.class);
                }
                JsonNode stmtRes;
                try {
                    stmtRes = client.getOrderStatementTransactions(appKey, appSecret, accessToken, shopCipher, cleanOrderId);
                } catch (Exception ex) {
                    if (laLoiTokenTikTok(ex) && kenhBanHangService.refreshTikTokAccessToken()) {
                        String newToken = kenhBanHangService.getDecryptedTikTokAccessToken();
                        if (newToken == null || newToken.isBlank()) {
                            throw ex;
                        }
                        accessToken = newToken;
                        stmtRes = client.getOrderStatementTransactions(appKey, appSecret, accessToken, shopCipher, cleanOrderId);
                    } else {
                        throw ex;
                    }
                }
                ketQua = TikTokShopClient.parseStatementToTaiChinh(stmtRes, orderDto);
                if (ketQua == null && orderDto != null) {
                    ketQua = TikTokShopClient.buildProvisionalTaiChinhFromOrder(orderDto);
                }
                if (ketQua == null && cu != null) {
                    ketQua = cu;
                    if (TaiChinhDonSanHelper.laQuyetToanGiaKhongDong(ketQua, don.getTrangThai())) {
                        ketQua.setTrangThaiQuyetToan(com.dev.backend.dto.response.customize.TaiChinhDonSanDto.TRANG_THAI_TAM_TINH);
                        ketQua.setDoanhThuThucNhan(null);
                    }
                }
                BigDecimal tienHangSanTt = orderDto != null && orderDto.layTienHangNiemYet() != null
                        ? orderDto.layTienHangNiemYet()
                        : (ketQua != null && ketQua.getTienHangNiemYet() != null
                                ? ketQua.getTienHangNiemYet()
                                : (cu != null ? cu.getTienHangNiemYet() : null));
                daChuaDonGia = suaDonGiaSanChoDonCuTikTok(don, orderDto, kenh, tienHangSanTt);
                if (ketQua != null && ketQua.getTienHangNiemYet() == null) {
                    ketQua.setTienHangNiemYet(don.getTienHang());
                }
            }
        } else if (isLazada(maKenh) && lazadaClient != null) {
            String appKey = kenhBanHangService.getLazadaAppKey(kenh.getMaKenh());
            if ((appKey == null || appKey.isBlank()) && kenh.getClientId() != null) {
                appKey = kenh.getClientId().trim();
            }
            String appSecret = kenhBanHangService.getDecryptedLazadaAppSecret(kenh.getMaKenh());
            String accessToken = kenhBanHangService.getDecryptedLazadaAccessToken(kenh.getMaKenh());
            if (appKey != null && !appKey.isBlank() && appSecret != null && accessToken != null) {
                List<JsonNode> lzdItemNodes = null;
                BigDecimal lzdNiemYet = cu != null ? cu.getTienHangNiemYet() : null;
                if (don.getTrangThai() != null && ITrangThaiDonBanHang.DANG_GIU_HANG.contains(don.getTrangThai())) {
                    try {
                        JsonNode itemsRes = lazadaClient.getOrderItems(appKey, appSecret, accessToken, maDonSan);
                        if (itemsRes != null && "0".equals(itemsRes.path("code").asText(""))
                                && itemsRes.path("data").isArray()) {
                            lzdItemNodes = new ArrayList<>();
                            BigDecimal sum = BigDecimal.ZERO;
                            for (JsonNode itNode : itemsRes.path("data")) {
                                lzdItemNodes.add(itNode);
                                BigDecimal ip = parseLazadaDecimal(itNode.get("item_price"));
                                if (ip.compareTo(BigDecimal.ZERO) <= 0) ip = parseLazadaDecimal(itNode.get("paid_price"));
                                BigDecimal iq = parseLazadaDecimal(itNode.get("quantity"));
                                if (iq.compareTo(BigDecimal.ZERO) <= 0) iq = BigDecimal.ONE;
                                if (ip.compareTo(BigDecimal.ZERO) > 0) sum = sum.add(ip.multiply(iq));
                            }
                            if (sum.compareTo(BigDecimal.ZERO) > 0) lzdNiemYet = sum;
                        }
                    } catch (Exception ex) {
                        log.debug("[JOB-01] Không lấy được line items Lazada {} khi đối soát: {}", maDonSan, ex.getMessage());
                    }
                }
                JsonNode txRes = lazadaClient.getTransactionDetails(
                        appKey, appSecret, accessToken, maDonSan,
                        Instant.now().minusSeconds(90L * 86400), Instant.now());
                ketQua = LazadaClient.parseFinanceToTaiChinh(txRes, null, lzdItemNodes);
                if (ketQua != null && ketQua.getTienHangNiemYet() != null && ketQua.getTienHangNiemYet().compareTo(BigDecimal.ZERO) > 0) {
                    lzdNiemYet = ketQua.getTienHangNiemYet();
                }
                daChuaDonGia = lzdItemNodes != null
                        ? suaDonGiaSanChoDonCuLazada(don, lzdItemNodes, kenh, lzdNiemYet)
                        : suaDonGiaSanChoDonCu(don, Map.of(), Map.of(), lzdNiemYet);
                if (ketQua != null && ketQua.getTienHangNiemYet() == null) {
                    ketQua.setTienHangNiemYet(don.getTienHang());
                }
            }
        } else if (isShopify(maKenh)) {
            ketQua = lamMoiTaiChinhShopifyMotDon(kenh, don, maDonSan);
        }

        if (ketQua != null) {
            ketQua = TaiChinhDonSanHelper.mergeGiuMetadataCu(cu, ketQua);
            if (ketQua.getTienHangNiemYet() != null && ketQua.getTienHangNiemYet().compareTo(BigDecimal.ZERO) > 0
                    && (don.getTienHang() == null || don.getTienHang().compareTo(BigDecimal.ZERO) <= 0)) {
                don.setTienHang(ketQua.getTienHangNiemYet());
            }
            if (ketQua.getPhiVanChuyenNguoiMua() != null) {
                don.setPhiVanChuyen(ketQua.getPhiVanChuyenNguoiMua());
            }
            if (ketQua.getDoanhThuThucNhan() != null
                    && (ketQua.getDoanhThuThucNhan().compareTo(BigDecimal.ZERO) > 0
                    || com.dev.backend.dto.response.customize.TaiChinhDonSanDto.TRANG_THAI_DA_QUYET_TOAN.equals(ketQua.getTrangThaiQuyetToan()))) {
                don.setTongCong(ketQua.getDoanhThuThucNhan());
            } else if (don.getTongCong() == null || don.getTongCong().compareTo(BigDecimal.ZERO) <= 0) {
                BigDecimal tamTinh = tinhDoanhThuTamTinhTuTaiChinh(ketQua, don.getTienHang());
                if (tamTinh.compareTo(BigDecimal.ZERO) > 0) {
                    don.setTongCong(tamTinh);
                }
            }
            don.setGhiChu(com.dev.backend.utils.TaiChinhDonSanHelper.upsert(don.getGhiChu(), ketQua));
            don.setNgayCapNhat(Instant.now());
            donBanHangRepository.save(don);
            return ketQua;
        }
        if (daChuaDonGia) {
            don.setNgayCapNhat(Instant.now());
            donBanHangRepository.save(don);
        }
        return cu;
    }

    /**
     * Đối soát tiền thực nhận và chuẩn hóa đơn hủy về 0đ cho tối đa 50 đơn gần nhất của kênh
     * (được gọi sau khi bấm "Đồng bộ ngay" hoặc "Lấy đơn").
     */
    @Transactional(rollbackFor = Exception.class)
    public int doiSoatTaiChinhKenh(KenhBanHang kenh) {
        if (kenh == null || kenh.getId() == null || donBanHangRepository == null) {
            return 0;
        }
        List<DonBanHang> ganDay = donBanHangRepository.findRecentChannelOrdersForFinance(
                kenh.getId(),
                Instant.now().minus(Duration.ofDays(90)),
                org.springframework.data.domain.PageRequest.of(0, 50));
        if (ganDay == null || ganDay.isEmpty()) {
            return 0;
        }

        int updated = 0;
        List<DonBanHang> chuaChot = new ArrayList<>();
        for (DonBanHang don : ganDay) {
            if (Integer.valueOf(ITrangThaiDonBanHang.DA_HUY).equals(don.getTrangThai())) {
                if (don.getTongCong() == null || don.getTongCong().compareTo(BigDecimal.ZERO) != 0
                        || !TaiChinhDonSanHelper.isDaQuyetToan(don.getGhiChu())) {
                    com.dev.backend.dto.response.customize.TaiChinhDonSanDto huyDto =
                            TaiChinhDonSanHelper.extract(don.getGhiChu())
                                    .orElseGet(() -> com.dev.backend.dto.response.customize.TaiChinhDonSanDto.builder()
                                            .kenh(kenh.getMaKenh())
                                            .tienHangNiemYet(don.getTienHang())
                                            .phiVanChuyenNguoiMua(don.getPhiVanChuyen())
                                            .build());
                    huyDto.setTrangThaiQuyetToan(com.dev.backend.dto.response.customize.TaiChinhDonSanDto.TRANG_THAI_DA_QUYET_TOAN);
                    huyDto.setDoanhThuThucNhan(BigDecimal.ZERO);
                    huyDto.setCapNhatLuc(Instant.now().toString());
                    don.setTongCong(BigDecimal.ZERO);
                    don.setGhiChu(TaiChinhDonSanHelper.upsert(don.getGhiChu(), huyDto));
                    don.setNgayCapNhat(Instant.now());
                    donBanHangRepository.save(don);
                    updated++;
                }
            } else {
                var cuTc = TaiChinhDonSanHelper.extract(don.getGhiChu()).orElse(null);
                boolean daChuaDonGia = cuTc != null && cuTc.getTienHangNiemYet() != null
                        && cuTc.getTienHangNiemYet().compareTo(BigDecimal.ZERO) > 0
                        && suaDonGiaSanChoDonCu(don, Map.of(), Map.of(), cuTc.getTienHangNiemYet());
                if (daChuaDonGia) {
                    don.setNgayCapNhat(Instant.now());
                    donBanHangRepository.save(don);
                    updated++;
                }
                if (!TaiChinhDonSanHelper.isDaQuyetToanThucSu(don.getGhiChu(), don.getTrangThai())) {
                    chuaChot.add(don);
                }
            }
        }
        if (chuaChot.isEmpty()) {
            return updated;
        }

        String maKenh = kenh.getMaKenh() != null ? kenh.getMaKenh().trim().toUpperCase(Locale.ROOT) : "";
        if (maKenh.startsWith("SHOPEE") && shopeeClient != null) {
            Long partnerId = kenhBanHangService.getShopeePartnerId(kenh.getMaKenh());
            Long shopId = kenhBanHangService.getShopeeShopId(kenh.getMaKenh());
            String pKey = kenhBanHangService.getDecryptedShopeePartnerKey(kenh.getMaKenh());
            String aToken = kenhBanHangService.getDecryptedShopeeAccessToken(kenh.getMaKenh());
            boolean isSb = kenh.getApiUrl() != null && kenh.getApiUrl().toLowerCase(Locale.ROOT).contains("sandbox");
            if (partnerId != null && shopId != null && pKey != null && aToken != null) {
                List<String> snList = chuaChot.stream()
                        .map(d -> d.getMaDonHangKenh().trim())
                        .distinct()
                        .toList();
                Map<String, JsonNode> batch = shopeeClient.getEscrowDetailBatch(
                        String.valueOf(partnerId), pKey, aToken, String.valueOf(shopId), snList, isSb);
                for (DonBanHang don : chuaChot) {
                    JsonNode escrow = batch.get(don.getMaDonHangKenh().trim());
                    if (escrow == null) continue;
                    boolean daHoanThanh = Integer.valueOf(ITrangThaiDonBanHang.HOAN_THANH).equals(don.getTrangThai());
                    com.dev.backend.dto.response.customize.TaiChinhDonSanDto cu =
                            TaiChinhDonSanHelper.extract(don.getGhiChu()).orElse(null);
                    com.dev.backend.dto.response.customize.TaiChinhDonSanDto dto =
                            TaiChinhDonSanHelper.mergeGiuMetadataCu(cu,
                                    com.dev.backend.services.shopee.ShopeeClient.parseEscrowToTaiChinh(escrow, null, daHoanThanh));
                    if (dto != null) {
                        if (dto.getTienHangNiemYet() != null && dto.getTienHangNiemYet().compareTo(BigDecimal.ZERO) > 0
                                && (don.getTienHang() == null || don.getTienHang().compareTo(BigDecimal.ZERO) <= 0)) {
                            don.setTienHang(dto.getTienHangNiemYet());
                        }
                        if (dto.getPhiVanChuyenNguoiMua() != null) {
                            don.setPhiVanChuyen(dto.getPhiVanChuyenNguoiMua());
                        }
                        if (dto.getDoanhThuThucNhan() != null && dto.getDoanhThuThucNhan().compareTo(BigDecimal.ZERO) >= 0) {
                            don.setTongCong(dto.getDoanhThuThucNhan());
                        }
                        don.setGhiChu(TaiChinhDonSanHelper.upsert(don.getGhiChu(), dto));
                        don.setNgayCapNhat(Instant.now());
                        donBanHangRepository.save(don);
                        updated++;
                    }
                }
            }
        } else if (maKenh.startsWith("TIKTOK")) {
            TikTokShopClient client = tiktokShopClient != null ? tiktokShopClient : new TikTokShopClient();
            String appKey = resolveTikTokAppKey(kenh);
            String appSecret = kenhBanHangService.getDecryptedTikTokAppSecret();
            String accessToken = kenhBanHangService.getDecryptedTikTokAccessToken();
            String shopCipher = resolveTikTokShopCipher(kenh);
            if (appKey != null && !appKey.isBlank() && appSecret != null && accessToken != null
                    && shopCipher != null && !shopCipher.isBlank()) {
                for (DonBanHang don : chuaChot) {
                    String oid = don.getMaDonHangKenh().trim().replaceFirst("^(?i)TTS-", "");
                    JsonNode stmtRes = null;
                    try {
                        stmtRes = client.getOrderStatementTransactions(appKey, appSecret, accessToken, shopCipher, oid);
                    } catch (Exception ex) {
                        if (laLoiTokenTikTok(ex) && kenhBanHangService.refreshTikTokAccessToken()) {
                            String newToken = kenhBanHangService.getDecryptedTikTokAccessToken();
                            if (newToken != null && !newToken.isBlank()) {
                                accessToken = newToken;
                                try {
                                    stmtRes = client.getOrderStatementTransactions(appKey, appSecret, accessToken, shopCipher, oid);
                                } catch (Exception retryEx) {
                                    log.warn("[JOB-01] Đối soát TikTok đơn {} sau refresh token thất bại: {}", oid, retryEx.getMessage());
                                }
                            }
                        } else {
                            log.warn("[JOB-01] Đối soát TikTok đơn {} lỗi: {}", oid, ex.getMessage());
                        }
                    }
                    com.dev.backend.dto.response.customize.TaiChinhDonSanDto cu =
                            TaiChinhDonSanHelper.extract(don.getGhiChu()).orElse(null);
                    com.dev.backend.dto.response.customize.TaiChinhDonSanDto settled =
                            TaiChinhDonSanHelper.mergeGiuMetadataCu(cu,
                                    TikTokShopClient.parseStatementToTaiChinh(stmtRes, null));
                    if (settled != null && com.dev.backend.dto.response.customize.TaiChinhDonSanDto.TRANG_THAI_DA_QUYET_TOAN
                            .equals(settled.getTrangThaiQuyetToan())) {
                        if (settled.getTienHangNiemYet() == null) {
                            settled.setTienHangNiemYet(don.getTienHang());
                        }
                        if (settled.getPhiVanChuyenNguoiMua() == null || settled.getPhiVanChuyenNguoiMua().compareTo(BigDecimal.ZERO) == 0) {
                            settled.setPhiVanChuyenNguoiMua(don.getPhiVanChuyen());
                        }
                        if (settled.getDoanhThuThucNhan() != null) {
                            don.setTongCong(settled.getDoanhThuThucNhan());
                        }
                        don.setGhiChu(TaiChinhDonSanHelper.upsert(don.getGhiChu(), settled));
                        don.setNgayCapNhat(Instant.now());
                        donBanHangRepository.save(don);
                        updated++;
                    } else if (TaiChinhDonSanHelper.laQuyetToanGiaKhongDong(cu, don.getTrangThai())) {
                        cu.setTrangThaiQuyetToan(com.dev.backend.dto.response.customize.TaiChinhDonSanDto.TRANG_THAI_TAM_TINH);
                        cu.setDoanhThuThucNhan(null);
                        cu.setCapNhatLuc(Instant.now().toString());
                        BigDecimal tamTinh = tinhDoanhThuTamTinhTuTaiChinh(cu, don.getTienHang());
                        if (tamTinh.compareTo(BigDecimal.ZERO) > 0) {
                            don.setTongCong(tamTinh);
                        }
                        don.setGhiChu(TaiChinhDonSanHelper.upsert(don.getGhiChu(), cu));
                        don.setNgayCapNhat(Instant.now());
                        donBanHangRepository.save(don);
                        updated++;
                    }
                }
            }
        } else if (isLazada(maKenh) && lazadaClient != null) {
            String appKey = kenhBanHangService.getLazadaAppKey(kenh.getMaKenh());
            if ((appKey == null || appKey.isBlank()) && kenh.getClientId() != null) {
                appKey = kenh.getClientId().trim();
            }
            String appSecret = kenhBanHangService.getDecryptedLazadaAppSecret(kenh.getMaKenh());
            String accessToken = kenhBanHangService.getDecryptedLazadaAccessToken(kenh.getMaKenh());
            if (appKey != null && !appKey.isBlank() && appSecret != null && accessToken != null) {
                for (DonBanHang don : chuaChot) {
                    String oid = don.getMaDonHangKenh().trim();
                    JsonNode txRes = lazadaClient.getTransactionDetails(
                            appKey, appSecret, accessToken, oid,
                            Instant.now().minusSeconds(90L * 86400), Instant.now());
                    com.dev.backend.dto.response.customize.TaiChinhDonSanDto cu =
                            TaiChinhDonSanHelper.extract(don.getGhiChu()).orElse(null);
                    com.dev.backend.dto.response.customize.TaiChinhDonSanDto settled =
                            TaiChinhDonSanHelper.mergeGiuMetadataCu(cu,
                                    LazadaClient.parseFinanceToTaiChinh(txRes, null, null));
                    if (settled != null && com.dev.backend.dto.response.customize.TaiChinhDonSanDto.TRANG_THAI_DA_QUYET_TOAN
                            .equals(settled.getTrangThaiQuyetToan())) {
                        if (settled.getTienHangNiemYet() == null) {
                            settled.setTienHangNiemYet(don.getTienHang());
                        }
                        if (settled.getDoanhThuThucNhan() != null) {
                            don.setTongCong(settled.getDoanhThuThucNhan());
                        }
                        don.setGhiChu(TaiChinhDonSanHelper.upsert(don.getGhiChu(), settled));
                        don.setNgayCapNhat(Instant.now());
                        donBanHangRepository.save(don);
                        updated++;
                    }
                }
            }
        } else if (isShopify(maKenh)) {
            for (DonBanHang don : chuaChot) {
                var tc = lamMoiTaiChinhShopifyMotDon(kenh, don, don.getMaDonHangKenh().trim());
                if (tc != null) {
                    if (tc.getDoanhThuThucNhan() != null && tc.getDoanhThuThucNhan().compareTo(BigDecimal.ZERO) > 0) {
                        don.setTongCong(tc.getDoanhThuThucNhan());
                    }
                    don.setGhiChu(TaiChinhDonSanHelper.upsert(don.getGhiChu(), tc));
                    don.setNgayCapNhat(Instant.now());
                    donBanHangRepository.save(don);
                    updated++;
                }
            }
        }
        return updated;
    }

    private com.dev.backend.dto.response.customize.TaiChinhDonSanDto lamMoiTaiChinhShopifyMotDon(
            KenhBanHang kenh, DonBanHang don, String orderId) {
        if (kenhBanHangService == null || orderId == null || orderId.isBlank()) {
            return null;
        }
        String token = kenhBanHangService.getDecryptedShopifyAccessToken();
        String domain = extractDomainFromApiUrl(kenh.getApiUrl());
        if (token == null || token.isBlank() || domain.isBlank()) {
            return null;
        }
        try {
            SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
            factory.setConnectTimeout(8000);
            factory.setReadTimeout(15000);
            RestTemplate restTemplate = com.dev.backend.services.omnichannel.OmnichannelTelemetryInterceptor.attach(new RestTemplate(factory));
            HttpHeaders headers = new HttpHeaders();
            headers.set("X-Shopify-Access-Token", token);
            headers.set(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE);
            String url = "https://" + domain + "/admin/api/" + DEFAULT_API_VERSION + "/orders/" + orderId + ".json";
            ResponseEntity<String> res = restTemplate.exchange(url, HttpMethod.GET, new HttpEntity<>(headers), String.class);
            if (!res.getStatusCode().is2xxSuccessful() || res.getBody() == null) {
                return null;
            }
            JsonNode orderNode = objectMapper.readTree(res.getBody()).path("order");
            if (orderNode.isMissingNode() || orderNode.isNull()) {
                return null;
            }
            String financialStatus = orderNode.path("financial_status").asText("").trim().toLowerCase();
            String ttThanhToan = "paid".equalsIgnoreCase(financialStatus) ? "da_thanh_toan" : "chua_thanh_toan";
            if ("da_thanh_toan".equals(ttThanhToan) && !"da_thanh_toan".equals(don.getTrangThaiThanhToan())) {
                don.setTrangThaiThanhToan("da_thanh_toan");
            }
            String rawSub = orderNode.path("total_line_items_price").asText("").trim();
            BigDecimal subtotal = !rawSub.isEmpty() ? soTien(rawSub) : soTien(orderNode.path("current_subtotal_price").asText("0.00"));
            suaDonGiaSanChoDonCuShopify(don, orderNode, kenh, subtotal);
            BigDecimal ship = soTien(orderNode.path("total_shipping_price_set").path("shop_money").path("amount").asText("0.00"));
            String rawCurTotal = orderNode.path("current_total_price").asText("").trim();
            BigDecimal totalPrice = !rawCurTotal.isEmpty() ? soTien(rawCurTotal) : soTien(orderNode.path("total_price").asText("0.00"));
            return buildShopifyTaiChinh(orderNode, subtotal, ship, totalPrice, ttThanhToan);
        } catch (Exception ex) {
            log.warn("[JOB-01] Không làm mới được tài chính Shopify đơn {}: {}", orderId, ex.getMessage());
            return null;
        }
    }

    static BigDecimal resolveDonGiaSan(BigDecimal giaSan, BienTheSanPham btFallback) {
        if (giaSan != null && giaSan.compareTo(BigDecimal.ZERO) > 0) {
            return giaSan;
        }
        if (btFallback != null && btFallback.getGiaBan() != null && btFallback.getGiaBan().compareTo(BigDecimal.ZERO) > 0) {
            return btFallback.getGiaBan();
        }
        return BigDecimal.ZERO;
    }

    static BigDecimal parseLazadaDecimal(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return BigDecimal.ZERO;
        }
        String raw = node.asText("").replace(",", "").trim();
        if (raw.isEmpty()) {
            return BigDecimal.ZERO;
        }
        try {
            return new BigDecimal(raw);
        } catch (NumberFormatException e) {
            return BigDecimal.ZERO;
        }
    }

    static BigDecimal chiaChanDonGia(BigDecimal tongTien, BigDecimal soLuong) {
        if (tongTien == null || tongTien.compareTo(BigDecimal.ZERO) <= 0
                || soLuong == null || soLuong.compareTo(BigDecimal.ZERO) <= 0) {
            return null;
        }
        BigDecimal donGia = tongTien.divide(soLuong, 2, RoundingMode.HALF_UP);
        return donGia.multiply(soLuong).compareTo(tongTien) == 0 ? donGia : null;
    }

    static BigDecimal resolveShopifyLineItemUnitPrice(JsonNode itemNode) {
        if (itemNode == null || itemNode.isMissingNode() || itemNode.isNull()) {
            return BigDecimal.ZERO;
        }
        BigDecimal price = soTien(itemNode.path("price").asText("0.00"));
        if (price.compareTo(BigDecimal.ZERO) > 0) {
            return price;
        }
        return soTien(itemNode.path("price_set").path("shop_money").path("amount").asText("0.00"));
    }

    static BigDecimal resolveTikTokLineItemUnitPrice(TikTokOrderItemDto it, TikTokOrderDto order) {
        if (it == null) {
            return BigDecimal.ZERO;
        }
        BigDecimal origPrice = parseTikTokDecimal(it.getOriginalPrice());
        if (origPrice.compareTo(BigDecimal.ZERO) > 0) {
            return origPrice;
        }
        if (order != null && order.getLineItems() != null && order.getLineItems().size() == 1) {
            BigDecimal tienHangSan = order.layTienHangNiemYet();
            BigDecimal sl = (it.getQuantity() != null && it.getQuantity() > 0)
                    ? BigDecimal.valueOf(it.getQuantity()) : BigDecimal.ONE;
            BigDecimal chia = chiaChanDonGia(tienHangSan, sl);
            if (chia != null) {
                return chia;
            }
        }
        return parseTikTokDecimal(it.getSalePrice());
    }

    static BigDecimal clampGiamGia(BigDecimal giamGia, BigDecimal thanhTien) {
        if (giamGia == null || giamGia.compareTo(BigDecimal.ZERO) <= 0) {
            return BigDecimal.ZERO;
        }
        BigDecimal tran = thanhTien != null && thanhTien.compareTo(BigDecimal.ZERO) > 0 ? thanhTien : BigDecimal.ZERO;
        return giamGia.min(tran);
    }

    static BigDecimal tinhDoanhThuTamTinhTuTaiChinh(
            com.dev.backend.dto.response.customize.TaiChinhDonSanDto taiChinh, BigDecimal fallbackNiemYet) {
        BigDecimal niemYet = taiChinh != null && taiChinh.getTienHangNiemYet() != null
                && taiChinh.getTienHangNiemYet().compareTo(BigDecimal.ZERO) > 0
                ? taiChinh.getTienHangNiemYet()
                : (fallbackNiemYet != null ? fallbackNiemYet : BigDecimal.ZERO);
        BigDecimal giamGiaShop = taiChinh != null && taiChinh.getGiamGiaShop() != null
                ? taiChinh.getGiamGiaShop().abs() : BigDecimal.ZERO;
        return niemYet.subtract(giamGiaShop).max(BigDecimal.ZERO);
    }

    boolean suaDonGiaSanChoDonCu(DonBanHang don,
                                 Map<String, BigDecimal> donGiaTheoSku,
                                 Map<Integer, BigDecimal> donGiaTheoBienTheId,
                                 BigDecimal tienHangNiemYetSan) {
        if (don == null || don.getId() == null || don.getKenhBanHang() == null || chiTietDonBanHangRepository == null) {
            return false;
        }
        Integer tt = don.getTrangThai();
        if (tt == null || !ITrangThaiDonBanHang.DANG_GIU_HANG.contains(tt)) {
            return false;
        }
        boolean coMapSku = donGiaTheoSku != null && !donGiaTheoSku.isEmpty();
        boolean coMapBt = donGiaTheoBienTheId != null && !donGiaTheoBienTheId.isEmpty();
        boolean coNiemYet = tienHangNiemYetSan != null && tienHangNiemYetSan.compareTo(BigDecimal.ZERO) > 0;
        if (!coMapSku && !coMapBt && !coNiemYet) {
            return false;
        }
        List<ChiTietDonBanHang> chiTiets = chiTietDonBanHangRepository.findByDonBanHangId(don.getId());
        if (chiTiets == null || chiTiets.isEmpty()) {
            return false;
        }
        boolean daSua = false;
        BigDecimal tongTienHangSan = BigDecimal.ZERO;
        for (ChiTietDonBanHang ct : chiTiets) {
            if (ct == null) continue;
            BienTheSanPham bt = ct.getBienTheSanPham();
            BigDecimal soLuong = (ct.getSoLuongDat() != null && ct.getSoLuongDat().compareTo(BigDecimal.ZERO) > 0)
                    ? ct.getSoLuongDat() : BigDecimal.ONE;
            BigDecimal donGiaSan = null;
            if (bt != null && bt.getId() != null && coMapBt) {
                donGiaSan = donGiaTheoBienTheId.get(bt.getId());
            }
            if ((donGiaSan == null || donGiaSan.compareTo(BigDecimal.ZERO) <= 0)
                    && bt != null && bt.getMaSku() != null && !bt.getMaSku().isBlank() && coMapSku) {
                donGiaSan = donGiaTheoSku.get(bt.getMaSku().trim().toUpperCase(Locale.ROOT));
            }
            if ((donGiaSan == null || donGiaSan.compareTo(BigDecimal.ZERO) <= 0)
                    && chiTiets.size() == 1 && coNiemYet) {
                donGiaSan = chiaChanDonGia(tienHangNiemYetSan, soLuong);
            }
            if (donGiaSan != null && donGiaSan.compareTo(BigDecimal.ZERO) > 0) {
                if (ct.getDonGia() == null || ct.getDonGia().compareTo(donGiaSan) != 0) {
                    ct.setDonGia(donGiaSan);
                    ct.setTienGiamGia(clampGiamGia(ct.getTienGiamGia(), donGiaSan.multiply(soLuong)));
                    chiTietDonBanHangRepository.save(ct);
                    daSua = true;
                }
                tongTienHangSan = tongTienHangSan.add(donGiaSan.multiply(soLuong));
            } else {
                BigDecimal hienTai = ct.getDonGia() != null ? ct.getDonGia() : BigDecimal.ZERO;
                tongTienHangSan = tongTienHangSan.add(hienTai.multiply(soLuong));
            }
        }
        BigDecimal tienHangChuan = coNiemYet ? tienHangNiemYetSan : tongTienHangSan;
        if (tienHangChuan.compareTo(BigDecimal.ZERO) > 0
                && (don.getTienHang() == null || don.getTienHang().compareTo(tienHangChuan) != 0)) {
            don.setTienHang(tienHangChuan);
            daSua = true;
        }
        return daSua;
    }

    private void themMappingBienTheTheoMaSan(Map<Integer, BigDecimal> target, KenhBanHang kenh,
                                             String maSanPhamKenh, BigDecimal donGia) {
        if (maSanPhamKenh == null || maSanPhamKenh.isBlank()
                || donGia == null || donGia.compareTo(BigDecimal.ZERO) <= 0
                || kenh == null || kenh.getId() == null || trangThaiDongBoSanPhamRepository == null) {
            return;
        }
        trangThaiDongBoSanPhamRepository.findByKenhBanHangIdAndMaSanPhamKenh(kenh.getId(), maSanPhamKenh.trim())
                .map(TrangThaiDongBoSanPham::getBienTheSanPham)
                .map(BienTheSanPham::getId)
                .ifPresent(btId -> target.putIfAbsent(btId, donGia));
    }

    private boolean suaDonGiaSanChoDonCuShopify(DonBanHang don, JsonNode orderNode, KenhBanHang kenh, BigDecimal subtotalSan) {
        if (don == null || don.getId() == null || don.getKenhBanHang() == null
                || don.getTrangThai() == null || !ITrangThaiDonBanHang.DANG_GIU_HANG.contains(don.getTrangThai())) {
            return false;
        }
        JsonNode lineItems = orderNode != null ? orderNode.path("line_items") : null;
        boolean coLines = lineItems != null && lineItems.isArray() && !lineItems.isEmpty();
        if (!coLines && (subtotalSan == null || subtotalSan.compareTo(BigDecimal.ZERO) <= 0)) {
            return false;
        }
        Map<String, BigDecimal> skuMap = new HashMap<>();
        Map<Integer, BigDecimal> btMap = new HashMap<>();
        if (coLines) {
            for (JsonNode itemNode : lineItems) {
                BigDecimal p = resolveShopifyLineItemUnitPrice(itemNode);
                if (p.compareTo(BigDecimal.ZERO) <= 0) continue;
                String sku = itemNode.path("sku").asText("").trim();
                if (!sku.isBlank()) {
                    skuMap.putIfAbsent(sku.toUpperCase(Locale.ROOT), p);
                }
                String variantId = itemNode.path("variant_id").asText("").trim();
                if (sku.isBlank() && !variantId.isBlank()) {
                    themMappingBienTheTheoMaSan(btMap, kenh, variantId, p);
                }
            }
        }
        return suaDonGiaSanChoDonCu(don, skuMap, btMap, subtotalSan);
    }

    private boolean suaDonGiaSanChoDonCuTikTok(DonBanHang don, TikTokOrderDto order, KenhBanHang kenh, BigDecimal tienHangSan) {
        if (don == null || don.getId() == null || don.getKenhBanHang() == null
                || don.getTrangThai() == null || !ITrangThaiDonBanHang.DANG_GIU_HANG.contains(don.getTrangThai())) {
            return false;
        }
        Map<String, BigDecimal> skuMap = new HashMap<>();
        Map<Integer, BigDecimal> btMap = new HashMap<>();
        if (order != null && order.getLineItems() != null) {
            for (TikTokOrderItemDto it : order.getLineItems()) {
                if (it == null) continue;
                BigDecimal p = resolveTikTokLineItemUnitPrice(it, order);
                if (p.compareTo(BigDecimal.ZERO) <= 0) continue;
                String sellerSku = it.getSellerSku() != null ? it.getSellerSku().trim() : "";
                String skuId = it.getSkuId() != null ? it.getSkuId().trim() : "";
                if (!sellerSku.isBlank()) {
                    skuMap.putIfAbsent(sellerSku.toUpperCase(Locale.ROOT), p);
                    themMappingBienTheTheoMaSan(btMap, kenh, sellerSku, p);
                }
                if (!skuId.isBlank()) {
                    skuMap.putIfAbsent(skuId.toUpperCase(Locale.ROOT), p);
                }
            }
        }
        return suaDonGiaSanChoDonCu(don, skuMap, btMap, tienHangSan);
    }

    private boolean suaDonGiaSanChoDonCuLazada(DonBanHang don, List<JsonNode> itemNodes, KenhBanHang kenh, BigDecimal tienHangSan) {
        if (don == null || don.getId() == null || don.getKenhBanHang() == null
                || don.getTrangThai() == null || !ITrangThaiDonBanHang.DANG_GIU_HANG.contains(don.getTrangThai())) {
            return false;
        }
        Map<String, BigDecimal> skuMap = new HashMap<>();
        Map<Integer, BigDecimal> btMap = new HashMap<>();
        if (itemNodes != null) {
            for (JsonNode it : itemNodes) {
                if (it == null) continue;
                BigDecimal p = parseLazadaDecimal(it.get("item_price"));
                if (p.compareTo(BigDecimal.ZERO) <= 0) {
                    p = parseLazadaDecimal(it.get("paid_price"));
                }
                if (p.compareTo(BigDecimal.ZERO) <= 0) continue;
                String sellerSku = it.path("seller_sku").asText("").trim();
                String shopSku = it.path("shop_sku").asText("").trim();
                String sku = it.path("sku").asText("").trim();
                if (!sellerSku.isBlank()) {
                    skuMap.putIfAbsent(sellerSku.toUpperCase(Locale.ROOT), p);
                    themMappingBienTheTheoMaSan(btMap, kenh, sellerSku, p);
                }
                if (!shopSku.isBlank()) {
                    skuMap.putIfAbsent(shopSku.toUpperCase(Locale.ROOT), p);
                    themMappingBienTheTheoMaSan(btMap, kenh, shopSku, p);
                }
                if (!sku.isBlank()) {
                    skuMap.putIfAbsent(sku.toUpperCase(Locale.ROOT), p);
                }
            }
        }
        return suaDonGiaSanChoDonCu(don, skuMap, btMap, tienHangSan);
    }

    private boolean suaDonGiaSanChoDonCuShopee(DonBanHang don, ShopeeOrderDto order, KenhBanHang kenh, BigDecimal tienHangSan) {
        if (don == null || don.getId() == null || don.getKenhBanHang() == null
                || don.getTrangThai() == null || !ITrangThaiDonBanHang.DANG_GIU_HANG.contains(don.getTrangThai())) {
            return false;
        }
        Map<String, BigDecimal> skuMap = new HashMap<>();
        Map<Integer, BigDecimal> btMap = new HashMap<>();
        if (order != null && order.getItemList() != null) {
            for (ShopeeOrderDto.ShopeeOrderItemDto it : order.getItemList()) {
                if (it == null) continue;
                int qty = (it.getModelQuantityPurchased() != null && it.getModelQuantityPurchased() > 0)
                        ? it.getModelQuantityPurchased() : 1;
                BigDecimal p = (it.getModelOriginalPrice() != null && it.getModelOriginalPrice() > 0)
                        ? BigDecimal.valueOf(it.getModelOriginalPrice()) : BigDecimal.ZERO;
                if (p.compareTo(BigDecimal.ZERO) <= 0
                        && order.getItemList().size() == 1
                        && tienHangSan != null && tienHangSan.compareTo(BigDecimal.ZERO) > 0) {
                    BigDecimal chia = chiaChanDonGia(tienHangSan, BigDecimal.valueOf(qty));
                    if (chia != null) {
                        p = chia;
                    }
                }
                if (p.compareTo(BigDecimal.ZERO) <= 0 && it.getModelDiscountedPrice() != null) {
                    p = BigDecimal.valueOf(it.getModelDiscountedPrice());
                }
                if (p.compareTo(BigDecimal.ZERO) <= 0) continue;
                String modelSku = it.getModelSku() != null ? it.getModelSku().trim() : "";
                String itemSku = it.getItemSku() != null ? it.getItemSku().trim() : "";
                if (!modelSku.isBlank()) {
                    skuMap.putIfAbsent(modelSku.toUpperCase(Locale.ROOT), p);
                }
                if (!itemSku.isBlank()) {
                    skuMap.putIfAbsent(itemSku.toUpperCase(Locale.ROOT), p);
                }
                if (it.getItemId() != null) {
                    String strItemId = String.valueOf(it.getItemId());
                    if (it.getModelId() != null && it.getModelId() > 0) {
                        themMappingBienTheTheoMaSan(btMap, kenh, strItemId + "_" + it.getModelId(), p);
                    }
                    themMappingBienTheTheoMaSan(btMap, kenh, strItemId, p);
                }
            }
        }
        return suaDonGiaSanChoDonCu(don, skuMap, btMap, tienHangSan);
    }

    private static int mapLazadaOrderStatus(JsonNode orderNode) {
        if (orderNode == null) {
            return ITrangThaiDonBanHang.NHAP;
        }
        String combined = (orderNode.path("statuses").toString() + " " + orderNode.path("status").asText(""))
                .toLowerCase(Locale.ROOT);
        if (combined.contains("canceled") || combined.contains("cancelled")) {
            return ITrangThaiDonBanHang.DA_HUY;
        }
        if (combined.contains("delivered")) {
            return ITrangThaiDonBanHang.HOAN_THANH;
        }
        if (combined.contains("shipped")) {
            return ITrangThaiDonBanHang.DA_XUAT_TOAN_BO;
        }
        return ITrangThaiDonBanHang.NHAP;
    }
}
