"""V7__notice_2025_226.sql 생성기.

보건복지부고시 제2025-226호 본문(pdftotext -layout 결과)에서 값을 읽어 SQL 을 만든다. 손으로 옮겨 적지 않는다.
원문 파일은 레포 밖에 있다(레포에 넣지 않는다).

사용:
  python3 -I scripts/gen_v7_notice.py <고시_제2025-226호 폴더> \
      > src/main/resources/db/migration/V7__notice_2025_226.sql
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
NOTICE_URL = "https://www.law.go.kr/LSW/flDownload.do?flSeq=160856475"


def q(v):
    if v is None:
        return "NULL"
    if isinstance(v, int):
        return str(v)
    return "'" + str(v).replace("\\", "\\\\").replace("'", "''") + "'"


def won(s):
    return int(s.replace(",", ""))


def v2_activity_tiers():
    v2 = (ROOT / "src/main/resources/db/migration/V2__seed_reference.sql").read_text(encoding="utf-8")
    return {int(k): int(v) for k, v in re.findall(r"\('activity_support',\s*'(\d+)',\s*NULL,\s*(\d+),", v2)}


def main(folder):
    folder = Path(folder)
    text = (folder / "본문_추출.txt").read_text(encoding="utf-8")
    collected = re.search(r"내려받은 날:\s*(\d{4}-\d{2}-\d{2})", (folder / "출처.txt").read_text(encoding="utf-8")).group(1)

    # 제2장 제2호 가목: 활동지원급여 구간 | 주간활동 기본형(차감 없음) | 주간활동 확장형(일부 차감)
    pairs = {int(t): (won(a), won(b)) for t, a, b in re.findall(r"(\d+)구간\s+([\d,]+)원\s+([\d,]+)원", text)}
    assert sorted(pairs) == list(range(1, 16)), sorted(pairs)
    v2 = v2_activity_tiers()
    assert len(v2) == 15
    for t, (basic, _) in pairs.items():
        assert basic == v2[t], f"{t}구간 기본형 {basic} ≠ V2 {v2[t]}"
    deductions = {basic - ext for basic, ext in pairs.values()}
    assert len(deductions) == 1, deductions  # 확장형은 구간마다 같은 정액을 뺀 값(원문 그대로 쓰고, 이 값은 검산용)

    # 제2장 제1호 나목: 종합점수(참고용). 문서에 나온 순서대로 1~15구간이며 위아래가 이어지는지 검사한다.
    head = text[text.index("활동지원급여 구간                      종합점수"):text.index("다. 특별지원급여")]
    scores = re.findall(r"(\d+)점 이상(?:\s*~\s*(\d+)점\s*미만)?", head)
    assert len(scores) == 15, scores
    for i in range(1, 15):
        assert scores[i][1] and int(scores[i][1]) == int(scores[i - 1][0]), (i, scores)
    score_text = {i + 1: (f"{lo}점 이상" + (f" ~ {hi}점 미만" if hi else "")) for i, (lo, hi) in enumerate(scores)}

    # 제2장 제3호 다목: 가족인 활동지원사 감산율
    family = re.search(r"가족인 활동지원사가.*?월\s*\n?.*?한도액을\s*(\d+)%\s*감산", text, re.S)
    family_pct = int(re.search(r"한도액을\s*(\d+)%\s*감산한다\.\s*다만", text).group(1))
    assert family and family_pct == int(family.group(1))

    # 제2장 제4호 · 제3호 바목: 문구가 원문에 있는지만 확인(안내 글의 근거)
    assert "본인부담금을 면제한다" in text and "제33조제3항" in text
    assert "넘겨 사용하거나, 다음 달에서 일부 당겨 사용할 수 있으며" in text

    out = [
        "-- 자동 생성 파일: scripts/gen_v7_notice.py 로 만든다. 손으로 고치지 말 것.",
        "-- 원본(레포 밖): 고시_제2025-226호/본문_추출.txt (보건복지부고시 제2025-226호, 국가법령정보센터 PDF 의 텍스트)",
        "",
        "-- 1. 출처",
        "INSERT INTO sources (source_id, dataset_id, title, provider_org, url, license, load_method, refresh_cycle, collected_at) VALUES",
        f" ('notice_2025_226_2_2_ga', NULL, '고시 제2025-226호 제2장 제2호 가목', '보건복지부', {q(NOTICE_URL)}, NULL, 'batch', NULL, {q(collected)}),",
        f" ('notice_2025_226_2_3_da', NULL, '고시 제2025-226호 제2장 제3호 다목', '보건복지부', {q(NOTICE_URL)}, NULL, 'batch', NULL, {q(collected)}),",
        f" ('notice_2025_226_2_1_na', NULL, '고시 제2025-226호 제2장 제1호 나목(종합점수, 참고용)', '보건복지부', {q(NOTICE_URL)}, NULL, 'batch', NULL, {q(collected)}),",
        " ('press_avg_budget_420k', NULL, '언론 보도 2건(데일리메디 2024-12-08, 경북매일 2026-02-18). 복지부 보도자료 원문 미확인', NULL, NULL, NULL, 'batch', NULL, NULL);",
        "",
        "-- 2. 열 추가",
        "ALTER TABLE benefit_tiers",
        "  ADD COLUMN monthly_krw_extended INT NULL COMMENT '주간활동 확장형 이용자의 조정된 월 한도액(고시 제2장 제2호 가목)' AFTER monthly_krw,",
        "  ADD COLUMN extended_source_id VARCHAR(40) NULL COMMENT '확장형 금액 출처' AFTER monthly_krw_extended,",
        "  ADD COLUMN hours_status VARCHAR(10) NULL COMMENT 'hours 의 상태: calculated(금액÷단가로 계산) / estimated' AFTER hours,",
        "  ADD COLUMN score_range VARCHAR(40) NULL COMMENT '종합점수 범위(참고용. 구간 역산에 쓰지 않는다)' AFTER tier_key,",
        "  ADD CONSTRAINT fk_benefit_tiers_extended_source FOREIGN KEY (extended_source_id) REFERENCES sources (source_id);",
        "",
        "ALTER TABLE benefit_types",
        "  ADD COLUMN family_reduction_pct TINYINT NULL COMMENT '가족인 활동지원사가 제공할 때 월 한도액 감산율(%)' AFTER unit_price_note,",
        "  ADD COLUMN family_reduction_source_id VARCHAR(40) NULL COMMENT '감산율 출처' AFTER family_reduction_pct,",
        "  ADD CONSTRAINT fk_benefit_types_family_source FOREIGN KEY (family_reduction_source_id) REFERENCES sources (source_id);",
        "",
        "-- 3. 확장형 월 한도액(원문 값) · 종합점수(참고용)",
    ]
    for t in range(1, 16):
        out.append(f"UPDATE benefit_tiers SET monthly_krw_extended = {pairs[t][1]}, extended_source_id = 'notice_2025_226_2_2_ga', "
                   f"score_range = {q(score_text[t])} WHERE benefit_code = 'activity_support' AND tier_key = '{t}' AND valid_year = 2026;")
    out += [
        "",
        "-- 4. 구간별 시간: 고시에 없는 값. 월 한도액 ÷ 시간당 단가로 계산한 값이라 calculated 로 둔다.",
        "UPDATE benefit_tiers t JOIN benefit_types b ON b.benefit_code = t.benefit_code",
        "   SET t.hours = ROUND(t.monthly_krw / b.unit_price_krw), t.hours_status = 'calculated'",
        " WHERE t.benefit_code = 'activity_support' AND t.tier_key REGEXP '^[0-9]+$' AND b.unit_price_krw IS NOT NULL;",
        "UPDATE benefit_tiers SET hours_status = status WHERE hours IS NOT NULL AND hours_status IS NULL;",
        "",
        "-- 5. 가족인 활동지원사 감산(제2장 제3호 다목). 주간활동 이용자는 조정된 한도액에 적용한다.",
        f"UPDATE benefit_types SET family_reduction_pct = {family_pct}, family_reduction_source_id = 'notice_2025_226_2_3_da'",
        " WHERE benefit_code = 'activity_support';",
        "",
        "-- 6. 42만 원은 월 급여액이 아니라 20%를 옮겼을 때 1인 월평균 개인예산액으로 알려진 예시 값이다(원문 미확인).",
        "UPDATE benefit_tiers SET source_id = 'press_avg_budget_420k', status = 'estimated',",
        "       copay_note = '구간을 확인해 주세요. 20%를 옮겼을 때 1인 월평균 개인예산액으로 알려진 예시 값이에요(월 급여액 아님)'",
        " WHERE benefit_code = 'activity_support' AND tier_key = 'default';",
        "",
        "-- 7. 주간활동 확장형 안내 글: 22시간 환산 근거를 지우고 고시 근거로. 본인부담금 면제 범위를 좁힌다(제2장 제4호).",
        "UPDATE benefit_tiers SET copay_note = '확장형이면 활동지원 월 한도액을 고시 제2장 제2호 가목 확장형 값으로 조정. "
        "본인부담금 면제는 법 제33조제3항 해당자가 이 조정을 받은 경우에만(제2장 제4호)'",
        " WHERE benefit_code = 'day_activity' AND tier_key = 'extended';",
        "",
        "-- 8. 자료 고침: 생활용품·소모품은 매달 드는 비용이다(단가 단위 '월'). 한 번 사는 물품이 아니다.",
        "UPDATE services SET kind = 'service' WHERE service_code IN ('daily_goods', 'med_supply');",
    ]
    print("\n".join(out))
    print(f"tiers=15 deduction={deductions.pop():,} family_pct={family_pct} collected={collected}", file=sys.stderr)


if __name__ == "__main__":
    main(sys.argv[1])
