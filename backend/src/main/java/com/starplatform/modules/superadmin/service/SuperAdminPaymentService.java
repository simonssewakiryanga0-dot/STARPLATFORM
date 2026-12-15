package com.starplatform.modules.superadmin.service;

import com.starplatform.common.exception.BusinessValidationException;
import com.starplatform.common.exception.ForbiddenException;
import com.starplatform.common.exception.ResourceNotFoundException;
import com.starplatform.modules.finance.entity.StudentInvoice;
import com.starplatform.modules.finance.entity.StudentPayment;
import com.starplatform.modules.finance.repository.StudentInvoiceRepository;
import com.starplatform.modules.finance.repository.StudentPaymentRepository;
import com.starplatform.modules.finance.service.FinanceService;
import com.starplatform.modules.institutions.entity.Institution;
import com.starplatform.modules.institutions.repository.InstitutionRepository;
import com.starplatform.modules.students.entity.Student;
import com.starplatform.modules.students.repository.StudentRepository;
import com.starplatform.modules.superadmin.dto.SuperAdminPaymentDtos.PlatformPaymentsSummaryDto;
import com.starplatform.modules.superadmin.dto.SuperAdminPaymentDtos.SchoolPaymentAggregateDto;
import com.starplatform.modules.superadmin.dto.SuperAdminPaymentDtos.ScopedSchoolPaymentDto;
import com.starplatform.modules.superadmin.dto.SuperAdminPaymentDtos.ScopedSchoolPaymentsResponseDto;
import com.starplatform.security.StarPrincipal;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Phase 6: Server-side Multi-School Payment Routing service for Super Admin.
 * - Aggregated overview spans all registered schools (read-only totals).
 * - Acting on or inspecting individual school payments / receipts strictly requires
 *   explicitly selecting a valid institutionId (enforced server-side).
 */
@Service
public class SuperAdminPaymentService {

    private final InstitutionRepository institutionRepository;
    private final StudentInvoiceRepository invoiceRepository;
    private final StudentPaymentRepository paymentRepository;
    private final StudentRepository studentRepository;
    private final FinanceService financeService;

    public SuperAdminPaymentService(
            InstitutionRepository institutionRepository,
            StudentInvoiceRepository invoiceRepository,
            StudentPaymentRepository paymentRepository,
            StudentRepository studentRepository,
            FinanceService financeService
    ) {
        this.institutionRepository = institutionRepository;
        this.invoiceRepository = invoiceRepository;
        this.paymentRepository = paymentRepository;
        this.studentRepository = studentRepository;
        this.financeService = financeService;
    }

    public record GeneratedSchoolReceipt(byte[] content, String filename) {
    }

    @Transactional(readOnly = true)
    public PlatformPaymentsSummaryDto getPlatformPaymentSummary(StarPrincipal principal) {
        requireSuperAdmin(principal);

        List<Institution> institutions = institutionRepository.findAll().stream()
                .sorted(Comparator.comparing(Institution::getInstitutionName, String.CASE_INSENSITIVE_ORDER))
                .toList();
        List<StudentInvoice> allInvoices = invoiceRepository.findAll();
        List<StudentPayment> allPayments = paymentRepository.findAll();

        Map<UUID, List<StudentInvoice>> invoicesBySchool = allInvoices.stream()
                .collect(Collectors.groupingBy(StudentInvoice::getInstitutionId));
        Map<UUID, List<StudentPayment>> paymentsBySchool = allPayments.stream()
                .collect(Collectors.groupingBy(StudentPayment::getInstitutionId));

        BigDecimal grandBilled = BigDecimal.ZERO;
        BigDecimal grandCollected = BigDecimal.ZERO;
        BigDecimal grandPending = BigDecimal.ZERO;
        long grandPaymentCount = 0;

        List<SchoolPaymentAggregateDto> schoolSummaries = new ArrayList<>();
        for (Institution inst : institutions) {
            List<StudentInvoice> schoolInvoices = invoicesBySchool.getOrDefault(inst.getId(), List.of());
            List<StudentPayment> schoolPayments = paymentsBySchool.getOrDefault(inst.getId(), List.of());

            BigDecimal billed = schoolInvoices.stream()
                    .filter(i -> i.getStatus() != StudentInvoice.Status.CANCELLED)
                    .map(StudentInvoice::getTotalAmount)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);

            BigDecimal collected = schoolPayments.stream()
                    .filter(p -> p.getPaymentStatus() == null || p.getPaymentStatus() == StudentPayment.PaymentStatus.COMPLETED)
                    .map(StudentPayment::getAmountPaid)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);

