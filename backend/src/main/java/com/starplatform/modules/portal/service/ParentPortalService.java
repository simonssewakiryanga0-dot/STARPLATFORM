package com.starplatform.modules.portal.service;

import com.starplatform.common.exception.BusinessValidationException;
import com.starplatform.common.exception.ConflictException;
import com.starplatform.common.exception.ForbiddenException;
import com.starplatform.common.exception.ResourceNotFoundException;
import com.starplatform.infrastructure.storage.LocalFileStorageService;
import com.starplatform.modules.academic.entity.AcademicUnit;
import com.starplatform.modules.academic.entity.AcademicYear;
import com.starplatform.modules.academic.repository.AcademicUnitRepository;
import com.starplatform.modules.academic.repository.AcademicYearRepository;
import com.starplatform.modules.audit.entity.AuditLog;
import com.starplatform.modules.audit.service.AuditService;
import com.starplatform.modules.auth.dto.InstitutionSummaryDto;
import com.starplatform.modules.finance.entity.StudentInvoice;
import com.starplatform.modules.finance.entity.StudentPayment;
import com.starplatform.modules.finance.repository.StudentInvoiceRepository;
import com.starplatform.modules.finance.repository.StudentPaymentRepository;
import com.starplatform.modules.finance.service.FinanceService;
import com.starplatform.modules.institutions.entity.Institution;
import com.starplatform.modules.institutions.repository.InstitutionRepository;
import com.starplatform.modules.portal.dto.ParentPortalDtos.ParentLinkedStudentDto;
import com.starplatform.modules.portal.dto.ParentPortalDtos.ParentPaymentResultDto;
import com.starplatform.modules.portal.dto.ParentPortalDtos.ParentPortalOverviewDto;
import com.starplatform.modules.portal.dto.ParentPortalDtos.SubmitParentPaymentRequest;
import com.starplatform.modules.portal.dto.PortalDtos.StudentInvoiceItemDto;
import com.starplatform.modules.portal.dto.PortalDtos.StudentPaymentItemDto;
import com.starplatform.modules.portal.entity.ParentStudentLink;
import com.starplatform.modules.portal.repository.ParentStudentLinkRepository;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Strictly tenant-isolated, parent-scoped service powering the Parent Portal.
 * A parent can ONLY view branding, student photos, invoices, payments, and receipts
 * for students explicitly linked to their account within the same school.
 */
@Service
public class ParentPortalService {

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
                financeService, fileStorageService, null);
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
            AuditService auditService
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
                    paymentDtos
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
