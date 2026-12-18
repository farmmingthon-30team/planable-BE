package kr.planable.api.meta;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;

@Entity
@Table(name = "regions")
public class RegionEntity {

    @Id
    @Column(name = "sigungu_code", length = 5, columnDefinition = "char(5)")
    private String sigunguCode;

    @Column(name = "sido", nullable = false, length = 20)
    private String sido;

    @Column(name = "sigungu", nullable = false, length = 30)
    private String sigungu;

    @Column(name = "centroid_lat", precision = 9, scale = 6)
    private BigDecimal centroidLat;

    @Column(name = "centroid_lng", precision = 9, scale = 6)
    private BigDecimal centroidLng;

    @Column(name = "is_pilot", nullable = false)
    private boolean pilot;

    @Column(name = "program_level", nullable = false)
    private boolean programLevel;

    /** confirmed / review. 시군구 코드가 행정표준코드와 다를 수 있는 곳은 review. */
    @Column(name = "code_status", nullable = false, length = 10)
    private String codeStatus;

    protected RegionEntity() {
    }

    public RegionEntity(String sigunguCode, String sido, String sigungu, boolean pilot, boolean programLevel) {
        this.sigunguCode = sigunguCode;
        this.sido = sido;
        this.sigungu = sigungu;
        this.pilot = pilot;
        this.programLevel = programLevel;
        this.codeStatus = "confirmed";
    }

    public String getSigunguCode() { return sigunguCode; }
    public String getSido() { return sido; }
    public String getSigungu() { return sigungu; }
    public BigDecimal getCentroidLat() { return centroidLat; }
    public BigDecimal getCentroidLng() { return centroidLng; }
    public boolean isPilot() { return pilot; }
    public boolean isProgramLevel() { return programLevel; }
    public String getCodeStatus() { return codeStatus; }
}
