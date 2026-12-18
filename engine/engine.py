"""Plan-Able bounded, deterministic portfolio engine. Currency = won, time = minutes."""
from __future__ import annotations

from dataclasses import dataclass
from functools import lru_cache
from math import isfinite
from typing import Literal

import numpy as np


POLICY_VERSION = "2026-pilot-public-notice-demo"
DOMAINS = ("돌봄·일상", "사회참여", "학습·일", "이동")
VOUCHERS = ("activity", "day", "after_school", "rehab")
MAX_BASIS_POINTS = 2000
MAX_PACKAGES = 14
PERIODS = 1  # Single-month experiment; reconcile multi-month plans outside this engine.


@dataclass(frozen=True)
class Voucher:
    kind: str
    monthly_won: int
    max_bps: int = MAX_BASIS_POINTS
    max_convertible_won: int | None = None


@dataclass(frozen=True)
class Item:
    key: str
    price: int
    upper_price: int
    effects: tuple[float, ...]
    travel: int = 0
    policy: Literal["allow", "block", "review"] = "allow"
    available: bool | None = True
    accessible: bool | None = True
    confirmed_price: bool = True
    min_age: int = 0
    max_age: int = 120
    regions: tuple[str, ...] = ()
    requires: tuple[str, ...] = ()
    exclusive: str = ""
    source: str = "synthetic-catalog"
    alternative: bool = False
    wait_days: int | None = 0
    units: int = 1
    one_time: bool = False
    actor_cost: int = 0


@dataclass(frozen=True)
class Case:
    key: str
    age: int
    region: str
    vouchers: tuple[Voucher, ...]
    care_minutes: int
    minimum_care: int
    care_rate: int
    weights: tuple[float, ...]
    goals: tuple[float, ...]
    travel_limit: int
    items: tuple[Item, ...]
    locked: tuple[str, ...] = ()
    excluded: tuple[str, ...] = ()
    essential: tuple[float, ...] = (0, 0, 0, 0)
    maximum_wait_days: int = 30
    max_out_of_pocket: int = 0


@dataclass(frozen=True)
class Config:
    robust: bool = True
    protect: bool = True
    diminishing: bool = True
    penalty: float = 0.45
    complement: bool = True
    epsilon: float = 0.08
    retain_cost: float = 0.12
    availability_risk: float = 1.0
    weight_profile: str = "central"


def validate(case: Case) -> None:
    if len(case.items) > MAX_PACKAGES:
        raise ValueError(f"Catalog exceeds {MAX_PACKAGES} packages. Narrow it explicitly.")
    keys = {item.key for item in case.items}
    if len(keys) != len(case.items):
        raise ValueError("Duplicate package ID.")
    if set(case.locked) & set(case.excluded) or not (set(case.locked) | set(case.excluded)) <= keys:
        raise ValueError("Invalid lock/exclusion IDs.")
    if not 0 <= case.age <= 120 or min(case.care_minutes, case.minimum_care, case.travel_limit) < 0:
        raise ValueError("Invalid age/time inputs.")
    if case.care_rate <= 0 or not case.region:
        raise ValueError("Positive tariff and region required.")
    voucher_types = {v.kind for v in case.vouchers}
    if len(voucher_types) != len(case.vouchers) or not voucher_types <= set(VOUCHERS):
        raise ValueError("Invalid or duplicate voucher.")
    for v in case.vouchers:
        if type(v.monthly_won) is not int or type(v.max_bps) is not int or v.monthly_won < 0 or not 0 <= v.max_bps <= MAX_BASIS_POINTS:
            raise ValueError("Invalid voucher amount or rate.")
    for values in (case.weights, case.goals, case.essential, *(i.effects for i in case.items)):
        if len(values) != len(DOMAINS) or any(not isfinite(v) or v < 0 for v in values):
            raise ValueError("Invalid goal, weight or package effect.")
    if sum(case.weights) <= 0 or sum(case.goals) <= 0:
        raise ValueError("Confirm at least one goal and priority.")
    if (case.maximum_wait_days < 0 or case.max_out_of_pocket < 0
            or any(e > g for e,g in zip(case.essential, case.goals))):
        raise ValueError("Invalid wait, essential goal or household budget.")
    if any(v.max_convertible_won is not None
           and (type(v.max_convertible_won) is not int or v.max_convertible_won < 0) for v in case.vouchers):
        raise ValueError("Invalid confirmed wallet limit.")
    for item in case.items:
        if (item.wait_days is not None and item.wait_days < 0) or item.units < 1 or item.actor_cost < 0:
            raise ValueError("Invalid program wait, units, or household cost.")
        if type(item.price) is not int or type(item.upper_price) is not int or not 0 <= item.price <= item.upper_price:
            raise ValueError("Invalid price range.")
        if not 0 <= item.min_age <= item.max_age <= 120 or item.travel < 0:
            raise ValueError("Invalid item age/travel.")
        if item.policy not in ("allow", "block", "review") or not item.source:
            raise ValueError("Invalid policy status or missing source.")
        if not set(item.requires) <= keys - {item.key}:
            raise ValueError("Invalid prerequisite.")
        if item.alternative and item.upper_price:
            raise ValueError("Other funding sources must not debit this wallet.")


