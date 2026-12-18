package kr.planable.api.meta;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface BenefitTierRepository extends JpaRepository<BenefitTierEntity, Integer> {

    List<BenefitTierEntity> findByValidYearOrderByTierIdAsc(Short validYear);

    Optional<BenefitTierEntity> findByBenefitCodeAndTierKeyAndValidYear(String benefitCode, String tierKey, Short validYear);
}
