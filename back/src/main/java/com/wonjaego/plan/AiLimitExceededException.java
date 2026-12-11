package com.wonjaego.plan;

import lombok.Getter;

/** 이번 달 AI 사용량이 적용 요금제의 월 한도에 이르러 AI를 호출하지 않았다. 응답은 AiLimitExceededHandler 가 만든다. */
@Getter
public class AiLimitExceededException extends RuntimeException {

    private final AiFeature feature;
    private final Plan plan;
    private final int limit;
    private final int used;

    public AiLimitExceededException(AiFeature feature, Plan plan, int limit, int used) {
        super("AI 월 한도 초과: feature=" + feature + ", plan=" + plan + ", used=" + used + ", limit=" + limit);
        this.feature = feature;
        this.plan = plan;
        this.limit = limit;
        this.used = used;
    }
}
