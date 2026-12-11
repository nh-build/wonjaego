package com.wonjaego.product;

import com.wonjaego.channel.ChannelType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProductRepository extends JpaRepository<Product, Long> {

    List<Product> findAllByMemberId(Long memberId);

    // 기존 사진 일회성 작업(ProductPhotoBackfillService)이 처리할 대상.
    @Query("select p.id from Product p where p.photoKey is not null order by p.id")
    List<Long> findIdsWithStoredPhoto();

    record StoredPhotoKeys(Long productId, String photoKey, String thumbnailKey) {
    }

    // 저장소 검증 모드용: 저장소에 있어야 하는 키를 가진 모든 상품.
    @Query("""
            select new com.wonjaego.product.ProductRepository$StoredPhotoKeys(p.id, p.photoKey, p.thumbnailKey)
            from Product p where p.photoKey is not null or p.thumbnailKey is not null order by p.id
            """)
    List<StoredPhotoKeys> findStoredPhotoKeys();

    // 사진 키가 아직 expected 값 그대로일 때만 바꾼다(조건부 UPDATE, 바뀐 행 수 0/1). 사진 키 두 컬럼만 쓰므로
    // 같은 순간 셀러가 고친 이름·가격 등을 덮어쓰지 않고, 셀러가 사진을 바꿨으면 0을 돌려준다.
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update Product p set p.photoKey = :newPhotoKey, p.thumbnailKey = :newThumbnailKey
            where p.id = :id and p.photoKey = :expectedPhotoKey
              and ((:expectedThumbnailKey is null and p.thumbnailKey is null) or p.thumbnailKey = :expectedThumbnailKey)
            """)
    int replacePhotoKeysIfUnchanged(@Param("id") Long id,
                                    @Param("expectedPhotoKey") String expectedPhotoKey,
                                    @Param("expectedThumbnailKey") String expectedThumbnailKey,
                                    @Param("newPhotoKey") String newPhotoKey,
                                    @Param("newThumbnailKey") String newThumbnailKey);

    Optional<Product> findByIdAndMemberId(Long id, Long memberId);

    // Limit applied in the query itself (not after fetching) — a broad query can't load
    // the seller's whole product table into memory just to truncate it.
    List<Product> findByMemberIdAndNameContainingIgnoreCase(Long memberId, String name, Limit limit);

    // Backs 채널 연동 import's find-or-create dedup by the source channel's own product id.
    Optional<Product> findByMemberIdAndExternalChannelTypeAndExternalProductId(
            Long memberId, ChannelType externalChannelType, String externalProductId);

    // Backs the 판매채널 screen's "상품 N개" count for a connected product-source channel.
    long countByMemberIdAndExternalChannelType(Long memberId, ChannelType externalChannelType);

    // 회원 탈퇴 전용 일괄 삭제(ADR 0010) — 단건 delete의 "참조가 있으면 거부" 규칙 없이 그 회원 소유분을 모두 지운다.
    @Modifying
    @Query("DELETE FROM Product x WHERE x.member.id = :memberId")
    void bulkDeleteByMemberId(@Param("memberId") Long memberId);
}
