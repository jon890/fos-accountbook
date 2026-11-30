-- 반복 수입 일별 알림: 구성원·실제 처리일마다 한 행. 기존 알림은 processed_date 가 NULL 이라 유일 키에 걸리지 않는다.
ALTER TABLE notifications ADD COLUMN processed_date DATE NULL;

ALTER TABLE notifications
    ADD CONSTRAINT uq_notifications_daily UNIQUE (family_uuid, user_uuid, type, processed_date);
