"""V6__load_resources.sql 생성기.

손으로 옮겨 적지 않기 위해 전달 자료(CSV)를 읽어 SQL 을 만든다. V4 와 같은 방식이다.
원자료 CSV 는 레포에 넣지 않는다.

사용:
  python3 -I scripts/gen_v6_resources.py <백엔드_전달 폴더> \
      > src/main/resources/db/migration/V6__load_resources.sql
  (집계는 stderr 로 나온다)

대응 규칙은 파일 아래 각 load_* 함수의 docstring 에 적었다.
"""
import ast
import csv
import hashlib
import json
import re
import sys
from collections import Counter, defaultdict
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
CHUNK = 400


def q(v):
    if v is None:
        return "NULL"
    if isinstance(v, bool):
        return "TRUE" if v else "FALSE"
    if isinstance(v, int):
        return str(v)
    return "'" + str(v).replace("\\", "\\\\").replace("'", "''") + "'"


def read_csv(path):
    with open(path, encoding="utf-8-sig", newline="") as f:
        return list(csv.DictReader(f))


def h(*parts, n=16):
    return hashlib.sha1("\x1f".join(parts).encode("utf-8")).hexdigest()[:n]


def jdump(d):
    return json.dumps({k: v for k, v in d.items() if v not in (None, "")}, ensure_ascii=False, sort_keys=True)


def full_date(s):
    return s if re.fullmatch(r"\d{4}-\d{2}-\d{2}", s or "") else None


def cut(s, n):
    s = (s or "").strip()
    return s[:n] if s else None


def inserts(table, cols, rows):
    out = []
    for i in range(0, len(rows), CHUNK):
        part = rows[i:i + CHUNK]
        out.append(f"INSERT INTO {table} ({', '.join(cols)}) VALUES\n"
                   + ",\n".join(" (" + ", ".join(q(v) for v in r) + ")" for r in part) + ";")
    return out


# ---- 기준 표(레포 안) ----

def services_from_v2():
    v2 = (ROOT / "src/main/resources/db/migration/V2__seed_reference.sql").read_text(encoding="utf-8")
    return {m.group(1) for m in re.finditer(r"\('([a-z_]+)',\s*'[^']*',\s*'[a-z_]+',\s*'(?:service|purchase)'", v2)}


def disability_codes():
    """MetaService.DisabilityType 의 라벨 → 코드. 자료의 유형 글자를 이 코드로 바꾼다."""
    java = (ROOT / "src/main/java/kr/planable/api/meta/MetaService.java").read_text(encoding="utf-8")
    block = java[java.index("enum DisabilityType"):]
    block = block[:block.index(";")]
    base = {label: code for code, label in re.findall(r"(\w+)\(\"([^\"]+)\"\)", block)}
    assert len(base) == 10, base
    other = base["그 밖"]
    # 자료에 나오는 낱말 중 화면 목록에 그대로 없는 것. 넓게 잡는다(대상에서 빠뜨리지 않으려고).
    alias = {
        "발달": [base["지적"], base["자폐"]],
        "자폐성": [base["자폐"]],
        "내부기관": [base["신장"], other],
        "심장": [other], "호흡기": [other], "간": [other], "안면": [other], "장루.요루": [other], "뇌전증": [other],
    }
    return base, alias


def team_facility_kinds(base):
    """3_API_호출_참고/national.py 의 FACILITY_KINDS · FACILITY_TARGET(팀이 정한 시설 종류 → 품목 표). 실행하지 않고 ast 로 읽는다."""
    tree = ast.parse((base / "3_API_호출_참고/national.py").read_text(encoding="utf-8"))
    found = {}
    for node in tree.body:
        if isinstance(node, ast.Assign) and len(node.targets) == 1 and isinstance(node.targets[0], ast.Name) \
                and node.targets[0].id in ("FACILITY_KINDS", "FACILITY_TARGET"):
            found[node.targets[0].id] = ast.literal_eval(node.value)
    return found["FACILITY_KINDS"], found["FACILITY_TARGET"]


