-- 코드 안에 있던 고정 표를 DB로 옮긴 것. 출처는 sources에 남긴다.

INSERT INTO sources (source_id, dataset_id, title, provider_org, url, license, load_method, refresh_cycle, collected_at) VALUES
 ('mohw_2026_activity', NULL, '2026 장애인활동지원 사업안내', '보건복지부', NULL, '공공저작물', 'batch', '연 1회', '2026-12-15'),
 ('mohw_2026_dev',      NULL, '2026 발달장애인 활동서비스 사업안내 · 장애아동가족지원 사업안내', '보건복지부', NULL, '공공저작물', 'batch', '연 1회', '2026-12-15'),
 ('koddi_2026_notice',  NULL, '2026 장애인 개인예산제 참여자 모집 공고', '한국장애인개발원', NULL, '공공저작물', 'batch', '연 1회', '2026-12-13'),
 ('team_assumption',    NULL, '팀 가정값(문헌 검증 안 됨, 1_효과계수_근거표.csv 대조)', '30조', NULL, '내부', 'batch', '해당 없음', '2026-12-15');

-- 생활 영역 8개. engine_axis는 엔진 4축으로 투영하는 값이다.
-- 엔진 DOMAINS = (0 돌봄·일상, 1 사회참여, 2 학습·일, 3 이동)
INSERT INTO domains (domain_code, label, icon, sort_order, engine_axis) VALUES
 ('physical_health', '몸 건강',      '💪', 1, 1),
 ('mental_health',   '마음 건강',    '💗', 2, 1),
 ('housing',         '집',           '🏠', 3, 0),
 ('daily_living',    '매일의 생활',  '🧺', 4, 0),
 ('work',            '일하기',       '💼', 5, 2),
 ('learning',        '배우기',       '📚', 6, 2),
 ('leisure',         '취미와 여가',  '🎨', 7, 1),
 ('mobility',        '밖에 다니기',  '🚌', 8, 3);

-- 품목 15개. eff는 엔진 효과 배율이며 팀이 정한 가정값이다(문헌이 순서를 지지하지 않음).
INSERT INTO services (service_code, label, domain_code, kind, scope, eff) VALUES
 ('ast_hours',     '활동지원 추가시간',     'daily_living',    'service',  'local',    1.00),
 ('assistive',     '보조기기',              'daily_living',    'purchase', 'national', 1.20),
 ('home_mod',      '주택 개조',             'housing',         'purchase', 'local',    1.10),
 ('fitness',       '운동(건강증진)',        'physical_health', 'service',  'local',    0.90),
 ('job_training',  '직업훈련',              'work',            'service',  'local',    1.00),
 ('med_supply',    '소모품·건강지원제품',   'physical_health', 'purchase', 'national', 1.00),
 ('mobility',      '이동 지원',             'mobility',        'service',  'local',    0.30),
 ('counseling',    '마음 상담',             'mental_health',   'service',  'local',    1.00),
 ('rehab',         '재활치료',              'physical_health', 'service',  'local',    1.00),
 ('dev_rehab',     '발달재활',              'physical_health', 'service',  'local',    1.30),
 ('leisure',       '문화·여가',             'leisure',         'service',  'local',    1.00),
 ('lifelong',      '평생교육',              'learning',        'service',  'local',    0.90),
 ('edu_support',   '교육 지원',             'learning',        'service',  'local',    1.00),
 ('housing_goods', '주거용품',              'housing',         'purchase', 'national', 1.00),
 ('daily_goods',   '생활용품',              'daily_living',    'purchase', 'national', 0.90);

INSERT INTO benefit_types (benefit_code, label, max_ratio, unit_name, unit_price_krw, source_id) VALUES
 ('activity_support', '장애인 활동지원',                20, '시간', 17270, 'mohw_2026_activity'),
 ('day_activity',     '발달장애인 주간활동',            20, '시간', 17270, 'mohw_2026_dev'),
 ('after_school',     '청소년 발달장애인 방과후활동',   20, '시간', 17270, 'mohw_2026_dev'),
 ('dev_rehab',        '발달재활서비스',                 20, '월',   NULL,  'mohw_2026_dev');

