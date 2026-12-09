package com.wonjaego.legal;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.wonjaego.testsupport.AuthTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

// AI 상품명 추천을 쓰기 전에, 사진이 Google Gemini로 전송되고 학습에 쓰일 수 있다는 걸 안내한다.
@ActiveProfiles("test")
@AutoConfigureMockMvc
@SpringBootTest(webEnvironment = WebEnvironment.MOCK)
@Transactional
class GeminiNoticeTest {

    private static final String NOTICE =
            "사진이 Google Gemini로 전송되며 AI 학습에 쓰일 수 있어요. 사람 얼굴이 나온 사진은 피해 주세요.";

    @Autowired
    private MockMvc mockMvc;

    @Test
    void 상품_등록_화면의_AI_추천_영역에_Gemini_전송_안내와_처리방침_링크가_있다() throws Exception {
        MockHttpSession session = AuthTestSupport.signUpAndLogin(mockMvc, "gemini1", "password123", "가게1");

        mockMvc.perform(get("/products/new").session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(NOTICE)))
                .andExpect(content().string(containsString("href=\"/privacy\"")));
    }
}
