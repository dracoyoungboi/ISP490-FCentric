package com.dev.backend.controller;

import com.dev.backend.i18n.DichCauDaLuu;
import com.dev.backend.i18n.ThongDiep;
import com.fasterxml.jackson.databind.JsonNode;
import com.dev.backend.entities.KenhBanHang;

import com.dev.backend.constant.variables.IRoleType;
import com.dev.backend.customizeanotation.RequireAuth;
import com.dev.backend.dto.request.CapNhatLienKetRequest;
import com.dev.backend.dto.request.CapNhatTrangThaiLienKetHangLoatRequest;
import com.dev.backend.dto.request.CapNhatTuSanRequest;
import com.dev.backend.dto.request.DayChonLienKetRequest;
import com.dev.backend.dto.request.DayTonKenhRequest;
import com.dev.backend.dto.request.NhapSanPhamTuSanRequest;
import com.dev.backend.dto.request.XoaLienKetHangLoatRequest;
import com.dev.backend.dto.request.KenhBanHangCaiDatRequest;
import com.dev.backend.dto.request.KenhCauHinhDongBoRequest;
import com.dev.backend.dto.request.LayDonHangKenhRequest;
import com.dev.backend.dto.request.ShopifyConfigUpdating;
import com.dev.backend.dto.request.LazadaConfigUpdating;
import com.dev.backend.dto.request.LazadaOAuthCallbackRequest;
import com.dev.backend.dto.request.TikTokConfigUpdating;
import com.dev.backend.dto.request.TikTokOAuthCallbackRequest;
import com.dev.backend.dto.response.entities.TikTokConfigResponse;
import com.dev.backend.dto.request.LazadaTestConnectionRequest;
import com.dev.backend.dto.response.customize.LazadaTestConnectionResponse;
import com.dev.backend.dto.response.entities.LazadaConfigResponse;
import com.dev.backend.dto.request.ShopifyTestConnectionRequest;
import com.dev.backend.dto.response.ResponseData;
import com.dev.backend.dto.response.customize.*;
import com.dev.backend.dto.response.entities.LienKetSanPhamDto;
import com.dev.backend.dto.response.entities.ShopifyConfigResponse;
import com.dev.backend.services.KenhBanHangDongBoService;
import com.dev.backend.services.KenhBanHangService;
import com.dev.backend.services.impl.entities.DongBoNgayService;
import com.dev.backend.services.impl.entities.KenhBanHangNhapSanPhamService;
import com.dev.backend.services.impl.entities.KenhCauHinhDongBoService;
import com.dev.backend.services.impl.entities.KenhThongKeDonService;
import com.dev.backend.services.impl.entities.NgatKetNoiKenhService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;

import java.util.List;
import java.util.Map;
import com.dev.backend.exception.customize.LoiCoMaException;
import com.dev.backend.exception.customize.MaLoi;
import com.dev.backend.workers.OmnichannelOrderSyncJob;
import lombok.extern.slf4j.Slf4j;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * Controller trung tâm của Phân hệ Kênh bán hàng Đa sàn (Màn 3 -> Màn 9: Shopify, Lazada, TikTok Shop, Shopee).
 * Nhóm API chính:
 * 1. Kết nối / OAuth2 & Làm mới khóa (`/{maKenh}/ket-noi`, `/uy-quyen`, `/uy-quyen/hoan-tat`, `/refresh-token`, `DELETE /ket-noi`).
 * 2. Cấu hình đồng bộ & Ánh xạ kho (`/{maKenh}/cau-hinh-dong-bo`, `/{maKenh}/kho-san`, `/{maKenh}/kho-mapping`).
 * 3. Sản phẩm liên kết & Tồn kho (`/{maKenh}/tai-san-pham`, `/tu-dong-lien-ket`, `/lien-ket/theo-san-pham`, `/day-ton`, `/thu-lai`).
 * 4. Đơn hàng sàn, Thống kê & Đồng bộ ngay chạy nền (`/{maKenh}/lay-don`, `/thong-ke-don`, `/dong-bo-ngay`).
 */
@RestController
@RequestMapping("/api/v1/kenh-ban-hang")
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
@Slf4j
public class KenhBanHangController {

    KenhBanHangService kenhBanHangService;
    KenhBanHangDongBoService kenhBanHangDongBoService;
    KenhBanHangNhapSanPhamService kenhBanHangNhapSanPhamService;
    KenhCauHinhDongBoService kenhCauHinhDongBoService;
    KenhThongKeDonService kenhThongKeDonService;
    DongBoNgayService dongBoNgayService;
    NgatKetNoiKenhService ngatKetNoiKenhService;
    com.dev.backend.repository.KenhBanHangRepository kenhBanHangRepository;
    com.dev.backend.repository.BienTheSanPhamRepository bienTheSanPhamRepository;
    com.dev.backend.workers.OmnichannelOrderSyncJob omnichannelOrderSyncJob;

    @GetMapping
    @RequireAuth(
            roles = {
                    IRoleType.quan_tri_vien,
                    IRoleType.nhan_vien_ban_hang,
                    IRoleType.quan_ly_kho,
                    IRoleType.nhan_vien_kho
            },
            rolesLogic = RequireAuth.LogicType.OR
    )
    @Operation(summary = "Danh sách các kênh bán hàng đã kết nối để hiển thị trên thanh điều hướng")
    public ResponseEntity<ResponseData<List<ShopifyConfigResponse>>> getDanhSachKetNoi() {
        List<ShopifyConfigResponse> ds = new java.util.ArrayList<>();
        for (String ma : List.of("SHOPIFY", "LAZADA", "TIKTOK", "SHOPEE_OFFICIAL")) {
            try {
                ShopifyConfigResponse cfg = kenhBanHangService.getKetNoi(ma);
                if (cfg != null && cfg.getTrangThaiKetNoi() != null
                        && !"chua_ket_noi".equalsIgnoreCase(cfg.getTrangThaiKetNoi())) {
                    ds.add(cfg);
                }
            } catch (Exception ex) {
                log.debug("[KenhBanHangController] Bỏ qua kênh {} khi lấy danh sách kết nối: {}", ma, ex.getMessage());
            }
        }
        return ResponseEntity.ok(
                ResponseData.<List<ShopifyConfigResponse>>builder()
                        .status(HttpStatus.OK.value())
                        .data(ds)
                        .message("Success")
                        .build()
        );
    }

    @GetMapping("/shopify")
    @RequireAuth(roles = {IRoleType.quan_tri_vien})
    @Operation(summary = "Lấy thông tin cấu hình kênh bán Shopify (Token đã mask an toàn)")
    public ResponseEntity<ResponseData<ShopifyConfigResponse>> getShopifyConfig() {
        return ResponseEntity.ok(
                ResponseData.<ShopifyConfigResponse>builder()
                        .status(HttpStatus.OK.value())
                        .data(kenhBanHangService.getShopifyConfig())
                        .message(ThongDiep.dich("kenhBan.layCauHinhShopifyThanhCong"))
                        .build()
        );
    }

    @PutMapping("/shopify")
    @RequireAuth(roles = {IRoleType.quan_tri_vien})
    @Operation(summary = "Cập nhật cấu hình kênh bán Shopify (Mã hóa AES-256-GCM token trước khi lưu DB)")
    public ResponseEntity<ResponseData<ShopifyConfigResponse>> updateShopifyConfig(
            @Valid @RequestBody ShopifyConfigUpdating request) {
        return ResponseEntity.ok(
                ResponseData.<ShopifyConfigResponse>builder()
                        .status(HttpStatus.OK.value())
                        .data(kenhBanHangService.updateShopifyConfig(request))
                        .message(ThongDiep.dich("kenhBan.capNhatCauHinhShopifyThanhCong"))
                        .build()
        );
    }

    @PostMapping("/shopify/test-connection")
    @RequireAuth(roles = {IRoleType.quan_tri_vien})
    @Operation(summary = "Kiểm tra kết nối tới Shopify Admin API với token")
    public ResponseEntity<ResponseData<ShopifyTestConnectionResponse>> testShopifyConnection(
            @RequestBody ShopifyTestConnectionRequest request) {
        ShopifyTestConnectionResponse res = kenhBanHangService.testShopifyConnection(request);
        return ResponseEntity.ok(
                ResponseData.<ShopifyTestConnectionResponse>builder()
                        .status(HttpStatus.OK.value())
                        .data(res)
                        .message(res.isConnected() ? ThongDiep.dich("kenhBan.ketNoiSanThanhCong", "Shopify") : ThongDiep.dich("kenhBan.kiemTraKetNoiThatBai"))
                        .build()
        );
    }

    @PostMapping("/shopify/refresh-token")
    @RequireAuth(roles = {IRoleType.quan_tri_vien})
    @Operation(summary = "Chủ động làm mới Access Token OAuth 2.0 của Shopify bằng Refresh Token; không được thì 424 LAM_MOI_KHOA_LOI")
    public ResponseEntity<ResponseData<ShopifyConfigResponse>> refreshShopifyOAuthToken() {
        return ResponseEntity.ok(
                ResponseData.<ShopifyConfigResponse>builder()
                        .status(HttpStatus.OK.value())
                        .data(kenhBanHangService.lamMoiKhoaShopify())
                        .message(ThongDiep.dich("kenhBan.lamMoiAccessTokenOAuthThanhCong"))
                        .build()
        );
    }

    // Màn 3/4/5/6/7/9 (GET mở trang mọi màn kênh bán hàng): trả trạng thái kết nối & domain/shopName đã che khóa (không lộ secret)
    @GetMapping("/{maKenh}/ket-noi")
    @RequireAuth(roles = {IRoleType.quan_tri_vien})
    @Operation(summary = "Kết nối của kênh: Shopify như GET /shopify (có trangThaiKetNoi); Lazada, TikTok Shop luôn chưa kết nối")
    public ResponseEntity<ResponseData<ShopifyConfigResponse>> getKetNoi(@PathVariable String maKenh) {
        return ResponseEntity.ok(
                ResponseData.<ShopifyConfigResponse>builder()
                        .status(HttpStatus.OK.value())
                        .data(kenhBanHangService.getKetNoi(maKenh))
                        .message(ThongDiep.dich("kenhBan.layKetNoiKenhThanhCong"))
                        .build()
        );
    }

