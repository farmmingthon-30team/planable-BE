package kr.planable.api.report;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "report_forms")
public class ReportFormEntity {

    @Id
    @Column(name = "form_version", length = 20)
    private String formVersion;

    @Column(name = "title", length = 100)
    private String title;

    @Column(name = "is_active")
    private boolean active;

    public String getFormVersion() {
        return formVersion;
    }

    public String getTitle() {
        return title;
    }

    public boolean isActive() {
        return active;
    }


}