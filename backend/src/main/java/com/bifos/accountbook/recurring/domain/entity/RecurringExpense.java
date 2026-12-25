package com.bifos.accountbook.recurring.domain.entity;

import com.bifos.accountbook.recurring.domain.value.RecurringExpenseMonthStatus;
import com.bifos.accountbook.recurring.domain.value.RecurringExpenseRecordMode;
import com.bifos.accountbook.recurring.domain.value.RecurringExpenseSchedule;
import com.bifos.accountbook.recurring.domain.value.RecurringExpenseStatus;
import com.bifos.accountbook.shared.value.CustomUuid;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

/**
 * 되풀이되는 지출을 기록하는 설정. 고치면 아직 기록하지 않은 모든 달에 적용한다 (backend/docs/features/recurring-expense/design.md).
 */
@Entity
@Table(
    name = "recurring_expenses",
    indexes = {
      @Index(name = "idx_recurring_family_uuid", columnList = "family_uuid"),
      @Index(name = "idx_recurring_day", columnList = "day_of_month")
    })
@EntityListeners(AuditingEntityListener.class)
@Getter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RecurringExpense {

  /** 확인 대기를 보이고 예정 알림을 보내기 시작하는 때가 예정일 며칠 전인지. */
  public static final int NOTICE_LEAD_DAYS = 7;

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(nullable = false, unique = true, length = 36)
  private CustomUuid uuid;

  @Column(name = "family_uuid", nullable = false, length = 36)
  private String familyUuid;

  @Column(name = "category_uuid", nullable = false, length = 36)
  private String categoryUuid;

  /** 처음 등록한 사람. 자동으로 만든 지출의 등록자가 된다. 확인해서 기록한 지출의 등록자는 확인한 사람이다. */
  @Column(name = "user_uuid", nullable = false, length = 36)
  private String userUuid;

  @Column(nullable = false, length = 100)
  private String name;

  @Column(nullable = false, precision = 12, scale = 2)
  private BigDecimal amount;

  /**
   * 매달 1~28일에 자동 기록하는 설정의 납부일. 그 밖의 설정은 0 이고 납부일을 {@link #scheduleDay} 에 둔다. 일정을 모르는 이전 백엔드는 이 칸이
   * 오늘인 설정을 매달 기록하므로, 0 을 두어 되돌렸을 때 틀린 지출이 생기지 않게 한다. 읽을 때는 {@link #schedule()} 을 쓴다.
   */
  @Column(name = "day_of_month", nullable = false, columnDefinition = "TINYINT")
  private int dayOfMonth;

  /** {@link #dayOfMonth} 가 0 일 때의 납부일. 말일은 0 이다. */
  @Column(name = "schedule_day", columnDefinition = "TINYINT")
  private Integer scheduleDay;

  /** 내는 달의 비트 합. 뜻은 {@link RecurringExpenseSchedule} 에 있다. */
  @Column(name = "pay_months", nullable = false, columnDefinition = "SMALLINT")
  @Builder.Default
  private int payMonths = RecurringExpenseSchedule.EVERY_MONTH;

  @Column(name = "record_mode", nullable = false, length = 20)
  @Builder.Default
  private RecurringExpenseRecordMode recordMode = RecurringExpenseRecordMode.AUTO;

  /** 이 날짜 이후의 예정일만 다룬다. 납부 주기 기능 전에 만들고 일정을 고치지 않은 설정은 null 이다. */
  @Column(name = "effective_from")
  private LocalDate effectiveFrom;

  /** 마지막으로 예정 알림을 보낸 납부 달(YYYY-MM). 일정을 고치면 null 로 돌아간다. */
  @Column(name = "due_notified_month", length = 7)
  private String dueNotifiedMonth;

  /** 마지막 예정 알림을 보낸 날짜. 일정을 고치면 null 로 돌아간다. */
  @Column(name = "due_notified_on")
  private LocalDate dueNotifiedOn;

  @Column(nullable = false, length = 20)
  @Builder.Default
  private RecurringExpenseStatus status = RecurringExpenseStatus.ACTIVE;

  @CreatedDate
  @Column(name = "created_at", nullable = false, updatable = false)
  private LocalDateTime createdAt;

  @LastModifiedDate
  @Column(name = "updated_at", nullable = false)
  private LocalDateTime updatedAt;

  @PrePersist
  public void prePersist() {
    if (uuid == null) {
      uuid = CustomUuid.generate();
    }
  }

  // ========== 비즈니스 메서드 ==========

  /** 새 설정을 만든다. 적용 시작일은 등록한 다음 날이다. */
  public static RecurringExpense register(
      CustomUuid familyUuid,
      String categoryUuid,
      CustomUuid userUuid,
      String name,
      BigDecimal amount,
      RecurringExpenseSchedule schedule,
      LocalDate effectiveFrom) {
    RecurringExpense created =
        RecurringExpense.builder()
            .familyUuid(familyUuid.getValue())
            .categoryUuid(categoryUuid)
            .userUuid(userUuid.getValue())
            .name(name)
            .amount(amount)
            .effectiveFrom(effectiveFrom)
            .build();
    created.storeSchedule(schedule);
    return created;
  }

  public RecurringExpenseSchedule schedule() {
    // 이전 백엔드가 고친 설정은 두 칸이 모두 차 있다. 그때는 나중에 고친 day_of_month 가 납부일이다
    int payDay = dayOfMonth != 0 || scheduleDay == null ? dayOfMonth : scheduleDay;
    return new RecurringExpenseSchedule(payDay, payMonths, recordMode);
  }

  /**
   * 이름, 금액, 카테고리는 바로 적용한다. 일정이나 기록 방식의 값이 실제로 바뀐 때만 적용 시작일을 옮기고 예정 알림을 다시 보낼 수 있게 표시를 지운다.
   *
   * @param newEffectiveFrom 일정이 바뀌었을 때 쓸 적용 시작일
   */
  public void update(
      String categoryUuid,
      String name,
      BigDecimal amount,
      RecurringExpenseSchedule newSchedule,
      LocalDate newEffectiveFrom) {
    if (categoryUuid != null) {
      this.categoryUuid = categoryUuid;
    }
    if (name != null) {
      this.name = name;
    }
    if (amount != null) {
      this.amount = amount;
    }
    if (!newSchedule.equals(schedule())) {
      this.effectiveFrom = newEffectiveFrom;
      this.dueNotifiedMonth = null;
      this.dueNotifiedOn = null;
    }
    storeSchedule(newSchedule);
  }

  /**
   * 오늘 자동으로 기록할 예정일. 기록할 것이 없으면 null 이다. 이미 기록했는지는 보지 않는다.
   *
   * <p>적용 시작일이 있으면 같은 달 안에서 놓친 날을 보충하고, 없으면 예정일이 오늘일 때만 기록한다(ADR-B12).
   */
  public LocalDate autoRecordDate(LocalDate today) {
    LocalDate dueDate = schedule().dueDateIn(YearMonth.from(today));
    if (recordMode != RecurringExpenseRecordMode.AUTO || dueDate == null) {
      return null;
    }
    boolean due =
        effectiveFrom == null
            ? dueDate.equals(today)
            : !dueDate.isBefore(effectiveFrom) && !dueDate.isAfter(today);
    return due ? dueDate : null;
  }

  /** 오늘이나 그 뒤에 자동으로 기록할 그 달의 예정일. 이번 달에 놓쳐 다음 실행이 보충할 날도 준다. 없으면 null 이고, 이미 기록했는지는 보지 않는다. */
  public LocalDate upcomingAutoRecordDate(YearMonth month, LocalDate today) {
    LocalDate dueDate = schedule().dueDateIn(month);
    if (recordMode != RecurringExpenseRecordMode.AUTO || dueDate == null) {
      return null;
    }
    if (dueDate.isBefore(today)) {
      return month.equals(YearMonth.from(today)) ? autoRecordDate(today) : null;
    }
    return effectiveFrom == null || !dueDate.isBefore(effectiveFrom) ? dueDate : null;
  }

  /**
   * 그 달의 예정 건이 사용자의 확인을 기다리는지. 이미 기록했는지는 보지 않는다. 예정일 {@value #NOTICE_LEAD_DAYS}일 전부터 다음 달 말일까지
   * 기다린다.
   */
  public boolean awaitsConfirmation(YearMonth month, LocalDate today) {
    if (recordMode != RecurringExpenseRecordMode.CONFIRM
        || effectiveFrom == null
        || !confirmableMonths(today).contains(month)) {
      return false;
    }
    LocalDate dueDate = schedule().dueDateIn(month);
    return dueDate != null
        && !dueDate.isBefore(effectiveFrom)
        && !dueDate.minusDays(NOTICE_LEAD_DAYS).isAfter(today);
  }

  /** 확인 대기가 있을 수 있는 달. 지난달, 이번 달, 다음 달이다. */
  public static List<YearMonth> confirmableMonths(LocalDate today) {
    YearMonth current = YearMonth.from(today);
    return List.of(current.minusMonths(1), current, current.plusMonths(1));
  }

  /**
   * 그 달의 예정 건을 지금 구성원에게 미리 알려야 하는지. 이미 기록했는지는 보지 않는다. 매달 자동 기록하는 설정은 미리 할 일이 없어 알리지 않는다.
   *
   * <p>예정일 {@value #NOTICE_LEAD_DAYS}일 전부터 예정일까지 한 번 알린다. 그날 실행을 놓치면 예정일이 지나기 전의 다음 실행에서 알린다.
   */
  public boolean needsDueNotice(YearMonth month, LocalDate today) {
    boolean monthlyAuto =
        recordMode == RecurringExpenseRecordMode.AUTO
            && payMonths == RecurringExpenseSchedule.EVERY_MONTH;
    if (monthlyAuto || effectiveFrom == null || month.toString().equals(dueNotifiedMonth)) {
      return false;
    }
    LocalDate dueDate = schedule().dueDateIn(month);
    return dueDate != null
        && !dueDate.isBefore(effectiveFrom)
        && !dueDate.isBefore(today)
        && !dueDate.minusDays(NOTICE_LEAD_DAYS).isAfter(today);
  }

  /** 예정 알림을 보낼 수 있는 달. 이번 달과 다음 달이다. */
  public static List<YearMonth> dueNoticeMonths(LocalDate today) {
    YearMonth current = YearMonth.from(today);
    return List.of(current, current.plusMonths(1));
  }

  /** 그 달의 예정 알림을 보냈다고 남긴다. 알림과 같은 트랜잭션에서 부른다. */
  public void markDueNotified(YearMonth month, LocalDate notifiedOn) {
    this.dueNotifiedMonth = month.toString();
    this.dueNotifiedOn = notifiedOn;
  }

  /**
   * 조회한 달의 상태.
   *
   * @param recorded 그 달의 지출을 기록했는지
   * @param createdOn 설정을 만든 한국 날짜. 적용 시작일이 없는 설정은 그다음 날부터 적용한 것으로 본다
   */
  public RecurringExpenseMonthStatus statusIn(
      YearMonth month, LocalDate today, boolean recorded, LocalDate createdOn) {
    LocalDate dueDate = schedule().dueDateIn(month);
    if (dueDate == null) {
      return RecurringExpenseMonthStatus.NOT_DUE;
    }
    if (recorded) {
      return RecurringExpenseMonthStatus.RECORDED;
    }
    if (dueDate.isBefore(effectiveFrom != null ? effectiveFrom : createdOn.plusDays(1))) {
      return RecurringExpenseMonthStatus.NOT_APPLIED;
    }
    if (awaitsConfirmation(month, today)) {
      return RecurringExpenseMonthStatus.PENDING;
    }
    return dueDate.isBefore(today)
        ? RecurringExpenseMonthStatus.MISSED
        : RecurringExpenseMonthStatus.SCHEDULED;
  }

  public void end() {
    this.status = RecurringExpenseStatus.ENDED;
  }

  private void storeSchedule(RecurringExpenseSchedule schedule) {
    boolean basic = schedule.isBasic();
    this.dayOfMonth = basic ? schedule.payDay() : 0;
    this.scheduleDay = basic ? null : schedule.payDay();
    this.payMonths = schedule.payMonthBits();
    this.recordMode = schedule.recordMode();
  }
}
