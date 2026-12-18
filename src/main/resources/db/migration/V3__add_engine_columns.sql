-- 엔진 Item 은 price·eff·mob·cap 넷을 쓴다. services 에는 eff 만 있어 mob·cap 을 더한다.
ALTER TABLE services
  ADD COLUMN mob DECIMAL(3,2) NOT NULL DEFAULT 0.00 COMMENT '엔진 이동 효과 배율(팀 가정값)' AFTER eff,
  ADD COLUMN cap SMALLINT     NOT NULL DEFAULT 1    COMMENT '6개월 최대 수량' AFTER mob;

-- 시군구 코드가 행정표준코드와 다른 곳(광주·전남 등)을 표시한다.
-- 시군구 코드는 행정표준코드가 아니므로 주석을 바로잡는다(타입·제약은 그대로).
ALTER TABLE regions
  ADD COLUMN code_status VARCHAR(10) NOT NULL DEFAULT 'confirmed' COMMENT 'confirmed / review(코드 확인 필요)' AFTER program_level,
  MODIFY COLUMN sigungu_code CHAR(5) NOT NULL COMMENT '우리 내부 키. 행정표준코드 아님';
