package com.wonjaego.integration.smartstore;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.regex.Pattern;
import org.springframework.security.crypto.bcrypt.BCrypt;

// 토큰 발급 요청의 client_secret_sign = Base64(BCrypt(애플리케이션 ID + "_" + timestamp, salt = 시크릿)).
// https://apicenter.commerce.naver.com/docs/auth
final class SmartstoreSignature {

    // 시크릿은 bcrypt salt 모양이다. 셀러가 넣는 값이므로 반복 횟수(2의 거듭제곱)를 12까지만 받는다 —
    // 큰 값을 그대로 계산하면 연결 요청 하나가 서버를 오래 붙잡는다.
    private static final Pattern SECRET_FORMAT = Pattern.compile("\\$2[aby]\\$(0[4-9]|1[0-2])\\$[./A-Za-z0-9]{22,}");

    private SmartstoreSignature() {
    }

    static String create(String applicationId, String applicationSecret, long timestamp) {
        if (!SECRET_FORMAT.matcher(applicationSecret).matches()) {
            throw new SmartstoreApiException(SmartstoreApiException.Reason.AUTH_FAILED, "애플리케이션 시크릿 형식이 아닙니다.");
        }
        try {
            String hashed = BCrypt.hashpw(applicationId + "_" + timestamp, applicationSecret);
            return Base64.getEncoder().encodeToString(hashed.getBytes(StandardCharsets.UTF_8));
        } catch (IllegalArgumentException e) {
            // 애플리케이션 ID가 bcrypt 입력 한도(72바이트)를 넘을 만큼 긴 경우 등 — 올바른 키가 아니다.
            throw new SmartstoreApiException(SmartstoreApiException.Reason.AUTH_FAILED, "서명을 만들 수 없는 키입니다.", e);
        }
    }
}
