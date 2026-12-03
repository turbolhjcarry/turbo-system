package com.turbo.system.part.dto;

import jakarta.validation.constraints.Size;

public record PartUpdateRequest(
        @Size(max = 128) String name,
        @Size(max = 32) String category,
        @Size(max = 512) String description,
        @Size(max = 16) String unit) {
}
