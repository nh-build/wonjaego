package com.wonjaego.admin;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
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
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

// 관리자가 회원 조회 결과에서 그 Member의 구독을 PRO로 켜고(만료일 기본 오늘+1개월, 비우면 무기한) 끈다(즉시 FREE).
// 바뀔 때마다 요금제 변경 이력이 쌓이고 최신순으로 보인다. PRO는 FREE 월 한도에 막히지 않는다.
@ActiveProfiles("test")
@AutoConfigureMockMvc
@SpringBootTest(webEnvironment = WebEnvironment.MOCK)
@Import({StubNameSuggestionClientConfig.class, TestClockConfig.class})
@TestPropertySource(properties = {
        "wonjaego.admin.usernames=adminP",
        "wonjaego.plan.limits.free.namesuggestion=1"
})
@Transactional
class AdminGrantRevokeProTest {

    private static final String PAGE = "/admin/subscriptions";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MutableClock clock;

    private MockHttpSession admin;

    @BeforeEach
    void setUp() throws Exception {
        clock.setTo(ZonedDateTime.of(2027, 1, 15, 12, 0, 0, 0, TestClockConfig.SEOUL));
        admin = login("adminP");
    }

    private MockHttpSession login(String username) throws Exception {
        return AuthTestSupport.signUpAndLogin(mockMvc, username, "password123", "가게");
    }

    private ResultActions grant(MockHttpSession session, String username, String expiresOn) throws Exception {
        return mockMvc.perform(post(PAGE + "/pro").session(session).with(csrf())
                .param("username", username)
                .param("expiresOn", expiresOn));
    }

    private ResultActions revoke(MockHttpSession session, String username) throws Exception {
        return mockMvc.perform(post(PAGE + "/free").session(session).with(csrf())
                .param("username", username));
    }

    private ResultActions lookup(String username) throws Exception {
        return mockMvc.perform(get(PAGE).param("username", username).session(admin))
                .andExpect(status().isOk());
    }

    private ResultActions suggest(MockHttpSession session) throws Exception {
        return mockMvc.perform(multipart("/products/name-suggestions")
                .file(new MockMultipartFile("photo", "item.jpg", "image/jpeg", new byte[] {1, 2, 3}))
                .session(session).with(csrf()));
    }

    private static String applied(String plan) {
        return "(?s).*class=\"applied-plan\">.*?class=\"plan-badge[^\"]*\"[^>]*>\\s*" + plan + "\\s*<.*";
    }

    @Test
    void 켜기_만료일_입력의_기본값은_오늘부터_1개월_뒤다() throws Exception {
        login("grant01");

        lookup("grant01")
                .andExpect(content().string(matchesPattern(
                        "(?s).*<input[^>]*name=\"expiresOn\"[^>]*value=\"2027-02-15\".*")))
                .andExpect(content().string(containsString("변경 이력이 없습니다")));
    }

    @Test
    void 만료일을_정해_PRO를_켜면_같은_회원_조회로_돌아와_완료_메시지와_이력이_보인다() throws Exception {
        login("grant02");

        grant(admin, "grant02", "2027-03-01")
                .andExpect(redirectedUrl(PAGE + "?username=grant02"))
                .andExpect(flash().attribute("message", "PRO를 켰습니다."));

        lookup("grant02")
                .andExpect(content().string(matchesPattern(applied("PRO"))))
                .andExpect(content().string(containsString("class=\"stored-subscription\">PRO(2027-03-01까지)<")))
                .andExpect(content().string(containsString("FREE → PRO(2027-03-01까지)")))
                .andExpect(content().string(matchesPattern(
                        "(?s).*class=\"history-meta\">2027-01-15 12:00 · 관리자 수동 · adminP<.*")));
    }

    @Test
    void 만료일을_비우면_무기한_PRO다() throws Exception {
        login("grant03");

        grant(admin, "grant03", "").andExpect(redirectedUrl(PAGE + "?username=grant03"));

        lookup("grant03")
                .andExpect(content().string(matchesPattern(applied("PRO"))))
                .andExpect(content().string(containsString("class=\"stored-subscription\">PRO(무기한)<")));
    }

