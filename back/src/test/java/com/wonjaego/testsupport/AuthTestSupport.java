package com.wonjaego.testsupport;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import jakarta.servlet.http.HttpSession;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

public final class AuthTestSupport {

    private AuthTestSupport() {
    }

    public static MockHttpSession signUpAndLogin(MockMvc mockMvc, String username, String password, String businessName)
            throws Exception {
        mockMvc.perform(withRequiredConsents(post("/signup")
                .with(csrf())
                .param("username", username)
                .param("password", password)
                .param("businessName", businessName)
                // 이메일은 신규 가입 필수값 — username 기반으로 만들어 테스트끼리 겹치지 않게 한다.
                .param("email", username + "@example.com")));

        MvcResult result = mockMvc.perform(post("/login")
                        .with(csrf())
                        .param("username", username)
                        .param("password", password))
                .andReturn();
        HttpSession session = result.getRequest().getSession(false);
        return (MockHttpSession) session;
    }

    // 회원가입 필수 약관 동의 3개를 모두 체크한 요청으로 만든다 — 동의 항목이 바뀌면 여기만 고친다.
    public static MockHttpServletRequestBuilder withRequiredConsents(MockHttpServletRequestBuilder request) {
        return request
                .param("agreeTermsOfService", "true")
                .param("agreePrivacyCollection", "true")
                .param("agreeAgeOver14", "true");
    }
}
