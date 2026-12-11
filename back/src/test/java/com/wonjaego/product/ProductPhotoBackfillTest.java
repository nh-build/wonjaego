package com.wonjaego.product;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.wonjaego.product.ProductPhotoBackfillService.BackfillReport;
import com.wonjaego.product.ProductPhotoBackfillService.Skipped;
import com.wonjaego.storage.FileStorage;
import com.wonjaego.testsupport.AuthTestSupport;
import com.wonjaego.testsupport.TestImages;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

// 썸네일 기능(티켓 02) 이전에 올린 사진: 큰 원본 그대로이고 썸네일이 없다. 일회성 작업이 원본을 1600px 로 줄이고
// 썸네일을 만든다. 여러 번 실행해도 결과가 같고, 미리보기는 아무것도 바꾸지 않으며, 문제 있는 사진은 건너뛴다.
@ActiveProfiles("test")
@AutoConfigureMockMvc
@SpringBootTest(webEnvironment = WebEnvironment.MOCK)
@Transactional
class ProductPhotoBackfillTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ProductRepository productRepository;
    @Autowired private FileStorage fileStorage;
    @Autowired private ProductPhotoBackfillService backfillService;

    @Value("${wonjaego.storage.local.base-directory}")
    private String baseDirectory;

    // 상품을 만든 뒤, 썸네일 기능 이전처럼 "받은 원본 그대로 + 썸네일 없음" 상태로 되돌린다.
    private Product legacyProduct(String username, byte[] originalPhoto, String extension) throws Exception {
        MockHttpSession session = AuthTestSupport.signUpAndLogin(mockMvc, username, "password123", "가게");
        mockMvc.perform(multipart("/products").file(TestImages.smallJpegPhoto("p.jpg")).session(session).with(csrf())
                        .param("name", username + "상품").param("price", "1000"))
                .andExpect(status().is3xxRedirection());
        Product product = productRepository.findAll().stream()
                .filter(p -> p.getName().equals(username + "상품")).findFirst().orElseThrow();
        product.photoFileKeys().forEach(fileStorage::delete);
        product.updatePhoto(fileStorage.store(originalPhoto, extension), null);
        productRepository.flush();
        return product;
    }

    private BufferedImage stored(String key) throws Exception {
        return TestImages.read(Files.readAllBytes(Path.of(baseDirectory, key)));
    }

    private boolean fileExists(String key) {
        return Files.exists(Path.of(baseDirectory, key));
    }

    @Test
    void 큰_예전_사진은_1600으로_줄여_새_키로_바꾸고_썸네일을_만든다() throws Exception {
        Product product = legacyProduct("fill01", TestImages.jpeg(3200, 2400), ".jpg");
        String oldKey = product.getPhotoKey();

        BackfillReport report = backfillService.run(false);

        Product after = productRepository.findById(product.getId()).orElseThrow();
        assertThat(after.getPhotoKey()).isNotEqualTo(oldKey);
        assertThat(fileExists(oldKey)).isFalse();
        assertThat(stored(after.getPhotoKey()).getWidth()).isEqualTo(1600);
        assertThat(stored(after.getThumbnailKey()).getWidth()).isEqualTo(300);
        assertThat(report.shrunk()).isGreaterThanOrEqualTo(1);
        assertThat(report.thumbnailsCreated()).isGreaterThanOrEqualTo(1);
    }

    @Test
    void 작은_예전_사진은_그대로_두고_썸네일만_만든다() throws Exception {
        Product product = legacyProduct("fill02", TestImages.jpeg(800, 600), ".jpg");
        String oldKey = product.getPhotoKey();

        backfillService.run(false);

        Product after = productRepository.findById(product.getId()).orElseThrow();
        assertThat(after.getPhotoKey()).isEqualTo(oldKey);
        assertThat(fileExists(oldKey)).isTrue();
        assertThat(stored(after.getThumbnailKey()).getWidth()).isEqualTo(300);
    }

    @Test
    void 두_번째_실행은_아무것도_바꾸지_않는다() throws Exception {
        Product product = legacyProduct("fill03", TestImages.jpeg(3200, 2400), ".jpg");
        backfillService.run(false);
        Product once = productRepository.findById(product.getId()).orElseThrow();
        String photoKey = once.getPhotoKey();
        String thumbnailKey = once.getThumbnailKey();

        BackfillReport second = backfillService.run(false);

        Product twice = productRepository.findById(product.getId()).orElseThrow();
        assertThat(twice.getPhotoKey()).isEqualTo(photoKey);
        assertThat(twice.getThumbnailKey()).isEqualTo(thumbnailKey);
        assertThat(second.shrunk()).isZero();
        assertThat(second.thumbnailsCreated()).isZero();
    }

    @Test
    void 미리보기는_대상_수만_세고_아무것도_바꾸지_않는다() throws Exception {
        Product big = legacyProduct("fill04", TestImages.jpeg(3200, 2400), ".jpg");
        Product small = legacyProduct("fill05", TestImages.jpeg(800, 600), ".jpg");
        String bigKey = big.getPhotoKey();
        long filesBefore = Files.list(Path.of(baseDirectory)).count();

        BackfillReport preview = backfillService.run(true);

        assertThat(preview.dryRun()).isTrue();
        assertThat(preview.shrunk()).isGreaterThanOrEqualTo(1);
        assertThat(preview.thumbnailsCreated()).isGreaterThanOrEqualTo(2);
        assertThat(productRepository.findById(big.getId()).orElseThrow().getPhotoKey()).isEqualTo(bigKey);
        assertThat(productRepository.findById(big.getId()).orElseThrow().getThumbnailKey()).isNull();
        assertThat(productRepository.findById(small.getId()).orElseThrow().getThumbnailKey()).isNull();
        assertThat(Files.list(Path.of(baseDirectory)).count()).isEqualTo(filesBefore);
    }

    @Test
    void 없거나_깨진_사진_파일은_지우지_않고_건너뛰며_상품_id와_이유를_남긴다() throws Exception {
        Product missing = legacyProduct("fill06", TestImages.jpeg(800, 600), ".jpg");
        Files.delete(Path.of(baseDirectory, missing.getPhotoKey()));
        Product broken = legacyProduct("fill07", "not an image".getBytes(), ".jpg");
        String brokenKey = broken.getPhotoKey();

        BackfillReport report = backfillService.run(false);

        assertThat(report.skipped()).extracting(Skipped::productId).contains(missing.getId(), broken.getId());
        assertThat(productRepository.findById(missing.getId()).orElseThrow().getThumbnailKey()).isNull();
        assertThat(productRepository.findById(broken.getId()).orElseThrow().getPhotoKey()).isEqualTo(brokenKey);
        assertThat(fileExists(brokenKey)).isTrue();
    }
}
