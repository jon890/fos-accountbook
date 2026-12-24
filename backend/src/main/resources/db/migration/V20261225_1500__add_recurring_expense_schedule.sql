-- 정기 지출에 납부하는 달, 29일 이후와 말일, 기록 방식, 적용 시작일, 예정 알림 표시를 더한다
-- 이미 있는 설정은 매달 자동 기록이고 적용 시작일이 없는 것으로 본다. 값을 고치는 문장을 넣지 않는다

ALTER TABLE recurring_expenses
  ADD COLUMN (
    schedule_day       TINYINT     NULL,
    pay_months         SMALLINT    NOT NULL DEFAULT 4095,
    record_mode        VARCHAR(20) NOT NULL DEFAULT 'AUTO',
    effective_from     DATE        NULL,
    due_notified_month VARCHAR(7)  NULL,
    due_notified_on    DATE        NULL
  );
