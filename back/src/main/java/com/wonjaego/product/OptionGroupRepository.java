package com.wonjaego.product;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OptionGroupRepository extends JpaRepository<OptionGroup, Long> {

    // Backs 채널 연동 re-import — reuse an existing group (e.g. "색상") instead of creating
    // a duplicate every time the same product is re-synced.
    Optional<OptionGroup> findByProductIdAndName(Long productId, String name);

    // Backs the product-edit screen's group-identity resolution (existing group id ->
    // reuse/rename vs. a submitted id with no match -> reject as cross-tenant/stale).
    List<OptionGroup> findAllByProductIdOrderById(Long productId);

    void deleteAllByProductId(Long productId);

    // 회원 탈퇴 전용 일괄 삭제(ADR 0010) — 단건 delete의 "참조가 있으면 거부" 규칙 없이 그 회원 소유분을 모두 지운다.
    @Modifying
    @Query("DELETE FROM OptionGroup g WHERE g.product.id IN "
            + "(SELECT p.id FROM Product p WHERE p.member.id = :memberId)")
    void bulkDeleteByMemberId(@Param("memberId") Long memberId);
}
