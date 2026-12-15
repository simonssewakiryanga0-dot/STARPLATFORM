package com.starplatform.modules.teachers.controller;

import com.starplatform.common.response.ApiResponse;
import com.starplatform.common.response.PageResponse;
import com.starplatform.modules.teachers.dto.TeacherDtos.ChangeTeacherStatusRequest;
import com.starplatform.modules.teachers.dto.TeacherDtos.CreateTeachingAssignmentRequest;
import com.starplatform.modules.teachers.dto.TeacherDtos.RegisterTeacherRequest;
import com.starplatform.modules.teachers.dto.TeacherDtos.TeacherDto;
import com.starplatform.modules.teachers.dto.TeacherDtos.TeachingAssignmentDto;
import com.starplatform.modules.teachers.dto.TeacherDtos.UpdateTeacherRequest;
import com.starplatform.modules.teachers.entity.Teacher;
import com.starplatform.modules.teachers.service.TeacherService;
import com.starplatform.security.StarPrincipal;
import com.starplatform.security.TenantGuard;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.core.io.Resource;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

/**
 * Teacher & teaching assignment endpoints (STAR-API-001 Section 12).
 */
@RestController
@RequestMapping("/api/v1")
@Tag(name = "Teacher Management", description = "Tenant-isolated teacher registration and teaching assignments")
public class TeacherController {

    private final TeacherService teacherService;

    public TeacherController(TeacherService teacherService) {
        this.teacherService = teacherService;
    }

    @GetMapping("/teachers")
    @PreAuthorize("hasAuthority('teacher.read')")
    @Operation(summary = "List and filter teachers in the active school")
    public ResponseEntity<ApiResponse<PageResponse<TeacherDto>>> listTeachers(
            @AuthenticationPrincipal StarPrincipal principal,
            @RequestParam(required = false) Teacher.EmploymentStatus status,
            @RequestParam(required = false) String department,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        int safeSize = Math.min(Math.max(size, 1), 100);
        return ResponseEntity.ok(ApiResponse.ok(
                "Teachers retrieved successfully",
                teacherService.listTeachers(institutionId, status, department, search, PageRequest.of(Math.max(page, 0), safeSize))
        ));
    }

    @PostMapping("/teachers")
    @PreAuthorize("hasAuthority('teacher.create')")
    @Operation(summary = "Register a new teacher (auto-generates Staff ID if omitted)")
    public ResponseEntity<ApiResponse<TeacherDto>> registerTeacher(
            @AuthenticationPrincipal StarPrincipal principal,
            @Valid @RequestBody RegisterTeacherRequest request
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        TeacherDto created = teacherService.registerTeacher(institutionId, request, principal.userId());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Teacher registered successfully", created));
    }

    @GetMapping("/teachers/{id}")
    @PreAuthorize("hasAuthority('teacher.read')")
    @Operation(summary = "View teacher details")
    public ResponseEntity<ApiResponse<TeacherDto>> getTeacher(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID id
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.ok(ApiResponse.ok("Teacher retrieved", teacherService.getTeacher(institutionId, id)));
    }

    @PatchMapping("/teachers/{id}")
    @PreAuthorize("hasAuthority('teacher.create')")
    @Operation(summary = "Update teacher profile")
    public ResponseEntity<ApiResponse<TeacherDto>> updateTeacher(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID id,
            @Valid @RequestBody UpdateTeacherRequest request
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.ok(ApiResponse.ok(
                "Teacher updated successfully",
                teacherService.updateTeacher(institutionId, id, request, principal.userId())
        ));
    }

    @PatchMapping("/teachers/{id}/status")
    @PreAuthorize("hasAuthority('teacher.create')")
    @Operation(summary = "Change teacher employment status")
    public ResponseEntity<ApiResponse<TeacherDto>> changeStatus(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID id,
            @Valid @RequestBody ChangeTeacherStatusRequest request
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.ok(ApiResponse.ok(
                "Teacher status updated",
                teacherService.changeStatus(institutionId, id, request.status(), principal.userId())
        ));
    }

    @PostMapping(value = "/teachers/{id}/photo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('teacher.create')")
    @Operation(summary = "Upload or replace teacher profile photo (JPG, PNG, WebP up to 2 MB)")
    public ResponseEntity<ApiResponse<TeacherDto>> uploadPhoto(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID id,
            @RequestParam("file") MultipartFile file
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.ok(ApiResponse.ok("Teacher photo uploaded", teacherService.uploadPhoto(institutionId, id, file)));
    }

    @GetMapping("/teachers/{id}/photo")
    @PreAuthorize("hasAuthority('teacher.read')")
    @Operation(summary = "Download authorized teacher profile photo")
    public ResponseEntity<Resource> getPhoto(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID id
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        TeacherService.PhotoResource photo = teacherService.loadPhotoResource(institutionId, id);
        return ResponseEntity.ok()
                .contentType(photo.mediaType())
                .body(photo.resource());
    }

    @DeleteMapping("/teachers/{id}/photo")
    @PreAuthorize("hasAuthority('teacher.create')")
    @Operation(summary = "Remove teacher profile photo")
    public ResponseEntity<ApiResponse<TeacherDto>> deletePhoto(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID id
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.ok(ApiResponse.ok(
                "Teacher photo removed",
                teacherService.deletePhoto(institutionId, id, principal.userId())
        ));
    }

    @PostMapping("/teaching-assignments")
    @PreAuthorize("hasAuthority('teacher.assign')")
    @Operation(summary = "Assign a teacher to a class and subject")
    public ResponseEntity<ApiResponse<TeachingAssignmentDto>> createAssignment(
            @AuthenticationPrincipal StarPrincipal principal,
            @Valid @RequestBody CreateTeachingAssignmentRequest request
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        TeachingAssignmentDto created = teacherService.assignTeacher(institutionId, request, principal.userId());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Teaching assignment created", created));
    }

    @GetMapping("/teaching-assignments")
    @PreAuthorize("hasAuthority('teacher.read')")
    @Operation(summary = "List active teaching assignments")
    public ResponseEntity<ApiResponse<List<TeachingAssignmentDto>>> listAssignments(
            @AuthenticationPrincipal StarPrincipal principal,
            @RequestParam(required = false) UUID teacherId
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.ok(ApiResponse.ok(
                "Teaching assignments retrieved",
                teacherService.listAssignments(institutionId, teacherId)
        ));
    }

    @GetMapping("/teachers/{id}/assignments")
    @PreAuthorize("hasAuthority('teacher.read')")
    @Operation(summary = "List assignments for a specific teacher")
    public ResponseEntity<ApiResponse<List<TeachingAssignmentDto>>> listTeacherAssignments(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID id
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.ok(ApiResponse.ok(
                "Teacher assignments retrieved",
                teacherService.listAssignments(institutionId, id)
        ));
    }

    @DeleteMapping("/teaching-assignments/{id}")
    @PreAuthorize("hasAuthority('teacher.assign')")
    @Operation(summary = "End an active teaching assignment (preserves history)")
    public ResponseEntity<ApiResponse<Void>> endAssignment(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID id
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        teacherService.endAssignment(institutionId, id, principal.userId());
        return ResponseEntity.ok(ApiResponse.ok("Teaching assignment ended"));
    }
}
