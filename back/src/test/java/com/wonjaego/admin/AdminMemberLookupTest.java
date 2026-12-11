package com.wonjaego.admin;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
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

// 관리자: 설정값(관리자 아이디 목록)에 든 Member만 관리자 화면에 들어가 아이디로 Member를 찾아
// 적용 요금제와 이번 달 AI 사용량/한도를 본다. 일반 Member는 항목도 안 보이고 주소로 들어가도 403.
@ActiveProfiles("test")
@AutoConfigureMockMvc
@SpringBootTest(webEnvironment = WebEnvironment.MOCK)
@Import(StubNameSuggestionClientConfig.class)
@TestPropertySource(properties = {
        "wonjaego.admin.usernames= adminA , adminB",
        "wonjaego.plan.limits.free.namesuggestion=5"
})
@Transactional
class AdminMemberLookupTest {

    private static final String ADMIN_PAGE = "/admin/subscriptions";

    @Autowired
    private MockMvc mockMvc;

    private MockHttpSession login(String username) throws Exception {
        return AuthTestSupport.signUpAndLogin(mockMvc, username, "password123", username + "상점");
    }

    @Test
    void 비로그인은_로그인_화면으로_보낸다() throws Exception {
        mockMvc.perform(get(ADMIN_PAGE))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }

    @Test
    void 관리자가_아닌_Member는_403이다() throws Exception {
        MockHttpSession seller = login("seller01");

        mockMvc.perform(get(ADMIN_PAGE).session(seller)).andExpect(status().isForbidden());
        mockMvc.perform(get(ADMIN_PAGE).param("username", "seller01").session(seller))
                .andExpect(status().isForbidden());
    }

    @Test
    void 목록에_든_아이디는_관리자_화면에_들어간다() throws Exception {
        mockMvc.perform(get(ADMIN_PAGE).session(login("adminA")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("name=\"username\"")));
        mockMvc.perform(get(ADMIN_PAGE).session(login("adminB")))
                .andExpect(status().isOk());
    }

    @Test
    void 아이디로_찾으면_상호명_적용_요금제_이번_달_AI_사용량이_보인다() throws Exception {
        MockHttpSession target = login("lookup01");
        mockMvc.perform(multipart("/products/name-suggestions")
                        .file(new MockMultipartFile("photo", "item.jpg", "image/jpeg", new byte[] {1, 2, 3}))
                        .session(target).with(csrf()))
                .andExpect(status().isOk());

        mockMvc.perform(get(ADMIN_PAGE).param("username", " lookup01 ").session(login("adminA")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("lookup01")))
                .andExpect(content().string(containsString("lookup01상점")))
                .andExpect(content().string(matchesPattern("(?s).*class=\"plan-badge[^\"]*\"[^>]*>\\s*FREE\\s*<.*")))
                .andExpect(content().string(containsString("AI 상품명 추천")))
                .andExpect(content().string(matchesPattern("(?s).*class=\"usage-count\"[^>]*>\\s*1 / 5\\s*<.*")));
    }

    @Test
    void 없는_아이디는_안내한다() throws Exception {
        mockMvc.perform(get(ADMIN_PAGE).param("username", "nobody").session(login("adminA")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("해당 아이디의 회원이 없습니다")));
    }

    @Test
    void 더보기의_관리자_항목은_관리자에게만_보인다() throws Exception {
        mockMvc.perform(get("/more").session(login("adminA")))
                .andExpect(content().string(containsString("href=\"/admin/subscriptions\"")))
                .andExpect(content().string(containsString(">관리자<")));

        mockMvc.perform(get("/more").session(login("seller02")))
                .andExpect(content().string(not(containsString("/admin/subscriptions"))));
    }
}
