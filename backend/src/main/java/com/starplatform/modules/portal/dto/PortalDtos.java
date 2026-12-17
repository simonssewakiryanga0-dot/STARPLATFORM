package com.starplatform.modules.portal.dto;

import com.starplatform.modules.academic.dto.AcademicDtos.AcademicPeriodDto;
import com.starplatform.modules.academic.dto.AcademicDtos.AcademicYearDto;
import com.starplatform.modules.attendance.entity.AttendanceSession;
import com.starplatform.modules.examinations.dto.ExaminationDtos.ExaminationDto;
import com.starplatform.modules.finance.entity.StudentPayment;
import com.starplatform.modules.grading.dto.GradingDtos.AssessmentComponentDto;
import com.starplatform.modules.grading.dto.GradingDtos.AssessmentResultDto;
import com.starplatform.modules.library.dto.LibraryDtos.ResourceDto;
import com.starplatform.modules.students.dto.StudentDtos.StudentDto;
import com.starplatform.modules.teachers.dto.TeacherDtos.TeacherDto;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Self-scoped Teacher and Student Portal DTOs.
 * Every portal response is derived strictly from the authenticated StarPrincipal's userId and institutionId.
 */
public final class PortalDtos {

    private PortalDtos() {
    }

    // ==================== TEACHER PORTAL ====================

    public record TeacherAssignmentItemDto(
            UUID id,
            UUID academicUnitId,
            String unitCode,
            String unitName,
            String streamName,
            UUID subjectId,
            String subjectCode,
            String subjectName,
            UUID academicYearId,
            String yearName,
            UUID academicPeriodId,
            String periodName,
            String status,
            long enrolledStudentCount,
            Instant createdAt
    ) {
    }

    public record TeacherRosterStudentDto(
            UUID enrollmentId,
            UUID studentId,
            UUID academicUnitId,
            UUID academicYearId,
            String admissionNumber,
            String firstName,
            String lastName,
            String rollNumber,
            String studentStatus
    ) {
    }

    public record TeacherAttendanceSessionItemDto(
            UUID id,
            UUID academicUnitId,
            String unitLabel,
            UUID academicPeriodId,
            UUID subjectId,
            String subjectLabel,
            LocalDate sessionDate,
            String sessionType,
            String status,
            long totalStudents,
            long presentCount,
            long absentCount,
            long lateCount,
            long excusedCount,
            BigDecimal attendancePercentage,
            Instant createdAt
    ) {
    }

    public record TeacherClassPerformanceItemDto(
            UUID id,
            UUID enrollmentId,
            UUID studentId,
            String studentName,
            String admissionNumber,
            UUID academicUnitId,
            String unitLabel,
            UUID subjectId,
            String subjectCode,
            String subjectName,
            UUID academicPeriodId,
            String periodName,
            BigDecimal totalScore,
            String gradeLabel,
            BigDecimal gradePoints,
            String remarks,
            String passStatus,
            int calculationVersion,
            String status,
            Instant calculatedAt
    ) {
    }

    public record TeacherPortalOverviewDto(
            TeacherDto teacher,
            List<TeacherAssignmentItemDto> assignments,
            List<AcademicYearDto> academicYears,
            List<AcademicPeriodDto> academicPeriods,
            List<TeacherRosterStudentDto> students,
            List<ExaminationDto> examinations,
            List<AssessmentComponentDto> assessmentComponents,
            List<AssessmentResultDto> assessmentResults,
            List<TeacherAttendanceSessionItemDto> attendanceSessions,
            List<TeacherClassPerformanceItemDto> classPerformance
    ) {
    }

    public record TeacherCreateAttendanceSessionRequest(
            @NotNull UUID academicUnitId,
            UUID academicPeriodId,
            UUID subjectId,
            @NotNull LocalDate sessionDate,
            AttendanceSession.SessionType sessionType
    ) {
    }

    // ==================== STUDENT PORTAL ====================

    public record StudentEnrollmentItemDto(
            UUID id,
            UUID academicYearId,
            String yearName,
            String yearStatus,
            UUID academicUnitId,
            String unitCode,
            String unitName,
            String streamName,
            String rollNumber,
            LocalDate enrollmentDate,
            String enrollmentStatus
    ) {
    }

