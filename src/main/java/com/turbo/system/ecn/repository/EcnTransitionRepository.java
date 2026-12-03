package com.turbo.system.ecn.repository;

import com.turbo.system.ecn.entity.EcnTransition;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EcnTransitionRepository extends JpaRepository<EcnTransition, Long> {

    List<EcnTransition> findByEcnIdOrderByCreatedAtAsc(Long ecnId);
}
