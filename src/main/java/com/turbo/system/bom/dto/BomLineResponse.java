package com.turbo.system.bom.dto;

import com.turbo.system.bom.entity.BomLine;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

public record BomLineResponse(
        Long id,
        Long parentPartId,
        Long childPartId,
        BigDecimal quantity,
        String unit,
        Integer findNumber,
        String referenceDesignator,
        LocalDate effectiveFrom,
        LocalDate effectiveTo,
        String createdBy,
        Instant createdAt,
        Instant updatedAt) {

    public static BomLineResponse from(BomLine line) {
        return new BomLineResponse(
                line.getId(),
                line.getParentPartId(),
                line.getChildPartId(),
                line.getQuantity(),
                line.getUnit(),
                line.getFindNumber(),
                line.getReferenceDesignator(),
                line.getEffectiveFrom(),
                line.getEffectiveTo(),
                line.getCreatedBy(),
                line.getCreatedAt(),
                line.getUpdatedAt());
    }
}