    public record StudentResultItemDto(
            UUID id,
            UUID enrollmentId,
            UUID subjectId,
            String subjectCode,
            String subjectName,
            UUID academicPeriodId,
            String periodName,
            UUID academicYearId,
            String yearName,
            String className,
            BigDecimal totalScore,
            String gradeLabel,
            BigDecimal gradePoints,
            String remarks,
            String passStatus,
            int calculationVersion,
            String status,
            Instant calculatedAt
    ) {
    }

    public record StudentAttendanceRecordItemDto(
            UUID id,
            UUID sessionId,
            LocalDate sessionDate,
            String sessionType,
            String className,
            String subjectName,
            String status,
            String remarks,
            Instant recordedAt
    ) {
    }

    public record StudentAttendanceOverviewDto(
            long totalSessions,
            long presentCount,
            long absentCount,
            long lateCount,
            long excusedCount,
            BigDecimal attendancePercentage,
            List<StudentAttendanceRecordItemDto> records
    ) {
    }

    public record StudentInvoiceItemDto(
            UUID id,
            String invoiceNumber,
            String feeCategory,
            BigDecimal totalAmount,
            BigDecimal amountPaid,
            BigDecimal balance,
            String currencyCode,
            LocalDate dueDate,
            String status,
            boolean overdue,
            Instant createdAt
    ) {
    }

    public record StudentPaymentItemDto(
            UUID id,
            UUID invoiceId,
            String invoiceNumber,
            String feeCategory,
            String receiptNumber,
            BigDecimal amountPaid,
            String currencyCode,
            String paymentMethod,
            LocalDate paymentDate,
            String notes,
            Instant createdAt
    ) {
    }

    public record StudentFinanceOverviewDto(
            BigDecimal totalBilled,
            BigDecimal totalPaid,
            BigDecimal totalBalance,
            String currencyCode,
            List<StudentInvoiceItemDto> invoices,
            List<StudentPaymentItemDto> payments
    ) {
    }

    public record StudentLibraryBorrowingItemDto(
            UUID id,
            UUID resourceId,
            String resourceTitle,
            String author,
            String isbn,
            String resourceType,
            String shelfLocation,
            LocalDate issueDate,
            LocalDate dueDate,
            LocalDate returnDate,
            String returnCondition,
            BigDecimal fineAmount,
            String status,
            boolean overdue,
            long overdueDays,
            String notes
    ) {
    }

    public record StudentLibraryOverviewDto(
            long activeLoansCount,
            long overdueLoansCount,
            BigDecimal totalFinesUgx,
            List<StudentLibraryBorrowingItemDto> borrowings,
            List<ResourceDto> catalog
    ) {
    }

    public record StudentPortalOverviewDto(
            StudentDto student,
            List<StudentEnrollmentItemDto> enrollments,
            List<AcademicPeriodDto> academicPeriods,
            List<StudentResultItemDto> results,
            StudentAttendanceOverviewDto attendance,
            StudentFinanceOverviewDto finance,
            StudentLibraryOverviewDto library
    ) {
    }

    public record SubmitStudentPaymentRequest(
            @NotNull(message = "Invoice is required") UUID invoiceId,
            @NotNull(message = "Payment amount is required") @DecimalMin(value = "1.00", message = "Payment amount must be at least 1 UGX") BigDecimal amount,
            @NotNull(message = "Payment method is required") StudentPayment.PaymentMethod paymentMethod,
            @Size(max = 30) String payerPhone,
            @Size(max = 120) String providerReference,
            @NotBlank(message = "Idempotency key is required") @Size(max = 128) String idempotencyKey,
            @Size(max = 500) String notes
    ) {
    }

    public record StudentPaymentResultDto(
            UUID paymentId,
            UUID institutionId,
            UUID studentId,
            UUID invoiceId,
            String invoiceNumber,
            String receiptNumber,
            BigDecimal amountPaid,
            BigDecimal invoiceBalanceRemaining,
            String invoiceStatus,
            String currencyCode,
            String paymentMethod,
            String payerRole,
            String payerPhone,
            String providerReference,
            String paymentStatus,
            LocalDate paymentDate,
            Instant createdAt,
            boolean idempotentReplay
    ) {
    }
}