    // Màn 4 & 6 (Bước Kết nối bằng khóa): lưu App Key/Secret (OAuth2) hoặc Access Token (Shopify), mã hóa AES-256-GCM xuống `kenh_ban_hang`
    @PutMapping("/{maKenh}/ket-noi/khoa")
    @RequireAuth(roles = {IRoleType.quan_tri_vien})
    @Operation(summary = "Lưu khóa kết nối (Shopify hoặc sàn ủy quyền như Lazada)")
    public ResponseEntity<ResponseData<ShopifyConfigResponse>> luuKhoaKetNoi(
            @PathVariable String maKenh,
            @RequestBody ShopifyConfigUpdating request) {
        String ma = maKenh != null ? maKenh.trim().toUpperCase() : "";
        if ("SHOPIFY".equals(ma)) {
            kenhBanHangService.kiemTraSanShopify(maKenh);
            return ResponseEntity.ok(
                    ResponseData.<ShopifyConfigResponse>builder()
                            .status(HttpStatus.OK.value())
                            .data(kenhBanHangService.updateShopifyConfig(request))
                            .message(ThongDiep.dich("kenhBan.capNhatCauHinhShopifyThanhCong"))
                            .build()
            );
        }
        if ("LAZADA".equals(ma)) {
            LazadaConfigUpdating lazadaReq = LazadaConfigUpdating.builder()
                    .appKey(request.getAppKey() != null ? request.getAppKey() : request.getClientId())
                    .appSecret(request.getAppSecret() != null ? request.getAppSecret() : request.getApiSecret())
                    .trangThai(request.getTrangThai())
                    .build();
            kenhBanHangService.updateLazadaConfig(ma, lazadaReq);
            return ResponseEntity.ok(
                    ResponseData.<ShopifyConfigResponse>builder()
                            .status(HttpStatus.OK.value())
                            .data(kenhBanHangService.getKetNoi(ma))
                            .message(ThongDiep.dich("kenhBan.capNhatCauHinhSanThanhCong", "Lazada"))
                            .build()
            );
        }
        if ("TIKTOK".equals(ma)) {
            TikTokConfigUpdating tikTokReq = TikTokConfigUpdating.builder()
                    .appKey(request.getAppKey() != null ? request.getAppKey() : request.getClientId())
                    .appSecret(request.getAppSecret() != null ? request.getAppSecret() : request.getApiSecret())
                    .serviceId(request.getServiceId())
                    .trangThai(request.getTrangThai())
                    .build();
            kenhBanHangService.updateTikTokConfig(tikTokReq);
            return ResponseEntity.ok(
                    ResponseData.<ShopifyConfigResponse>builder()
                            .status(HttpStatus.OK.value())
                            .data(kenhBanHangService.getKetNoi("TIKTOK"))
                            .message(ThongDiep.dich("kenhBan.capNhatCauHinhSanThanhCong", "TikTok Shop"))
                            .build()
            );
        }
        if ("SHOPEE_OFFICIAL".equals(ma) || "SHOPEE".equals(ma)) {
            String shopId = (request.getShopDomain() != null && request.getShopDomain().matches("^\\d+$")) ? request.getShopDomain().trim() : null;
            com.dev.backend.dto.request.ShopeeConfigUpdating shopeeReq = com.dev.backend.dto.request.ShopeeConfigUpdating.builder()
                    .partnerId(request.getAppKey())
                    .partnerKey(request.getAppSecret())
                    .shopId(shopId)
                    .trangThai(request.getTrangThai())
                    .isSandbox(false)
                    .build();
            kenhBanHangService.updateShopeeConfig(ma, shopeeReq);
            if (request.getTenGianHang() != null && !request.getTenGianHang().isBlank()) {
                com.dev.backend.entities.KenhBanHang kenh = kenhBanHangRepository.findByMaKenh(ma).orElse(null);
                if (kenh != null) {
                    kenh.setTenKenh(request.getTenGianHang().trim());
                    kenhBanHangRepository.save(kenh);
                }
            }
            return ResponseEntity.ok(
                    ResponseData.<ShopifyConfigResponse>builder()
                            .status(HttpStatus.OK.value())
                            .data(kenhBanHangService.getKetNoi(ma))
                            .message(ThongDiep.dich("kenhBan.capNhatCauHinhSanThanhCong", "Shopee"))
                            .build()
            );
        }
        kenhBanHangService.kiemTraSanShopify(maKenh);
        return null;
    }

    // Màn 4 Pha A (OAuth2 Lazada/TikTok/Shopee): đọc khóa App đã lưu -> ghép authUrl trả FE chuyển hướng sang Seller Center
    @PostMapping("/{maKenh}/uy-quyen")
    @RequireAuth(roles = {IRoleType.quan_tri_vien})
    @Operation(summary = "Lấy đường dẫn ủy quyền gian hàng của sàn ủy quyền (Lazada, TikTok Shop)")
    public ResponseEntity<ResponseData<Map<String, String>>> batDauUyQuyen(
            @PathVariable String maKenh,
            @RequestParam(required = false) String redirectUri,
            @RequestParam(required = false) String state) {
        String ma = maKenh != null ? maKenh.trim().toUpperCase() : "";
        if ("LAZADA".equals(ma)) {
            String authUrl = kenhBanHangService.getLazadaAuthUrl(ma, redirectUri, state);
            return ResponseEntity.ok(
                    ResponseData.<Map<String, String>>builder()
                            .status(HttpStatus.OK.value())
                            .data(Map.of("authUrl", authUrl))
                            .message(ThongDiep.dich("kenhBan.sinhUrlUyQuyenThanhCong", "Lazada"))
                            .build()
            );
        }
        if ("TIKTOK".equals(ma)) {
            String authUrl = kenhBanHangService.getTikTokAuthUrl(redirectUri, state);
            return ResponseEntity.ok(
                    ResponseData.<Map<String, String>>builder()
                            .status(HttpStatus.OK.value())
                            .data(Map.of("authUrl", authUrl))
                            .message(ThongDiep.dich("kenhBan.sinhUrlUyQuyenThanhCong", "TikTok Shop"))
                            .build()
            );
        }
        if ("SHOPEE_OFFICIAL".equals(ma) || "SHOPEE".equals(ma)) {
            String authUrl = kenhBanHangService.getShopeeAuthUrl(ma, redirectUri);
            return ResponseEntity.ok(
                    ResponseData.<Map<String, String>>builder()
                            .status(HttpStatus.OK.value())
                            .data(Map.of("authUrl", authUrl))
                            .message(ThongDiep.dich("kenhBan.sinhUrlUyQuyenThanhCong", "Shopee"))
                            .build()
            );
        }
        throw new LoiCoMaException(HttpStatus.BAD_REQUEST, MaLoi.SAN_KHONG_HO_TRO, ThongDiep.of("kenhBan.sanKhongHoTro", maKenh));
    }

    // Màn 4b Pha B (OAuthCallbackPage): nhận authorization `code` -> gọi sàn đổi Access/Refresh Token + lấy cipher/shopName -> mã hóa lưu DB
    @PostMapping("/{maKenh}/uy-quyen/hoan-tat")
    @RequireAuth(roles = {IRoleType.quan_tri_vien})
    @Operation(summary = "Hoàn tất ủy quyền gian hàng với mã authorization code nhận từ sàn")
    public ResponseEntity<ResponseData<ShopifyConfigResponse>> hoanTatUyQuyen(
            @PathVariable String maKenh,
            @RequestBody LazadaOAuthCallbackRequest request) {
        String ma = maKenh != null ? maKenh.trim().toUpperCase() : "";
        if ("LAZADA".equals(ma)) {
            kenhBanHangService.exchangeLazadaToken(ma, request);
            return ResponseEntity.ok(
                    ResponseData.<ShopifyConfigResponse>builder()
                            .status(HttpStatus.OK.value())
                            .data(kenhBanHangService.getKetNoi(ma))
                            .message(ThongDiep.dich("kenhBan.uyQuyenGianHangThanhCong", "Lazada"))
                            .build()
            );
        }
        if ("TIKTOK".equals(ma)) {
            TikTokOAuthCallbackRequest tikTokReq = TikTokOAuthCallbackRequest.builder()
                    .code(request.getCode())
                    .build();
            kenhBanHangService.exchangeTikTokToken(tikTokReq);
            return ResponseEntity.ok(
                    ResponseData.<ShopifyConfigResponse>builder()
                            .status(HttpStatus.OK.value())
                            .data(kenhBanHangService.getKetNoi("TIKTOK"))
                            .message(ThongDiep.dich("kenhBan.uyQuyenGianHangThanhCong", "TikTok Shop"))
                            .build()
            );
        }
        if ("SHOPEE_OFFICIAL".equals(ma) || "SHOPEE".equals(ma)) {
            String shopId = request.getShopId() != null ? String.valueOf(request.getShopId()) : null;
            kenhBanHangService.exchangeShopeeToken(ma, request.getCode(), shopId);
            return ResponseEntity.ok(
                    ResponseData.<ShopifyConfigResponse>builder()
                            .status(HttpStatus.OK.value())
                            .data(kenhBanHangService.getKetNoi(ma))
                            .message(ThongDiep.dich("kenhBan.uyQuyenGianHangThanhCong", "Shopee"))
                            .build()
            );
        }
        throw new LoiCoMaException(HttpStatus.BAD_REQUEST, MaLoi.SAN_KHONG_HO_TRO, ThongDiep.of("kenhBan.sanKhongHoTro", maKenh));
    }



