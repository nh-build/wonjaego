package com.wonjaego.plan;

import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.wonjaego.testsupport.AuthTestSupport;
import com.wonjaego.testsupport.StubNameSuggestionClientConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

// 월 한도는 코드 수정 없이 설정값으로 바꾼다. 환경변수 이름(WONJAEGO_PLAN_LIMITS_FREE_NAMESUGGESTION)과
// 같은 형태의 키로도 읽히는지 함께 본다. 결과를 받지 못한 요청(외부 AI 실패)은 한도를 깎지 않는다.
@ActiveProfiles("test")
@AutoConfigureMockMvc
@SpringBootTest(webEnvironment = WebEnvironment.MOCK)
@Import(StubNameSuggestionClientConfig.class)
@TestPropertySource(properties = "wonjaego.plan.limits.free.namesuggestion=2")
@Transactional
class ConfiguredMonthlyLimitTest {

    @Autowired
    private MockMvc mockMvc;

    private void suggest(MockHttpSession session, String category, int expectedStatus) throws Exception {
        mockMvc.perform(multipart("/products/name-suggestions")
                        .file(new MockMultipartFile("photo", "item.jpg", "image/jpeg", new byte[] {1, 2, 3}))
                        .param("category", category)
                        .session(session).with(csrf()))
                .andExpect(status().is(expectedStatus));
    }

    @Test
    void 실패한_요청은_한도를_깎지_않고_설정한_한도까지만_쓸_수_있다() throws Exception {
        MockHttpSession session = AuthTestSupport.signUpAndLogin(mockMvc, "limitview1", "password123", "가게");

        suggest(session, "상의", 200);
        suggest(session, StubNameSuggestionClientConfig.FAILURE_TRIGGER_CATEGORY, 502);
        suggest(session, "상의", 200);
        suggest(session, "상의", 429);

        mockMvc.perform(get("/plan").session(session))
                .andExpect(content().string(matchesPattern("(?s).*class=\"usage-count\"[^>]*>\\s*2 / 2\\s*<.*")));
    }
}
