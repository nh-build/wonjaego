package com.wonjaego.member;

import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 탈퇴 기록 보관 기간(1년) 관리 — 개인정보처리방침 "처리 및 보유 기간"에 적힌 약속을 실제로 지킨다(ADR 0010).
 * 삭제 로직은 기준 시각을 받는 purgeExpired(now)에 두고, 스케줄은 그걸 현재 시각으로 부르기만 한다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WithdrawalRecordRetention {

    static final int RETENTION_YEARS = 1;

    private final WithdrawalRecordRepository withdrawalRecordRepository;

    @Scheduled(cron = "0 0 4 * * *", zone = "Asia/Seoul")
    public void purgeExpiredDaily() {
        purgeExpired(LocalDateTime.now());
    }

    @Transactional
    public void purgeExpired(LocalDateTime now) {
        int deleted = withdrawalRecordRepository.bulkDeleteWithdrawnBefore(now.minusYears(RETENTION_YEARS));
        if (deleted > 0) {
            log.info("보관 기간({}년)이 지난 탈퇴 기록 {}건 삭제", RETENTION_YEARS, deleted);
        }
    }
}
