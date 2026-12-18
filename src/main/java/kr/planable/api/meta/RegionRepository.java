package kr.planable.api.meta;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface RegionRepository extends JpaRepository<RegionEntity, String> {

    List<RegionEntity> findAllByOrderBySigunguCodeAsc();

    List<RegionEntity> findBySidoOrderBySigunguCodeAsc(String sido);

    Optional<RegionEntity> findBySidoAndSigungu(String sido, String sigungu);

    /** 시도 이름을 시군구 코드 순서(행정 순서)로 중복 없이. */
    @Query("select r.sido from RegionEntity r group by r.sido order by min(r.sigunguCode)")
    List<String> findSidoList();
}