def gate(case: Case, item: Item) -> str:
    if item.key in case.excluded:
        return "excluded"
    if item.policy != "allow":
        return item.policy
    if item.available is False:
        return "unavailable"
    if item.accessible is False:
        return "inaccessible"
    if item.available is None or item.accessible is None or not item.confirmed_price or item.wait_days is None:
        return "confirmation_required"
    if item.wait_days > case.maximum_wait_days or item.actor_cost > case.max_out_of_pocket:
        return "wait_or_household_cost"
    if not item.min_age <= case.age <= item.max_age:
        return "age"
    if item.regions and case.region not in item.regions:
        return "region"
    return "allow"


@lru_cache(maxsize=MAX_PACKAGES + 1)
def portfolios(size: int) -> np.ndarray:
    masks = np.arange(2**size, dtype=np.uint32)
    return ((masks[:, None] >> np.arange(size, dtype=np.uint32)) & 1).astype(np.int64)


def capacities(case: Case, protect: bool) -> dict[str, int]:
    caps = {v.kind: min(v.monthly_won * v.max_bps // 10000,
                       v.max_convertible_won if v.max_convertible_won is not None else v.monthly_won)
            for v in case.vouchers}
    if protect and "activity" in caps:
        convertible = max(0, case.care_minutes - case.minimum_care) * case.care_rate // 60
        caps["activity"] = min(caps["activity"], convertible)
    return caps


def debit(case: Case, amount: int, caps: dict[str, int]) -> tuple[dict[str, int], int]:
    if amount < 0 or amount > sum(caps.values()):
        raise ValueError("Portfolio exceeds convertible funds.")
    remaining = amount
    debits = {}
    # Given the modeled care cost, using available non-activity funds first minimizes lost care.
    for kind in ("day", "after_school", "rehab", "activity"):
        if kind in caps:
            debits[kind] = min(caps[kind], remaining)
            remaining -= debits[kind]
    lost = (debits.get("activity", 0) * 60 + case.care_rate - 1) // case.care_rate
    return debits, lost


