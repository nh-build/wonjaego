package com.wonjaego.testsupport;

import com.wonjaego.config.ClockConfig;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

@TestConfiguration
public class TestClockConfig {

    public static final ZoneId SEOUL = ClockConfig.SERVICE_ZONE;

    // MutableClock 은 Clock 이므로 @Primary 하나로 애플리케이션 Clock 빈(ClockConfig)을 대신한다.
    @Bean
    @Primary
    public MutableClock testClock() {
        return new MutableClock(ZonedDateTime.of(2027, 1, 15, 12, 0, 0, 0, SEOUL).toInstant(), SEOUL);
    }

}
