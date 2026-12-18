package kr.planable.api.needs;

import org.springframework.stereotype.Component;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
public class PiiMasker {

    private record Rule(String kind, Pattern pattern) {
    }

    public record MaskResult(
            String text,
            List<String> removedKinds
    ) {
    }

    private static final Pattern DATE = Pattern.compile(
                    "(?<!\\d)(19|20)\\d{2}\\s*[.년/-]\\s*"
                            + "\\d{1,2}\\s*[.월/-]\\s*\\d{1,2}(?!\\d)(?:\\s*일)?"
            );

    private static final List<Rule> RULES = List.of(

            // 주민등록번호
            new Rule("주민번호", Pattern.compile(
                    "(?<!\\d)\\d{6}\\s*[-–]?\\s*[1-8]\\d{6}(?!\\d)"
            )),

            // 휴대전화
            new Rule("연락처", Pattern.compile(
                    "(?<!\\d)01[016789][\\s.–-]*\\d{3,4}[\\s.–-]*\\d{4}(?!\\d)"
            )),

            // 일반전화
            new Rule("연락처", Pattern.compile(
                    "(?<!\\d)0\\d{1,2}[\\s.–-]+\\d{3,4}[\\s.–-]+\\d{4}(?!\\d)"
            )),

            // 이메일
            new Rule("이메일", Pattern.compile(
                    "[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}"
            )),

            // 생년월일
            new Rule("생년월일", DATE),

            // 상세주소
            new Rule("주소", Pattern.compile(
                    "\\d{1,4}\\s*동\\s*\\d{1,4}\\s*호"
            )),

            // 번지
            new Rule("주소", Pattern.compile(
                    "\\d{1,4}\\s*번지"
            )),

            // 계좌번호
            new Rule("계좌번호", Pattern.compile(
                    "(?<!\\d)\\d{2,6}\\s*-\\s*\\d{2,6}\\s*-\\s*\\d{2,8}(?!\\d)"
            ))
    );

    private static final Pattern NOTICE_DATE_CONTEXT = Pattern.compile(
            "(?:신청\\s*기간|신청\\s*시작일|접수\\s*마감일|신청\\s*마감일|시행일|제출\\s*기한|이용\\s*기간|정산\\s*기한)"
                    + "(?:은|는|이|가)?\\s*[:：]?\\s*(?:(?:19|20)\\d{2}\\s*[.년/-]\\s*"
                    + "\\d{1,2}\\s*[.월/-]\\s*\\d{1,2}\\s*(?:일)?\\s*(?:부터|~|～)\\s*)?$");

    public MaskResult mask(String text) {
        return mask(text, false);
    }

    public MaskResult maskNotice(String text) {
        return mask(text, true);
    }

    private MaskResult mask(String text, boolean preserveNoticeDates) {
        if (text == null || text.isBlank()) {
            return new MaskResult("", List.of());
        }

        String cleaned = text;
        var removed = new LinkedHashSet<String>();
        for (var rule : RULES) {
            var matcher = rule.pattern().matcher(cleaned);
            var result = new StringBuilder();
            while (matcher.find()) {
                if (preserveNoticeDates && DATE.matcher(matcher.group()).matches()
                        && NOTICE_DATE_CONTEXT.matcher(cleaned.substring(0, matcher.start())).find()) {
                    continue;
                }
                matcher.appendReplacement(result, Matcher.quoteReplacement("[" + rule.kind() + "]"));
                removed.add(rule.kind());
            }
            matcher.appendTail(result);
            cleaned = result.toString();
        }
        return new MaskResult(cleaned, List.copyOf(removed));
    }
}
