package com.wonjaego.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.scheduling.annotation.EnableScheduling;

// 주기 작업용 — 현재는 탈퇴 기록 보관 기간 만료 삭제(WithdrawalRecordRetention) 하나뿐이다.
@Configuration
// 일회성 실행 모드(예: 기존 사진 일회성 작업, wonjaego.photo-backfill.mode)로 띄운 프로세스에서는 스케줄 작업을
// 돌리지 않는다 — 떠 있는 본 앱과 같은 작업(탈퇴 기록 보존기간 정리 등)이 겹치지 않게.
@ConditionalOnExpression("'${wonjaego.photo-backfill.mode:}' == ''")
@EnableScheduling
public class SchedulingConfig {
}