    @GetMapping("/tiktok/cau-hinh")
    @RequireAuth(roles = {IRoleType.quan_tri_vien})
    @Operation(summary = "Lấy thông tin cấu hình kết nối TikTok Shop kèm shop cipher")
    public ResponseEntity<ResponseData<TikTokConfigResponse>> layCauHinhTikTok() {
        return ResponseEntity.ok(
                ResponseData.<TikTokConfigResponse>builder()
                        .status(HttpStatus.OK.value())
                        .data(kenhBanHangService.getTikTokConfig())
                        .message(ThongDiep.dich("kenhBan.layCauHinhTikTokThanhCong"))
                        .build()
        );
    }
    @PostMapping("/tiktok/oauth/callback")
    @RequireAuth(roles = {IRoleType.quan_tri_vien})
    @Operation(summary = "Xử lý callback OAuth2 từ TikTok Shop Partner Center")
    public ResponseEntity<ResponseData<TikTokConfigResponse>> xuLyCallbackTikTok(
            @RequestBody TikTokOAuthCallbackRequest request) {
        TikTokConfigResponse response = kenhBanHangService.exchangeTikTokToken(request);
        return ResponseEntity.ok(
                ResponseData.<TikTokConfigResponse>builder()
                        .status(HttpStatus.OK.value())
                        .data(response)
                        .message(ThongDiep.dich("kenhBan.uyQuyenTikTokThanhCong"))
                        .build()
        );
    }
    // Màn 6 (Menu ⋯ Thử kết nối / Làm mới khóa / Ngắt kết nối): kiểm tra API sàn sống hay chết, gia hạn token bằng refresh_token hoặc xóa khóa kênh
    @PostMapping("/{maKenh}/kiem-tra-ket-noi")
    @RequireAuth(roles = {IRoleType.quan_tri_vien})
    @Operation(summary = "Kiểm tra kết nối tới sàn bán hàng")
    public ResponseEntity<ResponseData<?>> kiemTraKetNoi(@PathVariable String maKenh) {
        String ma = maKenh != null ? maKenh.trim().toUpperCase() : "";
        if ("LAZADA".equals(ma)) {
            LazadaTestConnectionResponse res = kenhBanHangService.testLazadaConnection(ma, new LazadaTestConnectionRequest());
            return ResponseEntity.ok(
                    ResponseData.<LazadaTestConnectionResponse>builder()
                            .status(HttpStatus.OK.value())
                            .data(res)
                            .message(res.isConnected() ? ThongDiep.dich("kenhBan.ketNoiSanThanhCong", "Lazada") : ThongDiep.dich("kenhBan.kiemTraKetNoiSanThatBai", "Lazada"))
                            .build()
            );
        }
        if ("TIKTOK".equals(ma)) {
            com.dev.backend.dto.response.customize.TikTokTestConnectionResponse res = kenhBanHangService.testTikTokConnection(new com.dev.backend.dto.request.TikTokTestConnectionRequest());
            return ResponseEntity.ok(
                    ResponseData.<com.dev.backend.dto.response.customize.TikTokTestConnectionResponse>builder()
                            .status(HttpStatus.OK.value())
                            .data(res)
                            .message(res.isConnected() ? ThongDiep.dich("kenhBan.ketNoiSanThanhCong", "TikTok Shop") : ThongDiep.dich("kenhBan.kiemTraKetNoiTikTokThatBai", res.getMessage()))
                            .build()
            );
        }
        if ("SHOPEE_OFFICIAL".equals(ma)) {
            boolean connected = kenhBanHangService.testShopeeConnection("SHOPEE_OFFICIAL");
            com.dev.backend.entities.KenhBanHang kenh = kenhBanHangRepository.findByMaKenh("SHOPEE_OFFICIAL").orElse(null);
            String shopName = (kenh != null && kenh.getTenKenh() != null) ? kenh.getTenKenh() : "Shopee";
            return ResponseEntity.ok(
                    ResponseData.<LazadaTestConnectionResponse>builder()
                            .status(HttpStatus.OK.value())
                            .data(LazadaTestConnectionResponse.builder()
                                    .connected(connected)
                                    .shopName(shopName)
                                    .country("VN")
                                    .build())
                            .message(connected ? ThongDiep.dich("kenhBan.ketNoiSanThanhCong", "Shopee")
                                    : ThongDiep.dich("kenhBan.kiemTraKetNoiSanThatBai", "Shopee"))
                            .build()
            );
        }
        if ("SHOPEE".equals(ma)) {
            return ResponseEntity.ok(
                    ResponseData.<LazadaTestConnectionResponse>builder()
                            .status(HttpStatus.OK.value())
                            .data(LazadaTestConnectionResponse.builder()
                                    .connected(true)
                                    .shopName("Shopee")
                                    .country("VN")
                                    .build())
                            .message(ThongDiep.dich("kenhBan.ketNoiSanThanhCong", "Shopee"))
                            .build()
            );
        }
        if ("SHOPIFY".equals(ma)) {
            kenhBanHangService.kiemTraSanShopify(maKenh);
            return ResponseEntity.ok(
                    ResponseData.<ShopifyConfigResponse>builder()
                            .status(HttpStatus.OK.value())
                            .data(kenhBanHangService.getKetNoi("SHOPIFY"))
                            .message(ThongDiep.dich("kenhBan.ketNoiShopifyDangHoatDong"))
                            .build()
            );
        }
        throw new LoiCoMaException(HttpStatus.BAD_REQUEST, MaLoi.SAN_KHONG_HO_TRO, ThongDiep.of("kenhBan.sanKhongHoTro", maKenh));
    }

    @PostMapping("/{maKenh}/suc-khoe/kiem-tra")
    @RequireAuth(roles = {IRoleType.quan_tri_vien})
    @Operation(summary = "Kiểm tra sức khỏe kết nối gian hàng và khôi phục đồng bộ tự động nếu gian hàng đã mở lại")
    public ResponseEntity<ResponseData<ShopifyConfigResponse>> kiemTraSucKhoeKenh(@PathVariable String maKenh) {
        ShopifyConfigResponse ketNoi = kenhBanHangService.kiemTraVaKhoiPhucKenh(maKenh);
        boolean khoeManh = ketNoi != null
                && !Boolean.TRUE.equals(ketNoi.getTamNgungTuDong())
                && !"bi_khoa".equals(ketNoi.getTrangThaiSucKhoe())
                && !"loi_uy_quyen".equals(ketNoi.getTrangThaiSucKhoe())
                && !"loi".equals(ketNoi.getTrangThaiKetNoi())
                && !"het_han".equals(ketNoi.getTrangThaiKetNoi());
        String tenSan = ketNoi != null && ketNoi.getTenKenh() != null ? ketNoi.getTenKenh() : maKenh;
        String msg = khoeManh
                ? ThongDiep.dich("kenhBan.kiemTraSucKhoeThanhCong", tenSan)
                : ThongDiep.dich("kenhBan.kiemTraSucKhoeThatBai", tenSan,
                ketNoi != null && ketNoi.getLyDoLoiKenh() != null ? ketNoi.getLyDoLoiKenh() : tenSan);
        return ResponseEntity.ok(
                ResponseData.<ShopifyConfigResponse>builder()
                        .status(HttpStatus.OK.value())
                        .data(ketNoi)
                        .message(msg)
                        .build()
        );
    }

    @PostMapping("/{maKenh}/lam-moi-token")
    @RequireAuth(roles = {IRoleType.quan_tri_vien})
    @Operation(summary = "Cấp lại khóa truy cập bằng khóa làm mới; không được thì 424 LAM_MOI_KHOA_LOI")
    public ResponseEntity<ResponseData<ShopifyConfigResponse>> lamMoiKhoa(@PathVariable String maKenh) {
        String ma = maKenh != null ? maKenh.trim().toUpperCase() : "";
        if ("SHOPIFY".equals(ma)) {
            return ResponseEntity.ok(
                    ResponseData.<ShopifyConfigResponse>builder()
                            .status(HttpStatus.OK.value())
                            .data(kenhBanHangService.lamMoiKhoaShopify())
                            .message(ThongDiep.dich("kenhBan.lamMoiAccessTokenOAuthThanhCong"))
                            .build()
            );
        }
        if ("LAZADA".equals(ma)) {
            boolean success = kenhBanHangService.refreshLazadaAccessToken(ma);
            if (!success) {
                throw new LoiCoMaException(HttpStatus.FAILED_DEPENDENCY, MaLoi.LAM_MOI_KHOA_LOI, ThongDiep.of("kenhBan.khongTheLamMoiTokenSan", "Lazada"));
            }
            return ResponseEntity.ok(
                    ResponseData.<ShopifyConfigResponse>builder()
                            .status(HttpStatus.OK.value())
                            .data(kenhBanHangService.getKetNoi(ma))
                            .message(ThongDiep.dich("kenhBan.lamMoiAccessTokenSanThanhCong", "Lazada"))
                            .build()
            );
        }
        if ("SHOPEE_OFFICIAL".equals(ma)) {
            boolean success = kenhBanHangService.refreshShopeeAccessToken("SHOPEE_OFFICIAL");
            if (!success) {
                throw new LoiCoMaException(HttpStatus.FAILED_DEPENDENCY, MaLoi.LAM_MOI_KHOA_LOI, ThongDiep.of("kenhBan.khongTheLamMoiTokenSan", "Shopee"));
            }
            return ResponseEntity.ok(
                    ResponseData.<ShopifyConfigResponse>builder()
                            .status(HttpStatus.OK.value())
                            .data(kenhBanHangService.getKetNoi(ma))
                            .message(ThongDiep.dich("kenhBan.lamMoiAccessTokenSanThanhCong", "Shopee"))
                            .build()
            );
        }
        if ("SHOPEE".equals(ma)) {
            return ResponseEntity.ok(
                    ResponseData.<ShopifyConfigResponse>builder()
                            .status(HttpStatus.OK.value())
                            .data(kenhBanHangService.getKetNoi(ma))
                            .message(ThongDiep.dich("kenhBan.lamMoiAccessTokenSanThanhCong", "Shopee"))
                            .build()
            );
        }
        if ("TIKTOK".equals(ma)) {
            boolean success = kenhBanHangService.refreshTikTokAccessToken();
            if (!success) {
                throw new LoiCoMaException(HttpStatus.FAILED_DEPENDENCY, MaLoi.LAM_MOI_KHOA_LOI, ThongDiep.of("kenhBan.khongTheLamMoiTokenSan", "TikTok Shop"));
            }
            return ResponseEntity.ok(
                    ResponseData.<ShopifyConfigResponse>builder()
                            .status(HttpStatus.OK.value())
                            .data(kenhBanHangService.getKetNoi(ma))
                            .message(ThongDiep.dich("kenhBan.lamMoiAccessTokenSanThanhCong", "TikTok Shop"))
                            .build()
            );
        }
        kenhBanHangService.kiemTraSanShopify(maKenh);
        return null;
    }

