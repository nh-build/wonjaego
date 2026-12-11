package com.wonjaego.plan;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface AiUsageRepository extends JpaRepository<AiUsage, Long> {

    List<AiUsage> findByMemberIdAndUsageMonth(Long memberId, String usageMonth);

    Optional<AiUsage> findByMemberIdAndFeatureAndUsageMonth(Long memberId, AiFeature feature, String usageMonth);

    // 동시에 늘려도 횟수가 빠지지 않도록 읽고-쓰기 대신 한 문장으로 올린다. 바뀐 행 수(0 이면 행 없음)를 돌려준다.
    // clearAutomatically: 같은 영속성 컨텍스트에 남은 AiUsage 가 낡은 횟수를 돌려주지 않게 비운다 — 그래서
    // 이 메서드는 다른 엔티티를 붙잡은 바깥 트랜잭션 안에서 부르지 않는다(AiUsageService 의 전제).
    @Transactional
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE AiUsage u SET u.count = u.count + 1 "
            + "WHERE u.member.id = :memberId AND u.feature = :feature AND u.usageMonth = :usageMonth")
    int increment(@Param("memberId") Long memberId, @Param("feature") AiFeature feature,
                  @Param("usageMonth") String usageMonth);

    // 회원 탈퇴 전용 일괄 삭제(ADR 0010) — 그 회원의 AI 사용량을 모두 지운다.
    @Modifying
    @Query("DELETE FROM AiUsage u WHERE u.member.id = :memberId")
    void bulkDeleteByMemberId(@Param("memberId") Long memberId);
}
