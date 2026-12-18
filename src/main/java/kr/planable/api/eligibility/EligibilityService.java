package kr.planable.api.eligibility;

import kr.planable.api.common.ApiException;
import kr.planable.api.common.ApiWarning;
import kr.planable.api.common.ErrorCode;
import kr.planable.api.eligibility.EligibilityDtos.CheckRequest;
import kr.planable.api.eligibility.EligibilityDtos.CheckResponse;
import kr.planable.api.eligibility.EligibilityDtos.RuleMatch;
import kr.planable.api.eligibility.EligibilityRuleRepository.Rule;
import kr.planable.api.meta.ServiceRepository;
import kr.planable.api.needs.PiiMasker;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;

@Service
public class EligibilityService {

    private static final int MAX_LENGTH = 500;
    private static final String ALLOWED = "allowed";
    private static final String FORBIDDEN = "forbidden";
    private static final String CONDITIONAL = "conditional";
    private static final String REVIEW = "review_required";

    private static final Pattern WHITESPACE = Pattern.compile("(?U)\\s+");
    private static final Pattern CLAUSE = Pattern.compile("[.!?;\\n]|하지만|그런데");
    private static final Pattern INDIRECT = Pattern.compile(
            "금연|끊기|끊으|끊고|중독|예방|치유|피해|아닌|아니고|사고싶지|안사|사지않|없애|제외|말고|않|대신");
    private static final Pattern SPENDING = Pattern.compile(
            "^[)\"'’”]*(?:을|를|에|으로|랑|과|와)?(?:하는데|한다면|비용을|서비스를|데)?"
                    + "(?:구입|구매|사고|사려|살래|사는|사기|비용|지불|내고|내는|납부|갚|보태|쓰고|쓰는|써도|투자|저축|받고|받는|하고|하기)");
    private static final Pattern ALCOHOL_WORD = Pattern.compile("(?<![가-힣])술(?=$|[^가-힣]|[을를이가과와도은는](?![가-힣]))");
    private static final Pattern EXCEPTION = Pattern.compile("장애|특수|유동식|맞춤|예외|개조");

    private final EligibilityRuleRepository rules;
    private final ServiceRepository services;
    private final PiiMasker piiMasker;

    public EligibilityService(EligibilityRuleRepository rules, ServiceRepository services, PiiMasker piiMasker) {
        this.rules = rules;
        this.services = services;
        this.piiMasker = piiMasker;
    }

    public record Result(CheckResponse data, List<ApiWarning> warnings) {
    }

    private record Match(Rule rule, String verdict) {
    }

    private record Clause(String original, String compact) {

        boolean mentions(String term) {
            if (term.startsWith("@")) {
                return false;
            }
            return "술".equals(term) ? ALCOHOL_WORD.matcher(original).find() : compact.contains(term);
        }
    }

