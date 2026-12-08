package com.dev.backend.services;

import com.dev.backend.dto.request.TikTokConfigUpdating;
import com.dev.backend.dto.request.TikTokOAuthCallbackRequest;
import com.dev.backend.dto.request.TikTokTestConnectionRequest;
import com.dev.backend.dto.response.customize.TikTokTestConnectionResponse;
import com.dev.backend.dto.response.entities.TikTokConfigResponse;
import com.dev.backend.dto.request.LazadaConfigUpdating;
import com.dev.backend.dto.request.LazadaOAuthCallbackRequest;
import com.dev.backend.dto.request.LazadaTestConnectionRequest;
import com.dev.backend.dto.request.ShopifyConfigUpdating;
import com.dev.backend.dto.request.ShopifyTestConnectionRequest;
import com.dev.backend.dto.response.customize.LazadaTestConnectionResponse;
import com.dev.backend.dto.response.customize.ShopifyTestConnectionResponse;
import com.dev.backend.dto.response.entities.LazadaConfigResponse;
import com.dev.backend.dto.response.entities.ShopifyConfigResponse;

public interface KenhBanHangService {

    /**
     * Lấy thông tin cấu hình kênh Shopify (token đã được che giấu / masked).
     */
    ShopifyConfigResponse getShopifyConfig();

    /**
     * Cập nhật thông tin cấu hình Shopify, mã hóa AES-256-GCM token trước khi lưu DB.
     */
    ShopifyConfigResponse updateShopifyConfig(ShopifyConfigUpdating request);

    /**
     * Kiểm tra kết nối tới Shopify Admin API để xác thực token trước khi lưu hoặc phục vụ kiểm tra vận hành.
     */
    ShopifyTestConnectionResponse testShopifyConnection(ShopifyTestConnectionRequest request);

    /**
     * Lấy token Admin API Shopify đã giải mã phục vụ cho các service đẩy đơn / đồng bộ kho.
     */
    String getDecryptedShopifyAccessToken();

    /**
     * Lấy URL cơ sở của Shopify Admin API (ví dụ: https://fcentric.myshopify.com/admin/api/2024-01).
     */
    String getShopifyApiUrl();

    /**
     * Chủ động làm mới Access Token OAuth 2.0 bằng Refresh Token trước khi hết hạn.
     * Áp dụng Refresh Token Rotation và cập nhật cặp token mới vào DB an toàn.
     *
     * @return true nếu làm mới thành công, false nếu không thành công hoặc không phải OAuth token
     */
    boolean refreshShopifyAccessToken();


    /**
     * Kết nối của kênh cho giao diện (GET /{maKenh}/ket-noi). SHOPIFY: như {@link #getShopifyConfig()};
     * LAZADA, TIKTOK: chưa kết nối (máy chủ chưa hỗ trợ ủy quyền); mã khác: lỗi SAN_KHONG_HO_TRO.
     */
    ShopifyConfigResponse getKetNoi(String maKenh);

    /** Chỉ Shopify kết nối được bằng khóa; sàn khác ném lỗi SAN_KHONG_HO_TRO (400). */
    void kiemTraSanShopify(String maKenh);

    /**
     * Cấp lại khóa truy cập bằng khóa làm mới; không được thì ném lỗi LAM_MOI_KHOA_LOI (424), kênh đã ngắt thì
     * KENH_CHUA_KET_NOI (409).
     */
    ShopifyConfigResponse lamMoiKhoaShopify();

    /** Shopify đang có khóa truy cập (đọc cột mới nhất, không giải mã). */
    boolean coKhoaShopify();

    /**
     * Ngắt kết nối Shopify phía FCentric: xóa mọi khóa, đặt trạng thái 0, giữ tên miền. Chạy trong khóa làm mới khóa
     * và commit trước khi trả về; nơi gọi tự giữ khóa đẩy tồn. Kênh chưa kết nối thì không làm gì.
     */
    void xoaKhoaShopify();


