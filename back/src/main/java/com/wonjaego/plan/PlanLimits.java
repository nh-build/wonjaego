package com.wonjaego.plan;

import java.util.EnumMap;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 월 한도 설정 — 요금제 × AI 기능별 한 달 상한. 값이 없거나 비어 있으면 무제한.
 * 예) wonjaego.plan.limits.free.name-suggestion=5
 *     환경변수로는 WONJAEGO_PLAN_LIMITS_FREE_NAMESUGGESTION=5
 */
@ConfigurationProperties(prefix = "wonjaego.plan")
public class PlanLimits {

    private final Map<Plan, Map<AiFeature, Integer>> limits = new EnumMap<>(Plan.class);

    public Map<Plan, Map<AiFeature, Integer>> getLimits() {
        return limits;
    }

    /** 한도. null 이면 무제한. */
    public Integer limitOf(Plan plan, AiFeature feature) {
        Map<AiFeature, Integer> byFeature = limits.get(plan);
        return byFeature == null ? null : byFeature.get(feature);
    }
}
