package com.bifos.accountbook.shared;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/** 테스트가 옮기는 시계. 감사 시각, 지출 이력 시각, 업무 날짜가 함께 움직인다. */
public class MutableClock extends Clock {

  public static final ZoneId ZONE = ZoneId.of("Asia/Seoul");

  private volatile Instant instant;
  private final ZoneId zone;

  public MutableClock(Instant instant, ZoneId zone) {
    this.instant = instant;
    this.zone = zone;
  }

  /** 시계를 이 시계 시간대의 시각으로 옮긴다. */
  public void setTo(LocalDateTime localDateTime) {
    this.instant = localDateTime.atZone(zone).toInstant();
  }

  public void advance(Duration duration) {
    this.instant = instant.plus(duration);
  }

  public LocalDateTime localNow() {
    return LocalDateTime.ofInstant(instant, zone);
  }

  @Override
  public ZoneId getZone() {
    return zone;
  }

  @Override
  public Clock withZone(ZoneId newZone) {
    MutableClock parent = this;
    return new Clock() {
      @Override
      public ZoneId getZone() {
        return newZone;
      }

      @Override
      public Clock withZone(ZoneId other) {
        return parent.withZone(other);
      }

      @Override
      public Instant instant() {
        return parent.instant();
      }
    };
  }

  @Override
  public Instant instant() {
    return instant;
  }

  /** {@code @Import(MutableClock.Config.class)} 로 Clock 빈을 이 시계로 바꾼다. */
  @TestConfiguration
  public static class Config {

    @Bean
    @Primary
    public MutableClock mutableClock() {
      return new MutableClock(Instant.parse("2026-11-10T01:00:00Z"), ZONE);
    }
  }
}
