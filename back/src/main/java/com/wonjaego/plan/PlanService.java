package com.wonjaego.plan;

import org.springframework.stereotype.Service;

/**
 * 적용 요금제 판단은 이곳 한 곳에서만 한다(ADR 0011). 구독(요금제 티켓 05)이 들어오기 전까지는
 * 모든 Member가 FREE다.
 */
@Service
public class PlanService {

    public Plan currentPlan(Long memberId) {
        return Plan.FREE;
    }
}
