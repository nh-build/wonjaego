package com.wonjaego.product;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OptionValueRepository extends JpaRepository<OptionValue, Long> {

    // Backs 채널 연동 re-import — reuse an existing value (e.g. "블랙") under a group instead
    // of creating a duplicate every time the same product is re-synced.
    Optional<OptionValue> findByOptionGroupIdAndValue(Long optionGroupId, String value);

    // Backs the product-edit screen's per-group value reuse-or-create resolution.
    List<OptionValue> findAllByOptionGroupId(Long optionGroupId);

    void deleteAllByOptionGroup_ProductId(Long productId);

    // 회원 탈퇴 전용 일괄 삭제(ADR 0010) — 단건 delete의 "참조가 있으면 거부" 규칙 없이 그 회원 소유분을 모두 지운다.
    @Modifying
    @Query("DELETE FROM OptionValue ov WHERE ov.optionGroup.id IN "
            + "(SELECT g.id FROM OptionGroup g WHERE g.product.member.id = :memberId)")
    void bulkDeleteByMemberId(@Param("memberId") Long memberId);
}
