package kr.planable.api.meta;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ServiceRepository extends JpaRepository<ServiceEntity, String> {

    List<ServiceEntity> findAllByOrderByServiceCodeAsc();
}
