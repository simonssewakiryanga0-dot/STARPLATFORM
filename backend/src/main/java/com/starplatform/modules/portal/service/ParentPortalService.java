package com.starplatform.modules.portal.service;

import com.starplatform.common.exception.BusinessValidationException;
import com.starplatform.common.exception.ConflictException;
import com.starplatform.common.exception.ForbiddenException;
import com.starplatform.common.exception.ResourceNotFoundException;
import com.starplatform.infrastructure.storage.LocalFileStorageService;
import com.starplatform.modules.academic.dto.AcademicDtos.AcademicPeriodDto;
import com.starplatform.modules.academic.entity.AcademicPeriod;
import com.starplatform.modules.academic.entity.AcademicUnit;
import com.starplatform.modules.academic.entity.AcademicYear;
import com.starplatform.modules.academic.entity.Subject;
import com.starplatform.modules.academic.repository.AcademicPeriodRepository;
import com.starplatform.modules.academic.repository.AcademicUnitRepository;
import com.starplatform.modules.academic.repository.AcademicYearRepository;
import com.starplatform.modules.academic.repository.SubjectRepository;
import com.starplatform.modules.attendance.entity.AttendanceRecord;
import com.starplatform.modules.attendance.entity.AttendanceSession;
import com.starplatform.modules.attendance.repository.AttendanceRecordRepository;
import com.starplatform.modules.attendance.repository.AttendanceSessionRepository;
import com.starplatform.modules.attendance.service.AttendanceService;
import com.starplatform.modules.audit.entity.AuditLog;
import com.starplatform.modules.audit.service.AuditService;
import com.starplatform.modules.auth.dto.InstitutionSummaryDto;
import com.starplatform.modules.finance.entity.StudentInvoice;
import com.starplatform.modules.finance.entity.StudentPayment;
import com.starplatform.modules.finance.repository.StudentInvoiceRepository;
import com.starplatform.modules.finance.repository.StudentPaymentRepository;
import com.starplatform.modules.finance.service.FinanceService;
import com.starplatform.modules.grading.entity.CalculatedResult;
import com.starplatform.modules.grading.repository.CalculatedResultRepository;
import com.starplatform.modules.institutions.entity.Institution;
import com.starplatform.modules.institutions.repository.InstitutionRepository;
import com.starplatform.modules.library.entity.BookBorrowing;
import com.starplatform.modules.library.entity.LibraryResource;
import com.starplatform.modules.library.repository.BookBorrowingRepository;
import com.starplatform.modules.library.repository.LibraryResourceRepository;
import com.starplatform.modules.portal.dto.ParentPortalDtos.ParentLinkedStudentDto;
import com.starplatform.modules.portal.dto.ParentPortalDtos.ParentPaymentResultDto;
import com.starplatform.modules.portal.dto.ParentPortalDtos.ParentPortalOverviewDto;
import com.starplatform.modules.portal.dto.ParentPortalDtos.SubmitParentPaymentRequest;
import com.starplatform.modules.portal.dto.PortalDtos.StudentAttendanceOverviewDto;
import com.starplatform.modules.portal.dto.PortalDtos.StudentAttendanceRecordItemDto;
import com.starplatform.modules.portal.dto.PortalDtos.StudentEnrollmentItemDto;
import com.starplatform.modules.portal.dto.PortalDtos.StudentInvoiceItemDto;
import com.starplatform.modules.portal.dto.PortalDtos.StudentLibraryBorrowingItemDto;
import com.starplatform.modules.portal.dto.PortalDtos.StudentLibraryOverviewDto;
import com.starplatform.modules.portal.dto.PortalDtos.StudentPaymentItemDto;
import com.starplatform.modules.portal.dto.PortalDtos.StudentResultItemDto;
import com.starplatform.modules.portal.entity.ParentStudentLink;
import com.starplatform.modules.portal.repository.ParentStudentLinkRepository;
import com.starplatform.modules.reports.service.ReportCardService;
import com.starplatform.modules.students.dto.StudentDtos.StudentDto;
import com.starplatform.modules.students.entity.Enrollment;
import com.starplatform.modules.students.entity.Student;
import com.starplatform.modules.students.repository.EnrollmentRepository;
import com.starplatform.modules.students.repository.StudentRepository;
import com.starplatform.security.StarPrincipal;
import com.starplatform.security.TenantGuard;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Strictly tenant-isolated, parent-scoped service powering the Parent Portal.
 * A parent can ONLY view branding, student photos, enrollments, results, report card PDFs,
 * attendance history, invoices, payments, receipts, and library loans
 * for students explicitly linked to their account within the same school.
 */
