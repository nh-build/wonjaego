package com.wonjaego.integration.smartstore;

import java.time.Duration;

// 커머스API 인증 토큰. validFor는 발급 응답 시점부터 남은 유효 시간이다(최대 3시간).
public record SmartstoreToken(String accessToken, Duration validFor) {

    // 토큰이 로그에 남지 않게 한다.
    @Override
    public String toString() {
        return "SmartstoreToken[validFor=" + validFor + "]";
    }
}
