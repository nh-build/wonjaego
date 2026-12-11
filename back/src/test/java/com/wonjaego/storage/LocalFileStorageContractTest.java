package com.wonjaego.storage;

import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.io.TempDir;

class LocalFileStorageContractTest extends FileStorageContract {

    @TempDir
    Path directory;

    private LocalFileStorage storage;

    @BeforeEach
    void setUp() {
        storage = new LocalFileStorage(directory.toString());
    }

    @Override
    protected FileStorage storage() {
        return storage;
    }
}