    // ── Lazada Open Platform Integration (Hỗ trợ song song Production & Sandbox) ──

    /**
     * Lấy thông tin cấu hình kênh Lazada (Token đã được masked an toàn).
     */
    LazadaConfigResponse getLazadaConfig();
    LazadaConfigResponse getLazadaConfig(String maKenh);

    /**
     * Cập nhật thông tin cấu hình Lazada (mã hóa AES-256-GCM App Secret và Tokens).
     */
    LazadaConfigResponse updateLazadaConfig(LazadaConfigUpdating request);
    LazadaConfigResponse updateLazadaConfig(String maKenh, LazadaConfigUpdating request);

    /**
     * Kiểm tra kết nối tới Lazada Open Platform API (/seller/get).
     */
    LazadaTestConnectionResponse testLazadaConnection(LazadaTestConnectionRequest request);
    LazadaTestConnectionResponse testLazadaConnection(String maKenh, LazadaTestConnectionRequest request);

    /**
     * Sinh URL ủy quyền Seller Authorization để chuyển hướng tới Lazada Seller Center.
     */
    String getLazadaAuthUrl(String redirectUri);
    String getLazadaAuthUrl(String redirectUri, String state);
    String getLazadaAuthUrl(String maKenh, String redirectUri, String state);

    /**
     * Đổi mã code nhận được từ callback OAuth2 lấy Access Token và Refresh Token.
     */
    LazadaConfigResponse exchangeLazadaToken(LazadaOAuthCallbackRequest request);
    LazadaConfigResponse exchangeLazadaToken(String maKenh, LazadaOAuthCallbackRequest request);

    /**
     * Làm mới Access Token Lazada bằng Refresh Token trước khi hết hạn 30 ngày.
     */
    boolean refreshLazadaAccessToken();
    boolean refreshLazadaAccessToken(String maKenh);

    /**
     * Ngắt kết nối Lazada: xóa Access Token, Refresh Token và tắt trạng thái hoạt động.
     */
    void xoaKhoaLazada();
    void xoaKhoaLazada(String maKenh);

    /**
     * Lấy Access Token Lazada đã giải mã phục vụ đồng bộ đơn và tồn kho.
     */
    String getDecryptedLazadaAccessToken();
    String getDecryptedLazadaAccessToken(String maKenh);

    /**
     * Lấy App Secret Lazada đã giải mã phục vụ ký số HMAC-SHA256.
     */
    String getDecryptedLazadaAppSecret();
    String getDecryptedLazadaAppSecret(String maKenh);

    /**
     * Lấy App Key của Lazada.
     */
    String getLazadaAppKey();
    String getLazadaAppKey(String maKenh);

    /**
     * Lấy thông tin cấu hình kết nối TikTok Shop (đã che mờ secret và token).
     */
    TikTokConfigResponse getTikTokConfig();

    /**
     * Cập nhật thông tin cấu hình TikTok Shop (mã hóa AES-256-GCM App Secret và Tokens).
     */
    TikTokConfigResponse updateTikTokConfig(TikTokConfigUpdating request);

    /**
     * Kiểm tra kết nối tới TikTok Shop Open Platform API v202309.
     */
    TikTokTestConnectionResponse testTikTokConnection(TikTokTestConnectionRequest request);

    /**
     * Sinh URL ủy quyền Seller Authorization để chuyển hướng tới TikTok Shop Seller Center.
     */
    String getTikTokAuthUrl(String redirectUri);

    /**
     * Sinh URL ủy quyền Seller Authorization có kèm mã phiên bảo mật (state).
     */
    String getTikTokAuthUrl(String redirectUri, String state);

    /**
     * Đổi mã authorization code nhận được từ callback OAuth2 lấy Access Token, Refresh Token và shop cipher.
     */
    TikTokConfigResponse exchangeTikTokToken(TikTokOAuthCallbackRequest request);