    public Result check(CheckRequest request) {
        String service = request.service() == null ? "" : request.service().strip();
        String text = request.text() == null ? "" : request.text();
        if (text.isBlank() && service.isEmpty()) {
            throw new ApiException(ErrorCode.INVALID_INPUT, "지출하려는 품목이나 목적을 적어 주세요", "text");
        }
        if (text.codePointCount(0, text.length()) > MAX_LENGTH) {
            throw new ApiException(ErrorCode.TEXT_TOO_LONG, ErrorCode.TEXT_TOO_LONG.defaultMessage(), "text");
        }
        if (!service.isEmpty() && services.findById(service).filter(item -> service.equals(item.getServiceCode())).isEmpty()) {
            throw new ApiException(ErrorCode.UNSUPPORTED_VALUE, "등록된 품목을 골라 주세요", "service");
        }

        String provider = provider(request.providerRelation());
        var masked = piiMasker.mask(text);
        List<Clause> clauses = clauses(masked.text());
        List<Match> matches = rules.rules().stream()
                .filter(rule -> rule.service() == null || rule.service().equals(service))
                .map(rule -> match(rule, request, provider, clauses))
                .filter(Objects::nonNull)
                .toList();

        String verdict = verdict(matches);
        List<String> reasons = matches.stream().map(m -> m.rule().message()).distinct().toList();
        if (reasons.isEmpty()) {
            reasons = List.of("해당 지출에 적용할 수 있는 근거를 추가로 확인해야 해요.");
        } else if (has(matches, ALLOWED) && has(matches, FORBIDDEN)) {
            var conflict = new ArrayList<>(reasons);
            conflict.add("서로 다른 규칙이 함께 적용돼 담당자의 확인이 필요해요.");
            reasons = List.copyOf(conflict);
        }
        var sources = matches.stream().map(m -> m.rule().source()).filter(Objects::nonNull).distinct().toList();
        var warnings = new ArrayList<ApiWarning>();
        warnings.add(new ApiWarning("PRECHECK_ONLY", "사전 확인 결과예요. 실제 이용은 지자체의 이용계획 심사를 거쳐요."));
        if (!masked.removedKinds().isEmpty()) {
            warnings.add(new ApiWarning("PII_REMOVED", "연락처처럼 보이는 내용은 빼고 읽었어요"));
        }
        var response = new CheckResponse(verdict, title(verdict), message(verdict), reasons,
                matches.stream().map(EligibilityService::toRuleMatch).toList(),
                questions(verdict, request, provider), CONDITIONAL.equals(verdict) || REVIEW.equals(verdict), sources);
        return new Result(response, List.copyOf(warnings));
    }

    /** 욕구 분석은 같은 사전으로 표현을 표시하고 구조화된 사실이 필요한 판정은 지출 확인에서 처리한다. */
    public List<String> reviewMentions(String text) {
        List<Clause> clauses = clauses(text);
        return rules.rules().stream().filter(rule -> rule.service() == null && !ALLOWED.equals(rule.verdict()))
                .flatMap(rule -> rule.terms().stream())
                .filter(term -> !term.startsWith("@"))
                .filter(term -> clauses.stream().anyMatch(clause -> clause.mentions(term)))
                .distinct().toList();
    }

    private static Match match(Rule rule, CheckRequest request, String provider, List<Clause> clauses) {
        boolean fact = rule.terms().stream().anyMatch(term -> matchesFact(term, request, provider));
        var relevant = clauses.stream().filter(clause -> rule.terms().stream().anyMatch(clause::mentions)).toList();
        if (!fact && relevant.isEmpty()) {
            return null;
        }
        if (!rule.confirmed() || rule.source() == null
                || !List.of(ALLOWED, CONDITIONAL, FORBIDDEN).contains(rule.verdict())) {
            return new Match(rule, REVIEW);
        }
        if (fact) {
            return new Match(rule, rule.verdict());
        }
        if (contradictsFacts(rule, request, provider)) {
            return new Match(rule, REVIEW);
        }
        if (ALLOWED.equals(rule.verdict())) {
            boolean complete = Boolean.TRUE.equals(request.includedInPlan()) && Boolean.TRUE.equals(request.disabilityRelated())
                    && "non_family".equals(provider);
            boolean direct = relevant.stream().anyMatch(clause -> !INDIRECT.matcher(clause.compact()).find());
            return new Match(rule, direct ? (complete ? ALLOWED : CONDITIONAL) : REVIEW);
        }
        if (FORBIDDEN.equals(rule.verdict())) {
            boolean direct = relevant.stream().anyMatch(clause -> directExpense(rule, clause));
            if (!direct) {
                return new Match(rule, REVIEW);
            }
        }
        return new Match(rule, rule.verdict());
    }

    private static boolean directExpense(Rule rule, Clause clause) {
        String compact = clause.compact();
        if (INDIRECT.matcher(compact).find()
                || ("living_cost".equals(rule.id()) && EXCEPTION.matcher(compact).find())) {
            return false;
        }
        return rule.terms().stream().filter(clause::mentions).anyMatch(term -> {
            if (term.equals(compact)) {
                return true;
            }
            int end = compact.indexOf(term) + term.length();
            return SPENDING.matcher(compact.substring(end)).find();
        });
    }

