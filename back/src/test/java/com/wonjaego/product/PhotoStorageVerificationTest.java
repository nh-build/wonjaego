package com.wonjaego.product;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.wonjaego.product.PhotoStorageVerificationService.VerificationReport;
import com.wonjaego.storage.FileStorage;
import com.wonjaego.testsupport.AuthTestSupport;
import com.wonjaego.testsupport.TestImages;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

// 저장소 이전(디스크 → S3) 뒤 확인: DB 의 모든 사진·썸네일 키가 저장소에 있는지. 빠진 키가 있는 상품의 id 만 낸다.
@ActiveProfiles("test")
@AutoConfigureMockMvc
@SpringBootTest(webEnvironment = WebEnvironment.MOCK)
@Transactional
class PhotoStorageVerificationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ProductRepository productRepository;
    @Autowired private FileStorage fileStorage;
    @Autowired private PhotoStorageVerificationService verificationService;

    private Product productWithPhoto(MockHttpSession session, String name) throws Exception {
        mockMvc.perform(multipart("/products").file(TestImages.smallJpegPhoto("p.jpg")).session(session).with(csrf())
                        .param("name", name).param("price", "1000"))
                .andExpect(status().is3xxRedirection());
        return productRepository.findAll().stream().filter(p -> p.getName().equals(name)).findFirst().orElseThrow();
    }

    @Test
    void 사진이나_썸네일_파일이_빠진_상품의_id만_보고한다() throws Exception {
        MockHttpSession session = AuthTestSupport.signUpAndLogin(mockMvc, "verify01", "password123", "가게");
        Product intact = productWithPhoto(session, "멀쩡한");
        Product missingPhoto = productWithPhoto(session, "사진빠짐");
        Product missingThumbnail = productWithPhoto(session, "썸네일빠짐");
        fileStorage.delete(missingPhoto.getPhotoKey());
        fileStorage.delete(missingThumbnail.getThumbnailKey());

        VerificationReport report = verificationService.verify();

        assertThat(report.missingProductIds())
                .contains(missingPhoto.getId(), missingThumbnail.getId())
                .doesNotContain(intact.getId());
        assertThat(report.checkedKeys()).isGreaterThanOrEqualTo(6);
    }

    @Test
    void 사진이_없는_상품은_확인하지_않는다() throws Exception {
        MockHttpSession session = AuthTestSupport.signUpAndLogin(mockMvc, "verify02", "password123", "가게");
        mockMvc.perform(multipart("/products").session(session).with(csrf())
                        .param("name", "사진없음").param("price", "1000"))
                .andExpect(status().is3xxRedirection());
        Product noPhoto = productRepository.findAll().stream()
                .filter(p -> p.getName().equals("사진없음")).findFirst().orElseThrow();

        assertThat(verificationService.verify().missingProductIds()).doesNotContain(noPhoto.getId());
    }
}