    // Màn 6 (Menu ⋯ -> Ngắt kết nối): xóa token & tắt đồng bộ trên `kenh_ban_hang`, vẫn giữ nguyên đơn hàng đã về DB
    @DeleteMapping("/{maKenh}/ket-noi")
    @RequireAuth(roles = {IRoleType.quan_tri_vien})
    @Operation(summary = "Ngắt kết nối (hiện chỉ Shopify): xóa khóa, dừng job, giữ tên miền, liên kết và đơn; đang đồng bộ thì 409 DANG_DONG_BO")
    public ResponseEntity<ResponseData<ShopifyConfigResponse>> ngatKetNoi(@PathVariable String maKenh) {
        String ma = maKenh != null ? maKenh.trim().toUpperCase() : "";
        if ("LAZADA".equals(ma)) {
            kenhBanHangService.xoaKhoaLazada(ma);
            return ResponseEntity.ok(
                    ResponseData.<ShopifyConfigResponse>builder()
                            .status(HttpStatus.OK.value())
                            .data(kenhBanHangService.getKetNoi(ma))
                            .message(ThongDiep.dich("kenhBan.daNgatKetNoiKenhSan", "Lazada"))
                            .build()
            );
        }
        if ("TIKTOK".equals(ma)) {
            kenhBanHangService.xoaKhoaTikTok();
            return ResponseEntity.ok(
                    ResponseData.<ShopifyConfigResponse>builder()
                            .status(HttpStatus.OK.value())
                            .data(kenhBanHangService.getKetNoi("TIKTOK"))
                            .message(ThongDiep.dich("kenhBan.daNgatKetNoiTikTok"))
                            .build()
            );
        }
        if ("SHOPEE_OFFICIAL".equals(ma)) {
            kenhBanHangService.xoaKhoaShopee("SHOPEE_OFFICIAL");
            return ResponseEntity.ok(
                    ResponseData.<ShopifyConfigResponse>builder()
                            .status(HttpStatus.OK.value())
                            .data(kenhBanHangService.getKetNoi(ma))
                            .message(ThongDiep.dich("kenhBan.daNgatKetNoiKenhSan", "Shopee"))
                            .build()
            );
        }
        if ("SHOPEE".equals(ma)) {
            com.dev.backend.entities.KenhBanHang kenh = kenhBanHangRepository.findByMaKenh(ma).orElse(null);
            if (kenh != null) {
                kenh.setClientId(null);
                kenh.setShopDomain(null);
                kenh.setApiKey(null);
                kenh.setApiSecret(null);
                kenh.setTrangThai(0);
                kenh.setTokenExpiresAt(null);
                kenhBanHangRepository.save(kenh);
            }
            return ResponseEntity.ok(
                    ResponseData.<ShopifyConfigResponse>builder()
                            .status(HttpStatus.OK.value())
                            .data(kenhBanHangService.getKetNoi(ma))
                            .message(ThongDiep.dich("kenhBan.daNgatKetNoiKenhSan", "Shopee"))
                            .build()
            );
        }
        return ResponseEntity.ok(
                ResponseData.<ShopifyConfigResponse>builder()
                        .status(HttpStatus.OK.value())
                        .data(ngatKetNoiKenhService.ngatKetNoi(maKenh))
                        .message(ThongDiep.dich("kenhBan.daNgatKetNoiKenh"))
                        .build()
        );
    }

    // ── Lazada Open Platform Endpoints ──

    @GetMapping("/lazada")
    @RequireAuth(roles = {IRoleType.quan_tri_vien})
    @Operation(summary = "Lấy thông tin cấu hình kênh bán Lazada (Token đã mask an toàn)")
    public ResponseEntity<ResponseData<LazadaConfigResponse>> getLazadaConfig() {
        return ResponseEntity.ok(
                ResponseData.<LazadaConfigResponse>builder()
                        .status(HttpStatus.OK.value())
                        .data(kenhBanHangService.getLazadaConfig())
                        .message(ThongDiep.dich("kenhBan.layCauHinhLazadaThanhCong"))
                        .build()
        );
    }

    @PutMapping("/lazada")
    @RequireAuth(roles = {IRoleType.quan_tri_vien})
    @Operation(summary = "Cập nhật cấu hình kênh bán Lazada (Mã hóa AES-256-GCM credential trước khi lưu DB)")
    public ResponseEntity<ResponseData<LazadaConfigResponse>> updateLazadaConfig(
            @Valid @RequestBody LazadaConfigUpdating request) {
        return ResponseEntity.ok(
                ResponseData.<LazadaConfigResponse>builder()
                        .status(HttpStatus.OK.value())
                        .data(kenhBanHangService.updateLazadaConfig(request))
                        .message(ThongDiep.dich("kenhBan.capNhatCauHinhSanThanhCong", "Lazada"))
                        .build()
        );
    }

    @PostMapping("/lazada/test-connection")
    @RequireAuth(roles = {IRoleType.quan_tri_vien})
    @Operation(summary = "Kiểm tra kết nối tới Lazada Open Platform API")
    public ResponseEntity<ResponseData<LazadaTestConnectionResponse>> testLazadaConnection(
            @RequestBody LazadaTestConnectionRequest request) {
        LazadaTestConnectionResponse res = kenhBanHangService.testLazadaConnection(request);
        return ResponseEntity.ok(
                ResponseData.<LazadaTestConnectionResponse>builder()
                        .status(HttpStatus.OK.value())
                        .data(res)
                        .message(res.isConnected() ? ThongDiep.dich("kenhBan.ketNoiSanThanhCong", "Lazada") : ThongDiep.dich("kenhBan.kiemTraKetNoiThatBai"))
                        .build()
        );
    }

    @GetMapping("/lazada/auth-url")
    @RequireAuth(roles = {IRoleType.quan_tri_vien})
    @Operation(summary = "Sinh URL ủy quyền Seller Authorization để đăng nhập Lazada Seller Center")
    public ResponseEntity<ResponseData<String>> getLazadaAuthUrl(
            @RequestParam(required = false) String redirectUri,
            @RequestParam(required = false, defaultValue = "LAZADA") String maKenh) {
        return ResponseEntity.ok(
                ResponseData.<String>builder()
                        .status(HttpStatus.OK.value())
                        .data(kenhBanHangService.getLazadaAuthUrl(maKenh, redirectUri, null))
                        .message(ThongDiep.dich("kenhBan.sinhUrlUyQuyenThanhCong", "Lazada"))
                        .build()
        );
    }

    @PostMapping("/lazada/exchange-token")
    @RequireAuth(roles = {IRoleType.quan_tri_vien})
    @Operation(summary = "Đổi mã authorization code lấy Access Token và Refresh Token từ Lazada")
    public ResponseEntity<ResponseData<LazadaConfigResponse>> exchangeLazadaToken(
            @Valid @RequestBody LazadaOAuthCallbackRequest request) {
        return ResponseEntity.ok(
                ResponseData.<LazadaConfigResponse>builder()
                        .status(HttpStatus.OK.value())
                        .data(kenhBanHangService.exchangeLazadaToken(request))
                        .message(ThongDiep.dich("kenhBan.uyQuyenGianHangThanhCong", "Lazada"))
                        .build()
        );
    }

    @PostMapping("/lazada/refresh-token")
    @RequireAuth(roles = {IRoleType.quan_tri_vien})
    @Operation(summary = "Chủ động làm mới Access Token OAuth 2.0 của Lazada bằng Refresh Token")
    public ResponseEntity<ResponseData<LazadaConfigResponse>> refreshLazadaOAuthToken() {
        boolean success = kenhBanHangService.refreshLazadaAccessToken();
        return ResponseEntity.ok(
                ResponseData.<LazadaConfigResponse>builder()
                        .status(HttpStatus.OK.value())
                        .data(kenhBanHangService.getLazadaConfig())
                        .message(success ? ThongDiep.dich("kenhBan.lamMoiAccessTokenSanThanhCong", "Lazada") : ThongDiep.dich("kenhBan.khongTheLamMoiToken"))
                        .build()
        );
    }

    // Màn 7 (Nút "Tải sản phẩm" & "Tự động liên kết"): gọi sàn lấy catalog lưu vào `trang_thai_dong_bo_san_pham` và tự ghép SKU trùng / tạo mới lên sàn
    @PostMapping("/{maKenh}/tai-san-pham")
    @RequireAuth(roles = {IRoleType.quan_tri_vien})
    @Operation(summary = "Tải toàn bộ danh mục sản phẩm từ kênh bán hàng về FCentric")
    public ResponseEntity<ResponseData<TaiSanPhamResultDto>> taiSanPhamTuKenh(@PathVariable String maKenh) {
        return ResponseEntity.ok(
                ResponseData.<TaiSanPhamResultDto>builder()
                        .status(HttpStatus.OK.value())
                        .data(kenhBanHangDongBoService.taiSanPhamTuKenh(maKenh))
                        .message(ThongDiep.dich("kenhBan.taiSanPhamTuKenhThanhCong"))
                        .build()
        );
    }

    @PostMapping("/{maKenh}/nhap-tu-san")
    @RequireAuth(roles = {IRoleType.quan_tri_vien})
    @Operation(summary = "Nhập và liên kết sản phẩm mới từ sàn thương mại điện tử về FCentric")
    public ResponseEntity<ResponseData<NhapSanPhamTuSanResultDto>> nhapSanPhamTuSan(
            @PathVariable String maKenh,
            @Valid @RequestBody NhapSanPhamTuSanRequest request) {
        return ResponseEntity.ok(
                ResponseData.<NhapSanPhamTuSanResultDto>builder()
                        .status(HttpStatus.OK.value())
                        .data(kenhBanHangNhapSanPhamService.nhapSanPhamTuSan(maKenh, request))
                        .message(ThongDiep.dich("kenhBan.nhapSanPhamTuSanThanhCong"))
                        .build()
        );
    }

    @PostMapping("/{maKenh}/cap-nhat-tu-san")
    @RequireAuth(roles = {IRoleType.quan_tri_vien})
    @Operation(summary = "Cập nhật chọn lọc tên hoặc giá bán từ sàn về dữ liệu gốc FCentric")
    public ResponseEntity<ResponseData<CapNhatTuSanResultDto>> capNhatTuSan(
            @PathVariable String maKenh,
            @Valid @RequestBody CapNhatTuSanRequest request) {
        return ResponseEntity.ok(
                ResponseData.<CapNhatTuSanResultDto>builder()
                        .status(HttpStatus.OK.value())
                        .data(kenhBanHangNhapSanPhamService.capNhatTuSan(maKenh, request))
                        .message(ThongDiep.dich("kenhBan.capNhatTuSanThanhCong"))
                        .build()
        );
    }

    @PostMapping("/{maKenh}/tu-dong-lien-ket")
    @RequireAuth(roles = {IRoleType.quan_tri_vien})
    @Operation(summary = "Tự động ghép nối SKU trùng nhau giữa FCentric và kênh bán")
    public ResponseEntity<ResponseData<TuDongLienKetResultDto>> tuDongLienKet(
            @PathVariable String maKenh,
            @RequestParam(required = false, defaultValue = "false") boolean chiChuaLienKet) {
        return ResponseEntity.ok(
                ResponseData.<TuDongLienKetResultDto>builder()
                        .status(HttpStatus.OK.value())
                        .data(kenhBanHangDongBoService.tuDongLienKet(maKenh, chiChuaLienKet))
                        .message(ThongDiep.dich("kenhBan.tuDongLienKetSkuThanhCong"))
                        .build()
        );
    }

