package com.dev.backend.services.lazada;

import com.dev.backend.i18n.LoiTrangThaiException;
import com.dev.backend.i18n.LoiThamSoException;
import com.dev.backend.i18n.ThongDiep;
import com.dev.backend.dto.response.customize.LazadaTestConnectionResponse;
import com.dev.backend.utils.LazadaSignatureHelper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.AccessLevel;
import lombok.experimental.FieldDefaults;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.*;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestTemplate;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Client kết nối và thực thi các lệnh gọi REST API tới Lazada Open Platform (LazOP).
 * Tự động tính toán chữ ký số HMAC-SHA256 và xử lý các phản hồi JSON từ cổng Lazada.
 */
@Component
@Slf4j
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class LazadaClient {

    public static final String AUTH_GATEWAY = "https://auth.lazada.com/rest";
    public static final String API_GATEWAY_VN = "https://api.lazada.vn/rest";
    public static final String OAUTH_AUTHORIZE_URL = "https://auth.lazada.com/oauth/authorize";
    public static final String DEFAULT_CALLBACK_URL = "https://fcentric.net";

    RestTemplate restTemplate;
    ObjectMapper objectMapper;

    public LazadaClient() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(10_000);
        factory.setReadTimeout(15_000);
        this.restTemplate = com.dev.backend.services.omnichannel.OmnichannelTelemetryInterceptor.attach(new RestTemplate(factory));
        this.objectMapper = new ObjectMapper();
    }

    /**
     * Tạo đường dẫn ủy quyền Seller Authorization để chuyển hướng người dùng sang Lazada Seller Center.
     * Luôn đảm bảo có tham số redirect_uri (mặc định lấy Callback URL đã cấu hình trên Lazada Developer Console)
     * để tránh lỗi "Thiếu Tham số" khi người bán bấm [Use Seller Login].
     */
    /**
     * Kiểm tra kênh bán hàng có phải là kênh Lazada Sandbox thử nghiệm hay không.
     */
    public static boolean isSandbox(String channelCode) {
        return channelCode != null && "LAZADA_SANDBOX".equalsIgnoreCase(channelCode.trim());
    }

    /**
     * Tạo đường dẫn ủy quyền Seller Authorization để chuyển hướng người dùng sang Lazada Seller Center.
     * Mặc định sử dụng chế độ Production (forceAuth = true).
     */
    public String generateAuthUrl(String appKey, String redirectUri) {
        return generateAuthUrl(appKey, redirectUri, java.util.UUID.randomUUID().toString(), true);
    }

    public String generateAuthUrl(String appKey, String redirectUri, String state) {
        return generateAuthUrl(appKey, redirectUri, state, true);
    }

    /**
     * Sinh URL ủy quyền Seller Authorization có hỗ trợ cờ forceAuth:
     * - forceAuth = true (Production): Ép buộc nhập mật khẩu tài khoản bán hàng thật qua &force_auth=true.
     * - forceAuth = false (Sandbox): Bỏ &force_auth=true để cho phép đăng nhập tự động qua phiên SSO của nhà phát triển.
     */
    public String generateAuthUrl(String appKey, String redirectUri, String state, boolean forceAuth) {
        if (appKey == null || appKey.isBlank()) {
            throw new LoiThamSoException(ThongDiep.of("kenhBan.appKeyTrong"));
        }
        String targetUri = (redirectUri != null && !redirectUri.isBlank() && !redirectUri.contains("localhost"))
                ? redirectUri.trim()
                : DEFAULT_CALLBACK_URL;
        String encodedUri = URLEncoder.encode(targetUri, StandardCharsets.UTF_8);
        String stateParam = (state != null && !state.isBlank())
                ? "&state=" + URLEncoder.encode(state.trim(), StandardCharsets.UTF_8)
                : "";
        String forceAuthParam = forceAuth ? "&force_auth=true" : "";
        return String.format("%s?response_type=code%s&redirect_uri=%s&client_id=%s%s",
                OAUTH_AUTHORIZE_URL, forceAuthParam, encodedUri, appKey.trim(), stateParam);
    }

    /**
     * Gọi API /auth/token/create để đổi mã code lấy Access Token và Refresh Token.
     */
    public JsonNode exchangeToken(String appKey, String appSecret, String code) {
        String apiPath = "/auth/token/create";
        Map<String, String> params = new HashMap<>();
        params.put("app_key", appKey.trim());
        params.put("code", code.trim());
        params.put("timestamp", String.valueOf(System.currentTimeMillis()));
        params.put("sign_method", LazadaSignatureHelper.SIGN_METHOD_SHA256);

        String sign = LazadaSignatureHelper.calculateSignature(apiPath, params, appSecret);
        params.put("sign", sign);

        return executePostForm(AUTH_GATEWAY + apiPath, params);
    }

    /**
     * Gọi API /auth/token/refresh để làm mới Access Token bằng Refresh Token.
     */
    public JsonNode refreshToken(String appKey, String appSecret, String refreshToken) {
        String apiPath = "/auth/token/refresh";
        Map<String, String> params = new HashMap<>();
        params.put("app_key", appKey.trim());
        params.put("refresh_token", refreshToken.trim());
        params.put("timestamp", String.valueOf(System.currentTimeMillis()));
        params.put("sign_method", LazadaSignatureHelper.SIGN_METHOD_SHA256);

        String sign = LazadaSignatureHelper.calculateSignature(apiPath, params, appSecret);
        params.put("sign", sign);

        return executePostForm(AUTH_GATEWAY + apiPath, params);
    }

    /**
     * Kiểm tra kết nối tới Lazada Open Platform qua API /seller/get.
     */
    public LazadaTestConnectionResponse testConnection(String appKey, String appSecret, String accessToken) {
        if (appKey == null || appKey.isBlank() || appSecret == null || appSecret.isBlank()) {
            return LazadaTestConnectionResponse.builder()
                    .connected(false)
                    .message(ThongDiep.dich("kenhBan.cauHinhAppKeyLazada"))
                    .build();
        }
        if (accessToken == null || accessToken.isBlank()) {
            return LazadaTestConnectionResponse.builder()
                    .connected(false)
                    .message(ThongDiep.dich("kenhBan.chuaCoAccessTokenLazada"))
                    .build();
        }

        String apiPath = "/seller/get";
        Map<String, String> params = new HashMap<>();
        params.put("app_key", appKey.trim());
        params.put("access_token", accessToken.trim());
        params.put("timestamp", String.valueOf(System.currentTimeMillis()));
        params.put("sign_method", LazadaSignatureHelper.SIGN_METHOD_SHA256);

        String sign = LazadaSignatureHelper.calculateSignature(apiPath, params, appSecret);
        params.put("sign", sign);

        try {
            JsonNode res = executeGet(API_GATEWAY_VN + apiPath, params);
            String code = res.path("code").asText("");
            if ("0".equals(code)) {
                JsonNode data = res.path("data");
                String sellerStatus = data.path("status").asText("").trim();
                String upperStatus = sellerStatus.toUpperCase(java.util.Locale.ROOT);
                if ("SUSPENDED".equals(upperStatus) || "DELETED".equals(upperStatus)
                        || "INACTIVE".equals(upperStatus) || "BANNED".equals(upperStatus)) {
                    return LazadaTestConnectionResponse.builder()
                            .connected(false)
                            .sellerId(data.path("seller_id").asText(""))
                            .shopName(data.path("name").asText("Gian hàng Lazada"))
                            .shortCode(data.path("short_code").asText(""))
                            .country(data.path("location").asText("VN"))
                            .sellerStatus(sellerStatus)
                            .message(ThongDiep.dich("kenhBan.gianHangSanBiKhoa", "Lazada", sellerStatus))
                            .build();
                }
                return LazadaTestConnectionResponse.builder()
                        .connected(true)
                        .sellerId(data.path("seller_id").asText(""))
                        .shopName(data.path("name").asText("Gian hàng Lazada"))
                        .shortCode(data.path("short_code").asText(""))
                        .country(data.path("location").asText("VN"))
                        .sellerStatus(sellerStatus.isEmpty() ? null : sellerStatus)
                        .message(ThongDiep.dich("kenhBan.ketNoiGianHangLazadaThanhCong"))
                        .build();
            } else {
                String errorMsg = res.path("message").asText(res.path("sub_message").asText(null));
                return LazadaTestConnectionResponse.builder()
                        .connected(false)
                        .message(errorMsg != null ? ThongDiep.dich("kenhBan.lazadaBaoLoi", errorMsg)
                                : ThongDiep.dich("kenhBan.lazadaBaoLoiMacDinh"))
                        .build();
            }
        } catch (Exception e) {
            log.warn("Lỗi kiểm tra kết nối Lazada: {}", e.getMessage());
            return LazadaTestConnectionResponse.builder()
                    .connected(false)
                    .message(ThongDiep.dich("kenhBan.khongTheKetNoiMayChuLazada", e.getMessage()))
                    .build();
        }
    }

    /**
     * Lấy danh sách đơn hàng từ Lazada (/orders/get).
     * Mặc định lọc theo updated_at để quét được cả đơn mới lẫn đơn cập nhật trạng thái (delivered, canceled, returned).
     */
    public JsonNode getOrders(String appKey, String appSecret, String accessToken, Instant filterAfter, Integer limit, Integer offset) {
        return getOrders(appKey, appSecret, accessToken, filterAfter, limit, offset, true);
    }

    public JsonNode getOrders(String appKey, String appSecret, String accessToken, Instant filterAfter, Integer limit, Integer offset, boolean sortByUpdated) {
        String apiPath = "/orders/get";
        Map<String, String> params = new HashMap<>();
        params.put("app_key", appKey.trim());
        params.put("access_token", accessToken.trim());
        params.put("timestamp", String.valueOf(System.currentTimeMillis()));
        params.put("sign_method", LazadaSignatureHelper.SIGN_METHOD_SHA256);
        params.put("limit", String.valueOf(limit != null ? limit : 50));
        params.put("offset", String.valueOf(offset != null ? offset : 0));

        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX")
                .withZone(ZoneId.of("Asia/Ho_Chi_Minh"));

        if (sortByUpdated) {
            params.put("sort_by", "updated_at");
            params.put("sort_direction", "DESC");
            if (filterAfter != null) {
                params.put("update_after", formatter.format(filterAfter));
            }
        } else {
            params.put("sort_by", "created_at");
            params.put("sort_direction", "DESC");
            if (filterAfter != null) {
                params.put("created_after", formatter.format(filterAfter));
            }
        }

        String sign = LazadaSignatureHelper.calculateSignature(apiPath, params, appSecret);
        params.put("sign", sign);

        return executeGet(API_GATEWAY_VN + apiPath, params);
    }

    /**
     * Lấy danh sách sản phẩm trong một đơn hàng (/order/items/get).
     */
    public JsonNode getOrderItems(String appKey, String appSecret, String accessToken, String orderId) {
        String apiPath = "/order/items/get";
        Map<String, String> params = new HashMap<>();
        params.put("app_key", appKey.trim());
        params.put("access_token", accessToken.trim());
        params.put("order_id", orderId.trim());
        params.put("timestamp", String.valueOf(System.currentTimeMillis()));
        params.put("sign_method", LazadaSignatureHelper.SIGN_METHOD_SHA256);

        String sign = LazadaSignatureHelper.calculateSignature(apiPath, params, appSecret);
        params.put("sign", sign);

        return executeGet(API_GATEWAY_VN + apiPath, params);
    }

    /**
     * Lấy chi tiết giao dịch tài chính đơn hàng từ Lazada (/finance/transaction/details/get).
     */
    public JsonNode getTransactionDetails(String appKey, String appSecret, String accessToken,
                                          String orderId, Instant startTime, Instant endTime) {
        if (orderId == null || orderId.isBlank()) {
            return null;
        }
        try {
            String apiPath = "/finance/transaction/details/get";
            java.time.format.DateTimeFormatter fmt = java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd")
                    .withZone(java.time.ZoneId.of("Asia/Ho_Chi_Minh"));
            Instant start = startTime != null ? startTime : Instant.now().minusSeconds(90L * 86400);
            Instant end = endTime != null ? endTime : Instant.now();

            Map<String, String> params = new HashMap<>();
            params.put("app_key", appKey.trim());
            params.put("access_token", accessToken.trim());
            params.put("trade_order_id", orderId.trim());
            params.put("start_time", fmt.format(start));
            params.put("end_time", fmt.format(end));
            params.put("limit", "500");
            params.put("offset", "0");
            params.put("timestamp", String.valueOf(System.currentTimeMillis()));
            params.put("sign_method", LazadaSignatureHelper.SIGN_METHOD_SHA256);

            String sign = LazadaSignatureHelper.calculateSignature(apiPath, params, appSecret);
            params.put("sign", sign);
            return executeGet(API_GATEWAY_VN + apiPath, params);
        } catch (Exception ex) {
            log.warn("[LazadaClient] Lỗi lấy giao dịch tài chính đơn {}: {}", orderId, ex.getMessage());
            return null;
        }
    }

    public static com.dev.backend.dto.response.customize.TaiChinhDonSanDto parseFinanceToTaiChinh(
            JsonNode txResp, JsonNode orderNode, List<JsonNode> itemNodes) {
        if (txResp == null || !"0".equals(txResp.path("code").asText(""))) {
            return null;
        }
        JsonNode data = txResp.path("data");
        if (!data.isArray() || data.isEmpty()) {
            return null;
        }

        com.dev.backend.dto.response.customize.TaiChinhDonSanDto dto = buildProvisionalTaiChinhFromOrder(orderNode, itemNodes);
        java.math.BigDecimal netTotal = java.math.BigDecimal.ZERO;
        java.math.BigDecimal itemPriceCreditTotal = java.math.BigDecimal.ZERO;
        boolean hasRealTx = false;
        List<com.dev.backend.dto.response.customize.TaiChinhDonSanDto.KhoanMuc> phuPhi = new java.util.ArrayList<>();
        List<com.dev.backend.dto.response.customize.TaiChinhDonSanDto.KhoanMuc> thue = new java.util.ArrayList<>();
        java.math.BigDecimal shipActual = java.math.BigDecimal.ZERO;

        for (JsonNode tx : data) {
            java.math.BigDecimal amt = parseLzdDecimal(tx.get("amount"));
            if (amt == null) {
                continue;
            }
            if (amt.compareTo(java.math.BigDecimal.ZERO) != 0 || !tx.path("statement").asText("").isBlank()) {
                hasRealTx = true;
            }
            netTotal = netTotal.add(amt);
            String feeName = tx.path("fee_name").asText("").trim();
            String feeLower = feeName.toLowerCase(java.util.Locale.ROOT);
            if (amt.compareTo(java.math.BigDecimal.ZERO) > 0 && feeLower.contains("item price credit")) {
                itemPriceCreditTotal = itemPriceCreditTotal.add(amt);
            }
            if (amt.compareTo(java.math.BigDecimal.ZERO) < 0) {
                if (feeLower.contains("vat") || feeLower.contains("tax") || feeLower.contains("wht")
                        || feeLower.contains("thuế") || feeLower.contains("gtgt") || feeLower.contains("tncn")) {
                    thue.add(com.dev.backend.dto.response.customize.TaiChinhDonSanDto.KhoanMuc.builder()
                            .ma(tx.path("fee_type").asText("tax"))
                            .nhan(feeName.isEmpty() ? "Thuế sàn" : feeName)
                            .soTien(amt)
                            .build());
                } else if (feeLower.contains("shipping") && !feeLower.contains("paid by customer")) {
                    shipActual = shipActual.add(amt);
                } else {
                    phuPhi.add(com.dev.backend.dto.response.customize.TaiChinhDonSanDto.KhoanMuc.builder()
                            .ma(tx.path("fee_type").asText("fee"))
                            .nhan(feeName.isEmpty() ? "Phí sàn Lazada" : feeName)
                            .soTien(amt)
                            .build());
                }
            }
        }
        if (!hasRealTx) {
            return null;
        }
        if (dto.getTienHangNiemYet() == null && itemPriceCreditTotal.compareTo(java.math.BigDecimal.ZERO) > 0) {
            dto.setTienHangNiemYet(itemPriceCreditTotal);
        }
        java.math.BigDecimal tongPhuPhi = phuPhi.stream()
                .map(com.dev.backend.dto.response.customize.TaiChinhDonSanDto.KhoanMuc::getSoTien)
                .reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add);
        java.math.BigDecimal tongThue = thue.stream()
                .map(com.dev.backend.dto.response.customize.TaiChinhDonSanDto.KhoanMuc::getSoTien)
                .reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add);

        dto.setTrangThaiQuyetToan(com.dev.backend.dto.response.customize.TaiChinhDonSanDto.TRANG_THAI_DA_QUYET_TOAN);
        dto.setPhiVanChuyenThucTe(shipActual.compareTo(java.math.BigDecimal.ZERO) != 0 ? shipActual : null);
        dto.setDanhSachPhuPhi(phuPhi.isEmpty() ? null : phuPhi);
        dto.setTongPhuPhiSan(tongPhuPhi);
        dto.setDanhSachThue(thue.isEmpty() ? null : thue);
        dto.setTongThueSan(tongThue);
        dto.setDoanhThuThucNhan(netTotal);
        dto.setCapNhatLuc(Instant.now().toString());
        return dto;
    }

    public static com.dev.backend.dto.response.customize.TaiChinhDonSanDto buildProvisionalTaiChinhFromOrder(
            JsonNode orderNode, List<JsonNode> itemNodes) {
        java.math.BigDecimal tienHangNiemYet = java.math.BigDecimal.ZERO;
        if (itemNodes != null) {
            for (JsonNode item : itemNodes) {
                java.math.BigDecimal p = parseLzdDecimal(item.get("item_price"));
                if (p == null || p.compareTo(java.math.BigDecimal.ZERO) <= 0) {
                    p = parseLzdDecimal(item.get("paid_price"));
                }
                if (p != null && p.compareTo(java.math.BigDecimal.ZERO) > 0) {
                    java.math.BigDecimal qty = parseLzdDecimal(item.get("quantity"));
                    if (qty == null || qty.compareTo(java.math.BigDecimal.ZERO) <= 0) {
                        qty = java.math.BigDecimal.ONE;
                    }
                    tienHangNiemYet = tienHangNiemYet.add(p.multiply(qty));
                }
            }
        }
        java.math.BigDecimal price = orderNode != null ? parseLzdDecimal(orderNode.get("price")) : null;
        if (tienHangNiemYet.compareTo(java.math.BigDecimal.ZERO) <= 0 && price != null) {
            tienHangNiemYet = price;
        }
        java.math.BigDecimal voucherSeller = orderNode != null ? parseLzdAbs(orderNode.get("voucher_seller")) : java.math.BigDecimal.ZERO;
        java.math.BigDecimal voucherPlatform = orderNode != null ? parseLzdAbs(orderNode.get("voucher_platform")) : java.math.BigDecimal.ZERO;
        java.math.BigDecimal phiVcNguoiMua = orderNode != null ? parseLzdAbs(orderNode.get("shipping_fee")) : java.math.BigDecimal.ZERO;
        java.math.BigDecimal tongKhachTra = price != null ? price.add(phiVcNguoiMua) : null;

        return com.dev.backend.dto.response.customize.TaiChinhDonSanDto.builder()
                .kenh("LAZADA")
                .trangThaiQuyetToan(com.dev.backend.dto.response.customize.TaiChinhDonSanDto.TRANG_THAI_TAM_TINH)
                .tienHangNiemYet(tienHangNiemYet.compareTo(java.math.BigDecimal.ZERO) > 0 ? tienHangNiemYet : null)
                .giamGiaShop(voucherSeller.compareTo(java.math.BigDecimal.ZERO) > 0 ? voucherSeller.negate() : null)
                .troGiaSan(voucherPlatform.compareTo(java.math.BigDecimal.ZERO) > 0 ? voucherPlatform : null)
                .phiVanChuyenNguoiMua(phiVcNguoiMua)
                .doanhThuThucNhan(null)
                .tongKhachTra(tongKhachTra)
                .capNhatLuc(Instant.now().toString())
                .build();
    }

    private static java.math.BigDecimal parseLzdDecimal(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return null;
        }
        String raw = node.asText("").replace(",", "").trim();
        if (raw.isEmpty()) {
            return null;
        }
        try {
            return new java.math.BigDecimal(raw);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static java.math.BigDecimal parseLzdAbs(JsonNode node) {
        java.math.BigDecimal v = parseLzdDecimal(node);
        return v != null ? v.abs() : java.math.BigDecimal.ZERO;
    }

    /**
     * Lấy thông tin mã vận đơn (tracking_code), package_id và đơn vị vận chuyển từ Lazada (/order/items/get).
     */
    public com.dev.backend.dto.response.customize.LazadaOrderTrackingDto getOrderTracking(String appKey, String appSecret, String accessToken, String orderId) {
        if (orderId == null || orderId.isBlank()) {
            return new com.dev.backend.dto.response.customize.LazadaOrderTrackingDto("", "", "");
        }
        try {
            JsonNode res = getOrderItems(appKey, appSecret, accessToken, orderId.trim());
            if (res != null && "0".equals(res.path("code").asText("0"))) {
                JsonNode data = res.path("data");
                if (data.isArray() && !data.isEmpty()) {
                    String bestTracking = "";
                    String bestPackage = "";
                    String bestProvider = "";
                    for (JsonNode it : data) {
                        String tracking = it.path("tracking_code").asText("").trim();
                        String pkg = it.path("package_id").asText("").trim();
                        String provider = it.path("shipment_provider").asText("").trim();
                        if (!tracking.isBlank() && bestTracking.isBlank()) {
                            bestTracking = tracking;
                        }
                        if (!pkg.isBlank() && bestPackage.isBlank()) {
                            bestPackage = pkg;
                        }
                        if (!provider.isBlank() && bestProvider.isBlank()) {
                            bestProvider = provider;
                        }
                    }
                    return new com.dev.backend.dto.response.customize.LazadaOrderTrackingDto(bestTracking, bestPackage, bestProvider);
                }
            }
        } catch (Exception ex) {
            log.warn("Lỗi khi tra cứu mã vận đơn Lazada cho đơn {}: {}", orderId, ex.getMessage());
        }
        return new com.dev.backend.dto.response.customize.LazadaOrderTrackingDto("", "", "");
    }

    /**
     * Tra cứu lịch sử điều phối và luồng bưu chính của đơn hàng Lazada (/logistic/order/trace).
     * Endpoint an toàn, không chứa PII bị hạn chế và không yêu cầu quyền AWB đặc thù.
     * @param appKey App Key Lazada
     * @param appSecret App Secret Lazada
     * @param accessToken Access Token gian hàng
     * @param orderId Mã đơn hàng trên Lazada
     * @return JsonNode chứa chi tiết trace lịch sử vận chuyển và mã trạm
     */
    public JsonNode getOrderTrace(String appKey, String appSecret, String accessToken, String orderId) {
        if (orderId == null || orderId.isBlank()) {
            return null;
        }
        String apiPath = "/logistic/order/trace";
        Map<String, String> params = new HashMap<>();
        params.put("app_key", appKey.trim());
        params.put("access_token", accessToken.trim());
        params.put("order_id", orderId.trim());
        params.put("locale", "vi");
        params.put("timestamp", String.valueOf(System.currentTimeMillis()));
        params.put("sign_method", LazadaSignatureHelper.SIGN_METHOD_SHA256);

        String sign = LazadaSignatureHelper.calculateSignature(apiPath, params, appSecret);
        params.put("sign", sign);

        try {
            return executeGet(API_GATEWAY_VN + apiPath, params);
        } catch (Exception ex) {
            log.warn("Lỗi khi gọi /logistic/order/trace cho đơn {}: {}", orderId, ex.getMessage());
            return null;
        }
    }

    /**
     * Đóng gói đơn hàng trên sàn Lazada (/order/fulfill/pack).
     * Chuyển trạng thái đơn/sản phẩm từ pending sang packed và sinh package_id.
     */
    public JsonNode packOrder(String appKey, String appSecret, String accessToken, String orderId, List<String> orderItemIdList) {
        String apiPath = "/order/fulfill/pack";
        Map<String, String> params = new HashMap<>();
        params.put("app_key", appKey.trim());
        params.put("access_token", accessToken.trim());
        params.put("timestamp", String.valueOf(System.currentTimeMillis()));
        params.put("sign_method", LazadaSignatureHelper.SIGN_METHOD_SHA256);

        StringBuilder packOrderListJson = new StringBuilder();
        packOrderListJson.append("[{\"order_id\":").append(orderId.trim());
        if (orderItemIdList != null && !orderItemIdList.isEmpty()) {
            packOrderListJson.append(",\"order_item_list\":[")
                    .append(String.join(",", orderItemIdList))
                    .append("]");
        }
        packOrderListJson.append("}]");

        String packReqJson = "{\"pack_order_list\":" + packOrderListJson.toString()
                + ",\"delivery_type\":\"dropship\",\"shipping_allocate_type\":\"TFS\"}";
        params.put("packReq", packReqJson);

        String sign = LazadaSignatureHelper.calculateSignature(apiPath, params, appSecret);
        params.put("sign", sign);

        try {
            JsonNode res = executePostForm(API_GATEWAY_VN + apiPath, params);
            String code = res.path("code").asText("");
            if ("0".equals(code) || "".equals(code)) {
                return res;
            }
            log.warn("Gọi /order/fulfill/pack trả về code={}, message={}, fallback sang /order/pack",
                    code, res.path("message").asText(""));
        } catch (Exception ex) {
            log.warn("Ngoại lệ khi gọi /order/fulfill/pack: {}, fallback sang /order/pack", ex.getMessage());
        }

        // Fallback sang API legacy /order/pack
        String legacyPath = "/order/pack";
        Map<String, String> legacyParams = new HashMap<>();
        legacyParams.put("app_key", appKey.trim());
        legacyParams.put("access_token", accessToken.trim());
        legacyParams.put("delivery_type", "dropship");
        legacyParams.put("shipping_allocate_type", "TFS");
        if (orderItemIdList != null && !orderItemIdList.isEmpty()) {
            legacyParams.put("order_item_ids", "[" + String.join(",", orderItemIdList) + "]");
        }
        legacyParams.put("timestamp", String.valueOf(System.currentTimeMillis()));
        legacyParams.put("sign_method", LazadaSignatureHelper.SIGN_METHOD_SHA256);
        String legacySign = LazadaSignatureHelper.calculateSignature(legacyPath, legacyParams, appSecret);
        legacyParams.put("sign", legacySign);
        return executePostForm(API_GATEWAY_VN + legacyPath, legacyParams);
    }

    /**
     * Xác nhận sẵn sàng giao hàng trên sàn Lazada (/order/package/rts).
     * Chuẩn hóa tham số readyToShipReq, tự động fallback sang /order/rts nếu cần.
     * Chuyển trạng thái kiện hàng từ packed sang ready_to_ship.
     */
    public JsonNode readyToShip(String appKey, String appSecret, String accessToken, String packageId, List<String> orderItemIdList) {
        String apiPath = "/order/package/rts";
        Map<String, String> params = new HashMap<>();
        params.put("app_key", appKey.trim());
        params.put("access_token", accessToken.trim());
        params.put("timestamp", String.valueOf(System.currentTimeMillis()));
        params.put("sign_method", LazadaSignatureHelper.SIGN_METHOD_SHA256);

        if (packageId != null && !packageId.isBlank()) {
            params.put("readyToShipReq", "{\"packages\":[{\"package_id\":\"" + packageId.trim() + "\",\"delivery_type\":\"dropship\"}]}");
            params.put("packages", "[{\"package_id\":\"" + packageId.trim() + "\"}]");
        } else if (orderItemIdList != null && !orderItemIdList.isEmpty()) {
            params.put("readyToShipReq", "{\"order_item_ids\":[" + String.join(",", orderItemIdList) + "],\"delivery_type\":\"dropship\"}");
            params.put("order_item_ids", "[" + String.join(",", orderItemIdList) + "]");
        }

        String sign = LazadaSignatureHelper.calculateSignature(apiPath, params, appSecret);
        params.put("sign", sign);

        try {
            JsonNode res = executePostForm(API_GATEWAY_VN + apiPath, params);
            String code = res.path("code").asText("");
            if ("0".equals(code) || "".equals(code)) {
                return res;
            }
            log.warn("Gọi /order/package/rts trả về code={}, message={}, fallback sang /order/rts",
                    code, res.path("message").asText(""));
        } catch (Exception ex) {
            log.warn("Ngoại lệ khi gọi /order/package/rts: {}, fallback sang /order/rts", ex.getMessage());
        }

        // Fallback sang API legacy /order/rts
        String legacyPath = "/order/rts";
        Map<String, String> legacyParams = new HashMap<>();
        legacyParams.put("app_key", appKey.trim());
        legacyParams.put("access_token", accessToken.trim());
        legacyParams.put("delivery_type", "dropship");
        if (orderItemIdList != null && !orderItemIdList.isEmpty()) {
            legacyParams.put("order_item_ids", "[" + String.join(",", orderItemIdList) + "]");
        }
        legacyParams.put("timestamp", String.valueOf(System.currentTimeMillis()));
        legacyParams.put("sign_method", LazadaSignatureHelper.SIGN_METHOD_SHA256);
        String legacySign = LazadaSignatureHelper.calculateSignature(legacyPath, legacyParams, appSecret);
        legacyParams.put("sign", legacySign);
        return executePostForm(API_GATEWAY_VN + legacyPath, legacyParams);
    }

    /**
     * Hủy đơn hàng trên sàn Lazada qua cổng chính thức /order/reverse/cancel/create.
     */
    public JsonNode cancelOrder(String appKey, String appSecret, String accessToken, String orderId, List<String> orderItemIdList, String reasonId, String reasonDetail) {
        String apiPath = "/order/reverse/cancel/create";
        Map<String, String> params = new HashMap<>();
        params.put("app_key", appKey.trim());
        params.put("access_token", accessToken.trim());
        params.put("timestamp", String.valueOf(System.currentTimeMillis()));
        params.put("sign_method", LazadaSignatureHelper.SIGN_METHOD_SHA256);
        params.put("order_id", orderId.trim());
        if (orderItemIdList != null && !orderItemIdList.isEmpty()) {
            params.put("order_item_id_list", "[\"" + String.join("\",\"", orderItemIdList) + "\"]");
        }
        params.put("reason_id", reasonId != null && !reasonId.isBlank() ? reasonId : "15");

        String sign = LazadaSignatureHelper.calculateSignature(apiPath, params, appSecret);
        params.put("sign", sign);

        try {
            JsonNode res = executePostForm(API_GATEWAY_VN + apiPath, params);
            String code = res.path("code").asText("");
            if ("0".equals(code) || "".equals(code)) {
                return res;
            }
            // Thử kiểm tra lý do hủy hợp lệ nếu Lazada yêu cầu validate
            String msg = res.path("message").asText(res.path("sub_message").asText(""));
            if (msg.toLowerCase().contains("reason") || msg.toLowerCase().contains("validate")) {
                JsonNode validRes = validateReverseCancel(appKey, appSecret, accessToken, orderId, orderItemIdList);
                JsonNode reasons = validRes.path("data").path("reasons");
                if (reasons.isArray() && !reasons.isEmpty()) {
                    String firstReasonId = reasons.get(0).path("reason_id").asText("");
                    if (!firstReasonId.isBlank()) {
                        params.put("reason_id", firstReasonId);
                        params.remove("sign");
                        params.put("sign", LazadaSignatureHelper.calculateSignature(apiPath, params, appSecret));
                        return executePostForm(API_GATEWAY_VN + apiPath, params);
                    }
                }
            }
            return res;
        } catch (Exception ex) {
            String legacyPath = "/order/cancel";
            params.remove("sign");
            if (orderItemIdList != null && !orderItemIdList.isEmpty()) {
                params.put("order_item_id_list", "[" + String.join(",", orderItemIdList) + "]");
            }
            if (reasonDetail != null && !reasonDetail.isBlank()) {
                params.put("reason_detail", reasonDetail);
            }
            String legacySign = LazadaSignatureHelper.calculateSignature(legacyPath, params, appSecret);
            params.put("sign", legacySign);
            try {
                return executePostForm(API_GATEWAY_VN + legacyPath, params);
            } catch (Exception fallbackEx) {
                log.error("Lỗi khi hủy đơn Lazada: {}", ex.getMessage());
                throw new LoiTrangThaiException(ThongDiep.of("kenhBan.khongTheGuiHuyDonLazada", ex.getMessage()), ex);
            }
        }
    }

    public JsonNode validateReverseCancel(String appKey, String appSecret, String accessToken, String orderId, List<String> orderItemIdList) {
        String apiPath = "/order/reverse/cancel/validate";
        Map<String, String> params = new HashMap<>();
        params.put("app_key", appKey.trim());
        params.put("access_token", accessToken.trim());
        params.put("timestamp", String.valueOf(System.currentTimeMillis()));
        params.put("sign_method", LazadaSignatureHelper.SIGN_METHOD_SHA256);
        params.put("order_id", orderId.trim());
        if (orderItemIdList != null && !orderItemIdList.isEmpty()) {
            params.put("order_item_id_list", "[\"" + String.join("\",\"", orderItemIdList) + "\"]");
        }
        String sign = LazadaSignatureHelper.calculateSignature(apiPath, params, appSecret);
        params.put("sign", sign);
        try {
            return executePostForm(API_GATEWAY_VN + apiPath, params);
        } catch (Exception e) {
            log.warn("Validate cancel order Lazada thất bại: {}", e.getMessage());
            return objectMapper.createObjectNode();
        }
    }

    /**
     * Lấy tài liệu vận đơn (AWB / Shipping Label) từ Lazada Open Platform.
     * Tự động kiểm tra và pack đơn nếu đơn còn ở trạng thái pending/unpacked.
     * Thử endpoint mới /order/package/document/get trước, fallback sang /order/document/get.
     * @param appKey App Key của ứng dụng Lazada
     * @param appSecret App Secret của ứng dụng Lazada
     * @param accessToken Access Token của gian hàng
     * @param orderId Mã đơn hàng trên sàn Lazada
     * @return JsonNode chứa data.document (file base64 và mime_type: text/html hoặc application/pdf)
     */
    public JsonNode getShippingLabel(String appKey, String appSecret, String accessToken, String orderId) {
        JsonNode itemsRes = getOrderItems(appKey, appSecret, accessToken, orderId);
        String code = itemsRes.path("code").asText("0");
        if (!"0".equals(code) && !"".equals(code)) {
            return itemsRes;
        }

        JsonNode items = itemsRes.path("data");
        List<String> itemIds = new ArrayList<>();
        String packageId = null;
        boolean needPack = false;
        if (items.isArray()) {
            for (JsonNode it : items) {
                String itId = it.path("order_item_id").asText("").trim();
                if (!itId.isBlank()) {
                    itemIds.add(itId);
                }
                String pkg = it.path("package_id").asText("").trim();
                if (!pkg.isBlank() && packageId == null) {
                    packageId = pkg;
                }
                String status = it.path("status").asText("").trim().toLowerCase();
                if ("pending".equals(status) || "unpacked".equals(status)) {
                    needPack = true;
                }
            }
        }

        if (itemIds.isEmpty()) {
            throw new LoiThamSoException(ThongDiep.of("kenhBan.khongTimThaySanPhamDonLazada", orderId));
        }

        if (needPack || packageId == null || packageId.isBlank()) {
            try {
                JsonNode packRes = packOrder(appKey, appSecret, accessToken, orderId, itemIds);
                if (packRes != null) {
                    JsonNode packData = packRes.path("data");
                    if (packData.path("order_item_list").isArray()) {
                        for (JsonNode oi : packData.path("order_item_list")) {
                            String pkg = oi.path("package_id").asText("").trim();
                            if (!pkg.isBlank()) {
                                packageId = pkg;
                                break;
                            }
                        }
                    }
                    if (packageId == null && packData.path("pack_order_list").isArray()) {
                        for (JsonNode po : packData.path("pack_order_list")) {
                            String pkg = po.path("package_id").asText("").trim();
                            if (!pkg.isBlank()) {
                                packageId = pkg;
                                break;
                            }
                        }
                    }
                }
            } catch (Exception e) {
                log.warn("Tự động pack đơn Lazada {} trước khi in vận đơn: {}", orderId, e.getMessage());
            }
        }

        // Thử API PrintAWB mới (/order/package/document/get) chuẩn theo Lazada Open Platform
        if (packageId != null && !packageId.isBlank()) {
            try {
                String modernPath = "/order/package/document/get";
                Map<String, String> modernParams = new HashMap<>();
                modernParams.put("app_key", appKey.trim());
                modernParams.put("access_token", accessToken.trim());
                modernParams.put("doc_type", "PDF");
                modernParams.put("packages", "[{\"package_id\":\"" + packageId + "\"}]");
                modernParams.put("print_item_list", "true");
                modernParams.put("timestamp", String.valueOf(System.currentTimeMillis()));
                modernParams.put("sign_method", LazadaSignatureHelper.SIGN_METHOD_SHA256);

                String modernSign = LazadaSignatureHelper.calculateSignature(modernPath, modernParams, appSecret);
                modernParams.put("sign", modernSign);

                JsonNode modernRes = executeGet(API_GATEWAY_VN + modernPath, modernParams);
                String modernCode = modernRes.path("code").asText("0");
                if ("0".equals(modernCode) || "".equals(modernCode)) {
                    if (modernRes.path("data").path("document").has("file")) {
                        return modernRes;
                    }
                    if (modernRes.path("data").path("packages").isArray() && !modernRes.path("data").path("packages").isEmpty()) {
                        JsonNode firstPkg = modernRes.path("data").path("packages").get(0);
                        if (firstPkg.path("document").has("file")) {
                            return firstPkg;
                        }
                    }
                }
            } catch (Exception ex) {
                log.warn("Gọi /order/package/document/get gặp lỗi, chuyển sang fallback: {}", ex.getMessage());
            }
        }

        String orderItemIdsJson = "[" + String.join(",", itemIds) + "]";

        // Fallback sang API legacy /order/document/get
        String apiPath = "/order/document/get";
        Map<String, String> params = new HashMap<>();
        params.put("app_key", appKey.trim());
        params.put("access_token", accessToken.trim());
        params.put("doc_type", "shippingLabel");
        params.put("order_item_ids", orderItemIdsJson);
        params.put("timestamp", String.valueOf(System.currentTimeMillis()));
        params.put("sign_method", LazadaSignatureHelper.SIGN_METHOD_SHA256);

        String sign = LazadaSignatureHelper.calculateSignature(apiPath, params, appSecret);
        params.put("sign", sign);

        return executeGet(API_GATEWAY_VN + apiPath, params);
    }

    /**
     * Lấy danh sách sản phẩm từ Lazada Open Platform (/products/get).
     * @param filter "all" hoặc "live"
     * @param limit Số sản phẩm mỗi trang (tối đa 50)
     * @param offset Vị trí bắt đầu
     */
    public JsonNode getProducts(String appKey, String appSecret, String accessToken, String filter, Integer limit, Integer offset) {
        String apiPath = "/products/get";
        Map<String, String> params = new HashMap<>();
        params.put("app_key", appKey.trim());
        params.put("access_token", accessToken.trim());
        params.put("timestamp", String.valueOf(System.currentTimeMillis()));
        params.put("sign_method", LazadaSignatureHelper.SIGN_METHOD_SHA256);
        params.put("filter", (filter != null && !filter.isBlank()) ? filter.trim() : "all");
        params.put("limit", String.valueOf(limit != null ? limit : 50));
        params.put("offset", String.valueOf(offset != null ? offset : 0));

        String sign = LazadaSignatureHelper.calculateSignature(apiPath, params, appSecret);
        params.put("sign", sign);

        return executeGet(API_GATEWAY_VN + apiPath, params);
    }

    /**
     * Tra cứu trực tiếp danh sách sản phẩm từ Lazada bằng danh sách SellerSku (/products/get).
     * @param sellerSkus Danh sách Seller SKU cần tra cứu
     */
    public JsonNode getProductsBySellerSkus(String appKey, String appSecret, String accessToken, List<String> sellerSkus) {
        String apiPath = "/products/get";
        Map<String, String> params = new HashMap<>();
        params.put("app_key", appKey.trim());
        params.put("access_token", accessToken.trim());
        params.put("timestamp", String.valueOf(System.currentTimeMillis()));
        params.put("sign_method", LazadaSignatureHelper.SIGN_METHOD_SHA256);
        params.put("filter", "all");
        try {
            params.put("sku_seller_list", objectMapper.writeValueAsString(sellerSkus));
        } catch (Exception e) {
            params.put("sku_seller_list", "[]");
        }

        String sign = LazadaSignatureHelper.calculateSignature(apiPath, params, appSecret);
        params.put("sign", sign);

        return executeGet(API_GATEWAY_VN + apiPath, params);
    }

    /**
     * Đọc trạng thái kiểm duyệt QC của danh sách SellerSku trên Lazada (/product/qc/status/get, tối đa 100 SKU).
     */
    public JsonNode getProductQcStatus(String appKey, String appSecret, String accessToken, List<String> sellerSkus) {
        if (appKey == null || appKey.isBlank() || appSecret == null || appSecret.isBlank()) {
            throw new LoiThamSoException(ThongDiep.of("kenhBan.cauHinhAppKeyLazada"));
        }
        if (accessToken == null || accessToken.isBlank()) {
            throw new LoiThamSoException(ThongDiep.of("kenhBan.chuaCoAccessTokenLazada"));
        }
        List<String> validSkus = sellerSkus == null ? List.of()
                : sellerSkus.stream().filter(s -> s != null && !s.isBlank()).map(String::trim).limit(100).toList();
        if (validSkus.isEmpty()) {
            return objectMapper.createObjectNode().put("code", "0").set("data", objectMapper.createArrayNode());
        }
        String apiPath = "/product/qc/status/get";
        Map<String, String> params = new HashMap<>();
        params.put("app_key", appKey.trim());
        params.put("access_token", accessToken.trim());
        params.put("timestamp", String.valueOf(System.currentTimeMillis()));
        params.put("sign_method", LazadaSignatureHelper.SIGN_METHOD_SHA256);
        try {
            params.put("seller_skus", objectMapper.writeValueAsString(validSkus));
        } catch (Exception e) {
            params.put("seller_skus", "[]");
        }
        String sign = LazadaSignatureHelper.calculateSignature(apiPath, params, appSecret);
        params.put("sign", sign);
        return executeGet(API_GATEWAY_VN + apiPath, params);
    }

    /**
     * Lấy danh sách kho hàng của gian hàng từ Lazada Open Platform (/rc/warehouse/get).
     */
    public JsonNode getWarehouses(String appKey, String appSecret, String accessToken) {
        if (appKey == null || appKey.isBlank() || appSecret == null || appSecret.isBlank()) {
            throw new LoiThamSoException(ThongDiep.of("kenhBan.cauHinhAppKeyLazada"));
        }
        if (accessToken == null || accessToken.isBlank()) {
            throw new LoiThamSoException(ThongDiep.of("kenhBan.chuaCoAccessTokenLazada"));
        }
        String apiPath = "/rc/warehouse/get";
        Map<String, String> params = new HashMap<>();
        params.put("app_key", appKey.trim());
        params.put("access_token", accessToken.trim());
        params.put("timestamp", String.valueOf(System.currentTimeMillis()));
        params.put("sign_method", LazadaSignatureHelper.SIGN_METHOD_SHA256);

        String sign = LazadaSignatureHelper.calculateSignature(apiPath, params, appSecret);
        params.put("sign", sign);

        return executeGet(API_GATEWAY_VN + apiPath, params);
    }

    /**
     * Cập nhật số lượng tồn kho đa kho lên Lazada (/product/stock/sellable/update).
     * Hỗ trợ phần tử MultiWarehouseInventories / WarehouseCode / SellableQuantity cho từng SKU (tối đa 20 SKU/lần).
     */
    public JsonNode updateSellableQuantity(String appKey, String appSecret, String accessToken, String payload) {
        if (appKey == null || appKey.isBlank() || appSecret == null || appSecret.isBlank()) {
            throw new LoiThamSoException(ThongDiep.of("kenhBan.cauHinhAppKeyLazada"));
        }
        if (accessToken == null || accessToken.isBlank()) {
            throw new LoiThamSoException(ThongDiep.of("kenhBan.chuaCoAccessTokenLazada"));
        }
        String apiPath = "/product/stock/sellable/update";
        Map<String, String> params = new HashMap<>();
        params.put("app_key", appKey.trim());
        params.put("access_token", accessToken.trim());
        params.put("payload", payload);
        params.put("timestamp", String.valueOf(System.currentTimeMillis()));
        params.put("sign_method", LazadaSignatureHelper.SIGN_METHOD_SHA256);

        String sign = LazadaSignatureHelper.calculateSignature(apiPath, params, appSecret);
        params.put("sign", sign);

        return executePostForm(API_GATEWAY_VN + apiPath, params);
    }

    /**
     * Cập nhật số lượng tồn kho lên Lazada (/product/price_quantity/update).
     * @param payload Chuỗi XML theo chuẩn Lazada:
     *                &lt;Request&gt;&lt;Product&gt;&lt;Skus&gt;&lt;Sku&gt;&lt;SellerSku&gt;...&lt;/SellerSku&gt;&lt;Quantity&gt;...&lt;/Quantity&gt;&lt;/Sku&gt;&lt;/Skus&gt;&lt;/Product&gt;&lt;/Request&gt;
     */
    public JsonNode updatePriceQuantity(String appKey, String appSecret, String accessToken, String payload) {
        String apiPath = "/product/price_quantity/update";
        Map<String, String> params = new HashMap<>();
        params.put("app_key", appKey.trim());
        params.put("access_token", accessToken.trim());
        params.put("payload", payload);
        params.put("timestamp", String.valueOf(System.currentTimeMillis()));
        params.put("sign_method", LazadaSignatureHelper.SIGN_METHOD_SHA256);

        String sign = LazadaSignatureHelper.calculateSignature(apiPath, params, appSecret);
        params.put("sign", sign);

        return executePostForm(API_GATEWAY_VN + apiPath, params);
    }

    /**
     * Tạo mới sản phẩm trên Lazada Open Platform (/product/create).
     * @param payload Chuỗi XML theo chuẩn LazOP:
     *                &lt;Request&gt;&lt;Product&gt;&lt;PrimaryCategory&gt;...&lt;/PrimaryCategory&gt;&lt;Attributes&gt;...&lt;/Attributes&gt;&lt;Skus&gt;...&lt;/Skus&gt;&lt;/Product&gt;&lt;/Request&gt;
     */
    public JsonNode createProduct(String appKey, String appSecret, String accessToken, String payload) {
        String apiPath = "/product/create";
        Map<String, String> params = new HashMap<>();
        params.put("app_key", appKey.trim());
        params.put("access_token", accessToken.trim());
        params.put("payload", payload);
        params.put("timestamp", String.valueOf(System.currentTimeMillis()));
        params.put("sign_method", LazadaSignatureHelper.SIGN_METHOD_SHA256);

        String sign = LazadaSignatureHelper.calculateSignature(apiPath, params, appSecret);
        params.put("sign", sign);

        return executePostForm(API_GATEWAY_VN + apiPath, params);
    }

    /**
     * Cập nhật thông tin và hình ảnh sản phẩm trên Lazada Open Platform (/product/update).
     * @param payload Chuỗi XML theo chuẩn LazOP:
     *                &lt;Request&gt;&lt;Product&gt;&lt;ItemId&gt;...&lt;/ItemId&gt;&lt;Images&gt;...&lt;/Images&gt;&lt;Skus&gt;...&lt;/Skus&gt;&lt;/Product&gt;&lt;/Request&gt;
     */
    public JsonNode updateProduct(String appKey, String appSecret, String accessToken, String payload) {
        String apiPath = "/product/update";
        Map<String, String> params = new HashMap<>();
        params.put("app_key", appKey.trim());
        params.put("access_token", accessToken.trim());
        params.put("payload", payload);
        params.put("timestamp", String.valueOf(System.currentTimeMillis()));
        params.put("sign_method", LazadaSignatureHelper.SIGN_METHOD_SHA256);

        String sign = LazadaSignatureHelper.calculateSignature(apiPath, params, appSecret);
        params.put("sign", sign);

        return executePostForm(API_GATEWAY_VN + apiPath, params);
    }

    /**
     * Lấy danh sách danh mục gợi ý dựa theo tên sản phẩm (/product/category/suggestion/get).
     */
    public JsonNode getCategorySuggestion(String appKey, String appSecret, String accessToken, String productName) {
        String apiPath = "/product/category/suggestion/get";
        Map<String, String> params = new HashMap<>();
        params.put("app_key", appKey.trim());
        params.put("access_token", accessToken.trim());
        params.put("product_name", productName.trim());
        params.put("timestamp", String.valueOf(System.currentTimeMillis()));
        params.put("sign_method", LazadaSignatureHelper.SIGN_METHOD_SHA256);

        String sign = LazadaSignatureHelper.calculateSignature(apiPath, params, appSecret);
        params.put("sign", sign);

        return executeGet(API_GATEWAY_VN + apiPath, params);
    }

    /**
     * Lấy toàn bộ cây danh mục sản phẩm từ Lazada (/category/tree/get).
     */
    public JsonNode getCategoryTree(String appKey, String appSecret, String accessToken, String languageCode) {
        String apiPath = "/category/tree/get";
        Map<String, String> params = new HashMap<>();
        params.put("app_key", appKey.trim());
        params.put("access_token", accessToken.trim());
        params.put("timestamp", String.valueOf(System.currentTimeMillis()));
        params.put("sign_method", LazadaSignatureHelper.SIGN_METHOD_SHA256);
        if (languageCode != null && !languageCode.isBlank()) {
            params.put("language_code", languageCode.trim());
        }

        String sign = LazadaSignatureHelper.calculateSignature(apiPath, params, appSecret);
        params.put("sign", sign);

        return executeGet(API_GATEWAY_VN + apiPath, params);
    }

    /**
     * Lấy danh sách thuộc tính của danh mục sản phẩm (/category/attributes/get).
     */
    public JsonNode getCategoryAttributes(String appKey, String appSecret, String accessToken, long categoryId, String languageCode) {
        String apiPath = "/category/attributes/get";
        Map<String, String> params = new HashMap<>();
        params.put("app_key", appKey.trim());
        params.put("access_token", accessToken.trim());
        params.put("primary_category_id", String.valueOf(categoryId));
        params.put("timestamp", String.valueOf(System.currentTimeMillis()));
        params.put("sign_method", LazadaSignatureHelper.SIGN_METHOD_SHA256);
        if (languageCode != null && !languageCode.isBlank()) {
            params.put("language_code", languageCode.trim());
        }

        String sign = LazadaSignatureHelper.calculateSignature(apiPath, params, appSecret);
        params.put("sign", sign);

        return executeGet(API_GATEWAY_VN + apiPath, params);
    }

    /**
     * Upload ảnh nhị phân lên CDN Lazada (/image/upload) để nhận URL .slatic.net.
     */
    public JsonNode uploadImage(String appKey, String appSecret, String accessToken, byte[] imageBytes, String fileName) {
        String apiPath = "/image/upload";
        Map<String, String> queryParams = new HashMap<>();
        queryParams.put("app_key", appKey.trim());
        queryParams.put("access_token", accessToken.trim());
        queryParams.put("timestamp", String.valueOf(System.currentTimeMillis()));
        queryParams.put("sign_method", LazadaSignatureHelper.SIGN_METHOD_SHA256);

        // Tham số binary byte[] loại trừ khỏi chuỗi tính chữ ký số theo tài liệu LazOP
        String sign = LazadaSignatureHelper.calculateSignature(apiPath, queryParams, appSecret);
        queryParams.put("sign", sign);

        StringBuilder urlBuilder = new StringBuilder(API_GATEWAY_VN).append(apiPath).append("?");
        boolean first = true;
        for (Map.Entry<String, String> entry : queryParams.entrySet()) {
            if (!first) {
                urlBuilder.append("&");
            }
            urlBuilder.append(URLEncoder.encode(entry.getKey(), StandardCharsets.UTF_8))
                    .append("=")
                    .append(URLEncoder.encode(entry.getValue(), StandardCharsets.UTF_8));
            first = false;
        }

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);

        MultiValueMap<String, Object> form = new LinkedMultiValueMap<>();
        ByteArrayResource resource = new ByteArrayResource(imageBytes) {
            @Override
            public String getFilename() {
                return (fileName != null && !fileName.isBlank()) ? fileName : "product_image.jpg";
            }
        };
        form.add("image", resource);

        HttpEntity<MultiValueMap<String, Object>> requestEntity = new HttpEntity<>(form, headers);
        try {
            ResponseEntity<String> response = restTemplate.postForEntity(urlBuilder.toString(), requestEntity, String.class);
            return objectMapper.readTree(response.getBody());
        } catch (HttpStatusCodeException e) {
            log.error("Lazada uploadImage HTTP Error: status={}, body={}", e.getStatusCode(), e.getResponseBodyAsString());
            try {
                return objectMapper.readTree(e.getResponseBodyAsString());
            } catch (Exception parseEx) {
                throw new LoiTrangThaiException(ThongDiep.of("kenhBan.loiGoiLazadaUploadImage", e.getStatusCode()), e);
            }
        } catch (Exception e) {
            log.error("Lỗi khi upload ảnh sang Lazada: {}", e.getMessage());
            throw new LoiTrangThaiException(ThongDiep.of("kenhBan.khongTheUploadAnhLazada", e.getMessage()), e);
        }
    }

    private JsonNode executeGet(String url, Map<String, String> params) {
        StringBuilder urlBuilder = new StringBuilder(url);
        if (params != null && !params.isEmpty()) {
            urlBuilder.append("?");
            boolean first = true;
            for (Map.Entry<String, String> entry : params.entrySet()) {
                if (!first) {
                    urlBuilder.append("&");
                }
                urlBuilder.append(URLEncoder.encode(entry.getKey(), StandardCharsets.UTF_8))
                        .append("=")
                        .append(URLEncoder.encode(entry.getValue(), StandardCharsets.UTF_8));
                first = false;
            }
        }

        try {
            java.net.URI uri = java.net.URI.create(urlBuilder.toString());
            ResponseEntity<String> response = restTemplate.getForEntity(uri, String.class);
            return objectMapper.readTree(response.getBody());
        } catch (HttpStatusCodeException e) {
            log.error("Lazada API HTTP Error: status={}, body={}", e.getStatusCode(), e.getResponseBodyAsString());
            try {
                return objectMapper.readTree(e.getResponseBodyAsString());
            } catch (Exception parseEx) {
                throw new LoiTrangThaiException(ThongDiep.of("kenhBan.loiGoiLazadaApi", e.getStatusCode()), e);
            }
        } catch (Exception e) {
            log.error("Lỗi khi gửi yêu cầu tới Lazada API: {}", e.getMessage());
            throw new LoiTrangThaiException(ThongDiep.of("kenhBan.khongTheKetNoiLazada", e.getMessage()), e);
        }
    }

    private JsonNode executePostForm(String url, Map<String, String> params) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);

        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        if (params != null) {
            for (Map.Entry<String, String> entry : params.entrySet()) {
                form.add(entry.getKey(), entry.getValue());
            }
        }

        HttpEntity<MultiValueMap<String, String>> requestEntity = new HttpEntity<>(form, headers);
        try {
            ResponseEntity<String> response = restTemplate.postForEntity(url, requestEntity, String.class);
            return objectMapper.readTree(response.getBody());
        } catch (HttpStatusCodeException e) {
            log.error("Lazada API POST HTTP Error: status={}, body={}", e.getStatusCode(), e.getResponseBodyAsString());
            try {
                return objectMapper.readTree(e.getResponseBodyAsString());
            } catch (Exception parseEx) {
                throw new LoiTrangThaiException(ThongDiep.of("kenhBan.loiGoiLazadaApiPost", e.getStatusCode()), e);
            }
        } catch (Exception e) {
            log.error("Lỗi khi gửi yêu cầu POST tới Lazada: {}", e.getMessage());
            throw new LoiTrangThaiException(ThongDiep.of("kenhBan.khongTheGuiDuLieuLazada", e.getMessage()), e);
        }
    }
}

