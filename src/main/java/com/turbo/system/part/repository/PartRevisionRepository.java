package com.turbo.system.part.repository;

import com.turbo.system.part.entity.PartRevision;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PartRevisionRepository extends JpaRepository<PartRevision, Long> {

    List<PartRevision> findByPartIdOrderByCreatedAtDesc(Long partId);

    boolean existsByPartIdAndRevision(Long partId, String revision);
}
