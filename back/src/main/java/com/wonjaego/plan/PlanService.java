package com.wonjaego.plan;

import com.wonjaego.member.MemberRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 요금제 서비스(ADR 0011). 적용 요금제 판단은 이곳 한 곳에서만 한다: 저장된 요금제가 PRO이고 만료일이
 * 비었거나 오늘(한국 시간) ≤ 만료일이면 PRO, 그 밖에는 FREE. 구독을 바꿀 때마다 요금제 변경 이력을 쌓는다.
 */
@Service
@RequiredArgsConstructor
public class PlanService {

    private final SubscriptionRepository subscriptionRepository;
    private final PlanChangeRepository planChangeRepository;
    private final MemberRepository memberRepository;
    private final Clock clock;

    @Transactional(readOnly = true)
    public Plan currentPlan(Long memberId) {
        return status(memberId).applied();
    }

    @Transactional(readOnly = true)
    public PlanStatus status(Long memberId) {
        return subscriptionRepository.findByMemberId(memberId)
                .map(subscription -> new PlanStatus(
                        applied(subscription.getPlan(), subscription.getExpiresOn()),
                        subscription.getPlan(), subscription.getExpiresOn()))
                .orElse(new PlanStatus(Plan.FREE, Plan.FREE, null));
    }

    /** PRO 켜기. expiresOn null = 무기한. 과거 날짜는 거부한다. 이미 PRO면 만료일을 덮어쓴다. */
    @Transactional
    public void grantPro(String actorUsername, Long memberId, LocalDate expiresOn) {
        if (expiresOn != null && expiresOn.isBefore(today())) {
            throw new PastExpiryDateException();
        }
        Subscription subscription = subscriptionRepository.findByMemberId(memberId)
                .orElseGet(() -> subscriptionRepository.save(
                        new Subscription(memberRepository.getReferenceById(memberId))));
        change(actorUsername, subscription, Plan.PRO, expiresOn);
    }

    /** PRO 끄기: 즉시 FREE, 만료일 비움. 이미 FREE면(구독이 없어도) 아무것도 하지 않는다. */
    @Transactional
    public void revokePro(String actorUsername, Long memberId) {
        subscriptionRepository.findByMemberId(memberId)
                .filter(subscription -> subscription.getPlan() == Plan.PRO)
                .ifPresent(subscription -> change(actorUsername, subscription, Plan.FREE, null));
    }

    /** 요금제 변경 이력, 최신순. */
    @Transactional(readOnly = true)
    public List<PlanChange> history(Long memberId) {
        return planChangeRepository.findByMemberIdOrderByChangedAtDescIdDesc(memberId);
    }

    private void change(String actorUsername, Subscription subscription, Plan toPlan, LocalDate toExpiresOn) {
        Plan fromPlan = subscription.getPlan();
        LocalDate fromExpiresOn = subscription.getExpiresOn();
        SubscriptionSource source = SubscriptionSource.ADMIN_MANUAL; // 결제 연동 전에는 관리자 수동뿐이다.
        subscription.change(toPlan, toExpiresOn, source);
        planChangeRepository.save(new PlanChange(subscription.getMember(), LocalDateTime.now(clock),
                fromPlan, fromExpiresOn, toPlan, toExpiresOn, source, actorUsername));
    }

    private Plan applied(Plan stored, LocalDate expiresOn) {
        boolean active = stored == Plan.PRO && (expiresOn == null || !today().isAfter(expiresOn));
        return active ? Plan.PRO : Plan.FREE;
    }

    private LocalDate today() {
        return LocalDate.now(clock);
    }
}
