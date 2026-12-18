-- Plan-Able 참조 데이터 (MySQL 8.4)
-- 서버는 무상태: 이용자 입력(PlanInput)은 저장하지 않는다.
-- 아래는 공공데이터·규칙·서식 참조 테이블과 동의 기반 익명 로그뿐이며
-- 이름·주민번호·연락처·주소 컬럼은 없다.

CREATE TABLE sources (
  source_id      VARCHAR(40)  NOT NULL COMMENT '출처 ID',
  dataset_id     VARCHAR(40)  NULL     COMMENT '공공데이터포털 등 데이터셋 번호',
  title          VARCHAR(200) NOT NULL COMMENT '자료 이름',
  provider_org   VARCHAR(100) NULL     COMMENT '제공기관',
  url            VARCHAR(500) NULL     COMMENT '원문 URL',
  license        VARCHAR(50)  NULL     COMMENT '이용조건(공공누리 유형 등)',
  load_method    VARCHAR(20)  NOT NULL COMMENT 'batch(적재) / realtime(실시간 호출)',
  refresh_cycle  VARCHAR(30)  NULL     COMMENT '갱신 주기',
  collected_at   DATE         NULL     COMMENT '수집·확인일',
  PRIMARY KEY (source_id)
) COMMENT '출처';

CREATE TABLE regions (
  sigungu_code   CHAR(5)      NOT NULL COMMENT '시군구 코드(행정표준 5자리)',
  sido           VARCHAR(20)  NOT NULL COMMENT '시도',
  sigungu        VARCHAR(30)  NOT NULL COMMENT '시군구',
  centroid_lat   DECIMAL(9,6) NULL     COMMENT '시군구 가운데 점 위도',
  centroid_lng   DECIMAL(9,6) NULL     COMMENT '시군구 가운데 점 경도',
  is_pilot       BOOLEAN      NOT NULL DEFAULT FALSE COMMENT '개인예산제 시범지역',
  program_level  BOOLEAN      NOT NULL DEFAULT FALSE COMMENT '프로그램 단위 자료 보유(청주)',
  PRIMARY KEY (sigungu_code),
  UNIQUE KEY uq_regions_name (sido, sigungu)
) COMMENT '지역';

CREATE TABLE benefit_types (
  benefit_code     VARCHAR(30) NOT NULL COMMENT 'activity_support / day_activity / after_school / dev_rehab',
  label            VARCHAR(50) NOT NULL COMMENT '바우처 이름',
  max_ratio        TINYINT     NOT NULL DEFAULT 20 COMMENT '전환 최대 비율(%)',
  unit_name        VARCHAR(10) NOT NULL COMMENT '시간·회 등 단위',
  unit_price_krw   INT         NULL     COMMENT '단위당 단가(활동지원 시간당 17270)',
  source_id        VARCHAR(40) NULL     COMMENT '출처',
  PRIMARY KEY (benefit_code),
  FOREIGN KEY (source_id) REFERENCES sources (source_id)
) COMMENT '전환 대상 바우처(4종)';

CREATE TABLE benefit_tiers (
  tier_id          INT          NOT NULL AUTO_INCREMENT COMMENT '구간 ID',
  benefit_code     VARCHAR(30)  NOT NULL COMMENT '바우처',
  tier_key         VARCHAR(10)  NOT NULL COMMENT '활동지원 1~15 / 주간활동 basic·extended / 발달재활 da~ma / 방과후 default',
  hours            SMALLINT     NULL     COMMENT '월 시간(시간 단위 바우처만)',
  monthly_krw      INT          NOT NULL COMMENT '월 급여액(발달재활은 바우처 지원액)',
  copay_note       VARCHAR(200) NULL     COMMENT '본인부담금 메모(확인 필요)',
  status           VARCHAR(10)  NOT NULL DEFAULT 'confirmed' COMMENT 'confirmed / estimated / unknown',
  valid_year       SMALLINT     NOT NULL COMMENT '적용 연도',
  source_id        VARCHAR(40)  NULL     COMMENT '출처',
  PRIMARY KEY (tier_id),
  UNIQUE KEY uq_benefit_tier (benefit_code, tier_key, valid_year),
  FOREIGN KEY (benefit_code) REFERENCES benefit_types (benefit_code),
  FOREIGN KEY (source_id) REFERENCES sources (source_id)
) COMMENT '바우처 구간별 급여액';

