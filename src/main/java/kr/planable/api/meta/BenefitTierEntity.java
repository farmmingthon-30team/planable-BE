package kr.planable.api.meta;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "benefit_tiers")
public class BenefitTierEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "tier_id")
    private Integer tierId;

    @Column(name = "benefit_code", nullable = false, length = 30)
    private String benefitCode;

    @Column(name = "tier_key", nullable = false, length = 10)
    private String tierKey;

    @Column(name = "hours")
    private Short hours;

    /** hours 의 상태. 활동지원 구간 시간은 고시에 없고 금액÷단가로 계산한 값이라 calculated. */
    @Column(name = "hours_status", length = 10)
    private String hoursStatus;

    /** 종합점수 범위(참고용). 점수로 구간을 역산하지 않는다. */
    @Column(name = "score_range", length = 40)
    private String scoreRange;

    /** 주간활동 확장형 이용자의 조정된 월 한도액(고시 제2025-226호 제2장 제2호 가목). */
    @Column(name = "monthly_krw_extended")
    private Integer monthlyKrwExtended;

    @Column(name = "monthly_krw", nullable = false)
    private Integer monthlyKrw;

    @Column(name = "copay_note", length = 200)
    private String copayNote;

    @Column(name = "status", nullable = false, length = 10)
    private String status;

    @Column(name = "valid_year", nullable = false)
    private Short validYear;

    @Column(name = "source_id", length = 40)
    private String sourceId;

    protected BenefitTierEntity() {
    }

    public Integer getTierId() { return tierId; }
    public String getBenefitCode() { return benefitCode; }
    public String getTierKey() { return tierKey; }
    public Short getHours() { return hours; }
    public String getHoursStatus() { return hoursStatus; }
    public String getScoreRange() { return scoreRange; }
    public Integer getMonthlyKrwExtended() { return monthlyKrwExtended; }
    public Integer getMonthlyKrw() { return monthlyKrw; }
    public String getCopayNote() { return copayNote; }
    public String getStatus() { return status; }
    public Short getValidYear() { return validYear; }
    public String getSourceId() { return sourceId; }
}
