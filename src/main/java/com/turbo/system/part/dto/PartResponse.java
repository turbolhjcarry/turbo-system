package com.turbo.system.part.dto;

import com.turbo.system.part.entity.LifecycleState;
import com.turbo.system.part.entity.Part;
import java.time.Instant;

public record PartResponse(
        Long id,
        String partNumber,
        String name,
        String category,
        String description,
        String unit,
        LifecycleState lifecycleState,
        String currentRevision,
        Long ownerId,
        String createdBy,
        Instant createdAt,
        Instant updatedAt,
        boolean editable) {

    public static PartResponse from(Part part) {
        return new PartResponse(
                part.getId(),
                part.getPartNumber(),
                part.getName(),
                part.getCategory(),
                part.getDescription(),
                part.getUnit(),
                part.getLifecycleState(),
                part.getCurrentRevision(),
                part.getOwnerId(),
                part.getCreatedBy(),
                part.getCreatedAt(),
                part.getUpdatedAt(),
                part.isEditable());
    }
}
