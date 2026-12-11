package com.wonjaego.plan;

import java.time.LocalDate;

/**
 * 한 Member의 요금제 상태. applied 는 지금 적용되는 요금제(PlanService 가 만료일로 판단),
 * stored·expiresOn 은 저장된 구독 그대로다(구독이 없으면 FREE·null).
 */
public record PlanStatus(Plan applied, Plan stored, LocalDate expiresOn) {

    /** 저장은 PRO인데 만료일이 지나 FREE로 적용되는 상태. */
    public boolean expired() {
        return stored == Plan.PRO && applied == Plan.FREE;
    }

    /** 저장된 구독, 예: "FREE", "PRO(2027-03-01까지)", "PRO(무기한)". */
    public String storedLabel() {
        return label(stored, expiresOn);
    }

    static String label(Plan plan, LocalDate expiresOn) {
        if (plan == Plan.FREE) {
            return "FREE";
        }
        return expiresOn == null ? "PRO(무기한)" : "PRO(" + expiresOn + "까지)";
    }
}
