# Plan-Able 2.1 재현 패키지

이 패키지는 기존 2.0 엔진 일부, 목표 마감·선결제 계산, 수정 전후 비교 및 집계 결과를 포함한다. 팀 원본이나 마스킹 전 자료·신청 원자료·인증키는 포함하지 않는다. 성과 수치는 합성 비교다. 공개 가격을 읽는 수치 예시는 팀 서비스 폴더의 동일 가공본이 있어야 재계산된다.

    python3 -m venv .venv
    . .venv/bin/activate
    python -m pip install -r requirements.txt
    python -m unittest discover -p 'test_time_budget.py' -v
    python run.py --data-dir "/absolute/path/to/파밍톤 데이터" --out comparison.json

지원 기간은 단월이다. 목표 마감 이후 효과는 기한 내 달성에 반영하지 않는다. 결제·환급이 같은 날이면 결제를 먼저 반영한다. 현금 한도가 있으면 지불 일정 미확정 조합은 추천하지 않는다. 확정된 현금 한도가 없으면 별도 확인 상태를 나타낼 수 있다. 이 참조 코드는 기관의 자격·정원이나 실제 계획 승인을 조회하지 않는다.