    @GetMapping("/{maKenh}/lien-ket")
    @RequireAuth(roles = {IRoleType.quan_tri_vien})
    @Operation(summary = "Lấy danh sách liên kết sản phẩm của kênh bán hàng phân trang")
    public ResponseEntity<ResponseData<Page<LienKetSanPhamDto>>> filterLienKet(
            @PathVariable String maKenh,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String trangThai,
            @PageableDefault(size = 10, sort = "id", direction = Sort.Direction.DESC) Pageable pageable) {
        return ResponseEntity.ok(
                ResponseData.<Page<LienKetSanPhamDto>>builder()
                        .status(HttpStatus.OK.value())
                        .data(kenhBanHangDongBoService.filterLienKet(maKenh, search, trangThai, pageable))
                        .message(ThongDiep.dich("kenhBan.layDanhSachLienKetThanhCong"))
                        .build()
        );
    }

    // Màn 7 (GET chính bảng Sản phẩm): truy vấn `trang_thai_dong_bo_san_pham` gom nhóm theo Sản phẩm cha -> danh sách biến thể + tồn khả dụng/sẽ đẩy
    @GetMapping("/{maKenh}/lien-ket/theo-san-pham")
    @RequireAuth(roles = {IRoleType.quan_tri_vien})
    @Operation(summary = "Danh sách liên kết của kênh phân trang theo sản phẩm (mỗi phần tử là một sản phẩm kèm đủ SKU)")
    public ResponseEntity<ResponseData<Page<NhomLienKetDto>>> filterLienKetTheoSanPham(
            @PathVariable String maKenh,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String trangThai,
            @PageableDefault(size = 20) Pageable pageable) {
        return ResponseEntity.ok(
                ResponseData.<Page<NhomLienKetDto>>builder()
                        .status(HttpStatus.OK.value())
                        .data(kenhBanHangDongBoService.filterLienKetTheoSanPham(maKenh, search, trangThai, pageable))
                        .message(ThongDiep.dich("kenhBan.layDanhSachLienKetThanhCong"))
                        .build()
        );
    }

    // Màn 7 (Gạt switch Bật/Tắt đồng bộ hoặc ghép tay SKU FCentric): cập nhật bảng `trang_thai_dong_bo_san_pham` & tính lại số sẽ đẩy
    @PutMapping("/lien-ket/{id}")
    @RequireAuth(roles = {IRoleType.quan_tri_vien})
    @Operation(summary = "Cập nhật ghép nối thủ công hoặc hủy ghép nối cho 1 liên kết")
    public ResponseEntity<ResponseData<LienKetSanPhamDto>> capNhatLienKet(
            @PathVariable Integer id,
            @RequestBody CapNhatLienKetRequest request) {
        return ResponseEntity.ok(
                ResponseData.<LienKetSanPhamDto>builder()
                        .status(HttpStatus.OK.value())
                        .data(kenhBanHangDongBoService.capNhatLienKet(id, request))
                        .message(ThongDiep.dich("kenhBan.capNhatLienKetThanhCong"))
                        .build()
        );
    }

    @DeleteMapping("/lien-ket/{id}")
    @RequireAuth(roles = {IRoleType.quan_tri_vien})
    @Operation(summary = "Hủy liên kết SKU FCentric khỏi gian hàng")
    public ResponseEntity<ResponseData<Void>> xoaLienKet(@PathVariable Integer id) {
        kenhBanHangDongBoService.xoaLienKet(id);
        return ResponseEntity.ok(
                ResponseData.<Void>builder()
                        .status(HttpStatus.OK.value())
                        .message(ThongDiep.dich("kenhBan.huyLienKetThanhCong"))
                        .build()
        );
    }

    @PostMapping("/{maKenh}/lien-ket/day-chon")
    @RequireAuth(roles = {IRoleType.quan_tri_vien})
    @Operation(summary = "Đồng bộ chọn lọc các SKU đã chọn (Đẩy tồn, Cập nhật giá bán, Thông tin & ảnh, hoặc Trọn bộ)")
    public ResponseEntity<ResponseData<DayChonLienKetResultDto>> dayChonLienKet(
            @PathVariable String maKenh,
            @Valid @RequestBody DayChonLienKetRequest request) {
        return ResponseEntity.ok(
                ResponseData.<DayChonLienKetResultDto>builder()
                        .status(HttpStatus.OK.value())
                        .data(dongBoNgayService.dayChon(maKenh, request))
                        .message(ThongDiep.dich("kenhBan.dayChonLienKetThanhCong"))
                        .build()
        );
    }

    @PutMapping("/{maKenh}/lien-ket/trang-thai-hang-loat")
    @RequireAuth(roles = {IRoleType.quan_tri_vien})
    @Operation(summary = "Bật hoặc ngừng đồng bộ hàng loạt cho các SKU đã chọn của kênh")
    public ResponseEntity<ResponseData<CapNhatTrangThaiHangLoatResultDto>> capNhatTrangThaiHangLoat(
            @PathVariable String maKenh,
            @Valid @RequestBody CapNhatTrangThaiLienKetHangLoatRequest request) {
        return ResponseEntity.ok(
                ResponseData.<CapNhatTrangThaiHangLoatResultDto>builder()
                        .status(HttpStatus.OK.value())
                        .data(kenhBanHangDongBoService.capNhatTrangThaiLienKetHangLoat(maKenh, request))
                        .message(ThongDiep.dich("kenhBan.capNhatTrangThaiHangLoatThanhCong"))
                        .build()
        );
    }

    @PostMapping("/{maKenh}/lien-ket/xoa-hang-loat")
    @RequireAuth(roles = {IRoleType.quan_tri_vien})
    @Operation(summary = "Hủy liên kết hàng loạt các SKU đã chọn khỏi gian hàng")
    public ResponseEntity<ResponseData<Integer>> xoaLienKetHangLoat(
            @PathVariable String maKenh,
            @Valid @RequestBody XoaLienKetHangLoatRequest request) {
        return ResponseEntity.ok(
                ResponseData.<Integer>builder()
                        .status(HttpStatus.OK.value())
                        .data(kenhBanHangDongBoService.xoaLienKetHangLoat(maKenh, request))
                        .message(ThongDiep.dich("kenhBan.xoaLienKetHangLoatThanhCong"))
                        .build()
        );
    }

    // Màn 7 (Nút Đẩy tồn đồng bộ theo quy tắc): chạy đẩy tồn trực tiếp trên HTTP request (khác `/dong-bo-ngay` chạy nền)
    @PostMapping("/{maKenh}/day-ton")
    @RequireAuth(roles = {IRoleType.quan_tri_vien})
    @Operation(summary = "Đẩy tồn kho khả dụng lên kênh bán hàng theo chính sách tồn kho")
    public ResponseEntity<ResponseData<DayTonResultDto>> dayTonKho(
            @PathVariable String maKenh,
            @RequestBody(required = false) DayTonKenhRequest request) {
        if (request == null) {
            request = new DayTonKenhRequest();
        }
        // Chặn ở đây, không trong dayTonKhoLenKenh: hàm đó dùng chung với JOB-03
        kenhBanHangDongBoService.kiemTraDaKetNoi(maKenh);
        return ResponseEntity.ok(
                ResponseData.<DayTonResultDto>builder()
                        .status(HttpStatus.OK.value())
                        .data(dichLoiKenh(kenhBanHangDongBoService.dayTonKhoLenKenh(maKenh, request)))
                        .message(ThongDiep.dich("kenhBan.dayTonLenKenhThanhCong"))
                        .build()
        );
    }

    // Màn 3 & 5 & 7 (GET Tổng quan kênh): đếm tổng SKU đã liên kết / lỗi / chưa liên kết + mốc chạy cuối + đơn yêu cầu hủy
    @GetMapping("/{maKenh}/tong-quan")
    @RequireAuth(roles = {IRoleType.quan_tri_vien})
    @Operation(summary = "Lấy chỉ số KPI tổng quan đồng bộ của kênh")
    public ResponseEntity<ResponseData<DongBoTongQuanDto>> getTongQuan(@PathVariable String maKenh) {
        return ResponseEntity.ok(
                ResponseData.<DongBoTongQuanDto>builder()
                        .status(HttpStatus.OK.value())
                        .data(kenhBanHangDongBoService.getTongQuan(maKenh))
                        .message(ThongDiep.dich("kenhBan.layTongQuanDongBoThanhCong"))
                        .build()
        );
    }

    @GetMapping("/tong-quan")
    @RequireAuth(roles = {IRoleType.quan_tri_vien})
    @Operation(summary = "Lấy chỉ số KPI tổng quan đồng bộ toàn hệ thống")
    public ResponseEntity<ResponseData<DongBoTongQuanDto>> getTongQuanHeThong() {
        return ResponseEntity.ok(
                ResponseData.<DongBoTongQuanDto>builder()
                        .status(HttpStatus.OK.value())
                        .data(kenhBanHangDongBoService.getTongQuan("SHOPIFY"))
                        .message(ThongDiep.dich("kenhBan.layTongQuanHeThongThanhCong"))
                        .build()
        );
    }

    @GetMapping("/bien-the/tim-kiem")
    @RequireAuth(roles = {IRoleType.quan_tri_vien})
    @Operation(summary = "Tìm kiếm biến thể FCentric phục vụ ghép nối SKU")
    public ResponseEntity<ResponseData<java.util.List<BienTheOptionDto>>> timBienThe(
            @RequestParam(required = false, defaultValue = "") String q,
            @RequestParam(required = false, defaultValue = "20") int limit) {
        return ResponseEntity.ok(
                ResponseData.<java.util.List<BienTheOptionDto>>builder()
                        .status(HttpStatus.OK.value())
                        .data(kenhBanHangDongBoService.timBienThe(q, limit))
                        .message(ThongDiep.dich("kenhBan.timBienTheThanhCong"))
                        .build()
        );
    }

    @GetMapping("/tiktok/locations")
    @RequireAuth(roles = {IRoleType.quan_tri_vien})
    @Operation(summary = "Lấy danh sách kho logistics từ TikTok Shop Open Platform")
    public ResponseEntity<ResponseData<List<ShopifyLocationDto>>> layDanhSachKhoTikTok() {
        return ResponseEntity.ok(
                ResponseData.<List<ShopifyLocationDto>>builder()
                        .status(HttpStatus.OK.value())
                        .data(kenhBanHangDongBoService.getLocations("TIKTOK"))
                        .message(ThongDiep.dich("kenhBan.layKhoTikTokThanhCong"))
                        .build()
        );
    }

