package kr.planable.api.meta;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDate;

@Entity
@Table(name = "service_prices")
public class ServicePriceEntity {

    @Id
    @Column(name = "price_id")
    private Integer priceId;

    @Column(name = "service_code", nullable = false, length = 40)
    private String serviceCode;

    @Column(name = "unit", nullable = false, length = 10)
    private String unit;

    @Column(name = "amount_krw")
    private Integer amountKrw;

    @Column(name = "range_min_krw")
    private Integer rangeMinKrw;

    @Column(name = "range_max_krw")
    private Integer rangeMaxKrw;

    @Column(name = "price_status", nullable = false, length = 10)
    private String priceStatus;

    @Column(name = "basis_note", length = 200)
    private String basisNote;

    @Column(name = "source_id", length = 40)
    private String sourceId;

    @Column(name = "valid_from")
    private LocalDate validFrom;

    protected ServicePriceEntity() {
    }

    public Integer getPriceId() { return priceId; }
    public String getServiceCode() { return serviceCode; }
    public String getUnit() { return unit; }
    public Integer getAmountKrw() { return amountKrw; }
    public Integer getRangeMinKrw() { return rangeMinKrw; }
    public Integer getRangeMaxKrw() { return rangeMaxKrw; }
    public String getPriceStatus() { return priceStatus; }
    public String getBasisNote() { return basisNote; }
    public String getSourceId() { return sourceId; }
    public LocalDate getValidFrom() { return validFrom; }
}
