package com.starplatform.modules.attendance.controller;

import com.starplatform.common.response.ApiResponse;
import com.starplatform.modules.attendance.dto.AttendanceDtos.AttendanceSessionDto;
import com.starplatform.modules.attendance.dto.AttendanceDtos.AttendanceSummaryDto;
import com.starplatform.modules.attendance.dto.AttendanceDtos.CreateAttendanceSessionRequest;
import com.starplatform.modules.attendance.dto.AttendanceDtos.StudentAttendanceHistoryDto;
import com.starplatform.modules.attendance.dto.AttendanceDtos.SubmitAttendanceBatchRequest;
import com.starplatform.modules.attendance.service.AttendanceService;
import com.starplatform.security.StarPrincipal;
import com.starplatform.security.TenantGuard;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Attendance management endpoints (STAR-API-001 Section 16).
 */
@RestController
@RequestMapping("/api/v1")
@Tag(name = "Attendance Management", description = "Class/subject attendance registers, summaries, and student history")
public class AttendanceController {

    private final AttendanceService attendanceService;

    public AttendanceController(AttendanceService attendanceService) {
        this.attendanceService = attendanceService;
    }

    @PostMapping("/attendance/sessions")
    @PreAuthorize("hasAuthority('attendance.record')")
    @Operation(summary = "Create an attendance session")
    public ResponseEntity<ApiResponse<AttendanceSessionDto>> createSession(
            @AuthenticationPrincipal StarPrincipal principal,
            @Valid @RequestBody CreateAttendanceSessionRequest request
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Attendance session created", attendanceService.createSession(institutionId, request, principal.userId())));
    }

    @GetMapping("/attendance/sessions")
    @PreAuthorize("hasAuthority('attendance.record')")
    @Operation(summary = "List attendance sessions (optionally filtered by date)")
    public ResponseEntity<ApiResponse<List<AttendanceSessionDto>>> listSessions(
            @AuthenticationPrincipal StarPrincipal principal,
            @RequestParam(required = false) LocalDate date
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.ok(ApiResponse.ok("Attendance sessions retrieved", attendanceService.listSessions(institutionId, date)));
    }

    @PostMapping("/attendance/sessions/{id}/records")
    @PreAuthorize("hasAuthority('attendance.record')")
    @Operation(summary = "Submit or update student attendance records for a session")
    public ResponseEntity<ApiResponse<AttendanceSummaryDto>> submitRecords(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID id,
            @Valid @RequestBody SubmitAttendanceBatchRequest request
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.ok(ApiResponse.ok(
                "Attendance records saved",
                attendanceService.submitRecords(institutionId, id, request, principal.userId())
        ));
    }

    @GetMapping("/attendance/sessions/{id}")
    @PreAuthorize("hasAuthority('attendance.record')")
    @Operation(summary = "View session attendance summary and percentages")
    public ResponseEntity<ApiResponse<AttendanceSummaryDto>> getSessionSummary(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID id
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.ok(ApiResponse.ok("Attendance summary retrieved", attendanceService.getSessionSummary(institutionId, id)));
    }

    @GetMapping("/students/{id}/attendance")
    @PreAuthorize("hasAnyAuthority('attendance.record', 'student.read')")
    @Operation(summary = "View attendance history and percentage for a student")
    public ResponseEntity<ApiResponse<StudentAttendanceHistoryDto>> getStudentAttendance(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID id
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.ok(ApiResponse.ok("Student attendance retrieved", attendanceService.getStudentAttendance(institutionId, id)));
    }
}
