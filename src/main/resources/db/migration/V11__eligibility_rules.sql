UPDATE sources
SET url = 'https://www.koddi.or.kr/bbs/notice01_view.jsp?brdNum=7428075'
WHERE source_id = 'koddi_2026_notice' AND url IS NULL;

INSERT INTO sources (source_id, title, provider_org, url, load_method, collected_at) VALUES
 ('budget_2026_leaflet', '2026 장애인 개인예산제 시범사업 참여자 모집 안내지', '한국장애인개발원', 'https://www.daedeok.go.kr/board/binary/DPT_000011/2109590.pdf', 'batch', '2026-12-19'),
 ('budget_2026_press_jan', '2026 장애인 개인예산제 시범사업 보도참고자료', '보건복지부', 'https://www.korea.kr/briefing/pressReleaseView.do?newsId=156739761', 'batch', '2026-12-19');

INSERT INTO forbidden_categories (category_code, label, default_verdict, description, source_id) VALUES
 ('ILLEGAL', '위법 관련 지출', 'forbidden', '법에 어긋나는 재화, 서비스, 활동', 'budget_2026_leaflet'),
 ('LIVING_COST', '일반 생활비', 'forbidden', '일반 식비나 공과금 같은 생활비', 'budget_2026_leaflet'),
 ('FAMILY_SERVICE', '가족 제공 서비스', 'forbidden', '가족이 직접 제공하는 돌봄 등', 'budget_2026_leaflet'),
 ('SAVING_DEBT', '저축·투자·부채', 'forbidden', '저축, 금융상품 구입, 채무 상환 등', 'budget_2026_leaflet'),
 ('MEDICAL', '의료비', 'conditional', '필요가 인정되는 예외가 있는 의료비', 'budget_2026_leaflet'),
 ('LEGAL_LIMIT', '법령·지침상 제한', 'forbidden', '법령이나 지침에서 지원을 제한하는 비용', 'budget_2026_leaflet'),
 ('OUTSIDE_PLAN', '이용계획 밖 지출', 'forbidden', '이용계획에 반영되지 않은 서비스', 'budget_2026_leaflet'),
 ('UNRELATED', '장애와 무관한 지출', 'forbidden', '참여자의 장애와 관계없는 지출', 'budget_2026_leaflet');

-- |는 띄어쓰기 차이를 허용하는 낱말 구분자다. @로 시작하는 값은 요청의 확인 항목과 대조한다.
-- 'unknown'은 안내할 확인 사항이며 확정 판정의 근거로 사용하지 않는다.
INSERT INTO eligibility_rules (rule_id, category_code, service_code, match_pattern, verdict, rule_status, message, source_id) VALUES
 ('illegal_expense', 'ILLEGAL', NULL, '도박|카지노|성매매|무자격안마|안마사자격이없는사람에게안마', 'forbidden', 'confirmed', '법에 어긋나는 용도에는 개인예산을 쓰기 어려워요.', 'budget_2026_leaflet'),
 ('living_cost', 'LIVING_COST', NULL, '생활비|식비|장보기|장보는비용|장보는|월세', 'forbidden', 'confirmed', '일반 생활비는 제한돼요. 장애 관련 별도 필요가 있다면 담당자에게 확인해 주세요.', 'budget_2026_leaflet'),
 ('tax_and_utilities', 'LIVING_COST', NULL, '세금|공과금|전기요금|수도요금|가스요금', 'forbidden', 'confirmed', '세금이나 공과금은 지원이 제한되는 지출이에요.', 'budget_2026_press_jan'),
 ('family_service', 'FAMILY_SERVICE', NULL, '@family|가족돌봄비|가족돌봄비용|가족제공서비스', 'forbidden', 'confirmed', '가족이 직접 제공하는 서비스 비용은 지원이 제한돼요.', 'budget_2026_leaflet'),
 ('saving_debt', 'SAVING_DEBT', NULL, '저축|적금|주식투자|주식에투자|상품권|부채상환|빚|대출상환', 'forbidden', 'confirmed', '저축, 투자와 부채 상환에 쓰는 돈은 지원이 제한돼요.', 'budget_2026_leaflet'),
 ('medical_exception', 'MEDICAL', NULL, '의료비|병원비|약값|진료비|수술비|입원비|물리치료|치료비', 'conditional', 'confirmed', '의료비는 예외적으로 필요가 인정되는지 먼저 확인해 주세요.', 'budget_2026_leaflet'),
 ('legal_copay', 'LEGAL_LIMIT', NULL, '건강보험본인부담금|건강보험료', 'forbidden', 'confirmed', '건강보험 본인부담금 등 제한된 비용은 지원이 어려워요.', 'budget_2026_leaflet'),
 ('outside_plan', 'OUTSIDE_PLAN', NULL, '@outside_plan|계획에없는|계획에없던|계획에는없었|계획변경합의가나기전에', 'forbidden', 'confirmed', '이용계획에 없는 지출은 이용하기 전에 계획 변경 가능 여부를 확인해 주세요.', 'budget_2026_leaflet'),
 ('unrelated', 'UNRELATED', NULL, '@unrelated|장애와무관|장애와관련없는', 'forbidden', 'confirmed', '장애와 관계없는 지출은 지원이 제한돼요.', 'budget_2026_leaflet'),
 ('restricted_purchase', 'LEGAL_LIMIT', NULL, '주류|담배|복권|술|소주|맥주|로또', 'forbidden', 'confirmed', '술, 담배, 복권을 사는 데 개인예산을 쓰기 어려워요.', 'budget_2026_press_jan'),
 ('asset_review', NULL, NULL, '노트북|컴퓨터|가구|가전|태블릿|세탁기|건조기|냉장고|침대|소파|청소기|공기청정기|제습기|책상|도어락', 'conditional', 'unknown', '오래 쓰는 물건은 장애와 이용 목표에 따라 판단이 달라질 수 있어요. 담당자에게 확인해 주세요.', 'budget_2026_leaflet'),
 ('living_cost_exception', 'LIVING_COST', NULL, '유동식|맞춤의류|맞춤제작옷|특수제작한옷', 'conditional', 'unknown', '장애 때문에 필요한 생활 물품인지, 해당 사업에서 인정할 수 있는지 확인해 주세요.', 'budget_2026_leaflet'),
 ('allowed_accessible_home', NULL, 'home_mod', '높낮이조절세면대|높낮이를조절할수있는세면대|높낮이조절싱크대|높낮이를조절할수있는싱크대', 'allowed', 'confirmed', '안내지에 장애와 관련된 높낮이 조절 세면대·싱크대 설치 사례가 있어요.', 'budget_2026_leaflet'),
 ('allowed_personal_training', NULL, 'fitness', '헬스장개인운동지도|헬스장에서개인운동지도', 'allowed', 'confirmed', '안내지에 헬스장에서 개인 운동지도를 이용한 사례가 있어요.', 'budget_2026_leaflet');
