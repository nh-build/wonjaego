package com.wonjaego.storage;

import java.net.URI;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;

// S3 구현을 S3 호환 테스트 서버(adobe/s3mock) 컨테이너로 검증한다. Docker 가 없으면 건너뛴다.
// (MinIO 공식 이미지는 공개 레지스트리에서 더는 받을 수 없어 s3mock 을 쓴다.)
@Testcontainers(disabledWithoutDocker = true)
class S3FileStorageContractTest extends FileStorageContract {

    private static final String BUCKET = "wonjaego-test";

    @Container
    static final GenericContainer<?> S3 = new GenericContainer<>("adobe/s3mock:5.2.3")
            .withExposedPorts(9090)
            .waitingFor(Wait.forHttp("/").forPort(9090));

    private static S3Client client;
    private static S3FileStorage storage;

    @BeforeAll
    static void setUp() {
        client = S3Client.builder()
                .endpointOverride(URI.create("http://" + S3.getHost() + ":" + S3.getMappedPort(9090)))
                .region(Region.of("ap-southeast-2"))
                .credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create("test", "test")))
                .forcePathStyle(true)
                .build();
        client.createBucket(request -> request.bucket(BUCKET));
        storage = new S3FileStorage(client, BUCKET, "product-photos/");
    }

    @AfterAll
    static void tearDown() {
        client.close();
    }

    @Override
    protected FileStorage storage() {
        return storage;
    }
}
