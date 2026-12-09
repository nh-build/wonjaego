package com.wonjaego.member;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

// 탈퇴 기록은 탈퇴일로부터 1년 보관 후 삭제한다 — 개인정보처리방침에 적힌 그대로(ADR 0010).
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = WebEnvironment.MOCK)
@Transactional
class WithdrawalRecordRetentionTest {

    @Autowired private WithdrawalRecordRepository withdrawalRecordRepository;
    @Autowired private WithdrawalRecordRetention withdrawalRecordRetention;

    @Test
    void 탈퇴한_지_1년이_지난_기록만_삭제된다() {
        LocalDateTime now = LocalDateTime.of(2027, 6, 1, 3, 0);
        WithdrawalRecord expired = withdrawalRecordRepository.save(
                new WithdrawalRecord(9001L, null, null, now.minusYears(1).minusDays(1)));
        WithdrawalRecord kept = withdrawalRecordRepository.save(
                new WithdrawalRecord(9002L, null, null, now.minusDays(364)));

        withdrawalRecordRetention.purgeExpired(now);

        assertThat(withdrawalRecordRepository.findById(expired.getId())).isEmpty();
        assertThat(withdrawalRecordRepository.findById(kept.getId())).isPresent();
    }
}
