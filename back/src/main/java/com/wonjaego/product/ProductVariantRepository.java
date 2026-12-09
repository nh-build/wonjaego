package com.wonjaego.product;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProductVariantRepository extends JpaRepository<ProductVariant, Long> {

    // LEFT JOIN — a variant may have zero option values (the no-option, single-variant product case).
    @Query("SELECT DISTINCT v FROM ProductVariant v "
            + "LEFT JOIN FETCH v.optionValues ov LEFT JOIN FETCH ov.optionGroup "
            + "WHERE v.product.id = :productId ORDER BY v.id")
    List<ProductVariant> findAllByProductIdWithOptions(@Param("productId") Long productId);

    @Query("SELECT DISTINCT v FROM ProductVariant v "
            + "JOIN FETCH v.product "
            + "LEFT JOIN FETCH v.optionValues ov LEFT JOIN FETCH ov.optionGroup "
            + "WHERE v.member.id = :memberId ORDER BY v.product.id, v.id")
    List<ProductVariant> findAllByMemberIdWithProductAndOptions(@Param("memberId") Long memberId);

    // Fetches product AND optionValues/optionGroup, since getOwned() backs both simple
    // ownership checks (only needs product) and detail/edit-screen rendering (needs the
    // option label too) — one query covers every current caller safely under OSIV-off.
    @Query("SELECT DISTINCT v FROM ProductVariant v "
            + "JOIN FETCH v.product "
            + "LEFT JOIN FETCH v.optionValues ov LEFT JOIN FETCH ov.optionGroup "
            + "WHERE v.id = :id AND v.member.id = :memberId")
    Optional<ProductVariant> findByIdAndMemberId(@Param("id") Long id, @Param("memberId") Long memberId);

    boolean existsByMemberIdAndSkuAndIdNot(Long memberId, String sku, Long id);

    // Auto-barcode sequence base/collision-check for ProductService.generateAutoBarcode().
    long countByMemberIdAndBarcodeIsNotNull(Long memberId);

    boolean existsByMemberIdAndBarcode(Long memberId, String barcode);

    // Barcode lookup for the 입고하기/출고하기 scan flow — SKU doubles as the barcode value.
    @Query("SELECT DISTINCT v FROM ProductVariant v "
            + "JOIN FETCH v.product "
            + "LEFT JOIN FETCH v.optionValues ov LEFT JOIN FETCH ov.optionGroup "
            + "WHERE v.member.id = :memberId AND v.sku = :sku")
    Optional<ProductVariant> findByMemberIdAndSku(@Param("memberId") Long memberId, @Param("sku") String sku);

    // Backs 채널 연동 import's find-or-create dedup by the source channel's own item id.
    Optional<ProductVariant> findByProductIdAndExternalItemId(Long productId, String externalItemId);

    void deleteAllByProductId(Long productId);

    // 회원 탈퇴 전용 일괄 삭제(ADR 0010) — 단건 delete의 "참조가 있으면 거부" 규칙 없이 그 회원 소유분을 모두 지운다.
    @Modifying
    @Query(value = "DELETE FROM product_variant_option_values WHERE product_variant_id IN "
            + "(SELECT id FROM product_variants WHERE member_id = :memberId)", nativeQuery = true)
    void bulkDeleteOptionLinksByMemberId(@Param("memberId") Long memberId);

    @Modifying
    @Query("DELETE FROM ProductVariant v WHERE v.member.id = :memberId")
    void bulkDeleteByMemberId(@Param("memberId") Long memberId);
}
