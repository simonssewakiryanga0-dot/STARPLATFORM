package com.starplatform.modules.finance.service;

import com.starplatform.common.exception.BusinessValidationException;
import com.starplatform.common.exception.ResourceNotFoundException;
import com.starplatform.infrastructure.storage.LocalFileStorageService;
import com.starplatform.modules.audit.entity.AuditLog;
import com.starplatform.modules.audit.service.AuditService;
import com.starplatform.modules.finance.dto.FinanceDtos.CreateExpenseRequest;
import com.starplatform.modules.finance.dto.FinanceDtos.CreateFeeStructureRequest;
import com.starplatform.modules.finance.dto.FinanceDtos.CreateInvoiceRequest;
import com.starplatform.modules.finance.dto.FinanceDtos.FeeStructureDto;
import com.starplatform.modules.finance.dto.FinanceDtos.FinanceSummaryDto;
import com.starplatform.modules.finance.dto.FinanceDtos.RecordPaymentRequest;
import com.starplatform.modules.finance.dto.FinanceDtos.SchoolExpenseDto;
import com.starplatform.modules.finance.dto.FinanceDtos.StudentInvoiceDto;
import com.starplatform.modules.finance.dto.FinanceDtos.StudentPaymentDto;
import com.starplatform.modules.finance.entity.FeeStructure;
import com.starplatform.modules.finance.entity.SchoolExpense;
import com.starplatform.modules.finance.entity.StudentInvoice;
import com.starplatform.modules.finance.entity.StudentPayment;
import com.starplatform.modules.finance.repository.FeeStructureRepository;
import com.starplatform.modules.finance.repository.SchoolExpenseRepository;
import com.starplatform.modules.finance.repository.StudentInvoiceRepository;
import com.starplatform.modules.finance.repository.StudentPaymentRepository;
import com.starplatform.modules.institutions.entity.Institution;
import com.starplatform.modules.institutions.repository.InstitutionRepository;
import com.starplatform.modules.students.entity.Student;
import com.starplatform.modules.students.repository.StudentRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class FinanceService {

    private final FeeStructureRepository feeStructureRepository;
    private final StudentInvoiceRepository invoiceRepository;
    private final StudentPaymentRepository paymentRepository;
    private final SchoolExpenseRepository expenseRepository;
    private final StudentRepository studentRepository;
    private final InstitutionRepository institutionRepository;
    private final FeeReceiptPdfGenerator receiptPdfGenerator;
    private final AuditService auditService;
    private final LocalFileStorageService fileStorageService;

    public FinanceService(
            FeeStructureRepository feeStructureRepository,
            StudentInvoiceRepository invoiceRepository,
            StudentPaymentRepository paymentRepository,
            SchoolExpenseRepository expenseRepository,
            StudentRepository studentRepository,
            InstitutionRepository institutionRepository,
            FeeReceiptPdfGenerator receiptPdfGenerator,
            AuditService auditService
    ) {
        this(feeStructureRepository, invoiceRepository, paymentRepository, expenseRepository,
                studentRepository, institutionRepository, receiptPdfGenerator, auditService, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public FinanceService(
            FeeStructureRepository feeStructureRepository,
            StudentInvoiceRepository invoiceRepository,
            StudentPaymentRepository paymentRepository,
            SchoolExpenseRepository expenseRepository,
            StudentRepository studentRepository,
            InstitutionRepository institutionRepository,
            FeeReceiptPdfGenerator receiptPdfGenerator,
            AuditService auditService,
            LocalFileStorageService fileStorageService
    ) {
        this.feeStructureRepository = feeStructureRepository;
        this.invoiceRepository = invoiceRepository;
        this.paymentRepository = paymentRepository;
        this.expenseRepository = expenseRepository;
        this.studentRepository = studentRepository;
        this.institutionRepository = institutionRepository;
        this.receiptPdfGenerator = receiptPdfGenerator;
        this.auditService = auditService;
        this.fileStorageService = fileStorageService;
    }

    @Transactional(readOnly = true)
    public FinanceSummaryDto getSummary(UUID institutionId) {
        List<StudentInvoice> invoices = invoiceRepository.findAllByInstitutionIdOrderByCreatedAtDesc(institutionId);
        List<StudentPayment> payments = paymentRepository.findAllByInstitutionIdOrderByPaymentDateDescCreatedAtDesc(institutionId);
        List<SchoolExpense> expenses = expenseRepository.findAllByInstitutionIdOrderByExpenseDateDescCreatedAtDesc(institutionId);

        BigDecimal totalExpected = invoices.stream()
                .filter(i -> i.getStatus() != StudentInvoice.Status.CANCELLED)
                .map(StudentInvoice::getTotalAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal totalIncome = payments.stream()
                .map(StudentPayment::getAmountPaid)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal totalExpenses = expenses.stream()
                .map(SchoolExpense::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal pendingFees = invoices.stream()
                .filter(i -> i.getStatus() == StudentInvoice.Status.UNPAID || i.getStatus() == StudentInvoice.Status.PARTIAL)
                .map(StudentInvoice::getBalance)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal collectionRate = totalExpected.compareTo(BigDecimal.ZERO) > 0
                ? totalIncome.multiply(new BigDecimal("100")).divide(totalExpected, 1, RoundingMode.HALF_UP)
                : BigDecimal.ZERO.setScale(1, RoundingMode.HALF_UP);

        return new FinanceSummaryDto(
                totalIncome,
                totalExpenses,
                totalIncome.subtract(totalExpenses),
                pendingFees,
                collectionRate,
                "UGX"
        );
    }

    @Transactional
    public FeeStructureDto createFeeStructure(UUID institutionId, CreateFeeStructureRequest req) {
        FeeStructure fs = new FeeStructure();
        fs.setInstitutionId(institutionId);
        fs.setAcademicPeriodId(req.academicPeriodId());
        fs.setAcademicUnitId(req.academicUnitId());
        fs.setFeeCategory(req.feeCategory().trim());
        fs.setAmount(req.amount());
        fs.setDescription(req.description());
        return FeeStructureDto.from(feeStructureRepository.save(fs));
    }

    @Transactional(readOnly = true)
    public List<FeeStructureDto> listFeeStructures(UUID institutionId) {
        return feeStructureRepository.findAllByInstitutionIdOrderByCreatedAtDesc(institutionId)
                .stream().map(FeeStructureDto::from).toList();
    }

    @Transactional
    public StudentInvoiceDto createInvoice(UUID institutionId, CreateInvoiceRequest req, UUID actorUserId) {
        studentRepository.findByIdAndInstitutionId(req.studentId(), institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("STUDENT_NOT_FOUND", "Student not found in this school"));

        long seq = invoiceRepository.countByInstitutionId(institutionId) + 1;
        String invoiceNo = String.format("INV-%d-%05d", Year.now().getValue(), seq);

        StudentInvoice invoice = new StudentInvoice();
        invoice.setInstitutionId(institutionId);
        invoice.setStudentId(req.studentId());
        invoice.setAcademicPeriodId(req.academicPeriodId());
        invoice.setInvoiceNumber(invoiceNo);
        invoice.setFeeCategory(req.feeCategory().trim());
        invoice.setTotalAmount(req.totalAmount());
        invoice.setAmountPaid(BigDecimal.ZERO);
        invoice.setDueDate(req.dueDate());
        invoice.setStatus(StudentInvoice.Status.UNPAID);

        StudentInvoice saved = invoiceRepository.save(invoice);
        auditService.record(institutionId, actorUserId, "INVOICE_CREATED", "StudentInvoice",
                saved.getId(), AuditLog.AuditLevel.INFO, "Created invoice " + invoiceNo, null, null);
        return StudentInvoiceDto.from(saved);
    }

    @Transactional(readOnly = true)
    public List<StudentInvoiceDto> listInvoices(UUID institutionId, UUID studentId) {
        List<StudentInvoice> list = studentId != null
                ? invoiceRepository.findAllByInstitutionIdAndStudentIdOrderByCreatedAtDesc(institutionId, studentId)
                : invoiceRepository.findAllByInstitutionIdOrderByCreatedAtDesc(institutionId);
        return list.stream().map(StudentInvoiceDto::from).toList();
    }

    @Transactional
    public StudentPaymentDto recordPayment(UUID institutionId, RecordPaymentRequest req, UUID actorUserId) {
        StudentInvoice invoice = invoiceRepository.findByIdAndInstitutionId(req.invoiceId(), institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("INVOICE_NOT_FOUND", "Student invoice not found"));

        if (invoice.getStatus() == StudentInvoice.Status.PAID || invoice.getStatus() == StudentInvoice.Status.CANCELLED) {
            throw new BusinessValidationException("INVOICE_CLOSED", "Invoice is already " + invoice.getStatus());
        }
        if (req.amountPaid().compareTo(invoice.getBalance()) > 0) {
            throw new BusinessValidationException(
                    "PAYMENT_EXCEEDS_BALANCE",
                    "Payment amount exceeds remaining invoice balance of UGX " + invoice.getBalance()
            );
        }

        long seq = paymentRepository.countByInstitutionId(institutionId) + 1;
        String receiptNo = String.format("FP-%d-%05d", Year.now().getValue(), seq);

        StudentPayment payment = new StudentPayment();
        payment.setInstitutionId(institutionId);
        payment.setInvoiceId(invoice.getId());
        payment.setStudentId(invoice.getStudentId());
        payment.setReceiptNumber(receiptNo);
        payment.setAmountPaid(req.amountPaid());
        payment.setPaymentMethod(req.paymentMethod());
        payment.setPaymentDate(req.paymentDate() != null ? req.paymentDate() : LocalDate.now());
        payment.setNotes(req.notes());
        payment.setRecordedBy(actorUserId);

        StudentPayment savedPayment = paymentRepository.save(payment);

        BigDecimal newPaid = invoice.getAmountPaid().add(req.amountPaid());
        invoice.setAmountPaid(newPaid);
        invoice.setStatus(newPaid.compareTo(invoice.getTotalAmount()) == 0
                ? StudentInvoice.Status.PAID
                : StudentInvoice.Status.PARTIAL);
        invoiceRepository.save(invoice);

        auditService.record(institutionId, actorUserId, "PAYMENT_RECORDED", "StudentPayment",
                savedPayment.getId(), AuditLog.AuditLevel.SUCCESS, "Recorded payment " + receiptNo + " UGX " + req.amountPaid(),
                null, Map.of("receiptNumber", receiptNo, "amount", req.amountPaid()));

        return StudentPaymentDto.from(savedPayment);
    }

    @Transactional(readOnly = true)
    public List<StudentPaymentDto> listPayments(UUID institutionId) {
        return paymentRepository.findAllByInstitutionIdOrderByPaymentDateDescCreatedAtDesc(institutionId)
                .stream().map(StudentPaymentDto::from).toList();
    }

    @Transactional(readOnly = true)
    public byte[] generatePaymentReceiptPdf(UUID institutionId, UUID paymentId) {
        StudentPayment payment = paymentRepository.findByIdAndInstitutionId(paymentId, institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("PAYMENT_NOT_FOUND", "Payment record not found"));
        StudentInvoice invoice = invoiceRepository.findByIdAndInstitutionId(payment.getInvoiceId(), institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("INVOICE_NOT_FOUND", "Invoice not found"));
        Student student = studentRepository.findByIdAndInstitutionId(payment.getStudentId(), institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("STUDENT_NOT_FOUND", "Student not found"));
        Institution school = institutionRepository.findById(institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("INSTITUTION_NOT_FOUND", "Institution not found"));

        byte[] logoBytes = null;
        if (fileStorageService != null && school.getLogoKey() != null && !school.getLogoKey().isBlank()) {
            try (var is = fileStorageService.loadAsResource(school.getLogoKey()).getInputStream()) {
                logoBytes = is.readAllBytes();
            } catch (Exception ignored) {
                // Fall back to text-only header if logo file is absent on disk
            }
        }

        return receiptPdfGenerator.generatePdf(new FeeReceiptPdfGenerator.ReceiptData(
                school.getInstitutionName(),
                school.getDistrict() != null ? school.getDistrict() + ", " + school.getCountryCode() : school.getCountryCode(),
                payment.getReceiptNumber(),
                student.getFirstName() + " " + student.getLastName(),
                student.getAdmissionNumber(),
                invoice.getFeeCategory(),
                payment.getAmountPaid(),
                invoice.getBalance(),
                payment.getCurrencyCode(),
                payment.getPaymentMethod().name(),
                payment.getPaymentDate(),
                invoice.getInvoiceNumber(),
                payment.getProviderReference(),
                logoBytes,
                school.getPrimaryColor()
        ));
    }

    @Transactional
    public SchoolExpenseDto recordExpense(UUID institutionId, CreateExpenseRequest req, UUID actorUserId) {
        SchoolExpense expense = new SchoolExpense();
        expense.setInstitutionId(institutionId);
        expense.setCategory(req.category().trim());
        expense.setDescription(req.description().trim());
        expense.setAmount(req.amount());
        expense.setExpenseDate(req.expenseDate() != null ? req.expenseDate() : LocalDate.now());
        expense.setRecordedBy(actorUserId);
        return SchoolExpenseDto.from(expenseRepository.save(expense));
    }
}
