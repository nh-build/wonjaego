package com.wonjaego.plan;

// AI 사용량을 따로 세는 AI 기능 단위. 기능이 늘면 값을 추가하고 월 한도 설정에 키를 더한다.
public enum AiFeature {
    NAME_SUGGESTION("AI 상품명 추천");

    private final String label;

    AiFeature(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
