package com.wonjaego.legal;

import java.util.EnumSet;
import java.util.Set;

/**
 * 회원가입 시 받는 약관 동의 항목. 지금은 모두 필수다. 각 항목은 자신이 기준으로 삼는 법적 문서의
 * 현재 버전을 알고 있어서, 약관 동의 기록에 그 버전이 함께 남는다. 만 14세 이상 확인은 이용약관
 * 제4조(회원가입)에 근거하므로 이용약관 버전을 따른다.
 */
public enum ConsentItem {

    TERMS_OF_SERVICE(LegalDocuments.TERMS_OF_SERVICE_VERSION),
    PRIVACY_COLLECTION(LegalDocuments.PRIVACY_POLICY_VERSION),
    AGE_OVER_14(LegalDocuments.TERMS_OF_SERVICE_VERSION);

    private final String documentVersion;

    ConsentItem(String documentVersion) {
        this.documentVersion = documentVersion;
    }

    public String documentVersion() {
        return documentVersion;
    }

    public static Set<ConsentItem> required() {
        return EnumSet.allOf(ConsentItem.class);
    }
}
