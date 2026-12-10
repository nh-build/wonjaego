package com.wonjaego.plan;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.wonjaego.testsupport.AuthTestSupport;
import com.wonjaego.testsupport.MutableClock;
import com.wonjaego.testsupport.StubNameSuggestionClientConfig;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

// AI 사용량: AI 상품명 추천을 성공적으로 쓸 때마다 이번 달(한국 시간) 사용량이 기능별로 1씩 늘고,
// "내 요금제"(/plan)에서 요금제와 기능별 사용량/월 한도를 본다. 이 티켓에서는 모두 FREE, 한도 기본값은 무제한.
@ActiveProfiles("test")
@AutoConfigureMockMvc
@SpringBootTest(webEnvironment = WebEnvironment.MOCK)
@Import({StubNameSuggestionClientConfig.class, TestClockConfig.class})
@Transactional
class AiUsageAndMyPlanTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MutableClock clock;

    @BeforeEach
    void resetClock() {
        clock.setTo(ZonedDateTime.of(2027, 1, 15, 12, 0, 0, 0, TestClockConfig.SEOUL));
    }

    private void suggest(MockHttpSession session, int expectedStatus) throws Exception {
        suggest(session, "상의", expectedStatus);
    }

    private void suggest(MockHttpSession session, String category, int expectedStatus) throws Exception {
        mockMvc.perform(multipart("/products/name-suggestions")
                        .file(new MockMultipartFile("photo", "item.jpg", "image/jpeg", new byte[] {1, 2, 3}))
                        .param("category", category)
                        .session(session).with(csrf()))
                .andExpect(status().is(expectedStatus));
    }

    private void expectUsage(MockHttpSession session, String text) throws Exception {
        mockMvc.perform(get("/plan").session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(matchesPattern(
                        "(?s).*class=\"usage-count\"[^>]*>\\s*" + java.util.regex.Pattern.quote(text) + "\\s*<.*")));
    }

    @Test
    void 상품명_추천에_성공하면_내_요금제에_이번_달_사용량이_보인다() throws Exception {
        MockHttpSession session = AuthTestSupport.signUpAndLogin(mockMvc, "usage01", "password123", "가게");

        suggest(session, 200);

        mockMvc.perform(get("/plan").session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("FREE")))
                .andExpect(content().string(containsString("AI 상품명 추천")))
                .andExpect(content().string(matchesPattern("(?s).*class=\"usage-count\"[^>]*>\\s*1 / 무제한\\s*<.*")));
    }

    @Test
    void 외부_AI가_실패하면_사용량이_늘지_않는다() throws Exception {
        MockHttpSession session = AuthTestSupport.signUpAndLogin(mockMvc, "usage02", "password123", "가게");

        suggest(session, StubNameSuggestionClientConfig.FAILURE_TRIGGER_CATEGORY, 502);
        expectUsage(session, "0 / 무제한");

        suggest(session, 200);
        suggest(session, StubNameSuggestionClientConfig.FAILURE_TRIGGER_CATEGORY, 502);
        expectUsage(session, "1 / 무제한");
    }

    @Test
    void 잘못된_요청은_AI를_부르지_않고_사용량도_늘지_않는다() throws Exception {
        MockHttpSession session = AuthTestSupport.signUpAndLogin(mockMvc, "usage03", "password123", "가게");

        mockMvc.perform(multipart("/products/name-suggestions")
                        .file(new MockMultipartFile("photo", "item.gif", "image/gif", new byte[] {1, 2, 3}))
                        .session(session).with(csrf()))
                .andExpect(status().isBadRequest());

        expectUsage(session, "0 / 무제한");
    }

    @Test
    void 한도가_무제한이면_여러_번_써도_모두_성공하고_모두_센다() throws Exception {
        MockHttpSession session = AuthTestSupport.signUpAndLogin(mockMvc, "usage04", "password123", "가게");

        for (int i = 0; i < 7; i++) {
            suggest(session, 200);
        }

        expectUsage(session, "7 / 무제한");
    }

    @Test
    void 사용량은_Member마다_따로_센다() throws Exception {
        MockHttpSession first = AuthTestSupport.signUpAndLogin(mockMvc, "usage05", "password123", "가게");
        MockHttpSession second = AuthTestSupport.signUpAndLogin(mockMvc, "usage06", "password123", "가게");

        suggest(first, 200);
        suggest(first, 200);

        expectUsage(first, "2 / 무제한");
        expectUsage(second, "0 / 무제한");
    }

    @Test
    void 사용량은_매월_1일_0시_한국_시간에_새로_센다() throws Exception {
        MockHttpSession session = AuthTestSupport.signUpAndLogin(mockMvc, "usage07", "password123", "가게");

        clock.setTo(ZonedDateTime.of(2027, 1, 31, 23, 59, 0, 0, TestClockConfig.SEOUL));
        suggest(session, 200);
        suggest(session, 200);
        expectUsage(session, "2 / 무제한");

        clock.setTo(ZonedDateTime.of(2027, 2, 1, 0, 0, 0, 0, TestClockConfig.SEOUL));
        expectUsage(session, "0 / 무제한");
        suggest(session, 200);
        expectUsage(session, "1 / 무제한");
    }

    @Test
    void 더보기에_내_요금제_항목과_FREE_표시가_있다() throws Exception {
        MockHttpSession session = AuthTestSupport.signUpAndLogin(mockMvc, "usage08", "password123", "가게");

        mockMvc.perform(get("/more").session(session))
                .andExpect(content().string(matchesPattern(
                        "(?s).*<a href=\"/plan\" class=\"menu-row\">\\s*<span class=\"menu-label\">내 요금제</span>"
                                + "\\s*<span class=\"plan-chip\">FREE</span>.*")));
    }

    @Test
    void 내_요금제는_로그인해야_볼_수_있다() throws Exception {
        mockMvc.perform(get("/plan"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }

    @Test
    void 내_요금제에_PRO_혜택과_아이디가_들어간_문의하기가_있다() throws Exception {
        MockHttpSession session = AuthTestSupport.signUpAndLogin(mockMvc, "usage09", "password123", "가게");

        mockMvc.perform(get("/plan").session(session))
                .andExpect(content().string(containsString("PRO 혜택")))
                .andExpect(content().string(containsString("mailto:wonjaego.official@gmail.com?subject=")))
                .andExpect(content().string(containsString("usage09")));
    }

    @Test
    void AI를_쓴_Member도_탈퇴할_수_있고_재가입하면_사용량이_0이다() throws Exception {
        MockHttpSession session = AuthTestSupport.signUpAndLogin(mockMvc, "usage10", "password123", "가게");
        suggest(session, 200);

        mockMvc.perform(post("/me/withdraw").session(session).with(csrf())
                        .param("currentPassword", "password123")
                        .param("confirmed", "true"))
                .andExpect(redirectedUrl("/login?withdrawn"));

        MockHttpSession again = AuthTestSupport.signUpAndLogin(mockMvc, "usage10", "password123", "가게");
        expectUsage(again, "0 / 무제한");
    }
}
