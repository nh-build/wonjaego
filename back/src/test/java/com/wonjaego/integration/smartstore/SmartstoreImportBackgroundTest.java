package com.wonjaego.integration.smartstore;

import static org.assertj.core.api.Assertions.assertThat;

import com.wonjaego.channel.ChannelCredential;
import com.wonjaego.channel.ChannelCredentialRepository;
import com.wonjaego.channel.ChannelCredentialService;
import com.wonjaego.channel.ChannelRole;
import com.wonjaego.channel.ChannelService;
import com.wonjaego.channel.ChannelType;
import com.wonjaego.channel.ImportStatus;
import com.wonjaego.legal.ConsentItem;
import com.wonjaego.member.MemberService;
import com.wonjaego.testsupport.FakeSmartstoreApiClient;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

// 실제 실행기로 돌린다: 버튼 요청은 네이버 응답을 기다리지 않고 돌아오고, 작업은 다른 스레드에서 저장까지 끝낸다.
// 다른 스레드가 커밋된 데이터를 봐야 하므로 @Transactional을 쓰지 않고 전용 DB에서 돈다.
@ActiveProfiles("test")
@SpringBootTest
@Import(SmartstoreImportBackgroundTest.BlockingClientConfig.class)
@TestPropertySource(properties = "spring.datasource.url=jdbc:h2:mem:smartstore-background;DB_CLOSE_DELAY=-1")
class SmartstoreImportBackgroundTest {

    private static final CountDownLatch NAVER_RESPONDS = new CountDownLatch(1);

    @TestConfiguration
    static class BlockingClientConfig {
        @Bean
        @Primary
        SmartstoreApiClient blockingClient() {
            return new FakeSmartstoreApiClient() {
                @Override
                public SmartstoreProductPage searchProducts(String accessToken, List<String> statusTypes, int page) {
                    try {
                        NAVER_RESPONDS.await(20, TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                    return super.searchProducts(accessToken, statusTypes, page);
                }
            };
        }
    }

    @Autowired
    private ChannelService channelService;

    @Autowired
    private ChannelCredentialService channelCredentialService;

    @Autowired
    private ChannelCredentialRepository channelCredentialRepository;

    @Autowired
    private MemberService memberService;

    @Autowired
    private SmartstoreApiClient smartstoreApiClient;

    @AfterEach
    void release() {
        NAVER_RESPONDS.countDown();
    }

    @Test
    void 버튼_요청은_바로_돌아오고_작업은_뒤에서_끝난다() throws Exception {
        ((FakeSmartstoreApiClient) smartstoreApiClient).putProduct("1", """
                {"statusType":"SALE","name":"에코백","salePrice":12000,"stockQuantity":7}""");
        Long memberId = memberService.signUp("ssbg1", "password123", "가게", null, ConsentItem.required()).getId();
        Long credentialId = channelCredentialService.connect(memberId, ChannelType.SMARTSTORE, "app", "secret").getId();
        channelService.changeRole(memberId, credentialId, ChannelRole.PRODUCT_SOURCE);

        channelService.importProducts(memberId, credentialId);

        assertThat(credential(credentialId).getImportStatus()).isEqualTo(ImportStatus.IMPORTING);
        NAVER_RESPONDS.countDown();
        Instant deadline = Instant.now().plus(Duration.ofSeconds(15));
        while (credential(credentialId).getImportStatus() == ImportStatus.IMPORTING && Instant.now().isBefore(deadline)) {
            Thread.sleep(50);
        }
        assertThat(credential(credentialId).getImportStatus()).isEqualTo(ImportStatus.COMPLETED);
        assertThat(credential(credentialId).getLastImportedCount()).isEqualTo(1);
    }

    private ChannelCredential credential(Long id) {
        return channelCredentialRepository.findById(id).orElseThrow();
    }
}
