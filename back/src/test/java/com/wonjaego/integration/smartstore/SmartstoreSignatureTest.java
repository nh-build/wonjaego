package com.wonjaego.integration.smartstore;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class SmartstoreSignatureTest {

    // 입력과 기대값 모두 커머스API 공식 문서의 예제다: https://apicenter.commerce.naver.com/docs/auth
    @Test
    void 공식_예제와_같은_서명이_나온다() {
        String sign = SmartstoreSignature.create("aaaabbbbcccc", "$2a$10$abcdefghijklmnopqrstuv", 1643961623299L);

        assertThat(sign).isEqualTo("JDJhJDEwJGFiY2RlZmdoaWprbG1ub3BxcnN0dXVCVldZSk42T0VPdEx1OFY0cDQxa2IuTnpVaUEzbmsy");
    }

    @Test
    void 시크릿_모양이_아니면_키_오류다() {
        assertKeyError("not-a-secret");
    }

    // 시크릿은 bcrypt salt라서 반복 횟수가 들어 있다 — 큰 값을 그대로 계산하면 요청 하나가 서버를 오래 붙잡는다.
    @Test
    void 반복_횟수가_지나치게_큰_시크릿은_계산하지_않고_키_오류다() {
        assertKeyError("$2a$31$abcdefghijklmnopqrstuv");
    }

    private void assertKeyError(String secret) {
        assertThatThrownBy(() -> SmartstoreSignature.create("aaaabbbbcccc", secret, 1643961623299L))
                .isInstanceOfSatisfying(SmartstoreApiException.class,
                        e -> assertThat(e.getReason()).isEqualTo(SmartstoreApiException.Reason.AUTH_FAILED));
    }
}
