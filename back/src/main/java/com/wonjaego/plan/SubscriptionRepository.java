package com.wonjaego.plan;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SubscriptionRepository extends JpaRepository<Subscription, Long> {

    Optional<Subscription> findByMemberId(Long memberId);

    // 회원 탈퇴 전용 일괄 삭제(ADR 0010·0011).
    @Modifying
    @Query("DELETE FROM Subscription s WHERE s.member.id = :memberId")
    void bulkDeleteByMemberId(@Param("memberId") Long memberId);
}
