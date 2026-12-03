package com.turbo.system.part.dto;

import jakarta.validation.constraints.Size;

public record PartRevisionRequest(@Size(max = 512) String changeReason) {
}
