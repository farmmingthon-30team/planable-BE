package kr.planable.api.meta;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "benefit_types")
public class BenefitTypeEntity {

    @Id
    @Column(name = "benefit_code", length = 30)
    private String benefitCode;

    @Column(name = "label", nullable = false, length = 50)
    private String label;

    @Column(name = "max_ratio", nullable = false)
    private Byte maxRatio;

    @Column(name = "unit_name", nullable = false, length = 10)
    private String unitName;

    @Column(name = "unit_price_krw")
    private Integer unitPriceKrw;

    /** confirmed / estimated / unknown. 단가가 고시값인지 가정값인지. */
    @Column(name = "unit_price_status", nullable = false, length = 10)
    private String unitPriceStatus;

    /** 단가 근거 또는 가정 설명. */
    @Column(name = "unit_price_note", length = 200)
    private String unitPriceNote;

    @Column(name = "source_id", length = 40)
    private String sourceId;

    protected BenefitTypeEntity() {
    }

    public String getBenefitCode() { return benefitCode; }
    public String getLabel() { return label; }
    public Byte getMaxRatio() { return maxRatio; }
    public String getUnitName() { return unitName; }
    public Integer getUnitPriceKrw() { return unitPriceKrw; }
    public String getUnitPriceStatus() { return unitPriceStatus; }
    public String getUnitPriceNote() { return unitPriceNote; }
    public String getSourceId() { return sourceId; }
}
