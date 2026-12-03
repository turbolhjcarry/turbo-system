package com.turbo.system.ecn.dto;

import com.turbo.system.ecn.entity.EcnPriority;
import com.turbo.system.ecn.entity.EcnState;
import java.time.Instant;
import java.util.List;

public record EcnResponse(
        Long id,
        String code,
        String title,
        String description,
        EcnState state,
        EcnPriority priority,
        Long requesterId,
        String requesterName,
        Long assigneeId,
        String assigneeName,
        Instant submittedAt,
        Instant decidedAt,
        Instant implementedAt,
        Instant createdAt,
        Instant updatedAt,
        long version,
        List<EcnItemResponse> items,
        List<EcnTransitionResponse> transitions) {
}
