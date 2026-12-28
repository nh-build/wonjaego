package com.wonjaego.integration.smartstore;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.wonjaego.channel.ChannelCredential;
import com.wonjaego.channel.ChannelCredentialNotFoundException;
import com.wonjaego.channel.ChannelCredentialService;
import com.wonjaego.integration.smartstore.SmartstoreApiException.Reason;
import com.wonjaego.legal.ConsentItem;
import com.wonjaego.member.MemberService;
import com.wonjaego.testsupport.FakeSmartstoreApiClient;
import com.wonjaego.testsupport.MutableClock;
import com.wonjaego.testsupport.StubSmartstoreApiClientConfig;
import com.wonjaego.testsupport.TestClockConfig;
import java.time.Duration;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

// 토큰 보관: 셀러별로 재사용하고, 만료가 가깝거나 401이면 다시 받는다.
@ActiveProfiles("test")
@SpringBootTest
@Import({StubSmartstoreApiClientConfig.class, TestClockConfig.class})
@Transactional
class SmartstoreAuthServiceTest {

    private static final ZonedDateTime START = ZonedDateTime.of(2027, 1, 15, 12, 0, 0, 0, TestClockConfig.SEOUL);

    @Autowired
    private SmartstoreAuthService smartstoreAuthService;

    @Autowired
    private SmartstoreApiClient smartstoreApiClient;

    @Autowired
    private ChannelCredentialService channelCredentialService;

    @Autowired
    private MemberService memberService;

    @Autowired
    private MutableClock clock;

    @BeforeEach
    void reset() {
        fakeClient().reset();
        clock.setTo(START);
    }

    private FakeSmartstoreApiClient fakeClient() {
        return (FakeSmartstoreApiClient) smartstoreApiClient;
    }

    private Long createMember(String username) {
        return memberService.signUp(username, "password123", "가게-" + username, null, ConsentItem.required()).getId();
    }

    private String currentToken(Long memberId) {
        return smartstoreAuthService.withToken(memberId, token -> token);
    }

    @Test
    void 연결할_때_받은_토큰을_셀러별로_재사용한다() {
        Long first = createMember("ssauth1");
        Long second = createMember("ssauth2");
        smartstoreAuthService.connect(first, "app-a", "secret-a");
        smartstoreAuthService.connect(second, "app-b", "secret-b");

        assertThat(currentToken(first)).isEqualTo("app-a#1");
        assertThat(currentToken(second)).isEqualTo("app-b#2");
        assertThat(currentToken(first)).isEqualTo("app-a#1");
    }

    // 네이버는 남은 시간이 30분 미만일 때만 새 토큰을 준다 — 그보다 일찍 다시 받으면 같은 토큰이 온다.
    @Test
    void 만료가_가까우면_다시_받는다() {
        Long memberId = createMember("ssauth3");
        smartstoreAuthService.connect(memberId, "app", "secret");

        clock.setTo(START.plus(Duration.ofHours(2).plusMinutes(30)));
        assertThat(currentToken(memberId)).isEqualTo("app#1");

        clock.setTo(START.plus(Duration.ofHours(2).plusMinutes(55)));
        assertThat(currentToken(memberId)).isEqualTo("app#2");
    }

    @Test
    void 호출이_401이면_토큰을_다시_받아_한_번_더_부른다() {
        Long memberId = createMember("ssauth4");
        smartstoreAuthService.connect(memberId, "app", "secret");
        List<String> usedTokens = new ArrayList<>();

        String result = smartstoreAuthService.withToken(memberId, token -> {
            usedTokens.add(token);
            if (usedTokens.size() == 1) {
                throw new SmartstoreApiException(Reason.AUTH_FAILED, "토큰 만료");
            }
            return "성공";
        });

        assertThat(result).isEqualTo("성공");
        assertThat(usedTokens).containsExactly("app#1", "app#2");
        assertThat(currentToken(memberId)).isEqualTo("app#2");
    }

    @Test
    void 다시_받은_토큰도_401이면_실패로_끝난다() {
        Long memberId = createMember("ssauth5");
        smartstoreAuthService.connect(memberId, "app", "secret");
        List<String> usedTokens = new ArrayList<>();

        assertThatThrownBy(() -> smartstoreAuthService.withToken(memberId, token -> {
            usedTokens.add(token);
            throw new SmartstoreApiException(Reason.AUTH_FAILED, "거절");
        })).isInstanceOf(SmartstoreApiException.class);

        assertThat(usedTokens).hasSize(2);
    }

    @Test
    void 키를_바꾸면_새_키로_받은_토큰을_쓴다() {
        Long memberId = createMember("ssauth6");
        smartstoreAuthService.connect(memberId, "old-app", "secret");
        smartstoreAuthService.connect(memberId, "new-app", "secret");

        assertThat(currentToken(memberId)).isEqualTo("new-app#2");
    }

    @Test
    void 연결을_해제하면_남은_토큰으로_부르지_않는다() {
        Long memberId = createMember("ssauth7");
        ChannelCredential credential = smartstoreAuthService.connect(memberId, "app", "secret");
        channelCredentialService.disconnect(credential);

        assertThatThrownBy(() -> currentToken(memberId)).isInstanceOf(ChannelCredentialNotFoundException.class);
    }

    @Test
    void 호출하는_사이에_해제되면_토큰을_다시_받지_않는다() {
        Long memberId = createMember("ssauth8");
        ChannelCredential credential = smartstoreAuthService.connect(memberId, "app", "secret");

        assertThatThrownBy(() -> smartstoreAuthService.withToken(memberId, token -> {
            channelCredentialService.disconnect(credential);
            throw new SmartstoreApiException(Reason.AUTH_FAILED, "거절");
        })).isInstanceOf(ChannelCredentialNotFoundException.class);
    }
}
