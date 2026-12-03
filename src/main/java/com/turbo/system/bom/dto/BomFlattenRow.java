package com.turbo.system.bom.dto;

import java.math.BigDecimal;

public record BomFlattenRow(
        Long partId,
        String partNumber,
        String name,
        BigDecimal totalQuantity,
        String unit) {
}
