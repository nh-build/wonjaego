package com.wonjaego.plan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.wonjaego.member.MemberRepository;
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

// 회원 탈퇴(ADR 0010·0011): 그 Member의 구독, 대상이 그 Member인 요금제 변경 이력, AI 사용량이 함께 즉시 삭제된다.
// 처리자는 아이디 문자열 스냅샷이라 관리자가 탈퇴해도 그가 처리한 다른 Member의 이력은 남는다.
@ActiveProfiles("test")
@AutoConfigureMockMvc
@SpringBootTest(webEnvironment = WebEnvironment.MOCK)
@Import(StubNameSuggestionClientConfig.class)
@TestPropertySource(properties = "wonjaego.admin.usernames=adminW1,adminW2")
@Transactional
class PlanWithdrawalTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private MemberRepository memberRepository;
    @Autowired private SubscriptionRepository subscriptionRepository;
    @Autowired private PlanChangeRepository planChangeRepository;
    @Autowired private AiUsageRepository aiUsageRepository;

    private MockHttpSession login(String username) throws Exception {
        return AuthTestSupport.signUpAndLogin(mockMvc, username, "password123", "가게");
    }

    private Long memberId(String username) {
        return memberRepository.findByUsername(username).orElseThrow().getId();
    }

    private void grant(MockHttpSession admin, String username) throws Exception {
        mockMvc.perform(post("/admin/subscriptions/pro").session(admin).with(csrf())
                        .param("username", username).param("expiresOn", ""))
                .andExpect(status().is3xxRedirection());
    }

    private void suggest(MockHttpSession session) throws Exception {
        mockMvc.perform(multipart("/products/name-suggestions")
                        .file(new MockMultipartFile("photo", "item.jpg", "image/jpeg", new byte[] {1, 2, 3}))
                        .session(session).with(csrf()))
                .andExpect(status().isOk());
    }

    private void withdraw(MockHttpSession session) throws Exception {
        mockMvc.perform(post("/me/withdraw").session(session).with(csrf())
                        .param("currentPassword", "password123")
                        .param("confirmed", "true"))
                .andExpect(redirectedUrl("/login?withdrawn"));
    }

    private void assertPlanDataDeleted(Long memberId) {
        assertPlanData(memberId, false);
    }

    private void assertPlanDataKept(Long memberId) {
        assertPlanData(memberId, true);
    }

    // 구독, 대상이 그 Member인 요금제 변경 이력, AI 사용량이 각각 있는지(present) 없는지.
    private void assertPlanData(Long memberId, boolean present) {
        assertThat(subscriptionRepository.findByMemberId(memberId).isPresent()).isEqualTo(present);
        assertThat(planChangeRepository.findByMemberIdOrderByChangedAtDescIdDesc(memberId).isEmpty()).isEqualTo(!present);
        assertThat(aiUsageRepository.findAll().stream()
                .anyMatch(usage -> usage.getMember().getId().equals(memberId))).isEqualTo(present);
    }

    @Test
    void 탈퇴하면_그_Member의_구독_이력_AI_사용량이_모두_지워지고_다른_Member의_것은_남는다() throws Exception {
        MockHttpSession admin = login("adminW1");
        MockHttpSession leaving = login("leave01");
        MockHttpSession staying = login("stay01");
        for (MockHttpSession seller : new MockHttpSession[] {leaving, staying}) {
            suggest(seller);
        }
        grant(admin, "leave01");
        grant(admin, "stay01");
        Long leavingId = memberId("leave01");
        Long stayingId = memberId("stay01");

        withdraw(leaving);

        assertPlanDataDeleted(leavingId);
        assertPlanDataKept(stayingId);
    }

    @Test
    void 관리자가_탈퇴해도_그가_처리한_다른_Member의_이력은_남는다() throws Exception {
        MockHttpSession leavingAdmin = login("adminW1");
        login("target01");
        grant(leavingAdmin, "target01");

        withdraw(leavingAdmin);

        mockMvc.perform(get("/admin/subscriptions").param("username", "target01").session(login("adminW2")))
                .andExpect(content().string(containsString("FREE → PRO(무기한)")))
                .andExpect(content().string(matchesPattern("(?s).*class=\"history-meta\">[^<]*· adminW1<.*")));
    }

    @Test
    void 같은_아이디로_재가입하면_FREE_사용량_0_이력_없음으로_시작한다() throws Exception {
        MockHttpSession admin = login("adminW1");
        MockHttpSession seller = login("again01");
        suggest(seller);
        grant(admin, "again01");

        withdraw(seller);
        MockHttpSession again = login("again01");

        mockMvc.perform(get("/plan").session(again))
                .andExpect(content().string(matchesPattern(
                        "(?s).*class=\"plan-summary\">.*?class=\"plan-badge[^\"]*\"[^>]*>\\s*FREE\\s*<.*")))
                .andExpect(content().string(matchesPattern("(?s).*class=\"usage-count\"[^>]*>\\s*0 / 무제한\\s*<.*")));
        mockMvc.perform(get("/admin/subscriptions").param("username", "again01").session(admin))
                .andExpect(content().string(containsString("변경 이력이 없습니다")));
    }

    @Test
    void 탈퇴_확인_화면에_구독_요금제_변경_이력_AI_사용량도_삭제된다고_적혀_있다() throws Exception {
        mockMvc.perform(get("/me/withdraw").session(login("notice01")))
                .andExpect(content().string(containsString("<li>구독(요금제·만료일)과 요금제 변경 이력, AI 사용량</li>")));
    }
}
