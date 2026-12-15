package com.starplatform.modules.students.controller;

import com.starplatform.common.response.ApiResponse;
import com.starplatform.common.response.PageResponse;
import com.starplatform.modules.students.dto.StudentDtos.ChangeStudentStatusRequest;
import com.starplatform.modules.students.dto.StudentDtos.CreateEnrollmentRequest;
import com.starplatform.modules.students.dto.StudentDtos.EnrollmentDto;
import com.starplatform.modules.students.dto.StudentDtos.RegisterStudentRequest;
import com.starplatform.modules.students.dto.StudentDtos.StudentDto;
import com.starplatform.modules.students.dto.StudentDtos.UpdateStudentRequest;
import com.starplatform.modules.students.entity.Student;
import com.starplatform.modules.students.service.StudentService;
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
 * Student registration, profile management, and enrollment endpoints (STAR-API-001 Section 11).
 */
@RestController
@RequestMapping("/api/v1")
@Tag(name = "Student Management", description = "Tenant-isolated student registration, profiles, and enrollments")
public class StudentController {

    private final StudentService studentService;

    public StudentController(StudentService studentService) {
        this.studentService = studentService;
    }

    @GetMapping("/students")
    @PreAuthorize("hasAuthority('student.read')")
    @Operation(summary = "List and search students in the active school")
    public ResponseEntity<ApiResponse<PageResponse<StudentDto>>> listStudents(
            @AuthenticationPrincipal StarPrincipal principal,
            @RequestParam(required = false) Student.Status status,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        int safeSize = Math.min(Math.max(size, 1), 100);
        return ResponseEntity.ok(ApiResponse.ok(
                "Students retrieved successfully",
                studentService.listStudents(institutionId, status, search, PageRequest.of(Math.max(page, 0), safeSize))
        ));
    }

    @PostMapping("/students")
    @PreAuthorize("hasAuthority('student.create')")
    @Operation(summary = "Register a new student (auto-generates Admission Number if omitted)")
    public ResponseEntity<ApiResponse<StudentDto>> registerStudent(
            @AuthenticationPrincipal StarPrincipal principal,
            @Valid @RequestBody RegisterStudentRequest request
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        StudentDto created = studentService.registerStudent(institutionId, request, principal.userId());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Student registered successfully", created));
    }

    @GetMapping("/students/{id}")
    @PreAuthorize("hasAuthority('student.read')")
    @Operation(summary = "View student details")
    public ResponseEntity<ApiResponse<StudentDto>> getStudent(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID id
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.ok(ApiResponse.ok("Student retrieved", studentService.getStudent(institutionId, id)));
    }

    @PatchMapping("/students/{id}")
    @PreAuthorize("hasAuthority('student.update')")
    @Operation(summary = "Update student profile details")
    public ResponseEntity<ApiResponse<StudentDto>> updateStudent(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID id,
            @Valid @RequestBody UpdateStudentRequest request
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.ok(ApiResponse.ok(
                "Student updated successfully",
                studentService.updateStudent(institutionId, id, request, principal.userId())
        ));
    }

    @PatchMapping("/students/{id}/status")
    @PreAuthorize("hasAuthority('student.update')")
    @Operation(summary = "Change student status (ACTIVE, ON_LEAVE, GRADUATED, TRANSFERRED, INACTIVE)")
    public ResponseEntity<ApiResponse<StudentDto>> changeStatus(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID id,
            @Valid @RequestBody ChangeStudentStatusRequest request
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.ok(ApiResponse.ok(
                "Student status updated",
                studentService.changeStatus(institutionId, id, request.status(), principal.userId())
        ));
    }

    @PostMapping(value = "/students/{id}/photo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('student.update')")
    @Operation(summary = "Upload or replace student profile photo (JPG, PNG, WebP up to 2 MB)")
    public ResponseEntity<ApiResponse<StudentDto>> uploadPhoto(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID id,
            @RequestParam("file") MultipartFile file
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.ok(ApiResponse.ok(
                "Student photo uploaded",
                studentService.uploadPhoto(institutionId, id, file, principal.userId())
        ));
    }

    @GetMapping("/students/{id}/photo")
    @PreAuthorize("hasAuthority('student.read')")
    @Operation(summary = "Download authorized student profile photo")
    public ResponseEntity<Resource> getPhoto(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID id
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        StudentService.PhotoResource photo = studentService.loadPhotoResource(institutionId, id);
        return ResponseEntity.ok()
                .contentType(photo.mediaType())
                .body(photo.resource());
    }

    @DeleteMapping("/students/{id}/photo")
    @PreAuthorize("hasAuthority('student.update')")
    @Operation(summary = "Remove student profile photo")
    public ResponseEntity<ApiResponse<StudentDto>> deletePhoto(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID id
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.ok(ApiResponse.ok(
                "Student photo removed",
                studentService.deletePhoto(institutionId, id, principal.userId())
        ));
    }

    @PostMapping("/enrollments")
    @PreAuthorize("hasAuthority('student.update')")
    @Operation(summary = "Enroll a student into a class/programme for an academic year")
    public ResponseEntity<ApiResponse<EnrollmentDto>> enrollStudent(
            @AuthenticationPrincipal StarPrincipal principal,
            @Valid @RequestBody CreateEnrollmentRequest request
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        EnrollmentDto created = studentService.enrollStudent(institutionId, request, principal.userId());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Student enrolled successfully", created));
    }

    @GetMapping("/students/{id}/enrollments")
    @PreAuthorize("hasAuthority('student.read')")
    @Operation(summary = "View student enrollment history")
    public ResponseEntity<ApiResponse<List<EnrollmentDto>>> listEnrollments(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID id
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.ok(ApiResponse.ok(
                "Student enrollments retrieved",
                studentService.listStudentEnrollments(institutionId, id)
        ));
    }
}
