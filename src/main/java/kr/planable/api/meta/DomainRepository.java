package kr.planable.api.meta;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface DomainRepository extends JpaRepository<DomainEntity, String> {

    List<DomainEntity> findAllByOrderBySortOrderAsc();
}
