package com.wonjaego.legal;

import java.util.Set;

// 필수 동의 없이 가입을 시도한 경우 — 폼 검증을 우회해 서비스까지 온 요청의 마지막 방어선.
public class MissingRequiredConsentException extends RuntimeException {

    public MissingRequiredConsentException(Set<ConsentItem> missing) {
        super("필수 약관 동의가 빠졌습니다: " + missing);
    }
}