    /**
     * Làm mới Access Token TikTok Shop bằng Refresh Token.
     */
    boolean refreshTikTokAccessToken();

    /**
     * Ngắt kết nối TikTok Shop: xóa Access Token, Refresh Token, Shop Cipher và tắt trạng thái hoạt động.
     */
    void xoaKhoaTikTok();

    /**
     * Lấy Access Token TikTok Shop đã giải mã.
     */
    String getDecryptedTikTokAccessToken();

    /**
     * Lấy App Secret TikTok Shop đã giải mã phục vụ ký số HMAC-SHA256.
     */
    String getDecryptedTikTokAppSecret();

    /**
     * Lấy App Key của TikTok Shop.
     */
    String getTikTokAppKey();

    /**
     * Lấy Shop Cipher của gian hàng TikTok Shop đã ủy quyền.
     */
    String getTikTokShopCipher();

    // ── Shopee Open Platform Integration (Hỗ trợ Production & Sandbox) ──

    /**
     * Lấy thông tin cấu hình kênh Shopee (Token và Secret đã được che mờ).
     */
    com.dev.backend.dto.response.entities.ShopeeConfigResponse getShopeeConfig();
    com.dev.backend.dto.response.entities.ShopeeConfigResponse getShopeeConfig(String maKenh);

    /**
     * Cập nhật cấu hình Shopee (mã hóa AES-256-GCM Partner Key và Tokens).
     */
    com.dev.backend.dto.response.entities.ShopeeConfigResponse updateShopeeConfig(com.dev.backend.dto.request.ShopeeConfigUpdating request);
    com.dev.backend.dto.response.entities.ShopeeConfigResponse updateShopeeConfig(String maKenh, com.dev.backend.dto.request.ShopeeConfigUpdating request);

    /**
     * Kiểm tra kết nối tới Shopee Open Platform API.
     */
    boolean testShopeeConnection(String maKenh);

    /**
     * Sinh URL ủy quyền OAuth2 của Shopee.
     */
    String getShopeeAuthUrl(String redirectUri);
    String getShopeeAuthUrl(String maKenh, String redirectUri);

    /**
     * Đổi mã code OAuth2 lấy Access Token và Refresh Token từ Shopee.
     */
    com.dev.backend.dto.response.entities.ShopeeConfigResponse exchangeShopeeToken(String maKenh, String code, String shopId);

    /**
     * Làm mới Access Token Shopee bằng Refresh Token.
     */
    boolean refreshShopeeAccessToken(String maKenh);

    /**
     * Ngắt kết nối Shopee.
     */
    void xoaKhoaShopee(String maKenh);

    /**
     * Lấy Partner ID Shopee.
     */
    Long getShopeePartnerId(String maKenh);

    /**
     * Lấy Partner Key Shopee đã giải mã phục vụ ký số HMAC-SHA256.
     */
    String getDecryptedShopeePartnerKey(String maKenh);

    /**
     * Lấy Access Token Shopee đã giải mã.
     */
    String getDecryptedShopeeAccessToken(String maKenh);

    /**
     * Lấy Shop ID Shopee.
     */
    Long getShopeeShopId(String maKenh);

    /** Ghi nhận sự cố sức khỏe gian hàng (tạm khóa/mất ủy quyền) mà không làm mất kênh khỏi điều hướng. */
    void ghiNhanSuCoKenh(String maKenh, String trangThaiSucKhoe, String lyDo, boolean tamNgungTuDong);

    /** Xóa trạng thái sự cố sức khỏe và khôi phục đồng bộ tự động khi kết nối bình thường trở lại. */
    void xoaSuCoKenh(String maKenh);

    /** Kiểm tra kết nối trực tiếp tới sàn để phục hồi sức khỏe kênh nếu gian hàng đã mở lại. */
    ShopifyConfigResponse kiemTraVaKhoiPhucKenh(String maKenh);

}
