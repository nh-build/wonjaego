package com.wonjaego.common;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

// 설정값에 쉼표로 적은 Member 아이디(username) 목록. 비어 있으면 아무도 들어 있지 않다(안전한 기본값).
public record UsernameList(Set<String> usernames) {

    public static UsernameList parse(String commaSeparated) {
        return new UsernameList(Arrays.stream(commaSeparated.split(","))
                .map(String::trim)
                .filter(name -> !name.isEmpty())
                .collect(Collectors.toUnmodifiableSet()));
    }

    public boolean contains(String username) {
        return usernames.contains(username);
    }
}
