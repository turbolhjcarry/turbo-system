package com.turbo.system.ecn.service;

import com.turbo.system.common.sequence.SequenceCounter;
import com.turbo.system.common.sequence.SequenceCounterRepository;
import java.time.Year;
import java.time.ZoneOffset;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
public class EcnCodeGenerator {

    private static final String SEQUENCE_NAME = "ECN";

    private final SequenceCounterRepository sequenceCounterRepository;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public String nextCode() {
        int updated = sequenceCounterRepository.increment(SEQUENCE_NAME);
        if (updated != 1) {
            throw new IllegalStateException("ECN sequence counter is not initialized");
        }
        long value = sequenceCounterRepository.findBySeqName(SEQUENCE_NAME)
                .map(SequenceCounter::getCounterValue)
                .orElseThrow(() -> new IllegalStateException("ECN sequence counter is missing"));
        return String.format("ECN-%04d-%04d", Year.now(ZoneOffset.UTC).getValue(), value);
    }
}
