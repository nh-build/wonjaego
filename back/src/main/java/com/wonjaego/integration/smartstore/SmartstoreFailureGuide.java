package com.wonjaego.integration.smartstore;

import lombok.Getter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

// 커머스API 실패를 셀러가 무엇을 하면 되는지로 바꾼다. 연결 화면과 상품 가져오기 결과가 함께 쓴다.
@Component
public class SmartstoreFailureGuide {

    // 셀러가 자기 애플리케이션의 "API 호출 IP"에 등록할 원재고 서버 IP. 설정하지 않았으면 빈 문자열.
    @Getter
    private final String serverIp;

    public SmartstoreFailureGuide(@Value("${wonjaego.smartstore.server-ip:}") String serverIp) {
        this.serverIp = serverIp.trim();
    }

    public String messageFor(SmartstoreApiException.Reason reason) {
        return switch (reason) {
            case AUTH_FAILED -> "애플리케이션 ID나 시크릿이 맞지 않아요. 커머스API센터에서 다시 복사해 주세요.";
            case IP_NOT_ALLOWED -> serverIpLabel()
                    + "를 등록해 주세요. 커머스API센터에서 내 애플리케이션의 'API 호출 IP'에 추가하면 돼요.";
            case RATE_LIMITED, NOT_FOUND, TEMPORARY -> "네이버가 지금 응답하지 않아요. 잠시 후 다시 시도해 주세요.";
        };
    }

    // 상품 가져오기의 403은 IP 미등록인지 애플리케이션에 상품 조회 권한이 없는 것인지 구분하지 못해 둘 다 안내한다.
    public String importMessageFor(SmartstoreApiException.Reason reason) {
        if (reason == SmartstoreApiException.Reason.IP_NOT_ALLOWED) {
            return serverIpLabel() + " 등록과 상품 조회 권한을 확인해 주세요. 커머스API센터의 내 애플리케이션에서 볼 수 있어요.";
        }
        return messageFor(reason);
    }

    private String serverIpLabel() {
        return "원재고 서버 IP" + (serverIp.isEmpty() ? "" : "(" + serverIp + ")");
    }
}
