package com.wonjaego.admin;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.wonjaego.testsupport.AuthTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

// 관리자 아이디 설정을 비워 두면(운영 기본값) 아무도 관리자가 아니다 — 설정을 빠뜨려도 권한이 새지 않는다.
@ActiveProfiles("test")
@AutoConfigureMockMvc
@SpringBootTest(webEnvironment = WebEnvironment.MOCK)
@TestPropertySource(properties = "wonjaego.admin.usernames=")
@Transactional
class AdminNotConfiguredTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void 관리자_설정이_비면_누구도_관리자_화면에_들어갈_수_없다() throws Exception {
        MockHttpSession session = AuthTestSupport.signUpAndLogin(mockMvc, "nana", "password123", "가게");

        mockMvc.perform(get("/admin/subscriptions").session(session)).andExpect(status().isForbidden());
        mockMvc.perform(get("/more").session(session))
                .andExpect(content().string(not(containsString("/admin/subscriptions"))));
    }
}
