#!/usr/bin/env python3
"""Run the handoff CSV against a running local Plan-Able API."""
import argparse
from collections import Counter
import csv
import json
from pathlib import Path
from urllib.request import Request, urlopen


def expected_verdict(label):
    if label == "허용":
        return "allowed"
    if label == "불가":
        return "forbidden"
    if label.startswith("조건부"):
        return "conditional"
    if label == "규칙충돌" or label.startswith("의견갈림"):
        return "review_required"
    raise ValueError(f"Unknown evaluation label: {label}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("cases", type=Path, help="Path to 시험사례_초안.csv")
    parser.add_argument("--base-url", default="http://127.0.0.1:8080", help="API base URL")
    parser.add_argument("--details", type=Path, help="Optional CSV with IDs, verdicts and matched rule IDs")
    args = parser.parse_args()
    endpoint = args.base_url.rstrip("/") + "/api/eligibility/check"
    matrix = Counter()
    details = []
    with args.cases.open(encoding="utf-8-sig", newline="") as source:
        for case in csv.DictReader(source):
            # The handoff CSV supplies no structured plan, provider or disability-relevance answers.
            request = Request(endpoint, json.dumps({"text": case["욕구문장"]}).encode(),
                              headers={"Content-Type": "application/json"}, method="POST")
            with urlopen(request, timeout=10) as response:
                result = json.load(response)
            if not result["success"]:
                raise ValueError(f"API returned an error for case {case['번호']}")
            data = result["data"]
            expected = expected_verdict(case["기대판정"])
            actual = data["verdict"]
            matrix[expected, actual] += 1
            details.append((case["번호"], case["범주"], expected, actual,
                            "|".join(rule["rule_id"] for rule in data["matched_rules"])))

    print(f"Cases: {len(details)} | exact label matches: {sum(n for (e, a), n in matrix.items() if e == a)}")
    verdicts = ["allowed", "forbidden", "conditional", "review_required"]
    print("expected\\actual," + ",".join(verdicts))
    for expected in verdicts:
        print(expected + "," + ",".join(str(matrix[expected, actual]) for actual in verdicts))
    if args.details:
        with args.details.open("w", encoding="utf-8", newline="") as target:
            writer = csv.writer(target)
            writer.writerow(["case_id", "category", "expected", "actual", "rule_ids"])
            writer.writerows(details)


if __name__ == "__main__":
    main()
