-- 가족과 달 단위 월 목표 (ADR-B30). 예산 테이블은 건드리지 않는다

CREATE TABLE monthly_goals (
    id                     BIGINT      NOT NULL AUTO_INCREMENT,
    uuid                   VARCHAR(36) NOT NULL,
    family_uuid            VARCHAR(36) NOT NULL,
    `year_month`           VARCHAR(7)  NOT NULL,
    version                INT         NOT NULL,
    confirmed_by_user_uuid VARCHAR(36) NOT NULL,
    confirmed_at           DATETIME(3) NOT NULL,
    created_at             DATETIME(3) NOT NULL,
    updated_at             DATETIME(3) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uq_monthly_goals_uuid (uuid),
    UNIQUE KEY uq_monthly_goals_family_month (family_uuid, `year_month`),
    CONSTRAINT fk_monthly_goals_family FOREIGN KEY (family_uuid) REFERENCES families (uuid)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE monthly_goal_items (
    id                BIGINT         NOT NULL AUTO_INCREMENT,
    uuid              VARCHAR(36)    NOT NULL,
    monthly_goal_uuid VARCHAR(36)    NOT NULL,
    category_uuid     VARCHAR(36)    NOT NULL,
    amount            DECIMAL(15, 2) NOT NULL,
    reason            VARCHAR(200)   NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uq_monthly_goal_items_uuid (uuid),
    UNIQUE KEY uq_monthly_goal_items_goal_category (monthly_goal_uuid, category_uuid),
    CONSTRAINT fk_monthly_goal_items_goal FOREIGN KEY (monthly_goal_uuid) REFERENCES monthly_goals (uuid),
    CONSTRAINT chk_monthly_goal_items_amount CHECK (amount >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