@Service
public class ParentPortalService {

    private static final BigDecimal PASS_THRESHOLD = new BigDecimal("50");

    private final ParentStudentLinkRepository linkRepository;
    private final InstitutionRepository institutionRepository;
    private final StudentRepository studentRepository;
    private final EnrollmentRepository enrollmentRepository;
    private final AcademicUnitRepository academicUnitRepository;
    private final AcademicYearRepository academicYearRepository;
    private final StudentInvoiceRepository invoiceRepository;
    private final StudentPaymentRepository paymentRepository;
    private final FinanceService financeService;
    private final LocalFileStorageService fileStorageService;
    private final AuditService auditService;
    private final AcademicPeriodRepository academicPeriodRepository;
    private final SubjectRepository subjectRepository;
    private final CalculatedResultRepository calculatedResultRepository;
    private final AttendanceRecordRepository attendanceRecordRepository;
    private final AttendanceSessionRepository attendanceSessionRepository;
    private final BookBorrowingRepository borrowingRepository;
    private final LibraryResourceRepository libraryResourceRepository;
    private final ReportCardService reportCardService;

    public ParentPortalService(
            ParentStudentLinkRepository linkRepository,
            InstitutionRepository institutionRepository,
            StudentRepository studentRepository,
            EnrollmentRepository enrollmentRepository,
            AcademicUnitRepository academicUnitRepository,
            AcademicYearRepository academicYearRepository,
            StudentInvoiceRepository invoiceRepository,
            StudentPaymentRepository paymentRepository,
            FinanceService financeService,
            LocalFileStorageService fileStorageService
    ) {
        this(linkRepository, institutionRepository, studentRepository, enrollmentRepository,
                academicUnitRepository, academicYearRepository, invoiceRepository, paymentRepository,
                financeService, fileStorageService, null,
                null, null, null, null, null, null, null, null);
    }

