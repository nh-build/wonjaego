package com.wonjaego.plan;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PlanChangeRepository extends JpaRepository<PlanChange, Long> {

    // 최신순. 같은 시각에 두 번 바뀌어도 나중에 쌓인 것이 먼저 오도록 id 로 한 번 더 정렬한다.
    List<PlanChange> findByMemberIdOrderByChangedAtDescIdDesc(Long memberId);

    // 회원 탈퇴 전용 일괄 삭제 — 대상이 그 Member인 이력만. 그 Member가 처리자인 이력은 문자열 스냅샷이라 남는다.
    @Modifying
    @Query("DELETE FROM PlanChange c WHERE c.member.id = :memberId")
    void bulkDeleteByMemberId(@Param("memberId") Long memberId);
}
