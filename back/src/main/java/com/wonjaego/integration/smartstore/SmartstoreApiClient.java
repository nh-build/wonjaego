package com.wonjaego.integration.smartstore;

// 네이버 커머스API 호출은 모두 이 인터페이스 뒤에 둔다. 실패는 SmartstoreApiException 하나로 던진다.
// https://apicenter.commerce.naver.com/docs/commerce-api/current
public interface SmartstoreApiClient {

    // 셀러의 '내 스토어 애플리케이션' 키로 인증 토큰을 받는다(type=SELF, ADR 0013).
    SmartstoreToken issueToken(String applicationId, String applicationSecret);
}
