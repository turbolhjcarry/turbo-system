package com.turbo.system.identity.controller;

import com.turbo.system.common.api.ApiResponse;
import com.turbo.system.common.api.PageResponse;
import com.turbo.system.identity.dto.CreateUserRequest;
import com.turbo.system.identity.dto.UpdateEnabledRequest;
import com.turbo.system.identity.dto.UpdateRoleRequest;
import com.turbo.system.identity.dto.UserResponse;
import com.turbo.system.identity.service.UserService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/users")
@PreAuthorize("hasRole('ADMIN')")
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<UserResponse> create(@Valid @RequestBody CreateUserRequest request) {
        return ApiResponse.ok(userService.create(request));
    }

    @GetMapping
    public ApiResponse<PageResponse<UserResponse>> list(@RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(userService.list(page, size));
    }

    @PatchMapping("/{id}/role")
    public ApiResponse<UserResponse> updateRole(@PathVariable Long id, @Valid @RequestBody UpdateRoleRequest request) {
        return ApiResponse.ok(userService.updateRole(id, request.role()));
    }

    @PatchMapping("/{id}/enabled")
    public ApiResponse<UserResponse> updateEnabled(@PathVariable Long id,
            @Valid @RequestBody UpdateEnabledRequest request) {
        return ApiResponse.ok(userService.updateEnabled(id, request.enabled()));
    }
}
