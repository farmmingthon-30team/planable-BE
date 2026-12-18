package kr.planable.api.eligibility;

import kr.planable.api.eligibility.EligibilityDtos.Source;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public class EligibilityRuleRepository {

    record Rule(String id, String category, String categoryLabel, String service, List<String> terms,
                String verdict, boolean confirmed, String message, Source source) {
    }

    private final JdbcTemplate jdbc;

    public EligibilityRuleRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    List<Rule> rules() {
        return jdbc.query("""
                SELECT r.rule_id, r.category_code, c.label, r.service_code, r.match_pattern,
                       r.verdict, r.rule_status, r.message, s.source_id, s.title, s.url
                FROM eligibility_rules r
                LEFT JOIN forbidden_categories c ON c.category_code = r.category_code
                LEFT JOIN sources s ON s.source_id = COALESCE(r.source_id, c.source_id)
                ORDER BY r.rule_id
                """, (rs, row) -> new Rule(rs.getString("rule_id"), rs.getString("category_code"),
                rs.getString("label"), rs.getString("service_code"), List.of(rs.getString("match_pattern").split("\\|")),
                rs.getString("verdict"), "confirmed".equals(rs.getString("rule_status")), rs.getString("message"),
                rs.getString("source_id") == null ? null
                        : new Source(rs.getString("source_id"), rs.getString("title"), rs.getString("url"))));
    }
}
