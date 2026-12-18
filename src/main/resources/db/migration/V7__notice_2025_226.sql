-- 자동 생성 파일: scripts/gen_v7_notice.py 로 만든다. 손으로 고치지 말 것.
-- 원본(레포 밖): 고시_제2025-226호/본문_추출.txt (보건복지부고시 제2025-226호, 국가법령정보센터 PDF 의 텍스트)

-- 1. 출처
INSERT INTO sources (source_id, dataset_id, title, provider_org, url, license, load_method, refresh_cycle, collected_at) VALUES
 ('notice_2025_226_2_2_ga', NULL, '고시 제2025-226호 제2장 제2호 가목', '보건복지부', 'https://www.law.go.kr/LSW/flDownload.do?flSeq=160856475', NULL, 'batch', NULL, '2026-12-19'),
 ('notice_2025_226_2_3_da', NULL, '고시 제2025-226호 제2장 제3호 다목', '보건복지부', 'https://www.law.go.kr/LSW/flDownload.do?flSeq=160856475', NULL, 'batch', NULL, '2026-12-19'),
 ('notice_2025_226_2_1_na', NULL, '고시 제2025-226호 제2장 제1호 나목(종합점수, 참고용)', '보건복지부', 'https://www.law.go.kr/LSW/flDownload.do?flSeq=160856475', NULL, 'batch', NULL, '2026-12-19'),
 ('press_avg_budget_420k', NULL, '언론 보도 2건(데일리메디 2024-12-08, 경북매일 2026-02-18). 복지부 보도자료 원문 미확인', NULL, NULL, NULL, 'batch', NULL, NULL);

-- 2. 열 추가
ALTER TABLE benefit_tiers
  ADD COLUMN monthly_krw_extended INT NULL COMMENT '주간활동 확장형 이용자의 조정된 월 한도액(고시 제2장 제2호 가목)' AFTER monthly_krw,
  ADD COLUMN extended_source_id VARCHAR(40) NULL COMMENT '확장형 금액 출처' AFTER monthly_krw_extended,
  ADD COLUMN hours_status VARCHAR(10) NULL COMMENT 'hours 의 상태: calculated(금액÷단가로 계산) / estimated' AFTER hours,
  ADD COLUMN score_range VARCHAR(40) NULL COMMENT '종합점수 범위(참고용. 구간 역산에 쓰지 않는다)' AFTER tier_key,
  ADD CONSTRAINT fk_benefit_tiers_extended_source FOREIGN KEY (extended_source_id) REFERENCES sources (source_id);

ALTER TABLE benefit_types
  ADD COLUMN family_reduction_pct TINYINT NULL COMMENT '가족인 활동지원사가 제공할 때 월 한도액 감산율(%)' AFTER unit_price_note,
  ADD COLUMN family_reduction_source_id VARCHAR(40) NULL COMMENT '감산율 출처' AFTER family_reduction_pct,
  ADD CONSTRAINT fk_benefit_types_family_source FOREIGN KEY (family_reduction_source_id) REFERENCES sources (source_id);

