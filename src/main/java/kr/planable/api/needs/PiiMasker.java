package kr.planable.api.needs;

import org.springframework.stereotype.Component;

import java.util.LinkedHashSet;
import java.util.List;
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
            new Rule("생년월일", Pattern.compile(
                    "(?<!\\d)(19|20)\\d{2}\\s*[.년/-]\\s*"
                            + "\\d{1,2}\\s*[.월/-]\\s*\\d{1,2}(?!\\d)(?:\\s*일)?"
            )),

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

    public MaskResult mask(String text) {

        if (text == null || text.isBlank()) {
            return new MaskResult("", List.of());
        }

        String cleaned = text;
        var removed = new LinkedHashSet<String>();

        for (var rule : RULES) {

            var matcher = rule.pattern().matcher(cleaned);

            if (matcher.find()) {
                cleaned = matcher.replaceAll("[" + rule.kind() + "]");
                removed.add(rule.kind());
            }
        }

        return new MaskResult(cleaned, List.copyOf(removed));
    }
}