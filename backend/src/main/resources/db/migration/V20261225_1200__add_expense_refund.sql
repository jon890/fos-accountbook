-- 지출마다 돌려받은 금액의 합계와 마지막으로 받은 날짜를 남긴다
-- 이미 있는 지출과 이력은 환급이 없던 것으로 본다. 값을 고치는 문장을 넣지 않는다

ALTER TABLE expenses
  ADD COLUMN (
    refund_amount DECIMAL(12, 2) NOT NULL DEFAULT 0,
    refunded_on   DATE           NULL
  );

ALTER TABLE expense_revisions
  ADD COLUMN refund_amount DECIMAL(15, 2) NOT NULL DEFAULT 0;
