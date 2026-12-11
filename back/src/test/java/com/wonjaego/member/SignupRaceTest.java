package com.wonjaego.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;

import com.wonjaego.legal.ConsentItem;
import com.wonjaego.legal.ConsentRepository;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionTemplate;

// 동시 가입: 가입 서비스의 중복 검사를 통과한 직후, 다른 요청(다른 트랜잭션)이 같은 아이디·이메일로 먼저
// 가입을 커밋했다. 이때 DB unique 제약 위반을 사용자가 보는 같은 중복 오류로 바꾸고, 가입 트랜잭션은
// 통째로 롤백된다(약관 동의도 남지 않음, ADR 0009).
// @Transactional 을 붙이지 않는다 — "다른 트랜잭션이 커밋한 행"과 실제로 경쟁해야 해서. 대신 만든 행을 직접 지운다.
@ActiveProfiles("test")
@SpringBootTest
class SignupRaceTest {

    @Autowired private MemberService memberService;
    @Autowired private ConsentRepository consentRepository;
    @Autowired private TransactionTemplate transactionTemplate;
    @MockitoSpyBean private MemberRepository memberRepository;

    @AfterEach
    void cleanUp() {
        transactionTemplate.executeWithoutResult(status -> {
            for (String username : List.of("race01", "race02", "race03")) {
                memberRepository.findByUsername(username).ifPresent(member -> {
                    consentRepository.bulkDeleteByMemberId(member.getId());
                    memberRepository.bulkDeleteById(member.getId());
                });
            }
        });
    }

    @Test
    void 이메일_검사_직후_다른_요청이_먼저_가입했으면_이메일_중복_오류로_바뀌고_아무것도_남지_않는다() {
        memberRepository.saveAndFlush(new Member("race01", "pw", "가게", "race@example.com")); // 다른 트랜잭션이 커밋
        doReturn(false).when(memberRepository).existsByEmail(anyString()); // 검사 시점엔 아직 없었다

        assertThatThrownBy(() -> memberService.signUp("race02", "password123", "가게", "Race@Example.com",
                ConsentItem.required()))
                .isInstanceOf(DuplicateEmailException.class);

        assertThat(memberRepository.findByUsername("race02")).isEmpty();
    }

    @Test
    void 아이디_검사_직후_다른_요청이_먼저_가입했으면_아이디_중복_오류로_바뀐다() {
        memberRepository.saveAndFlush(new Member("race03", "pw", "가게", "race03@example.com"));
        doReturn(false).when(memberRepository).existsByUsername(anyString());

        assertThatThrownBy(() -> memberService.signUp("race03", "password123", "가게", "other03@example.com",
                ConsentItem.required()))
                .isInstanceOf(DuplicateUsernameException.class);
    }
}