-- 3. 확장형 월 한도액(원문 값) · 종합점수(참고용)
UPDATE benefit_tiers SET monthly_krw_extended = 7914000, extended_source_id = 'notice_2025_226_2_2_ga', score_range = '465점 이상' WHERE benefit_code = 'activity_support' AND tier_key = '1' AND valid_year = 2026;
UPDATE benefit_tiers SET monthly_krw_extended = 7395000, extended_source_id = 'notice_2025_226_2_2_ga', score_range = '435점 이상 ~ 465점 미만' WHERE benefit_code = 'activity_support' AND tier_key = '2' AND valid_year = 2026;
UPDATE benefit_tiers SET monthly_krw_extended = 6878000, extended_source_id = 'notice_2025_226_2_2_ga', score_range = '405점 이상 ~ 435점 미만' WHERE benefit_code = 'activity_support' AND tier_key = '3' AND valid_year = 2026;
UPDATE benefit_tiers SET monthly_krw_extended = 6360000, extended_source_id = 'notice_2025_226_2_2_ga', score_range = '375점 이상 ~ 405점 미만' WHERE benefit_code = 'activity_support' AND tier_key = '4' AND valid_year = 2026;
UPDATE benefit_tiers SET monthly_krw_extended = 5842000, extended_source_id = 'notice_2025_226_2_2_ga', score_range = '345점 이상 ~ 375점 미만' WHERE benefit_code = 'activity_support' AND tier_key = '5' AND valid_year = 2026;
UPDATE benefit_tiers SET monthly_krw_extended = 5324000, extended_source_id = 'notice_2025_226_2_2_ga', score_range = '315점 이상 ~ 345점 미만' WHERE benefit_code = 'activity_support' AND tier_key = '6' AND valid_year = 2026;
UPDATE benefit_tiers SET monthly_krw_extended = 4802000, extended_source_id = 'notice_2025_226_2_2_ga', score_range = '285점 이상 ~ 315점 미만' WHERE benefit_code = 'activity_support' AND tier_key = '7' AND valid_year = 2026;
UPDATE benefit_tiers SET monthly_krw_extended = 4286000, extended_source_id = 'notice_2025_226_2_2_ga', score_range = '255점 이상 ~ 285점 미만' WHERE benefit_code = 'activity_support' AND tier_key = '8' AND valid_year = 2026;
UPDATE benefit_tiers SET monthly_krw_extended = 3769000, extended_source_id = 'notice_2025_226_2_2_ga', score_range = '225점 이상 ~ 255점 미만' WHERE benefit_code = 'activity_support' AND tier_key = '9' AND valid_year = 2026;
UPDATE benefit_tiers SET monthly_krw_extended = 3250000, extended_source_id = 'notice_2025_226_2_2_ga', score_range = '195점 이상 ~ 225점 미만' WHERE benefit_code = 'activity_support' AND tier_key = '10' AND valid_year = 2026;
UPDATE benefit_tiers SET monthly_krw_extended = 2733000, extended_source_id = 'notice_2025_226_2_2_ga', score_range = '165점 이상 ~ 195점 미만' WHERE benefit_code = 'activity_support' AND tier_key = '11' AND valid_year = 2026;
UPDATE benefit_tiers SET monthly_krw_extended = 2214000, extended_source_id = 'notice_2025_226_2_2_ga', score_range = '135점 이상 ~ 165점 미만' WHERE benefit_code = 'activity_support' AND tier_key = '12' AND valid_year = 2026;
UPDATE benefit_tiers SET monthly_krw_extended = 1697000, extended_source_id = 'notice_2025_226_2_2_ga', score_range = '105점 이상 ~ 135점 미만' WHERE benefit_code = 'activity_support' AND tier_key = '13' AND valid_year = 2026;
UPDATE benefit_tiers SET monthly_krw_extended = 1179000, extended_source_id = 'notice_2025_226_2_2_ga', score_range = '75점 이상 ~ 105점 미만' WHERE benefit_code = 'activity_support' AND tier_key = '14' AND valid_year = 2026;
UPDATE benefit_tiers SET monthly_krw_extended = 661000, extended_source_id = 'notice_2025_226_2_2_ga', score_range = '42점 이상 ~ 75점 미만' WHERE benefit_code = 'activity_support' AND tier_key = '15' AND valid_year = 2026;

-- 4. 구간별 시간: 고시에 없는 값. 월 한도액 ÷ 시간당 단가로 계산한 값이라 calculated 로 둔다.
UPDATE benefit_tiers t JOIN benefit_types b ON b.benefit_code = t.benefit_code
   SET t.hours = ROUND(t.monthly_krw / b.unit_price_krw), t.hours_status = 'calculated'
 WHERE t.benefit_code = 'activity_support' AND t.tier_key REGEXP '^[0-9]+$' AND b.unit_price_krw IS NOT NULL;
UPDATE benefit_tiers SET hours_status = status WHERE hours IS NOT NULL AND hours_status IS NULL;

-- 5. 가족인 활동지원사 감산(제2장 제3호 다목). 주간활동 이용자는 조정된 한도액에 적용한다.
UPDATE benefit_types SET family_reduction_pct = 50, family_reduction_source_id = 'notice_2025_226_2_3_da'
 WHERE benefit_code = 'activity_support';

-- 6. 42만 원은 월 급여액이 아니라 20%를 옮겼을 때 1인 월평균 개인예산액으로 알려진 예시 값이다(원문 미확인).
UPDATE benefit_tiers SET source_id = 'press_avg_budget_420k', status = 'estimated',
       copay_note = '구간을 확인해 주세요. 20%를 옮겼을 때 1인 월평균 개인예산액으로 알려진 예시 값이에요(월 급여액 아님)'
 WHERE benefit_code = 'activity_support' AND tier_key = 'default';

-- 7. 주간활동 확장형 안내 글: 22시간 환산 근거를 지우고 고시 근거로. 본인부담금 면제 범위를 좁힌다(제2장 제4호).
UPDATE benefit_tiers SET copay_note = '확장형이면 활동지원 월 한도액을 고시 제2장 제2호 가목 확장형 값으로 조정. 본인부담금 면제는 법 제33조제3항 해당자가 이 조정을 받은 경우에만(제2장 제4호)'
 WHERE benefit_code = 'day_activity' AND tier_key = 'extended';

-- 8. 자료 고침: 생활용품·소모품은 매달 드는 비용이다(단가 단위 '월'). 한 번 사는 물품이 아니다.
UPDATE services SET kind = 'service' WHERE service_code IN ('daily_goods', 'med_supply');