    private static boolean contradictsFacts(Rule rule, CheckRequest request, String provider) {
        return switch (rule.id()) {
            case "family_service" -> "non_family".equals(provider);
            case "outside_plan" -> Boolean.TRUE.equals(request.includedInPlan());
            case "unrelated" -> Boolean.TRUE.equals(request.disabilityRelated());
            default -> false;
        };
    }

    private static boolean matchesFact(String term, CheckRequest request, String provider) {
        return switch (term) {
            case "@family" -> "family".equals(provider);
            case "@outside_plan" -> Boolean.FALSE.equals(request.includedInPlan());
            case "@unrelated" -> Boolean.FALSE.equals(request.disabilityRelated());
            default -> false;
        };
    }

    private static String verdict(List<Match> matches) {
        if (has(matches, ALLOWED) && has(matches, FORBIDDEN)) {
            return REVIEW;
        }
        if (has(matches, FORBIDDEN)) {
            return FORBIDDEN;
        }
        if (matches.isEmpty() || has(matches, REVIEW)) {
            return REVIEW;
        }
        if (has(matches, CONDITIONAL)) {
            return CONDITIONAL;
        }
        return has(matches, ALLOWED) ? ALLOWED : REVIEW;
    }

    private static boolean has(List<Match> matches, String verdict) {
        return matches.stream().anyMatch(match -> verdict.equals(match.verdict()));
    }

    private static RuleMatch toRuleMatch(Match match) {
        Rule rule = match.rule();
        return new RuleMatch(rule.id(), rule.category(), rule.categoryLabel(), match.verdict(), rule.message(),
                rule.source() == null ? null : rule.source().sourceId());
    }

    private static List<Clause> clauses(String text) {
        return CLAUSE.splitAsStream(text.toLowerCase(Locale.ROOT))
                .filter(clause -> !clause.isBlank())
                .map(clause -> new Clause(clause, WHITESPACE.matcher(clause).replaceAll("")))
                .toList();
    }

    private static String provider(String value) {
        if (value == null || value.isBlank()) {
            return "unknown";
        }
        return switch (value.strip().toLowerCase(Locale.ROOT)) {
            case "family", "가족" -> "family";
            case "non_family", "other", "가족아님", "기관" -> "non_family";
            case "self", "unknown", "본인", "모름" -> "unknown";
            default -> throw new ApiException(ErrorCode.UNSUPPORTED_VALUE, "제공자 관계를 확인해 주세요", "provider_relation");
        };
    }

    private static List<String> questions(String verdict, CheckRequest request, String provider) {
        if (ALLOWED.equals(verdict) || FORBIDDEN.equals(verdict)) {
            return List.of();
        }
        var questions = new ArrayList<String>();
        if (request.includedInPlan() == null) {
            questions.add("현재 이용계획에 들어 있는 지출인가요?");
        }
        if (request.disabilityRelated() == null) {
            questions.add("장애나 이용 목표와 어떤 관련이 있나요?");
        }
        if ("unknown".equals(provider)) {
            questions.add("가족이 직접 제공하는 서비스인가요?");
        }
        return List.copyOf(questions);
    }

    private static String title(String verdict) {
        return switch (verdict) {
            case ALLOWED -> "이용 가능한 항목으로 확인돼요";
            case FORBIDDEN -> "지원하기 어려운 항목이에요";
            case CONDITIONAL -> "몇 가지 조건을 확인해야 해요";
            default -> "담당자에게 확인해 주세요";
        };
    }

    private static String message(String verdict) {
        return switch (verdict) {
            case ALLOWED -> "알려 주신 조건이 공개 안내의 이용 사례와 맞아요.";
            case FORBIDDEN -> "알려 주신 조건에 적용되는 지출 제한이 있어요.";
            case CONDITIONAL -> "아래 조건을 확인한 뒤 이용할 수 있는지 판단해 주세요.";
            default -> "현재 정보만으로는 지원 여부를 확정하기 어려워요.";
        };
    }
}
