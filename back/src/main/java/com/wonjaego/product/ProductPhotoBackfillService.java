package com.wonjaego.product;

import com.wonjaego.product.ProductPhotoProcessor.ProcessedPhoto;
import com.wonjaego.storage.FileStorage;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 기존 사진 일회성 작업: 썸네일 기능 이전에 올린 상품 사진을 업로드 때와 같은 규칙(ProductPhotoProcessor)으로
 * 1600px 로 줄이고 썸네일을 만든다. 운영 절차는 docs/ops/product-photo-backfill.md.
 * - 여러 번 실행해도 결과가 같다(줄일 필요 없고 썸네일이 있으면 건너뜀).
 * - Product 하나씩 처리한다. 사진 처리는 트랜잭션 밖에서 하고, 저장할 때 키가 처음 읽은 값 그대로인지 확인한다.
 *   그사이 셀러가 사진을 바꿨으면 건너뛰고 이번에 만든 파일을 지운다.
 * - 파일이 없거나 읽을 수 없으면 아무것도 지우지 않고 건너뛴다. 보고에는 Product id 와 이유만 남긴다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProductPhotoBackfillService {

    private final ProductRepository productRepository;
    private final FileStorage fileStorage;
    private final ProductPhotoProcessor photoProcessor;
    private final TransactionTemplate transactionTemplate;

    public record Skipped(Long productId, String reason) {
    }

    // dryRun 이면 shrunk·thumbnailsCreated 는 "바꿀 대상 수"다. failed 는 예상하지 못한 오류로 건너뛴 수(종료 코드 1).
    public record BackfillReport(boolean dryRun, int scanned, int shrunk, int thumbnailsCreated, int unchanged,
                                 List<Skipped> skipped, int failed) {
    }

    private record Snapshot(String photoKey, String thumbnailKey) {
    }

    public BackfillReport run(boolean dryRun) {
        List<Long> productIds = productRepository.findIdsWithStoredPhoto();
        int shrunk = 0;
        int thumbnailsCreated = 0;
        int unchanged = 0;
        int failed = 0;
        List<Skipped> skipped = new ArrayList<>();
        for (Long productId : productIds) {
            try {
                Snapshot snapshot = transactionTemplate.execute(status -> productRepository.findById(productId)
                        .map(product -> new Snapshot(product.getPhotoKey(), product.getThumbnailKey()))
                        .orElse(null));
                if (snapshot == null || snapshot.photoKey() == null) {
                    skipped.add(new Skipped(productId, "그사이 상품이나 사진이 지워짐"));
                    continue;
                }
                Resource file = fileStorage.load(snapshot.photoKey());
                if (!file.exists()) {
                    skipped.add(new Skipped(productId, "사진 파일 없음"));
                    continue;
                }
                ProcessedPhoto processed;
                try {
                    processed = photoProcessor.process(readAll(file));
                } catch (InvalidPhotoException e) {
                    skipped.add(new Skipped(productId, "사진을 읽을 수 없음: " + e.getMessage()));
                    continue;
                }
                boolean needsShrink = processed.shrunk();
                boolean needsThumbnail = snapshot.thumbnailKey() == null;
                if (!needsShrink && !needsThumbnail) {
                    unchanged++;
                    continue;
                }
                if (!dryRun && !apply(productId, snapshot, processed, needsShrink, needsThumbnail)) {
                    skipped.add(new Skipped(productId, "처리 중 사진이 바뀜"));
                    continue;
                }
                shrunk += needsShrink ? 1 : 0;
                thumbnailsCreated += needsThumbnail ? 1 : 0;
            } catch (RuntimeException e) {
                log.warn("사진 일회성 작업 실패 — 건너뜀. productId={}", productId, e);
                skipped.add(new Skipped(productId, "오류: " + e.getClass().getSimpleName()));
                failed++;
            }
        }
        BackfillReport report = new BackfillReport(dryRun, productIds.size(), shrunk, thumbnailsCreated, unchanged,
                List.copyOf(skipped), failed);
        log.info("상품 사진 일회성 작업 {}: 대상 {}건, 축소 {}건, 썸네일 생성 {}건, 변경 없음 {}건, 건너뜀 {}건(오류 {}건) {}",
                dryRun ? "미리보기" : "실행", report.scanned(), report.shrunk(), report.thumbnailsCreated(),
                report.unchanged(), report.skipped().size(), report.failed(), report.skipped());
        return report;
    }

    // 새 파일을 먼저 저장하고, 사진 키가 처음 읽은 값 그대로일 때만 조건부 UPDATE 로 바꾼다. 커밋된 뒤에야 옛
    // 축소 전 파일을 지운다. 바꾸지 못했으면(셀러가 그사이 사진을 바꿈) false 이고 이번에 만든 파일을 지운다.
    private boolean apply(Long productId, Snapshot snapshot, ProcessedPhoto processed,
                          boolean replacePhoto, boolean createThumbnail) {
        List<String> newKeys = new ArrayList<>(); // 이번에 만든 파일 — 실패하거나 바꾸지 못하면 지운다
        boolean updated;
        try {
            String photoKey = snapshot.photoKey();
            if (replacePhoto) {
                photoKey = fileStorage.store(processed.photo(), processed.photoExtension());
                newKeys.add(photoKey);
            }
            String thumbnailKey = snapshot.thumbnailKey();
            if (createThumbnail) {
                thumbnailKey = fileStorage.store(processed.thumbnail(), processed.thumbnailExtension());
                newKeys.add(thumbnailKey);
            }
            String newPhotoKey = photoKey;
            String newThumbnailKey = thumbnailKey;
            updated = Boolean.TRUE.equals(transactionTemplate.execute(status ->
                    productRepository.replacePhotoKeysIfUnchanged(productId, snapshot.photoKey(),
                            snapshot.thumbnailKey(), newPhotoKey, newThumbnailKey) == 1));
        } catch (RuntimeException e) {
            newKeys.forEach(this::deleteQuietly);
            throw e;
        }
        if (!updated) {
            newKeys.forEach(this::deleteQuietly);
            return false;
        }
        if (replacePhoto) {
            deleteQuietly(snapshot.photoKey());
        }
        return true;
    }

    private static byte[] readAll(Resource file) {
        try (InputStream input = file.getInputStream()) {
            return input.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void deleteQuietly(String key) {
        try {
            fileStorage.delete(key);
        } catch (RuntimeException e) {
            log.warn("사진 일회성 작업 중 파일 삭제 실패 — 저장소에 남음. key={}", key, e);
        }
    }
}
