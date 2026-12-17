package com.starplatform.modules.portal.service;

import com.starplatform.common.exception.BusinessValidationException;
import com.starplatform.common.exception.ConflictException;
import com.starplatform.common.exception.ForbiddenException;
import com.starplatform.common.exception.ResourceNotFoundException;
import com.starplatform.modules.audit.entity.AuditLog;
import com.starplatform.modules.audit.service.AuditService;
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
import com.starplatform.modules.finance.entity.StudentInvoice;
import com.starplatform.modules.finance.entity.StudentPayment;
import com.starplatform.modules.finance.repository.StudentInvoiceRepository;
import com.starplatform.modules.finance.repository.StudentPaymentRepository;
import com.starplatform.modules.finance.service.FinanceService;
import com.starplatform.modules.grading.entity.CalculatedResult;
import com.starplatform.modules.grading.repository.CalculatedResultRepository;
import com.starplatform.modules.library.dto.LibraryDtos.ResourceDto;
import com.starplatform.modules.library.entity.BookBorrowing;
import com.starplatform.modules.library.entity.LibraryResource;
import com.starplatform.modules.library.repository.BookBorrowingRepository;
import com.starplatform.modules.library.repository.LibraryResourceRepository;
import com.starplatform.modules.portal.dto.PortalDtos.StudentAttendanceOverviewDto;
import com.starplatform.modules.portal.dto.PortalDtos.StudentAttendanceRecordItemDto;
import com.starplatform.modules.portal.dto.PortalDtos.StudentEnrollmentItemDto;
import com.starplatform.modules.portal.dto.PortalDtos.StudentFinanceOverviewDto;
import com.starplatform.modules.portal.dto.PortalDtos.StudentInvoiceItemDto;
import com.starplatform.modules.portal.dto.PortalDtos.StudentLibraryBorrowingItemDto;
import com.starplatform.modules.portal.dto.PortalDtos.StudentLibraryOverviewDto;
import com.starplatform.modules.portal.dto.PortalDtos.StudentPaymentItemDto;
import com.starplatform.modules.portal.dto.PortalDtos.StudentPaymentResultDto;
import com.starplatform.modules.portal.dto.PortalDtos.StudentPortalOverviewDto;
import com.starplatform.modules.portal.dto.PortalDtos.StudentResultItemDto;
import com.starplatform.modules.portal.dto.PortalDtos.SubmitStudentPaymentRequest;
import com.starplatform.modules.reports.service.ReportCardService;
import com.starplatform.modules.students.dto.StudentDtos.StudentDto;
import com.starplatform.modules.students.entity.Enrollment;
import com.starplatform.modules.students.entity.Student;
import com.starplatform.modules.students.repository.EnrollmentRepository;
import com.starplatform.modules.students.repository.StudentRepository;
import com.starplatform.security.StarPrincipal;
import com.starplatform.security.TenantGuard;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * RLS-aware, JWT-derived Student Portal service.
 * Resolves the signed-in student strictly from StarPrincipal.userId() and guarantees
 * a student can NEVER view or download another student's results, report cards,
 * attendance, fee invoices, payment receipts, or library loans.
 */
@Service
public class StudentPortalService {

    private static final BigDecimal PASS_THRESHOLD = new BigDecimal("50");

    private final StudentRepository studentRepository;
    private final EnrollmentRepository enrollmentRepository;
    private final AcademicYearRepository yearRepository;
    private final AcademicPeriodRepository periodRepository;
    private final AcademicUnitRepository unitRepository;
    private final SubjectRepository subjectRepository;
    private final CalculatedResultRepository calculatedResultRepository;
    private final AttendanceRecordRepository attendanceRecordRepository;
    private final AttendanceSessionRepository attendanceSessionRepository;
    private final StudentInvoiceRepository invoiceRepository;
    private final StudentPaymentRepository paymentRepository;
    private final BookBorrowingRepository borrowingRepository;
    private final LibraryResourceRepository resourceRepository;
    private final ReportCardService reportCardService;
    private final FinanceService financeService;
    private final AuditService auditService;

