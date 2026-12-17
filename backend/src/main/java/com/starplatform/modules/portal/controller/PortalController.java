package com.starplatform.modules.portal.controller;

import com.starplatform.common.response.ApiResponse;
import com.starplatform.infrastructure.storage.LocalFileStorageService;
import com.starplatform.modules.attendance.dto.AttendanceDtos.AttendanceSessionDto;
import com.starplatform.modules.attendance.dto.AttendanceDtos.AttendanceSummaryDto;
import com.starplatform.modules.attendance.dto.AttendanceDtos.SubmitAttendanceBatchRequest;
import com.starplatform.modules.grading.dto.GradingDtos.AssessmentResultDto;
import com.starplatform.modules.grading.dto.GradingDtos.EnterMarksRequest;
import com.starplatform.modules.portal.dto.PortalDtos.StudentPaymentResultDto;
import com.starplatform.modules.portal.dto.PortalDtos.StudentPortalOverviewDto;
import com.starplatform.modules.portal.dto.PortalDtos.SubmitStudentPaymentRequest;
import com.starplatform.modules.portal.dto.PortalDtos.TeacherCreateAttendanceSessionRequest;
import com.starplatform.modules.portal.dto.PortalDtos.TeacherPortalOverviewDto;
import com.starplatform.modules.portal.service.StudentPortalService;
import com.starplatform.modules.portal.service.TeacherPortalService;
import com.starplatform.security.StarPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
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

import java.util.UUID;

/**
 * Self-scoped Teacher & Student Portal endpoints.
 * Identity (teacherId / studentId) is strictly derived from the authenticated JWT principal
 * and never accepted from the browser.
 */
@RestController
@RequestMapping("/api/v1/portal")
@Tag(name = "Teacher & Student Portals", description = "JWT-scoped self-service endpoints for signed-in teachers and students")
public class PortalController {

    private final TeacherPortalService teacherPortalService;
    private final StudentPortalService studentPortalService;
    private final LocalFileStorageService fileStorageService;

    public PortalController(
            TeacherPortalService teacherPortalService,
            StudentPortalService studentPortalService,
            LocalFileStorageService fileStorageService
    ) {
        this.teacherPortalService = teacherPortalService;
        this.studentPortalService = studentPortalService;
        this.fileStorageService = fileStorageService;
    }

    // ==================== TEACHER PORTAL ====================

