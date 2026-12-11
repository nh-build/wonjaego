package com.wonjaego.storage;

import java.util.UUID;

/** 저장소 키 발급 규칙(모든 FileStorage 구현 공통): 무작위 UUID + 확장자. 키가 같으면 디스크·S3 사이에 그대로 옮길 수 있다. */
final class StorageKeys {

    private StorageKeys() {
    }

    // 확장자는 경로(디스크)나 객체 키(S3)의 일부가 되므로 '/'·여분의 '.' 이 섞인 값은 거부한다.
    static String newKey(String extension) {
        if (extension == null || !extension.matches("\\.[A-Za-z0-9]{1,10}")) {
            throw new IllegalArgumentException("잘못된 확장자: " + extension);
        }
        return UUID.randomUUID() + extension;
    }
}
