-- 카드사 화면에서 가져온 거래의 번호와, 처리를 마친 취소를 저장한다 (ADR-B32)
-- 이미 있는 지출과 할부는 고치지 않는다. 연결한 기록은 지워도 남으므로 외래 키를 두지 않는다

CREATE TABLE `card_transactions` (
    `id`                 BIGINT         NOT NULL AUTO_INCREMENT,
    `uuid`               VARCHAR(36)    NOT NULL,
    `family_uuid`        VARCHAR(36)    NOT NULL,
    `user_uuid`          VARCHAR(36)    NOT NULL,
    `transaction_number` VARCHAR(100)   NOT NULL,
    `card_company`       VARCHAR(20)    NOT NULL,
    `approval_number`    VARCHAR(12)    NULL,
    `card_ref`           CHAR(4)        NULL,
    `transaction_date`   DATE           NOT NULL,
    `transaction_time`   TIME           NULL,
    `amount`             DECIMAL(12, 2) NOT NULL,
    `foreign_currency`   CHAR(3)        NULL,
    `foreign_amount`     DECIMAL(15, 3) NULL,
    `merchant`           VARCHAR(200)   NOT NULL,
    `record_type`        VARCHAR(20)    NOT NULL,
    `record_uuid`        VARCHAR(36)    NOT NULL,
    `created_record`     BOOLEAN        NOT NULL,
    `other_reading`      BOOLEAN        NOT NULL,
    `created_at`         DATETIME(3)    NOT NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uq_card_transactions_uuid` (`uuid`),
    UNIQUE KEY `uq_card_transactions_family_number` (`family_uuid`, `transaction_number`),
    INDEX `idx_card_transactions_family_date` (`family_uuid`, `transaction_date`),
    INDEX `idx_card_transactions_record` (`record_type`, `record_uuid`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `card_cancellations` (
    `id`                 BIGINT         NOT NULL AUTO_INCREMENT,
    `uuid`               VARCHAR(36)    NOT NULL,
    `family_uuid`        VARCHAR(36)    NOT NULL,
    `user_uuid`          VARCHAR(36)    NOT NULL,
    `transaction_number` VARCHAR(100)   NOT NULL,
    `card_company`       VARCHAR(20)    NOT NULL,
    `approval_number`    VARCHAR(12)    NULL,
    `card_ref`           CHAR(4)        NULL,
    `cancellation_date`  DATE           NOT NULL,
    `cancellation_time`  TIME           NULL,
    `amount`             DECIMAL(12, 2) NOT NULL,
    `foreign_currency`   CHAR(3)        NULL,
    `foreign_amount`     DECIMAL(15, 3) NULL,
    `merchant`           VARCHAR(200)   NOT NULL,
    `record_type`        VARCHAR(20)    NULL,
    `record_uuid`        VARCHAR(36)    NULL,
    `closed_at`          DATETIME(3)    NOT NULL,
    `created_at`         DATETIME(3)    NOT NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uq_card_cancellations_uuid` (`uuid`),
    UNIQUE KEY `uq_card_cancellations_family_number` (`family_uuid`, `transaction_number`),
    INDEX `idx_card_cancellations_family_date` (`family_uuid`, `cancellation_date`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
