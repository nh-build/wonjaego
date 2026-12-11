package com.wonjaego.storage;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

// 기본 저장소: 서버 디스크 폴더. wonjaego.storage.type=s3 이면 S3FileStorage 를 쓴다.
@Component
@ConditionalOnProperty(name = "wonjaego.storage.type", havingValue = "local", matchIfMissing = true)
public class LocalFileStorage implements FileStorage {

    private final Path baseDirectory;

    public LocalFileStorage(@Value("${wonjaego.storage.local.base-directory}") String baseDirectory) {
        this.baseDirectory = Path.of(baseDirectory);
    }

    @Override
    public String store(byte[] content, String extension) {
        String key = StorageKeys.newKey(extension);
        try {
            Files.createDirectories(baseDirectory);
            Files.write(baseDirectory.resolve(key), content);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return key;
    }

    @Override
    public Resource load(String key) {
        return new FileSystemResource(baseDirectory.resolve(key));
    }

    @Override
    public void delete(String key) {
        try {
            Files.deleteIfExists(baseDirectory.resolve(key));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
