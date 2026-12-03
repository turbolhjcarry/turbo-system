package com.turbo.system.ecn.dto;

import com.turbo.system.ecn.entity.EcnEvent;
import com.turbo.system.ecn.entity.EcnState;
import java.time.Instant;

public record EcnTransitionResponse(
        Long id,
        EcnState fromState,
        EcnState toState,
        EcnEvent event,
        String actor,
        String remark,
        Instant createdAt) {
}
