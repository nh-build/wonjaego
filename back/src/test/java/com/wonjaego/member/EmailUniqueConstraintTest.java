package com.wonjaego.member;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

// 앱 검사를 지나쳐도 DB의 이메일 unique 제약이 최종으로 막는다(저장소 경계).
@ActiveProfiles("test")
@SpringBootTest
@Transactional
class EmailUniqueConstraintTest {

    @Autowired private MemberRepository memberRepository;

    @Test
    void 같은_이메일의_Member_두_건은_DB가_막는다() {
        memberRepository.saveAndFlush(new Member("dbdup01", "pw", "가게", "dbdup@example.com"));

        assertThatThrownBy(() -> memberRepository.saveAndFlush(new Member("dbdup02", "pw", "가게", "dbdup@example.com")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