    @GetMapping("/{maKenh}/kho-san")
    @RequireAuth(roles = {IRoleType.quan_tri_vien})
    @Operation(summary = "Lấy danh sách kho bán hàng thực tế từ sàn")
    public ResponseEntity<ResponseData<List<ShopifyLocationDto>>> getKhoSan(
            @PathVariable String maKenh,
            @RequestParam(required = false, defaultValue = "false") boolean forceRefresh) {
        return ResponseEntity.ok(
                ResponseData.<List<ShopifyLocationDto>>builder()
                        .status(HttpStatus.OK.value())
                        .data(kenhBanHangDongBoService.getLocations(maKenh, forceRefresh))
                        .message(ThongDiep.dich("kenhBan.layKhoSanThanhCong"))
                        .build()
        );
    }

    @GetMapping("/{maKenh}/locations")
    @RequireAuth(roles = {IRoleType.quan_tri_vien})
    @Operation(summary = "Lấy danh sách vị trí kho từ kênh bán hàng")
    public ResponseEntity<ResponseData<List<ShopifyLocationDto>>> getLocations(
            @PathVariable String maKenh,
            @RequestParam(required = false, defaultValue = "false") boolean forceRefresh) {
        return ResponseEntity.ok(
                ResponseData.<List<ShopifyLocationDto>>builder()
                        .status(HttpStatus.OK.value())
                        .data(kenhBanHangDongBoService.getLocations(maKenh, forceRefresh))
                        .message(ThongDiep.dich("kenhBan.layViTriKhoThanhCong"))
                        .build()
        );
    }

    @PutMapping("/{maKenh}/cai-dat")
    @RequireAuth(roles = {IRoleType.quan_tri_vien})
    @Operation(summary = "Lưu cấu hình kết nối đồng bộ kho và quy tắc tồn")
    public ResponseEntity<ResponseData<DongBoTongQuanDto>> luuCaiDat(
            @PathVariable String maKenh,
            @Valid @RequestBody KenhBanHangCaiDatRequest request) {
        return ResponseEntity.ok(
                ResponseData.<DongBoTongQuanDto>builder()
                        .status(HttpStatus.OK.value())
                        .data(kenhBanHangDongBoService.luuCaiDat(maKenh, request))
                        .message(ThongDiep.dich("kenhBan.luuCauHinhKenhThanhCong"))
                        .build()
        );
    }

    // Màn 4 & 6 (Cấu hình kho & quy tắc đồng bộ): đọc/lưu danh sách kho sàn, ánh xạ Đa kho Shopify (hay Đơn kho cho sàn khác) và bật tắt tự đẩy tồn/tự lấy đơn
    @GetMapping("/{maKenh}/kho-mapping")
    @RequireAuth(roles = {IRoleType.quan_tri_vien})
    @Operation(summary = "Lấy cấu hình ánh xạ kho sàn với kho FCentric (tự động nhận diện 1 kho vs đa kho)")
    public ResponseEntity<ResponseData<com.dev.backend.dto.channel.warehouse.KenhKhoMappingConfigDto>> getKhoMapping(
            @PathVariable String maKenh,
            @RequestParam(required = false, defaultValue = "false") boolean forceRefresh) {
        return ResponseEntity.ok(
                ResponseData.<com.dev.backend.dto.channel.warehouse.KenhKhoMappingConfigDto>builder()
                        .status(HttpStatus.OK.value())
                        .data(kenhBanHangDongBoService.layCauHinhKhoMapping(maKenh, forceRefresh))
                        .message(ThongDiep.dich("kenhBan.layCauHinhKhoMappingThanhCong"))
                        .build()
        );
    }

    @PutMapping("/{maKenh}/kho-mapping")
    @RequireAuth(roles = {IRoleType.quan_tri_vien})
    @Operation(summary = "Cập nhật cấu hình ánh xạ kho sàn với kho FCentric")
    public ResponseEntity<ResponseData<com.dev.backend.dto.channel.warehouse.KenhKhoMappingConfigDto>> luuKhoMapping(
            @PathVariable String maKenh,
            @Valid @RequestBody com.dev.backend.dto.channel.warehouse.KenhKhoMappingUpdateRequest request) {
        return ResponseEntity.ok(
                ResponseData.<com.dev.backend.dto.channel.warehouse.KenhKhoMappingConfigDto>builder()
                        .status(HttpStatus.OK.value())
                        .data(kenhBanHangDongBoService.luuCauHinhKhoMapping(maKenh, request))
                        .message(ThongDiep.dich("kenhBan.luuCauHinhKhoMappingThanhCong"))
                        .build()
        );
    }

    // Màn 3/4/5/6 (GET cấu hình tự đẩy tồn / tự lấy đơn / công thức tồn): đọc từ `cau_hinh_he_thong` theo khóa `KENH_<MA>_*`
    @GetMapping("/{maKenh}/cau-hinh-dong-bo")
    @RequireAuth(roles = {IRoleType.quan_tri_vien})
    @Operation(summary = "Lấy cấu hình đồng bộ của kênh (tự đẩy tồn, tự lấy đơn, quy tắc tồn)")
    public ResponseEntity<ResponseData<KenhCauHinhDongBoDto>> layCauHinhDongBo(@PathVariable String maKenh) {
        return ResponseEntity.ok(
                ResponseData.<KenhCauHinhDongBoDto>builder()
                        .status(HttpStatus.OK.value())
                        .data(kenhCauHinhDongBoService.layCauHinh(maKenh))
                        .message(ThongDiep.dich("kenhBan.layCauHinhDongBoThanhCong"))
                        .build()
        );
    }

    // Màn 5 (Biểu đồ đơn hàng theo ngày): truy vấn `don_ban_hang` tối đa 92 ngày theo mã kênh trả thống kê doanh thu/số đơn/đơn hủy
    @GetMapping("/{maKenh}/thong-ke-don")
    @RequireAuth(roles = {IRoleType.quan_tri_vien})
    @Operation(summary = "Số liệu đơn hàng của kênh theo ngày (tối đa 92 ngày) và số đơn theo trạng thái")
    public ResponseEntity<ResponseData<KenhThongKeDonDto>> thongKeDon(
            @PathVariable String maKenh,
            @RequestParam(required = false) String tu,
            @RequestParam(required = false) String den) {
        return ResponseEntity.ok(
                ResponseData.<KenhThongKeDonDto>builder()
                        .status(HttpStatus.OK.value())
                        .data(kenhThongKeDonService.thongKe(maKenh, tu, den))
                        .message(ThongDiep.dich("kenhBan.laySoLieuDonKenhThanhCong"))
                        .build()
        );
    }

    // Màn 4 & 6 (PUT lưu cấu hình đồng bộ): ghi tỷ lệ đẩy, tồn đệm, ngưỡng về 0 và bật/tắt cronjob xuống `cau_hinh_he_thong`
    @PutMapping("/{maKenh}/cau-hinh-dong-bo")
    @RequireAuth(roles = {IRoleType.quan_tri_vien})
    @Operation(summary = "Lưu cấu hình đồng bộ của kênh; trường để trống giữ nguyên giá trị cũ")
    public ResponseEntity<ResponseData<KenhCauHinhDongBoDto>> luuCauHinhDongBo(
            @PathVariable String maKenh,
            @Valid @RequestBody KenhCauHinhDongBoRequest request) {
        return ResponseEntity.ok(
                ResponseData.<KenhCauHinhDongBoDto>builder()
                        .status(HttpStatus.OK.value())
                        .data(kenhCauHinhDongBoService.luuCauHinh(maKenh, request))
                        .message(ThongDiep.dich("kenhBan.luuCauHinhDongBoThanhCong"))
                        .build()
        );
    }

    @GetMapping("/{maKenh}/nhat-ky")
    @RequireAuth(roles = {IRoleType.quan_tri_vien})
    @Operation(summary = "Lấy danh sách sự kiện nhật ký đồng bộ phân trang")
    public ResponseEntity<ResponseData<Page<NhatKyDongBoDto>>> filterNhatKy(
            @PathVariable String maKenh,
            @RequestParam(required = false) String loai,
            @RequestParam(required = false) String trangThai,
            @RequestParam(required = false) String search,
            @PageableDefault(size = 10, sort = "id", direction = Sort.Direction.DESC) Pageable pageable) {
        return ResponseEntity.ok(
                ResponseData.<Page<NhatKyDongBoDto>>builder()
                        .status(HttpStatus.OK.value())
                        .data(kenhBanHangDongBoService.filterNhatKy(maKenh, loai, trangThai, search, pageable))
                        .message(ThongDiep.dich("kenhBan.layNhatKyDongBoThanhCong"))
                        .build()
        );
    }

    @GetMapping("/nhat-ky/{id}")
    @RequireAuth(roles = {IRoleType.quan_tri_vien})
    @Operation(summary = "Lấy chi tiết sự kiện nhật ký đồng bộ")
    public ResponseEntity<ResponseData<NhatKyDongBoDto>> getNhatKyDetail(@PathVariable Integer id) {
        return ResponseEntity.ok(
                ResponseData.<NhatKyDongBoDto>builder()
                        .status(HttpStatus.OK.value())
                        .data(kenhBanHangDongBoService.getNhatKyDetail(id))
                        .message(ThongDiep.dich("kenhBan.layChiTietNhatKyThanhCong"))
                        .build()
        );
    }

    // Màn 4 (Bước 3 Lấy đơn cũ) & Màn 9 (Nút "Lấy đơn thủ công"): gọi OmnichannelOrderSyncJob kéo đơn trong khoảng [tu, den] vào `don_ban_hang`
    @PostMapping("/{maKenh}/lay-don")
    @RequireAuth(roles = {IRoleType.quan_tri_vien})
    @Operation(summary = "Chủ động lấy đơn hàng mới từ sàn theo khoảng thời gian")
    public ResponseEntity<ResponseData<LayDonResultDto>> layDonHang(
            @PathVariable String maKenh,
            @RequestBody(required = false) LayDonHangKenhRequest request) {
        return ResponseEntity.ok(
                ResponseData.<LayDonResultDto>builder()
                        .status(HttpStatus.OK.value())
                        .data(kenhBanHangDongBoService.layDonHang(maKenh, request))
                        .message(ThongDiep.dich("kenhBan.layDonTuSanThanhCong"))
                        .build()
        );
    }

