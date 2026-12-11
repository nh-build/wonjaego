package com.wonjaego.member;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MemberRepository extends JpaRepository<Member, Long> {

    Optional<Member> findByUsername(String username);

    boolean existsByUsername(String username);

    // 정규화된 이메일(EmailNormalizer)로 부른다.
    boolean existsByEmail(String email);

    // 이메일은 unique(uk_members_email)라 0~1명. 정규화된 이메일로 부른다 — 사용자가 입력한 값이면
    // findByEnteredEmail 을 쓴다.
    Optional<Member> findByEmail(String email);

    // 사용자가 입력한 이메일(아이디 찾기·비밀번호 재설정)로 찾는다: 가입 때와 같은 규칙으로 정규화한 뒤 조회.
    default Optional<Member> findByEnteredEmail(String enteredEmail) {
        return Optional.ofNullable(EmailNormalizer.normalize(enteredEmail)).flatMap(this::findByEmail);
    }

    // 회원 탈퇴의 마지막 단계 — 소유 데이터를 모두 지운 뒤에 호출한다(ADR 0010).
    @Modifying
    @Query("DELETE FROM Member m WHERE m.id = :memberId")
    void bulkDeleteById(@Param("memberId") Long memberId);
}
