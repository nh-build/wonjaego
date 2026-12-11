package com.wonjaego.storage;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

@Component
public class LocalFileStorage implements FileStorage {

    private final Path baseDirectory;

    public LocalFileStorage(@Value("${wonjaego.storage.local.base-directory}") String baseDirectory) {
        this.baseDirectory = Path.of(baseDirectory);
    }

    @Override
    public String store(byte[] content, String extension) {
        String key = UUID.randomUUID() + safeExtension(extension);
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

    // The extension becomes part of a path passed to baseDirectory.resolve(), so anything
    // containing '/' or extra '.' characters is refused rather than trusted.
    private String safeExtension(String extension) {
        if (extension == null || !extension.matches("\\.[A-Za-z0-9]{1,10}")) {
            throw new IllegalArgumentException("잘못된 확장자: " + extension);
        }
        return extension;
    }
}
