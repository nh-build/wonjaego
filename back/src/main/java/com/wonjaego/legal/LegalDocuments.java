package com.wonjaego.legal;

/**
 * 법적 문서(이용약관·개인정보처리방침)의 현재 버전. 본문은 템플릿에 직접 쓰므로, 본문을 개정할 때
 * 이 값도 함께 올려야 한다 — 약관 동의 기록은 이 버전을 가리킨다(ADR 0009).
 */
public final class LegalDocuments {

    public static final String TERMS_OF_SERVICE_VERSION = "1.0";
    public static final String PRIVACY_POLICY_VERSION = "1.2";

    private LegalDocuments() {
    }
}
