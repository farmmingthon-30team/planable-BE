package kr.planable.api.needs;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "need_keywords")
public class NeedKeywordEntity {

    @Id
    @Column(name = "keyword", length = 40)
    private String keyword;

    @Column(name = "service_code", length = 40)
    private String serviceCode;

    @Column(name = "domain_code", length = 30, nullable = false)
    private String domainCode;

    @Column(name = "weight", nullable = false)
    private Byte weight;

    @Column(name = "source_id", length = 40, nullable = false)
    private String sourceId;

    public String getKeyword() {
        return keyword;
    }

    public String getServiceCode() {
        return serviceCode;
    }

    public String getDomainCode() {
        return domainCode;
    }

    public Byte getWeight() {
        return weight;
    }

    public String getSourceId() {
        return sourceId;
    }
}