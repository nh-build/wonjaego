package com.wonjaego.integration.smartstore;

import java.util.List;

// 상품 목록 한 페이지. 목록에는 옵션·재고가 없어 원상품번호만 쓰고, 나머지는 원상품 상세에서 읽는다.
public record SmartstoreProductPage(List<String> originProductNos, boolean last) {
}