CREATE TABLE domains (
  domain_code    VARCHAR(30) NOT NULL COMMENT 'physical_health 등 8개',
  label          VARCHAR(30) NOT NULL COMMENT '생활 영역 이름',
  icon           VARCHAR(10) NULL     COMMENT '아이콘',
  sort_order     TINYINT     NOT NULL COMMENT '표시 순서',
  engine_axis    TINYINT     NOT NULL COMMENT '엔진 4축 투영 0=돌봄·일상 1=사회참여 2=학습·일 3=이동',
  PRIMARY KEY (domain_code)
) COMMENT '생활 영역';

CREATE TABLE services (
  service_code   VARCHAR(40) NOT NULL COMMENT '품목 코드(15개)',
  label          VARCHAR(50) NOT NULL COMMENT '품목 이름',
  domain_code    VARCHAR(30) NOT NULL COMMENT '생활 영역',
  kind           VARCHAR(10) NOT NULL COMMENT 'service(매달) / purchase(한 번 구매)',
  scope          VARCHAR(10) NOT NULL COMMENT 'local(지역 탐색) / national(전국 공통 안내)',
  eff            DECIMAL(3,2) NOT NULL COMMENT '엔진 효과 배율(팀 가정값, 문헌 검증 안 됨)',
  PRIMARY KEY (service_code),
  FOREIGN KEY (domain_code) REFERENCES domains (domain_code)
) COMMENT '서비스 품목';

CREATE TABLE service_prices (
  price_id       INT          NOT NULL AUTO_INCREMENT COMMENT '가격 ID',
  service_code   VARCHAR(40)  NOT NULL COMMENT '품목',
  unit           VARCHAR(10)  NOT NULL COMMENT '회·월·개',
  amount_krw     INT          NULL     COMMENT '단가',
  range_min_krw  INT          NULL     COMMENT '가격 범위 최소(조달청 등)',
  range_max_krw  INT          NULL     COMMENT '가격 범위 최대',
  price_status   VARCHAR(10)  NOT NULL COMMENT 'confirmed / estimated / inquire / unknown',
  basis_note     VARCHAR(200) NULL     COMMENT '가정 근거(예: 1회 6만 원으로 계산)',
  source_id      VARCHAR(40)  NULL     COMMENT '출처',
  valid_from     DATE         NULL     COMMENT '적용 시작일',
  PRIMARY KEY (price_id),
  FOREIGN KEY (service_code) REFERENCES services (service_code),
  FOREIGN KEY (source_id) REFERENCES sources (source_id)
) COMMENT '품목 단가(엔진 계산용)';

CREATE TABLE forbidden_categories (
  category_code    VARCHAR(30)  NOT NULL COMMENT '쓸 수 없는 지출 8범주 코드',
  label            VARCHAR(50)  NOT NULL COMMENT '범주 이름',
  default_verdict  VARCHAR(12)  NOT NULL COMMENT 'forbidden / conditional(의료비)',
  description      VARCHAR(300) NULL     COMMENT '예시',
  source_id        VARCHAR(40)  NULL     COMMENT '출처(2026 모집 공고)',
  PRIMARY KEY (category_code),
  FOREIGN KEY (source_id) REFERENCES sources (source_id)
) COMMENT '쓸 수 없는 지출 범주';

CREATE TABLE eligibility_rules (
  rule_id          VARCHAR(30)  NOT NULL COMMENT '규칙 ID',
  category_code    VARCHAR(30)  NULL     COMMENT '해당 범주(없으면 허용 규칙)',
  service_code     VARCHAR(40)  NULL     COMMENT '관련 품목',
  match_pattern    VARCHAR(300) NOT NULL COMMENT '낱말·패턴',
  verdict          VARCHAR(12)  NOT NULL COMMENT 'allowed / conditional / forbidden',
  rule_status      VARCHAR(10)  NOT NULL COMMENT 'confirmed / unknown(원문 미확인)',
  message          VARCHAR(300) NOT NULL COMMENT '화면 안내 문구',
  source_id        VARCHAR(40)  NULL     COMMENT '출처',
  PRIMARY KEY (rule_id),
  FOREIGN KEY (category_code) REFERENCES forbidden_categories (category_code),
  FOREIGN KEY (service_code) REFERENCES services (service_code),
  FOREIGN KEY (source_id) REFERENCES sources (source_id)
) COMMENT '하드필터 규칙';

