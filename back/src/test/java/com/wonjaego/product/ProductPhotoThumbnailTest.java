package com.wonjaego.product;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

// 상품 사진은 저장할 때 축소본(긴 변 1600px 이하)과 썸네일(긴 변 300px 이하) 두 파일이 된다.
// 작게 보이는 화면(목록·입출고 검색·대시보드·입출고 기록)은 썸네일, 상세·수정은 축소본을 쓴다.
@ActiveProfiles("test")
@AutoConfigureMockMvc
@SpringBootTest(webEnvironment = WebEnvironment.MOCK)
@Transactional
class ProductPhotoThumbnailTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ProductRepository productRepository;

    @Value("${wonjaego.storage.local.base-directory}")
    private String baseDirectory;

    private Long createProduct(MockHttpSession session, String name, MockMultipartFile photo) throws Exception {
        mockMvc.perform(multipart("/products").file(photo).session(session).with(csrf())
                        .param("name", name).param("price", "1000").param("stocksJson", "[2]"))
                .andExpect(status().is3xxRedirection());
        return productRepository.findAll().stream().filter(p -> p.getName().equals(name))
                .findFirst().orElseThrow().getId();
    }

    private BufferedImage fetch(MockHttpSession session, String url) throws Exception {
        return TestImages.read(mockMvc.perform(get(url).session(session))
                .andExpect(status().isOk())
                .andExpect(content().contentType("image/jpeg"))
                .andReturn().getResponse().getContentAsByteArray());
    }

    private static int longSide(BufferedImage image) {
        return Math.max(image.getWidth(), image.getHeight());
    }

    @Test
    void 큰_사진은_긴_변_1600으로_줄여_저장하고_300_썸네일을_만든다() throws Exception {
        MockHttpSession session = AuthTestSupport.signUpAndLogin(mockMvc, "thumb01", "password123", "가게");
        Long id = createProduct(session, "큰사진", TestImages.photo("big.jpg", "image/jpeg", TestImages.jpeg(3200, 2400)));

        BufferedImage photo = fetch(session, "/products/" + id + "/photo");
        assertThat(photo.getWidth()).isEqualTo(1600);
        assertThat(photo.getHeight()).isEqualTo(1200);

        BufferedImage thumbnail = fetch(session, "/products/" + id + "/photo/thumbnail");
        assertThat(thumbnail.getWidth()).isEqualTo(300);
        assertThat(thumbnail.getHeight()).isEqualTo(225);
    }

    @Test
    void 이미_작은_사진은_받은_그대로_저장한다() throws Exception {
        MockHttpSession session = AuthTestSupport.signUpAndLogin(mockMvc, "thumb02", "password123", "가게");
        byte[] original = TestImages.jpeg(800, 600);
        Long id = createProduct(session, "작은사진", TestImages.photo("small.jpg", "image/jpeg", original));

        byte[] stored = mockMvc.perform(get("/products/" + id + "/photo").session(session))
                .andReturn().getResponse().getContentAsByteArray();
        assertThat(stored).isEqualTo(original);
        assertThat(longSide(fetch(session, "/products/" + id + "/photo/thumbnail"))).isEqualTo(300);
    }

    @Test
    void 썸네일보다_작은_사진은_키우지_않는다() throws Exception {
        MockHttpSession session = AuthTestSupport.signUpAndLogin(mockMvc, "thumb03", "password123", "가게");
        Long id = createProduct(session, "아주작은", TestImages.photo("tiny.jpg", "image/jpeg", TestImages.jpeg(120, 80)));

        BufferedImage thumbnail = fetch(session, "/products/" + id + "/photo/thumbnail");
        assertThat(thumbnail.getWidth()).isEqualTo(120);
        assertThat(thumbnail.getHeight()).isEqualTo(80);
    }

    @Test
    void EXIF_방향대로_바로_세운_축소본과_썸네일을_만든다() throws Exception {
        MockHttpSession session = AuthTestSupport.signUpAndLogin(mockMvc, "thumb04", "password123", "가게");
        // 저장 픽셀은 가로 3200x2000(위 빨강·아래 파랑), EXIF 는 시계 방향 90° → 보이는 사진은 세로, 오른쪽이 빨강
        Long id = createProduct(session, "세로", TestImages.photo("portrait.jpg", "image/jpeg",
                TestImages.jpegRotated90(3200, 2000)));

        BufferedImage photo = fetch(session, "/products/" + id + "/photo");
        assertThat(photo.getWidth()).isEqualTo(1000);
        assertThat(photo.getHeight()).isEqualTo(1600);
        assertThat(isRed(photo.getRGB(photo.getWidth() - 5, 5))).isTrue();
        assertThat(isBlue(photo.getRGB(5, 5))).isTrue();

        BufferedImage thumbnail = fetch(session, "/products/" + id + "/photo/thumbnail");
        assertThat(thumbnail.getHeight()).isEqualTo(300);
        assertThat(isRed(thumbnail.getRGB(thumbnail.getWidth() - 3, 3))).isTrue();
    }

    @Test
    void 투명_PNG의_썸네일은_흰_배경이다() throws Exception {
        MockHttpSession session = AuthTestSupport.signUpAndLogin(mockMvc, "thumb05", "password123", "가게");
        Long id = createProduct(session, "투명", TestImages.photo("clear.png", "image/png", TestImages.transparentPng(2000, 2000)));

        BufferedImage photo = fetch(session, "/products/" + id + "/photo");
        assertThat(longSide(photo)).isEqualTo(1600);
        assertThat(isWhite(photo.getRGB(3, 3))).isTrue();
        BufferedImage thumbnail = fetch(session, "/products/" + id + "/photo/thumbnail");
        assertThat(isWhite(thumbnail.getRGB(2, 2))).isTrue();
        assertThat(isRed(thumbnail.getRGB(150, 150))).isTrue();
    }

    @Test
    void WebP_사진도_읽어서_썸네일을_만든다() throws Exception {
        MockHttpSession session = AuthTestSupport.signUpAndLogin(mockMvc, "thumb06", "password123", "가게");
        Long id = createProduct(session, "웹피", TestImages.photo("item.webp", "image/webp", TestImages.webp400x200()));

        BufferedImage thumbnail = fetch(session, "/products/" + id + "/photo/thumbnail");
        assertThat(thumbnail.getWidth()).isEqualTo(300);
        assertThat(thumbnail.getHeight()).isEqualTo(150);
        assertThat(isRed(thumbnail.getRGB(20, 75))).isTrue();
        assertThat(isBlue(thumbnail.getRGB(280, 75))).isTrue();
    }

    @Test
    void 사진으로_읽을_수_없는_파일은_형식_오류로_거부하고_입력값을_유지한다() throws Exception {
        MockHttpSession session = AuthTestSupport.signUpAndLogin(mockMvc, "thumb07", "password123", "가게");

        mockMvc.perform(multipart("/products")
                        .file(TestImages.photo("fake.jpg", "image/jpeg", "not really a jpeg".getBytes()))
                        .session(session).with(csrf())
                        .param("name", "깨진사진상품").param("price", "1000"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("JPEG, PNG, WebP 형식만 업로드할 수 있습니다.")))
                .andExpect(content().string(containsString("깨진사진상품")));

        assertThat(productRepository.findAll().stream().anyMatch(p -> p.getName().equals("깨진사진상품"))).isFalse();
    }

    @Test
    void 해상도가_지나치게_큰_사진은_디코딩_전에_거부한다() throws Exception {
        MockHttpSession session = AuthTestSupport.signUpAndLogin(mockMvc, "thumb14", "password123", "가게");

        mockMvc.perform(multipart("/products")
                        .file(TestImages.photo("huge.png", "image/png", TestImages.pngHeaderOnly(8000, 6000)))
                        .session(session).with(csrf())
                        .param("name", "거대사진").param("price", "1000"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("사진 해상도가 너무 큽니다")));
    }

    @Test
    void 내용이_JPEG_PNG_WebP가_아니면_Content_Type을_속여도_거부한다() throws Exception {
        MockHttpSession session = AuthTestSupport.signUpAndLogin(mockMvc, "thumb15", "password123", "가게");

        mockMvc.perform(multipart("/products")
                        .file(TestImages.photo("disguised.jpg", "image/jpeg", TestImages.gif(200, 100)))
                        .session(session).with(csrf())
                        .param("name", "위장사진").param("price", "1000"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("JPEG, PNG, WebP 형식만 업로드할 수 있습니다.")));
    }

    @Test
    void 썸네일이_없는_예전_사진은_작은_화면에서_사진으로_대신_보이고_썸네일_주소는_404() throws Exception {
        MockHttpSession session = AuthTestSupport.signUpAndLogin(mockMvc, "thumb16", "password123", "가게");
        Long id = createProduct(session, "예전사진", TestImages.smallJpegPhoto("old.jpg"));
        Product product = productRepository.findById(id).orElseThrow();
        product.updatePhoto(product.getPhotoKey(), null); // 썸네일 기능 이전에 올린 사진
        productRepository.flush();

        mockMvc.perform(get("/products").session(session))
                .andExpect(content().string(containsString("/products/" + id + "/photo?v=")))
                .andExpect(content().string(org.hamcrest.Matchers.not(containsString("/products/" + id + "/photo/thumbnail"))));
        mockMvc.perform(get("/products/" + id + "/photo/thumbnail").session(session))
                .andExpect(status().isNotFound());
    }

    @Test
    void 작게_보이는_화면은_썸네일을_크게_보이는_화면은_축소본을_쓴다() throws Exception {
        MockHttpSession session = AuthTestSupport.signUpAndLogin(mockMvc, "thumb08", "password123", "가게");
        Long id = createProduct(session, "화면확인", TestImages.smallJpegPhoto("p.jpg"));
        String thumbnailUrl = "/products/" + id + "/photo/thumbnail";

        mockMvc.perform(get("/products").session(session))
                .andExpect(content().string(containsString(thumbnailUrl)));
        mockMvc.perform(get("/").session(session)) // 대시보드 재고 임박(재고 2)
                .andExpect(content().string(containsString(thumbnailUrl)));
        mockMvc.perform(get("/movements").session(session)) // 등록 입고 기록
                .andExpect(content().string(containsString(thumbnailUrl)));
        mockMvc.perform(get("/products/search").param("q", "화면").session(session))
                .andExpect(jsonPath("$[0].imageUrl").value(startsWith(thumbnailUrl + "?v=")));
        mockMvc.perform(get("/products/" + id + "/stock-entry").session(session))
                .andExpect(jsonPath("$.imageUrl").value(startsWith(thumbnailUrl + "?v=")));

        mockMvc.perform(get("/products/" + id).session(session))
                .andExpect(content().string(containsString("/products/" + id + "/photo?v=")));
        mockMvc.perform(get("/products/" + id + "/edit").session(session))
                .andExpect(content().string(containsString("/products/" + id + "/photo?v=")));
    }

    @Test
    void 썸네일도_소유자만_볼_수_있다() throws Exception {
        MockHttpSession owner = AuthTestSupport.signUpAndLogin(mockMvc, "thumb09", "password123", "가게");
        Long id = createProduct(owner, "내상품", TestImages.smallJpegPhoto("p.jpg"));
        MockHttpSession other = AuthTestSupport.signUpAndLogin(mockMvc, "thumb10", "password123", "가게");

        mockMvc.perform(get("/products/" + id + "/photo/thumbnail").session(other))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/products/" + id + "/photo/thumbnail"))
                .andExpect(redirectedUrl("/login"));
    }

    @Test
    void 사진이_없는_상품의_썸네일은_404() throws Exception {
        MockHttpSession session = AuthTestSupport.signUpAndLogin(mockMvc, "thumb11", "password123", "가게");
        mockMvc.perform(multipart("/products").session(session).with(csrf())
                .param("name", "무사진").param("price", "1000"));
        Long id = productRepository.findAll().stream().filter(p -> p.getName().equals("무사진"))
                .findFirst().orElseThrow().getId();

        mockMvc.perform(get("/products/" + id + "/photo/thumbnail").session(session))
                .andExpect(status().isNotFound());
    }

    @Test
    void 사진을_바꾸면_이전_사진과_썸네일_파일을_지운다() throws Exception {
        MockHttpSession session = AuthTestSupport.signUpAndLogin(mockMvc, "thumb12", "password123", "가게");
        Long id = createProduct(session, "교체", TestImages.smallJpegPhoto("old.jpg"));
        Product before = productRepository.findById(id).orElseThrow();
        String oldPhoto = before.getPhotoKey();
        String oldThumbnail = before.getThumbnailKey();
        assertThat(Files.exists(Path.of(baseDirectory, oldThumbnail))).isTrue();

        mockMvc.perform(multipart("/products/" + id + "/edit").file(TestImages.smallJpegPhoto("new.jpg"))
                        .session(session).with(csrf()).param("name", "교체").param("price", "1000"))
                .andExpect(status().is3xxRedirection());
        Product after = productRepository.findById(id).orElseThrow();
        assertThat(Files.exists(Path.of(baseDirectory, oldPhoto))).isFalse();
        assertThat(Files.exists(Path.of(baseDirectory, oldThumbnail))).isFalse();
        assertThat(Files.exists(Path.of(baseDirectory, after.getThumbnailKey()))).isTrue();
    }

    @Test
    void 입출고_기록이_없는_상품을_지우면_사진과_썸네일_파일을_모두_지운다() throws Exception {
        MockHttpSession session = AuthTestSupport.signUpAndLogin(mockMvc, "thumb13", "password123", "가게");
        mockMvc.perform(multipart("/products").file(TestImages.smallJpegPhoto("d.jpg")).session(session).with(csrf())
                        .param("name", "지울상품").param("price", "1000"))
                .andExpect(status().is3xxRedirection());
        Product product = productRepository.findAll().stream().filter(p -> p.getName().equals("지울상품"))
                .findFirst().orElseThrow();

        mockMvc.perform(post("/products/" + product.getId() + "/delete").session(session).with(csrf()))
                .andExpect(status().is3xxRedirection());

        assertThat(Files.exists(Path.of(baseDirectory, product.getPhotoKey()))).isFalse();
        assertThat(Files.exists(Path.of(baseDirectory, product.getThumbnailKey()))).isFalse();
    }

    private static boolean isRed(int rgb) {
        return ((rgb >> 16) & 0xff) > 200 && ((rgb >> 8) & 0xff) < 60 && (rgb & 0xff) < 60;
    }

    private static boolean isBlue(int rgb) {
        return ((rgb >> 16) & 0xff) < 60 && ((rgb >> 8) & 0xff) < 60 && (rgb & 0xff) > 200;
    }

    private static boolean isWhite(int rgb) {
        return ((rgb >> 16) & 0xff) > 240 && ((rgb >> 8) & 0xff) > 240 && (rgb & 0xff) > 240;
    }
}