    public StudentPortalService(
            StudentRepository studentRepository,
            EnrollmentRepository enrollmentRepository,
            AcademicYearRepository yearRepository,
            AcademicPeriodRepository periodRepository,
            AcademicUnitRepository unitRepository,
            SubjectRepository subjectRepository,
            CalculatedResultRepository calculatedResultRepository,
            AttendanceRecordRepository attendanceRecordRepository,
            AttendanceSessionRepository attendanceSessionRepository,
            StudentInvoiceRepository invoiceRepository,
            StudentPaymentRepository paymentRepository,
            BookBorrowingRepository borrowingRepository,
            LibraryResourceRepository resourceRepository,
            ReportCardService reportCardService,
            FinanceService financeService
    ) {
        this(studentRepository, enrollmentRepository, yearRepository, periodRepository, unitRepository,
                subjectRepository, calculatedResultRepository, attendanceRecordRepository, attendanceSessionRepository,
                invoiceRepository, paymentRepository, borrowingRepository, resourceRepository,
                reportCardService, financeService, null);
    }

    @Autowired
    public StudentPortalService(
            StudentRepository studentRepository,
            EnrollmentRepository enrollmentRepository,
            AcademicYearRepository yearRepository,
            AcademicPeriodRepository periodRepository,
            AcademicUnitRepository unitRepository,
            SubjectRepository subjectRepository,
            CalculatedResultRepository calculatedResultRepository,
            AttendanceRecordRepository attendanceRecordRepository,
            AttendanceSessionRepository attendanceSessionRepository,
            StudentInvoiceRepository invoiceRepository,
            StudentPaymentRepository paymentRepository,
            BookBorrowingRepository borrowingRepository,
            LibraryResourceRepository resourceRepository,
            ReportCardService reportCardService,
            FinanceService financeService,
            AuditService auditService
    ) {
        this.studentRepository = studentRepository;
        this.enrollmentRepository = enrollmentRepository;
        this.yearRepository = yearRepository;
        this.periodRepository = periodRepository;
        this.unitRepository = unitRepository;
        this.subjectRepository = subjectRepository;
        this.calculatedResultRepository = calculatedResultRepository;
        this.attendanceRecordRepository = attendanceRecordRepository;
        this.attendanceSessionRepository = attendanceSessionRepository;
        this.invoiceRepository = invoiceRepository;
        this.paymentRepository = paymentRepository;
        this.borrowingRepository = borrowingRepository;
        this.resourceRepository = resourceRepository;
        this.reportCardService = reportCardService;
        this.financeService = financeService;
        this.auditService = auditService;
    }

    @Transactional(readOnly = true)
    public StudentPortalOverviewDto getOverview(StarPrincipal principal) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        Student student = resolveStudent(institutionId, principal.userId());

        Map<UUID, AcademicYear> yearMap = yearRepository
                .findAllByInstitutionIdOrderByStartDateDesc(institutionId)
                .stream().collect(Collectors.toMap(AcademicYear::getId, Function.identity()));
        List<AcademicPeriod> allPeriods = periodRepository
                .findAllByInstitutionIdOrderByStartDateAsc(institutionId);
        Map<UUID, AcademicPeriod> periodMap = allPeriods.stream()
                .collect(Collectors.toMap(AcademicPeriod::getId, Function.identity()));
        Map<UUID, AcademicUnit> unitMap = unitRepository
                .findAllByInstitutionIdOrderByUnitNameAsc(institutionId)
                .stream().collect(Collectors.toMap(AcademicUnit::getId, Function.identity()));
        Map<UUID, Subject> subjectMap = subjectRepository
                .findAllByInstitutionIdOrderBySubjectNameAsc(institutionId)
                .stream().collect(Collectors.toMap(Subject::getId, Function.identity()));

        // Own enrollments only
        List<Enrollment> enrollments = enrollmentRepository
                .findAllByInstitutionIdAndStudentIdOrderByEnrollmentDateDesc(institutionId, student.getId());
        Map<UUID, Enrollment> enrollmentMap = enrollments.stream()
                .collect(Collectors.toMap(Enrollment::getId, Function.identity()));