    @Test
    void 과거_날짜는_폼_오류로_거부하고_아무것도_바꾸지_않는다() throws Exception {
        login("grant04");

        grant(admin, "grant04", "2027-01-14")
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("만료일은 오늘 또는 그 이후 날짜여야 합니다")));

        lookup("grant04")
                .andExpect(content().string(matchesPattern(applied("FREE"))))
                .andExpect(content().string(containsString("변경 이력이 없습니다")));
    }

    @Test
    void 오늘을_만료일로_켤_수_있다() throws Exception {
        login("grant05");

        grant(admin, "grant05", "2027-01-15").andExpect(redirectedUrl(PAGE + "?username=grant05"));

        lookup("grant05").andExpect(content().string(matchesPattern(applied("PRO"))));
    }

    @Test
    void 이미_PRO면_만료일을_새_값으로_덮어쓰고_이력은_최신순이다() throws Exception {
        login("grant06");

        grant(admin, "grant06", "2027-03-01");
        grant(admin, "grant06", "2027-06-30");

        lookup("grant06")
                .andExpect(content().string(containsString("class=\"stored-subscription\">PRO(2027-06-30까지)<")))
                .andExpect(content().string(matchesPattern(
                        "(?s).*PRO\\(2027-03-01까지\\) → PRO\\(2027-06-30까지\\).*FREE → PRO\\(2027-03-01까지\\).*")));
    }

    @Test
    void 끄면_즉시_FREE이고_이력에_남는다() throws Exception {
        login("revoke01");
        grant(admin, "revoke01", "2027-03-01");

        revoke(admin, "revoke01")
                .andExpect(redirectedUrl(PAGE + "?username=revoke01"))
                .andExpect(flash().attribute("message", "PRO를 껐습니다."));

        lookup("revoke01")
                .andExpect(content().string(matchesPattern(applied("FREE"))))
                .andExpect(content().string(containsString("class=\"stored-subscription\">FREE<")))
                .andExpect(content().string(matchesPattern(
                        "(?s).*PRO\\(2027-03-01까지\\) → FREE.*FREE → PRO\\(2027-03-01까지\\).*")));
    }

    @Test
    void 만료된_PRO를_끄면_저장된_구독을_FREE로_정리하고_이력에_남긴다() throws Exception {
        login("revoke03");
        grant(admin, "revoke03", "2027-01-20");
        clock.setTo(ZonedDateTime.of(2027, 1, 21, 9, 0, 0, 0, TestClockConfig.SEOUL));
        lookup("revoke03").andExpect(content().string(matchesPattern(applied("FREE"))));

        revoke(admin, "revoke03");

        lookup("revoke03")
                .andExpect(content().string(containsString("class=\"stored-subscription\">FREE<")))
                .andExpect(content().string(containsString("PRO(2027-01-20까지) → FREE")));
    }

    @Test
    void 이미_FREE인_Member를_끄면_아무것도_바뀌지_않고_이력도_없다() throws Exception {
        login("revoke02");

        revoke(admin, "revoke02").andExpect(redirectedUrl(PAGE + "?username=revoke02"));

        lookup("revoke02")
                .andExpect(content().string(matchesPattern(applied("FREE"))))
                .andExpect(content().string(containsString("변경 이력이 없습니다")));
    }

    @Test
    void PRO를_켜면_FREE_한도에_막히지_않고_끄면_다시_막힌다() throws Exception {
        MockHttpSession seller = login("limitpro");
        suggest(seller).andExpect(status().isOk());
        suggest(seller).andExpect(status().isTooManyRequests());

        grant(admin, "limitpro", "");
        suggest(seller).andExpect(status().isOk());
        suggest(seller).andExpect(status().isOk());

        revoke(admin, "limitpro");
        suggest(seller).andExpect(status().isTooManyRequests());
    }

    @Test
    void 관리자_본인_계정도_켜고_끌_수_있다() throws Exception {
        grant(admin, "adminP", "").andExpect(redirectedUrl(PAGE + "?username=adminP"));
        lookup("adminP").andExpect(content().string(matchesPattern(applied("PRO"))));

        revoke(admin, "adminP");
        lookup("adminP").andExpect(content().string(matchesPattern(applied("FREE"))));
    }

    @Test
    void 일반_Member의_켜기_끄기_POST는_403이다() throws Exception {
        MockHttpSession seller = login("seller05");

        grant(seller, "seller05", "").andExpect(status().isForbidden());
        revoke(seller, "seller05").andExpect(status().isForbidden());
        mockMvc.perform(get("/plan").session(seller))
                .andExpect(content().string(not(containsString(">PRO<"))));
    }

    @Test
    void 켜기_끄기_폼은_CSRF_토큰을_담는다() throws Exception {
        login("csrf02");

        lookup("csrf02")
                .andExpect(content().string(matchesPattern(
                        "(?s).*<form[^>]*action=\"/admin/subscriptions/pro\"[^>]*>\\s*<input type=\"hidden\" name=\"_csrf\".*")))
                .andExpect(content().string(matchesPattern(
                        "(?s).*<form[^>]*action=\"/admin/subscriptions/free\"[^>]*>\\s*<input type=\"hidden\" name=\"_csrf\".*")));
    }

    @Test
    void CSRF_토큰_없는_켜기는_거부된다() throws Exception {
        login("csrf01");

        mockMvc.perform(post(PAGE + "/pro").session(admin).param("username", "csrf01").param("expiresOn", ""))
                .andExpect(status().isForbidden());
    }

    @Test
    void 없는_아이디에_켜기를_하면_안내한다() throws Exception {
        grant(admin, "ghost", "")
                .andExpect(redirectedUrl(PAGE + "?username=ghost"));
        lookup("ghost").andExpect(content().string(containsString("해당 아이디의 회원이 없습니다")));
    }

    @Test
    void PRO인_Member도_탈퇴할_수_있다() throws Exception {
        MockHttpSession seller = login("withdrawpro");
        grant(admin, "withdrawpro", "2027-03-01");

        mockMvc.perform(post("/me/withdraw").session(seller).with(csrf())
                        .param("currentPassword", "password123")
                        .param("confirmed", "true"))
                .andExpect(redirectedUrl("/login?withdrawn"));

        MockHttpSession again = login("withdrawpro");
        mockMvc.perform(get("/more").session(again))
                .andExpect(content().string(containsString("<span class=\"plan-chip\">FREE</span>")));
    }
}
