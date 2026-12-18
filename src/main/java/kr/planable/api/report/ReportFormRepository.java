package kr.planable.api.report;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ReportFormRepository extends JpaRepository<ReportFormEntity, String> {

    Optional<ReportFormEntity> findFirstByActiveTrue();

}