            BigDecimal pending = schoolInvoices.stream()
                    .filter(i -> i.getStatus() == StudentInvoice.Status.UNPAID || i.getStatus() == StudentInvoice.Status.PARTIAL)
                    .map(StudentInvoice::getBalance)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);

            grandBilled = grandBilled.add(billed);
            grandCollected = grandCollected.add(collected);
            grandPending = grandPending.add(pending);
            grandPaymentCount += schoolPayments.size();

            schoolSummaries.add(new SchoolPaymentAggregateDto(
                    inst.getId(),
                    inst.getInstitutionCode(),
                    inst.getInstitutionName(),
                    inst.getStatus().name(),
                    billed,
                    collected,
                    pending,
                    schoolPayments.size(),
                    "UGX"
            ));
        }

        return new PlatformPaymentsSummaryDto(
                institutions.size(),
                grandPaymentCount,
                grandBilled,
                grandCollected,
                grandPending,
                "UGX",
                schoolSummaries
        );
    }

    @Transactional(readOnly = true)
    public ScopedSchoolPaymentsResponseDto listSchoolPayments(StarPrincipal principal, UUID institutionId) {
        requireSuperAdmin(principal);
        UUID selectedSchoolId = requireExplicitSchoolSelection(institutionId);

        Institution school = institutionRepository.findById(selectedSchoolId)
                .orElseThrow(() -> new ResourceNotFoundException("INSTITUTION_NOT_FOUND", "Selected school not found"));

        List<StudentInvoice> invoices = invoiceRepository.findAllByInstitutionIdOrderByCreatedAtDesc(selectedSchoolId);
        List<StudentPayment> payments = paymentRepository.findAllByInstitutionIdOrderByPaymentDateDescCreatedAtDesc(selectedSchoolId);

        Map<UUID, StudentInvoice> invoicesById = invoices.stream()
                .collect(Collectors.toMap(StudentInvoice::getId, Function.identity(), (a, b) -> a));

        Map<UUID, Student> studentsById = payments.stream()
                .map(StudentPayment::getStudentId)
                .distinct()
                .map(sid -> studentRepository.findByIdAndInstitutionId(sid, selectedSchoolId).orElse(null))
                .filter(s -> s != null)
                .collect(Collectors.toMap(Student::getId, Function.identity(), (a, b) -> a));

        BigDecimal totalBilled = invoices.stream()
                .filter(i -> i.getStatus() != StudentInvoice.Status.CANCELLED)
                .map(StudentInvoice::getTotalAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal totalCollected = payments.stream()
                .filter(p -> p.getPaymentStatus() == null || p.getPaymentStatus() == StudentPayment.PaymentStatus.COMPLETED)
                .map(StudentPayment::getAmountPaid)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal totalPending = invoices.stream()
                .filter(i -> i.getStatus() == StudentInvoice.Status.UNPAID || i.getStatus() == StudentInvoice.Status.PARTIAL)
                .map(StudentInvoice::getBalance)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        List<ScopedSchoolPaymentDto> items = payments.stream().map(p -> {
            StudentInvoice inv = invoicesById.get(p.getInvoiceId());
            Student st = studentsById.get(p.getStudentId());
            String studentName = st != null
                    ? (st.getFirstName() + " " + st.getLastName()).trim()
                    : "Student";
            String admNo = st != null ? st.getAdmissionNumber() : "-";
            return new ScopedSchoolPaymentDto(
                    p.getId(),
                    selectedSchoolId,
                    school.getInstitutionName(),
                    p.getStudentId(),
                    studentName,
                    admNo,
                    p.getInvoiceId(),
                    inv != null ? inv.getInvoiceNumber() : "-",
                    inv != null ? inv.getFeeCategory() : "School Fees",
                    p.getReceiptNumber(),
                    p.getAmountPaid(),
                    StringUtils.hasText(p.getCurrencyCode()) ? p.getCurrencyCode().trim() : "UGX",
                    p.getPaymentMethod().name(),
                    p.getProviderReference(),
                    p.getPaymentStatus() != null ? p.getPaymentStatus().name() : StudentPayment.PaymentStatus.COMPLETED.name(),
                    p.getParentUserId(),
                    p.getPaymentDate(),
                    p.getCreatedAt()
            );
        }).toList();

        return new ScopedSchoolPaymentsResponseDto(
                school.getId(),
                school.getInstitutionCode(),
                school.getInstitutionName(),
                totalBilled,
                totalCollected,
                totalPending,
                "UGX",
                items
        );
    }

    @Transactional(readOnly = true)
    public GeneratedSchoolReceipt downloadSchoolPaymentReceiptPdf(
            StarPrincipal principal,
            UUID institutionId,
            UUID paymentId
    ) {
        requireSuperAdmin(principal);
        UUID selectedSchoolId = requireExplicitSchoolSelection(institutionId);

        institutionRepository.findById(selectedSchoolId)
                .orElseThrow(() -> new ResourceNotFoundException("INSTITUTION_NOT_FOUND", "Selected school not found"));

        StudentPayment payment = paymentRepository.findByIdAndInstitutionId(paymentId, selectedSchoolId)
                .orElseThrow(() -> new ResourceNotFoundException("PAYMENT_NOT_FOUND", "Payment not found in the selected school"));

        byte[] pdf = financeService.generatePaymentReceiptPdf(selectedSchoolId, paymentId);
        String safeReceipt = StringUtils.hasText(payment.getReceiptNumber())
                ? payment.getReceiptNumber().replaceAll("[^A-Za-z0-9_-]", "_")
                : paymentId.toString();
        return new GeneratedSchoolReceipt(pdf, "fee-receipt-" + safeReceipt + ".pdf");
    }

    private void requireSuperAdmin(StarPrincipal principal) {
        if (principal == null || !principal.superAdmin()) {
            throw new ForbiddenException("Super Admin privileges are required for multi-school payment oversight");
        }
    }

    private UUID requireExplicitSchoolSelection(UUID institutionId) {
        if (institutionId == null) {
            throw new BusinessValidationException(
                    "SCHOOL_SELECTION_REQUIRED",
                    "Super Admin must explicitly select a school (institutionId) before viewing or acting on school payments"
            );
        }
        return institutionId;
    }
}
