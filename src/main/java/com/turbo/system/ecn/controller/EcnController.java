package com.turbo.system.ecn.controller;

import com.turbo.system.common.api.ApiResponse;
import com.turbo.system.common.api.PageResponse;
import com.turbo.system.common.audit.Audited;
import com.turbo.system.common.security.SecurityUtils;
import com.turbo.system.ecn.dto.EcnCreateRequest;
import com.turbo.system.ecn.dto.EcnResponse;
import com.turbo.system.ecn.dto.EcnSummaryResponse;
import com.turbo.system.ecn.dto.EcnTransitionRequest;
import com.turbo.system.ecn.dto.EcnUpdateRequest;
import com.turbo.system.ecn.entity.EcnPriority;
import com.turbo.system.ecn.entity.EcnState;
import com.turbo.system.ecn.service.EcnService;
import com.turbo.system.ecn.service.EcnWorkflowService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/ecns")
@RequiredArgsConstructor
public class EcnController {

    private final EcnService ecnService;
    private final EcnWorkflowService workflowService;

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN','ENGINEER')")
    @Audited(action = "ECN_CREATE", entityType = "ECN")
    public ResponseEntity<ApiResponse<EcnResponse>> create(@Valid @RequestBody EcnCreateRequest request) {
        EcnResponse response = ecnService.create(request, SecurityUtils.currentUser());
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(response));
    }

    @GetMapping
    public ApiResponse<PageResponse<EcnSummaryResponse>> list(
            @RequestParam(required = false) EcnState state,
            @RequestParam(required = false) EcnPriority priority,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Long requesterId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(ecnService.search(state, priority, keyword, requesterId, page, size));
    }

    @GetMapping("/{id}")
    public ApiResponse<EcnResponse> detail(@PathVariable Long id) {
        return ApiResponse.ok(ecnService.get(id));
    }

    @PutMapping("/{id}")
    @Audited(action = "ECN_TRANSITION", entityType = "ECN")
    public ApiResponse<EcnResponse> update(@PathVariable Long id, @Valid @RequestBody EcnUpdateRequest request) {
        return ApiResponse.ok(ecnService.update(id, request, SecurityUtils.currentUser()));
    }

    @PostMapping("/{id}/transitions")
    @Audited(action = "ECN_TRANSITION", entityType = "ECN")
    public ApiResponse<EcnResponse> transition(@PathVariable Long id,
            @Valid @RequestBody EcnTransitionRequest request) {
        return ApiResponse.ok(workflowService.transition(id, request, SecurityUtils.currentUser()));
    }
}
