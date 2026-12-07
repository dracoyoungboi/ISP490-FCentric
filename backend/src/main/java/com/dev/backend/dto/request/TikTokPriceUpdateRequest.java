package com.dev.backend.dto.request;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.*;
import lombok.experimental.FieldDefaults;

import java.io.Serializable;
import java.util.List;

/**
 * Payload cập nhật giá riêng cho các SKU của một sản phẩm trên TikTok Shop Open API v202309
 * (POST /product/202309/products/{product_id}/prices/update), không kích hoạt kiểm duyệt lại nội dung v2.
 */
@AllArgsConstructor
@Getter
@Setter
@NoArgsConstructor
@Builder
@FieldDefaults(level = AccessLevel.PRIVATE)
@JsonInclude(JsonInclude.Include.NON_NULL)
public class TikTokPriceUpdateRequest implements Serializable {

    @JsonProperty("skus")
    List<SkuPriceItem> skus;

    @AllArgsConstructor
    @Getter
    @Setter
    @NoArgsConstructor
    @Builder
    @FieldDefaults(level = AccessLevel.PRIVATE)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class SkuPriceItem implements Serializable {
        @JsonProperty("id")
        String id;

        @JsonProperty("price")
        PriceValue price;
    }

    @AllArgsConstructor
    @Getter
    @Setter
    @NoArgsConstructor
    @Builder
    @FieldDefaults(level = AccessLevel.PRIVATE)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class PriceValue implements Serializable {
        @JsonProperty("amount")
        String amount;

        @JsonProperty("currency")
        String currency;
    }
}