    public ParentPortalService(
            ParentStudentLinkRepository linkRepository,
            InstitutionRepository institutionRepository,
            StudentRepository studentRepository,
            EnrollmentRepository enrollmentRepository,
            AcademicUnitRepository academicUnitRepository,
            AcademicYearRepository academicYearRepository,
            StudentInvoiceRepository invoiceRepository,
            StudentPaymentRepository paymentRepository,
            FinanceService financeService,
            LocalFileStorageService fileStorageService,
            AuditService auditService
    ) {
        this(linkRepository, institutionRepository, studentRepository, enrollmentRepository,
                academicUnitRepository, academicYearRepository, invoiceRepository, paymentRepository,
                financeService, fileStorageService, auditService,
                null, null, null, null, null, null, null, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public ParentPortalService(
            ParentStudentLinkRepository linkRepository,
            InstitutionRepository institutionRepository,
            StudentRepository studentRepository,
            EnrollmentRepository enrollmentRepository,
            AcademicUnitRepository academicUnitRepository,
            AcademicYearRepository academicYearRepository,
            StudentInvoiceRepository invoiceRepository,
            StudentPaymentRepository paymentRepository,
            FinanceService financeService,
            LocalFileStorageService fileStorageService,
            AuditService auditService,
            AcademicPeriodRepository academicPeriodRepository,
            SubjectRepository subjectRepository,
            CalculatedResultRepository calculatedResultRepository,
            AttendanceRecordRepository attendanceRecordRepository,
            AttendanceSessionRepository attendanceSessionRepository,
            BookBorrowingRepository borrowingRepository,
            LibraryResourceRepository libraryResourceRepository,
            ReportCardService reportCardService
    ) {
        this.linkRepository = linkRepository;
        this.institutionRepository = institutionRepository;
        this.studentRepository = studentRepository;
        this.enrollmentRepository = enrollmentRepository;
        this.academicUnitRepository = academicUnitRepository;
        this.academicYearRepository = academicYearRepository;
        this.invoiceRepository = invoiceRepository;
        this.paymentRepository = paymentRepository;
        this.financeService = financeService;
        this.fileStorageService = fileStorageService;
        this.auditService = auditService;
        this.academicPeriodRepository = academicPeriodRepository;
        this.subjectRepository = subjectRepository;
        this.calculatedResultRepository = calculatedResultRepository;
        this.attendanceRecordRepository = attendanceRecordRepository;
        this.attendanceSessionRepository = attendanceSessionRepository;
        this.borrowingRepository = borrowingRepository;
        this.libraryResourceRepository = libraryResourceRepository;
        this.reportCardService = reportCardService;
    }

    public record PhotoResource(Resource resource, MediaType mediaType) {
    }

    public record GeneratedReceipt(byte[] content, String filename) {
    }

    @Transactional(readOnly = true)
    public ParentPortalOverviewDto getOverview(StarPrincipal principal) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        Institution school = institutionRepository.findById(institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("INSTITUTION_NOT_FOUND", "Institution not found"));

        List<ParentStudentLink> links = linkRepository
                .findAllByInstitutionIdAndParentUserIdAndStatusOrderByPrimaryGuardianDescCreatedAtAsc(
                        institutionId, principal.userId(), ParentStudentLink.Status.ACTIVE);

        Map<UUID, AcademicUnit> unitsById = academicUnitRepository.findAllByInstitutionIdOrderByUnitNameAsc(institutionId)
                .stream().collect(Collectors.toMap(AcademicUnit::getId, Function.identity(), (a, b) -> a));
        Map<UUID, AcademicYear> yearsById = academicYearRepository.findAllByInstitutionIdOrderByStartDateDesc(institutionId)
                .stream().collect(Collectors.toMap(AcademicYear::getId, Function.identity(), (a, b) -> a));

        List<AcademicPeriod> allPeriods = academicPeriodRepository != null
                ? academicPeriodRepository.findAllByInstitutionIdOrderByStartDateAsc(institutionId)
                : List.of();
        Map<UUID, AcademicPeriod> periodsById = allPeriods.stream()
                .collect(Collectors.toMap(AcademicPeriod::getId, Function.identity(), (a, b) -> a));
        List<AcademicPeriodDto> periodDtos = allPeriods.stream().map(AcademicPeriodDto::from).toList();

        Map<UUID, Subject> subjectsById = subjectRepository != null
                ? subjectRepository.findAllByInstitutionIdOrderBySubjectNameAsc(institutionId)
                        .stream().collect(Collectors.toMap(Subject::getId, Function.identity(), (a, b) -> a))
                : Map.of();

        Map<UUID, LibraryResource> resourcesById = libraryResourceRepository != null
                ? libraryResourceRepository.findAllByInstitutionIdAndStatusOrderByUploadedAtDesc(institutionId, "ACTIVE")
                        .stream().collect(Collectors.toMap(LibraryResource::getId, Function.identity(), (a, b) -> a))
                : Map.of();

        BigDecimal overallBilled = BigDecimal.ZERO;
        BigDecimal overallPaid = BigDecimal.ZERO;
        BigDecimal overallBalance = BigDecimal.ZERO;
        String currencyCode = "UGX";
        LocalDate today = LocalDate.now();

        List<ParentLinkedStudentDto> children = new ArrayList<>();
        for (ParentStudentLink link : links) {
            Student student = studentRepository.findByIdAndInstitutionId(link.getStudentId(), institutionId).orElse(null);
            if (student == null) {
                continue;
            }

            List<Enrollment> enrollments = enrollmentRepository
                    .findAllByInstitutionIdAndStudentIdOrderByEnrollmentDateDesc(institutionId, student.getId());
            Enrollment activeEnrollment = enrollments.stream()
                    .filter(e -> e.getEnrollmentStatus() == Enrollment.Status.ACTIVE)
                    .findFirst()
                    .orElse(enrollments.isEmpty() ? null : enrollments.get(0));

            String activeClassName = null;
            String academicYearName = null;
            String rollNumber = null;
            if (activeEnrollment != null) {
                AcademicUnit unit = unitsById.get(activeEnrollment.getAcademicUnitId());
                if (unit != null) {
                    String stream = StringUtils.hasText(unit.getStreamName()) ? " (" + unit.getStreamName() + ")" : "";
                    activeClassName = unit.getUnitName() + stream;
                }
                AcademicYear year = yearsById.get(activeEnrollment.getAcademicYearId());
                if (year != null) {
                    academicYearName = year.getYearName();
                }
                rollNumber = activeEnrollment.getRollNumber();
            }

            List<StudentInvoice> rawInvoices = invoiceRepository
                    .findAllByInstitutionIdAndStudentIdOrderByCreatedAtDesc(institutionId, student.getId());
            Map<UUID, StudentInvoice> invoicesById = rawInvoices.stream()
                    .collect(Collectors.toMap(StudentInvoice::getId, Function.identity(), (a, b) -> a));

            BigDecimal childBilled = BigDecimal.ZERO;
            BigDecimal childPaid = BigDecimal.ZERO;
            BigDecimal childBalance = BigDecimal.ZERO;
            String childCurrency = "UGX";

            List<StudentInvoiceItemDto> invoiceDtos = new ArrayList<>();
            for (StudentInvoice inv : rawInvoices) {
                BigDecimal total = inv.getTotalAmount() != null ? inv.getTotalAmount() : BigDecimal.ZERO;
                BigDecimal paid = inv.getAmountPaid() != null ? inv.getAmountPaid() : BigDecimal.ZERO;
                BigDecimal bal = total.subtract(paid).max(BigDecimal.ZERO);
                String curr = StringUtils.hasText(inv.getCurrencyCode()) ? inv.getCurrencyCode().trim() : "UGX";
                childCurrency = curr;
                currencyCode = curr;

                boolean isCancelled = inv.getStatus() == StudentInvoice.Status.CANCELLED;
                boolean isOverdue = !isCancelled
                        && inv.getStatus() != StudentInvoice.Status.PAID
                        && bal.compareTo(BigDecimal.ZERO) > 0
                        && inv.getDueDate() != null
                        && inv.getDueDate().isBefore(today);

                if (!isCancelled) {
                    childBilled = childBilled.add(total);
                    childPaid = childPaid.add(paid);
                    childBalance = childBalance.add(bal);
                }

                invoiceDtos.add(new StudentInvoiceItemDto(
                        inv.getId(),
                        inv.getInvoiceNumber(),
                        inv.getFeeCategory(),
                        total,
                        paid,
                        bal,
                        curr,
                        inv.getDueDate(),
                        inv.getStatus().name(),
                        isOverdue,
                        inv.getCreatedAt()
                ));
            }

            List<StudentPayment> rawPayments = paymentRepository
                    .findAllByInstitutionIdAndStudentIdOrderByPaymentDateDescCreatedAtDesc(institutionId, student.getId());
            List<StudentPaymentItemDto> paymentDtos = rawPayments.stream().map(p -> {
                StudentInvoice inv = invoicesById.get(p.getInvoiceId());
                return new StudentPaymentItemDto(
                        p.getId(),
                        p.getInvoiceId(),
                        inv != null ? inv.getInvoiceNumber() : "-",
                        inv != null ? inv.getFeeCategory() : "School Fees",
                        p.getReceiptNumber(),
                        p.getAmountPaid(),
                        StringUtils.hasText(p.getCurrencyCode()) ? p.getCurrencyCode().trim() : "UGX",
                        p.getPaymentMethod().name(),
                        p.getPaymentDate(),
                        p.getNotes(),
                        p.getCreatedAt()
                );
            }).toList();

            overallBilled = overallBilled.add(childBilled);
            overallPaid = overallPaid.add(childPaid);
            overallBalance = overallBalance.add(childBalance);

            // Linked child's enrollments
            Map<UUID, Enrollment> enrollmentMap = enrollments.stream()
                    .collect(Collectors.toMap(Enrollment::getId, Function.identity(), (a, b) -> a));
            List<StudentEnrollmentItemDto> enrollmentDtos = enrollments.stream()
                    .map(e -> {
                        AcademicYear y = yearsById.get(e.getAcademicYearId());
                        AcademicUnit u = unitsById.get(e.getAcademicUnitId());
                        return new StudentEnrollmentItemDto(
                                e.getId(),
                                e.getAcademicYearId(),
                                y != null ? y.getYearName() : "-",
                                y != null ? y.getStatus().name() : "-",
                                e.getAcademicUnitId(),
                                u != null ? u.getUnitCode() : "-",
                                u != null ? u.getUnitName() : "Class",
                                u != null ? u.getStreamName() : null,
                                e.getRollNumber(),
                                e.getEnrollmentDate(),
                                e.getEnrollmentStatus().name()
                        );
                    })
                    .toList();

            // Linked child's calculated results
            List<UUID> enrollmentIds = enrollments.stream().map(Enrollment::getId).toList();
            List<CalculatedResult> calcResults = (calculatedResultRepository != null && !enrollmentIds.isEmpty())
                    ? calculatedResultRepository.findAllByInstitutionIdAndEnrollmentIdInOrderByCalculatedAtDesc(institutionId, enrollmentIds)
                    : List.of();
            List<StudentResultItemDto> resultDtos = calcResults.stream()
                    .map(cr -> {
                        Enrollment en = enrollmentMap.get(cr.getEnrollmentId());
                        Subject sub = subjectsById.get(cr.getSubjectId());
                        AcademicPeriod p = periodsById.get(cr.getAcademicPeriodId());
                        AcademicYear y = en != null ? yearsById.get(en.getAcademicYearId()) : null;
                        AcademicUnit u = en != null ? unitsById.get(en.getAcademicUnitId()) : null;
                        String passStatus = cr.getTotalScore() != null && cr.getTotalScore().compareTo(PASS_THRESHOLD) >= 0
                                ? "PASSED" : "NEEDS_IMPROVEMENT";
                        return new StudentResultItemDto(
                                cr.getId(),
                                cr.getEnrollmentId(),
                                cr.getSubjectId(),
                                sub != null ? sub.getSubjectCode() : "-",
                                sub != null ? sub.getSubjectName() : "Subject",
                                cr.getAcademicPeriodId(),
                                p != null ? p.getPeriodName() : "-",
                                en != null ? en.getAcademicYearId() : null,
                                y != null ? y.getYearName() : "-",
                                formatUnitLabel(u),
                                cr.getTotalScore(),
                                cr.getGradeLabel(),
                                cr.getGradePoints(),
                                cr.getRemarks(),
                                passStatus,
                                cr.getCalculationVersion(),
                                cr.getStatus().name(),
                                cr.getCalculatedAt()
                        );
                    })
                    .toList();

            // Linked child's attendance overview & session-by-session history
            StudentAttendanceOverviewDto attendanceOverview = null;
            if (attendanceRecordRepository != null && attendanceSessionRepository != null) {
                List<AttendanceRecord> attendanceRecords = attendanceRecordRepository
                        .findAllByInstitutionIdAndStudentIdOrderByRecordedAtDesc(institutionId, student.getId());
                Set<UUID> studentSessionIds = attendanceRecords.stream()
                        .map(AttendanceRecord::getAttendanceSessionId)
                        .collect(Collectors.toSet());
                Map<UUID, AttendanceSession> sessionMap = studentSessionIds.isEmpty()
                        ? Map.of()
                        : attendanceSessionRepository.findAllByInstitutionIdAndIdIn(institutionId, studentSessionIds)
                                .stream().collect(Collectors.toMap(AttendanceSession::getId, Function.identity(), (a, b) -> a));

                long totalSessions = attendanceRecords.size();
                long presentCount = attendanceRecords.stream().filter(r -> r.getAttendanceStatus() == AttendanceRecord.AttendanceStatus.PRESENT).count();
                long absentCount = attendanceRecords.stream().filter(r -> r.getAttendanceStatus() == AttendanceRecord.AttendanceStatus.ABSENT).count();
                long lateCount = attendanceRecords.stream().filter(r -> r.getAttendanceStatus() == AttendanceRecord.AttendanceStatus.LATE).count();
                long excusedCount = attendanceRecords.stream().filter(r -> r.getAttendanceStatus() == AttendanceRecord.AttendanceStatus.EXCUSED).count();

                List<StudentAttendanceRecordItemDto> attendanceItems = attendanceRecords.stream()
                        .map(r -> {
                            AttendanceSession s = sessionMap.get(r.getAttendanceSessionId());
                            AcademicUnit u = s != null ? unitsById.get(s.getAcademicUnitId()) : null;
                            Subject sub = (s != null && s.getSubjectId() != null) ? subjectsById.get(s.getSubjectId()) : null;
                            return new StudentAttendanceRecordItemDto(
                                    r.getId(),
                                    r.getAttendanceSessionId(),
                                    s != null ? s.getSessionDate() : null,
                                    s != null ? s.getSessionType().name() : "CLASS",
                                    formatUnitLabel(u),
                                    sub != null ? sub.getSubjectCode() + " — " + sub.getSubjectName() : "Daily Class Register",
                                    r.getAttendanceStatus().name(),
                                    r.getRemarks(),
                                    r.getRecordedAt()
                            );
                        })
                        .sorted(Comparator.comparing(StudentAttendanceRecordItemDto::sessionDate, Comparator.nullsLast(Comparator.reverseOrder()))
                                .thenComparing(StudentAttendanceRecordItemDto::recordedAt, Comparator.nullsLast(Comparator.reverseOrder())))
                        .toList();

                attendanceOverview = new StudentAttendanceOverviewDto(
                        totalSessions,
                        presentCount,
                        absentCount,
                        lateCount,
                        excusedCount,
                        AttendanceService.calculatePercentage(presentCount, totalSessions),
                        attendanceItems
                );
            }

            // Linked child's library borrowings
            StudentLibraryOverviewDto libraryOverview = null;
            if (borrowingRepository != null) {
                List<BookBorrowing> borrowings = borrowingRepository
                        .findAllByInstitutionIdAndStudentIdOrderByIssueDateDescCreatedAtDesc(institutionId, student.getId());
                List<StudentLibraryBorrowingItemDto> borrowingDtos = borrowings.stream()
                        .map(b -> {
                            LibraryResource res = resourcesById.get(b.getResourceId());
                            boolean isOpen = b.getStatus() == BookBorrowing.Status.ISSUED || b.getStatus() == BookBorrowing.Status.OVERDUE;
                            long overdueDays = 0L;
                            if (isOpen && b.getDueDate() != null && b.getDueDate().isBefore(today)) {
                                overdueDays = ChronoUnit.DAYS.between(b.getDueDate(), today);
                            } else if (b.getReturnDate() != null && b.getDueDate() != null && b.getReturnDate().isAfter(b.getDueDate())) {
                                overdueDays = ChronoUnit.DAYS.between(b.getDueDate(), b.getReturnDate());
                            }
                            boolean overdue = (b.getStatus() == BookBorrowing.Status.OVERDUE) || (isOpen && overdueDays > 0);
                            return new StudentLibraryBorrowingItemDto(
                                    b.getId(),
                                    b.getResourceId(),
                                    res != null ? res.getTitle() : "Library Book",
                                    res != null ? res.getAuthor() : null,
                                    res != null ? res.getIsbn() : null,
                                    res != null ? res.getResourceType().name() : "PHYSICAL_BOOK",
                                    res != null ? res.getShelfLocation() : null,
                                    b.getIssueDate(),
                                    b.getDueDate(),
                                    b.getReturnDate(),
                                    b.getReturnCondition(),
                                    b.getFineAmount(),
                                    b.getStatus().name(),
                                    overdue,
                                    overdueDays,
                                    b.getNotes()
                            );
                        })
                        .toList();
                long activeLoansCount = borrowingDtos.stream()
                        .filter(b -> "ISSUED".equals(b.status()) || "OVERDUE".equals(b.status()))
                        .count();
                long overdueLoansCount = borrowingDtos.stream()
                        .filter(StudentLibraryBorrowingItemDto::overdue)
                        .count();
                BigDecimal totalFinesUgx = borrowingDtos.stream()
                        .map(b -> b.fineAmount() != null ? b.fineAmount() : BigDecimal.ZERO)
                        .reduce(BigDecimal.ZERO, BigDecimal::add);

                libraryOverview = new StudentLibraryOverviewDto(
                        activeLoansCount,
                        overdueLoansCount,
                        totalFinesUgx,
                        borrowingDtos,
                        List.of()
                );
            }

            children.add(new ParentLinkedStudentDto(
                    StudentDto.from(student),
                    link.getRelationship(),
                    link.isPrimaryGuardian(),
                    activeClassName,
                    academicYearName,
                    rollNumber,
                    childBilled,
                    childPaid,
                    childBalance,
                    childCurrency,
                    invoiceDtos,
                    paymentDtos,
                    enrollmentDtos,
                    periodDtos,
                    resultDtos,
                    attendanceOverview,
                    libraryOverview
            ));
        }

        String parentName = (principal.firstName() + " " + principal.lastName()).trim();
        return new ParentPortalOverviewDto(
                InstitutionSummaryDto.from(school),
                parentName,
                principal.email(),
                overallBilled,
                overallPaid,
                overallBalance,
                currencyCode,
                children
        );
    }

    @Transactional(readOnly = true)
    public PhotoResource loadLinkedStudentPhoto(StarPrincipal principal, UUID studentId) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        requireParentLinkedToStudent(institutionId, principal.userId(), studentId);

        Student student = studentRepository.findByIdAndInstitutionId(studentId, institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("STUDENT_NOT_FOUND", "Linked student not found"));
        if (!StringUtils.hasText(student.getProfileImageKey())) {
            throw new ResourceNotFoundException("STUDENT_PHOTO_NOT_FOUND", "Student photo has not been uploaded");
        }
        String key = student.getProfileImageKey();
        return new PhotoResource(
                fileStorageService.loadAsResource(key),
                fileStorageService.detectMediaType(key)
        );
    }