CREATE TABLE resources (
  resource_id      VARCHAR(60)  NOT NULL COMMENT '자원 카드 ID',
  resource_type    VARCHAR(20)  NOT NULL COMMENT 'provider_count / facility / program / course / online_course / job / assistive_device / mobility_center',
  service_code     VARCHAR(40)  NOT NULL COMMENT '품목',
  title            VARCHAR(300) NULL     COMMENT '이름(count_only면 NULL, K-MOOC 긴 제목 대비 300자)',
  display_mode     VARCHAR(12)  NOT NULL COMMENT 'named / count_only',
  provider_count   INT          NULL     COMMENT '곳 수(provider_count)',
  price_status     VARCHAR(10)  NOT NULL COMMENT 'confirmed / estimated / inquire / unknown',
  amount_krw       INT          NULL     COMMENT '금액',
  price_unit       VARCHAR(10)  NULL     COMMENT '회 / 월 / 학기 / 개',
  range_min_krw    INT          NULL     COMMENT '가격 범위 최소',
  range_max_krw    INT          NULL     COMMENT '가격 범위 최대',
  program_status   VARCHAR(10)  NULL     COMMENT 'open / ended / unknown',
  age_min          TINYINT      NULL     COMMENT '최소 나이(보조공학기기 19)',
  age_max          TINYINT      NULL     COMMENT '최대 나이',
  details_json     JSON         NULL     COMMENT '종류별 세부(요금·운영시간·차량 수 등)',
  source_id        VARCHAR(40)  NOT NULL COMMENT '출처',
  fetched_at       DATETIME     NULL     COMMENT '실시간 값 조회 시각',
  PRIMARY KEY (resource_id),
  FOREIGN KEY (service_code) REFERENCES services (service_code),
  FOREIGN KEY (source_id) REFERENCES sources (source_id)
) COMMENT '자원 카드';

CREATE TABLE resource_regions (
  resource_id    VARCHAR(60)  NOT NULL COMMENT '자원 카드',
  sigungu_code   CHAR(5)      NOT NULL COMMENT '안내 대상 시군구',
  scope          VARCHAR(15)  NOT NULL COMMENT 'same_sigungu / same_sido',
  distance_km    DECIMAL(6,1) NULL     COMMENT '시군구 가운데 점 직선거리',
  PRIMARY KEY (resource_id, sigungu_code),
  FOREIGN KEY (resource_id) REFERENCES resources (resource_id),
  FOREIGN KEY (sigungu_code) REFERENCES regions (sigungu_code)
) COMMENT '자원 카드-지역 연결(시도 단위 센터는 여러 시군구에 연결)';

CREATE TABLE quality_ratings (
  rating_id      INT         NOT NULL AUTO_INCREMENT COMMENT '평가 ID',
  sigungu_code   CHAR(5)     NOT NULL COMMENT '시군구',
  service_code   VARCHAR(40) NULL     COMMENT '품목(서비스 종류)',
  grade          VARCHAR(5)  NOT NULL COMMENT '등급',
  rating_year    SMALLINT    NOT NULL COMMENT '평가 연도(2023~2025만)',
  provider_count INT         NOT NULL COMMENT '그 등급을 받은 기관 수',
  source_id      VARCHAR(40) NOT NULL COMMENT '출처',
  PRIMARY KEY (rating_id),
  FOREIGN KEY (sigungu_code) REFERENCES regions (sigungu_code),
  FOREIGN KEY (service_code) REFERENCES services (service_code),
  FOREIGN KEY (source_id) REFERENCES sources (source_id)
) COMMENT '제공기관 품질평가 집계(기관 이름이 없어 시군구·품목별 곳 수로 보관)';