-- 활동지원 2026 구간별 월 한도액(고시). 15구간 1,040,000원.
INSERT INTO benefit_tiers (benefit_code, tier_key, hours, monthly_krw, copay_note, status, valid_year, source_id) VALUES
 ('activity_support', '1',  NULL, 8293000, '본인부담 상한 월 216,200원', 'confirmed', 2026, 'mohw_2026_activity'),
 ('activity_support', '2',  NULL, 7774000, '본인부담 상한 월 216,200원', 'confirmed', 2026, 'mohw_2026_activity'),
 ('activity_support', '3',  NULL, 7257000, '본인부담 상한 월 216,200원', 'confirmed', 2026, 'mohw_2026_activity'),
 ('activity_support', '4',  NULL, 6739000, '본인부담 상한 월 216,200원', 'confirmed', 2026, 'mohw_2026_activity'),
 ('activity_support', '5',  NULL, 6221000, '본인부담 상한 월 216,200원', 'confirmed', 2026, 'mohw_2026_activity'),
 ('activity_support', '6',  NULL, 5703000, '본인부담 상한 월 216,200원', 'confirmed', 2026, 'mohw_2026_activity'),
 ('activity_support', '7',  NULL, 5181000, '본인부담 상한 월 216,200원', 'confirmed', 2026, 'mohw_2026_activity'),
 ('activity_support', '8',  NULL, 4665000, '본인부담 상한 월 216,200원', 'confirmed', 2026, 'mohw_2026_activity'),
 ('activity_support', '9',  NULL, 4148000, '본인부담 상한 월 216,200원', 'confirmed', 2026, 'mohw_2026_activity'),
 ('activity_support', '10', NULL, 3629000, '본인부담 상한 월 216,200원', 'confirmed', 2026, 'mohw_2026_activity'),
 ('activity_support', '11', NULL, 3112000, '본인부담 상한 월 216,200원', 'confirmed', 2026, 'mohw_2026_activity'),
 ('activity_support', '12', NULL, 2593000, '본인부담 상한 월 216,200원', 'confirmed', 2026, 'mohw_2026_activity'),
 ('activity_support', '13', NULL, 2076000, '본인부담 상한 월 216,200원', 'confirmed', 2026, 'mohw_2026_activity'),
 ('activity_support', '14', NULL, 1558000, '본인부담 상한 월 216,200원', 'confirmed', 2026, 'mohw_2026_activity'),
 ('activity_support', '15', NULL, 1040000, '본인부담 상한 월 216,200원', 'confirmed', 2026, 'mohw_2026_activity'),
 ('day_activity',     'basic',    132, 2279640, '단가는 그룹 규모별 차등', 'estimated', 2026, 'mohw_2026_dev'),
 ('day_activity',     'extended', 176, 3039520, '확장형은 활동지원 22시간이 빠진 한도액 기준', 'estimated', 2026, 'mohw_2026_dev'),
 ('after_school',     'default',   66, 1139820, '본인부담 없음', 'estimated', 2026, 'mohw_2026_dev'),
 ('dev_rehab',        'da',      NULL,  260000, '총 구매력 월 26만 원. 전환 기준이 지원액인지 총 구매력인지 확인 필요', 'confirmed', 2026, 'mohw_2026_dev'),
 ('dev_rehab',        'ga',      NULL,  240000, '총 구매력 월 26만 원', 'confirmed', 2026, 'mohw_2026_dev'),
 ('dev_rehab',        'na',      NULL,  220000, '총 구매력 월 26만 원', 'confirmed', 2026, 'mohw_2026_dev'),
 ('dev_rehab',        'ra',      NULL,  200000, '총 구매력 월 26만 원', 'confirmed', 2026, 'mohw_2026_dev'),
 ('dev_rehab',        'ma',      NULL,  180000, '총 구매력 월 26만 원', 'confirmed', 2026, 'mohw_2026_dev'),
 ('activity_support', 'default', NULL,   420000, '구간을 모를 때 쓰는 1인 월평균(복지부 보도자료)', 'estimated', 2026, 'mohw_2026_activity');
