package com.turbo.system.identity.dto;

import com.turbo.system.identity.entity.Role;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CreateUserRequest(
        @NotBlank @Size(min = 3, max = 64) @Pattern(regexp = "^[A-Za-z0-9._-]+$",
                message = "用户名只能包含字母、数字、点、下划线和短横线") String username,
        @NotBlank @Email @Size(max = 128) String email,
        @NotBlank @Pattern(regexp = PasswordPolicy.REGEX, message = PasswordPolicy.MESSAGE) String password,
        @Size(max = 64) String displayName,
        @NotNull Role role) {
}
