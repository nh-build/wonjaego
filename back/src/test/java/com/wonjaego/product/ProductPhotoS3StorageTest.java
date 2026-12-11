package com.wonjaego.product;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.wonjaego.storage.FileStorage;
import com.wonjaego.storage.S3FileStorage;
import com.wonjaego.testsupport.AuthTestSupport;
import com.wonjaego.testsupport.TestImages;
import java.net.URI;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.S3Object;

// wonjaego.storage.type=s3 로 앱 전체를 S3 호환 서버(s3mock 컨테이너)에 붙여, 저장·내보내기(소유자 확인과 캐시 헤더)·
// 사진 교체·상품 삭제·탈퇴의 파일 삭제가 디스크 때와 똑같이 동작하는지 본다. Docker 가 없으면 건너뛴다.
// 앱은 운영처럼 기본 자격 증명 체인을 쓰므로, 여기서는 시스템 속성으로 가짜 키를 준다(s3mock 은 검사하지 않음).
@ActiveProfiles("test")
@AutoConfigureMockMvc
@SpringBootTest(webEnvironment = WebEnvironment.MOCK)
@Testcontainers(disabledWithoutDocker = true)
class ProductPhotoS3StorageTest {

    private static final String BUCKET = "wonjaego-app-test";
    private static final String PREFIX = "product-photos/";

    @Container
    static final GenericContainer<?> S3 = new GenericContainer<>("adobe/s3mock:5.2.3")
            .withExposedPorts(9090)
            .withEnv("COM_ADOBE_TESTING_S3MOCK_STORE_INITIAL_BUCKETS", BUCKET)
            .waitingFor(Wait.forHttp("/").forPort(9090));

    @DynamicPropertySource
    static void s3Properties(DynamicPropertyRegistry registry) {
        registry.add("wonjaego.storage.type", () -> "s3");
        registry.add("wonjaego.storage.s3.endpoint", ProductPhotoS3StorageTest::endpoint);
        registry.add("wonjaego.storage.s3.bucket", () -> BUCKET);
        registry.add("wonjaego.storage.s3.region", () -> "ap-southeast-2");
        registry.add("wonjaego.storage.s3.prefix", () -> PREFIX);
    }

    @BeforeAll
    static void fakeCredentials() {
        System.setProperty("aws.accessKeyId", "test");
        System.setProperty("aws.secretAccessKey", "test");
    }

    @AfterAll
    static void clearFakeCredentials() {
        System.clearProperty("aws.accessKeyId");
        System.clearProperty("aws.secretAccessKey");
    }

    private static String endpoint() {
        return "http://" + S3.getHost() + ":" + S3.getMappedPort(9090);
    }

    @Autowired private MockMvc mockMvc;
    @Autowired private ProductRepository productRepository;
    @Autowired private FileStorage fileStorage;
    @Autowired private TransactionTemplate transactionTemplate;

    private static List<String> objectKeys() {
        try (S3Client client = S3Client.builder()
                .endpointOverride(URI.create(endpoint())).forcePathStyle(true)
                .region(Region.of("ap-southeast-2"))
                .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create("test", "test")))
                .build()) {
            return client.listObjectsV2(request -> request.bucket(BUCKET)).contents().stream()
                    .map(S3Object::key).toList();
        }
    }

    private Product product(String name) {
        return transactionTemplate.execute(status -> productRepository.findAll().stream()
                .filter(p -> p.getName().equals(name)).findFirst().orElseThrow());
    }

    @Test
    void S3_저장소로_저장하고_소유자에게만_캐시_헤더와_함께_내보내고_교체_삭제_탈퇴에서_지운다() throws Exception {
        assertThat(fileStorage).isInstanceOf(S3FileStorage.class);
        MockHttpSession owner = AuthTestSupport.signUpAndLogin(mockMvc, "s3photo01", "password123", "가게");
        mockMvc.perform(multipart("/products").file(TestImages.smallJpegPhoto("p.jpg")).session(owner).with(csrf())
                        .param("name", "S3상품").param("price", "1000"))
                .andExpect(status().is3xxRedirection());
        Product saved = product("S3상품");
        assertThat(objectKeys()).contains(PREFIX + saved.getPhotoKey(), PREFIX + saved.getThumbnailKey());

        String thumbnailUrl = saved.resolveThumbnailUrl();
        byte[] body = mockMvc.perform(get(thumbnailUrl).session(owner))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "image/jpeg"))
                .andExpect(header().string("Cache-Control", containsString("immutable")))
                .andReturn().getResponse().getContentAsByteArray();
        assertThat(TestImages.read(body).getWidth()).isLessThanOrEqualTo(300);

        MockHttpSession stranger = AuthTestSupport.signUpAndLogin(mockMvc, "s3photo02", "password123", "남의가게");
        mockMvc.perform(get(thumbnailUrl).session(stranger)).andExpect(status().isNotFound());

        mockMvc.perform(multipart("/products/" + saved.getId() + "/edit").file(TestImages.smallJpegPhoto("new.jpg"))
                        .session(owner).with(csrf()).param("name", "S3상품").param("price", "1000"))
                .andExpect(status().is3xxRedirection());
        Product replaced = product("S3상품");
        assertThat(objectKeys())
                .contains(PREFIX + replaced.getPhotoKey(), PREFIX + replaced.getThumbnailKey())
                .doesNotContain(PREFIX + saved.getPhotoKey(), PREFIX + saved.getThumbnailKey());

        mockMvc.perform(multipart("/products").file(TestImages.smallJpegPhoto("d.jpg")).session(owner).with(csrf())
                        .param("name", "S3삭제상품").param("price", "1000"))
                .andExpect(status().is3xxRedirection());
        Product doomed = product("S3삭제상품");
        mockMvc.perform(post("/products/" + doomed.getId() + "/delete").session(owner).with(csrf()))
                .andExpect(status().is3xxRedirection());
        assertThat(objectKeys()).doesNotContain(PREFIX + doomed.getPhotoKey(), PREFIX + doomed.getThumbnailKey());

        for (MockHttpSession session : List.of(owner, stranger)) {
            mockMvc.perform(post("/me/withdraw").session(session).with(csrf())
                            .param("currentPassword", "password123").param("confirmed", "true"))
                    .andExpect(status().is3xxRedirection());
        }
        assertThat(objectKeys()).isEmpty();
    }
}
