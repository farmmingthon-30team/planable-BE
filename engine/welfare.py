"""Existing-program matching. Only confirmed, non-overlapping capacity enters the portfolios."""
from dataclasses import dataclass
from typing import Optional

from engine import Item


@dataclass(frozen=True)
class Program:
    key: str
    effects: tuple
    eligible: Optional[bool]
    seat_confirmed: Optional[bool]
    access_confirmed: Optional[bool]
    duplication_clear: Optional[bool]
    wait_days: Optional[int]
    out_of_pocket_won: Optional[int]
    travel_minutes: int
    source: str
    exclusive: str = ""


def match(programs, goals):
    candidates, referrals = [], []
    for program in programs:
        if not any(effect and goal for effect, goal in zip(program.effects, goals)):
            continue
        checks = {"eligibility": program.eligible, "seat": program.seat_confirmed,
                  "access": program.access_confirmed, "nonduplication": program.duplication_clear}
        missing = [name for name, value in checks.items() if value is None]
        blocked = [name for name, value in checks.items() if value is False]
        if program.wait_days is None:
            missing.append("wait")
        if program.out_of_pocket_won is None:
            missing.append("household_cost")
        if blocked or missing:
            referrals.append({"id": program.key, "source": program.source,
                              "status": "blocked" if blocked else "verify", "fields": blocked+missing})
            continue
        candidates.append(Item(program.key, 0, 0, program.effects, travel=program.travel_minutes,
                               source=program.source, alternative=True, exclusive=program.exclusive,
                               wait_days=program.wait_days, actor_cost=program.out_of_pocket_won))
    return tuple(candidates), referrals
