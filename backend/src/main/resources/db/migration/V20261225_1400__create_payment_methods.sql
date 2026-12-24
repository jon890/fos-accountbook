-- 가족이 함께 쓰는 결제수단과, 지출이 고른 결제수단을 가리키는 칸을 더한다
-- 이미 있는 지출은 결제수단이 없는 것으로 본다. 값을 고치는 문장을 넣지 않는다

CREATE TABLE `payment_methods` (
    `id`          BIGINT      NOT NULL AUTO_INCREMENT,
    `uuid`        VARCHAR(36) NOT NULL,
    `family_uuid` VARCHAR(36) NOT NULL,
    `name`        VARCHAR(50) NOT NULL,
    `status`      VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    `created_at`  DATETIME(3) NOT NULL,
    `updated_at`  DATETIME(3) NOT NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uq_payment_methods_uuid` (`uuid`),
    INDEX `idx_payment_methods_family_status` (`family_uuid`, `status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

ALTER TABLE `expenses`
  ADD COLUMN `payment_method_uuid` VARCHAR(36) NULL;

CREATE INDEX `idx_expenses_family_payment_date`
  ON `expenses` (`family_uuid`, `payment_method_uuid`, `date`);
