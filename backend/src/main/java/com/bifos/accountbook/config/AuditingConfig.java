package com.bifos.accountbook.config;

import com.bifos.accountbook.shared.utils.AuditTime;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.auditing.DateTimeProvider;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;

/**
 * JPA 감사 시각을 Clock 빈에서 받는다 (ADR-B21, ADR-B31). 지출 쓰기가 트랜잭션에 묶은 시각이 있으면 그것을 쓴다.
 *
 * <p>DB 칸이 밀리초(DATETIME(3))라 밀리초로 내린다. DB 가 소수부를 반올림해 정한 시각보다 큰 값이 저장되지 않게 하려는 것이다.
 */
@Configuration
@EnableJpaAuditing(dateTimeProviderRef = AuditingConfig.DATE_TIME_PROVIDER)
public class AuditingConfig {

  public static final String DATE_TIME_PROVIDER = "auditingDateTimeProvider";

  @Bean(DATE_TIME_PROVIDER)
  public DateTimeProvider auditingDateTimeProvider(Clock clock) {
    return () ->
        Optional.of(
            AuditTime.current()
                .orElseGet(() -> LocalDateTime.now(clock).truncatedTo(ChronoUnit.MILLIS)));
  }
}
