-- 시각 당시 예산 합계를 되짚는 재료 (ADR-B31)
-- 지난 지출의 고치기 전 값은 만들지 않는다. 보장 시작 시각은 배포 뒤 운영에서 기록한다

ALTER TABLE families
  ADD COLUMN expense_history_cutoff DATETIME(3) NULL COMMENT '조회와 쓰기가 확정한 지출 이력 시각의 상한';

CREATE TABLE expense_revisions (
    id                  BIGINT         NOT NULL AUTO_INCREMENT,
    expense_uuid        VARCHAR(36)    NOT NULL,
    family_uuid         VARCHAR(36)    NOT NULL,
    changed_at          DATETIME(3)    NOT NULL,
    amount              DECIMAL(15, 2) NOT NULL,
    `date`              DATETIME(3)    NOT NULL,
    category_uuid       VARCHAR(36)    NOT NULL,
    exclude_from_budget BOOLEAN        NOT NULL,
    status              VARCHAR(20)    NOT NULL,
    PRIMARY KEY (id),
    INDEX idx_expense_revisions_expense_changed (expense_uuid, changed_at),
    INDEX idx_expense_revisions_family_changed (family_uuid, changed_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE expense_history_guarantees (
    id         SMALLINT    NOT NULL,
    started_at DATETIME(3) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT chk_expense_history_guarantees_single CHECK (id = 1)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE INDEX idx_expenses_family_updated ON expenses (family_uuid, updated_at);
