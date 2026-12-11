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
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 요금제 변경 이력 — 구독의 요금제·만료일이 바뀐 기록 한 건. 덮어쓰지 않고 쌓는다.
 * 처리자는 외래키가 아니라 아이디 문자열 스냅샷이다 — 처리한 관리자가 탈퇴해도 다른 Member의 이력이 남는다.
 */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "plan_changes")
public class PlanChange extends BaseEntity {

    // 대상 Member. 대상이 탈퇴하면 함께 지운다.
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "member_id", nullable = false)
    private Member member;

    @Column(nullable = false)
    private LocalDateTime changedAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Plan fromPlan;

    private LocalDate fromExpiresOn;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Plan toPlan;

    private LocalDate toExpiresOn;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private SubscriptionSource source;

    @Column(nullable = false)
    private String actorUsername;

    PlanChange(Member member, LocalDateTime changedAt, Plan fromPlan, LocalDate fromExpiresOn,
               Plan toPlan, LocalDate toExpiresOn, SubscriptionSource source, String actorUsername) {
        this.member = member;
        this.changedAt = changedAt;
        this.fromPlan = fromPlan;
        this.fromExpiresOn = fromExpiresOn;
        this.toPlan = toPlan;
        this.toExpiresOn = toExpiresOn;
        this.source = source;
        this.actorUsername = actorUsername;
    }

    /** 예: "FREE", "PRO(2027-03-01까지)", "PRO(무기한)". */
    public String getFromLabel() {
        return PlanStatus.label(fromPlan, fromExpiresOn);
    }

    public String getToLabel() {
        return PlanStatus.label(toPlan, toExpiresOn);
    }
}
