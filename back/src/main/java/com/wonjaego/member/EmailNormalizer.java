package com.wonjaego.member;

import java.util.Locale;

/**
 * 이메일 정규화 규칙의 단일 출처: 앞뒤 공백 제거 + 소문자, 빈 문자열은 null.
 * 가입 저장·가입 중복 검사가 이것을 쓴다(아이디 찾기·비밀번호 재설정 검색은 email-unique 티켓 02에서).
 * MySQL 기본 콜레이션(utf8mb4_0900_ai_ci)이 대소문자를 구분하지 않으므로 DB unique 제약과 기준이 같다.
 * Gmail 의 점(.)·`+` 별칭은 다른 이메일로 본다.
 */
public final class EmailNormalizer {

    private EmailNormalizer() {
    }

    public static String normalize(String email) {
        if (email == null) {
            return null;
        }
        String trimmed = email.trim();
        return trimmed.isEmpty() ? null : trimmed.toLowerCase(Locale.ROOT);
    }
}
