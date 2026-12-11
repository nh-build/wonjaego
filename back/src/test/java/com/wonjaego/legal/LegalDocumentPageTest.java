package com.wonjaego.legal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.wonjaego.testsupport.AuthTestSupport;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

// 법적 문서(이용약관·개인정보처리방침)는 앱스토어 제출용 공개 URL이라 비로그인으로 열려야 한다.
@ActiveProfiles("test")
@AutoConfigureMockMvc
@SpringBootTest(webEnvironment = WebEnvironment.MOCK)
@Transactional
class LegalDocumentPageTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void 개인정보처리방침은_로그인_없이_열린다() throws Exception {
        mockMvc.perform(get("/privacy"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("개인정보처리방침")));
    }

    @Test
    void 이용약관은_로그인_없이_열린다() throws Exception {
        mockMvc.perform(get("/terms"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("이용약관")));
    }

    @Test
    void 개인정보처리방침에_책임자와_국외이전_대상이_모두_나온다() throws Exception {
        mockMvc.perform(get("/privacy"))
                .andExpect(content().string(containsString("장나현")))
                .andExpect(content().string(containsString("대표(운영자)")))
                .andExpect(content().string(containsString("wonjaego.official@gmail.com")))
                .andExpect(content().string(containsString("호주 (시드니 리전)")))
                .andExpect(content().string(containsString("Gmail SMTP")))
                .andExpect(content().string(containsString("상품 사진·선택한 분류")))
                .andExpect(content().string(containsString(
                        "Google 정책에 따름(서비스 개선 및 AI 모델 학습에 이용될 수 있음)")))
                .andExpect(content().string(containsString("AI 추천 미사용 시 전송 안 됨")));
    }

    @Test
    void 이용약관에_무료_고지와_면책_준거법이_나온다() throws Exception {
        mockMvc.perform(get("/terms"))
                .andExpect(content().string(containsString("현재 무료로 제공합니다")))
                .andExpect(content().string(containsString("AI 상품명 추천 결과는 참고용")))
                .andExpect(content().string(containsString("API 키의 발급·보관·폐기는 회원의 책임")))
                .andExpect(content().string(containsString("판매 채널 연동의 지연·오류")))
                .andExpect(content().string(containsString("대한민국 법률")))
                .andExpect(content().string(containsString("「민사소송법」에 따른 관할 법원")));
    }

    @Test
    void 운영자_전화번호는_어디에도_표시되지_않는다() throws Exception {
        // 권익침해 구제기관(118·1833-6972 등) 대표번호는 법정 안내라 예외 — 운영자·책임자 쪽에는
        // "전화" 항목도, 휴대폰·지역번호 형태의 개인 번호도 없어야 한다.
        // CSRF 토큰(무작위 문자열)이 우연히 번호처럼 보일 수 있어 meta 태그는 빼고 본다.
        Pattern personalPhone = Pattern.compile("(?<![\\w-])0\\d{1,2}[-. ]?\\d{3,4}[-. ]?\\d{4}(?![\\w-])");
        for (String path : new String[] {"/privacy", "/terms"}) {
            String html = mockMvc.perform(get(path)).andReturn().getResponse().getContentAsString()
                    .replaceAll("<meta name=\"_csrf\"[^>]*>", "");
            assertThat(html).doesNotContain("전화");
            assertThat(personalPhone.matcher(html).find()).as("개인 전화번호 형태가 없어야 한다").isFalse();
        }
    }

    @Test
    void 시행일과_사업자정보는_설정값이_비어_있으면_표시되지_않는다() throws Exception {
        for (String path : new String[] {"/privacy", "/terms"}) {
            mockMvc.perform(get(path))
                    .andExpect(content().string(not(containsString("legal-effective-date"))))
                    .andExpect(content().string(not(containsString("legal-business-name"))))
                    .andExpect(content().string(not(containsString("사업자등록번호"))));
        }
    }

    @Test
    void 더보기에서_이용약관과_개인정보처리방침으로_바로_갈_수_있다() throws Exception {
        MockHttpSession session = AuthTestSupport.signUpAndLogin(mockMvc, "legalmore1", "password123", "가게1");

        mockMvc.perform(get("/more").session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("href=\"/terms\" data-legal-sheet")))
                .andExpect(content().string(containsString("href=\"/privacy\" data-legal-sheet")))
                .andExpect(content().string(containsString("<dialog class=\"bottom-sheet legal-sheet\"")))
                .andExpect(content().string(not(containsString("이용약관 · 개인정보"))));
    }

    @Test
    void 약관_팝업_스크립트는_로그인_없이_받을_수_있다() throws Exception {
        // 가입 화면은 비로그인 상태에서 팝업을 띄우므로 스크립트도 공개여야 한다.
        mockMvc.perform(get("/js/legal-sheet.js"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("data-legal-sheet")));
    }

    @Test
    void 공용_바텀시트_스크립트는_로그인_없이_받을_수_있다() throws Exception {
        // 법적 문서 팝업·업그레이드 안내 팝업이 함께 쓰는 공용 모듈. 가입 화면(비로그인)에서도 필요하다.
        mockMvc.perform(get("/js/bottom-sheet.js"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("BottomSheet")));
    }

    @Test
    void 공개_약관_페이지는_팝업_없이_단독_페이지로_열린다() throws Exception {
        for (String path : new String[] {"/privacy", "/terms"}) {
            mockMvc.perform(get(path))
                    .andExpect(status().isOk())
                    .andExpect(content().string(containsString("class=\"legal-topbar\"")))
                    .andExpect(content().string(containsString("class=\"legal-page\"")))
                    .andExpect(content().string(not(containsString("<dialog"))));
        }
    }

    @Test
    void 로그인_화면에_법적_문서_링크가_있다() throws Exception {
        mockMvc.perform(get("/login"))
                .andExpect(content().string(containsString("href=\"/terms\"")))
                .andExpect(content().string(containsString("href=\"/privacy\"")));
    }

    @Test
    void 개인정보처리방침에_탈퇴_기록_1년_보관이_적혀_있고_버전이_1_2이다() throws Exception {
        assertThat(LegalDocuments.PRIVACY_POLICY_VERSION).isEqualTo("1.2");
        mockMvc.perform(get("/privacy"))
                .andExpect(content().string(containsString(
                        "탈퇴 기록(회원 내부 ID, 이용약관·개인정보 동의 시각, 탈퇴 시각): 탈퇴일로부터 1년 보관 후 삭제")))
                .andExpect(content().string(containsString("이메일·아이디 등 식별 정보는 포함하지 않음")))
                .andExpect(content().string(containsString("버전 1.2")));
    }

    @Test
    void 개인정보처리방침에_요금제와_AI_사용_기록의_처리와_탈퇴_시_즉시_파기가_적혀_있다() throws Exception {
        mockMvc.perform(get("/privacy"))
                .andExpect(content().string(containsString("요금제(FREE/PRO), 구독 만료일, 요금제 변경 이력, AI 기능별 월 사용 횟수")))
                .andExpect(content().string(containsString(
                        "요금제·구독 만료일·요금제 변경 이력·AI 기능별 월 사용 횟수: 회원 탈퇴 시 즉시 파기")));
    }
}
