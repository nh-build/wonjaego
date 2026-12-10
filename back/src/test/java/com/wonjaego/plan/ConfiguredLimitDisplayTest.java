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

// 월 한도는 코드 수정 없이 설정값으로 바꾼다. 이 티켓은 한도를 표시만 하고 막지는 않는다(차단은 다음 티켓).
// 환경변수 이름(WONJAEGO_PLAN_LIMITS_FREE_NAMESUGGESTION)과 같은 형태의 키로도 읽히는지 함께 본다.
@ActiveProfiles("test")
@AutoConfigureMockMvc
@SpringBootTest(webEnvironment = WebEnvironment.MOCK)
@Import(StubNameSuggestionClientConfig.class)
@TestPropertySource(properties = "wonjaego.plan.limits.free.namesuggestion=3")
@Transactional
class ConfiguredLimitDisplayTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void 설정한_월_한도가_내_요금제에_사용량과_함께_보인다() throws Exception {
        MockHttpSession session = AuthTestSupport.signUpAndLogin(mockMvc, "limitview1", "password123", "가게");

        for (int i = 0; i < 4; i++) {
            mockMvc.perform(multipart("/products/name-suggestions")
                            .file(new MockMultipartFile("photo", "item.jpg", "image/jpeg", new byte[] {1, 2, 3}))
                            .session(session).with(csrf()))
                    .andExpect(status().isOk());
        }

        mockMvc.perform(get("/plan").session(session))
                .andExpect(content().string(matchesPattern("(?s).*class=\"usage-count\"[^>]*>\\s*4 / 3\\s*<.*")));
    }
}
