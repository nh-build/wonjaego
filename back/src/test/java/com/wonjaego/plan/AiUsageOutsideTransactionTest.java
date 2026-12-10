package com.wonjaego.plan;

import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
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

// 운영처럼 바깥 트랜잭션 없이 AI 사용 관문이 사용량을 올리는지 본다. 다른 테스트들은 @Transactional 이라
// 테스트 트랜잭션이 "트랜잭션 없이 UPDATE 쿼리 실행" 같은 운영 전용 실패를 가린다.
// 데이터가 실제로 커밋되므로 이 테스트 전용 메모리 DB를 쓴다(샘플 데이터 테스트 등 다른 테스트로 새지 않게).
@ActiveProfiles("test")
@AutoConfigureMockMvc
@SpringBootTest(webEnvironment = WebEnvironment.MOCK)
@Import(StubNameSuggestionClientConfig.class)
@TestPropertySource(properties = "spring.datasource.url=jdbc:h2:mem:ai-usage-no-tx-test;DB_CLOSE_DELAY=-1")
class AiUsageOutsideTransactionTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void 트랜잭션_밖에서도_첫_사용은_행을_만들고_다음부터는_올린다() throws Exception {
        MockHttpSession session = AuthTestSupport.signUpAndLogin(mockMvc, "notx1", "password123", "가게");

        for (int i = 0; i < 3; i++) {
            mockMvc.perform(multipart("/products/name-suggestions")
                            .file(new MockMultipartFile("photo", "item.jpg", "image/jpeg", new byte[] {1, 2, 3}))
                            .session(session).with(csrf()))
                    .andExpect(status().isOk());
        }

        mockMvc.perform(get("/plan").session(session))
                .andExpect(content().string(matchesPattern("(?s).*class=\"usage-count\"[^>]*>\\s*3 / 무제한\\s*<.*")));
    }
}
