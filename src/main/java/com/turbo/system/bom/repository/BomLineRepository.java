package com.turbo.system.bom.repository;

import com.turbo.system.bom.entity.BomLine;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BomLineRepository extends JpaRepository<BomLine, Long> {

    List<BomLine> findByParentPartIdOrderByIdAsc(Long parentPartId);

    List<BomLine> findByChildPartId(Long childPartId);

    Optional<BomLine> findByParentPartIdAndChildPartId(Long parentPartId, Long childPartId);

    boolean existsByParentPartIdAndChildPartId(Long parentPartId, Long childPartId);

    long countByChildPartId(Long childPartId);
}
