package com.wonjaego.plan;

import java.util.List;

/**
 * 요금제 상태와 AI 기능별 이번 달 사용량. limit 이 null 이면 무제한.
 * 한도는 planStatus 의 적용 요금제로 정한 것이다 — 화면은 배지와 한도를 이 한 번의 판단에서 함께 꺼낸다.
 */
public record MonthlyUsage(PlanStatus planStatus, List<FeatureUsage> features) {

    public Plan plan() {
        return planStatus.applied();
    }

    public record FeatureUsage(AiFeature feature, int used, Integer limit) {

        public boolean unlimited() {
            return limit == null;
        }

        /** 한도가 있고 이번 달 사용량이 한도에 이르렀다 — 더 쓰면 한도 초과로 막힌다. */
        public boolean exhausted() {
            return limit != null && used >= limit;
        }
    }
}
