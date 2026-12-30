package com.wonjaego.integration.smartstore;

import lombok.Getter;

// 커머스API 호출 실패. 부르는 쪽은 HTTP 상태를 보지 않고 reason만으로 안내나 재시도를 정한다.
@Getter
public class SmartstoreApiException extends RuntimeException {

    public enum Reason {
        // 애플리케이션 ID·시크릿이 틀렸거나, 상품 조회 등에서 토큰이 거절됐다(401).
        AUTH_FAILED,
        // 셀러 애플리케이션의 "API 호출 IP"에 원재고 서버 IP가 없다(403).
        // 상품 조회에서는 애플리케이션에 상품 조회 권한이 없는 경우일 수도 있다.
        IP_NOT_ALLOWED,
        // 초당 호출 한도를 넘었다(429).
        RATE_LIMITED,
        // 조회한 상품이 없다(404). 목록을 받은 뒤 삭제된 경우다.
        NOT_FOUND,
        // 네이버 쪽 오류(5xx)나 네트워크 오류.
        TEMPORARY
    }

    private final Reason reason;

    public SmartstoreApiException(Reason reason, String message) {
        this(reason, message, null);
    }

    public SmartstoreApiException(Reason reason, String message, Throwable cause) {
        super(message, cause);
        this.reason = reason;
    }
}