class Regions:
    """regions 229곳(V4 와 같은 원본). 이름 (시도, 시군구) → sigungu_code."""

    def __init__(self, base):
        rows = read_csv(base / "1_데이터/_regions_코드_초안.csv")
        self.by_name = {(r["sido"], r["sigungu"]): r["sigungu_code"] for r in rows}
        self.by_sido = defaultdict(list)
        for r in rows:
            self.by_sido[r["sido"]].append(r["sigungu_code"])
        self.centroid_missing = [r for r in rows if not r["centroid_lat"] or not r["centroid_lng"]]

    def sidos(self, sido):
        # '광주·전남' 처럼 두 시도를 묶어 적은 자료가 있다(local_services). 각각으로 푼다.
        return [s for s in re.split(r"[·,]", sido) if s in self.by_sido]

    def code(self, sido, sigungu):
        """시군구 하나. 묶인 시도면 그 안에서 이름이 하나로만 맞을 때만 잇는다."""
        hits = [self.by_name[(s, sigungu)] for s in self.sidos(sido) if (s, sigungu) in self.by_name]
        return hits[0] if len(hits) == 1 else None

    def whole_sido(self, sido):
        return [c for s in self.sidos(sido) for c in self.by_sido[s]]


# ---- 출처 ----

class Sources:
    def __init__(self):
        self.rows = {}

    def add(self, source_id, title, provider, url, dataset_id, collected_at):
        assert len(source_id) <= 40 and len(title) <= 200, source_id
        prev = self.rows.get(source_id)
        if prev:
            # 같은 출처면 확인일은 가장 늦은 날
            dates = [d for d in (prev[5], collected_at) if d]
            prev[5] = max(dates) if dates else None
            return source_id
        self.rows[source_id] = [source_id, dataset_id, title, provider, url, collected_at]
        return source_id

    def sql(self):
        rows = [[r[0], r[1], r[2], r[3], r[4], None, "batch", None, r[5]] for r in sorted(self.rows.values())]
        return inserts("sources", ["source_id", "dataset_id", "title", "provider_org", "url", "license",
                                   "load_method", "refresh_cycle", "collected_at"], rows)


# ---- 자원 ----

CJ_TYPE = {"기관": "facility", "창구": "facility", "프로그램": "program", "제도": "program"}


def load_cheongju(base, regions, services, sources, stats):
    """cheongju_resources.csv → resources (+ resource_regions: 청주시 43110, same_sigungu).

    - ended='true' 는 뺀다. ended='' 는 넣고 program_status='unknown'.
    - item → service_code, kind(기관·창구·프로그램·제도) → resource_type(facility·facility·program·program). 원래 kind 는 details_json.
    - amount_krw 는 장애인 요금(price_disabled)이 있으면 그 값, 없으면 price. 둘 다 details_json 에 남긴다.
      값이 있으면 price_status='confirmed', 비었으면 'inquire'(가격 문의).
    - org·addr·period·target·access·source_url·asof 는 details_json. 대상 글에서 나이를 뽑지 않는다(age_min·max NULL).
    - 출처는 source 글마다 sources 한 행(collected_at 은 그 출처 행들의 asof 중 가장 늦은 완전한 날짜).
    """
    rows = read_csv(base / "1_데이터/cheongju_resources.csv")
    cj = regions.code("충북", "청주시")
    assert cj == "43110", cj
    res, links = [], []
    seen = set()
    for r in rows:
        stats["cheongju_in"] += 1
        if r["ended"].strip() == "true":
            stats["cheongju_ended_dropped"] += 1
            continue
        assert r["item"] in services, r["item"]
        assert r["kind"] in CJ_TYPE, r["kind"]
        src_title = r["source"].strip()
        assert src_title, r
        m = re.search(r"공공데이터포털\s*(\d+)", src_title)
        sid = sources.add("cj_" + h(src_title, n=12), src_title, None, None, m.group(1) if m else None, full_date(r["asof"]))
        urls = stats.setdefault("_cj_urls", defaultdict(Counter))
        if r["source_url"].strip():
            urls[sid][r["source_url"].strip()] += 1
        rid = "cj-" + h(r["item"], r["kind"], r["name"], r["org"], r["addr"], r["period"], r["target"])
        assert rid not in seen
        seen.add(rid)
        price, disabled = r["price"].strip(), r["price_disabled"].strip()
        amount = int(disabled) if disabled else (int(price) if price else None)
        details = dict(kind=r["kind"], org=r["org"].strip(), addr=r["addr"].strip(), period=r["period"].strip(),
                       target=r["target"].strip(), access=r["access"].strip(), source_url=r["source_url"].strip(),
                       asof=r["asof"].strip(), price_general=price, price_disabled=disabled)
        res.append([rid, CJ_TYPE[r["kind"]], r["item"], cut(r["name"], 300), "named", None,
                    "confirmed" if amount is not None else "inquire", amount, cut(r["price_unit"], 10), None, None,
                    "unknown" if r["ended"].strip() == "" else "open", None, None, jdump(details), sid, None])
        links.append([rid, cj, "same_sigungu", None])
        stats["cheongju_loaded"] += 1
    # 출처 url: 그 출처에서 가장 많이 쓴 url
    for sid, cnt in stats.pop("_cj_urls").items():
        sources.rows[sid][4] = sorted(cnt.items(), key=lambda kv: (-kv[1], kv[0]))[0][0]
    return res, links


