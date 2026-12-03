package com.turbo.system.part.dto;

import com.turbo.system.part.entity.LifecycleState;
import com.turbo.system.part.entity.PartRevision;
import java.time.Instant;

public record PartRevisionResponse(
        Long id,
        String revision,
        LifecycleState state,
        String changeReason,
        Instant releasedAt,
        String createdBy,
        Instant createdAt) {

    public static PartRevisionResponse from(PartRevision revision) {
        return new PartRevisionResponse(
                revision.getId(),
                revision.getRevision(),
                revision.getState(),
                revision.getChangeReason(),
                revision.getReleasedAt(),
                revision.getCreatedBy(),
                revision.getCreatedAt());
    }
}
