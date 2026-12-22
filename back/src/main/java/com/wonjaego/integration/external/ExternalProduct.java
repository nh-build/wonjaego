package com.wonjaego.integration.external;

import java.math.BigDecimal;
import java.util.List;

// 채널 중립적인 외부 상품 한 건. 채널별 가져오기가 자기 응답을 이 모양으로 바꿔 ExternalProductSyncService에 넘긴다.
// imageUrl은 없으면 null.
public record ExternalProduct(String externalId, String name, String imageUrl, List<Variant> variants) {

    // 옵션 조합 하나 — ProductVariant 하나가 된다. 옵션이 없는 상품은 options가 빈 조합 하나를 갖는다.
    // sellerCode는 판매자 관리코드이고, 없으면 null.
    public record Variant(String externalId, List<Option> options, int stockQuantity, BigDecimal price,
                          String sellerCode) {
    }

    public record Option(String name, String value) {
    }
}