def load_mobility(base, regions, sources, stats):
    """national_mobility.csv → resources(resource_type='mobility_center', service_code='mobility') + resource_regions.

    - cntrId 는 센터를 가리키지 않는다(같은 '0' 이 88행). (센터 이름, 도로명 주소, 시도) 로 묶는다.
    - sigungu 가 있으면 same_sigungu, 비었으면(scope '시도 전체' 또는 '시도 전체인지 확인 필요') 그 시도 시군구 전부에 same_sido.
      '확인 필요'는 details_json.scope 에 그대로 남긴다.
    - 요금은 「한 번 탈 때」 글뿐이라 amount 는 NULL, price_status='inquire'. 글은 details_json.fare.
    - 센터 좌표가 없어 distance_km 는 NULL.
    """
    rows = read_csv(base / "1_데이터/national_mobility.csv")
    asof = max(r["asof"] for r in rows)
    sid = sources.add("tsdo_mobility_15140825", "(전국 통합데이터) 교통약자 이동지원 현황: 센터 현황",
                      "행정안전부 한국지역정보개발원", "https://www.data.go.kr/data/15140825/openapi.do", "15140825", full_date(asof))
    res, links, seen_links = {}, [], set()
    for r in rows:
        stats["mobility_in"] += 1
        rid = "mob-" + h(r["cntrNm"], r["cntrRoadNmAddr"], r["sido"])
        if rid not in res:
            details = dict(addr=r["cntrRoadNmAddr"], reserve_url=r["rsvtSiteUrlAddr"] if r["rsvtSiteUrlAddr"] != "없음" else "",
                           app=r["appSrvcNm"], operator=r["mngInstNm"], weekday=f'{r["wkdyOprBgngTm"]}-{r["wkdyOprEndTm"]}',
                           weekend=r["wkndOperYn"], weekend_hours=r["wkndOperHrExpln"], inner_area=r["wtjrOprRgnNm"],
                           outer_area=r["btjrOprRgnNm"], target=r["utztnTrgtExpln"], fare=r["bscCrgExpln"],
                           scope=r["scope"], asof=r["asof"], center_id=r["cntrId"])
            res[rid] = [rid, "mobility_center", "mobility", cut(r["cntrNm"], 300), "named", None, "inquire", None, None,
                        None, None, None, None, None, jdump(details), sid, None]
        if r["sigungu"]:
            code = regions.code(r["sido"], r["sigungu"])
            targets = [(code, "same_sigungu")] if code else []
        else:
            targets = [(c, "same_sido") for c in regions.whole_sido(r["sido"])]
        if not targets:
            stats["mobility_region_unmatched"] += 1
        for code, scope in targets:
            if (rid, code) not in seen_links:
                seen_links.add((rid, code))
                links.append([rid, code, scope, None])
    stats["mobility_loaded"] = len(res)
    return list(res.values()), links


