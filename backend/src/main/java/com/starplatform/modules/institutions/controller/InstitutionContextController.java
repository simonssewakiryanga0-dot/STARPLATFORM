package com.starplatform.modules.institutions.controller;

import com.starplatform.common.exception.ForbiddenException;
import com.starplatform.common.exception.ResourceNotFoundException;
import com.starplatform.common.response.ApiResponse;
import com.starplatform.modules.auth.dto.InstitutionSummaryDto;
import com.starplatform.modules.institutions.entity.Institution;
import com.starplatform.modules.institutions.repository.InstitutionRepository;
import com.starplatform.security.StarPrincipal;
import com.starplatform.security.TenantContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Provides strictly tenant-isolated institution branding lookup for authenticated school users.
 */
@RestController
@RequestMapping("/api/v1/institutions")
@Tag(name = "Institution Context", description = "Tenant-isolated institution profile access")
public class InstitutionContextController {

    private final InstitutionRepository institutionRepository;

    public InstitutionContextController(InstitutionRepository institutionRepository) {
        this.institutionRepository = institutionRepository;
    }

    @GetMapping("/current")
    @Operation(summary = "Get active institution branding", description = "Returns the authenticated user's own school/institution details")
    public ResponseEntity<ApiResponse<InstitutionSummaryDto>> getCurrentInstitution(
            @AuthenticationPrincipal StarPrincipal principal
    ) {
        UUID institutionId = TenantContext.getInstitutionId();
        if (institutionId == null) {
            throw new ResourceNotFoundException("INSTITUTION_CONTEXT_MISSING", "No active institution context");
        }
        Institution institution = institutionRepository.findById(institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("INSTITUTION_NOT_FOUND", "Institution not found"));
        return ResponseEntity.ok(ApiResponse.ok("Institution details retrieved", InstitutionSummaryDto.from(institution)));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get institution by ID", description = "Permitted only for Super Admin or members of that exact institution")
    public ResponseEntity<ApiResponse<InstitutionSummaryDto>> getInstitutionById(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID id
    ) {
        if (!principal.superAdmin() && !id.equals(principal.institutionId())) {
            throw new ForbiddenException("You cannot access another institution's records");
        }
        Institution institution = institutionRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("INSTITUTION_NOT_FOUND", "Institution not found"));
        return ResponseEntity.ok(ApiResponse.ok("Institution details retrieved", InstitutionSummaryDto.from(institution)));
    }
}
