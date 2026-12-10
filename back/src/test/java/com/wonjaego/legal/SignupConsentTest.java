package com.wonjaego.legal;

import static com.wonjaego.testsupport.AuthTestSupport.withRequiredConsents;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.stringContainsInOrder;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.wonjaego.member.Member;
import com.wonjaego.member.MemberRepository;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

// 회원가입 약관 동의: 필수 3개(이용약관·개인정보 수집·이용·만 14세 이상)를 서버에서도 검증하고,
// 가입에 성공하면 항목별로 문서 버전과 동의 시각을 약관 동의 이력으로 남긴다(ADR 0009).
@ActiveProfiles("test")
@AutoConfigureMockMvc
@SpringBootTest(webEnvironment = WebEnvironment.MOCK)
@Transactional
class SignupConsentTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MemberRepository memberRepository;

    @Autowired
    private ConsentRepository consentRepository;

    @Test
    void 필수_동의_3개를_모두_체크하면_가입되고_항목별_동의가_버전과_함께_기록된다() throws Exception {
        mockMvc.perform(withRequiredConsents(post("/signup").with(csrf())
                        .param("username", "consent1")
                        .param("password", "password123")
                        .param("businessName", "가게1")
                        .param("email", "consent1@example.com")))
                .andExpect(redirectedUrl("/login?registered"));

        Member member = memberRepository.findByUsername("consent1").orElseThrow();
        List<Consent> consents = consentRepository.findByMemberId(member.getId());

        assertThat(consents).extracting(Consent::getItem).containsExactlyInAnyOrder(
                ConsentItem.TERMS_OF_SERVICE, ConsentItem.PRIVACY_COLLECTION, ConsentItem.AGE_OVER_14);
        assertThat(consents).filteredOn(c -> c.getItem() == ConsentItem.PRIVACY_COLLECTION)
                .extracting(Consent::getDocumentVersion).containsExactly(LegalDocuments.PRIVACY_POLICY_VERSION);
        assertThat(consents).filteredOn(c -> c.getItem() != ConsentItem.PRIVACY_COLLECTION)
                .extracting(Consent::getDocumentVersion)
                .containsOnly(LegalDocuments.TERMS_OF_SERVICE_VERSION);
        assertThat(consents).allSatisfy(c -> assertThat(c.getAgreedAt()).isNotNull());
    }

    private static MockHttpServletRequestBuilder signupWithoutConsents(String username) {
        return post("/signup").with(csrf())
                .param("username", username)
                .param("password", "password123")
                .param("businessName", "입력유지상회")
                .param("email", username + "@example.com");
    }

    @ParameterizedTest
    @CsvSource({
            "agreeTermsOfService, 이용약관에 동의해주세요.",
            "agreePrivacyCollection, 개인정보 수집·이용에 동의해주세요.",
            "agreeAgeOver14, 만 14세 이상만 가입할 수 있어요."
    })
    void 필수_동의가_하나라도_빠지면_가입이_거부되고_입력값은_유지된다(String missingField, String expectedError)
            throws Exception {
        long consentsBefore = consentRepository.count();
        MockHttpServletRequestBuilder request = signupWithoutConsents("consent2");
        for (String field : new String[] {"agreeTermsOfService", "agreePrivacyCollection", "agreeAgeOver14"}) {
            if (!field.equals(missingField)) {
                request.param(field, "true");
            }
        }

        mockMvc.perform(request)
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(expectedError)))
                .andExpect(content().string(containsString("value=\"consent2\"")))
                .andExpect(content().string(containsString("value=\"입력유지상회\"")))
                .andExpect(content().string(containsString("value=\"consent2@example.com\"")));

        assertThat(memberRepository.findByUsername("consent2")).isEmpty();
        assertThat(consentRepository.count()).isEqualTo(consentsBefore);
    }

    @Test
    void 아이디가_중복돼_가입이_실패하면_동의_기록도_남지_않는다() throws Exception {
        mockMvc.perform(withRequiredConsents(signupWithoutConsents("consent3")));
        long consentsAfterFirstSignup = consentRepository.count();

        mockMvc.perform(withRequiredConsents(signupWithoutConsents("consent3")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("이미 사용 중")));

        assertThat(consentRepository.count()).isEqualTo(consentsAfterFirstSignup);
    }

    @Test
    void 가입_화면에_필수_동의_항목과_문서_보기_팝업_링크가_있다() throws Exception {
        // 문서 보기는 새 탭이 아니라 가입 화면 위 팝업으로 연다 — 새 탭에서 뒤로가면 가입 화면을 벗어나
        // 입력값이 사라지던 버그의 재발 방지. href 는 스크립트가 없을 때를 위해 실제 주소로 남긴다.
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/signup"))
                .andExpect(content().string(containsString("전체 동의")))
                .andExpect(content().string(containsString("name=\"agreeTermsOfService\"")))
                .andExpect(content().string(containsString("name=\"agreePrivacyCollection\"")))
                .andExpect(content().string(containsString("name=\"agreeAgeOver14\"")))
                .andExpect(content().string(containsString("href=\"/terms\" data-legal-sheet")))
                .andExpect(content().string(containsString("href=\"/privacy\" data-legal-sheet")))
                .andExpect(content().string(not(containsString("target=\"_blank\""))))
                .andExpect(content().string(containsString("<dialog class=\"bottom-sheet legal-sheet\"")))
                .andExpect(content().string(stringContainsInOrder(
                        "src=\"/js/bottom-sheet.js\"", "src=\"/js/legal-sheet.js\"")));
    }
}
