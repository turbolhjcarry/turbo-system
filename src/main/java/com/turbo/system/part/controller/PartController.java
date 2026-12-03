package com.turbo.system.part.controller;

import com.turbo.system.common.api.ApiResponse;
import com.turbo.system.common.api.PageResponse;
import com.turbo.system.part.dto.PartCreateRequest;
import com.turbo.system.part.dto.PartResponse;
import com.turbo.system.part.dto.PartRevisionRequest;
import com.turbo.system.part.dto.PartRevisionResponse;
import com.turbo.system.part.dto.PartTransitionRequest;
import com.turbo.system.part.dto.PartUpdateRequest;
import com.turbo.system.part.entity.LifecycleState;
import com.turbo.system.part.service.PartService;
import jakarta.validation.Valid;
import java.util.List;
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
@RequestMapping("/api/v1/parts")
@RequiredArgsConstructor
public class PartController {

    private final PartService partService;

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN','ENGINEER')")
    public ResponseEntity<ApiResponse<PartResponse>> create(@Valid @RequestBody PartCreateRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(partService.create(request)));
    }

    @GetMapping("/{id}")
    public ApiResponse<PartResponse> get(@PathVariable Long id) {
        return ApiResponse.ok(partService.getById(id));
    }

    @GetMapping("/by-number/{partNumber}")
    public ApiResponse<PartResponse> getByNumber(@PathVariable String partNumber) {
        return ApiResponse.ok(partService.getByPartNumber(partNumber));
    }

    @GetMapping
    public ApiResponse<PageResponse<PartResponse>> search(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) LifecycleState state,
            @RequestParam(required = false) String category,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(PageResponse.of(partService.search(keyword, state, category, page, size)));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN','ENGINEER')")
    public ApiResponse<PartResponse> update(@PathVariable Long id,
                                             @Valid @RequestBody PartUpdateRequest request) {
        return ApiResponse.ok(partService.update(id, request));
    }

    @PostMapping("/{id}/transitions")
    @PreAuthorize("hasAnyRole('ADMIN','ENGINEER')")
    public ApiResponse<PartResponse> transition(@PathVariable Long id,
                                                 @Valid @RequestBody PartTransitionRequest request) {
        return ApiResponse.ok(partService.transition(id, request.targetState()));
    }

    @PostMapping("/{id}/revisions")
    @PreAuthorize("hasAnyRole('ADMIN','ENGINEER')")
    public ApiResponse<PartResponse> revise(@PathVariable Long id,
                                             @RequestBody(required = false) PartRevisionRequest request) {
        return ApiResponse.ok(partService.revise(id, request));
    }

    @GetMapping("/{id}/revisions")
    public ApiResponse<List<PartRevisionResponse>> revisions(@PathVariable Long id) {
        return ApiResponse.ok(partService.revisions(id));
    }
}
