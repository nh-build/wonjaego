package com.wonjaego.plan;

import java.util.List;

/** 적용 요금제와 AI 기능별 이번 달 사용량. limit 이 null 이면 무제한. */
public record MonthlyUsage(Plan plan, List<FeatureUsage> features) {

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
