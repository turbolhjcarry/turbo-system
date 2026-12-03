package com.turbo.system.ecn.dto;

import com.turbo.system.ecn.entity.EcnPriority;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;

public record EcnUpdateRequest(
        @NotBlank @Size(max = 200) String title,
        @Size(max = 4000) String description,
        EcnPriority priority,
        @NotEmpty @Valid List<EcnItemRequest> items) {
}
