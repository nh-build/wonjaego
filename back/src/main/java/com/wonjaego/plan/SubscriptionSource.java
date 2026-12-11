package com.wonjaego.plan;

// 구독이 바뀐 출처. PAYMENT 는 결제 연동(토스페이먼츠 정기결제) 때 쓴다 — 지금은 관리자 수동뿐이다.
public enum SubscriptionSource {
    ADMIN_MANUAL("관리자 수동"),
    PAYMENT("결제");

    private final String label;

    SubscriptionSource(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
