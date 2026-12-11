package com.wonjaego.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.wonjaego.testsupport.AuthTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

// 이메일 하나로는 Member 하나만 가입한다. 이메일은 앞뒤 공백 제거·소문자로 정규화해 비교·저장한다.
@ActiveProfiles("test")
@AutoConfigureMockMvc
@SpringBootTest(webEnvironment = WebEnvironment.MOCK)
@Transactional
class SignupEmailUniqueTest {

    private static final String DUPLICATE = "이미 가입된 이메일입니다";

    @Autowired private MockMvc mockMvc;
    @Autowired private MemberRepository memberRepository;
    @Autowired private PasswordEncoder passwordEncoder;

    private ResultActions signUp(String username, String email) throws Exception {
        return mockMvc.perform(AuthTestSupport.withRequiredConsents(post("/signup").with(csrf())
                .param("username", username)
                .param("password", "password123")
                .param("businessName", username + " 상점")
                .param("email", email)));
    }

    @Test
    void 같은_이메일로_다시_가입하면_이메일_중복으로_막는다() throws Exception {
        signUp("first01", "same@example.com").andExpect(redirectedUrl("/login?registered"));

        signUp("second01", "same@example.com")
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(DUPLICATE)));
    }

    @Test
    void 대소문자나_앞뒤_공백만_다른_이메일도_같은_이메일로_본다() throws Exception {
        signUp("first02", "Nana@Example.com").andExpect(redirectedUrl("/login?registered"));

        signUp("second02", "nana@example.com").andExpect(content().string(containsString(DUPLICATE)));
        signUp("third02", "  NANA@EXAMPLE.COM ").andExpect(content().string(containsString(DUPLICATE)));
    }

    @Test
    void 가입할_때_이메일을_정규화해_저장한다() throws Exception {
        signUp("store01", "  Store.Me@Example.COM ").andExpect(redirectedUrl("/login?registered"));

        assertThat(memberRepository.findByUsername("store01").orElseThrow().getEmail())
                .isEqualTo("store.me@example.com");
    }

    @Test
    void Gmail_점과_플러스_별칭은_다른_이메일이다() throws Exception {
        signUp("alias01", "nana@gmail.com").andExpect(redirectedUrl("/login?registered"));

        signUp("alias02", "nana+shop@gmail.com").andExpect(redirectedUrl("/login?registered"));
        signUp("alias03", "na.na@gmail.com").andExpect(redirectedUrl("/login?registered"));
    }

    @Test
    void 이메일_중복으로_막히면_입력값과_동의가_남고_아이디_찾기_비밀번호_재설정_링크가_보인다() throws Exception {
        signUp("keep01", "keep@example.com");

        signUp("keep02", "keep@example.com")
                .andExpect(content().string(matchesPattern("(?s).*id=\"username\"[^>]*value=\"keep02\".*")))
                .andExpect(content().string(matchesPattern("(?s).*id=\"email\"[^>]*value=\"keep@example.com\".*")))
                .andExpect(content().string(matchesPattern("(?s).*id=\"businessName\"[^>]*value=\"keep02 상점\".*")))
                .andExpect(content().string(matchesPattern(
                        "(?s).*name=\"agreeTermsOfService\"[^>]*checked=\"checked\".*")))
                .andExpect(content().string(containsString("href=\"/find-username\"")))
                .andExpect(content().string(containsString("href=\"/reset-password\"")));
    }

    @Test
    void 아이디가_중복이면_이메일보다_아이디_오류가_먼저다() throws Exception {
        signUp("dupid01", "dupid@example.com");

        signUp("dupid01", "dupid@example.com")
                .andExpect(content().string(containsString("이미 사용 중인 아이디입니다")));
    }

    @Test
    void 탈퇴한_Member의_이메일로는_다시_가입할_수_있다() throws Exception {
        MockHttpSession session = AuthTestSupport.signUpAndLogin(mockMvc, "leaver01", "password123", "가게");
        mockMvc.perform(post("/me/withdraw").session(session).with(csrf())
                        .param("currentPassword", "password123")
                        .param("confirmed", "true"))
                .andExpect(redirectedUrl("/login?withdrawn"));

        signUp("leaver02", "leaver01@example.com").andExpect(redirectedUrl("/login?registered"));
    }

    @Test
    void 이메일이_비어_있는_예전_Member도_로그인할_수_있다() throws Exception {
        memberRepository.saveAndFlush(new Member("legacy01", passwordEncoder.encode("password123"), "가게", null));
        memberRepository.saveAndFlush(new Member("legacy02", passwordEncoder.encode("password123"), "가게", null));

        mockMvc.perform(post("/login").with(csrf()).param("username", "legacy02").param("password", "password123"))
                .andExpect(redirectedUrl("/"));
    }
}
