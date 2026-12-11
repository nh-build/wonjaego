package com.wonjaego.storage;

import java.net.URI;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3ClientBuilder;

// wonjaego.storage.type=s3 일 때만. 인증은 AWS 기본 자격 증명 체인 — 운영은 EC2 인스턴스 IAM 역할이고 액세스 키를
// .env 에 두지 않는다. endpoint 는 로컬 리허설·테스트(S3 호환 서버) 때만 쓴다.
@Configuration
@ConditionalOnProperty(name = "wonjaego.storage.type", havingValue = "s3")
public class S3StorageConfig {

    @Bean(destroyMethod = "close")
    public S3Client productPhotoS3Client(@Value("${wonjaego.storage.s3.region}") String region,
                                         @Value("${wonjaego.storage.s3.endpoint:}") String endpoint) {
        S3ClientBuilder builder = S3Client.builder().region(Region.of(region));
        if (!endpoint.isBlank()) {
            builder.endpointOverride(URI.create(endpoint)).forcePathStyle(true);
        }
        return builder.build();
    }

    @Bean
    public FileStorage s3FileStorage(S3Client productPhotoS3Client,
                                     @Value("${wonjaego.storage.s3.bucket:}") String bucket,
                                     @Value("${wonjaego.storage.s3.prefix:product-photos/}") String prefix) {
        if (bucket.isBlank()) {
            throw new IllegalStateException("wonjaego.storage.type=s3 인데 버킷(S3_BUCKET)이 비어 있습니다.");
        }
        return new S3FileStorage(productPhotoS3Client, bucket, prefix);
    }
}
