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

    // Not Optional — email has no unique constraint (it's an optional signup field), so more
    // than one account can share the same address.
    List<Member> findByEmail(String email);

    // 회원 탈퇴의 마지막 단계 — 소유 데이터를 모두 지운 뒤에 호출한다(ADR 0010).
    @Modifying
    @Query("DELETE FROM Member m WHERE m.id = :memberId")
    void bulkDeleteById(@Param("memberId") Long memberId);
}
