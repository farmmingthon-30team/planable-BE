# 개인예산 API 5개 연동

응답은 공통 `ApiResponse` 형식을 사용합니다. 성공 시 아래에 나온 필드는 `data`에 들어갑니다. `warnings`와 `meta`는 응답 최상위에 있습니다. `meta.llm_used`는 모델이 고른 표현이 실제 응답에 반영됐을 때만 `true`입니다.

## 용어 사전

`GET /api/meta/glossary?q=전환율`

`q`를 생략하거나 공백으로 보내면 전체 30개 용어를 조회합니다. 일부만 일치해도 검색되며, 검색 결과가 없으면 `items: []`, `total: 0`이 반환됩니다. 수어가 있는 8개 용어의 `sign_video_url`은 국립국어원 사전에서 확인한 HTTPS MP4 주소입니다.

```json
{
  "items": [
    {
      "term": "전환율",
      "plain_text": "기존 지원 중 개인예산으로 옮기는 비율입니다.",
      "sign_video_url": null,
      "source_id": "team_glossary_v1"
    }
  ],
  "total": 1
}
```

## 추천 이유 설명

`POST /api/explain`

`input`에는 `POST /api/plans/options`에 보낸 `PlanInput`을 넣습니다. `option_kind`의 기본값은 `balanced`입니다. 전체 계획은 `mode: "plan"`으로, 선택한 품목은 `mode: "item", service: "fitness"`로 요청합니다. `mode`를 생략하면 `service`가 있는 요청은 품목 설명으로 처리합니다. 선택한 계획이나 품목을 찾을 수 없으면 HTTP 404를 반환합니다.

```json
{
  "title": "운동 추천 이유",
  "summary": "선택한 목표에 맞춰 ‘운동’ 품목을 담았어요.",
  "reasons": ["‘몸 건강’ 영역에서 고른 목표에 맞춰 ‘운동’ 품목을 담았어요.", "이 계획의 월 예산은 466,500원이에요."],
  "cautions": ["운동 비용은 가정한 금액이에요. 실제 금액은 기관에 확인해 주세요."],
  "generated_by": "template"
}
```

`generated_by`는 `llm` 또는 `template`입니다. 서버가 계산한 금액과 돌봄 시간은 `reasons`에 포함됩니다. 모의계산, 돌봄 보호, 가격 가정과 확인 필요 여부는 `cautions`에서 확인합니다.

## 쉬운 문장 변환

`POST /api/easy-text`

```json
{"text":"기존 급여액의 10%를 개인예산으로 전환할 수 있습니다.","level":"easy"}
```

`text`는 500자까지 받을 수 있습니다. `level`은 생략할 수 있으며 `very_easy`도 지원합니다. 응답의 `easy_text`에 변환한 문장, `terms`에 원문에 나온 사전 용어, `generated_by`에 생성 방식, `removed_kinds`에 마스킹한 개인정보 유형이 들어갑니다. 서버에 등록된 표현에 대해 모델이 변환 후보를 고릅니다. 매칭되는 표현이 없거나 모델 응답을 검증할 수 없으면 마스킹한 원문과 관련 용어가 반환됩니다.

## 지출 사전 확인

`POST /api/eligibility/check`

```json
{
  "text":"운동을 위한 수영 강습을 받고 싶어요.",
  "service":"fitness",
  "provider_relation":"non_family",
  "included_in_plan":true,
  "disability_related":true
}
```

`text`와 `service` 중 하나 이상을 보냅니다. `text`는 500자까지 받을 수 있습니다. `provider_relation`은 `family`, `non_family`, `unknown`을 사용할 수 있습니다. 추천을 작성하는 중 사실을 아직 확인하지 못했다면 두 불리언에는 `null`을 보내거나 필드를 생략합니다. `false`는 확인 결과 해당 조건을 만족하지 않는 경우에만 보냅니다.

| `verdict` | 화면 안내 |
|---|---|
| `allowed` | 확인한 조건이 공개 안내의 이용 사례와 일치 |
| `forbidden` | 확인한 지출 목적 또는 사실에 제한 규칙 적용 |
| `conditional` | 예외 인정 여부 또는 필요한 조건 확인 |
| `review_required` | 근거 부족, 모호한 문맥, 규칙 충돌 또는 미확인 근거로 추가 확인 필요 |

