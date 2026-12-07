package com.dev.backend.services.shopee;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.RestTemplate;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ShopeeClientTest {

    @Mock
    private RestTemplate restTemplate;

    private final ObjectMapper objectMapper = new ObjectMapper();

    private ShopeeClient client;

    @BeforeEach
    void setUp() {
        client = new ShopeeClient(1253449L, "mock_partner_key", 10001L, "test_token", true);
        ReflectionTestUtils.setField(client, "restTemplate", restTemplate);
        ReflectionTestUtils.setField(client, "objectMapper", objectMapper);
    }

    @Test
    @DisplayName("uploadImage: Mock credentials trả về mock image_id")
    void uploadImage_mockCredentials() {
        byte[] bytes = new byte[]{1, 2, 3};
        JsonNode res = client.uploadImage(bytes, "test.jpg");

        assertNotNull(res);
        assertEquals("", res.path("error").asText());
        String imgId = res.path("response").path("image_info").path("image_id").asText();
        assertNotNull(imgId);
        assertTrue(imgId.startsWith("vn-11134207-mock-"));
    }

    @Test
    @DisplayName("getLogisticsChannelList: Mock credentials trả về danh sách kênh bưu cục mặc định")
    void getLogisticsChannelList_mockCredentials() {
        JsonNode res = client.getLogisticsChannelList();

        assertNotNull(res);
        assertEquals("", res.path("error").asText());
        JsonNode channels = res.path("response").path("logistics_channel_list");
        assertTrue(channels.isArray());
        assertFalse(channels.isEmpty());
        assertEquals(80001L, channels.get(0).path("logistics_channel_id").asLong());
        assertTrue(channels.get(0).path("enabled").asBoolean());
    }

    @Test
    @DisplayName("getCategoryList: Mock credentials trả về danh mục thời trang")
    void getCategoryList_mockCredentials() {
        JsonNode res = client.getCategoryList("vi");

        assertNotNull(res);
        assertEquals("", res.path("error").asText());
        JsonNode catList = res.path("response").path("category_list");
        assertTrue(catList.isArray());
        assertEquals(100017L, catList.get(0).path("category_id").asLong());
    }

    @Test
    @DisplayName("addItem: Mock credentials sinh item_id ngẫu nhiên")
    void addItem_mockCredentials() {
        Map<String, Object> body = Map.of(
                "item_name", "Áo Polo Nam Thể Thao FCentric",
                "original_price", 250000.0,
                "category_id", 100017L
        );
        JsonNode res = client.addItem(body);

        assertNotNull(res);
        assertEquals("", res.path("error").asText());
        long itemId = res.path("response").path("item_id").asLong();
        assertTrue(itemId > 0);
    }

    @Test
    @DisplayName("initTierVariation: Mock credentials sinh model_id_list cho các biến thể")
    void initTierVariation_mockCredentials() {
        Map<String, Object> body = Map.of(
                "item_id", 1000101L,
                "tier_variation", List.of(Map.of("name", "Màu sắc", "options", List.of(Map.of("option", "Đen")))),
                "model", List.of(
                        Map.of("tier_index", List.of(0), "normal_price", 250000.0, "stock", 50, "model_sku", "POLO-BLK")
                )
        );
        JsonNode res = client.initTierVariation(body);

        assertNotNull(res);
        assertEquals("", res.path("error").asText());
        JsonNode modelList = res.path("response").path("model_id_list");
        assertTrue(modelList.isArray());
        assertEquals(1, modelList.size());
        assertEquals(2000001L, modelList.get(0).path("model_id").asLong());
    }

    @Test
    @DisplayName("addItem: Gọi API thật sinh URL chứa partner_id, shop_id, sign và gửi POST JSON")
    void addItem_realCall() {
        ShopeeClient realClient = new ShopeeClient(1253449L, "real_partner_key_1234567890abcdef", 99999L, "token_xyz", true);
        ReflectionTestUtils.setField(realClient, "restTemplate", restTemplate);
        ReflectionTestUtils.setField(realClient, "objectMapper", objectMapper);

        String mockResponse = "{\"error\": \"\", \"message\": \"success\", \"response\": {\"item_id\": 777888}}";
        when(restTemplate.postForEntity(anyString(), any(HttpEntity.class), eq(String.class)))
                .thenReturn(ResponseEntity.ok(mockResponse));

        Map<String, Object> body = Map.of("item_name", "Áo Thun FCentric", "original_price", 199000.0);
        JsonNode res = realClient.addItem(body);

        assertNotNull(res);
        assertEquals(777888L, res.path("response").path("item_id").asLong());

        ArgumentCaptor<String> urlCaptor = ArgumentCaptor.forClass(String.class);
        verify(restTemplate).postForEntity(urlCaptor.capture(), any(HttpEntity.class), eq(String.class));
        String calledUrl = urlCaptor.getValue();
        assertTrue(calledUrl.contains("partner_id=1253449"));
        assertTrue(calledUrl.contains("shop_id=99999"));
        assertTrue(calledUrl.contains("sign="));
        assertTrue(calledUrl.contains("/api/v2/product/add_item"));
    }

    @Test
    @DisplayName("updateStock: Gửi request chứa seller_stock chuẩn OpenAPI v2")
    @SuppressWarnings("unchecked")
    void updateStock_realCall_usesSellerStock() {
        ShopeeClient realClient = new ShopeeClient(1253449L, "real_partner_key_1234567890abcdef", 99999L, "token_xyz", true);
        ReflectionTestUtils.setField(realClient, "restTemplate", restTemplate);
        ReflectionTestUtils.setField(realClient, "objectMapper", objectMapper);

        String mockResponse = "{\"error\": \"\", \"message\": \"success\"}";
        when(restTemplate.postForEntity(anyString(), any(HttpEntity.class), eq(String.class)))
                .thenReturn(ResponseEntity.ok(mockResponse));

        JsonNode res = realClient.updateStock(888L, 999L, 25);
        assertNotNull(res);

        ArgumentCaptor<HttpEntity> entityCaptor = ArgumentCaptor.forClass(HttpEntity.class);
        verify(restTemplate).postForEntity(anyString(), entityCaptor.capture(), eq(String.class));

        Map<String, Object> sentBody = (Map<String, Object>) entityCaptor.getValue().getBody();
        assertNotNull(sentBody);
        assertEquals(888L, sentBody.get("item_id"));
        List<Map<String, Object>> stockList = (List<Map<String, Object>>) sentBody.get("stock_list");
        assertNotNull(stockList);
        assertEquals(1, stockList.size());
        assertEquals(999L, stockList.get(0).get("model_id"));
        List<Map<String, Object>> sellerStock = (List<Map<String, Object>>) stockList.get(0).get("seller_stock");
        assertNotNull(sellerStock);
        assertEquals(25, sellerStock.get(0).get("stock"));
    }

    @Test
    @DisplayName("updateStockBatch: Chuẩn hóa normal_stock thành seller_stock chuẩn OpenAPI v2")
    @SuppressWarnings("unchecked")
    void updateStockBatch_normalizesNormalStockToSellerStock() {
        ShopeeClient realClient = new ShopeeClient(1253449L, "real_partner_key_1234567890abcdef", 99999L, "token_xyz", true);
        ReflectionTestUtils.setField(realClient, "restTemplate", restTemplate);
        ReflectionTestUtils.setField(realClient, "objectMapper", objectMapper);

        String mockResponse = "{\"error\": \"\", \"message\": \"success\"}";
        when(restTemplate.postForEntity(anyString(), any(HttpEntity.class), eq(String.class)))
                .thenReturn(ResponseEntity.ok(mockResponse));

        Map<String, Object> legacyStockItem = Map.of("model_id", 101L, "normal_stock", 40);
        JsonNode res = realClient.updateStockBatch(555L, List.of(legacyStockItem));
        assertNotNull(res);

        ArgumentCaptor<HttpEntity> entityCaptor = ArgumentCaptor.forClass(HttpEntity.class);
        verify(restTemplate, atLeastOnce()).postForEntity(anyString(), entityCaptor.capture(), eq(String.class));

        Map<String, Object> sentBody = (Map<String, Object>) entityCaptor.getValue().getBody();
        assertNotNull(sentBody);
        List<Map<String, Object>> stockList = (List<Map<String, Object>>) sentBody.get("stock_list");
        assertNotNull(stockList);
        List<Map<String, Object>> sellerStock = (List<Map<String, Object>>) stockList.get(0).get("seller_stock");
        assertNotNull(sellerStock);
        assertEquals(40, sellerStock.get(0).get("stock"));
    }

    @Test
    @DisplayName("getAttributeTree: Mock credentials trả về mảng attribute_tree_list")
    void getAttributeTree_mockCredentials() {
        JsonNode res = client.getAttributeTree(101758L);
        assertNotNull(res);
        assertEquals("", res.path("error").asText());
        assertTrue(res.path("response").path("attribute_tree_list").isArray());
    }

    @Test
    @DisplayName("deleteItem: Mock credentials trả về success")
    void deleteItem_mockCredentials() {
        JsonNode res = client.deleteItem(12345L);
        assertNotNull(res);
        assertEquals("", res.path("error").asText());
    }

    @Test
    @DisplayName("laJsonLoiShopee: Nhận diện payload JSON lỗi logistics.shipping_document_should_print_first và chấp nhận %PDF")
    void laJsonLoiShopee_nhanDienDungPayloadLoiShippingDocumentShouldPrintFirstVaChapNhanPdf() {
        String errJson = "{\"error\":\"logistics.shipping_document_should_print_first\",\"message\":\"The package should print first. Detail: these orders: 261118MS884CUY should print\"}";
        assertTrue(ShopeeClient.laJsonLoiShopee(errJson.getBytes(java.nio.charset.StandardCharsets.UTF_8)));

        byte[] fakePdf = "%PDF-1.4\n1 0 obj\n<< /Type /Catalog >>".getBytes(java.nio.charset.StandardCharsets.ISO_8859_1);
        assertFalse(ShopeeClient.laJsonLoiShopee(fakePdf));
        assertFalse(ShopeeClient.laJsonLoiShopee(null));
    }

    @Test
    @DisplayName("updateStock: Hỗ trợ truyền location_id trong seller_stock khi Shopee bật đa kho")
    @SuppressWarnings("unchecked")
    void updateStock_voiLocationId_guiSellerStockKemLocationId() {
        ShopeeClient realClient = new ShopeeClient(1253449L, "real_partner_key_1234567890abcdef", 99999L, "token_xyz", true);
        ReflectionTestUtils.setField(realClient, "restTemplate", restTemplate);
        ReflectionTestUtils.setField(realClient, "objectMapper", objectMapper);

        when(restTemplate.postForEntity(anyString(), any(HttpEntity.class), eq(String.class)))
                .thenReturn(ResponseEntity.ok("{\"error\":\"\",\"message\":\"success\"}"));

        JsonNode res = realClient.updateStock(888L, 999L, 25, "VN1001");
        assertNotNull(res);

        ArgumentCaptor<HttpEntity> entityCaptor = ArgumentCaptor.forClass(HttpEntity.class);
        verify(restTemplate).postForEntity(anyString(), entityCaptor.capture(), eq(String.class));
        Map<String, Object> sentBody = (Map<String, Object>) entityCaptor.getValue().getBody();
        List<Map<String, Object>> stockList = (List<Map<String, Object>>) sentBody.get("stock_list");
        List<Map<String, Object>> sellerStock = (List<Map<String, Object>>) stockList.get(0).get("seller_stock");
        assertEquals("VN1001", sellerStock.get(0).get("location_id"));
        assertEquals(25, sellerStock.get(0).get("stock"));
    }

    @Test
    @DisplayName("downloadShippingDocument: Dừng sớm khi createShippingDocument lỗi, không spam getShippingDocumentResult")
    void downloadShippingDocument_dungSomKhiCreateDocLoi_khongSpamPolling() {
        ShopeeClient realClient = new ShopeeClient(1253449L, "real_partner_key_1234567890abcdef", 99999L, "token_xyz", true);
        ReflectionTestUtils.setField(realClient, "restTemplate", restTemplate);
        ReflectionTestUtils.setField(realClient, "objectMapper", objectMapper);

        when(restTemplate.exchange(contains("/api/v2/logistics/get_tracking_number"), eq(HttpMethod.GET), any(), eq(String.class)))
                .thenReturn(ResponseEntity.ok("{\"error\":\"logistics.order_not_shipped\",\"message\":\"not shipped\"}"));
        when(restTemplate.postForEntity(contains("/api/v2/logistics/create_shipping_document"), any(), eq(String.class)))
                .thenReturn(ResponseEntity.ok("{\"error\":\"logistics.package_cannot_print\",\"message\":\"cannot print\"}"));

        byte[] bytes = realClient.downloadShippingDocument(
                "1253449", "real_partner_key_1234567890abcdef", "token_xyz", "99999", "261121TEST", true, true);

        assertEquals(0, bytes.length);
        verify(restTemplate, times(1)).exchange(contains("/get_tracking_number"), eq(HttpMethod.GET), any(), eq(String.class));
        verify(restTemplate, never()).postForEntity(contains("/get_shipping_document_result"), any(), eq(String.class));
        verify(restTemplate, never()).exchange(contains("/download_shipping_document"), eq(HttpMethod.POST), any(), eq(byte[].class));
    }

    @Test
    @DisplayName("downloadShippingDocument: Khi đã chuẩn bị hàng thì bỏ qua ship_order và tải thành công khi READY")
    void downloadShippingDocument_khiDaChuanBiHang_boQuaShipOrderVaTaiPdf() {
        ShopeeClient realClient = new ShopeeClient(1253449L, "real_partner_key_1234567890abcdef", 99999L, "token_xyz", true);
        ReflectionTestUtils.setField(realClient, "restTemplate", restTemplate);
        ReflectionTestUtils.setField(realClient, "objectMapper", objectMapper);

        when(restTemplate.exchange(contains("/api/v2/logistics/get_tracking_number"), eq(HttpMethod.GET), any(), eq(String.class)))
                .thenReturn(ResponseEntity.ok("{\"error\":\"\",\"response\":{\"tracking_number\":\"SPXVN001\"}}"));
        when(restTemplate.postForEntity(contains("/api/v2/logistics/create_shipping_document"), any(), eq(String.class)))
                .thenReturn(ResponseEntity.ok("{\"error\":\"\",\"response\":{\"result_list\":[{\"order_sn\":\"261121OK\"}]}}"));
        when(restTemplate.postForEntity(contains("/api/v2/logistics/get_shipping_document_result"), any(), eq(String.class)))
                .thenReturn(ResponseEntity.ok("{\"error\":\"\",\"response\":{\"result_list\":[{\"order_sn\":\"261121OK\",\"status\":\"READY\"}]}}"));
        byte[] fakePdf = "%PDF-1.4\n1 0 obj\n<< /Type /Catalog >>\nstream\n123456789012345678901234567890".getBytes(java.nio.charset.StandardCharsets.ISO_8859_1);
        when(restTemplate.exchange(contains("/api/v2/logistics/download_shipping_document"), eq(HttpMethod.POST), any(), eq(byte[].class)))
                .thenReturn(ResponseEntity.ok(fakePdf));

        byte[] res = realClient.downloadShippingDocument(
                "1253449", "real_partner_key_1234567890abcdef", "token_xyz", "99999", "261121OK", true, true);

        assertTrue(res.length > 50);
        verify(restTemplate, never()).exchange(contains("/get_shipping_parameter"), eq(HttpMethod.GET), any(), eq(String.class));
        verify(restTemplate, never()).postForEntity(contains("/ship_order"), any(), eq(String.class));
        verify(restTemplate, times(1)).postForEntity(contains("/get_shipping_document_result"), any(), eq(String.class));
    }

    @Test
    @DisplayName("parseEscrowToTaiChinh: đơn chưa COMPLETED đánh dấu UOC_TINH_SAN, đơn COMPLETED đánh dấu DA_QUYET_TOAN")
    void parseEscrowToTaiChinh_phanBietUocTinhVaQuyetToan() throws Exception {
        String json = """
                {
                  "buyer_total_amount": 100000,
                  "order_income": {
                    "order_original_price": 120000,
                    "escrow_amount": 86904,
                    "commission_fee": 19800
                  }
                }
                """;
        JsonNode node = objectMapper.readTree(json);
        var uocTinh = ShopeeClient.parseEscrowToTaiChinh(node, null, false);
        assertNotNull(uocTinh);
        assertEquals("UOC_TINH_SAN", uocTinh.getTrangThaiQuyetToan());
        assertEquals(0, new java.math.BigDecimal("86904").compareTo(uocTinh.getDoanhThuThucNhan()));

        var daChot = ShopeeClient.parseEscrowToTaiChinh(node, null, true);
        assertNotNull(daChot);
        assertEquals("DA_QUYET_TOAN", daChot.getTrangThaiQuyetToan());
    }
}

