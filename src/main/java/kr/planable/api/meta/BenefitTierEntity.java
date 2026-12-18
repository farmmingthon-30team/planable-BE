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
    public Integer getMonthlyKrw() { return monthlyKrw; }
    public String getCopayNote() { return copayNote; }
    public String getStatus() { return status; }
    public Short getValidYear() { return validYear; }
    public String getSourceId() { return sourceId; }
}
