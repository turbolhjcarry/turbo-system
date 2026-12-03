package com.turbo.system.bom.controller;

import com.turbo.system.bom.dto.BomFlattenRow;
import com.turbo.system.bom.dto.BomLineCreateRequest;
import com.turbo.system.bom.dto.BomLineResponse;
import com.turbo.system.bom.dto.BomLineUpdateRequest;
import com.turbo.system.bom.dto.BomTreeNode;
import com.turbo.system.bom.dto.WhereUsedRow;
import com.turbo.system.bom.service.BomService;
import com.turbo.system.common.api.ApiResponse;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class BomController {

    private final BomService bomService;

    @PostMapping("/parts/{parentId}/bom")
    @PreAuthorize("hasAnyRole('ADMIN','ENGINEER')")
    public ResponseEntity<ApiResponse<BomLineResponse>> createLine(
            @PathVariable Long parentId,
            @Valid @RequestBody BomLineCreateRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok(bomService.createLine(parentId, request)));
    }

    @PutMapping("/bom-lines/{id}")
    @PreAuthorize("hasAnyRole('ADMIN','ENGINEER')")
    public ApiResponse<BomLineResponse> updateLine(@PathVariable Long id,
                                                   @Valid @RequestBody BomLineUpdateRequest request) {
        return ApiResponse.ok(bomService.updateLine(id, request));
    }

    @DeleteMapping("/bom-lines/{id}")
    @PreAuthorize("hasAnyRole('ADMIN','ENGINEER')")
    public ResponseEntity<Void> deleteLine(@PathVariable Long id) {
        bomService.deleteLine(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/parts/{id}/bom/tree")
    public ApiResponse<BomTreeNode> tree(@PathVariable Long id,
                                         @RequestParam(defaultValue = "10") int maxDepth) {
        return ApiResponse.ok(bomService.tree(id, maxDepth));
    }

    @GetMapping("/parts/{id}/bom/flatten")
    public ApiResponse<List<BomFlattenRow>> flatten(@PathVariable Long id,
                                                    @RequestParam(defaultValue = "20") int maxDepth) {
        return ApiResponse.ok(bomService.flatten(id, maxDepth));
    }

    @GetMapping("/parts/{id}/where-used")
    public ApiResponse<List<WhereUsedRow>> whereUsed(@PathVariable Long id,
                                                     @RequestParam(defaultValue = "true") boolean recursive,
                                                     @RequestParam(defaultValue = "10") int maxDepth) {
        return ApiResponse.ok(bomService.whereUsed(id, recursive, maxDepth));
    }
}
