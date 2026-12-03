package com.turbo.system.ecn.repository;

import com.turbo.system.ecn.entity.Ecn;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface EcnRepository extends JpaRepository<Ecn, Long>, JpaSpecificationExecutor<Ecn> {

    Optional<Ecn> findByCode(String code);

    boolean existsByCode(String code);
}
