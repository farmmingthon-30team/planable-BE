-- 바우처 단가의 확정·가정 여부를 표시한다. unit_price_krw 값은 바꾸지 않는다
-- (A6 화면의 "전환하면 줄어드는 시간 = 전환액 ÷ 단가" 계산에 쓰이므로 NULL 로 만들지 않는다).
ALTER TABLE benefit_types
  ADD COLUMN unit_price_status VARCHAR(10)  NOT NULL DEFAULT 'confirmed' COMMENT 'confirmed / estimated / unknown' AFTER unit_price_krw,
  ADD COLUMN unit_price_note   VARCHAR(200) NULL                          COMMENT '근거 또는 가정 설명' AFTER unit_price_status;

UPDATE benefit_types
   SET unit_price_status = 'confirmed',
       unit_price_note   = '보건복지부고시 제2025-226호(2025.12.26) 제3장 1. 활동보조 시간당 17,270원'
 WHERE benefit_code = 'activity_support';

UPDATE benefit_types
   SET unit_price_status = 'estimated',
       unit_price_note   = '활동지원 시간당 단가를 그대로 쓴 가정. 주간활동은 그룹 규모별 차등이라 확인 필요'
 WHERE benefit_code = 'day_activity';

UPDATE benefit_types
   SET unit_price_status = 'estimated',
       unit_price_note   = '활동지원 시간당 단가를 그대로 쓴 가정. 방과후활동 단가 근거를 찾지 못해 확인 필요'
 WHERE benefit_code = 'after_school';

UPDATE benefit_types
   SET unit_price_status = 'unknown',
       unit_price_note   = '월 단위 바우처라 시간당 단가가 없음'
 WHERE benefit_code = 'dev_rehab';
