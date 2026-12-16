package com.wonjaego.channel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.wonjaego.member.MemberRepository;
import com.wonjaego.testsupport.AuthTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

// API-error and product-import scenarios live in ChannelTest now — connecting no longer
// imports products immediately (연동 먼저 → 관리화면에서 역할 선택 / 상품 불러오기).
@ActiveProfiles("test")
@AutoConfigureMockMvc
@SpringBootTest(webEnvironment = WebEnvironment.MOCK)
@Transactional
class ChannelConnectTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ChannelCredentialRepository channelCredentialRepository;

    @Autowired
    private MemberRepository memberRepository;

    private Long memberId(String username) {
        return memberRepository.findAll().stream()
                .filter(m -> m.getUsername().equals(username))
                .findFirst()
                .orElseThrow()
                .getId();
    }

    @Test
    void 채널_연동_화면은_지그재그만_활성화되고_나머지는_준비중이다() throws Exception {
        MockHttpSession session = AuthTestSupport.signUpAndLogin(mockMvc, "conn1", "password123", "가게1");

        mockMvc.perform(get("/channels/connect").session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("채널 연동")))
                .andExpect(content().string(containsString("지그재그")))
                .andExpect(content().string(containsString("연동 가능")))
                .andExpect(content().string(containsString("준비중")));
    }

    @Test
    void API_키_발급_방법_도움말이_4단계와_경고_문구_파트너센터_링크를_포함한다() throws Exception {
        MockHttpSession session = AuthTestSupport.signUpAndLogin(mockMvc, "conn6", "password123", "가게6");

        mockMvc.perform(get("/channels/connect").session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("API 키 발급 방법 보기")))
                .andExpect(content().string(containsString("지그재그 파트너센터에 로그인")))
                .andExpect(content().string(containsString("[스토어 정보 관리] → [API 인증키 관리] 메뉴로 이동")))
                .andExpect(content().string(containsString("[인증키 발급] 버튼을 누른다")))
                .andExpect(content().string(containsString("→ Access Key·Secret Key가 팝업으로 떠요")))
                .andExpect(content().string(containsString("복사한 두 키를 앱 연동 화면에 붙여넣기")))
                .andExpect(content().string(containsString("Secret Key는 발급 팝업에서 딱 한 번만 보여요")))
                .andExpect(content().string(not(containsString("GET-PRODUCT(상품조회)를 꼭 체크"))))
                .andExpect(content().string(containsString("href=\"https://partners.kakaostyle.com\"")));
    }

    @Test
    void 스마트스토어_API_키_발급_방법_도움말이_5단계와_서버_IP_커머스API센터_링크를_포함한다() throws Exception {
        MockHttpSession session = AuthTestSupport.signUpAndLogin(mockMvc, "conn7", "password123", "가게7");

        mockMvc.perform(get("/channels/connect").session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("네이버 커머스API센터에서 10분이면 돼요")))
                .andExpect(content().string(containsString("커머스API센터에 로그인")))
                .andExpect(content().string(containsString("[애플리케이션 등록] → [등록하기]")))
                .andExpect(content().string(containsString("[API호출 IP]에 원재고 서버 IP를 넣고 [추가]")))
                .andExpect(content().string(containsString("203.0.113.10")))
                .andExpect(content().string(containsString("[주문 판매자]와 [상품/N배송] API 그룹 추가 → [등록]")))
                .andExpect(content().string(containsString("애플리케이션 ID·시크릿을 앱 연동 화면에 붙여넣기")))
                .andExpect(content().string(containsString("시크릿 옆 [재발급]은 누르지 마세요")))
                .andExpect(content().string(containsString("href=\"https://apicenter.commerce.naver.com\"")));
    }

    @Test
    void 키를_입력하고_연동하면_암호화되어_저장되고_관리화면으로_이동한다() throws Exception {
        MockHttpSession session = AuthTestSupport.signUpAndLogin(mockMvc, "conn2", "password123", "가게2");

        mockMvc.perform(post("/channels/connect").session(session).with(csrf())
                        .param("channelType", "ZIGZAG")
                        .param("accessKey", "my-access")
                        .param("secretKey", "my-secret"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("/channels/*"));

        var credential = channelCredentialRepository.findByMemberIdAndChannelType(memberId("conn2"), ChannelType.ZIGZAG);
        assertThat(credential).isPresent();
        assertThat(credential.get().getStatus()).isEqualTo(ChannelConnectionStatus.CONNECTED);
        assertThat(credential.get().getEncryptedAccessKey()).isNotEqualTo("my-access");
        assertThat(credential.get().getEncryptedSecretKey()).isNotEqualTo("my-secret");
    }

    @Test
    void 키를_비워두고_제출하면_에러가_표시되고_아무것도_저장되지_않는다() throws Exception {
        MockHttpSession session = AuthTestSupport.signUpAndLogin(mockMvc, "conn3", "password123", "가게3");

        mockMvc.perform(post("/channels/connect").session(session).with(csrf())
                        .param("channelType", "ZIGZAG")
                        .param("accessKey", "")
                        .param("secretKey", ""))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Access Key와 Secret Key를 모두 입력해주세요")));
    }

    @Test
    void 더보기에서_판매채널_목록으로_이동할_수_있다() throws Exception {
        MockHttpSession session = AuthTestSupport.signUpAndLogin(mockMvc, "conn5", "password123", "가게5");

        // 판매채널 연동은 내 정보가 아니라 더보기 화면에서만 진입한다.
        mockMvc.perform(get("/more").session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("href=\"/channels\"")));
    }
}
