"""Plan-Able 2.1: attach personal deadlines and observed payment timing to a monthly plan."""
from __future__ import annotations

from dataclasses import dataclass

import numpy as np

from engine import Case, Config, Item, balanced_primary, build, explain


@dataclass(frozen=True)
class Payment:
    day: int
    won: int  # Net user cash outflow; a reimbursement is a negative amount.


def peak_cash(events):
    balance = 0
    peak = 0
    # Conservative same-day convention: payment before a reimbursement.
    for event in sorted(events, key=lambda payment: (payment.day, payment.won < 0)):
        balance += event.won
        if balance < 0:
            raise ValueError("Reimbursement precedes the charge or exceeds it.")
        peak = max(balance, peak)
    return peak


def valid_payments(item: Item, events):
    if any(type(e.day) is not int or e.day < 0 or type(e.won) is not int for e in events):
        raise ValueError("Use nonnegative integer days and integer won.")
    peak_cash(events)
    if sum(e.won for e in events) != item.actor_cost:
        raise ValueError("Payment schedule does not match final own-pocket cost.")
    if -sum(e.won for e in events if e.won < 0) > item.upper_price:
        raise ValueError("Reimbursements exceed the budgeted benefit.")


def revised(case: Case, deadlines, schedules, cash_limit=None, config=Config(), milestone_days=None):
    if (len(deadlines) != len(case.goals)
            or any(d is not None and (type(d) is not int or not 0 <= d <= 30) for d in deadlines)):
        raise ValueError("Set a day in 0..30 or leave the deadline open.")
    if cash_limit is not None and (type(cash_limit) is not int or cash_limit < 0):
        raise ValueError("Set a nonnegative cash budget.")
    state = build(case, config)
    if state["status"] != "ok":
        return {"status":state["status"], "reason":state.get("reasons",[]), "plan":None}
    feasible = []
    masks, keys = state["masks"], state["keys"]
    domain_count = len(deadlines)
    effects_by_item = np.array([item.effects for item in state["items"]],dtype=float).reshape(-1,domain_count)
    milestones = milestone_days or {}
    allowed_keys = {i.key for i in case.items}
    if not milestones.keys() <= allowed_keys or any(type(v) is not int or v<0 for v in milestones.values()):
        raise ValueError("Use a nonnegative integer milestone day for each known package.")
    arrival = np.array([milestones.get(item.key, np.inf) for item in state["items"]])
    if any(milestones[i.key] < i.wait_days for i in state["items"] if i.key in milestones):
        raise ValueError("The milestone precedes the earliest start.")
    for k,day in enumerate(deadlines):
        if day is not None:
            effects_by_item[:,k] *= arrival <= day
    effects = masks @ effects_by_item
    if config.complement and {"mobility","participation"} <= set(keys):
        m,p = keys.index("mobility"),keys.index("participation")
        if deadlines[1] is None or max(arrival[m],arrival[p])<=deadlines[1]:
            effects[:,1] += .22*masks[:,m]*masks[:,p]
    goals = np.array(case.goals,dtype=float)
    weights = np.array(case.weights,dtype=float)*(goals>0)
    weights /= weights.sum()
    if config.weight_profile=="flat":
        weights=(goals>0)/np.count_nonzero(goals)
    elif config.weight_profile=="priority":
        weights **= 1.65
        weights /= weights.sum()
    ratio = np.divide(effects,goals,out=np.zeros_like(effects),where=goals>0)
    attainment = np.clip(ratio,0,1)
    utility=(np.log1p(2*attainment)/np.log(3) if config.diminishing else attainment) @ weights
    gain=utility-config.penalty*((1-attainment)**2 @ weights)
    peak = {}
    for item in state["items"]:
        if item.key in schedules:
            valid_payments(item,schedules[item.key])
    for index in state["ids"]:
        if np.any(effects[index] < np.array(case.essential)-1e-10):
            continue
        names = [k for k, chosen in zip(keys,masks[index]) if chosen]
        known = all(k in schedules for k in names)
        peak[index] = peak_cash(e for k in names for e in schedules[k]) if known else None
        if cash_limit is None or (known and peak[index] <= cash_limit):
            feasible.append(index)
    if not feasible:
        return {"status":"no_confirmed_timed_plan", "reason":["deadline_or_cash"], "plan":None}
    choices = np.array(feasible,dtype=int)
    possible = {**state,"ids":choices,"attainment":attainment,"gain":gain}
    best = balanced_primary(case,possible)
    result = explain(case,possible,best)
    raw = explain(case,state,best)
    return {"status":"ok","plan":result,"peak_cash_won":peak[best],
            "eventual_goal_coverage":raw["goal_coverage"],
            "max_completed_by_deadline":int(np.count_nonzero(np.array(list(result["goal_coverage"].values())) >= 1-1e-10)),
            "notes":["cash_schedule_unconfirmed"] if peak[best] is None else []}


def test():
    assert peak_cash([Payment(0,10_000),Payment(4,-10_000)])==10_000
    assert peak_cash([Payment(0,8_000),Payment(20,-8_000),Payment(20,10_000),Payment(22,-10_000)])==18_000
    assert peak_cash([Payment(0,8_000),Payment(10,-8_000),Payment(20,10_000),Payment(22,-10_000)])==10_000


if __name__=="__main__":
    test()
