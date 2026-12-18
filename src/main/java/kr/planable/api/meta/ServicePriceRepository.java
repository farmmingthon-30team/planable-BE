package kr.planable.api.meta;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ServicePriceRepository extends JpaRepository<ServicePriceEntity, Integer> {

    List<ServicePriceEntity> findAllByOrderByPriceIdAsc();
}
