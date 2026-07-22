package com.movie.userservice.controller;

import com.movie.userservice.dto.request.CloudinarySignatureRequest;
import com.movie.userservice.dto.response.ApiResponse;
import com.movie.userservice.dto.response.CloudinarySignatureResponse;
import com.movie.userservice.service.CloudinaryMediaService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/media")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class MediaAdminController {

    private final CloudinaryMediaService cloudinaryMediaService;

    @PostMapping("/signature")
    public ResponseEntity<ApiResponse<CloudinarySignatureResponse>> createSignature(
            @Valid @RequestBody CloudinarySignatureRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.success(
                cloudinaryMediaService.createUploadSignature(
                        request.purpose() != null ? request.purpose() : request.resourceType(),
                        request.maxHeight()
                ),
                "Upload signature created"
        ));
    }
}
