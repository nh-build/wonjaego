package com.wonjaego.member;

import java.util.List;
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

    // 이메일은 이제 unique(uk_members_email)라 결과는 0~1건이다. "이메일 하나 = Member 하나" 기준의
    // 단건 조회와 입력 정규화는 email-unique 티켓 02에서 아이디 찾기·비밀번호 재설정과 함께 바꾼다.
    List<Member> findByEmail(String email);

    // 회원 탈퇴의 마지막 단계 — 소유 데이터를 모두 지운 뒤에 호출한다(ADR 0010).
    @Modifying
    @Query("DELETE FROM Member m WHERE m.id = :memberId")
    void bulkDeleteById(@Param("memberId") Long memberId);
}
