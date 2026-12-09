package com.wonjaego.product;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.wonjaego.testsupport.AuthTestSupport;
import com.wonjaego.testsupport.StubNameSuggestionClientConfig;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

// AI 상품명 추천: 상품 사진(필수) + 분류(선택)를 받아 후보를 돌려준다 (Gemini 전환 이후 계약).
@ActiveProfiles("test")
@AutoConfigureMockMvc
@SpringBootTest(webEnvironment = WebEnvironment.MOCK)
@Import(StubNameSuggestionClientConfig.class)
@Transactional
class ProductNameSuggestionTest {

    @Autowired
    private MockMvc mockMvc;

    private static MockMultipartFile jpegPhoto() {
        return new MockMultipartFile("photo", "item.jpg", "image/jpeg", new byte[] {1, 2, 3});
    }

    @Test
    void 사진으로_요청하면_상품명_후보를_받는다() throws Exception {
        MockHttpSession session = AuthTestSupport.signUpAndLogin(mockMvc, "namesuggest1", "password123", "가게1");

        mockMvc.perform(multipart("/products/name-suggestions").file(jpegPhoto())
                        .session(session).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", Matchers.hasSize(3)))
                .andExpect(jsonPath("$[0]").value("이름1"));
    }

    @Test
    void 분류를_함께_보내면_그대로_전달된다() throws Exception {
        MockHttpSession session = AuthTestSupport.signUpAndLogin(mockMvc, "namesuggest6", "password123", "가게6");

        mockMvc.perform(multipart("/products/name-suggestions").file(jpegPhoto())
                        .param("category", "투피스")
                        .session(session).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0]").value("이름1(투피스)"));
    }

    @Test
    void 사진_없이_요청하면_거부된다() throws Exception {
        MockHttpSession session = AuthTestSupport.signUpAndLogin(mockMvc, "namesuggest2", "password123", "가게2");

        mockMvc.perform(multipart("/products/name-suggestions")
                        .session(session).with(csrf()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void 지원하지_않는_형식의_사진은_거부된다() throws Exception {
        MockHttpSession session = AuthTestSupport.signUpAndLogin(mockMvc, "namesuggest5", "password123", "가게5");

        mockMvc.perform(multipart("/products/name-suggestions")
                        .file(new MockMultipartFile("photo", "item.gif", "image/gif", new byte[] {1}))
                        .session(session).with(csrf()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void 로그인하지_않은_상태로_요청하면_거부된다() throws Exception {
        mockMvc.perform(multipart("/products/name-suggestions").file(jpegPhoto())
                        .with(csrf()))
                .andExpect(status().is3xxRedirection());
    }

    @Test
    void CSRF_토큰_없이_요청하면_거부된다() throws Exception {
        MockHttpSession session = AuthTestSupport.signUpAndLogin(mockMvc, "namesuggest3", "password123", "가게3");

        mockMvc.perform(multipart("/products/name-suggestions").file(jpegPhoto())
                        .session(session))
                .andExpect(status().isForbidden());
    }

    @Test
    void AI_호출이_실패하면_502로_응답한다() throws Exception {
        MockHttpSession session = AuthTestSupport.signUpAndLogin(mockMvc, "namesuggest4", "password123", "가게4");

        mockMvc.perform(multipart("/products/name-suggestions").file(jpegPhoto())
                        .param("category", StubNameSuggestionClientConfig.FAILURE_TRIGGER_CATEGORY)
                        .session(session).with(csrf()))
                .andExpect(status().isBadGateway());
    }
}