def build(case: Case, config: Config = Config()) -> dict:
    validate(case)
    if case.care_minutes < case.minimum_care and config.protect:
        return {"status": "care_gap", "gates": {i.key: gate(case, i) for i in case.items},
                "reasons": ["minimum_care_already_unmet"],
                "care_gap_minutes": case.minimum_care-case.care_minutes}
    statuses = {i.key: gate(case, i) for i in case.items}
    items = tuple(sorted((i for i in case.items if statuses[i.key] == "allow"), key=lambda i: i.key))
    keys = [i.key for i in items]
    if not set(case.locked) <= set(keys):
        return {"status": "locked_item_needs_review", "gates": statuses,
                "reasons": ["locked_item_requires_confirmation"]}
    masks = portfolios(len(items))
    nominal = masks @ np.array([i.price for i in items], dtype=np.int64)
    upper = masks @ np.array([i.price + round(config.availability_risk * (i.upper_price-i.price)) for i in items], dtype=np.int64)
    cost = upper if config.robust else nominal
    travel = masks @ np.array([i.travel for i in items], dtype=np.int64)
    cap = capacities(case, config.protect)
    household = masks @ np.array([i.actor_cost for i in items], dtype=np.int64)
    valid = (cost <= sum(cap.values())) & (travel <= case.travel_limit) & (household <= case.max_out_of_pocket)
    for key in case.locked:
        valid &= masks[:, keys.index(key)] == 1
    for index, item in enumerate(items):
        for prerequisite in item.requires:
            if prerequisite in keys:
                valid &= masks[:, index] <= masks[:, keys.index(prerequisite)]
            else:
                valid &= masks[:, index] == 0
    groups = {i.exclusive for i in items if i.exclusive}
    for group in groups:
        valid &= masks[:, [i.exclusive == group for i in items]].sum(axis=1) <= 1
    effects = masks @ np.array([i.effects for i in items], dtype=float).reshape(-1, len(DOMAINS))
    if config.complement and {"mobility", "participation"} <= set(keys):
        both = masks[:, keys.index("mobility")] * masks[:, keys.index("participation")]
        effects[:, 1] += 0.22 * both
    individually_possible = effects[valid].max(axis=0) if valid.any() else np.zeros(len(DOMAINS))
    structurally_feasible = valid.any()
    valid &= np.all(effects >= np.array(case.essential)-1e-10, axis=1)
    if not valid.any():
        missing = [domain for domain, required, possible in zip(DOMAINS,case.essential,individually_possible)
                   if required > possible+1e-10]
        reason = "essential_goals_jointly_infeasible" if structurally_feasible else "confirmed_packages_do_not_meet_joint_constraints"
        return {"status": "no_feasible_portfolio", "gates": statuses,
                "reasons": [reason], "unmet_essential_domains": missing}
    goals = np.array(case.goals)
    weights = np.array(case.weights,dtype=float) * (goals > 0)
    if weights.sum() == 0:
        raise ValueError("At least one active goal needs positive weight.")
    weights /= weights.sum()
    if config.weight_profile == "flat":
        weights = (goals > 0) / np.count_nonzero(goals)
    elif config.weight_profile == "priority":
        weights **= 1.65
        weights /= weights.sum()
    ratio = np.divide(effects, goals, out=np.zeros_like(effects), where=goals > 0)
    attainment = np.clip(ratio, 0, 1)
    utility = (np.log1p(2 * attainment) / np.log(3) if config.diminishing else attainment) @ weights
    unmet = ((1-attainment) ** 2) @ weights
    noncare = sum(amount for name, amount in cap.items() if name != "activity")
    care_debit = np.maximum(0, cost-noncare)
    care_loss = (care_debit*60+case.care_rate-1) // case.care_rate
    gain = utility - config.penalty*unmet
    objective = gain - config.retain_cost*care_loss/max(1, case.care_minutes)
    valid_ids = np.flatnonzero(valid)
    return dict(status="ok", gates=statuses, items=items, keys=keys, valid=valid,
                ids=valid_ids, masks=masks, nominal=nominal, upper=upper, cost=cost, travel=travel, household=household,
                caps=cap, utility=utility, unmet=unmet, gain=gain, objective=objective,
                care_loss=care_loss, effects=effects, attainment=attainment)


def balanced_primary(case: Case, state: dict) -> int:
    ids = state["ids"]
    needs = state["attainment"][:, np.array(case.goals) > 0]
    complete = (needs >= 1-1e-10).sum(axis=1)
    broad = ids[complete[ids] == complete[ids].max()]
    gain = state["gain"]
    near = broad[gain[broad] >= gain[broad].max()-.06]
    return int(near[np.lexsort((near, -gain[near], state["travel"][near],
                              state["cost"][near], state["care_loss"][near]))[0]])


