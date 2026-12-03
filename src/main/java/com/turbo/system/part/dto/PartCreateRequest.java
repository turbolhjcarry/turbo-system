package com.turbo.system.part.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record PartCreateRequest(
        @NotBlank
        @Pattern(regexp = "^[A-Za-z0-9._-]{3,64}$", message = "物料编码只能包含字母、数字、点、下划线和横线，长度 3-64")
        String partNumber,

        @NotBlank
        @Size(max = 128)
        String name,

        @NotBlank
        @Size(max = 32)
        String category,

        @Size(max = 512)
        String description,

        @Size(max = 16)
        String unit) {
}
