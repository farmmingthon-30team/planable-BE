# engine — Plan-Able 2.1 계산 엔진 내부 서비스

Spring(api)이 PlanInput 을 엔진 `Case` 로 바꿔 이 서비스의 `POST /solve` 를 부른다.
이 서비스는 compose 내부망에서만 닿고 외부 포트를 열지 않는다. DB 자격증명은 받지 않는다.

```
Caddy(HTTPS) → Spring :8080 ── MySQL :3306
                    └── engine :8000 (이 폴더)
```

## 파일 구분 — 팀 2.1 원본과 새로 쓴 것

### 팀 2.1 원본 (`Plan-Able_2.1_비교코드와_결과.zip` 에서 그대로 꺼냄, 한 줄도 고치지 않음)

| 파일 | 역할 | 서비스 경로에 쓰나 |
|---|---|---|
| `engine.py` (328줄) | 전수탐색 포트폴리오 엔진. `recommend()` · `choices()` | 씀 |
| `welfare.py` | 「먼저 알아볼 제도」를 `Item(price=0, alternative=True)` 로 만드는 `match()` | 씀 |
| `time_budget.py` | 목표 마감·지불 시점 계산(2.1 추가분) | import 대상으로 넣음(지금 `/solve` 는 부르지 않음) |
| `test_time_budget.py` | `time_budget.py` 단위 테스트 7개 | 안 씀. 엔진이 제대로 풀렸는지 확인용 |
| `comparison.json` | 2.0 대 2.1 합성 비교 결과(심사 증거) | 안 씀 |
| `baseline_tests.log` | 2.0 엔진 테스트 12개 실행 기록(심사 증거) | 안 씀 |
| `timing_tests.log` | `test_time_budget.py` 7개 실행 기록(심사 증거) | 안 씀 |
| `README_2.1_원본.md` | 압축 안의 `README.md`. 이 README 와 이름이 겹쳐 이름만 바꿈(내용은 그대로) | 안 씀 |

원본이 바뀌지 않았다는 것은 `SHA256SUMS_2.1_원본` 으로 확인한다(압축에서 꺼낸 직후 계산한 값).

```
shasum -a 256 -c SHA256SUMS_2.1_원본
```

압축에 있었지만 넣지 않은 것: `run.py`(비교 실행 하네스, scipy 를 씀) · `synthetic.py`(합성 자료 생성기).
둘 다 서비스 경로에 없다. 원본 `requirements.txt` 의 `scipy==1.13.1` 도 `run.py` 에서만 쓰여 뺐다.

### planable-BE 에서 새로 쓴 것 (AI 작성, 팀 검토 대상)

| 파일 | 역할 |
|---|---|
| `app.py` | FastAPI 래퍼. `POST /solve` · `GET /health`. 원본은 import 만 한다 |
| `requirements.txt` | 엔진 의존성. 원본에서 `scipy` 를 빼고 `numpy==1.26.4` 만 남김 |
| `requirements-service.txt` | 서비스 실행용(`fastapi`, `uvicorn` + 위 파일) |
| `Dockerfile` | 엔진 컨테이너. 원본 3개와 `app.py` 만 복사 |
| `README.md` | 이 문서 |
| `SHA256SUMS_2.1_원본` | 원본 파일 해시 |

## 팀이 정한 것과 AI 에 맡긴 것

- **팀이 정한 것**: 엔진을 자바로 옮기지 않고 파이썬 그대로 내부 서비스로 띄운다(위 세 로그가 파이썬
  기준 증거라서). 변환(PlanInput → Case)은 규칙이 DB 에 있으므로 Spring 이 한다. 선택지 이름은
  `engine.choices()` 가 내는 이름을 기준으로 한다.
- **AI 에 맡긴 것**: `app.py` 래퍼, Spring 어댑터(`kr.planable.api.plan.PlanAdapter`)의 변환 코드,
  테스트. 어댑터의 가정값은 아래 「변환 가정」에 모았다. 팀 검토가 필요하다.

## API

### `POST /solve`

```json
{ "case": { …engine.Case 필드… }, "programs": [ { …welfare.Program 필드… } ] }
```

- `case` 는 `engine.Case` 의 필드 이름 그대로다(`vouchers[]` 는 `Voucher`, `items[]` 는 `Item`).
- `programs` 가 있으면 `welfare.match(programs, case.goals)` 를 돌려, 확인이 끝난 제도만
  `MAX_PACKAGES`(14) 를 넘지 않는 자리까지 `items` 뒤에 붙인다. 결과에 `welfare` 키
  (`added` · `left_out` · `referrals`)를 더한다.
- 응답은 `engine.recommend(case)` 결과 그대로다(numpy 값만 JSON 값으로 바꿈).
- 엔진이 던지는 `ValueError`(예: `Catalog exceeds 14 packages`)·`TypeError`(모르는 필드) 와
  JSON 형식 오류는 **400** `{"error": {"type", "message"}}` 로 내린다. 500 으로 흘리지 않는다.

### `GET /health`

`{"status": "ok", "policy_version": …, "max_packages": 14}` — compose healthcheck 용.

## 단위 (engine.py 기준)

| 필드 | 단위 | 근거 |
|---|---|---|
| 금액(`price`, `monthly_won`, …) | 원, int | 1행 docstring "Currency = won", `validate()` 가 `type(...) is int` 검사 |
| `care_minutes`, `minimum_care`, `travel` | 분 | 1행 "time = minutes" |
| `care_rate` | **원/시간** | `capacities()`: `(분) * care_rate // 60` = 원, `debit()`: `원 * 60 // care_rate` = 분 |
| `max_bps` | 1/10000 (2000 = 20%) | `MAX_BASIS_POINTS = 2000`, `monthly_won * max_bps // 10000` |
| `effects`, `goals`, `weights` | 4축 실수 | `DOMAINS = (돌봄·일상, 사회참여, 학습·일, 이동)` |

## 로컬 실행 (Docker 없이)

```
python3 -m venv .venv && . .venv/bin/activate
pip install -r requirements-service.txt
python -m unittest discover -p 'test_time_budget.py' -v     # 원본 테스트 7개
uvicorn app:app --host 127.0.0.1 --port 8000
```

## 확인 필요

- `baseline_tests.log` 는 `test_engine.TestEngine` 12개 기록인데, 압축에 `test_engine.py` 가 없어
  이 폴더에서는 다시 돌릴 수 없다. 다시 돌릴 수 있는 것은 `test_time_budget.py` 7개뿐이다.
- `comparison.json` 은 열어 확인했다: 집계 숫자와 합성 시나리오 키(`swim_early` 등), 제공기관 자료의
  **열 이름**(providerName, address 등)만 있고 사람·기관의 실제 값은 없다. README 가 말하는 대로 합성 비교다.