    // Cụm 3 API "Đồng bộ ngay" chạy nền 4 bước (kiểm tra kết nối -> cập nhật SP dirty -> đẩy tồn -> lấy đơn 24h), gọi từ `useDongBoNgay.js` ở Màn 5/7/9:
    // 1) POST /dong-bo-ngay -> đẩy tác vụ vào ThreadPool (DongBoNgayService.batDau), trả HTTP 200 kèm `maPhien` ngay lập tức
    // 2) GET /dong-bo-ngay -> Frontend poll 1s/lần đọc ảnh chụp `Phien` trên RAM (bước đang chạy, tiến độ cập nhật SP/đẩy tồn, % hoàn thành)
    // 3) POST /dong-bo-ngay/dung -> đặt cờ dừng mềm `yeuCauDung = true`, dừng sau SP/SKU hiện tại và bỏ các bước sau
    @PostMapping("/{maKenh}/dong-bo-ngay")
    @RequireAuth(roles = {IRoleType.quan_tri_vien})
    @Operation(summary = "Bắt đầu đồng bộ tay chạy nền 4 bước (kiểm tra kết nối, cập nhật sản phẩm có thay đổi, đẩy tồn theo quy tắc đã lưu, lấy đơn 24 giờ qua); đang chạy thì trả đợt đang chạy")
    public ResponseEntity<ResponseData<DongBoNgayDto>> batDauDongBoNgay(
            @PathVariable String maKenh,
            @RequestParam(defaultValue = "false") boolean epDayToanBo) {
        return ResponseEntity.ok(
                ResponseData.<DongBoNgayDto>builder()
                        .status(HttpStatus.OK.value())
                        .data(dongBoNgayService.batDau(maKenh, epDayToanBo))
                        .message(ThongDiep.dich("kenhBan.daBatDauDongBo"))
                        .build()
        );
    }

    @GetMapping("/{maKenh}/dong-bo-ngay")
    @RequireAuth(roles = {IRoleType.quan_tri_vien})
    @Operation(summary = "Tiến độ đợt đồng bộ tay gần nhất của kênh (null nếu chưa có đợt nào từ khi máy chủ khởi động)")
    public ResponseEntity<ResponseData<DongBoNgayDto>> layDongBoNgay(@PathVariable String maKenh) {
        return ResponseEntity.ok(
                ResponseData.<DongBoNgayDto>builder()
                        .status(HttpStatus.OK.value())
                        .data(dongBoNgayService.hienTai(maKenh))
                        .message(ThongDiep.dich("kenhBan.layTienDoDongBoThanhCong"))
                        .build()
        );
    }

    @PostMapping("/{maKenh}/dong-bo-ngay/dung")
    @RequireAuth(roles = {IRoleType.quan_tri_vien})
    @Operation(summary = "Dừng đợt đồng bộ tay đang chạy sau SKU đang đẩy (bỏ bước lấy đơn)")
    public ResponseEntity<ResponseData<DongBoNgayDto>> dungDongBoNgay(@PathVariable String maKenh) {
        return ResponseEntity.ok(
                ResponseData.<DongBoNgayDto>builder()
                        .status(HttpStatus.OK.value())
                        .data(dongBoNgayService.dung(maKenh))
                        .message(ThongDiep.dich("kenhBan.daYeuCauDungDongBo"))
                        .build()
        );
    }

    @PostMapping("/dong-bo-tat-ca")
    @RequireAuth(roles = {IRoleType.quan_tri_vien})
    @Operation(summary = "Khởi chạy song song không chặn đợt đồng bộ ngay cho tất cả các gian hàng sẵn sàng (HTTP 202)")
    public ResponseEntity<ResponseData<com.dev.backend.dto.response.customize.DongBoTatCaDto>> dongBoTatCa() {
        com.dev.backend.dto.response.customize.DongBoTatCaDto kq = dongBoNgayService.batDauTatCa();
        String msg = kq.getTongKenh() > 0
                ? ThongDiep.dich("kenhBan.daBatDauDongBoTatCa", kq.getTongKenh())
                : ThongDiep.dich("kenhBan.khongCoKenhKhaDungDongBo");
        return ResponseEntity.accepted().body(
                ResponseData.<com.dev.backend.dto.response.customize.DongBoTatCaDto>builder()
                        .status(HttpStatus.ACCEPTED.value())
                        .data(kq)
                        .message(msg)
                        .build()
        );
    }

    @GetMapping("/dong-bo-ngay/tat-ca")
    @RequireAuth(roles = {IRoleType.quan_tri_vien})
    @Operation(summary = "Ảnh chụp tiến độ tổng hợp của các đợt đồng bộ đang chạy / gần nhất trên tất cả sàn")
    public ResponseEntity<ResponseData<com.dev.backend.dto.response.customize.DongBoTatCaDto>> layDongBoTatCa() {
        return ResponseEntity.ok(
                ResponseData.<com.dev.backend.dto.response.customize.DongBoTatCaDto>builder()
                        .status(HttpStatus.OK.value())
                        .data(dongBoNgayService.hienTaiTatCa())
                        .message(ThongDiep.dich("kenhBan.layTienDoDongBoThanhCong"))
                        .build()
        );
    }

    @PostMapping("/lien-ket/{id}/thu-lai")
    @RequireAuth(roles = {IRoleType.quan_tri_vien})
    @Operation(summary = "Thử lại đẩy tồn cho một liên kết bị lỗi")
    public ResponseEntity<ResponseData<LienKetSanPhamDto>> thuLai(@PathVariable Integer id) {
        return ResponseEntity.ok(
                ResponseData.<LienKetSanPhamDto>builder()
                        .status(HttpStatus.OK.value())
                        .data(kenhBanHangDongBoService.thuLai(id))
                        .message(ThongDiep.dich("kenhBan.thuLaiDongBoSkuThanhCong"))
                        .build()
        );
    }

    // ── Nhóm Shopee REST Endpoints (Màn 9 - Đơn hàng sàn / Chi tiết đơn Shopee: hủy đơn, giao hàng, lấy/in vận đơn, đối soát ví) ──

    @PostMapping("/shopee/orders/cancel")
    @RequireAuth(roles = {IRoleType.quan_tri_vien})
    @Operation(summary = "Shopee: Hủy đơn hàng từ phía nhà bán hàng (/api/v2/order/cancel_order)")
    public ResponseEntity<ResponseData<JsonNode>> cancelShopeeOrder(
            @RequestParam(required = false, defaultValue = "SHOPEE_OFFICIAL") String maKenh,
            @RequestParam String orderSn,
            @RequestParam(defaultValue = "OUT_OF_STOCK") String cancelReason) {
        KenhBanHang kenh = kenhBanHangRepository.findByMaKenh(maKenh.toUpperCase()).orElse(null);
        com.dev.backend.services.shopee.ShopeeClient client = getShopeeClientForController(kenh, maKenh);
        JsonNode res = client.cancelOrder(orderSn, cancelReason);
        return ResponseEntity.ok(
                ResponseData.<JsonNode>builder()
                        .status(HttpStatus.OK.value())
                        .data(res)
                        .message(ThongDiep.dich("kenhBan.guiHuyDonShopeeThanhCong"))
                        .build()
        );
    }

    @PostMapping("/shopee/orders/handle-cancellation")
    @RequireAuth(roles = {IRoleType.quan_tri_vien})
    @Operation(summary = "Shopee: Xử lý chấp nhận hoặc từ chối yêu cầu hủy của người mua (/api/v2/order/handle_buyer_cancellation)")
    public ResponseEntity<ResponseData<JsonNode>> handleShopeeBuyerCancellation(
            @RequestParam(required = false, defaultValue = "SHOPEE_OFFICIAL") String maKenh,
            @RequestParam String orderSn,
            @RequestParam(defaultValue = "ACCEPT") String operation) {
        KenhBanHang kenh = kenhBanHangRepository.findByMaKenh(maKenh.toUpperCase()).orElse(null);
        com.dev.backend.services.shopee.ShopeeClient client = getShopeeClientForController(kenh, maKenh);
        JsonNode res = client.handleBuyerCancellation(orderSn, operation);
        return ResponseEntity.ok(
                ResponseData.<JsonNode>builder()
                        .status(HttpStatus.OK.value())
                        .data(res)
                        .message(ThongDiep.dich("kenhBan.xuLyYeuCauHuyThanhCong", operation))
                        .build()
        );
    }

    @PostMapping("/shopee/orders/{orderSn}/note")
    @RequireAuth(roles = {IRoleType.quan_tri_vien})
    @Operation(summary = "Shopee: Cập nhật ghi chú người bán cho đơn hàng (/api/v2/order/set_note)")
    public ResponseEntity<ResponseData<JsonNode>> setShopeeOrderNote(
            @PathVariable String orderSn,
            @RequestParam(required = false, defaultValue = "SHOPEE_OFFICIAL") String maKenh,
            @RequestParam String note) {
        KenhBanHang kenh = kenhBanHangRepository.findByMaKenh(maKenh.toUpperCase()).orElse(null);
        com.dev.backend.services.shopee.ShopeeClient client = getShopeeClientForController(kenh, maKenh);
        JsonNode res = client.setOrderNote(orderSn, note);
        return ResponseEntity.ok(
                ResponseData.<JsonNode>builder()
                        .status(HttpStatus.OK.value())
                        .data(res)
                        .message(ThongDiep.dich("kenhBan.capNhatGhiChuShopeeThanhCong"))
                        .build()
        );
    }

    @GetMapping("/shopee/orders/{orderSn}/shipping-parameter")
    @RequireAuth(roles = {IRoleType.quan_tri_vien, IRoleType.quan_ly_kho, IRoleType.nhan_vien_kho})
    @Operation(summary = "Shopee: Lấy thông số phương thức giao nhận Dropoff/Pickup (/api/v2/logistics/get_shipping_parameter)")
    public ResponseEntity<ResponseData<JsonNode>> getShopeeShippingParameter(
            @PathVariable String orderSn,
            @RequestParam(required = false, defaultValue = "SHOPEE_OFFICIAL") String maKenh) {
        KenhBanHang kenh = kenhBanHangRepository.findByMaKenh(maKenh.toUpperCase()).orElse(null);
        com.dev.backend.services.shopee.ShopeeClient client = getShopeeClientForController(kenh, maKenh);
        JsonNode res = client.getShippingParameter(orderSn);
        return ResponseEntity.ok(
                ResponseData.<JsonNode>builder()
                        .status(HttpStatus.OK.value())
                        .data(res)
                        .message(ThongDiep.dich("kenhBan.layThamSoVanChuyenShopeeThanhCong"))
                        .build()
        );
    }

