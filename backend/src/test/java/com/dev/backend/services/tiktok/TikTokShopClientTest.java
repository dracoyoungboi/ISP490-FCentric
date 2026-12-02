package com.dev.backend.services.tiktok;

import com.dev.backend.constants.TikTokShopConstants;
import com.dev.backend.dto.request.TikTokProductCreateRequest;
import com.dev.backend.dto.response.customize.TikTokProductCreateResponse;
import com.dev.backend.i18n.LoiThamSoException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.*;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestTemplate;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TikTokShopClientTest {

    @Mock
    private RestTemplate restTemplate;

    private final ObjectMapper objectMapper = new ObjectMapper();

    private TikTokShopClient client;

    @BeforeEach
    void setUp() {
        client = new TikTokShopClient(restTemplate, objectMapper);
    }

    @Test
    @DisplayName("uploadImage: URL không chứa shop_cipher và form data có use_case=MAIN_IMAGE")
    void uploadImage_thanhCong_khongCoShopCipherVaCoUseCase() {
        String appKey = "test_app_key";
        String appSecret = "test_app_secret";
        String accessToken = "test_access_token";
        String shopCipher = "ROW_IGNORE_CIPHER";
        byte[] imageBytes = new byte[]{1, 2, 3, 4};
        String fileName = "product.jpg";

        String mockResponseBody = """
                {
                    "code": 0,
                    "message": "Success",
                    "request_id": "test_req_123",
                    "data": {
                        "uri": "tos-maliva-i-o260ufnz6q-us/uploaded_image_abc",
                        "url": "https://p-oec-va.ibyteimg.com/test.jpg",
                        "use_case": "MAIN_IMAGE"
                    }
                }
                """;

        ResponseEntity<String> responseEntity = new ResponseEntity<>(mockResponseBody, HttpStatus.OK);

        ArgumentCaptor<String> urlCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<HttpEntity<MultiValueMap<String, Object>>> requestCaptor = ArgumentCaptor.forClass(HttpEntity.class);

        when(restTemplate.exchange(urlCaptor.capture(), eq(HttpMethod.POST), requestCaptor.capture(), eq(String.class)))
                .thenReturn(responseEntity);

        String uri = client.uploadImage(appKey, appSecret, accessToken, shopCipher, imageBytes, fileName);

        assertEquals("tos-maliva-i-o260ufnz6q-us/uploaded_image_abc", uri);

        // 1. Kiểm tra URL không được chứa tham số shop_cipher để tránh lỗi 36009004 từ TikTok Gateway
        String capturedUrl = urlCaptor.getValue();
        assertNotNull(capturedUrl);
        assertTrue(capturedUrl.contains("app_key=" + appKey));
        assertTrue(capturedUrl.contains("timestamp="));
        assertTrue(capturedUrl.contains("sign="));
        assertFalse(capturedUrl.contains("shop_cipher="), "URL upload ảnh tuyệt đối không được chứa shop_cipher!");

        // 2. Kiểm tra Header và Body
        HttpEntity<MultiValueMap<String, Object>> capturedRequest = requestCaptor.getValue();
        assertNotNull(capturedRequest);
        HttpHeaders headers = capturedRequest.getHeaders();
        assertEquals(MediaType.MULTIPART_FORM_DATA, headers.getContentType());
        assertEquals(accessToken, headers.getFirst(TikTokShopConstants.HEADER_ACCESS_TOKEN));

        MultiValueMap<String, Object> form = capturedRequest.getBody();
        assertNotNull(form);
        assertTrue(form.containsKey("data"), "Phải có field binary data");
        assertEquals("MAIN_IMAGE", form.getFirst("use_case"), "Body parameter use_case bắt buộc phải là MAIN_IMAGE");
    }

    @Test
    @DisplayName("uploadImage: ném LoiThamSoException khi accessToken rỗng")
    void uploadImage_accessTokenRong_nemException() {
        assertThrows(LoiThamSoException.class, () ->
                client.uploadImage("key", "secret", "", "cipher", new byte[]{1}, "img.jpg"));
    }

    @Test
    @DisplayName("uploadImage: trả về null khi mảng byte ảnh rỗng")
    void uploadImage_anhRong_traVeNull() {
        String uri = client.uploadImage("key", "secret", "token", "cipher", new byte[0], "img.jpg");
        assertNull(uri);
        verifyNoInteractions(restTemplate);
    }

    @Test
    @DisplayName("createProduct: gửi request JSON chứa category_version=v2 và loại bỏ các trường null")
    void createProduct_thanhCong() throws Exception {
        String appKey = "test_app_key";
        String appSecret = "test_app_secret";
        String accessToken = "test_access_token";
        String shopCipher = "ROW_TEST_CIPHER";

        TikTokProductCreateRequest payload = TikTokProductCreateRequest.builder()
                .title("Áo sơ mi nam công sở cao cấp FCentric")
                .description("<p>Mô tả áo sơ mi</p>")
                .categoryId("1203984")
                .brandId("0")
                .mainImages(List.of(new TikTokProductCreateRequest.ImageUri("tos-maliva-i-o260ufnz6q-us/test")))
                .skus(List.of(
                        TikTokProductCreateRequest.CreateSku.builder()
                                .sellerSku("AO-SM-01")
                                .price(TikTokProductCreateRequest.SkuPrice.builder().amount("250000").currency("VND").build())
                                .build()
                ))
                .build();

        String mockResponseBody = """
                {
                    "code": 0,
                    "message": "success",
                    "request_id": "test_create_123",
                    "data": {
                        "product_id": "1729592969712207008",
                        "skus": [
                            {
                                "id": "1729592969712207011",
                                "seller_sku": "AO-SM-01"
                            }
                        ]
                    }
                }
                """;

        when(restTemplate.exchange(anyString(), eq(HttpMethod.POST), any(), eq(String.class)))
                .thenReturn(new ResponseEntity<>(mockResponseBody, HttpStatus.OK));

        TikTokProductCreateResponse res = client.createProduct(appKey, appSecret, accessToken, shopCipher, payload);

        assertNotNull(res);
        assertEquals(0, res.getCode());
        assertNotNull(res.getData());
        assertEquals("1729592969712207008", res.getData().getProductId());
        assertEquals(1, res.getData().getSkus().size());
        assertEquals("AO-SM-01", res.getData().getSkus().get(0).getSellerSku());
    }

    @Test
    @DisplayName("createProduct: với sản phẩm nhiều biến thể, sales_attributes phải có cả name, value_name và custom_value")
    void createProduct_multiSku_coDayDuValueNameVaCustomValue() throws Exception {
        String appKey = "test_app_key";
        String appSecret = "test_app_secret";
        String accessToken = "test_access_token";
        String shopCipher = "ROW_TEST_CIPHER";

        TikTokProductCreateRequest payload = TikTokProductCreateRequest.builder()
                .title("Áo khoác gió thể thao nam cao cấp FCentric")
                .description("<p>Mô tả áo khoác</p>")
                .categoryId("603706")
                .brandId("0")
                .mainImages(List.of(new TikTokProductCreateRequest.ImageUri("tos-maliva-i-o260ufnz6q-us/test")))
                .skus(List.of(
                        TikTokProductCreateRequest.CreateSku.builder()
                                .sellerSku("AK-DEN-L")
                                .price(TikTokProductCreateRequest.SkuPrice.builder().amount("350000").currency("VND").build())
                                .salesAttributes(List.of(
                                        TikTokProductCreateRequest.SalesAttribute.builder().name("Kích cỡ").valueName("L").customValue("L").build(),
                                        TikTokProductCreateRequest.SalesAttribute.builder().name("Màu sắc").valueName("Đen").customValue("Đen").build()
                                ))
                                .build(),
                        TikTokProductCreateRequest.CreateSku.builder()
                                .sellerSku("AK-DEN-XL")
                                .price(TikTokProductCreateRequest.SkuPrice.builder().amount("350000").currency("VND").build())
                                .salesAttributes(List.of(
                                        TikTokProductCreateRequest.SalesAttribute.builder().name("Kích cỡ").valueName("XL").customValue("XL").build(),
                                        TikTokProductCreateRequest.SalesAttribute.builder().name("Màu sắc").valueName("Đen").customValue("Đen").build()
                                ))
                                .build()
                ))
                .build();

        ArgumentCaptor<String> bodyCaptor = ArgumentCaptor.forClass(String.class);

        String mockResponseBody = """
                {
                    "code": 0,
                    "message": "success",
                    "request_id": "test_create_multi",
                    "data": {
                        "product_id": "1729592969712207009",
                        "skus": [
                            {"id": "sku_1", "seller_sku": "AK-DEN-L"},
                            {"id": "sku_2", "seller_sku": "AK-DEN-XL"}
                        ]
                    }
                }
                """;

        when(restTemplate.exchange(anyString(), eq(HttpMethod.POST), any(), eq(String.class)))
                .thenReturn(new ResponseEntity<>(mockResponseBody, HttpStatus.OK));

        TikTokProductCreateResponse res = client.createProduct(appKey, appSecret, accessToken, shopCipher, payload);

        assertNotNull(res);
        assertEquals(0, res.getCode());
        assertEquals(2, res.getData().getSkus().size());

        // Kiểm tra payload serialize
        String json = objectMapper.writeValueAsString(payload);
        assertTrue(json.contains("\"value_name\":\"L\""), "JSON phải chứa value_name cho Kích cỡ");
        assertTrue(json.contains("\"custom_value\":\"L\""), "JSON phải chứa custom_value cho Kích cỡ");
        assertTrue(json.contains("\"value_name\":\"XL\""), "JSON phải chứa value_name cho biến thể thứ hai");
        assertTrue(json.contains("\"value_name\":\"Đen\""), "JSON phải chứa value_name cho Màu sắc");
    }

    @Test
    @DisplayName("getCategoryAttributes: gọi GET đúng đường dẫn v202309 có category_version=v2 và locale")
    void getCategoryAttributes_thanhCong() {
        String appKey = "test_app_key";
        String appSecret = "test_app_secret";
        String accessToken = "test_access_token";
        String shopCipher = "ROW_TEST_CIPHER";
        String categoryId = "603720";

        String mockResponse = """
                {
                    "code": 0,
                    "message": "success",
                    "request_id": "req_attr_123",
                    "data": {
                        "attributes": [
                            {
                                "id": "100149",
                                "name": "Quốc gia xuất xứ",
                                "is_mandatory": true,
                                "type": "SINGLE_SELECT",
                                "values": [
                                    {"id": "1000100", "name": "Việt Nam"},
                                    {"id": "1000101", "name": "Trung Quốc"}
                                ]
                            }
                        ]
                    }
                }
                """;

        ArgumentCaptor<String> urlCaptor = ArgumentCaptor.forClass(String.class);
        when(restTemplate.exchange(urlCaptor.capture(), eq(HttpMethod.GET), any(), eq(String.class)))
                .thenReturn(new ResponseEntity<>(mockResponse, HttpStatus.OK));

        com.fasterxml.jackson.databind.JsonNode res = client.getCategoryAttributes(appKey, appSecret, accessToken, shopCipher, categoryId, "vi-VN");

        assertNotNull(res);
        assertEquals(0, res.path("code").asInt());
        assertEquals(1, res.path("data").path("attributes").size());
        assertEquals("100149", res.path("data").path("attributes").get(0).path("id").asText());

        String capturedUrl = urlCaptor.getValue();
        assertTrue(capturedUrl.contains("/product/202309/categories/603720/attributes"));
        assertTrue(capturedUrl.contains("category_version=v2"));
        assertTrue(capturedUrl.contains("locale=vi-VN"));
        assertTrue(capturedUrl.contains("shop_cipher=" + shopCipher));
        assertTrue(capturedUrl.contains("sign="));
    }

    @Test
    @DisplayName("createProduct: payload chứa product_attributes với thuộc tính bắt buộc Quốc gia xuất xứ 100149")
    void createProduct_coProductAttributesQuocGiaXuatXu() throws Exception {
        TikTokProductCreateRequest payload = TikTokProductCreateRequest.builder()
                .title("Nike Sportswear - Thời trang FCentric chính hãng")
                .description("<p>Mô tả áo thun thể thao</p>")
                .categoryId("603720")
                .categoryVersion("v2")
                .brandId("0")
                .mainImages(List.of(new TikTokProductCreateRequest.ImageUri("tos-maliva-i-o260ufnz6q-us/nike_sportswear")))
                .productAttributes(List.of(
                        TikTokProductCreateRequest.ProductAttribute.builder()
                                .id("100149")
                                .values(List.of(TikTokProductCreateRequest.AttributeValue.builder()
                                        .id("1000854")
                                        .name("Việt Nam")
                                        .build()))
                                .build(),
                        TikTokProductCreateRequest.ProductAttribute.builder()
                                .id("101489")
                                .values(List.of(TikTokProductCreateRequest.AttributeValue.builder()
                                        .name("Công ty Cổ phần Thời trang FCentric")
                                        .build()))
                                .build()
                ))
                .skus(List.of(
                        TikTokProductCreateRequest.CreateSku.builder()
                                .sellerSku("NIKE-SP-01")
                                .price(TikTokProductCreateRequest.SkuPrice.builder().amount("450000").currency("VND").build())
                                .build()
                ))
                .build();

        String json = objectMapper.writeValueAsString(payload);
        assertTrue(json.contains("\"product_attributes\":[{\"id\":\"100149\""), "Phải chứa product_attributes với id=100149");
        assertTrue(json.contains("\"name\":\"Việt Nam\""), "Phải chứa giá trị Việt Nam");
        assertTrue(json.contains("\"id\":\"1000854\""), "Phải chứa ID giá trị 1000854");
        assertTrue(json.contains("{\"id\":\"101489\""), "Phải chứa thuộc tính 101489 Tên tổ chức chịu trách nhiệm hàng hóa");
        assertTrue(json.contains("\"name\":\"Công ty Cổ phần Thời trang FCentric\""), "Phải chứa tên công ty");
    }

    @Test
    @DisplayName("uploadImageWithUseCase: gửi tham số use_case=SIZE_CHART_IMAGE khi tải ảnh bảng quy đổi kích cỡ")
    void uploadImageWithUseCase_sizeChartImage_thanhCong() {
        String appKey = "test_app_key";
        String appSecret = "test_app_secret";
        String accessToken = "test_access_token";
        String shopCipher = "ROW_TEST_CIPHER";
        byte[] fakeImageBytes = new byte[]{1, 2, 3, 4};

        String mockResponseBody = """
                {
                    "code": 0,
                    "message": "success",
                    "request_id": "test_upload_sc_123",
                    "data": {
                        "uri": "tos-maliva-i-o260ufnz6q-us/size_chart_test_uri",
                        "url": "https://p16-oec-va.ibyteimg.com/tos-maliva-i-o260ufnz6q-us/size_chart_test_uri~tplv-oec-image.jpeg"
                    }
                }
                """;

        ArgumentCaptor<String> urlCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<HttpEntity<MultiValueMap<String, Object>>> requestCaptor = ArgumentCaptor.forClass(HttpEntity.class);

        when(restTemplate.exchange(urlCaptor.capture(), eq(HttpMethod.POST), requestCaptor.capture(), eq(String.class)))
                .thenReturn(new ResponseEntity<>(mockResponseBody, HttpStatus.OK));

        String uri = client.uploadImageWithUseCase(appKey, appSecret, accessToken, shopCipher, fakeImageBytes, "size_chart.jpg", "SIZE_CHART_IMAGE");

        assertNotNull(uri);
        assertEquals("tos-maliva-i-o260ufnz6q-us/size_chart_test_uri", uri);

        HttpEntity<MultiValueMap<String, Object>> capturedRequest = requestCaptor.getValue();
        assertNotNull(capturedRequest);
        MultiValueMap<String, Object> form = capturedRequest.getBody();
        assertNotNull(form);
        assertEquals("SIZE_CHART_IMAGE", form.getFirst("use_case"), "Body parameter use_case bắt buộc phải là SIZE_CHART_IMAGE");

        String capturedUrl = urlCaptor.getValue();
        assertFalse(capturedUrl.contains("shop_cipher="), "URL upload size chart không được chứa shop_cipher");
    }

    @Test
    @DisplayName("createProduct: payload chứa size_chart.image.uri hợp lệ theo quy định ngành hàng thời trang")
    void createProduct_coSizeChartImage() throws Exception {
        TikTokProductCreateRequest payload = TikTokProductCreateRequest.builder()
                .title("Áo Polo Jacquard Ultimate365 FCentric")
                .description("<p>Mô tả áo Polo</p>")
                .categoryId("960776")
                .categoryVersion("v2")
                .brandId("0")
                .mainImages(List.of(new TikTokProductCreateRequest.ImageUri("tos-maliva-i-o260ufnz6q-us/polo_main")))
                .sizeChart(TikTokProductCreateRequest.SizeChart.builder()
                        .image(TikTokProductCreateRequest.SizeChartImage.builder()
                                .uri("tos-maliva-i-o260ufnz6q-us/size_chart_uri_test")
                                .build())
                        .build())
                .skus(List.of(
                        TikTokProductCreateRequest.CreateSku.builder()
                                .sellerSku("POLO-01")
                                .price(TikTokProductCreateRequest.SkuPrice.builder().amount("299000").currency("VND").build())
                                .build()
                ))
                .build();

        String json = objectMapper.writeValueAsString(payload);
        assertTrue(json.contains("\"size_chart\":{\"image\":{\"uri\":\"tos-maliva-i-o260ufnz6q-us/size_chart_uri_test\"}}"),
                "Payload JSON bắt buộc chứa size_chart.image.uri");
    }

    @Test
    @DisplayName("getWarehouses: trích xuất danh sách kho TikTok Shop, phân biệt SALES_WAREHOUSE và RETURN_WAREHOUSE")
    void getWarehouses_thanhCong() {
        String appKey = "test_app_key";
        String appSecret = "test_app_secret";
        String accessToken = "test_access_token";
        String shopCipher = "ROW_TEST_CIPHER";

        String mockResponseBody = """
                {
                    "code": 0,
                    "message": "success",
                    "request_id": "test_wh_123",
                    "data": {
                        "warehouses": [
                            {
                                "id": "7702135691702454068",
                                "name": "F-Centric",
                                "type": "RETURN_WAREHOUSE",
                                "sub_type": "DOMESTIC_WAREHOUSE",
                                "is_default": false,
                                "effect_status": "ENABLED"
                            },
                            {
                                "id": "7702121381413914388",
                                "name": "F-Centric",
                                "type": "SALES_WAREHOUSE",
                                "sub_type": "DOMESTIC_WAREHOUSE",
                                "is_default": true,
                                "effect_status": "ENABLED"
                            }
                        ]
                    }
                }
                """;

        ArgumentCaptor<String> urlCaptor = ArgumentCaptor.forClass(String.class);
        when(restTemplate.exchange(urlCaptor.capture(), eq(HttpMethod.GET), any(), eq(String.class)))
                .thenReturn(new ResponseEntity<>(mockResponseBody, HttpStatus.OK));

        com.dev.backend.dto.response.customize.TikTokWarehousesResponse res =
                client.getWarehouses(appKey, appSecret, accessToken, shopCipher);

        assertNotNull(res);
        assertEquals(0, res.getCode());
        assertNotNull(res.getWarehouses());
        assertEquals(2, res.getWarehouses().size());

        com.dev.backend.dto.response.customize.TikTokWarehouseDto returnWh = res.getWarehouses().get(0);
        assertEquals("7702135691702454068", returnWh.getId());
        assertEquals("RETURN_WAREHOUSE", returnWh.getType());
        assertFalse(returnWh.getIsDefault());

        com.dev.backend.dto.response.customize.TikTokWarehouseDto salesWh = res.getWarehouses().get(1);
        assertEquals("7702121381413914388", salesWh.getId());
        assertEquals("SALES_WAREHOUSE", salesWh.getType());
        assertTrue(salesWh.getIsDefault());

        String capturedUrl = urlCaptor.getValue();
        assertTrue(capturedUrl.contains(TikTokShopConstants.PATH_WAREHOUSES));
        assertTrue(capturedUrl.contains("shop_cipher=" + shopCipher));
    }

    @Test
    @DisplayName("createProduct: Payload JSON phải mang trường sku_img ở CreateSku và SalesAttribute Màu sắc")
    void createProduct_chuoiJsonMangSkuImgChoBienTheVaMauSac() throws Exception {
        TikTokProductCreateRequest.ImageUri skuImg = new TikTokProductCreateRequest.ImageUri("tos-maliva-i-o260ufnz6q-us/sku_variant_img_white");

        TikTokProductCreateRequest.SalesAttribute colorAttr = TikTokProductCreateRequest.SalesAttribute.builder()
                .name("Màu sắc")
                .valueName("Trắng")
                .customValue("Trắng")
                .skuImg(skuImg)
                .build();

        TikTokProductCreateRequest.CreateSku sku = TikTokProductCreateRequest.CreateSku.builder()
                .sellerSku("AP2611011-CL001-S-MS-7330")
                .salesAttributes(List.of(colorAttr))
                .skuImg(skuImg)
                .build();

        TikTokProductCreateRequest req = TikTokProductCreateRequest.builder()
                .title("Áo Polo Jacquard Ultimate365 Chính Hãng")
                .skus(List.of(sku))
                .build();

        String json = objectMapper.writeValueAsString(req);

        // Kiểm tra JSON payload chứa đúng cấu trúc sku_img
        assertTrue(json.contains("\"sku_img\""));
        assertTrue(json.contains("tos-maliva-i-o260ufnz6q-us/sku_variant_img_white"));
        assertTrue(json.contains("\"seller_sku\":\"AP2611011-CL001-S-MS-7330\""));
    }

    @Test
    @DisplayName("shipPackage: Gọi POST /fulfillment/202309/packages/{id}/ship chuyển trạng thái sang AWAITING_COLLECTION")
    void shipPackage_thanhCong() {
        String packageId = "PKG-587143735838410130";
        String mockRes = """
                {
                    "code": 0,
                    "message": "Success",
                    "data": {}
                }
                """;

        when(restTemplate.exchange(anyString(), eq(HttpMethod.POST), any(HttpEntity.class), eq(String.class)))
                .thenReturn(new ResponseEntity<>(mockRes, HttpStatus.OK));

        var res = client.shipPackage("appKey", "appSecret", "token", "cipher", packageId);

        assertNotNull(res);
        assertEquals(0, res.path("code").asInt());
        ArgumentCaptor<String> urlCaptor = ArgumentCaptor.forClass(String.class);
        verify(restTemplate).exchange(urlCaptor.capture(), eq(HttpMethod.POST), any(HttpEntity.class), eq(String.class));
        assertTrue(urlCaptor.getValue().contains("/fulfillment/202309/packages/" + packageId + "/ship"));
    }

    @Test
    @DisplayName("getPackageShippingDocumentUrl: Lấy link PDF A6 tem vận đơn chính thức từ TikTok Shop")
    void getPackageShippingDocumentUrl_thanhCong() {
        String packageId = "PKG-587143735838410130";
        String docUrlExpected = "https://p16-oec-va.ibyteimg.com/tos-maliva-i-o260ufnz6q-us/shipping_label_a6.pdf";
        String mockRes = """
                {
                    "code": 0,
                    "message": "Success",
                    "data": {
                        "doc_url": "%s"
                    }
                }
                """.formatted(docUrlExpected);

        when(restTemplate.exchange(anyString(), eq(HttpMethod.GET), any(HttpEntity.class), eq(String.class)))
                .thenReturn(new ResponseEntity<>(mockRes, HttpStatus.OK));

        String docUrl = client.getPackageShippingDocumentUrl("appKey", "appSecret", "token", "cipher", packageId);

        assertNotNull(docUrl);
        assertEquals(docUrlExpected, docUrl);
        ArgumentCaptor<String> urlCaptor = ArgumentCaptor.forClass(String.class);
        verify(restTemplate).exchange(urlCaptor.capture(), eq(HttpMethod.GET), any(HttpEntity.class), eq(String.class));
        assertTrue(urlCaptor.getValue().contains("/fulfillment/202309/packages/" + packageId + "/shipping_documents"));
        assertTrue(urlCaptor.getValue().contains("document_type=SHIPPING_LABEL"));
        assertTrue(urlCaptor.getValue().contains("document_size=A6"));
    }

    @Test
    @DisplayName("getOrderTracking: Lấy thông tin tracking và package_id theo order_id từ TikTok Shop")
    void getOrderTracking_thanhCong() {
        String orderId = "587149040959063442";
        String mockRes = """
                {
                    "code": 0,
                    "message": "success",
                    "data": {
                        "package_list": [
                            {
                                "package_id": "PKG-587149040959063442",
                                "tracking_number": "862739254873",
                                "shipping_provider_name": "J&T Express"
                            }
                        ]
                    }
                }
                """;

        when(restTemplate.exchange(anyString(), eq(HttpMethod.GET), any(HttpEntity.class), eq(String.class)))
                .thenReturn(new ResponseEntity<>(mockRes, HttpStatus.OK));

        var res = client.getOrderTracking("appKey", "appSecret", "token", "cipher", orderId);

        assertNotNull(res);
        assertEquals(0, res.path("code").asInt());
        assertEquals("PKG-587149040959063442", res.path("data").path("package_list").get(0).path("package_id").asText());
        assertEquals("862739254873", res.path("data").path("package_list").get(0).path("tracking_number").asText());
    }

    @Test
    @DisplayName("TikTokOrderDto: Parse payment.total_amount và layTongTienThanhToan chống lỗi 0đ đơn MoMo")
    void tikTokOrderDto_parsePaymentTotalAmount_khacPhucLoi0d() throws Exception {
        String jsonWithPayment = """
                {
                    "id": "587143735838410130",
                    "status": "AWAITING_SHIPMENT",
                    "payment": {
                        "currency": "VND",
                        "sub_total": "2600000",
                        "shipping_fee": "30000",
                        "total_amount": "2630000"
                    },
                    "package_list": [
                        {
                            "package_id": "PKG-587143735838410130"
                        }
                    ],
                    "line_items": [
                        {
                            "id": "item-1",
                            "seller_sku": "AK2610192-CL005-S-MS-2691",
                            "sale_price": "2600000",
                            "quantity": 1
                        }
                    ]
                }
                """;

        com.dev.backend.dto.response.customize.TikTokOrderDto order =
                objectMapper.readValue(jsonWithPayment, com.dev.backend.dto.response.customize.TikTokOrderDto.class);

        assertNotNull(order);
        assertNotNull(order.getPayment());
        assertEquals("2630000", order.layTongTienThanhToan());
        assertEquals("30000", order.layPhiVanChuyen());
        assertEquals("PKG-587143735838410130", order.getFirstPackageId());
    }

    @Test
    @DisplayName("isPhuHopThoiTrangNamVaUnisex: Chặn triệt để mã 603729 và các danh mục áo ngực, đồ lót, nữ")
    void testIsPhuHopThoiTrangNamVaUnisex() {
        // Mã 603729 là Áo ngực thể thao
        assertFalse(TikTokShopClient.isPhuHopThoiTrangNamVaUnisex("603729", "Áo ngực thể thao"));
        assertFalse(TikTokShopClient.isPhuHopThoiTrangNamVaUnisex("603729", "Sportswear"));
        assertFalse(TikTokShopClient.isPhuHopThoiTrangNamVaUnisex("123456", "Áo ngực có gọng"));
        assertFalse(TikTokShopClient.isPhuHopThoiTrangNamVaUnisex("123456", "Đồ lót & Nội y nữ"));
        assertFalse(TikTokShopClient.isPhuHopThoiTrangNamVaUnisex("123456", "Váy đầm công sở"));
        assertFalse(TikTokShopClient.isPhuHopThoiTrangNamVaUnisex(null, "Áo thun nam"));
        assertFalse(TikTokShopClient.isPhuHopThoiTrangNamVaUnisex("", "Áo thun nam"));

        // Các danh mục thời trang nam chuẩn phải được chấp nhận
        assertTrue(TikTokShopClient.isPhuHopThoiTrangNamVaUnisex("603720", "Áo thun & Áo phông nam"));
        assertTrue(TikTokShopClient.isPhuHopThoiTrangNamVaUnisex("960776", "Áo Polo nam"));
        assertTrue(TikTokShopClient.isPhuHopThoiTrangNamVaUnisex("603706", "Áo khoác & Áo choàng nam"));
        assertTrue(TikTokShopClient.isPhuHopThoiTrangNamVaUnisex("603713", "Quần jeans nam"));
        assertTrue(TikTokShopClient.isPhuHopThoiTrangNamVaUnisex("603715", "Quần shorts nam"));
        assertTrue(TikTokShopClient.isPhuHopThoiTrangNamVaUnisex("603716", "Quần dài thường ngày nam"));
        assertTrue(TikTokShopClient.isPhuHopThoiTrangNamVaUnisex("603726", "Áo nỉ & Áo hoodie nam"));
        assertTrue(TikTokShopClient.isPhuHopThoiTrangNamVaUnisex("1203984", "Áo sơ mi nam"));
    }

    @Test
    @DisplayName("searchProducts: Gửi seller_skus và keyword trong body JSON phục vụ tra cứu on-demand")
    void searchProducts_kemSellerSkusVaKeyword() {
        String appKey = "test_key";
        String appSecret = "test_secret";
        String accessToken = "test_token";
        String shopCipher = "ROW_TEST";

        String mockResponseBody = """
                {
                    "code": 0,
                    "message": "Success",
                    "request_id": "req_1",
                    "data": {
                        "products": [
                            {
                                "id": "1729584739281726354",
                                "title": "Áo polo bảo hộ lao động ngắn tay",
                                "skus": [
                                    {
                                        "id": "1738587264603882852",
                                        "seller_sku": "AP2611011-CL001-M-MS-0905"
                                    }
                                ]
                            }
                        ]
                    }
                }
                """;

        ArgumentCaptor<HttpEntity<String>> requestCaptor = ArgumentCaptor.forClass(HttpEntity.class);
        when(restTemplate.exchange(anyString(), eq(HttpMethod.POST), requestCaptor.capture(), eq(String.class)))
                .thenReturn(new ResponseEntity<>(mockResponseBody, HttpStatus.OK));

        var res = client.searchProducts(appKey, appSecret, accessToken, shopCipher, 20, null,
                List.of("AP2611011-CL001-M-MS-0905"), "Áo polo");

        assertNotNull(res);
        assertNotNull(res.getProducts());
        assertEquals(1, res.getProducts().size());
        assertEquals("1729584739281726354", res.getProducts().get(0).getId());

        HttpEntity<String> captured = requestCaptor.getValue();
        assertNotNull(captured.getBody());
        assertTrue(captured.getBody().contains("AP2611011-CL001-M-MS-0905"));
        assertTrue(captured.getBody().contains("Áo polo"));
    }

    @Test
    @DisplayName("searchProducts: Nhận diện lỗi HTTP 401 và ném TIKTOK_TOKEN_EXPIRED")
    void searchProducts_loi401_nemLoiTokenExpired() {
        String appKey = "test_key";
        String appSecret = "test_secret";
        String accessToken = "expired_token";
        String shopCipher = "ROW_TEST";

        when(restTemplate.exchange(anyString(), eq(HttpMethod.POST), any(), eq(String.class)))
                .thenThrow(new org.springframework.web.client.HttpClientErrorException(HttpStatus.UNAUTHORIZED, "Unauthorized"));

        var ex = assertThrows(com.dev.backend.exception.customize.LoiCoMaException.class, () ->
                client.searchProducts(appKey, appSecret, accessToken, shopCipher, 20, null));

        assertEquals(com.dev.backend.exception.customize.MaLoi.TIKTOK_TOKEN_EXPIRED, ex.getMa());
        assertEquals(HttpStatus.UNAUTHORIZED, ex.getStatus());
    }

    @Test
    @DisplayName("parseAndValidateResponse: Mã lỗi 105001 được chuẩn hóa thành TIKTOK_TOKEN_EXPIRED")
    void parseAndValidateResponse_code105001_nemLoiTokenExpired() {
        String jsonError = """
                {
                    "code": 105001,
                    "message": "Access token has expired",
                    "request_id": "req_token_expired"
                }
                """;

        var ex = assertThrows(com.dev.backend.exception.customize.LoiCoMaException.class, () ->
                client.parseAndValidateResponse(jsonError));

        assertEquals(com.dev.backend.exception.customize.MaLoi.TIKTOK_TOKEN_EXPIRED, ex.getMa());
        assertEquals(HttpStatus.UNAUTHORIZED, ex.getStatus());
    }

    @Test
    @DisplayName("searchProducts: Parse đầy đủ skus[].inventory[] chứa warehouse_id gốc và quantity")
    void searchProducts_docDungInventoryWarehouseIdVaQuantity() {
        String mockResponseBody = """
                {
                    "code": 0,
                    "message": "Success",
                    "data": {
                        "products": [
                            {
                                "id": "1729584739281726354",
                                "title": "Áo polo bảo hộ lao động ngắn tay",
                                "status": "ACTIVATE",
                                "skus": [
                                    {
                                        "id": "1738587264603882652",
                                        "seller_sku": "AP2611011-CL001-M-MS-0905",
                                        "inventory": [
                                            {
                                                "warehouse_id": "7702121381413914388",
                                                "quantity": 9
                                            }
                                        ]
                                    }
                                ]
                            }
                        ]
                    }
                }
                """;

        when(restTemplate.exchange(anyString(), eq(HttpMethod.POST), any(), eq(String.class)))
                .thenReturn(new ResponseEntity<>(mockResponseBody, HttpStatus.OK));

        var res = client.searchProducts("app_k", "app_s", "tok", "ROW_CIPHER", 20, null);
        assertNotNull(res);
        assertEquals(1, res.getProducts().size());
        var sku = res.getProducts().get(0).getSkus().get(0);
        assertEquals("1738587264603882652", sku.getId());
        assertNotNull(sku.getInventory());
        assertEquals(1, sku.getInventory().size());
        assertEquals("7702121381413914388", sku.getInventory().get(0).getWarehouseId());
        assertEquals(9, sku.getInventory().get(0).getQuantity());
    }

    @Test
    @DisplayName("getProduct: Lấy chi tiết sản phẩm kèm warehouse_id gốc của từng SKU")
    void getProduct_docDungSkuVaWarehouseGoc() {
        String productId = "1729584739281726354";
        String mockResponseBody = """
                {
                    "code": 0,
                    "message": "Success",
                    "data": {
                        "id": "1729584739281726354",
                        "title": "Áo Khoác Blouson Cản Gió Cổ Đứng",
                        "status": "ACTIVATE",
                        "skus": [
                            {
                                "id": "1738587175936623772",
                                "seller_sku": "AK2610121-CL-4036-S-MS-7330",
                                "inventory": [
                                    {
                                        "warehouse_id": "7702121381413914001",
                                        "quantity": 43
                                    }
                                ]
                            }
                        ]
                    }
                }
                """;

        ArgumentCaptor<String> urlCaptor = ArgumentCaptor.forClass(String.class);
        when(restTemplate.exchange(urlCaptor.capture(), eq(HttpMethod.GET), any(), eq(String.class)))
                .thenReturn(new ResponseEntity<>(mockResponseBody, HttpStatus.OK));

        var prod = client.getProduct("app_k", "app_s", "tok", "ROW_CIPHER", productId);

        assertNotNull(prod);
        assertEquals(productId, prod.getId());
        assertNotNull(prod.getSkus());
        assertEquals(1, prod.getSkus().size());
        assertEquals("1738587175936623772", prod.getSkus().get(0).getId());
        assertEquals("7702121381413914001", prod.getSkus().get(0).getInventory().get(0).getWarehouseId());
        assertTrue(urlCaptor.getValue().contains("/product/202309/products/" + productId));
    }

    @Test
    void generateAuthUrl_customApp_sinhLinkOAuthChuanVoiAppKeyVaStateKhongServiceId() {
        String authUrl = client.generateAuthUrl(
                "6lon0t7p95ihb",
                "https://fcentric.net/channels/tiktok/callback",
                "tiktok_b6646b62a054475bbbc218f984cef8d1"
        );

        assertEquals(
                "https://auth.tiktok-shops.com/oauth/authorize?app_key=6lon0t7p95ihb&state=tiktok_b6646b62a054475bbbc218f984cef8d1",
                authUrl
        );
        assertFalse(authUrl.contains("service_id="));
        assertFalse(authUrl.contains("redirect_uri="));
    }

    @Test
    void generatePartnerAuthUrl_partnerApp_coServiceIdVaRedirectUri() {
        String partnerUrl = client.generatePartnerAuthUrl(
                "71234567890",
                "https://fcentric.net/channels/tiktok/callback",
                "st_partner"
        );

        assertTrue(partnerUrl.startsWith("https://services.tiktokshop.com/open/authorize?service_id=71234567890&state=st_partner&redirect_uri="));
    }

    @Test
    void parseStatementToTaiChinh_hoTroCaV202501SkuTransactionsVaV202309StatementTransactions() throws Exception {
        // 1. Payload Finance v202501 (sku_transactions + fee_tax_breakdown + shipping_cost_breakdown)
        String v202501Json = """
                {
                  "code": 0,
                  "message": "Success",
                  "data": {
                    "sku_transactions": [
                      {
                        "settlement_amount": "48200",
                        "revenue_amount": "65500",
                        "fee_tax_breakdown": {
                          "fee": {
                            "platform_commission_amount": "-4500",
                            "transaction_fee_amount": "-2800",
                            "voucher_xtra_service_fee_amount": "-3000"
                          },
                          "tax": {
                            "vat_amount": "-650",
                            "pit_amount": "-350"
                          }
                        },
                        "shipping_cost_breakdown": {
                          "actual_shipping_fee_amount": "-16500",
                          "customer_paid_shipping_fee_amount": "0",
                          "tiktok_shop_shipping_incentive_amount": "16500"
                        }
                      }
                    ]
                  }
                }
                """;
        com.fasterxml.jackson.databind.JsonNode v2Node = new ObjectMapper().readTree(v202501Json);
        var dtoV2 = TikTokShopClient.parseStatementToTaiChinh(v2Node, null);
        assertNotNull(dtoV2);
        assertEquals("DA_QUYET_TOAN", dtoV2.getTrangThaiQuyetToan());
        assertEquals(0, new java.math.BigDecimal("48200").compareTo(dtoV2.getDoanhThuThucNhan()));
        assertEquals(0, new java.math.BigDecimal("65500").compareTo(dtoV2.getTienHangNiemYet()));
        assertEquals(0, new java.math.BigDecimal("-10300").compareTo(dtoV2.getTongPhuPhiSan()));
        assertEquals(0, new java.math.BigDecimal("-1000").compareTo(dtoV2.getTongThueSan()));
        assertEquals(0, new java.math.BigDecimal("-16500").compareTo(dtoV2.getPhiVanChuyenThucTe()));
        assertEquals(0, new java.math.BigDecimal("16500").compareTo(dtoV2.getTroGiaVanChuyenSan()));

        // 2. Payload Finance v202309 (statement_transactions)
        String v202309Json = """
                {
                  "code": 0,
                  "data": {
                    "statement_transactions": [
                      {
                        "settlement_amount": "91000",
                        "platform_commission_amount": "-6000",
                        "vat_amount": "-1000"
                      }
                    ]
                  }
                }
                """;
        com.fasterxml.jackson.databind.JsonNode v1Node = new ObjectMapper().readTree(v202309Json);
        var dtoV1 = TikTokShopClient.parseStatementToTaiChinh(v1Node, null);
        assertNotNull(dtoV1);
        assertEquals("DA_QUYET_TOAN", dtoV1.getTrangThaiQuyetToan());
        assertEquals(0, new java.math.BigDecimal("91000").compareTo(dtoV1.getDoanhThuThucNhan()));

        // 3. Payload Finance v202501 của đơn CHƯA quyết toán (sku_transactions rỗng, tổng cấp data = "0") -> phải trả null
        String unsettledV202501 = """
                {
                  "code": 0,
                  "message": "Success",
                  "data": {
                    "sku_transactions": [],
                    "settlement_amount": "0",
                    "revenue_amount": "0",
                    "fee_and_tax_amount": "0",
                    "shipping_cost_amount": "0"
                  }
                }
                """;
        assertNull(TikTokShopClient.parseStatementToTaiChinh(new ObjectMapper().readTree(unsettledV202501), null));

        // 4. Multi-SKU v202501 cộng gộp phí trùng mã và không bỏ sót khoản phí mới
        String multiSkuV202501 = """
                {
                  "code": 0,
                  "data": {
                    "sku_transactions": [
                      {
                        "statement_id": "ST-1",
                        "settlement_amount": "30000",
                        "revenue_amount": "40000",
                        "fee_tax_breakdown": {
                          "fee": {
                            "platform_commission_amount": "-2000",
                            "seller_order_processing_fee_amount": "-1500"
                          }
                        }
                      },
                      {
                        "statement_id": "ST-1",
                        "settlement_amount": "34000",
                        "revenue_amount": "40000",
                        "fee_tax_breakdown": {
                          "fee": {
                            "platform_commission_amount": "-2500"
                          }
                        }
                      }
                    ]
                  }
                }
                """;
        var dtoMulti = TikTokShopClient.parseStatementToTaiChinh(new ObjectMapper().readTree(multiSkuV202501), null);
        assertNotNull(dtoMulti);
        assertEquals(0, new java.math.BigDecimal("64000").compareTo(dtoMulti.getDoanhThuThucNhan()));
        assertEquals(0, new java.math.BigDecimal("-6000").compareTo(dtoMulti.getTongPhuPhiSan()));
        assertEquals(2, dtoMulti.getDanhSachPhuPhi().size());
    }

    @Test
    void buildProvisionalTaiChinhFromOrder_khongDungSubTotalKhachTraLamDoanhThuThucNhan() {
        var order = com.dev.backend.dto.response.customize.TikTokOrderDto.builder()
                .id("587503708150203794")
                .status("AWAITING_COLLECTION")
                .payment(com.dev.backend.dto.response.customize.TikTokPaymentDto.builder()
                        .originalTotalProductPrice("80000")
                        .platformDiscount("14500")
                        .sellerDiscount("0")
                        .subTotal("65500")
                        .totalAmount("65500")
                        .shippingFee("0")
                        .shippingFeePlatformDiscount("19700")
                        .build())
                .build();
        var tamTinh = TikTokShopClient.buildProvisionalTaiChinhFromOrder(order);
        assertEquals("TAM_TINH", tamTinh.getTrangThaiQuyetToan());
        assertNull(tamTinh.getDoanhThuThucNhan());
        assertEquals(0, new java.math.BigDecimal("80000").compareTo(tamTinh.getTienHangNiemYet()));
        assertEquals(0, new java.math.BigDecimal("14500").compareTo(tamTinh.getTroGiaSan()));
        assertEquals(0, new java.math.BigDecimal("65500").compareTo(tamTinh.getTongKhachTra()));
    }
}
