package com.wonjaego.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

// 주기 작업용 — 현재는 탈퇴 기록 보관 기간 만료 삭제(WithdrawalRecordRetention) 하나뿐이다.
@Configuration
@EnableScheduling
public class SchedulingConfig {
}
