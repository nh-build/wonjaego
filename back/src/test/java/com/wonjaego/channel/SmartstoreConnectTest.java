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

import com.wonjaego.integration.smartstore.SmartstoreApiClient;
import com.wonjaego.integration.smartstore.SmartstoreApiException.Reason;
import com.wonjaego.member.MemberRepository;
import com.wonjaego.testsupport.AuthTestSupport;
import com.wonjaego.testsupport.FakeSmartstoreApiClient;
import com.wonjaego.testsupport.StubSmartstoreApiClientConfig;
import java.time.LocalDateTime;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

// 스마트스토어 시험 운영(ADR 0013): 설정값으로 정한 셀러만 연결할 수 있고, 토큰을 실제로 받아 본 뒤에만 저장한다.
@ActiveProfiles("test")
@AutoConfigureMockMvc
@SpringBootTest(webEnvironment = WebEnvironment.MOCK)
@Import(StubSmartstoreApiClientConfig.class)
@TestPropertySource(properties = {
        "wonjaego.smartstore.pilot-usernames= pilot01 , pilot02",
        "wonjaego.smartstore.server-ip=203.0.113.7"
})
@Transactional
class SmartstoreConnectTest {

    private static final String PILOT = "pilot01";
    private static final String OTHER = "seller01";
    private static final String SERVER_IP = "203.0.113.7";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ChannelCredentialRepository channelCredentialRepository;

    @Autowired
    private ChannelCredentialService channelCredentialService;

    @Autowired
    private MemberRepository memberRepository;

    @Autowired
    private SmartstoreApiClient smartstoreApiClient;

    @BeforeEach
    void resetClient() {
        fakeClient().reset();
    }

    private FakeSmartstoreApiClient fakeClient() {
        return (FakeSmartstoreApiClient) smartstoreApiClient;
    }

    private MockHttpSession login(String username) throws Exception {
        return AuthTestSupport.signUpAndLogin(mockMvc, username, "password123", username + "상점");
    }

    private ResultActions connect(MockHttpSession session, String applicationId, String secret) throws Exception {
        return mockMvc.perform(post("/channels/connect").session(session).with(csrf())
                .param("channelType", "SMARTSTORE")
                .param("accessKey", applicationId)
                .param("secretKey", secret));
    }

    private Optional<ChannelCredential> credentialOf(String username) {
        Long memberId = memberRepository.findAll().stream()
                .filter(m -> m.getUsername().equals(username)).findFirst().orElseThrow().getId();
        return channelCredentialRepository.findByMemberIdAndChannelType(memberId, ChannelType.SMARTSTORE);
    }

    @Test
    void 대상_셀러는_목록에서_스마트스토어_연동으로_들어간다() throws Exception {
        mockMvc.perform(get("/channels").session(login(PILOT)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("/channels/connect?channelType=SMARTSTORE")));
    }

    @Test
    void 대상_셀러의_연동_화면에는_스마트스토어_입력란과_IP가_담긴_안내가_있다() throws Exception {
        mockMvc.perform(get("/channels/connect").param("channelType", "SMARTSTORE").session(login(PILOT)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("placeholder=\"애플리케이션 ID\"")))
                .andExpect(content().string(containsString("placeholder=\"애플리케이션 시크릿\"")))
                .andExpect(content().string(containsString("커머스API센터에 가입")))
                .andExpect(content().string(containsString("API 호출 IP")))
                .andExpect(content().string(containsString(SERVER_IP)));
    }

