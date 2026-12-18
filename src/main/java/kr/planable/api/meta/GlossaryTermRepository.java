package kr.planable.api.meta;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface GlossaryTermRepository extends JpaRepository<GlossaryTermEntity, String> {

    List<GlossaryTermEntity> findAllByOrderByTermAsc();

    List<GlossaryTermEntity> findByTermContainingOrderByTermAsc(String term);
}
