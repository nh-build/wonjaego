package com.wonjaego.plan;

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
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * AI 사용량 — Member 한 명이 한 달(한국 시간 달력 월) 동안 AI 기능 하나를 성공적으로 쓴 횟수.
 * (Member, 기능, 월)마다 한 행이고, 증가는 행 단위 UPDATE(count = count + 1)로 한다.
 */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "ai_usages", uniqueConstraints = @UniqueConstraint(
        name = "uk_ai_usages_member_feature_month", columnNames = {"member_id", "feature", "usage_month"}))
public class AiUsage extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "member_id", nullable = false)
    private Member member;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private AiFeature feature;

    // "YYYY-MM". MySQL 에서 YEAR_MONTH 는 예약어라 usage_month 로 둔다.
    @Column(name = "usage_month", nullable = false, length = 7)
    private String usageMonth;

    @Column(name = "usage_count", nullable = false)
    private int count;

    AiUsage(Member member, AiFeature feature, String usageMonth, int count) {
        this.member = member;
        this.feature = feature;
        this.usageMonth = usageMonth;
        this.count = count;
    }
}
