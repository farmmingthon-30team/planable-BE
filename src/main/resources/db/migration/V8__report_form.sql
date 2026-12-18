INSERT INTO sources
(source_id, title, load_method, collected_at)
VALUES
    ('team_report_form_v1',
     'Plan-Able 팀 작성 이용계획서 서식 v1',
     'batch',
     '2026-12-19');
INSERT INTO report_forms
(form_version, title, sections_json, is_active, source_id)
VALUES
    (
        '2026-team-v1',
        '개인예산 이용계획서(초안)',
        '{
          "form_version": "v1",
          "title": "개인예산 이용계획서",
          "is_draft": true,
          "notice": "이 계획은 초안이에요. 지원위원회와 합의해야 쓸 수 있어요.",
          "form_source": "자체 구성. 보건복지부 시범사업 운영지침의 실제 서식은 아직 확인하지 못했다. 서식을 구하면 form_version 을 올려 교체한다.",
          "sections": [
            {
              "no": 1,
              "title": "나에 대해",
              "fields": [
                {
                  "label": "이름",
                  "write_by_hand": true,
                  "note": "받지도 저장하지도 않는다. 종이에 직접 쓴다"
                },
                {
                  "label": "생년월일",
                  "write_by_hand": true
                },
                {
                  "label": "장애인등록번호",
                  "write_by_hand": true
                },
                {
                  "label": "장애 유형",
                  "from": "input.profile.disability_types"
                },
                {
                  "label": "장애 정도",
                  "from": "input.profile.severity"
                },
                {
                  "label": "나이대",
                  "from": "input.profile.age_group"
                },
                {
                  "label": "사는 곳",
                  "from": "input.profile.sido + sigungu"
                },
                {
                  "label": "이 계획을 쓴 사람",
                  "from": "input.entered_by",
                  "note": "self 면 「본인」, 그 밖이면 「대신 적음」"
                }
              ]
            },
            {
              "no": 2,
              "title": "지금 받고 있는 지원",
              "note": "바우처마다 한 줄. input.benefits 를 그대로 편다",
              "fields": [
                {
                  "label": "급여 종류",
                  "from": "benefits[].type",
                  "note": "코드가 아니라 한글 이름으로"
                },
                {
                  "label": "구간",
                  "from": "benefits[].tier"
                },
                {
                  "label": "월 급여액",
                  "from": "benefits[].monthly_benefit_krw"
                },
                {
                  "label": "조정 내용",
                  "from": "benefits[].adjustments",
                  "note": "주간활동 확장형·가족 활동지원사. 조정이 있으면 감산 전 금액도 같이 보여 준다"
                },
                {
                  "label": "금액 근거",
                  "from": "budget_basis",
                  "note": "example 이면 「예시 금액」, estimated 면 「추정」, user_entered 면 「직접 입력」"
                }
              ]
            },
            {
              "no": 3,
              "title": "개인예산으로 옮기는 금액",
              "fields": [
                {
                  "label": "전환 비율",
                  "from": "ratio",
                  "note": "10·15·20% 중 하나. 0% 면 이 계획서를 만들지 않는다"
                },
                {
                  "label": "한 달 개인예산",
                  "from": "budget_krw"
                },
                {
                  "label": "6개월 합계",
                  "from": "six_months 전개 합계"
                },
                {
                  "label": "줄어드는 활동지원 시간",
                  "from": "care_minutes_lost_display",
                  "note": "30분 단위로 반올림해서 「월 27시간」처럼"
                },
                {
                  "label": "꼭 남기기로 한 돌봄 시간",
                  "from": "constraints.min_care_minutes",
                  "note": "적었을 때만"
                }
              ]
            },
            {
              "no": 4,
              "title": "필요한 도움",
              "note": "욕구마다 한 줄. 우선순위 차례로",
              "fields": [
                {
                  "label": "무엇이 필요한가",
                  "from": "needs[].label"
                },
                {
                  "label": "생활 영역",
                  "from": "needs[].domain"
                },
                {
                  "label": "이 계획에 담겼나",
                  "from": "items 와 맞춰 봄",
                  "draft": true,
                  "note": "담겼으면 「수영을 담았어요」, 못 담았으면 그 까닭"
                },
                {
                  "label": "채움 정도",
                  "from": "fill_rate",
                  "draft": true
                }
              ]
            },
            {
              "no": 5,
              "title": "확인해 주세요",
              "note": "계산이 기대고 있는 가정과 주의. 이게 있어야 합의할 때 다툼이 없다",
              "fields": [
                {
                  "label": "금액을 어떻게 잡았나",
                  "from": "items[].assumption"
                },
                {
                  "label": "값을 아직 확인 못 한 품목",
                  "from": "items[].price_status 가 estimated·unknown 인 것"
                },
                {
                  "label": "제공기관을 못 찾은 품목",
                  "from": "items[].not_found"
                },
                {
                  "label": "시범지역 여부",
                  "from": "warnings 의 NOT_PILOT_REGION",
                  "note": "시범지역이 아니면 「모의계산이며 실제 신청·승인·선정과는 관계없어요」"
                },
                {
                  "label": "그 밖의 알림",
                  "from": "warnings"
                }
              ]
            }
          ],
          "budget_table": {
            "period_months": 6,
            "note": "items 를 한 줄씩. 일회성은 첫 달에만 든다",
            "columns": [
              {
                "key": "service",
                "label": "무엇에",
                "from": "items[].label"
              },
              {
                "key": "plan",
                "label": "어떻게",
                "from": "items[].frequency",
                "note": "「6개월 동안 12회」처럼"
              },
              {
                "key": "unit_price_krw",
                "label": "한 번에",
                "from": "items[].unit_price_krw"
              },
              {
                "key": "amount_krw",
                "label": "6개월 합계",
                "from": "items[].monthly_krw × 6 + one_time_krw"
              },
              {
                "key": "goal_link",
                "label": "어떤 바람에",
                "from": "items[].why 의 need 라벨",
                "draft": true
              },
              {
                "key": "where",
                "label": "어디서",
                "from": "items[].resources 첫 칸",
                "note": "못 찾았으면 「직접 알아봐요」"
              }
            ],
            "totals": [
              {
                "key": "total_krw",
                "label": "쓸 돈 합계"
              },
              {
                "key": "budget_total_krw",
                "label": "6개월 개인예산"
              },
              {
                "key": "remaining_krw",
                "label": "남는 돈",
                "note": "남으면 다음 달로 넘어간다는 설명을 붙인다"
              }
            ]
          },
          "appendix": [
            {
              "key": "other_programs_first",
              "title": "먼저 알아볼 다른 지원",
              "note": "개인예산을 쓰지 않고도 받을 수 있는 것"
            },
            {
              "key": "local_support",
              "title": "우리 지역에서 더 볼 것"
            },
            {
              "key": "sources",
              "title": "자료 출처",
              "note": "자료 이름·기관·확인한 날"
            }
          ],
          "empty_state": {
            "status": "no_budget",
            "notice": "기존 급여를 그대로 쓰는 쪽을 골랐어요. 계획서는 만들지 않아요.",
            "note": "모든 바우처 비율이 0일 때. 400 이 아니라 200 으로 돌려준다"
          }
        }',
        TRUE,
        'team_report_form_v1'
    );