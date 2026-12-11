package com.wonjaego.plan;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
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

// 만료일은 그 날의 한국 시간 하루 끝까지 유효하다. 지나면 배치 없이 바로 FREE로 취급되고,
// 내 요금제·더보기·관리자 화면의 표시가 실제 한도 적용과 일치한다.
@ActiveProfiles("test")
@AutoConfigureMockMvc
@SpringBootTest(webEnvironment = WebEnvironment.MOCK)
@Import({StubNameSuggestionClientConfig.class, TestClockConfig.class})
@TestPropertySource(properties = {
        "wonjaego.admin.usernames=adminE",
        "wonjaego.plan.limits.free.namesuggestion=1"
})
@Transactional
class PlanExpiryTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MutableClock clock;

    private MockHttpSession admin;

    @BeforeEach
    void setUp() throws Exception {
        at(2027, 1, 15, 12, 0);
        admin = login("adminE");
    }

    private void at(int year, int month, int day, int hour, int minute) {
        clock.setTo(ZonedDateTime.of(year, month, day, hour, minute, 0, 0, TestClockConfig.SEOUL));
    }

    private MockHttpSession login(String username) throws Exception {
        return AuthTestSupport.signUpAndLogin(mockMvc, username, "password123", "가게");
    }

    private void grant(String username, String expiresOn) throws Exception {
        mockMvc.perform(post("/admin/subscriptions/pro").session(admin).with(csrf())
                        .param("username", username).param("expiresOn", expiresOn))
                .andExpect(status().is3xxRedirection());
    }

    private ResultActions suggest(MockHttpSession session) throws Exception {
        return mockMvc.perform(multipart("/products/name-suggestions")
                .file(new MockMultipartFile("photo", "item.jpg", "image/jpeg", new byte[] {1, 2, 3}))
                .session(session).with(csrf()));
    }

    private ResultActions myPlan(MockHttpSession session) throws Exception {
        return mockMvc.perform(get("/plan").session(session)).andExpect(status().isOk());
    }

    private static String badge(String plan) {
        return "(?s).*class=\"plan-summary\">.*?class=\"plan-badge[^\"]*\"[^>]*>\\s*" + plan + "\\s*<.*";
    }

    private static String moreChip(String plan) {
        return "<span class=\"plan-chip\">" + plan + "</span>";
    }

    @Test
    void 만료일_당일_23시59분에는_PRO이고_다음_날_0시에는_FREE_한도가_적용된다() throws Exception {
        MockHttpSession seller = login("edge01");
        suggest(seller).andExpect(status().isOk());
        grant("edge01", "2027-01-20");

        at(2027, 1, 20, 23, 59);
        suggest(seller).andExpect(status().isOk());

        at(2027, 1, 21, 0, 0);
        suggest(seller)
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.plan").value("FREE"));
    }

    @Test
    void FREE면_내_요금제에_FREE_배지와_PRO_혜택_문의하기가_보인다() throws Exception {
        MockHttpSession seller = login("view01");

        myPlan(seller)
                .andExpect(content().string(matchesPattern(badge("FREE"))))
                .andExpect(content().string(containsString("PRO 혜택")))
                .andExpect(content().string(containsString(">문의하기<")))
                .andExpect(content().string(not(containsString("PRO 기간이 끝났어요"))));
        mockMvc.perform(get("/more").session(seller)).andExpect(content().string(containsString(moreChip("FREE"))));
    }

    @Test
    void 기한이_있는_PRO면_PRO_배지와_만료일이_보이고_사용량은_PRO_기준이다() throws Exception {
        MockHttpSession seller = login("view02");
        grant("view02", "2027-03-01");

        myPlan(seller)
                .andExpect(content().string(matchesPattern(badge("PRO"))))
                .andExpect(content().string(containsString("만료일 2027-03-01까지")))
                .andExpect(content().string(matchesPattern("(?s).*class=\"usage-count\"[^>]*>\\s*0 / 무제한\\s*<.*")));
        mockMvc.perform(get("/more").session(seller)).andExpect(content().string(containsString(moreChip("PRO"))));
    }

    @Test
    void 무기한_PRO면_PRO_배지와_무기한이_보인다() throws Exception {
        MockHttpSession seller = login("view03");
        grant("view03", "");

        myPlan(seller)
                .andExpect(content().string(matchesPattern(badge("PRO"))))
                .andExpect(content().string(containsString(">무기한<")))
                .andExpect(content().string(not(containsString("PRO 혜택"))))
                .andExpect(content().string(containsString(">문의하기<")));
        mockMvc.perform(get("/more").session(seller)).andExpect(content().string(containsString(moreChip("PRO"))));
    }

    @Test
    void 만료된_PRO면_FREE_배지와_PRO_기간이_끝났다는_안내가_보이고_FREE_한도가_적용된다() throws Exception {
        MockHttpSession seller = login("view04");
        grant("view04", "2027-01-20");
        at(2027, 1, 21, 9, 0);

        myPlan(seller)
                .andExpect(content().string(matchesPattern(badge("FREE"))))
                .andExpect(content().string(containsString("PRO 기간이 끝났어요(2027-01-20)")))
                .andExpect(content().string(containsString("PRO 혜택")))
                .andExpect(content().string(matchesPattern("(?s).*class=\"usage-count\"[^>]*>\\s*0 / 1\\s*<.*")));
        mockMvc.perform(get("/more").session(seller)).andExpect(content().string(containsString(moreChip("FREE"))));
    }

    @Test
    void 관리자_화면은_만료된_PRO를_저장값과_적용값으로_구분해_보여_준다() throws Exception {
        login("view05");
        grant("view05", "2027-01-20");
        at(2027, 1, 21, 9, 0);

        mockMvc.perform(get("/admin/subscriptions").param("username", "view05").session(admin))
                .andExpect(content().string(containsString("class=\"stored-subscription\">PRO(2027-01-20까지)<")))
                .andExpect(content().string(matchesPattern(
                        "(?s).*class=\"applied-plan\">.*?>\\s*FREE\\s*<.*?class=\"expired-note\">만료됨<.*")));
    }
}