    @Test
    void 대상이_아닌_셀러에게는_스마트스토어가_준비중이다() throws Exception {
        MockHttpSession session = login(OTHER);

        mockMvc.perform(get("/channels").session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("준비중")))
                .andExpect(content().string(not(containsString("channelType=SMARTSTORE"))));
        mockMvc.perform(get("/channels/connect").param("channelType", "SMARTSTORE").session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("준비중")))
                .andExpect(content().string(not(containsString("애플리케이션 ID"))))
                .andExpect(content().string(not(containsString(SERVER_IP))));
    }

    @Test
    void 대상이_아닌_셀러가_직접_요청해도_거절된다() throws Exception {
        connect(login(OTHER), "my-app", "my-secret")
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("아직 연동을 지원하지 않는 채널이에요")));

        assertThat(credentialOf(OTHER)).isEmpty();
    }

    @Test
    void 올바른_키로_연결하면_암호화해_저장하고_관리_화면으로_간다() throws Exception {
        MockHttpSession session = login(PILOT);

        String manageUrl = connect(session, "my-app", "my-secret")
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("/channels/*"))
                .andReturn().getResponse().getRedirectedUrl();

        ChannelCredential credential = credentialOf(PILOT).orElseThrow();
        assertThat(credential.getStatus()).isEqualTo(ChannelConnectionStatus.CONNECTED);
        assertThat(credential.getEncryptedAccessKey()).doesNotContain("my-app");
        assertThat(credential.getEncryptedSecretKey()).doesNotContain("my-secret");
        mockMvc.perform(get(manageUrl).session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("스마트스토어 관리")));
    }

    @Test
    void 키를_비워두면_입력하라고_안내한다() throws Exception {
        connect(login(PILOT), "my-app", " ")
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("애플리케이션 ID와 시크릿을 모두 입력해주세요")));

        assertThat(credentialOf(PILOT)).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({
            "AUTH_FAILED, 애플리케이션 ID나 시크릿이 맞지 않아요",
            "IP_NOT_ALLOWED, 원재고 서버 IP(203.0.113.7)를 등록해 주세요",
            "RATE_LIMITED, 잠시 후 다시 시도해 주세요",
            "TEMPORARY, 잠시 후 다시 시도해 주세요"
    })
    void 실패하면_이유를_안내하고_저장하지_않는다(Reason reason, String message) throws Exception {
        MockHttpSession session = login(PILOT);
        fakeClient().failWith(reason);

        connect(session, "my-app", "my-secret")
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(message)));

        assertThat(credentialOf(PILOT)).isEmpty();
    }

    @Test
    void 재연결에_실패하면_예전_키가_그대로다() throws Exception {
        MockHttpSession session = login(PILOT);
        connect(session, "old-app", "old-secret");
        String oldAccessKey = credentialOf(PILOT).orElseThrow().getEncryptedAccessKey();
        String oldSecretKey = credentialOf(PILOT).orElseThrow().getEncryptedSecretKey();
        fakeClient().failWith(Reason.AUTH_FAILED);

        connect(session, "new-app", "new-secret").andExpect(status().isOk());

        assertThat(credentialOf(PILOT).orElseThrow().getEncryptedAccessKey()).isEqualTo(oldAccessKey);
        assertThat(credentialOf(PILOT).orElseThrow().getEncryptedSecretKey()).isEqualTo(oldSecretKey);
    }

    @Test
    void 재연결하면_키만_바뀌고_역할과_가져오기_기록은_남는다() throws Exception {
        MockHttpSession session = login(PILOT);
        connect(session, "old-app", "old-secret");
        ChannelCredential credential = credentialOf(PILOT).orElseThrow();
        String oldAccessKey = credential.getEncryptedAccessKey();
        LocalDateTime importedAt = LocalDateTime.of(2026, 12, 1, 9, 0);
        credential.changeRole(ChannelRole.PRODUCT_SOURCE);
        credential.recordImport(importedAt, 12);

        connect(session, "new-app", "new-secret").andExpect(status().is3xxRedirection());

        ChannelCredential reconnected = credentialOf(PILOT).orElseThrow();
        assertThat(reconnected.getEncryptedAccessKey()).isNotEqualTo(oldAccessKey);
        assertThat(reconnected.getRole()).isEqualTo(ChannelRole.PRODUCT_SOURCE);
        assertThat(reconnected.getLastImportedAt()).isEqualTo(importedAt);
        assertThat(reconnected.getLastImportedCount()).isEqualTo(12);
    }

    // 시험 운영 대상에서 빠져도 이미 연결한 셀러는 관리 화면에서 연결을 해제할 수 있어야 한다.
    @Test
    void 대상에서_빠진_셀러도_연결돼_있으면_관리로_들어갈_수_있다() throws Exception {
        MockHttpSession session = login(OTHER);
        Long memberId = memberRepository.findAll().stream()
                .filter(m -> m.getUsername().equals(OTHER)).findFirst().orElseThrow().getId();
        ChannelCredential credential = channelCredentialService.connect(memberId, ChannelType.SMARTSTORE, "app", "secret");

        mockMvc.perform(get("/channels").session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("href=\"/channels/" + credential.getId() + "\"")));
    }

    @Test
    void 이미_연동됐다는_안내는_연결돼_있을_때만_보인다() throws Exception {
        MockHttpSession session = login(PILOT);
        connect(session, "my-app", "my-secret");
        mockMvc.perform(get("/channels/connect").session(session))
                .andExpect(content().string(containsString("이미 스마트스토어가 연동되어 있어요")));

        channelCredentialService.disconnect(credentialOf(PILOT).orElseThrow());

        mockMvc.perform(get("/channels/connect").session(session))
                .andExpect(content().string(not(containsString("이미 스마트스토어가 연동되어 있어요"))));
    }
}
