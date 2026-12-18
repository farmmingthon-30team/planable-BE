"""V4__load_reference_data.sql 생성기.

손으로 옮겨 적지 않기 위해 전달 자료(CSV·JSON)를 읽어 SQL 을 만든다.
사용: python3 -I scripts/gen_v4_reference.py <백엔드_전달 폴더> > src/main/resources/db/migration/V4__load_reference_data.sql
"""
import csv
import json
import re
import sys
from pathlib import Path

SRC_SGIS = "sgis_sigungu_centroid"
SRC_SURVEY = "survey2023_t6_5_25"

STATUS_BY_BASIS = {"공식(고시)": "confirmed", "가정": "estimated", "조사(실태조사)": "estimated"}
SOURCE_BY_BASIS = {"공식(고시)": "mohw_2026_activity", "가정": "team_assumption", "조사(실태조사)": SRC_SURVEY}


def q(v):
    if v is None:
        return "NULL"
    return "'" + str(v).replace("\\", "\\\\").replace("'", "''") + "'"


def read_csv(path):
    with open(path, encoding="utf-8-sig", newline="") as f:
        return list(csv.DictReader(f))


def unit_from_name(name, kind):
    """품목 이름의 괄호·끝말에서 단위를 정한다. 못 정하면 kind 로 대신하고 표시한다."""
    paren = " ".join(re.findall(r"\(([^)]*)\)", name))
    m = re.search(r"(\d+)\s*시간", paren)
    if m:
        return f"{m.group(1)}시간", False
    if re.search(r"(^|[,\s])월($|[,\s])", paren):
        return "월", False
    if re.search(r"(^|[,\s])회($|[,\s])", paren) or name.endswith("회기"):
        return "회", False
    if re.search(r"\d+\s*점", paren):
        return "점", False
    return ("개" if kind == "purchase" else "회"), True


def main(base):
    base = Path(base)
    regions = read_csv(base / "1_데이터/_regions_코드_초안.csv")
    review = read_csv(base / "적재용/regions_review_23.csv")
    services = json.loads((base / "적재용/services.json").read_text(encoding="utf-8"))
    prices = read_csv(base / "2_규칙_단가_설정/Plan-Able_품목단가_출처.csv")

    # ---- 검사: 조건이 어긋나면 SQL 을 만들지 않는다 ----
    codes = [r["sigungu_code"] for r in regions]
    assert len(regions) == 229, len(regions)
    assert len(set(codes)) == 229, "시군구 코드 중복"
    assert all(re.fullmatch(r"\d{5}", c) for c in codes)
    by_code = {r["sigungu_code"]: r for r in regions}
    assert len(review) == 23
    for r in review:
        assert by_code[r["sigungu_code"]]["sigungu"] == r["sigungu"], r
    review_codes = {r["sigungu_code"] for r in review} | {r["sigungu_code"] for r in regions if r["sido"] == "광주"}
    assert len(review_codes) == 28, len(review_codes)
    assert sum(int(r["is_pilot"]) for r in regions) == 33
    assert len(services) == 15 and len(prices) == 15
    assert {s["id"] for s in services} == {p["품목 id"] for p in prices}

    out = []
    w = out.append
    w("-- 자동 생성 파일: scripts/gen_v4_reference.py 로 만든다. 손으로 고치지 말 것.")
    w("-- 원본: 백엔드_전달/1_데이터/_regions_코드_초안.csv, 적재용/regions_review_23.csv,")
    w("--       적재용/services.json, 2_규칙_단가_설정/Plan-Able_품목단가_출처.csv")
    w("")
    w("-- 1. 출처 2건")
    w("INSERT INTO sources (source_id, dataset_id, title, provider_org, url, license, load_method, refresh_cycle, collected_at) VALUES")
    w(f" ({q(SRC_SGIS)}, NULL, '통계청 SGIS 행정동 경계 가공(시군구 가운데 점)', '통계청', NULL, '공공누리 제1유형', 'batch', NULL, NULL),")
    w(f" ({q(SRC_SURVEY)}, NULL, '2023 장애인실태조사 336쪽 표 6-5-25', '한국보건사회연구원', "
      "'https://www.kihasa.re.kr/publish/report/policy/view?seq=66419', NULL, 'batch', NULL, NULL);")
    w("")
    w(f"-- 2. 지역 {len(regions)}곳 (code_status=review {len(review_codes)}곳: 검토 23곳 + 광주 5곳)")
    w("-- 시군구 코드는 내부 키이며 행정표준코드가 아니다(광주·전남이 12로 시작). 고치지 않고 그대로 넣는다.")
    w("INSERT INTO regions (sigungu_code, sido, sigungu, centroid_lat, centroid_lng, is_pilot, program_level, code_status) VALUES")
    rows = []
    for r in regions:
        lat = r["centroid_lat"] or None
        lng = r["centroid_lng"] or None
        status = "review" if r["sigungu_code"] in review_codes else "confirmed"
        rows.append(
            f" ({q(r['sigungu_code'])}, {q(r['sido'])}, {q(r['sigungu'])}, "
            f"{lat if lat else 'NULL'}, {lng if lng else 'NULL'}, "
            f"{'TRUE' if r['is_pilot'] == '1' else 'FALSE'}, {'TRUE' if r['program_level'] == '1' else 'FALSE'}, {q(status)})"
        )
    w(",\n".join(rows) + ";")
    w("")
    w("-- 3. 품목 mob·cap (eff 는 V2 값 그대로 둔다)")
    for s in services:
        w(f"UPDATE services SET mob = {float(s['mob']):.2f}, cap = {int(s['cap'])} WHERE service_code = {q(s['id'])};")
    w("")
    w("-- 4. 품목 단가 15행")
    w("INSERT INTO service_prices (service_code, unit, amount_krw, range_min_krw, range_max_krw, price_status, basis_note, source_id, valid_from) VALUES")
    kind_by_id = {}
    # services.json 에는 kind 가 없으므로 V2 의 kind 를 이름 대신 쓸 수 없다. purchase 여부는 V2 와 같은 목록으로 판단한다.
    v2 = (Path(__file__).resolve().parent.parent / "src/main/resources/db/migration/V2__seed_reference.sql").read_text(encoding="utf-8")
    for m in re.finditer(r"\('([a-z_]+)',\s*'[^']*',\s*'[a-z_]+',\s*'(service|purchase)'", v2):
        kind_by_id[m.group(1)] = m.group(2)
    assert len(kind_by_id) == 15, kind_by_id
    rows = []
    guessed = []
    for p in prices:
        sid = p["품목 id"]
        basis = p["근거 구분"]
        unit, guess = unit_from_name(p["품목"], kind_by_id[sid])
        if guess:
            guessed.append(f"{sid}={unit}")
        note = p["근거 설명"].strip()[:200]
        rows.append(
            f" ({q(sid)}, {q(unit)}, {int(p['계산 단가(원)'])}, NULL, NULL, "
            f"{q(STATUS_BY_BASIS[basis])}, {q(note)}, {q(SOURCE_BY_BASIS[basis])}, NULL)"
        )
    if guessed:
        w("-- 이름에 단위가 없어 kind 로 정한 품목(확인 필요): " + ", ".join(guessed))
    w(",\n".join(rows) + ";")
    print("\n".join(out))


if __name__ == "__main__":
    main(sys.argv[1])
