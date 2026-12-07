package com.dev.backend.constants;

/**
 * Hằng số cấu hình và endpoint cho TikTok Shop Open API (Partner Platform v202309).
 */
public final class TikTokShopConstants {

    private TikTokShopConstants() {
    }

    /** Mã kênh bán hàng TikTok Shop trong hệ thống FCentric */
    public static final String MA_KENH_TIKTOK = "TIKTOK";

    /** Tiền tố số đơn hàng tạo từ TikTok Shop */
    public static final String TIEN_TO_DON_HANG = "TTS";

    /** URL cơ sở gọi API nghiệp vụ của TikTok Shop (Khu vực Đông Nam Á / Toàn cầu) */
    public static final String BASE_URL = "https://open-api.tiktokglobalshop.com";

    /** URL người bán đăng nhập Seller Center ủy quyền ứng dụng Partner */
    public static final String AUTH_URL_PARTNER = "https://services.tiktokshop.com/open/authorize";

    /** URL ủy quyền ứng dụng tùy biến (Custom App) */
    public static final String AUTH_URL_CUSTOM = "https://auth.tiktok-shops.com/oauth/authorize";

    /** Endpoint trao đổi authorization code lấy access token và refresh token */
    public static final String TOKEN_GET_URL = "https://auth.tiktok-shops.com/api/v2/token/get";

    /** Endpoint làm mới access token bằng refresh token */
    public static final String TOKEN_REFRESH_URL = "https://auth.tiktok-shops.com/api/v2/token/refresh";

    /** Đường dẫn API lấy danh sách gian hàng ủy quyền và trích xuất shop_cipher */
    public static final String PATH_AUTHORIZED_SHOPS = "/authorization/202309/shops";

    /** Đường dẫn API lấy danh sách kho hàng logistics (warehouses) */
    public static final String PATH_WAREHOUSES = "/logistics/202309/warehouses";

    /** Đường dẫn API tìm kiếm sản phẩm và SKU phân loại */
    public static final String PATH_PRODUCTS_SEARCH = "/product/202309/products/search";

    /** Đường dẫn API tạo mới sản phẩm lên TikTok Shop Open Platform (v202309) */
    public static final String PATH_PRODUCTS_CREATE = "/product/202309/products";

    /** Đường dẫn API tải ảnh sản phẩm lên CDN của TikTok Shop Open Platform (v202309) */
    public static final String PATH_IMAGE_UPLOAD = "/product/202309/images/upload";

    /** Đường dẫn mẫu cập nhật tồn kho biến thể theo sản phẩm cha */
    public static final String PATH_INVENTORY_UPDATE = "/product/202309/products/%s/inventory/update";

    /** Đường dẫn mẫu cập nhật giá riêng cho biến thể theo sản phẩm cha (miễn kiểm duyệt lại v2) */
    public static final String PATH_PRICES_UPDATE = "/product/202309/products/%s/prices/update";

    /** Đường dẫn API tìm kiếm danh sách đơn hàng */
    public static final String PATH_ORDERS_SEARCH = "/order/202309/orders/search";

    /** Đường dẫn API lấy chi tiết đơn hàng theo danh sách ID */
    public static final String PATH_ORDERS_DETAIL = "/order/202309/orders";

    /** Đường dẫn API lấy chi tiết giao dịch đối soát đơn hàng (Finance v202501 / fallback v202309) */
    public static final String PATH_ORDER_STATEMENT_TRANSACTIONS_V2 = "/finance/202501/orders/%s/statement_transactions";
    public static final String PATH_ORDER_STATEMENT_TRANSACTIONS_V1 = "/finance/202309/orders/%s/statement_transactions";

    /** Tên HTTP Header mang Access Token cho các request gọi tới TikTok Open API v202309 */
    public static final String HEADER_ACCESS_TOKEN = "x-tts-access-token";

    /** Thuật toán ký số HMAC-SHA256 theo chuẩn TikTok Shop */
    public static final String SIGN_ALGORITHM = "HmacSHA256";

    /** Đường dẫn API lấy danh mục sản phẩm của TikTok Shop (v202309) */
    public static final String PATH_CATEGORIES = "/product/202309/categories";

    /** Đường dẫn API AI tự động đề xuất danh mục lá của TikTok Shop (v202309) */
    public static final String PATH_CATEGORIES_RECOMMEND = "/product/202309/categories/recommend";

    /** Đường dẫn API lấy thuộc tính sản phẩm theo danh mục lá của TikTok Shop (v202309) */
    public static final String PATH_CATEGORY_ATTRIBUTES = "/product/202309/categories/%s/attributes";

    /** Phiên bản cây danh mục 7 tầng bắt buộc cho các gian hàng All-Region / SEA */
    public static final String CATEGORY_VERSION_V2 = "v2";

    /** Thời hạn ủy quyền mặc định cảnh báo sắp hết hạn (7 ngày) */
    public static final int SO_NGAY_NHAC_UY_QUYEN = 7;
}
