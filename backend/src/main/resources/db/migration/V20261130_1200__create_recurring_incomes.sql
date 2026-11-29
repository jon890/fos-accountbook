CREATE TABLE recurring_incomes (
    id            BIGINT         NOT NULL AUTO_INCREMENT,
    uuid          VARCHAR(36)    NOT NULL,
    family_uuid   VARCHAR(36)    NOT NULL,
    category_uuid VARCHAR(36)    NOT NULL,
    user_uuid     VARCHAR(36)    NOT NULL,
    name          VARCHAR(100)   NOT NULL,
    amount        DECIMAL(12, 2) NOT NULL,
    day_of_month  TINYINT        NOT NULL,
    effective_from DATE          NOT NULL,
    status        VARCHAR(20)    NOT NULL,
    created_at    DATETIME(3)    NOT NULL,
    updated_at    DATETIME(3)    NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uq_recurring_incomes_uuid (uuid),
    INDEX idx_recurring_incomes_family_status (family_uuid, status),
    CONSTRAINT fk_recurring_incomes_family FOREIGN KEY (family_uuid) REFERENCES families (uuid),
    CONSTRAINT chk_recurring_incomes_amount CHECK (amount > 0),
    CONSTRAINT chk_recurring_incomes_day CHECK (day_of_month BETWEEN 0 AND 31)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE recurring_income_runs (
    id                    BIGINT      NOT NULL AUTO_INCREMENT,
    recurring_income_uuid VARCHAR(36) NOT NULL,
    `year_month`          VARCHAR(7)  NOT NULL,
    family_uuid           VARCHAR(36) NOT NULL,
    processed_date        DATE        NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uq_recurring_income_runs_setting_month (recurring_income_uuid, `year_month`),
    INDEX idx_recurring_income_runs_family_date (family_uuid, processed_date),
    CONSTRAINT fk_recurring_income_runs_setting
        FOREIGN KEY (recurring_income_uuid) REFERENCES recurring_incomes (uuid)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
