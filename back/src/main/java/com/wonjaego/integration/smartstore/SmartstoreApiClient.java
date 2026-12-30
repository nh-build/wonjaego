package com.wonjaego.integration.smartstore;

import java.util.List;
import tools.jackson.databind.JsonNode;

// 네이버 커머스API 호출은 모두 이 인터페이스 뒤에 둔다. 실패는 SmartstoreApiException 하나로 던진다.
// https://apicenter.commerce.naver.com/docs/commerce-api/current
public interface SmartstoreApiClient {

    // 셀러의 '내 스토어 애플리케이션' 키로 인증 토큰을 받는다(type=SELF, ADR 0013).
    SmartstoreToken issueToken(String applicationId, String applicationSecret);

    // 주어진 판매 상태의 상품 목록 한 페이지. page는 1부터 시작한다.
    SmartstoreProductPage searchProducts(String accessToken, List<String> statusTypes, int page);

    // 원상품 상세 응답의 originProduct.
    JsonNode getOriginProduct(String accessToken, String originProductNo);
}