모든 판정은 HTTP 200으로 반환됩니다. `title`과 `message`에 요약, `reasons`와 `matched_rules`에 근거, `questions`에 추가 확인 질문, `sources`에 출처가 들어갑니다. `requires_review`는 `conditional` 또는 `review_required`일 때 `true`입니다.

## 계획 수정

`POST /api/plans/revise`

기존 추천의 `input`과 비교할 `option_kind`를 보내고, `commands`에 변경 명령을 순서대로 넣습니다. `option_kind`를 생략하면 `balanced`를 비교합니다.

```json
{
  "option_kind":"balanced",
  "commands":[
    {"type":"SET_RATIO","ratio":15},
    {"type":"FIX_ITEM","service":"fitness"},
    {"type":"SET_PRIORITY","priority":["physical_health","work"]}
  ]
}
```

예시에 기존 `input`을 함께 보내야 합니다. `SET_RATIO`는 같은 비율을 모든 입력 급여에 적용하며 10·15·20을 받습니다. `SET_PRIORITY`는 생활영역 코드 배열을 받으며 빈 배열은 우선순위를 초기화합니다. `FIX_ITEM`, `UNFIX_ITEM`, `EXCLUDE_ITEM`, `INCLUDE_ITEM`은 `service`가 필요합니다. `RESET_LOCKS`는 고정과 제외를 초기화합니다.

응답의 `revised_input`은 다시 수정하거나 세부 계획을 조회할 때 사용할 입력입니다. `options`는 재계산 전체 결과입니다. `before`와 `after`는 선택한 종류의 변경 전후 계획이고, 하나라도 선택지를 만들 수 없으면 해당 계획과 `diff`가 `null`입니다. `diff`는 추가·제거 품목과 변경 후에서 변경 전을 뺀 예산·월 비용·일회성 비용·잔여 예산·줄어드는 돌봄 시간·충족 욕구 수를 반환합니다. 줄어드는 돌봄 시간의 변경량이 양수면 더 많은 시간이 줄어요.

## 지출 사례 평가 재실행

백엔드를 실행하고 전달 자료의 CSV로 평가합니다. 사례에 구조화된 계획 포함 여부, 제공자 관계, 장애 관련 여부가 없어서 지출 문장만 API로 보냅니다. 사례의 과거 허용 기록과 설문 응답은 원자료의 기대값 분포를 확인하는 데 사용합니다.

```shell
python3 scripts/evaluate_eligibility.py /path/to/시험사례_초안.csv --details /tmp/eligibility-results.csv
```

### 2026-12-19 평가 결과

임시 MySQL과 실제 백엔드에서 192건을 실행했습니다. 원자료의 기대 판정과 78건이 일치했습니다. 원자료의 규칙 충돌과 전문가 의견 갈림은 `review_required`로 매핑했습니다.

| 원자료 기대 판정 | `allowed` | `forbidden` | `conditional` | `review_required` |
|---|---:|---:|---:|---:|
| 허용 | 0 | 0 | 2 | 64 |
| 불가 | 0 | 13 | 0 | 36 |
| 조건부 | 0 | 0 | 0 | 9 |
| 확인 필요 | 0 | 1 | 2 | 65 |

- 허용 기대 사례에는 과거 승인 사례가 포함돼 있습니다. 문장만으로는 현재 이용계획과 제공자, 장애 관련성을 확인할 수 없어 64건이 추가 확인으로, 의료비 관련 2건이 조건부로 나왔습니다.
- 불가 기대 사례 중 추가 확인으로 나온 36건에는 자격, 정산, 전환율, 예산 한도와 서울형 사업의 과거 사례가 포함돼 있습니다. 지출 품목과 목적에서 현재의 제한을 확인하기 어려운 문장도 포함돼 있습니다.
- 사례 5의 원자료는 여러 연도의 자료를 대조해 ‘규칙충돌’로 표시했습니다. 백엔드는 2026년 보건복지부 자료의 구매 제한 예시를 적용해 `forbidden`을 반환했습니다. 의료비 충돌 사례 27·28은 2026년 모집 안내에서 예외 가능성을 확인할 수 있어 `conditional`을 반환했습니다.