    @GetMapping("/teacher/me")
    @PreAuthorize("hasAnyRole('TEACHER', 'LECTURER', 'INSTRUCTOR')")
    @Operation(summary = "Load live Teacher Portal overview scoped strictly to the signed-in teacher's assignments")
    public ResponseEntity<ApiResponse<TeacherPortalOverviewDto>> getTeacherOverview(
            @AuthenticationPrincipal StarPrincipal principal
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Teacher portal data retrieved",
                teacherPortalService.getOverview(principal)
        ));
    }

    @PostMapping("/teacher/me/attendance/sessions")
    @PreAuthorize("hasAnyRole('TEACHER', 'LECTURER', 'INSTRUCTOR') and hasAuthority('attendance.record')")
    @Operation(summary = "Create an attendance session for one of the signed-in teacher's assigned classes")
    public ResponseEntity<ApiResponse<AttendanceSessionDto>> createTeacherAttendanceSession(
            @AuthenticationPrincipal StarPrincipal principal,
            @Valid @RequestBody TeacherCreateAttendanceSessionRequest request
    ) {
        AttendanceSessionDto created = teacherPortalService.createAttendanceSession(principal, request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Attendance session created", created));
    }

    @PostMapping("/teacher/me/attendance/sessions/{sessionId}/records")
    @PreAuthorize("hasAnyRole('TEACHER', 'LECTURER', 'INSTRUCTOR') and hasAuthority('attendance.record')")
    @Operation(summary = "Submit attendance records for an assigned class session")
    public ResponseEntity<ApiResponse<AttendanceSummaryDto>> submitTeacherAttendanceRecords(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID sessionId,
            @Valid @RequestBody SubmitAttendanceBatchRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Attendance records saved",
                teacherPortalService.submitAttendanceRecords(principal, sessionId, request)
        ));
    }

    @GetMapping("/teacher/me/attendance/sessions/{sessionId}")
    @PreAuthorize("hasAnyRole('TEACHER', 'LECTURER', 'INSTRUCTOR') and hasAuthority('attendance.record')")
    @Operation(summary = "View attendance session summary for an assigned class")
    public ResponseEntity<ApiResponse<AttendanceSummaryDto>> getTeacherAttendanceSessionSummary(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID sessionId
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Attendance summary retrieved",
                teacherPortalService.getAttendanceSessionSummary(principal, sessionId)
        ));
    }

    @PostMapping("/teacher/me/marks")
    @PreAuthorize("hasAnyRole('TEACHER', 'LECTURER', 'INSTRUCTOR') and hasAuthority('marks.enter')")
    @Operation(summary = "Enter marks for a student in the signed-in teacher's assigned class and subject")
    public ResponseEntity<ApiResponse<AssessmentResultDto>> enterTeacherMarks(
            @AuthenticationPrincipal StarPrincipal principal,
            @Valid @RequestBody EnterMarksRequest request
    ) {
        AssessmentResultDto saved = teacherPortalService.enterMarks(principal, request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Marks saved", saved));
    }

    // ==================== STUDENT PORTAL ====================

    @GetMapping("/student/me")
    @PreAuthorize("hasRole('STUDENT')")
    @Operation(summary = "Load live Student Portal overview scoped strictly to the signed-in student")
    public ResponseEntity<ApiResponse<StudentPortalOverviewDto>> getStudentOverview(
            @AuthenticationPrincipal StarPrincipal principal
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Student portal data retrieved",
                studentPortalService.getOverview(principal)
        ));
    }

    @GetMapping("/student/me/report-card/pdf")
    @PreAuthorize("hasRole('STUDENT')")
    @Operation(summary = "Download the signed-in student's own official PDF Report Card")
    public ResponseEntity<byte[]> downloadOwnReportCardPdf(
            @AuthenticationPrincipal StarPrincipal principal,
            @RequestParam(required = false) UUID enrollmentId,
            @RequestParam(required = false) UUID academicPeriodId
    ) {
        StudentPortalService.GeneratedDocument doc = studentPortalService.generateOwnReportCardPdf(
                principal, enrollmentId, academicPeriodId);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + doc.filename() + "\"")
                .body(doc.content());
    }

    @PostMapping("/student/me/payments")
    @PreAuthorize("hasRole('STUDENT')")
    @Operation(summary = "Submit a full or partial UGX fee payment for one of the signed-in student's own invoices (idempotent)")
    public ResponseEntity<ApiResponse<StudentPaymentResultDto>> submitOwnPayment(
            @AuthenticationPrincipal StarPrincipal principal,
            @Valid @RequestBody SubmitStudentPaymentRequest request
    ) {
        StudentPaymentResultDto result = studentPortalService.submitOwnPayment(principal, request);
        HttpStatus status = result.idempotentReplay() ? HttpStatus.OK : HttpStatus.CREATED;
        String msg = result.idempotentReplay()
                ? "Duplicate submission prevented — existing payment receipt returned"
                : "Fee payment recorded successfully";
        return ResponseEntity.status(status).body(ApiResponse.ok(msg, result));
    }

    @GetMapping("/student/me/finance/payments/{paymentId}/receipt/pdf")
    @PreAuthorize("hasRole('STUDENT')")
    @Operation(summary = "Download the signed-in student's own official PDF Fee Payment Receipt")
    public ResponseEntity<byte[]> downloadOwnPaymentReceiptPdf(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID paymentId
    ) {
        StudentPortalService.GeneratedDocument doc = studentPortalService.generateOwnPaymentReceiptPdf(
                principal, paymentId);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"" + doc.filename() + "\"")
                .body(doc.content());
    }

    @GetMapping("/student/me/photo")
    @PreAuthorize("hasRole('STUDENT')")
    @Operation(summary = "Download the signed-in student's own profile photo")
    public ResponseEntity<Resource> getOwnStudentPhoto(
            @AuthenticationPrincipal StarPrincipal principal
    ) {
        String storageKey = studentPortalService.getOwnPhotoStorageKey(principal);
        Resource resource = fileStorageService.loadAsResource(storageKey);
        return ResponseEntity.ok()
                .contentType(fileStorageService.detectMediaType(storageKey))
                .body(resource);
    }
}
