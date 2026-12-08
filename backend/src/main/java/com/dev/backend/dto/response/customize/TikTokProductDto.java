package com.dev.backend.dto.response.customize;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.*;
import lombok.experimental.FieldDefaults;

import java.io.Serializable;
import java.util.List;

@AllArgsConstructor
@Getter
@Setter
@NoArgsConstructor
@Builder
@JsonIgnoreProperties(ignoreUnknown = true)
@FieldDefaults(level = AccessLevel.PRIVATE)
public class TikTokProductDto implements Serializable {

    @JsonProperty("id")
    String id;

    @JsonProperty("title")
    String title;

    @JsonProperty("description")
    String description;

    @JsonProperty("status")
    String status;

    @JsonProperty("audit_failed_reasons")
    List<AuditFailedReason> auditFailedReasons;

    @JsonProperty("skus")
    List<TikTokSkuDto> skus;

    @AllArgsConstructor
    @Getter
    @Setter
    @NoArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    @FieldDefaults(level = AccessLevel.PRIVATE)
    public static class AuditFailedReason implements Serializable {
        @JsonProperty("position")
        String position;

        @JsonProperty("reasons")
        List<String> reasons;

        @JsonProperty("suggestions")
        List<String> suggestions;
    }
}
