package com.wonjaego.product;

import com.wonjaego.product.ProductRepository.StoredPhotoKeys;
import com.wonjaego.storage.FileStorage;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 저장소 검증: DB 의 모든 상품 사진·썸네일 키가 지금 쓰는 저장소(FileStorage)에 있는지 확인한다. 디스크 → S3 이전
 * 뒤 전환 전에 돌린다(docs/ops/product-photo-s3-migration.md). 결과에는 빠진 키가 있는 상품 id 만 남긴다(개인정보 없음).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PhotoStorageVerificationService {

    private final ProductRepository productRepository;
    private final FileStorage fileStorage;

    public record VerificationReport(int checkedProducts, int checkedKeys, List<Long> missingProductIds) {
    }

    public VerificationReport verify() {
        List<StoredPhotoKeys> products = productRepository.findStoredPhotoKeys();
        int checkedKeys = 0;
        List<Long> missing = new ArrayList<>();
        for (StoredPhotoKeys product : products) {
            List<String> keys = Stream.of(product.photoKey(), product.thumbnailKey()).filter(Objects::nonNull).toList();
            checkedKeys += keys.size();
            if (!keys.stream().allMatch(key -> fileStorage.load(key).exists())) {
                missing.add(product.productId());
            }
        }
        VerificationReport report = new VerificationReport(products.size(), checkedKeys, List.copyOf(missing));
        log.info("상품 사진 저장소 검증: 상품 {}건, 키 {}개 확인, 빠진 파일이 있는 상품 {}건 {}",
                report.checkedProducts(), report.checkedKeys(), missing.size(), missing);
        return report;
    }
}
