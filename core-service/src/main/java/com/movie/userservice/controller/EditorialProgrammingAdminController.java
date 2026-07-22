package com.movie.userservice.controller;

import com.movie.userservice.dto.request.EditorialPlacementRequest;
import com.movie.userservice.dto.response.ApiResponse;
import com.movie.userservice.dto.response.EditorialPlacementResponse;
import com.movie.userservice.service.EditorialProgrammingService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/admin/programming")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class EditorialProgrammingAdminController {

    private final EditorialProgrammingService programmingService;

    @GetMapping("/placements")
    public ResponseEntity<ApiResponse<List<EditorialPlacementResponse>>> list(
            @RequestParam(defaultValue = "HERO") String placementType,
            @RequestParam(defaultValue = "home-hero") String placementKey
    ) {
        return ResponseEntity.ok(ApiResponse.success(programmingService.list(placementType, placementKey), "Success"));
    }

    @PostMapping("/placements")
    public ResponseEntity<ApiResponse<EditorialPlacementResponse>> create(
            @Valid @RequestBody EditorialPlacementRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.success(programmingService.create(request), "Placement created"));
    }

    @PutMapping("/placements/{placementId}")
    public ResponseEntity<ApiResponse<EditorialPlacementResponse>> update(
            @PathVariable UUID placementId,
            @Valid @RequestBody EditorialPlacementRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.success(programmingService.update(placementId, request), "Placement updated"));
    }

    @DeleteMapping("/placements/{placementId}")
    public ResponseEntity<ApiResponse<Void>> disable(
            @PathVariable UUID placementId,
            @RequestBody Map<String, String> body
    ) {
        programmingService.disable(placementId, body.get("reason"));
        return ResponseEntity.ok(ApiResponse.success(null, "Placement disabled"));
    }
}
