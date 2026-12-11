package com.wonjaego.member;

import static com.wonjaego.testsupport.AuthTestSupport.withRequiredConsents;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.wonjaego.channel.ChannelCredentialRepository;
import com.wonjaego.channel.ChannelType;
import com.wonjaego.channel.SalesChannelRepository;
import com.wonjaego.legal.ConsentRepository;
import com.wonjaego.movement.MovementRepository;
import com.wonjaego.product.OptionGroupRepository;
import com.wonjaego.product.ProductRepository;
import com.wonjaego.product.ProductVariantRepository;
import com.wonjaego.testsupport.AuthTestSupport;
import com.wonjaego.testsupport.TestImages;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.domain.PageRequest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

// 회원 탈퇴: 본인 확인(현재 비밀번호 + 삭제 확인) 후 Member와 소유 데이터 전부를 즉시 물리 삭제하고,
// 식별 정보 없는 탈퇴 기록만 남긴다(ADR 0010).
// @Transactional을 붙이지 않는다 — 사진 파일 삭제가 "DB 커밋 뒤"에 일어나는지까지 실제 커밋으로 확인해야 해서.
@ActiveProfiles("test")
@AutoConfigureMockMvc
@SpringBootTest(webEnvironment = WebEnvironment.MOCK)
class MemberWithdrawalTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private MemberRepository memberRepository;
    @Autowired private ProductRepository productRepository;
    @Autowired private ProductVariantRepository productVariantRepository;
    @Autowired private OptionGroupRepository optionGroupRepository;
    @Autowired private MovementRepository movementRepository;
    @Autowired private SalesChannelRepository salesChannelRepository;
    @Autowired private ChannelCredentialRepository channelCredentialRepository;
    @Autowired private PasswordResetTokenRepository passwordResetTokenRepository;
    @Autowired private ConsentRepository consentRepository;
    @Autowired private WithdrawalRecordRepository withdrawalRecordRepository;
    @Autowired private WithdrawalService withdrawalService;

    @Value("${wonjaego.storage.local.base-directory}")
    private String baseDirectory;

    // 이 클래스는 실제로 커밋하므로, 테스트가 남긴 회원은 탈퇴 기능 자체로 정리해 다른 테스트 클래스에 새지 않게 한다.
    // 이 클래스는 실제로 커밋하므로, 테스트가 남긴 회원은 탈퇴 기능 자체로 정리해 다른 테스트 클래스에 새지 않게 한다.
    // 테스트 중간에 비밀번호가 바뀌었을 수 있어(재가입 시나리오) 이 클래스가 쓰는 비밀번호를 차례로 시도한다.
    @AfterEach
    void withdrawLeftoverMembers() {
        memberRepository.findAll().stream()
                .filter(m -> m.getUsername().startsWith("wd-"))
                .forEach(m -> withdrawWithAnyKnownPassword(m.getId()));
    }

    private void withdrawWithAnyKnownPassword(Long memberId) {
        for (String password : new String[] {"password123", "password456"}) {
            try {
                withdrawalService.withdraw(memberId, password);
                return;
            } catch (InvalidCurrentPasswordException ignored) {
                // 다음 후보 비밀번호로
            }
        }
        throw new IllegalStateException("테스트 회원 정리 실패: memberId=" + memberId);
    }

    private Long memberId(String username) {
        return memberRepository.findByUsername(username).orElseThrow().getId();
    }

    // 상품(사진·옵션 있음) + 입출고 기록 + 주문 채널 태그 + 채널 연동 + 재설정 토큰 + 약관 동의를 모두 가진 Member.
    private MockHttpSession memberWithEverything(String username) throws Exception {
        MockHttpSession session = AuthTestSupport.signUpAndLogin(mockMvc, username, "password123", "가게-" + username);

        mockMvc.perform(multipart("/products")
                        .file(TestImages.smallJpegPhoto("p.jpg"))
                        .session(session).with(csrf())
                        .param("name", "탈퇴상품-" + username)
                        .param("price", "1000")
                        .param("optionGroups[0].name", "색상")
                        .param("optionGroups[0].valuesText", "블랙, 화이트"))
                .andExpect(status().is3xxRedirection());

        mockMvc.perform(post("/channels/tags").session(session).with(csrf()).param("name", "탈퇴태그-" + username));
        Long channelId = salesChannelRepository.findAllByMemberId(memberId(username)).get(0).getId();
        Long variantId = productVariantRepository.findAllByMemberIdWithProductAndOptions(memberId(username))
                .get(0).getId();
        mockMvc.perform(post("/movements/new").session(session).with(csrf())
                        .param("variantId", String.valueOf(variantId))
                        .param("salesChannelId", String.valueOf(channelId))
                        .param("type", "INBOUND")
                        .param("quantity", "3")
                        .param("memo", ""))
                .andExpect(status().is3xxRedirection());

        mockMvc.perform(post("/channels/connect").session(session).with(csrf())
                .param("channelType", "ZIGZAG")
                .param("accessKey", "a")
                .param("secretKey", "s"));

        Member member = memberRepository.findByUsername(username).orElseThrow();
        passwordResetTokenRepository.save(new PasswordResetToken(member, "hash-" + username, LocalDateTime.now().plusHours(1)));
        return session;
    }

    @Test
    void 비밀번호와_삭제_확인으로_탈퇴하면_소유_데이터가_모두_지워지고_탈퇴_기록만_남는다() throws Exception {
        MockHttpSession other = memberWithEverything("wd-other");
        MockHttpSession session = memberWithEverything("wd-1");
        Long id = memberId("wd-1");
        Long productId = productRepository.findAllByMemberId(id).get(0).getId();
        String photoKey = productRepository.findAllByMemberId(id).get(0).getPhotoKey();
        String thumbnailKey = productRepository.findAllByMemberId(id).get(0).getThumbnailKey();
        assertThat(optionGroupRepository.findAllByProductIdOrderById(productId)).isNotEmpty();
        assertThat(Files.exists(Path.of(baseDirectory, photoKey))).isTrue();
        long recordsBefore = withdrawalRecordRepository.count();

        mockMvc.perform(post("/me/withdraw").session(session).with(csrf())
                        .param("currentPassword", "password123")
                        .param("confirmed", "true"))
                .andExpect(redirectedUrl("/login?withdrawn"));

        assertThat(memberRepository.findById(id)).isEmpty();
        assertThat(productRepository.findAllByMemberId(id)).isEmpty();
        assertThat(productVariantRepository.findAllByMemberIdWithProductAndOptions(id)).isEmpty();
        assertThat(optionGroupRepository.findAllByProductIdOrderById(productId)).isEmpty();
        assertThat(movementRepository.findRecentByMemberId(id, PageRequest.of(0, 10))).isEmpty();
        assertThat(salesChannelRepository.findAllByMemberId(id)).isEmpty();
        assertThat(channelCredentialRepository.findByMemberIdAndChannelType(id, ChannelType.ZIGZAG)).isEmpty();
        assertThat(passwordResetTokenRepository.findByTokenHash("hash-wd-1")).isEmpty();
        assertThat(consentRepository.findByMemberId(id)).isEmpty();
        assertThat(Files.exists(Path.of(baseDirectory, photoKey))).isFalse();
        assertThat(Files.exists(Path.of(baseDirectory, thumbnailKey))).isFalse();

        assertThat(withdrawalRecordRepository.count()).isEqualTo(recordsBefore + 1);
        WithdrawalRecord record = withdrawalRecordRepository.findByMemberId(id).orElseThrow();
        assertThat(record.getTermsAgreedAt()).isNotNull();
        assertThat(record.getPrivacyAgreedAt()).isNotNull();
        assertThat(record.getWithdrawnAt()).isNotNull();

        // 다른 회원 데이터는 그대로
        Long otherId = memberId("wd-other");
        assertThat(productRepository.findAllByMemberId(otherId)).hasSize(1);
        assertThat(salesChannelRepository.findAllByMemberId(otherId)).hasSize(1);
        assertThat(movementRepository.findRecentByMemberId(otherId, PageRequest.of(0, 10))).hasSize(1);
        assertThat(consentRepository.findByMemberId(otherId)).hasSize(3);
    }

    @Test
    void 탈퇴하면_세션이_끝나고_같은_아이디로_로그인은_안_되지만_재가입은_된다() throws Exception {
        MockHttpSession session = AuthTestSupport.signUpAndLogin(mockMvc, "wd-2", "password123", "가게");

        mockMvc.perform(post("/me/withdraw").session(session).with(csrf())
                .param("currentPassword", "password123")
                .param("confirmed", "true"));

        mockMvc.perform(get("/me").session(session)).andExpect(status().is3xxRedirection());
        mockMvc.perform(get("/login").param("withdrawn", ""))
                .andExpect(content()
                        .string(containsString("탈퇴가 완료됐어요.")));
        mockMvc.perform(post("/login").with(csrf()).param("username", "wd-2").param("password", "password123"))
                .andExpect(redirectedUrl("/login?error"));

        mockMvc.perform(withRequiredConsents(post("/signup").with(csrf())
                        .param("username", "wd-2")
                        .param("password", "password456")
                        .param("businessName", "다시가게")
                        .param("email", "wd-2@example.com")))
                .andExpect(redirectedUrl("/login?registered"));
    }

    @Test
    void 비밀번호가_틀리거나_삭제_확인이_없으면_아무것도_지워지지_않는다() throws Exception {
        MockHttpSession session = AuthTestSupport.signUpAndLogin(mockMvc, "wd-3", "password123", "가게");
        long recordsBefore = withdrawalRecordRepository.count();

        mockMvc.perform(post("/me/withdraw").session(session).with(csrf())
                        .param("currentPassword", "wrong")
                        .param("confirmed", "true"))
                .andExpect(status().isOk())
                .andExpect(content()
                        .string(containsString("현재 비밀번호가 올바르지 않습니다.")));

        mockMvc.perform(post("/me/withdraw").session(session).with(csrf())
                        .param("currentPassword", "password123"))
                .andExpect(status().isOk())
                .andExpect(content()
                        .string(containsString("되돌릴 수 없음을 확인해주세요.")));

        assertThat(memberRepository.findByUsername("wd-3")).isPresent();
        assertThat(withdrawalRecordRepository.count()).isEqualTo(recordsBefore);
    }

    @Test
    void 탈퇴_확인_화면은_로그인해야_열리고_삭제_안내와_입력란이_있다() throws Exception {
        mockMvc.perform(get("/me/withdraw")).andExpect(status().is3xxRedirection());

        MockHttpSession session = AuthTestSupport.signUpAndLogin(mockMvc, "wd-4", "password123", "가게");
        mockMvc.perform(get("/me/withdraw").session(session))
                .andExpect(status().isOk())
                .andExpect(content()
                        .string(containsString("되돌릴 수 없어요")))
                .andExpect(content()
                        .string(containsString("name=\"currentPassword\"")))
                .andExpect(content()
                        .string(containsString("name=\"confirmed\"")));

        mockMvc.perform(get("/me").session(session))
                .andExpect(content()
                        .string(containsString("href=\"/me/withdraw\"")));
    }

    @Test
    void 약관_동의_기록이_없는_회원이_탈퇴하면_탈퇴_기록의_동의_시각은_비어_있다() throws Exception {
        // 동의 기능 도입 전 계정을 흉내 — 가입 후 동의 기록만 지운다.
        MockHttpSession session = AuthTestSupport.signUpAndLogin(mockMvc, "wd-5", "password123", "가게");
        Long id = memberId("wd-5");
        consentRepository.deleteAll(consentRepository.findByMemberId(id));

        mockMvc.perform(post("/me/withdraw").session(session).with(csrf())
                        .param("currentPassword", "password123")
                        .param("confirmed", "true"))
                .andExpect(redirectedUrl("/login?withdrawn"));

        WithdrawalRecord record = withdrawalRecordRepository.findByMemberId(id).orElseThrow();
        assertThat(record.getTermsAgreedAt()).isNull();
        assertThat(record.getPrivacyAgreedAt()).isNull();
        assertThat(record.getWithdrawnAt()).isNotNull();
    }
}
