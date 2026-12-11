package com.wonjaego.admin;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 관리자 = 설정값 "관리자 아이디 목록"(wonjaego.admin.usernames, 쉼표 구분, 환경변수 ADMIN_USERNAMES)에 든
 * username 의 Member. 목록이 비면 아무도 관리자가 아니다(안전한 기본값). 아이디는 저장소에 커밋하지 않는다.
 */
@Component
public class AdminAccounts {

    private final Set<String> usernames;

    public AdminAccounts(@Value("${wonjaego.admin.usernames:}") String usernames) {
        this.usernames = Arrays.stream(usernames.split(","))
                .map(String::trim)
                .filter(name -> !name.isEmpty())
                .collect(Collectors.toUnmodifiableSet());
    }

    public boolean isAdmin(String username) {
        return usernames.contains(username);
    }
}
