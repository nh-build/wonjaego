package com.wonjaego.plan;

import com.wonjaego.common.BaseEntity;
import com.wonjaego.member.Member;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import java.time.LocalDate;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 구독(ADR 0011) — Member 한 명의 요금제 상태 한 건. 행이 없으면 FREE 이고, 처음 PRO를 켤 때 만든다.
 * 저장된 요금제는 적용 요금제가 아니다: 만료일이 지난 PRO도 그대로 PRO로 남는다. 적용 요금제는
 * PlanService 가 만료일로 그때그때 판단한다.
 */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "subscriptions")
public class Subscription extends BaseEntity {

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "member_id", nullable = false, unique = true)
    private Member member;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Plan plan;

    // 이 날짜의 한국 시간 하루 끝까지 유효. null = 무기한.
    private LocalDate expiresOn;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private SubscriptionSource source;

    Subscription(Member member) {
        this.member = member;
        this.plan = Plan.FREE;
        this.source = SubscriptionSource.ADMIN_MANUAL;
    }

    void change(Plan plan, LocalDate expiresOn, SubscriptionSource source) {
        this.plan = plan;
        this.expiresOn = expiresOn;
        this.source = source;
    }
}
