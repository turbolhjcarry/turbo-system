package com.turbo.system.common.sequence;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SequenceCounterRepository extends JpaRepository<SequenceCounter, String> {

    Optional<SequenceCounter> findBySeqName(String seqName);

    @Modifying
    @Query("update SequenceCounter s set s.counterValue = s.counterValue + 1 where s.seqName = :seqName")
    int increment(@Param("seqName") String seqName);
}
