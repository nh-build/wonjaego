package com.wonjaego.plan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.wonjaego.testsupport.AuthTestSupport;
import com.wonjaego.testsupport.MutableClock;
import com.wonjaego.testsupport.StubNameSuggestionClientConfig;
import com.wonjaego.testsupport.StubNameSuggestionClientConfig.StubNameSuggestionClient;
import com.wonjaego.testsupport.TestClockConfig;
import java.time.ZonedDateTime;
import org.junit.jupiter.api.BeforeEach;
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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

// 월 한도: 이번 달 사용량이 적용 요금제의 한도에 이르면 AI를 부르지 않고 429로 끝낸다.
// 상품 등록 폼은 그 응답으로 업그레이드 안내 바텀시트를 띄운다(동작은 브라우저에서 확인, 여기선 마크업까지).
@ActiveProfiles("test")
@AutoConfigureMockMvc
@SpringBootTest(webEnvironment = WebEnvironment.MOCK)
@Import({StubNameSuggestionClientConfig.class, TestClockConfig.class})
@TestPropertySource(properties = "wonjaego.plan.limits.free.namesuggestion=1")
@Transactional
class AiMonthlyLimitTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private StubNameSuggestionClient aiClient;

    @Autowired
    private MutableClock clock;

    @BeforeEach
    void resetClock() {
        clock.setTo(ZonedDateTime.of(2027, 1, 15, 12, 0, 0, 0, TestClockConfig.SEOUL));
    }

    private ResultActions suggest(MockHttpSession session) throws Exception {
        return mockMvc.perform(multipart("/products/name-suggestions")
                .file(new MockMultipartFile("photo", "item.jpg", "image/jpeg", new byte[] {1, 2, 3}))
                .param("category", "상의")
                .session(session).with(csrf()));
    }

    @Test
    void 한도에_이르면_AI를_부르지_않고_429와_한도_초과_본문을_준다() throws Exception {
        MockHttpSession session = AuthTestSupport.signUpAndLogin(mockMvc, "limit01", "password123", "가게");

        suggest(session).andExpect(status().isOk());
        int callsAfterFirst = aiClient.callCount();

        suggest(session)
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("AI_LIMIT_EXCEEDED"))
                .andExpect(jsonPath("$.feature").value("NAME_SUGGESTION"))
                .andExpect(jsonPath("$.plan").value("FREE"))
                .andExpect(jsonPath("$.limit").value(1))
                .andExpect(jsonPath("$.used").value(1))
                .andExpect(jsonPath("$.planUrl").value("/plan"));

        assertThat(aiClient.callCount()).isEqualTo(callsAfterFirst);
    }

    @Test
    void 한도_초과로_막힌_요청은_사용량을_늘리지_않는다() throws Exception {
        MockHttpSession session = AuthTestSupport.signUpAndLogin(mockMvc, "limit02", "password123", "가게");

        suggest(session).andExpect(status().isOk());
        suggest(session).andExpect(status().isTooManyRequests());
        suggest(session).andExpect(jsonPath("$.used").value(1));
    }

    @Test
    void 잘못된_요청은_한도에_이르러도_여전히_400이다() throws Exception {
        MockHttpSession session = AuthTestSupport.signUpAndLogin(mockMvc, "limit03", "password123", "가게");
        suggest(session).andExpect(status().isOk());

        mockMvc.perform(multipart("/products/name-suggestions")
                        .file(new MockMultipartFile("photo", "item.gif", "image/gif", new byte[] {1, 2, 3}))
                        .session(session).with(csrf()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void 다음_달_1일이_되면_다시_쓸_수_있다() throws Exception {
        MockHttpSession session = AuthTestSupport.signUpAndLogin(mockMvc, "limit04", "password123", "가게");

        clock.setTo(ZonedDateTime.of(2027, 1, 31, 23, 59, 0, 0, TestClockConfig.SEOUL));
        suggest(session).andExpect(status().isOk());
        suggest(session).andExpect(status().isTooManyRequests());

        clock.setTo(ZonedDateTime.of(2027, 2, 1, 0, 0, 0, 0, TestClockConfig.SEOUL));
        suggest(session).andExpect(status().isOk());
    }

    @Test
    void 내_요금제에_사용량과_한도_그리고_소진_여부가_보인다() throws Exception {
        MockHttpSession session = AuthTestSupport.signUpAndLogin(mockMvc, "limit05", "password123", "가게");

        mockMvc.perform(get("/plan").session(session))
                .andExpect(content().string(matchesPattern("(?s).*class=\"usage-count\"[^>]*>\\s*0 / 1\\s*<.*")))
                .andExpect(content().string(not(containsString("이번 달 한도를 모두 썼어요"))));

        suggest(session).andExpect(status().isOk());

        mockMvc.perform(get("/plan").session(session))
                .andExpect(content().string(matchesPattern("(?s).*class=\"usage-count\"[^>]*>\\s*1 / 1\\s*<.*")))
                .andExpect(content().string(containsString("이번 달 한도를 모두 썼어요")));
    }

    @Test
    void 상품_등록_화면에_업그레이드_안내_시트와_공용_스크립트가_있다() throws Exception {
        MockHttpSession session = AuthTestSupport.signUpAndLogin(mockMvc, "limit06", "password123", "가게");

        mockMvc.perform(get("/products/new").session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("<dialog class=\"bottom-sheet upgrade-sheet\"")))
                .andExpect(content().string(containsString("이번 달 AI 사용 한도를 모두 썼어요")))
                .andExpect(content().string(containsString("AI 상품명 추천")))
                .andExpect(content().string(containsString("다음 달 1일")))
                .andExpect(content().string(containsString("href=\"/plan\"")))
                .andExpect(content().string(containsString("내 요금제 자세히 보기")))
                .andExpect(content().string(matchesPattern(
                        "(?s).*mailto:wonjaego\\.official@gmail\\.com\\?subject=[^\"]*limit06.*")))
                .andExpect(content().string(containsString("src=\"/js/bottom-sheet.js\"")))
                .andExpect(content().string(containsString("src=\"/js/upgrade-sheet.js\"")));
    }
}
