package com.turbo.system.ecn.repository;

import com.turbo.system.ecn.entity.EcnAffectedItem;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EcnAffectedItemRepository extends JpaRepository<EcnAffectedItem, Long> {

    List<EcnAffectedItem> findByEcnId(Long ecnId);

    void deleteByEcnId(Long ecnId);

    boolean existsByEcnIdAndPartId(Long ecnId, Long partId);

    long countByPartId(Long partId);
}
