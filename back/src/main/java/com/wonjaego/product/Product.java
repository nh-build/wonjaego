package com.wonjaego.product;

import com.wonjaego.channel.ChannelType;
import com.wonjaego.common.BaseEntity;
import com.wonjaego.member.Member;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "products",
        uniqueConstraints = @UniqueConstraint(columnNames = {"member_id", "external_channel_type", "external_product_id"}))
public class Product extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "member_id", nullable = false)
    private Member member;

    @Column(nullable = false)
    private String name;

    // Opaque key issued by FileStorage — never a filesystem path, so this stays valid
    // regardless of which FileStorage implementation is in use.
    private String photoKey;

    // 같은 사진의 썸네일(긴 변 300px) 키. 썸네일 기능 이전에 올린 사진은 일회성 작업 전까지 비어 있다.
    private String thumbnailKey;

    // A channel-hosted image URL (e.g. Zigzag's own CDN) — distinct from photoKey, which is
    // only for photos wonjaego itself stores via FileStorage (ADR 0003). Null unless imported.
    private String externalImageUrl;

    // Both null for a manually-registered product (ADR 0006). Both set for a product
    // imported via 채널 연동 — externalProductId is that channel's own product id, used to
    // dedupe re-imports (find-or-create instead of always inserting).
    @Enumerated(EnumType.STRING)
    private ChannelType externalChannelType;

    private String externalProductId;

    // Product-level cost basis, distinct from ProductVariant.price (the per-combo selling
    // price, ADR 0008). Optional — used only to show margin/margin rate against the base price.
    private BigDecimal costPrice;

    // 상의/하의/원피스/투피스 중 하나, 또는 "직접입력"으로 타이핑한 자유 텍스트. 선택 입력이라
    // null/blank 허용 — 기존에 등록된 상품은 전부 이 컬럼이 비어 있다(마이그레이션 없이
    // ddl-auto=update로 nullable 컬럼만 추가됨). AI 상품명 추천이 사진 속 어느 부분을
    // 대상으로 이름을 지을지 정하는 데 쓰인다(GeminiNameSuggestionClient 참고).
    private String category;

    public Product(Member member, String name) {
        this.member = member;
        this.name = name;
    }

    public Product(Member member, String name, ChannelType externalChannelType, String externalProductId) {
        this.member = member;
        this.name = name;
        this.externalChannelType = externalChannelType;
        this.externalProductId = externalProductId;
    }

    public void updateInfo(String name) {
        this.name = name;
    }

    // 저장소에 있는 이 상품의 사진 파일 키 전부(축소본·썸네일). 사진 교체·상품 삭제·탈퇴 때 함께 지운다.
    public List<String> photoFileKeys() {
        return Stream.of(photoKey, thumbnailKey).filter(Objects::nonNull).toList();
    }

    public void updatePhoto(String photoKey, String thumbnailKey) {
        this.photoKey = photoKey;
        this.thumbnailKey = thumbnailKey;
    }

    public void updateExternalImageUrl(String externalImageUrl) {
        this.externalImageUrl = externalImageUrl;
    }

    public void updateCostPrice(BigDecimal costPrice) {
        this.costPrice = costPrice;
    }

    public void updateCategory(String category) {
        this.category = category;
    }

    // 이 상품을 나타내는 이미지 주소의 단일 출처. 저장한 사진이 있으면 그것(FileStorage 뒤, ADR 0003)을,
    // 없으면 채널에서 가져온 이미지 주소를 쓴다.
    // 작게 보이는 화면(목록·입출고 검색·대시보드·입출고 기록)은 썸네일 주소를 쓰고, 썸네일이 없으면 사진으로 대신한다.
    public String resolveThumbnailUrl() {
        if (photoKey == null) {
            return externalImageUrl;
        }
        return thumbnailKey != null ? photoUrl() + "/thumbnail" : photoUrl();
    }

    // 크게 보이는 화면(상세·수정 미리보기)용.
    public String resolvePhotoUrl() {
        return photoKey != null ? photoUrl() : externalImageUrl;
    }

    private String photoUrl() {
        return "/products/" + getId() + "/photo";
    }
}
