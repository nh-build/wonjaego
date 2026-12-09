package com.wonjaego.legal;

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
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 약관 동의 한 건 — Member가 어느 동의 항목에, 어느 문서 버전 기준으로, 언제 동의했는지.
 * 추가만 하고 수정·삭제하지 않는다: 약관이 개정돼 재동의를 받으면 새 행이 쌓인다(ADR 0009).
 */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "consents")
public class Consent extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "member_id", nullable = false)
    private Member member;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private ConsentItem item;

    @Column(nullable = false, length = 20)
    private String documentVersion;

    @Column(nullable = false)
    private LocalDateTime agreedAt;

    public Consent(Member member, ConsentItem item, LocalDateTime agreedAt) {
        this.member = member;
        this.item = item;
        this.documentVersion = item.documentVersion();
        this.agreedAt = agreedAt;
    }
}