def load_facilities(base, regions, services, kinds, targets, sources, stats):
    """national_facilities.csv → resources(resource_type='facility') + resource_regions.

    - 품목은 팀의 FACILITY_KINDS(fcltKindCd → 품목들)로 정한다. 한 시설이 품목 여럿이면 품목마다 한 행.
    - 같은 (종류, 시도, 시군구, 이름) 은 하나로 본다(fcltCd 는 378행이 비어 있어 키로 못 쓴다).
    - sigungu 가 있으면 same_sigungu, 비었으면(시도 소관) 그 시도 전부에 same_sido.
      regions 에 없는 시군구(인천 제물포구·영종구 등)는 자원은 넣고 지역은 잇지 않는다(세어서 보고).
    - 가격 자료가 없어 price_status='inquire'.
    """
    rows = read_csv(base / "1_데이터/national_facilities.csv")
    asof = max(r["asof"] for r in rows)
    sid = sources.add("ssis_facility_15001848", "사회복지시설정보서비스(목록·기본·행사·종류코드)", "한국사회보장정보원",
                      "https://www.data.go.kr/data/15001848/openapi.do", "15001848", full_date(asof))
    res, links, seen = [], [], set()
    for r in rows:
        stats["facility_in"] += 1
        kind = kinds.get(r["fcltKindCd"])
        assert kind, r["fcltKindCd"]
        key = (r["fcltKindCd"], r["sido"], r["sigungu"], r["fcltNm"])
        if key in seen:
            stats["facility_duplicate_dropped"] += 1
            continue
        seen.add(key)
        if r["sigungu"]:
            code = regions.code(r["sido"], r["sigungu"])
            region_targets = [(code, "same_sigungu")] if code else []
        else:
            region_targets = [(c, "same_sido") for c in regions.whole_sido(r["sido"])]
        if not region_targets:
            stats["facility_region_unmatched"] += 1
            stats.setdefault("_fac_unmatched", Counter())[(r["sido"], r["sigungu"])] += 1
        base_id = h(*key, n=12)
        for item in kind[1]:
            assert item in services, item
            rid = f"fac-{base_id}-{item}"
            details = dict(kind_name=kind[0], kind_code=r["fcltKindCd"], kind_group=r["fcltKindNm"],
                           target=targets.get(r["fcltKindCd"], kind[0]), jurisdiction=r["jrsdSggNm"],
                           facility_code=r["fcltCd"], asof=r["asof"], item_map="national.FACILITY_KINDS")
            res.append([rid, "facility", item, cut(r["fcltNm"], 300), "named", None, "inquire", None, None, None, None,
                        None, None, None, jdump(details), sid, None])
            for code, scope in region_targets:
                links.append([rid, code, scope, None])
    stats["facility_places"] = len(seen)
    stats["facility_rows"] = len(res)
    return res, links


# ---- 제도 ----

LEVEL = {"시군구": "sigungu", "시도": "sido", "중앙": "central"}
RELATION = {"먼저 알아볼 제도": "first", "같이 받을 수 없음": "cannot_combine", "확인 필요": "check"}


def disability_list(raw, base_map, alias):
    out = []
    for t in [t.strip() for t in re.split(r"[,;]", raw or "") if t.strip()]:
        codes = [base_map[t]] if t in base_map else alias.get(t)
        assert codes, f"모르는 장애 유형 글자: {t}"
        for c in codes:
            if c not in out:
                out.append(c)
    return ",".join(out) if out else None


