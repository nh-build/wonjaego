package com.wonjaego.product;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.wonjaego.product.ProductPhotoBackfillService.BackfillReport;
import com.wonjaego.product.ProductPhotoBackfillService.Skipped;
import com.wonjaego.storage.FileStorage;
import com.wonjaego.testsupport.AuthTestSupport;
import com.wonjaego.testsupport.TestImages;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

// 일회성 작업의 트랜잭션 경계: 사진 처리는 트랜잭션 밖, 키 교체는 짧은 트랜잭션의 조건부 UPDATE, 옛 파일 삭제는
// 커밋 뒤. @Transactional 을 붙이지 않는다 — 다른 트랜잭션이 실제로 커밋한 변경과 경쟁해야 해서. 만든 회원은
// 탈퇴로 정리한다(상품·사진 파일까지 삭제).
@ActiveProfiles("test")
@AutoConfigureMockMvc
@SpringBootTest(webEnvironment = WebEnvironment.MOCK)
class ProductPhotoBackfillConcurrencyTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ProductRepository productRepository;
    @Autowired private FileStorage fileStorage;
    @Autowired private TransactionTemplate transactionTemplate;
    @Autowired private ProductPhotoBackfillService backfillService;
    @MockitoSpyBean private ProductPhotoProcessor photoProcessor;

    @Value("${wonjaego.storage.local.base-directory}")
    private String baseDirectory;

    private MockHttpSession session;

    @AfterEach
    void withdraw() throws Exception {
        if (session != null) {
            mockMvc.perform(post("/me/withdraw").session(session).with(csrf())
                    .param("currentPassword", "password123").param("confirmed", "true"));
        }
    }

    private Long committedLegacyProduct(String username) throws Exception {
        session = AuthTestSupport.signUpAndLogin(mockMvc, username, "password123", "가게");
        mockMvc.perform(multipart("/products").file(TestImages.smallJpegPhoto("p.jpg")).session(session).with(csrf())
                        .param("name", username + "상품").param("price", "1000"))
                .andExpect(status().is3xxRedirection());
        return transactionTemplate.execute(status -> {
            Product product = productRepository.findAll().stream()
                    .filter(p -> p.getName().equals(username + "상품")).findFirst().orElseThrow();
            product.photoFileKeys().forEach(fileStorage::delete);
            product.updatePhoto(fileStorage.store(TestImages.jpeg(3200, 2400), ".jpg"), null);
            return product.getId();
        });
    }

    private Product reload(Long id) {
        return transactionTemplate.execute(status -> productRepository.findById(id).orElseThrow());
    }

    private Set<String> storedFiles() throws Exception {
        try (Stream<Path> files = Files.list(Path.of(baseDirectory))) {
            return files.map(path -> path.getFileName().toString()).collect(Collectors.toSet());
        }
    }

    @Test
    void 커밋한_뒤에_옛_축소_전_파일을_지우고_새_키는_DB에_남는다() throws Exception {
        Long id = committedLegacyProduct("race-fill01");
        String oldKey = reload(id).getPhotoKey();

        backfillService.run(false);

        Product after = reload(id); // 별도 트랜잭션에서 읽어도 바뀌어 있다 = 커밋됨
        assertThat(after.getPhotoKey()).isNotEqualTo(oldKey);
        assertThat(after.getThumbnailKey()).isNotNull();
        assertThat(Files.exists(Path.of(baseDirectory, oldKey))).isFalse();
        assertThat(Files.exists(Path.of(baseDirectory, after.getPhotoKey()))).isTrue();
    }

    @Test
    void 처리하는_사이_다른_트랜잭션이_사진을_바꿨으면_건너뛰고_만든_파일을_지운다() throws Exception {
        Long id = committedLegacyProduct("race-fill02");
        String legacyKey = reload(id).getPhotoKey();
        String replacedKey = fileStorage.store(TestImages.jpeg(200, 100), ".jpg");
        doAnswer(invocation -> {
            Object processed = invocation.callRealMethod();
            // 처리하는 동안 셀러가 수정 화면에서 새 사진을 올려 커밋했다(이름도 바꿈)
            transactionTemplate.executeWithoutResult(status -> {
                Product product = productRepository.findById(id).orElseThrow();
                if (!replacedKey.equals(product.getPhotoKey())) {
                    product.updatePhoto(replacedKey, null);
                    product.updateInfo("셀러가 고친 이름");
                }
            });
            return processed;
        }).when(photoProcessor).process(any());
        Set<String> filesBefore = storedFiles();

        BackfillReport report = backfillService.run(false);

        Product after = reload(id);
        assertThat(after.getPhotoKey()).isEqualTo(replacedKey);
        assertThat(after.getName()).isEqualTo("셀러가 고친 이름");
        assertThat(report.skipped()).extracting(Skipped::productId).contains(id);
        assertThat(storedFiles()).isEqualTo(filesBefore);
        fileStorage.delete(legacyKey); // 셀러의 교체가 남긴 옛 파일(이 테스트의 흉내라 직접 정리)
    }
}
