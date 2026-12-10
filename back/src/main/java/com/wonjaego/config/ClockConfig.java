package com.wonjaego.config;

import java.time.Clock;
import java.time.ZoneId;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

// 날짜 경계가 결과를 바꾸는 판단(AI 사용량의 월, 구독 만료일)은 이 시계로 한다 — 서비스는 한국에서만
// 운영하므로 한국 시간 기준. 테스트는 이 빈을 원하는 시각의 시계로 바꿔 끼운다.
@Configuration
public class ClockConfig {

    public static final ZoneId SERVICE_ZONE = ZoneId.of("Asia/Seoul");

    @Bean
    public Clock clock() {
        return Clock.system(SERVICE_ZONE);
    }
}
