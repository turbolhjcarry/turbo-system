package com.turbo.system.ecn.dto;

import com.turbo.system.ecn.entity.ChangeType;

public record EcnItemResponse(
        Long id,
        Long partId,
        String partNumber,
        String partName,
        ChangeType changeType,
        String note) {
}
