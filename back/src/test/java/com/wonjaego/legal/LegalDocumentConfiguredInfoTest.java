package com.wonjaego.legal;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

// 시행일·상호·사업자등록번호는 설정값만 채우면 코드 수정 없이 나타나야 한다.
@ActiveProfiles("test")
@AutoConfigureMockMvc
@SpringBootTest(webEnvironment = WebEnvironment.MOCK)
@TestPropertySource(properties = {
        "wonjaego.legal.effective-date=2027년 1월 1일",
        "wonjaego.legal.business-name=원재고상회",
        "wonjaego.legal.business-registration-number=123-45-67890"
})
class LegalDocumentConfiguredInfoTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void 설정값을_채우면_시행일과_사업자정보가_두_문서에_표시된다() throws Exception {
        for (String path : new String[] {"/privacy", "/terms"}) {
            mockMvc.perform(get(path))
                    .andExpect(content().string(containsString("시행일 2027년 1월 1일")))
                    .andExpect(content().string(containsString("원재고상회")))
                    .andExpect(content().string(containsString("123-45-67890")));
        }
    }
}