    @Transactional(readOnly = true)
    public GeneratedReceipt generateLinkedPaymentReceiptPdf(StarPrincipal principal, UUID paymentId) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        StudentPayment payment = paymentRepository.findByIdAndInstitutionId(paymentId, institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("PAYMENT_NOT_FOUND", "Payment receipt not found"));

        requireParentLinkedToStudent(institutionId, principal.userId(), payment.getStudentId());

        byte[] pdf = financeService.generatePaymentReceiptPdf(institutionId, paymentId);
        String safeReceipt = StringUtils.hasText(payment.getReceiptNumber())
                ? payment.getReceiptNumber().replaceAll("[^A-Za-z0-9_-]", "_")
                : paymentId.toString();
        return new GeneratedReceipt(pdf, "fee-receipt-" + safeReceipt + ".pdf");
    }

    @Transactional(readOnly = true)
    public GeneratedReceipt generateLinkedChildReportCardPdf(
            StarPrincipal principal,
            UUID studentId,
            UUID enrollmentId,
            UUID academicPeriodId
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        requireParentLinkedToStudent(institutionId, principal.userId(), studentId);

        Student student = studentRepository.findByIdAndInstitutionId(studentId, institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("STUDENT_NOT_FOUND", "Linked student not found"));

        if (reportCardService == null) {
            throw new IllegalStateException("ReportCardService is not configured");
        }
        byte[] pdf = reportCardService.generateStudentReportCardPdf(principal, student.getId(), enrollmentId, academicPeriodId);
        String safeAdm = StringUtils.hasText(student.getAdmissionNumber())
                ? student.getAdmissionNumber().replaceAll("[^A-Za-z0-9_-]", "_")
                : student.getId().toString();
        return new GeneratedReceipt(pdf, "report-card-" + safeAdm + ".pdf");
    }

    private String formatUnitLabel(AcademicUnit u) {
        if (u == null) {
            return "Class";
        }
        String stream = StringUtils.hasText(u.getStreamName()) ? " (" + u.getStreamName() + ")" : "";
        return u.getUnitName() + stream;
    }

    @Transactional
    public ParentPaymentResultDto submitParentPayment(StarPrincipal principal, SubmitParentPaymentRequest req) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        UUID parentUserId = principal.userId();

        // 1. Server-side authorization: parent may ONLY pay for their own actively linked student in their school
        requireParentLinkedToStudent(institutionId, parentUserId, req.studentId());

        String normalizedKey = req.idempotencyKey() != null ? req.idempotencyKey().trim() : "";
        if (normalizedKey.isEmpty()) {
            throw new BusinessValidationException("IDEMPOTENCY_KEY_REQUIRED", "An idempotency key is required to prevent duplicate payments");
        }

        // 2. Idempotency replay protection (prevents duplicate charges on double-click / retry)
        var existingOpt = paymentRepository.findByInstitutionIdAndIdempotencyKey(institutionId, normalizedKey);
        if (existingOpt.isPresent()) {
            StudentPayment existing = existingOpt.get();
            if (!parentUserId.equals(existing.getParentUserId())
                    || !req.studentId().equals(existing.getStudentId())
                    || !req.invoiceId().equals(existing.getInvoiceId())) {
                throw new ConflictException(
                        "IDEMPOTENCY_KEY_CONFLICT",
                        "This idempotency key was already used for a different payment request"
                );
            }
            StudentInvoice existingInvoice = invoiceRepository.findByIdAndInstitutionId(existing.getInvoiceId(), institutionId)
                    .orElseThrow(() -> new ResourceNotFoundException("INVOICE_NOT_FOUND", "Invoice not found"));
            return new ParentPaymentResultDto(
                    existing.getId(),
                    existing.getInstitutionId(),
                    existing.getStudentId(),
                    existing.getInvoiceId(),
                    existing.getParentUserId(),
                    existingInvoice.getInvoiceNumber(),
                    existing.getReceiptNumber(),
                    existing.getAmountPaid(),
                    existingInvoice.getBalance(),
                    existingInvoice.getStatus().name(),
                    existing.getCurrencyCode().trim(),
                    existing.getPaymentMethod().name(),
                    existing.getProviderReference(),
                    existing.getPaymentStatus().name(),
                    existing.getPaymentDate(),
                    existing.getCreatedAt(),
                    true
            );
        }

        // 3. Verify invoice belongs strictly to the same school and selected linked student
        StudentInvoice invoice = invoiceRepository.findByIdAndInstitutionId(req.invoiceId(), institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("INVOICE_NOT_FOUND", "Student invoice not found"));
        if (!req.studentId().equals(invoice.getStudentId())) {
            throw new ForbiddenException("Selected invoice does not belong to the specified linked student");
        }
        if (invoice.getStatus() == StudentInvoice.Status.PAID || invoice.getStatus() == StudentInvoice.Status.CANCELLED) {
            throw new BusinessValidationException("INVOICE_CLOSED", "Invoice is already " + invoice.getStatus().name());
        }
        if (req.amount() == null || req.amount().compareTo(BigDecimal.ONE) < 0) {
            throw new BusinessValidationException("INVALID_PAYMENT_AMOUNT", "Payment amount must be at least UGX 1");
        }
        if (req.amount().compareTo(invoice.getBalance()) > 0) {
            throw new BusinessValidationException(
                    "PAYMENT_EXCEEDS_BALANCE",
                    "Payment amount exceeds remaining invoice balance of UGX " + invoice.getBalance().toPlainString()
            );
        }

        // 4. Record payment linked to school_id, student_id, invoice_id, parent_user_id
        long seq = paymentRepository.countByInstitutionId(institutionId) + 1;
        String receiptNo = String.format("FP-%d-%05d", java.time.Year.now().getValue(), seq);

        StudentPayment payment = new StudentPayment();
        payment.setInstitutionId(institutionId);
        payment.setInvoiceId(invoice.getId());
        payment.setStudentId(invoice.getStudentId());
        payment.setParentUserId(parentUserId);
        payment.setRecordedBy(parentUserId);
        payment.setReceiptNumber(receiptNo);
        payment.setAmountPaid(req.amount());
        payment.setCurrencyCode(StringUtils.hasText(invoice.getCurrencyCode()) ? invoice.getCurrencyCode().trim() : "UGX");
        payment.setPaymentMethod(req.paymentMethod());
        payment.setProviderReference(StringUtils.hasText(req.providerReference()) ? req.providerReference().trim() : null);
        payment.setPaymentStatus(StudentPayment.PaymentStatus.COMPLETED);
        payment.setPayerRole(StudentPayment.PayerRole.PARENT);
        payment.setIdempotencyKey(normalizedKey);
        payment.setPaymentDate(LocalDate.now());
        payment.setNotes(StringUtils.hasText(req.notes()) ? req.notes().trim() : null);

        StudentPayment savedPayment = paymentRepository.save(payment);

        BigDecimal newPaid = invoice.getAmountPaid().add(req.amount());
        invoice.setAmountPaid(newPaid);
        invoice.setStatus(newPaid.compareTo(invoice.getTotalAmount()) == 0
                ? StudentInvoice.Status.PAID
                : StudentInvoice.Status.PARTIAL);
        StudentInvoice savedInvoice = invoiceRepository.save(invoice);

        if (auditService != null) {
            auditService.record(institutionId, parentUserId, "PARENT_PAYMENT_SUBMITTED", "StudentPayment",
                    savedPayment.getId(), AuditLog.AuditLevel.SUCCESS,
                    "Parent paid UGX " + req.amount() + " (" + receiptNo + ")", null,
                    Map.of("receiptNumber", receiptNo, "invoiceId", invoice.getId().toString(),
                            "studentId", invoice.getStudentId().toString(), "amount", req.amount()));
        }

        return new ParentPaymentResultDto(
                savedPayment.getId(),
                savedPayment.getInstitutionId(),
                savedPayment.getStudentId(),
                savedPayment.getInvoiceId(),
                savedPayment.getParentUserId(),
                savedInvoice.getInvoiceNumber(),
                savedPayment.getReceiptNumber(),
                savedPayment.getAmountPaid(),
                savedInvoice.getBalance(),
                savedInvoice.getStatus().name(),
                savedPayment.getCurrencyCode().trim(),
                savedPayment.getPaymentMethod().name(),
                savedPayment.getProviderReference(),
                savedPayment.getPaymentStatus().name(),
                savedPayment.getPaymentDate(),
                savedPayment.getCreatedAt(),
                false
        );
    }

    public void requireParentLinkedToStudent(UUID institutionId, UUID parentUserId, UUID studentId) {
        boolean linked = linkRepository.existsByInstitutionIdAndParentUserIdAndStudentIdAndStatus(
                institutionId, parentUserId, studentId, ParentStudentLink.Status.ACTIVE);
        if (!linked) {
            throw new ForbiddenException("You are not authorized to access records for this student");
        }
    }
}
