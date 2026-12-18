"""Plan-Able 엔진 내부 서비스 (FastAPI 래퍼).

이 파일은 planable-BE 에서 새로 쓴 것이다. 팀 2.1 원본(engine.py · welfare.py · time_budget.py)은
한 줄도 고치지 않고 import 만 한다.

- POST /solve  : {"case": Case, "programs": [Program, ...]} 를 받아 engine.recommend() 결과를 그대로 돌려준다.
                 programs 가 있으면 welfare.match() 로 제도 Item 을 만들어, MAX_PACKAGES 를 넘지 않는
                 자리까지만 case.items 뒤에 붙인다. 붙인 것과 확인이 필요한 제도는 "welfare" 키에 담는다.
- GET  /health : compose healthcheck 용.

엔진이 던지는 예외(ValueError 등)는 400 으로 바꿔 내린다. 500 으로 흘리지 않는다.
DB 자격증명은 받지 않는다. 엔진은 순수 계산만 한다.
"""
from __future__ import annotations

from dataclasses import MISSING, fields, replace

import numpy as np
from fastapi import FastAPI, Request
from fastapi.responses import JSONResponse

from engine import MAX_PACKAGES, POLICY_VERSION, Case, Item, Voucher, recommend
from welfare import Program, match

app = FastAPI(title="planable-engine", docs_url=None, redoc_url=None, openapi_url=None)

_ITEM_TUPLES = ("effects", "regions", "requires")
_CASE_TUPLES = ("weights", "goals", "essential", "locked", "excluded")
_CASE_DEFAULTED = {f.name for f in fields(Case) if f.default is not MISSING}  # 기본값이 있는 필드


class BadCase(ValueError):
    pass


def _obj(value, name):
    if not isinstance(value, dict):
        raise BadCase(f"{name} must be an object")
    return value


def _item(raw: dict) -> Item:
    data = dict(_obj(raw, "item"))
    for key in _ITEM_TUPLES:
        if key in data:
            data[key] = tuple(data[key])
    return Item(**data)


def _voucher(raw: dict) -> Voucher:
    return Voucher(**_obj(raw, "voucher"))


def _program(raw: dict) -> Program:
    data = dict(_obj(raw, "program"))
    data["effects"] = tuple(data.get("effects", ()))
    return Program(**data)


def _case(raw: dict) -> Case:
    data = dict(_obj(raw, "case"))
    # 기본값이 있는 Case 필드가 null 로 오면 엔진 기본값을 쓴다(예: maximum_wait_days).
    for key in [k for k, v in data.items() if v is None and k in _CASE_DEFAULTED]:
        del data[key]
    data["vouchers"] = tuple(_voucher(v) for v in data.get("vouchers", ()))
    data["items"] = tuple(_item(i) for i in data.get("items", ()))
    for key in _CASE_TUPLES:
        if key in data:
            data[key] = tuple(data[key])
    return Case(**data)


def _jsonable(value):
    if isinstance(value, dict):
        return {str(k): _jsonable(v) for k, v in value.items()}
    if isinstance(value, (list, tuple)):
        return [_jsonable(v) for v in value]
    if isinstance(value, np.integer):
        return int(value)
    if isinstance(value, np.floating):
        return float(value)
    if isinstance(value, np.bool_):
        return bool(value)
    return value


def _bad_request(exc: Exception) -> JSONResponse:
    return JSONResponse(status_code=400, content={"error": {"type": type(exc).__name__, "message": str(exc)}})


@app.get("/health")
def health():
    return {"status": "ok", "policy_version": POLICY_VERSION, "max_packages": MAX_PACKAGES}


@app.post("/solve")
async def solve(request: Request):
    try:
        body = _obj(await request.json(), "body")
        case = _case(body.get("case"))
        programs = [_program(p) for p in body.get("programs") or ()]
        welfare = None
        if programs:
            candidates, referrals = match(programs, case.goals)
            room = max(0, MAX_PACKAGES - len(case.items))
            added = candidates[:room]
            case = replace(case, items=case.items + tuple(added))
            welfare = {"added": [i.key for i in added],
                       "left_out": [i.key for i in candidates[room:]],
                       "referrals": referrals}
        result = recommend(case)
    except (ValueError, TypeError, KeyError) as exc:  # 엔진 검증 실패·형식 오류 → 400
        return _bad_request(exc)
    if welfare is not None:
        result["welfare"] = welfare
    return _jsonable(result)
