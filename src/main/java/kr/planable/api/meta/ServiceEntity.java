package kr.planable.api.meta;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;

@Entity
@Table(name = "services")
public class ServiceEntity {

    @Id
    @Column(name = "service_code", length = 40)
    private String serviceCode;

    @Column(name = "label", nullable = false, length = 50)
    private String label;

    @Column(name = "domain_code", nullable = false, length = 30)
    private String domainCode;

    @Column(name = "kind", nullable = false, length = 10)
    private String kind;

    @Column(name = "scope", nullable = false, length = 10)
    private String scope;

    /** 엔진 효과 배율(팀 가정값). 내부용이라 응답에 내보내지 않는다. */
    @Column(name = "eff", nullable = false, precision = 3, scale = 2)
    private BigDecimal eff;

    /** 엔진 이동 효과 배율(팀 가정값). 내부용. */
    @Column(name = "mob", nullable = false, precision = 3, scale = 2)
    private BigDecimal mob;

    /** 6개월 최대 수량. 내부용. */
    @Column(name = "cap", nullable = false)
    private Short cap;

    protected ServiceEntity() {
    }

    public String getServiceCode() { return serviceCode; }
    public String getLabel() { return label; }
    public String getDomainCode() { return domainCode; }
    public String getKind() { return kind; }
    public String getScope() { return scope; }
    public BigDecimal getEff() { return eff; }
    public BigDecimal getMob() { return mob; }
    public Short getCap() { return cap; }
}
