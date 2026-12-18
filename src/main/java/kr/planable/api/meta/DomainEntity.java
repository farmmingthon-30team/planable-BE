package kr.planable.api.meta;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "domains")
public class DomainEntity {

    @Id
    @Column(name = "domain_code", length = 30)
    private String domainCode;

    @Column(name = "label", nullable = false, length = 30)
    private String label;

    @Column(name = "icon", length = 10)
    private String icon;

    @Column(name = "sort_order", nullable = false)
    private Byte sortOrder;

    /** 엔진 4축 투영값. 내부용이라 응답에 내보내지 않는다. */
    @Column(name = "engine_axis", nullable = false)
    private Byte engineAxis;

    protected DomainEntity() {
    }

    public String getDomainCode() { return domainCode; }
    public String getLabel() { return label; }
    public String getIcon() { return icon; }
    public Byte getSortOrder() { return sortOrder; }
    public Byte getEngineAxis() { return engineAxis; }
}
