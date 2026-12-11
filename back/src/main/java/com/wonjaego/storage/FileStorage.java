package com.wonjaego.storage;

import org.springframework.core.io.Resource;

// A key-addressed file store. Product photos are the only current caller (see
// docs/adr/0003-product-photo-storage-abstraction.md) — callers hold only the opaque key
// this returns, never a filesystem path, so swapping the implementation (e.g. to a cloud
// object store) never requires touching a caller.
public interface FileStorage {

    // extension 은 ".jpg" 처럼 점을 포함한다. 발급한 키를 돌려준다.
    String store(byte[] content, String extension);

    Resource load(String key);

    void delete(String key);
}
