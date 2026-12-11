package com.wonjaego.storage;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import org.springframework.core.io.AbstractResource;
import org.springframework.core.io.Resource;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.S3Exception;

/**
 * S3 비공개 버킷 저장소(ADR 0003의 두 번째 구현). 객체 키는 "접두어 + 저장소 키"이고, 저장소 키는 디스크와 같은
 * 규칙(StorageKeys)이라 디스크 폴더를 접두어 아래로 그대로 동기화하면 옮겨진다. 사진은 지금처럼 앱이 소유자를
 * 확인한 뒤 내보낸다(미리 서명된 URL 없음). 빈은 S3StorageConfig 가 만든다.
 */
public class S3FileStorage implements FileStorage {

    private final S3Client client;
    private final String bucket;
    private final String prefix;

    public S3FileStorage(S3Client client, String bucket, String prefix) {
        this.client = client;
        this.bucket = bucket;
        this.prefix = prefix;
    }

    @Override
    public String store(byte[] content, String extension) {
        String key = StorageKeys.newKey(extension);
        client.putObject(request -> request.bucket(bucket).key(objectKey(key)), RequestBody.fromBytes(content));
        return key;
    }

    @Override
    public Resource load(String key) {
        return new S3ObjectResource(key);
    }

    @Override
    public void delete(String key) {
        client.deleteObject(request -> request.bucket(bucket).key(objectKey(key))); // 없는 키도 성공(S3 동작)
    }

    private String objectKey(String key) {
        return prefix + key;
    }

    // 내용은 읽을 때 받아 온다(getInputStream). exists()·contentLength() 는 HEAD 요청 한 번.
    private final class S3ObjectResource extends AbstractResource {

        private final String key;

        private S3ObjectResource(String key) {
            this.key = key;
        }

        @Override
        public boolean exists() {
            return head() != null;
        }

        @Override
        public long contentLength() throws IOException {
            HeadObjectResponse head = head();
            if (head == null) {
                throw new FileNotFoundException(getDescription());
            }
            return head.contentLength();
        }

        @Override
        public InputStream getInputStream() throws IOException {
            try {
                return client.getObject(request -> request.bucket(bucket).key(objectKey(key)));
            } catch (NoSuchKeyException e) {
                throw new FileNotFoundException(getDescription());
            }
        }

        @Override
        public String getFilename() {
            return key;
        }

        @Override
        public String getDescription() {
            return "S3 object [" + bucket + "/" + objectKey(key) + "]";
        }

        private HeadObjectResponse head() {
            try {
                return client.headObject(request -> request.bucket(bucket).key(objectKey(key)));
            } catch (NoSuchKeyException e) {
                return null;
            } catch (S3Exception e) {
                if (e.statusCode() == 404) {
                    return null;
                }
                throw e;
            }
        }
    }
}