CREATE TABLE other_programs (
  program_id     VARCHAR(40)  NOT NULL COMMENT '제도 ID',
  name           VARCHAR(200) NOT NULL COMMENT '제도 이름',
  level          VARCHAR(10)  NOT NULL COMMENT 'central / sido / sigungu',
  target         VARCHAR(500) NULL     COMMENT '지원 대상',
  how_to_apply   VARCHAR(500) NULL     COMMENT '신청 방법',
  target_disability_types VARCHAR(200) NULL COMMENT '대상 장애유형 코드(쉼표 구분, 없으면 전체)',
  age_min        TINYINT      NULL     COMMENT '최소 나이',
  age_max        TINYINT      NULL     COMMENT '최대 나이',
  source_id      VARCHAR(40)  NOT NULL COMMENT '출처(복지로)',
  PRIMARY KEY (program_id),
  FOREIGN KEY (source_id) REFERENCES sources (source_id)
) COMMENT '먼저 알아볼 제도';

CREATE TABLE program_service_links (
  program_id     VARCHAR(40)  NOT NULL COMMENT '제도',
  service_code   VARCHAR(40)  NOT NULL COMMENT '품목',
  match_method   VARCHAR(10)  NOT NULL COMMENT 'reviewed(검토 390건) / auto(정확도 약 30%)',
  relation       VARCHAR(16)  NOT NULL DEFAULT 'first' COMMENT 'first / cannot_combine / check',
  why            VARCHAR(300) NULL     COMMENT '화면 안내 문구',
  PRIMARY KEY (program_id, service_code),
  FOREIGN KEY (program_id) REFERENCES other_programs (program_id),
  FOREIGN KEY (service_code) REFERENCES services (service_code)
) COMMENT '제도-품목 연결';

CREATE TABLE program_regions (
  program_id     VARCHAR(40) NOT NULL COMMENT '제도',
  sigungu_code   CHAR(5)     NOT NULL COMMENT '시행 시군구',
  PRIMARY KEY (program_id, sigungu_code),
  FOREIGN KEY (program_id) REFERENCES other_programs (program_id),
  FOREIGN KEY (sigungu_code) REFERENCES regions (sigungu_code)
) COMMENT '제도-지역 연결(지자체 제도만)';

CREATE TABLE glossary_terms (
  term             VARCHAR(50)  NOT NULL COMMENT '용어',
  plain_text       VARCHAR(300) NOT NULL COMMENT '쉬운 설명',
  sign_video_url   VARCHAR(500) NULL     COMMENT '수어 영상 링크',
  source_id        VARCHAR(40)  NULL     COMMENT '출처(국립국어원)',
  PRIMARY KEY (term),
  FOREIGN KEY (source_id) REFERENCES sources (source_id)
) COMMENT '용어·수어';

CREATE TABLE report_forms (
  form_version   VARCHAR(20)  NOT NULL COMMENT '2023-mock / 2026-official',
  title          VARCHAR(100) NOT NULL COMMENT '서식 이름',
  sections_json  JSON         NOT NULL COMMENT '섹션·필드 정의',
  is_active      BOOLEAN      NOT NULL DEFAULT FALSE COMMENT '현재 사용 서식',
  source_id      VARCHAR(40)  NULL     COMMENT '출처',
  PRIMARY KEY (form_version),
  FOREIGN KEY (source_id) REFERENCES sources (source_id)
) COMMENT '이용계획서 서식';

CREATE TABLE usage_logs (
  log_id           BIGINT      NOT NULL AUTO_INCREMENT COMMENT '로그 ID',
  created_at       DATETIME    NOT NULL COMMENT '시각',
  endpoint         VARCHAR(50) NOT NULL COMMENT '호출 API',
  step             VARCHAR(20) NULL     COMMENT '화면 단계',
  engine_version   VARCHAR(20) NOT NULL COMMENT '엔진 버전',
  data_version     VARCHAR(20) NOT NULL COMMENT '데이터 버전',
  input_hash       CHAR(71)    NULL     COMMENT '입력 해시(원문 저장 안 함)',
  llm_used         BOOLEAN     NOT NULL COMMENT 'AI 사용 여부',
  elapsed_ms       INT         NOT NULL COMMENT '응답 시간',
  result_status    VARCHAR(10) NULL     COMMENT 'ok / hold / error',
  PRIMARY KEY (log_id)
) COMMENT '익명 사용 로그(동의 시에만, 개인정보 없음)';