def load_programs(base, regions, services, sources, stats):
    """national_welfare.csv · local_services.csv → other_programs · program_regions · program_service_links.

    - 제도 본문은 national_welfare 를 쓴다(이름·대상·신청 방법). local_services 에만 있는 13건은 local_services 로 만든다.
    - end(종료일)가 받은 날(fetched)보다 이르면 끝난 것으로 뺀다.
    - level: 시군구→sigungu, 시도→sido, 중앙→central. types 는 MetaService 장애 유형 코드로 바꾼다(넓게).
      나이는 글에서 뽑지 않는다(age_min·max NULL).
    - program_regions: sigungu 는 그 시군구, sido 는 그 시도 시군구 전부, central 은 없음(전국).
      '광주·전남' 은 두 시도로 푼다. 못 맞춘 시군구 제도는 제도는 넣되 지역·품목 연결을 하지 않는다
      (지역 없는 제도는 어댑터가 전국으로 보므로 잘못 퍼지지 않게).
    - program_service_links: local_services(사람 검토) 가 있는 제도는 그 items 만, match_method='reviewed',
      relation 은 relation 글(먼저 알아볼 제도→first, 같이 받을 수 없음→cannot_combine, 확인 필요→check), why=reason.
      검토가 없는 제도는 national_welfare.items(낱말 규칙) 로 match_method='auto', relation='check'.
    """
    base_map, alias = disability_codes()
    W = read_csv(base / "1_데이터/national_welfare.csv")
    L = read_csv(base / "1_데이터/local_services.csv")
    src_ids = {}
    for name, title, dataset in (("welfare_local", "지자체복지서비스 목록·상세조회", "15108347"),
                                 ("welfare_central", "중앙부처복지서비스 목록·상세조회", "15090532")):
        fetched = max((r["fetched"] for r in W if r["source"] == name), default=None)
        src_ids[name] = sources.add(f"bokjiro_{name.split('_')[1]}_{dataset}", title, "한국사회보장정보원(복지로)",
                                    f"https://www.data.go.kr/data/{dataset}/openapi.do", dataset, full_date(fetched))
    review_src = sources.add("bokjiro_review_local_services", "복지로 복지서비스 원문 자료조사(먼저 받을 제도 390건, 사람 검토)",
                             "한국사회보장정보원(복지로) 원문, 30조 정리", "https://www.bokjiro.go.kr",
                             None, full_date(max(r["checked"] for r in L)))

    programs, regions_rows, links = {}, [], []
    region_ok = {}
    w_by_id = {r["id"]: r for r in W}
    reviewed = {r["id"]: r for r in L}

    def place(pid, level, sido, sigungu):
        if level == "central":
            return True
        codes = [regions.code(sido, sigungu)] if level == "sigungu" else regions.whole_sido(sido)
        codes = [c for c in codes if c]
        if not codes:
            stats["program_region_unmatched"] += 1
            stats.setdefault("_prog_unmatched", Counter())[(sido, sigungu)] += 1
            return False
        for c in dict.fromkeys(codes):
            regions_rows.append([pid, c])
        return True

    for r in W:
        stats["welfare_in"] += 1
        if r["end"] and r["end"] < r["fetched"]:
            stats["welfare_ended_dropped"] += 1
            continue
        level = LEVEL[r["level"]]
        programs[r["id"]] = [r["id"], cut(r["name"], 200), level, cut(r["target"], 500), cut(r["apply"], 500),
                             disability_list(r["types"], base_map, alias), None, None, src_ids[r["source"]]]
        region_ok[r["id"]] = place(r["id"], level, r["sido"], r["sigungu"])
    for r in L:
        stats["local_in"] += 1
        if r["id"] in programs or r["id"] in w_by_id:
            continue  # national_welfare 본문을 쓴다(끝난 것이면 이미 빠짐)
        level = LEVEL[r["level"]]
        programs[r["id"]] = [r["id"], cut(r["name"], 200), level, None, None,
                             disability_list(r["types"], base_map, alias), None, None, review_src]
        region_ok[r["id"]] = place(r["id"], level, r["sido"], r["sigungu"])
        stats["local_only_programs"] += 1

    for pid in programs:
        if not region_ok[pid]:
            stats["program_links_skipped_no_region"] += 1
            continue
        if pid in reviewed:
            r = reviewed[pid]
            for item in [i.strip() for i in r["items"].split(";") if i.strip() and i.strip() != "해당 없음"]:
                assert item in services, item
                links.append([pid, item, "reviewed", RELATION[r["relation"]], cut(r["reason"], 300)])
        else:
            for item in [i.strip() for i in w_by_id[pid]["items"].split(";") if i.strip()]:
                assert item in services, item
                links.append([pid, item, "auto", "check", None])
    assert len({(l[0], l[1]) for l in links}) == len(links), "제도-품목 중복"
    stats["programs_loaded"] = len(programs)
    return list(programs.values()), regions_rows, links