    @PostMapping("/shopee/orders/{orderSn}/ship")
    @RequireAuth(roles = {IRoleType.quan_tri_vien, IRoleType.quan_ly_kho, IRoleType.nhan_vien_kho})
    @Operation(summary = "Shopee: Xác nhận sẵn sàng giao / phát lệnh ship đơn hàng (/api/v2/logistics/ship_order)")
    public ResponseEntity<ResponseData<JsonNode>> shipShopeeOrder(
            @PathVariable String orderSn,
            @RequestParam(required = false, defaultValue = "SHOPEE_OFFICIAL") String maKenh,
            @RequestParam(required = false, defaultValue = "dropoff") String method) {
        KenhBanHang kenh = kenhBanHangRepository.findByMaKenh(maKenh.toUpperCase()).orElse(null);
        com.dev.backend.services.shopee.ShopeeClient client = getShopeeClientForController(kenh, maKenh);
        JsonNode res = client.shipOrder(orderSn, method);
        return ResponseEntity.ok(
                ResponseData.<JsonNode>builder()
                        .status(HttpStatus.OK.value())
                        .data(res)
                        .message(ThongDiep.dich("kenhBan.phatLenhGiaoShopeeThanhCong"))
                        .build()
        );
    }

    @GetMapping("/shopee/orders/{orderSn}/tracking-number")
    @RequireAuth(roles = {IRoleType.quan_tri_vien, IRoleType.quan_ly_kho, IRoleType.nhan_vien_kho})
    @Operation(summary = "Shopee: Lấy mã vận đơn Shopee/SPX Express (/api/v2/logistics/get_tracking_number)")
    public ResponseEntity<ResponseData<JsonNode>> getShopeeTrackingNumber(
            @PathVariable String orderSn,
            @RequestParam(required = false, defaultValue = "SHOPEE_OFFICIAL") String maKenh) {
        KenhBanHang kenh = kenhBanHangRepository.findByMaKenh(maKenh.toUpperCase()).orElse(null);
        com.dev.backend.services.shopee.ShopeeClient client = getShopeeClientForController(kenh, maKenh);
        JsonNode res = client.getTrackingNumber(orderSn);
        return ResponseEntity.ok(
                ResponseData.<JsonNode>builder()
                        .status(HttpStatus.OK.value())
                        .data(res)
                        .message(ThongDiep.dich("kenhBan.traMaVanDonShopeeThanhCong"))
                        .build()
        );
    }

    @GetMapping("/shopee/orders/{orderSn}/tracking-info")
    @RequireAuth(roles = {IRoleType.quan_tri_vien, IRoleType.quan_ly_kho, IRoleType.nhan_vien_kho})
    @Operation(summary = "Shopee: Tra cứu chi tiết hành trình vận chuyển đơn hàng (/api/v2/logistics/get_tracking_info)")
    public ResponseEntity<ResponseData<JsonNode>> getShopeeTrackingInfo(
            @PathVariable String orderSn,
            @RequestParam(required = false, defaultValue = "SHOPEE_OFFICIAL") String maKenh) {
        KenhBanHang kenh = kenhBanHangRepository.findByMaKenh(maKenh.toUpperCase()).orElse(null);
        com.dev.backend.services.shopee.ShopeeClient client = getShopeeClientForController(kenh, maKenh);
        JsonNode res = client.getTrackingInfo(orderSn);
        return ResponseEntity.ok(
                ResponseData.<JsonNode>builder()
                        .status(HttpStatus.OK.value())
                        .data(res)
                        .message(ThongDiep.dich("kenhBan.traLoTrinhShopeeThanhCong"))
                        .build()
        );
    }

    @GetMapping("/shopee/orders/{orderSn}/shipping-document")
    @RequireAuth(roles = {IRoleType.quan_tri_vien, IRoleType.quan_ly_kho, IRoleType.nhan_vien_kho})
    @Operation(summary = "Shopee: Tải tài liệu in vận đơn khổ A6 dạng HTML / PDF (/api/v2/logistics/download_shipping_document)")
    public ResponseEntity<ResponseData<Map<String, String>>> downloadShopeeShippingDocument(
            @PathVariable String orderSn,
            @RequestParam(required = false, defaultValue = "SHOPEE_OFFICIAL") String maKenh) {
        KenhBanHang kenh = kenhBanHangRepository.findByMaKenh(maKenh.toUpperCase()).orElse(null);
        com.dev.backend.services.shopee.ShopeeClient client = getShopeeClientForController(kenh, maKenh);
        byte[] docBytes = client.downloadShippingDocument(orderSn);
        boolean isPdf = docBytes != null && docBytes.length > 4
                && docBytes[0] == '%' && docBytes[1] == 'P' && docBytes[2] == 'D' && docBytes[3] == 'F';
        String docHtml;
        String mimeType;
        if (isPdf) {
            String base64Pdf = java.util.Base64.getEncoder().encodeToString(docBytes);
            docHtml = "<!DOCTYPE html><html><head><meta charset='UTF-8'><title>Shopee AWB " + orderSn + "</title>"
                    + "<style>html,body{margin:0;padding:0;height:100%;}</style></head><body>"
                    + "<embed src='data:application/pdf;base64," + base64Pdf + "' type='application/pdf' width='100%' height='100%' />"
                    + "</body></html>";
            mimeType = "application/pdf";
        } else if (docBytes != null && docBytes.length > 50 && !com.dev.backend.services.shopee.ShopeeClient.laJsonLoiShopee(docBytes)) {
            docHtml = new String(docBytes, java.nio.charset.StandardCharsets.UTF_8);
            mimeType = "text/html";
        } else {
            String trackingNo = "";
            try {
                JsonNode trackRes = client.getTrackingNumber(orderSn);
                trackingNo = trackRes != null ? trackRes.path("response").path("tracking_number").asText("").trim() : "";
            } catch (Exception ignored) {}
            if (trackingNo.isBlank()) trackingNo = "SPXVN" + orderSn;
            docHtml = "<!DOCTYPE html><html><head><meta charset='UTF-8'><title>Shopee AWB " + orderSn + "</title>"
                    + "<style>@page{size:100mm 150mm;margin:4mm;}body{font-family:sans-serif;margin:0;padding:12px;text-align:center;}"
                    + ".card{border:2px solid #000;padding:12px;border-radius:4px;}.code{font-family:monospace;font-size:20px;font-weight:bold;margin:12px 0;}</style></head>"
                    + "<body><div class='card'><h2 style='color:#ee4d2d;margin:0;'>SHOPEE EXPRESS (SPX)</h2>"
                    + "<div class='code'>" + trackingNo + "</div>"
                    + "<p>Mã đơn Shopee: <strong>" + orderSn + "</strong></p>"
                    + "<p style='font-size:12px;color:#555;'>Tem vận đơn khổ A6 (100x150mm)</p></div></body></html>";
            mimeType = "text/html";
        }
        return ResponseEntity.ok(
                ResponseData.<Map<String, String>>builder()
                        .status(HttpStatus.OK.value())
                        .data(Map.of(
                                "orderSn", orderSn,
                                "documentHtml", docHtml,
                                "mimeType", mimeType
                        ))
                        .message(ThongDiep.dich("kenhBan.taiTemVanDonShopeeThanhCong"))
                        .build()
        );
    }

    @GetMapping("/shopee/orders/{orderSn}/escrow")
    @RequireAuth(roles = {IRoleType.quan_tri_vien})
    @Operation(summary = "Shopee: Tra cứu đối soát chi tiết thanh toán và tiền về ví (/api/v2/payment/get_escrow_detail)")
    public ResponseEntity<ResponseData<JsonNode>> getShopeeEscrowDetail(
            @PathVariable String orderSn,
            @RequestParam(required = false, defaultValue = "SHOPEE_OFFICIAL") String maKenh) {
        KenhBanHang kenh = kenhBanHangRepository.findByMaKenh(maKenh.toUpperCase()).orElse(null);
        com.dev.backend.services.shopee.ShopeeClient client = getShopeeClientForController(kenh, maKenh);
        JsonNode res = client.getEscrowDetail(orderSn);
        return ResponseEntity.ok(
                ResponseData.<JsonNode>builder()
                        .status(HttpStatus.OK.value())
                        .data(res)
                        .message(ThongDiep.dich("kenhBan.doiSoatShopeeThanhCong"))
                        .build()
        );
    }

    @PostMapping("/shopee/webhook")
    @Operation(summary = "Shopee: Webhook tiếp nhận sự kiện cập nhật trạng thái đơn hàng realtime từ Shopee")
    public ResponseEntity<Map<String, Object>> handleShopeeWebhook(
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @RequestBody String payload) {
        log.info("[SHOPEE-WEBHOOK] Nhận tín hiệu sự kiện từ Shopee: payload={}", payload);
        return ResponseEntity.ok(Map.of("code", 0, "message", "success"));
    }

    private com.dev.backend.services.shopee.ShopeeClient getShopeeClientForController(KenhBanHang kenh, String maKenh) {
        Long partnerId = kenhBanHangService.getShopeePartnerId(maKenh);
        String partnerKey = kenhBanHangService.getDecryptedShopeePartnerKey(maKenh);
        String accessToken = kenhBanHangService.getDecryptedShopeeAccessToken(maKenh);
        Long shopId = kenhBanHangService.getShopeeShopId(maKenh);
        boolean isSandbox = false;

        return new com.dev.backend.services.shopee.ShopeeClient(
                partnerId != null ? partnerId : 0L,
                partnerKey != null ? partnerKey : "",
                shopId != null ? shopId : 0L,
                accessToken != null ? accessToken : "",
                isSandbox
        );
    }

    /**
     * Lỗi cả gian hàng (loiKenh) là câu tiếng Việt dùng chung với job, thông báo hệ thống và lý do lưu từng SKU:
     * chỉ dịch ở response trả giao diện, theo ngôn ngữ người bấm.
     */
    private static DayTonResultDto dichLoiKenh(DayTonResultDto ketQua) {
        if (ketQua != null && ketQua.getLoiKenh() != null) {
            ketQua.setLoiKenh(DichCauDaLuu.dich(ketQua.getLoiKenh()));
        }
        return ketQua;
    }

}