        List<StudentEnrollmentItemDto> enrollmentDtos = enrollments.stream()
                .map(e -> {
                    AcademicYear y = yearMap.get(e.getAcademicYearId());
                    AcademicUnit u = unitMap.get(e.getAcademicUnitId());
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

        // Own calculated results only
        List<UUID> enrollmentIds = enrollments.stream().map(Enrollment::getId).toList();
        List<CalculatedResult> calcResults = enrollmentIds.isEmpty()
                ? List.of()
                : calculatedResultRepository.findAllByInstitutionIdAndEnrollmentIdInOrderByCalculatedAtDesc(institutionId, enrollmentIds);

        List<StudentResultItemDto> resultDtos = calcResults.stream()
                .map(cr -> {
                    Enrollment en = enrollmentMap.get(cr.getEnrollmentId());
                    Subject sub = subjectMap.get(cr.getSubjectId());
                    AcademicPeriod p = periodMap.get(cr.getAcademicPeriodId());
                    AcademicYear y = en != null ? yearMap.get(en.getAcademicYearId()) : null;
                    AcademicUnit u = en != null ? unitMap.get(en.getAcademicUnitId()) : null;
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

        // Own attendance history only (fetch strictly the sessions referenced by this student's records)
        List<AttendanceRecord> attendanceRecords = attendanceRecordRepository
                .findAllByInstitutionIdAndStudentIdOrderByRecordedAtDesc(institutionId, student.getId());
        Set<UUID> studentSessionIds = attendanceRecords.stream()
                .map(AttendanceRecord::getAttendanceSessionId)
                .collect(Collectors.toSet());
        Map<UUID, AttendanceSession> sessionMap = studentSessionIds.isEmpty()
                ? Map.of()
                : attendanceSessionRepository.findAllByInstitutionIdAndIdIn(institutionId, studentSessionIds)
                        .stream().collect(Collectors.toMap(AttendanceSession::getId, Function.identity()));

        long totalSessions = attendanceRecords.size();
        long presentCount = attendanceRecords.stream().filter(r -> r.getAttendanceStatus() == AttendanceRecord.AttendanceStatus.PRESENT).count();
        long absentCount = attendanceRecords.stream().filter(r -> r.getAttendanceStatus() == AttendanceRecord.AttendanceStatus.ABSENT).count();
        long lateCount = attendanceRecords.stream().filter(r -> r.getAttendanceStatus() == AttendanceRecord.AttendanceStatus.LATE).count();
        long excusedCount = attendanceRecords.stream().filter(r -> r.getAttendanceStatus() == AttendanceRecord.AttendanceStatus.EXCUSED).count();

        List<StudentAttendanceRecordItemDto> attendanceItems = attendanceRecords.stream()
                .map(r -> {
                    AttendanceSession s = sessionMap.get(r.getAttendanceSessionId());
                    AcademicUnit u = s != null ? unitMap.get(s.getAcademicUnitId()) : null;
                    Subject sub = (s != null && s.getSubjectId() != null) ? subjectMap.get(s.getSubjectId()) : null;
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

        StudentAttendanceOverviewDto attendanceOverview = new StudentAttendanceOverviewDto(
                totalSessions,
                presentCount,
                absentCount,
                lateCount,
                excusedCount,
                AttendanceService.calculatePercentage(presentCount, totalSessions),
                attendanceItems
        );

        // Own finance invoices & payments only
        LocalDate today = LocalDate.now();
        List<StudentInvoice> invoices = invoiceRepository
                .findAllByInstitutionIdAndStudentIdOrderByCreatedAtDesc(institutionId, student.getId());
        Map<UUID, StudentInvoice> invoiceMap = invoices.stream()
                .collect(Collectors.toMap(StudentInvoice::getId, Function.identity()));

        BigDecimal totalBilled = invoices.stream()
                .filter(i -> i.getStatus() != StudentInvoice.Status.CANCELLED)
                .map(StudentInvoice::getTotalAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal totalPaid = invoices.stream()
                .filter(i -> i.getStatus() != StudentInvoice.Status.CANCELLED)
                .map(StudentInvoice::getAmountPaid)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal totalBalance = invoices.stream()
                .filter(i -> i.getStatus() == StudentInvoice.Status.UNPAID || i.getStatus() == StudentInvoice.Status.PARTIAL)
                .map(StudentInvoice::getBalance)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        List<StudentInvoiceItemDto> invoiceDtos = invoices.stream()
                .map(inv -> {
                    boolean overdue = (inv.getStatus() == StudentInvoice.Status.UNPAID || inv.getStatus() == StudentInvoice.Status.PARTIAL)
                            && inv.getDueDate() != null
                            && inv.getDueDate().isBefore(today);
                    return new StudentInvoiceItemDto(
                            inv.getId(),
                            inv.getInvoiceNumber(),
                            inv.getFeeCategory(),
                            inv.getTotalAmount(),
                            inv.getAmountPaid(),
                            inv.getBalance(),
                            inv.getCurrencyCode(),
                            inv.getDueDate(),
                            inv.getStatus().name(),
                            overdue,
                            inv.getCreatedAt()
                    );
                })
                .toList();

        List<StudentPayment> payments = paymentRepository
                .findAllByInstitutionIdAndStudentIdOrderByPaymentDateDescCreatedAtDesc(institutionId, student.getId());
        List<StudentPaymentItemDto> paymentDtos = payments.stream()
                .map(p -> {
                    StudentInvoice inv = invoiceMap.get(p.getInvoiceId());
                    return new StudentPaymentItemDto(
                            p.getId(),
                            p.getInvoiceId(),
                            inv != null ? inv.getInvoiceNumber() : "-",
                            inv != null ? inv.getFeeCategory() : "School Fees",
                            p.getReceiptNumber(),
                            p.getAmountPaid(),
                            p.getCurrencyCode(),
                            p.getPaymentMethod().name(),
                            p.getPaymentDate(),
                            p.getNotes(),
                            p.getCreatedAt()
                    );
                })
                .toList();

        StudentFinanceOverviewDto financeOverview = new StudentFinanceOverviewDto(
                totalBilled,
                totalPaid,
                totalBalance,
                "UGX",
                invoiceDtos,
                paymentDtos
        );

        // Own library borrowings + active school catalog
        List<LibraryResource> resources = resourceRepository
                .findAllByInstitutionIdAndStatusOrderByUploadedAtDesc(institutionId, "ACTIVE");
        Map<UUID, LibraryResource> resourceMap = resources.stream()
                .collect(Collectors.toMap(LibraryResource::getId, Function.identity()));

        List<BookBorrowing> borrowings = borrowingRepository
                .findAllByInstitutionIdAndStudentIdOrderByIssueDateDescCreatedAtDesc(institutionId, student.getId());

        List<StudentLibraryBorrowingItemDto> borrowingDtos = borrowings.stream()
                .map(b -> {
                    LibraryResource res = resourceMap.get(b.getResourceId());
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
        BigDecimal totalFines = borrowings.stream()
                .map(BookBorrowing::getFineAmount)
                .filter(f -> f != null)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        StudentLibraryOverviewDto libraryOverview = new StudentLibraryOverviewDto(
                activeLoansCount,
                overdueLoansCount,
                totalFines,
                borrowingDtos,
                resources.stream().map(ResourceDto::from).toList()
        );

        return new StudentPortalOverviewDto(
                StudentDto.from(student),
                enrollmentDtos,
                allPeriods.stream().map(AcademicPeriodDto::from).toList(),
                resultDtos,
                attendanceOverview,
                financeOverview,
                libraryOverview
        );
    }

    @Transactional(readOnly = true)
    public GeneratedDocument generateOwnReportCardPdf(
            StarPrincipal principal,
            UUID enrollmentId,
            UUID academicPeriodId
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        Student student = resolveStudent(institutionId, principal.userId());
        byte[] pdf = reportCardService.generateStudentReportCardPdf(
                principal,
                student.getId(),
                enrollmentId,
                academicPeriodId
        );
        String safeCode = student.getAdmissionNumber() != null
                ? student.getAdmissionNumber().replaceAll("[^A-Za-z0-9_-]", "_")
                : student.getId().toString();
        return new GeneratedDocument(pdf, "report-card-" + safeCode + ".pdf");
    }

    @Transactional
    public StudentPaymentResultDto submitOwnPayment(StarPrincipal principal, SubmitStudentPaymentRequest req) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        Student student = resolveStudent(institutionId, principal.userId());

        String normalizedKey = req.idempotencyKey() != null ? req.idempotencyKey().trim() : "";
        if (normalizedKey.isEmpty()) {
            throw new BusinessValidationException("IDEMPOTENCY_KEY_REQUIRED", "An idempotency key is required to prevent duplicate payments");
        }

        // 1. Idempotency replay check
        var existingOpt = paymentRepository.findByInstitutionIdAndIdempotencyKey(institutionId, normalizedKey);
        if (existingOpt.isPresent()) {
            StudentPayment existing = existingOpt.get();
            if (!student.getId().equals(existing.getStudentId()) || !req.invoiceId().equals(existing.getInvoiceId())) {
                throw new ConflictException(
                        "IDEMPOTENCY_KEY_CONFLICT",
                        "This idempotency key was already used for a different payment request"
                );
            }
            StudentInvoice existingInvoice = invoiceRepository.findByIdAndInstitutionId(existing.getInvoiceId(), institutionId)
                    .orElseThrow(() -> new ResourceNotFoundException("INVOICE_NOT_FOUND", "Invoice not found"));
            return toPaymentResult(existing, existingInvoice, true);
        }

        // 2. Verify invoice belongs strictly to the signed-in student inside their school
        StudentInvoice invoice = invoiceRepository.findByIdAndInstitutionId(req.invoiceId(), institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("INVOICE_NOT_FOUND", "Student invoice not found"));
        if (!student.getId().equals(invoice.getStudentId())) {
            throw new ForbiddenException("You can only pay fee invoices belonging to your own student account.");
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

        // 3. Record payment attributed to STUDENT + update invoice balance
        long seq = paymentRepository.countByInstitutionId(institutionId) + 1;
        String suffix = UUID.randomUUID().toString().substring(0, 4).toUpperCase();
        String receiptNo = String.format("FP-%d-%05d-%s", java.time.Year.now().getValue(), seq, suffix);

        StudentPayment payment = new StudentPayment();
        payment.setInstitutionId(institutionId);
        payment.setInvoiceId(invoice.getId());
        payment.setStudentId(student.getId());
        payment.setRecordedBy(principal.userId());
        payment.setPayerRole(StudentPayment.PayerRole.STUDENT);
        payment.setPayerPhone(StringUtils.hasText(req.payerPhone()) ? req.payerPhone().trim() : null);
        payment.setReceiptNumber(receiptNo);
        payment.setAmountPaid(req.amount());
        payment.setCurrencyCode(StringUtils.hasText(invoice.getCurrencyCode()) ? invoice.getCurrencyCode().trim() : "UGX");
        payment.setPaymentMethod(req.paymentMethod());
        payment.setProviderReference(StringUtils.hasText(req.providerReference())
                ? req.providerReference().trim()
                : "STU-" + req.paymentMethod().name() + "-" + suffix);
        payment.setPaymentStatus(StudentPayment.PaymentStatus.COMPLETED);
        payment.setIdempotencyKey(normalizedKey);
        payment.setPaymentDate(LocalDate.now());
        payment.setNotes(StringUtils.hasText(req.notes()) ? req.notes().trim() : "Student Portal self-service payment");

        StudentPayment savedPayment = paymentRepository.save(payment);

        BigDecimal newPaid = invoice.getAmountPaid().add(req.amount());
        invoice.setAmountPaid(newPaid);
        invoice.setStatus(newPaid.compareTo(invoice.getTotalAmount()) >= 0
                ? StudentInvoice.Status.PAID
                : StudentInvoice.Status.PARTIAL);
        StudentInvoice savedInvoice = invoiceRepository.save(invoice);

        if (auditService != null) {
            auditService.record(
                    institutionId,
                    principal.userId(),
                    "STUDENT_PAYMENT_RECORDED",
                    "StudentPayment",
                    savedPayment.getId(),
                    AuditLog.AuditLevel.SUCCESS,
                    "Student self-service fee payment recorded (" + receiptNo + ")",
                    null,
                    Map.of(
                            "invoiceNumber", savedInvoice.getInvoiceNumber(),
                            "receiptNumber", receiptNo,
                            "amountPaid", req.amount().toPlainString(),
                            "payerRole", "STUDENT"
                    )
            );
        }

        return toPaymentResult(savedPayment, savedInvoice, false);
    }

    private StudentPaymentResultDto toPaymentResult(
            StudentPayment payment,
            StudentInvoice invoice,
            boolean idempotentReplay
    ) {
        return new StudentPaymentResultDto(
                payment.getId(),
                payment.getInstitutionId(),
                payment.getStudentId(),
                payment.getInvoiceId(),
                invoice.getInvoiceNumber(),
                payment.getReceiptNumber(),
                payment.getAmountPaid(),
                invoice.getBalance(),
                invoice.getStatus().name(),
                StringUtils.hasText(payment.getCurrencyCode()) ? payment.getCurrencyCode().trim() : "UGX",
                payment.getPaymentMethod().name(),
                payment.getPayerRole() != null ? payment.getPayerRole().name() : StudentPayment.PayerRole.STUDENT.name(),
                payment.getPayerPhone(),
                payment.getProviderReference(),
                payment.getPaymentStatus() != null ? payment.getPaymentStatus().name() : StudentPayment.PaymentStatus.COMPLETED.name(),
                payment.getPaymentDate(),
                payment.getCreatedAt(),
                idempotentReplay
        );
    }

    @Transactional(readOnly = true)
    public GeneratedDocument generateOwnPaymentReceiptPdf(StarPrincipal principal, UUID paymentId) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        Student student = resolveStudent(institutionId, principal.userId());

        StudentPayment payment = paymentRepository.findByIdAndInstitutionId(paymentId, institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("PAYMENT_NOT_FOUND", "Payment receipt not found"));

        if (!student.getId().equals(payment.getStudentId())) {
            throw new ForbiddenException("You can only download fee receipts belonging to your own student account.");
        }

        byte[] pdf = financeService.generatePaymentReceiptPdf(institutionId, paymentId);
        String safeReceipt = payment.getReceiptNumber() != null
                ? payment.getReceiptNumber().replaceAll("[^A-Za-z0-9_-]", "_")
                : paymentId.toString();
        return new GeneratedDocument(pdf, "fee-receipt-" + safeReceipt + ".pdf");
    }

    @Transactional(readOnly = true)
    public String getOwnPhotoStorageKey(StarPrincipal principal) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        Student student = resolveStudent(institutionId, principal.userId());
        if (student.getProfileImageKey() == null || student.getProfileImageKey().isBlank()) {
            throw new ResourceNotFoundException("STUDENT_PHOTO_NOT_FOUND", "Student photo has not been uploaded");
        }
        return student.getProfileImageKey();
    }

    private Student resolveStudent(UUID institutionId, UUID userId) {
        return studentRepository.findByUserIdAndInstitutionId(userId, institutionId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "STUDENT_PROFILE_NOT_LINKED",
                        "No student profile is linked to your account in this school. Please contact your School Administrator."
                ));
    }

    private static String formatUnitLabel(AcademicUnit u) {
        if (u == null) return "-";
        String stream = u.getStreamName() != null && !u.getStreamName().isBlank() ? " (" + u.getStreamName() + ")" : "";
        return u.getUnitCode() + " — " + u.getUnitName() + stream;
    }

    public record GeneratedDocument(byte[] content, String filename) {
    }
}
