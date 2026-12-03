package com.turbo.system.ecn.dto;

import com.turbo.system.ecn.entity.ChangeType;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record EcnItemRequest(
        @NotNull Long partId,
        @NotNull ChangeType changeType,
        @Size(max = 255) String note) {
}
