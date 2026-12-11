package com.wonjaego.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.wonjaego.testsupport.AuthTestSupport;
import com.wonjaego.testsupport.RecordingMailSenderConfig;
import com.wonjaego.testsupport.RecordingMailSenderConfig.RecordingMailSender;
import com.wonjaego.testsupport.RecordingMailSenderConfig.SentMail;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

// 이메일 하나 = Member 하나: 아이디 찾기·비밀번호 재설정은 입력 이메일을 가입 때와 같은 규칙으로 정규화해
// 계정 하나를 찾는다.
@ActiveProfiles("test")
@AutoConfigureMockMvc
@SpringBootTest(webEnvironment = WebEnvironment.MOCK)
@Import(RecordingMailSenderConfig.class)
@Transactional
class EmailLookupTest {

    private static final Pattern RESET_LINK = Pattern.compile("/reset-password/confirm\\?token=([A-Za-z0-9_-]+)");

    @Autowired private MockMvc mockMvc;
    @Autowired private RecordingMailSender mailSender;

    @BeforeEach
    void clearMail() {
        mailSender.clear();
    }

    private void signUp(String username, String email) throws Exception {
        mockMvc.perform(AuthTestSupport.withRequiredConsents(post("/signup").with(csrf())
                        .param("username", username)
                        .param("password", "password123")
                        .param("businessName", "가게")
                        .param("email", email)))
                .andExpect(redirectedUrl("/login?registered"));
    }

    private ResultActions findUsername(String email) throws Exception {
        return mockMvc.perform(post("/find-username").with(csrf()).param("email", email));
    }

    private ResultActions requestReset(String email) throws Exception {
        return mockMvc.perform(post("/reset-password").with(csrf()).param("email", email));
    }

    @Test
    void 아이디_찾기는_대소문자와_앞뒤_공백을_무시하고_마스킹된_아이디_하나를_보여준다() throws Exception {
        signUp("finder01", "finder@example.com");

        findUsername("  FINDER@Example.com ")
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("입력하신 이메일로 가입된 아이디입니다.")))
                .andExpect(content().string(containsString(UsernameMasker.mask("finder01"))));
    }

    @Test
    void 아이디_찾기에_없는_이메일이면_계정_없음_안내다() throws Exception {
        findUsername("nobody@example.com")
                .andExpect(content().string(containsString("입력하신 이메일로 가입된 계정을 찾을 수 없습니다.")))
                .andExpect(content().string(not(containsString("입력하신 이메일로 가입된 아이디입니다."))));
    }

    @Test
    void 비밀번호_재설정은_계정_하나에_메일_한_통을_가입_이메일로_보낸다() throws Exception {
        signUp("reset01", "reset01@example.com");

        requestReset("reset01@example.com")
                .andExpect(content().string(containsString("재설정 링크를 보냈습니다")));

        assertThat(mailSender.sent()).hasSize(1);
        SentMail mail = mailSender.sent().get(0);
        assertThat(mail.to()).isEqualTo("reset01@example.com");
        assertThat(mail.subject()).isEqualTo("[원재고] 비밀번호 재설정 안내");
        assertThat(RESET_LINK.matcher(mail.text()).results().count()).isEqualTo(1);
    }

    @Test
    void 비밀번호_재설정은_대소문자와_공백을_다르게_입력해도_가입_이메일로_보낸다() throws Exception {
        signUp("reset02", "reset02@example.com");

        requestReset(" Reset02@EXAMPLE.com ");

        assertThat(mailSender.sent()).extracting(SentMail::to).containsExactly("reset02@example.com");
    }

    @Test
    void 비밀번호_재설정에_없는_이메일이면_메일을_보내지_않고_있는_이메일과_같은_응답이다() throws Exception {
        signUp("reset04", "reset04@example.com");
        String existing = requestReset("reset04@example.com").andReturn().getResponse().getContentAsString();
        mailSender.clear();

        String missing = requestReset("ghost@example.com")
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("재설정 링크를 보냈습니다")))
                .andReturn().getResponse().getContentAsString();

        assertThat(mailSender.sent()).isEmpty();
        assertThat(withoutCsrfToken(missing)).isEqualTo(withoutCsrfToken(existing));
    }

    // CSRF 토큰은 요청마다 달라지므로 비교에서 뺀다.
    private static String withoutCsrfToken(String html) {
        return html.replaceAll("name=\"_csrf\" content=\"[^\"]*\"", "name=\"_csrf\"").strip();
    }

    @Test
    void 메일의_재설정_링크로_새_비밀번호를_정하면_그_비밀번호로_로그인된다() throws Exception {
        signUp("reset03", "reset03@example.com");
        requestReset("reset03@example.com");
        Matcher link = RESET_LINK.matcher(mailSender.sent().get(0).text());
        assertThat(link.find()).isTrue();
        String token = link.group(1);

        mockMvc.perform(get("/reset-password/confirm").param("token", token))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("만료"))));
        mockMvc.perform(post("/reset-password/confirm").with(csrf())
                        .param("token", token)
                        .param("newPassword", "newpass1234")
                        .param("newPasswordConfirm", "newpass1234"))
                .andExpect(redirectedUrl("/login?reset"));

        mockMvc.perform(post("/login").with(csrf()).param("username", "reset03").param("password", "newpass1234"))
                .andExpect(redirectedUrl("/"));
        mockMvc.perform(post("/login").with(csrf()).param("username", "reset03").param("password", "password123"))
                .andExpect(redirectedUrl("/login?error"));
    }
}