def choices(case: Case, state: dict, config: Config = Config(), revised: bool = True) -> dict[str, int]:
    ids = state["ids"]
    cost, loss, travel = (state[k] for k in ("cost", "care_loss", "travel"))
    gain = state["gain"]
    top = ids[gain[ids] >= gain[ids].max()-.025]
    primary = int(top[np.lexsort((top, -gain[top], travel[top], cost[top], loss[top]))[0]])
    if revised:
        primary = balanced_primary(case,state)
    near = ids[gain[ids] >= gain[primary]-config.epsilon]
    needs = state["attainment"][:, np.array(case.goals) > 0]
    complete = (needs >= 1-1e-10).sum(axis=1)
    definitions = (
        ("돌봄 유지", near[np.lexsort((near, -gain[near], travel[near], cost[near], loss[near]))]),
        ("다른 목표 조합", ids[np.lexsort((ids, travel[ids], cost[ids], loss[ids], -gain[ids], -complete[ids]))]),
        ("지출 절약", near[np.lexsort((near, -gain[near], travel[near], loss[near], cost[near]))]),
    )
    result = {"균형": primary}

    def dominated(i: int) -> bool:
        better = ((gain[ids] > gain[i]+1e-10) | (loss[ids] < loss[i])
                  | (cost[ids] < cost[i]) | (travel[ids] < travel[i]))
        weak = ((gain[ids] >= gain[i]-1e-10) & (loss[ids] <= loss[i])
                & (cost[ids] <= cost[i]) & (travel[ids] <= travel[i]))
        return bool(np.any(better & weak))

    # Preserve an explicit comparison with the current plan even if it is dominated in the model.
    for label, order in definitions:
        candidate = next((int(i) for i in order if i not in result.values()
                          and complete[i] >= complete[primary]-1 and not dominated(i)
                          and all(np.count_nonzero(state["masks"][i] != state["masks"][j]) >= 2
                                  for j in result.values())), None)
        if candidate is not None:
            result[label] = candidate
        if len(result) == 3:
            break
    if 0 in ids and 0 not in result.values():
        result["현재 유지(비교용)"] = 0
    return result


def explain(case: Case, state: dict, index: int) -> dict:
    items = [i for i, selected in zip(state["items"], state["masks"][index]) if selected]
    cost = int(state["cost"][index])
    debits, lost = debit(case, cost, state["caps"])
    voucher_values = {v.kind: v.monthly_won for v in case.vouchers}
    return {
        "items": [{"id": i.key, "nominal_won": i.price, "upper_won": i.upper_price, "source": i.source, "units": i.units, "one_time": i.one_time, "wait_days": i.wait_days, "out_of_pocket_won": i.actor_cost} for i in items],
        "budgeted_won": cost, "out_of_pocket_won": int(state["household"][index]), "nominal_won": int(state["nominal"][index]),
        "conversion_won": debits,
        "conversion_percent": {k: str(round(100*v/voucher_values[k], 4)) if voucher_values[k] else "0" for k, v in debits.items()},
        "remaining_convertible_won": sum(state["caps"].values())-cost,
        "care_lost_minutes": lost, "reserved_care_minutes": case.care_minutes-lost,
        "travel_minutes": int(state["travel"][index]),
        "goal_coverage": {d: round(float(x), 4) for d, x, target in zip(DOMAINS, state["attainment"][index], case.goals) if target},
        "policy_version": POLICY_VERSION, "status": "draft",
    }


def recommend(case: Case, config: Config = Config()) -> dict:
    state = build(case, config)
    result = {"status": state["status"], "item_gates": state["gates"], "policy_version": POLICY_VERSION}
    for field in ("reasons","care_gap_minutes","unmet_essential_domains"):
        if field in state:
            result[field] = state[field]
    result["current_plan"] = {"conversion_won": 0, "care_minutes": case.care_minutes,
                              "essential_goals_pending": any(case.essential)}
    if state["status"] == "ok":
        result["plans"] = {name: explain(case, state, i) for name, i in choices(case, state, config).items()}
    return result
