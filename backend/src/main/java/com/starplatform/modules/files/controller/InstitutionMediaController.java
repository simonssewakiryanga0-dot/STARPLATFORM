package com.starplatform.modules.files.controller;

import com.starplatform.common.exception.ForbiddenException;
import com.starplatform.infrastructure.storage.LocalFileStorageService;
import com.starplatform.modules.institutions.service.SchoolAdminService;
import com.starplatform.security.StarPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Serves school logos and gallery photos strictly to authorized members of that school
 * (or Super Admin), enforcing STAR-API-001 Section 21.3 (no unrestricted public file URLs).
 */
@RestController
@RequestMapping("/api/v1/institutions/{institutionId}/media")
@Tag(name = "Institution Media", description = "Authorized access to original school logos and photographs")
public class InstitutionMediaController {

    private final SchoolAdminService schoolAdminService;
    private final LocalFileStorageService fileStorageService;

    public InstitutionMediaController(
            SchoolAdminService schoolAdminService,
            LocalFileStorageService fileStorageService
    ) {
        this.schoolAdminService = schoolAdminService;
        this.fileStorageService = fileStorageService;
    }

    @GetMapping("/logo")
    @Operation(summary = "Download authorized school logo")
    public ResponseEntity<Resource> getLogo(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID institutionId
    ) {
        ensureAuthorized(principal, institutionId);
        return serveImage(schoolAdminService.getLogoStorageKey(institutionId));
    }

    @GetMapping("/photos/{photoId}")
    @Operation(summary = "Download authorized school gallery photo")
    public ResponseEntity<Resource> getPhoto(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID institutionId,
            @PathVariable UUID photoId
    ) {
        ensureAuthorized(principal, institutionId);
        return serveImage(schoolAdminService.getPhotoStorageKey(institutionId, photoId));
    }

    private void ensureAuthorized(StarPrincipal principal, UUID institutionId) {
        if (!principal.superAdmin() && !institutionId.equals(principal.institutionId())) {
            throw new ForbiddenException("Cross-institution media access denied");
        }
    }

    private ResponseEntity<Resource> serveImage(String storageKey) {
        Resource resource = fileStorageService.loadAsResource(storageKey);
        MediaType mediaType = MediaType.IMAGE_JPEG;
        if (storageKey.endsWith(".png")) {
            mediaType = MediaType.IMAGE_PNG;
        } else if (storageKey.endsWith(".webp")) {
            mediaType = MediaType.parseMediaType("image/webp");
        }
        return ResponseEntity.ok().contentType(mediaType).body(resource);
    }
}
