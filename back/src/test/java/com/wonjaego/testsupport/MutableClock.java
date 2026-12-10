package com.wonjaego.testsupport;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;

// 테스트에서 "지금"을 원하는 시각으로 옮기기 위한 시계. 만료일·월 경계처럼 시각에 따라 결과가 바뀌는
// 동작을 HTTP 경계에서 확인할 때 쓴다(TestClockConfig 로 애플리케이션 Clock 빈을 대신한다).
public class MutableClock extends Clock {

    private Instant instant;
    private final ZoneId zone;

    public MutableClock(Instant instant, ZoneId zone) {
        this.instant = instant;
        this.zone = zone;
    }

    public void setTo(ZonedDateTime dateTime) {
        this.instant = dateTime.toInstant();
    }

    @Override
    public ZoneId getZone() {
        return zone;
    }

    @Override
    public Clock withZone(ZoneId zone) {
        return new MutableClock(instant, zone);
    }

    @Override
    public Instant instant() {
        return instant;
    }
}
