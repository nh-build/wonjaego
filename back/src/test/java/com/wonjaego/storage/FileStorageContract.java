package com.wonjaego.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.InputStream;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.Resource;

/** 저장소 공통 계약(ADR 0003): 디스크와 S3 구현이 똑같이 지켜야 하는 동작. 구현마다 상속해 같은 테스트를 돌린다. */
abstract class FileStorageContract {

    protected abstract FileStorage storage();

    private static byte[] read(Resource resource) throws Exception {
        try (InputStream input = resource.getInputStream()) {
            return input.readAllBytes();
        }
    }

    @Test
    void 저장한_바이트를_키로_그대로_읽는다() throws Exception {
        byte[] content = "사진 바이트".getBytes();
        String key = storage().store(content, ".jpg");

        Resource loaded = storage().load(key);
        assertThat(key).endsWith(".jpg");
        assertThat(loaded.exists()).isTrue();
        assertThat(loaded.contentLength()).isEqualTo(content.length);
        assertThat(read(loaded)).isEqualTo(content);
    }

    @Test
    void 저장할_때마다_새_키를_발급한다() {
        String first = storage().store(new byte[] {1}, ".png");
        String second = storage().store(new byte[] {1}, ".png");

        assertThat(first).isNotEqualTo(second);
    }

    @Test
    void 지운_키는_없는_것으로_보인다() {
        String key = storage().store(new byte[] {1, 2, 3}, ".webp");

        storage().delete(key);

        assertThat(storage().load(key).exists()).isFalse();
    }

    @Test
    void 없는_키를_지워도_오류가_아니다() {
        storage().delete("00000000-0000-0000-0000-000000000000.jpg");
    }

    @Test
    void 없는_키를_읽으면_존재하지_않는_리소스다() {
        assertThat(storage().load("00000000-0000-0000-0000-000000000000.jpg").exists()).isFalse();
    }

    @Test
    void 경로가_섞인_확장자는_거부한다() {
        assertThatThrownBy(() -> storage().store(new byte[] {1}, ".jpg/../../etc"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