def main(base):
    base = Path(base)
    services = services_from_v2()
    assert len(services) == 15
    regions = Regions(base)
    assert not regions.centroid_missing, "centroid 가 빈 지역이 있다: sigungu_centers.csv 로 채우는 단계를 넣어야 함"
    kinds, targets = team_facility_kinds(base)
    sources = Sources()
    stats = Counter()

    cj_res, cj_links = load_cheongju(base, regions, services, sources, stats)
    mob_res, mob_links = load_mobility(base, regions, sources, stats)
    fac_res, fac_links = load_facilities(base, regions, services, kinds, targets, sources, stats)
    programs, prog_regions, prog_links = load_programs(base, regions, services, sources, stats)

    resources = cj_res + mob_res + fac_res
    res_links = cj_links + mob_links + fac_links
    assert len({r[0] for r in resources}) == len(resources), "resource_id 중복"
    assert len({(l[0], l[1]) for l in res_links}) == len(res_links), "자원-지역 중복"
    assert all(r[15] in sources.rows for r in resources) and all(p[8] in sources.rows for p in programs), "출처 없는 행"

    out = ["-- 자동 생성 파일: scripts/gen_v6_resources.py 로 만든다. 손으로 고치지 말 것.",
           "-- 원본(레포 밖): 백엔드_전달/1_데이터/ cheongju_resources.csv, national_mobility.csv, national_facilities.csv,",
           "--               national_welfare.csv, local_services.csv. 시설 종류→품목은 3_API_호출_참고/national.py FACILITY_KINDS.",
           "-- regions.centroid 는 V4 에서 229곳 모두 찼으므로 여기서 건드리지 않는다.",
           "", "-- 1. 출처"]
    out += sources.sql()
    out += ["", f"-- 2. 자원 {len(resources)}행 (청주 {len(cj_res)} · 이동지원센터 {len(mob_res)} · 시설×품목 {len(fac_res)})"]
    out += inserts("resources", ["resource_id", "resource_type", "service_code", "title", "display_mode", "provider_count",
                                 "price_status", "amount_krw", "price_unit", "range_min_krw", "range_max_krw",
                                 "program_status", "age_min", "age_max", "details_json", "source_id", "fetched_at"], resources)
    out += ["", f"-- 3. 자원-지역 {len(res_links)}행"]
    out += inserts("resource_regions", ["resource_id", "sigungu_code", "scope", "distance_km"], res_links)
    out += ["", f"-- 4. 제도 {len(programs)}건"]
    out += inserts("other_programs", ["program_id", "name", "level", "target", "how_to_apply", "target_disability_types",
                                      "age_min", "age_max", "source_id"], programs)
    out += ["", f"-- 5. 제도-지역 {len(prog_regions)}행"]
    out += inserts("program_regions", ["program_id", "sigungu_code"], prog_regions)
    out += ["", f"-- 6. 제도-품목 {len(prog_links)}행"]
    out += inserts("program_service_links", ["program_id", "service_code", "match_method", "relation", "why"], prog_links)
    print("\n".join(out))

    report = {k: v for k, v in stats.items() if not k.startswith("_")}
    report.update(sources=len(sources.rows), resources=len(resources), resource_regions=len(res_links),
                  other_programs=len(programs), program_regions=len(prog_regions), program_service_links=len(prog_links),
                  facility_unmatched_places=dict(stats.get("_fac_unmatched", {})),
                  program_unmatched_places={f"{k[0]}/{k[1]}": v for k, v in stats.get("_prog_unmatched", {}).items()},
                  links_by_relation=dict(Counter(l[3] for l in prog_links)),
                  links_by_method=dict(Counter(l[2] for l in prog_links)))
    report["facility_unmatched_places"] = {f"{k[0]}/{k[1]}": v for k, v in report["facility_unmatched_places"].items()}
    print(json.dumps(report, ensure_ascii=False, indent=1), file=sys.stderr)


if __name__ == "__main__":
    main(sys.argv[1])
