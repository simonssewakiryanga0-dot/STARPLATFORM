package com.starplatform.modules.portal;

import com.starplatform.common.exception.ForbiddenException;
import com.starplatform.infrastructure.storage.LocalFileStorageService;
import com.starplatform.modules.academic.entity.AcademicUnit;
import com.starplatform.modules.academic.entity.AcademicYear;
import com.starplatform.modules.academic.repository.AcademicUnitRepository;
import com.starplatform.modules.academic.repository.AcademicYearRepository;
import com.starplatform.modules.finance.entity.StudentInvoice;
import com.starplatform.modules.finance.entity.StudentPayment;
import com.starplatform.modules.finance.repository.StudentInvoiceRepository;
import com.starplatform.modules.finance.repository.StudentPaymentRepository;
import com.starplatform.modules.finance.service.FinanceService;
import com.starplatform.modules.institutions.entity.Institution;
import com.starplatform.modules.institutions.repository.InstitutionRepository;
import com.starplatform.modules.portal.dto.ParentPortalDtos.ParentPortalOverviewDto;
import com.starplatform.modules.portal.entity.ParentStudentLink;
import com.starplatform.modules.portal.repository.ParentStudentLinkRepository;
import com.starplatform.modules.portal.service.ParentPortalService;
import com.starplatform.modules.students.entity.Enrollment;
import com.starplatform.modules.students.entity.Student;
import com.starplatform.modules.students.repository.EnrollmentRepository;
import com.starplatform.modules.students.repository.StudentRepository;
import com.starplatform.security.StarPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ParentPortalServiceTest {

    @Mock private ParentStudentLinkRepository linkRepository;
    @Mock private InstitutionRepository institutionRepository;
    @Mock private StudentRepository studentRepository;
    @Mock private EnrollmentRepository enrollmentRepository;
    @Mock private AcademicUnitRepository academicUnitRepository;
    @Mock private AcademicYearRepository academicYearRepository;
    @Mock private StudentInvoiceRepository invoiceRepository;
    @Mock private StudentPaymentRepository paymentRepository;
    @Mock private FinanceService financeService;
    @Mock private LocalFileStorageService fileStorageService;

    private ParentPortalService service;
    private UUID schoolId;
    private UUID parentUserId;
    private UUID linkedStudentId;
    private UUID unlinkedStudentId;
    private StarPrincipal parentPrincipal;

    @BeforeEach
    void setUp() {
        service = new ParentPortalService(
                linkRepository,
                institutionRepository,
                studentRepository,
                enrollmentRepository,
                academicUnitRepository,
                academicYearRepository,
                invoiceRepository,
                paymentRepository,
                financeService,
                fileStorageService
        );
        schoolId = UUID.randomUUID();
        parentUserId = UUID.randomUUID();
        linkedStudentId = UUID.randomUUID();
        unlinkedStudentId = UUID.randomUUID();
        parentPrincipal = new StarPrincipal(
                parentUserId, "parent@kampalastar.ug", "Jane", "Nambi",
                schoolId, false, List.of("PARENT"), List.of("parent.portal.read"), UUID.randomUUID()
        );
    }

    @Test
    void loadsSchoolBrandingLinkedStudentPhotoOverdueInvoicesAndReceiptPdf() {
        Institution school = new Institution();
        ReflectionTestUtils.setField(school, "id", schoolId);
        school.setInstitutionCode("KSA");
        school.setInstitutionName("Kampala Star Academy");
        school.setInstitutionType(Institution.InstitutionType.SECONDARY);
        school.setEmail("info@kampalastar.ug");
        school.setPrimaryColor("#114488");
        school.setSecondaryColor("#cc2222");
        school.setLoginAccentColor("#041d4d");
        school.setLogoKey("institutions/" + schoolId + "/logo/crest.png");

        ParentStudentLink link = new ParentStudentLink();
        link.setInstitutionId(schoolId);
        link.setParentUserId(parentUserId);
        link.setStudentId(linkedStudentId);
        link.setRelationship("MOTHER");

        Student student = new Student();
        ReflectionTestUtils.setField(student, "id", linkedStudentId);
        student.setInstitutionId(schoolId);
        student.setAdmissionNumber("KSA-2026-0004");
        student.setFirstName("Joseph");
        student.setLastName("Kiggundu");
        student.setProfileImageKey("institutions/" + schoolId + "/students/" + linkedStudentId + "/photo.jpg");

        UUID unitId = UUID.randomUUID();
        UUID yearId = UUID.randomUUID();
        AcademicUnit unit = new AcademicUnit();
        ReflectionTestUtils.setField(unit, "id", unitId);
        unit.setUnitCode("S1-A");
        unit.setUnitName("Senior One");
        unit.setStreamName("East");

        AcademicYear year = new AcademicYear();
        ReflectionTestUtils.setField(year, "id", yearId);
        year.setYearName("2026");

        Enrollment enrollment = new Enrollment();
        enrollment.setAcademicUnitId(unitId);
        enrollment.setAcademicYearId(yearId);
        enrollment.setEnrollmentStatus(Enrollment.Status.ACTIVE);
        enrollment.setRollNumber("04");

        UUID invoiceId = UUID.randomUUID();
        StudentInvoice inv = new StudentInvoice();
        ReflectionTestUtils.setField(inv, "id", invoiceId);
        inv.setInstitutionId(schoolId);
        inv.setStudentId(linkedStudentId);
        inv.setInvoiceNumber("INV-2026-001");
        inv.setFeeCategory("Tuition Term 1");
        inv.setTotalAmount(new BigDecimal("1000000"));
        inv.setAmountPaid(new BigDecimal("400000"));
        inv.setCurrencyCode("UGX");
        inv.setDueDate(LocalDate.now().minusDays(5));
        inv.setStatus(StudentInvoice.Status.PARTIAL);

        UUID paymentId = UUID.randomUUID();
        StudentPayment pay = new StudentPayment();
        ReflectionTestUtils.setField(pay, "id", paymentId);
        pay.setInstitutionId(schoolId);
        pay.setStudentId(linkedStudentId);
        pay.setInvoiceId(invoiceId);
        pay.setReceiptNumber("RCPT-2026-001");
        pay.setAmountPaid(new BigDecimal("400000"));
        pay.setCurrencyCode("UGX");
        pay.setPaymentMethod(StudentPayment.PaymentMethod.MOBILE_MONEY);
        pay.setPaymentDate(LocalDate.now().minusDays(2));

        when(institutionRepository.findById(schoolId)).thenReturn(Optional.of(school));
        when(linkRepository.findAllByInstitutionIdAndParentUserIdAndStatusOrderByPrimaryGuardianDescCreatedAtAsc(
                schoolId, parentUserId, ParentStudentLink.Status.ACTIVE)).thenReturn(List.of(link));
        when(academicUnitRepository.findAllByInstitutionIdOrderByUnitNameAsc(schoolId)).thenReturn(List.of(unit));
        when(academicYearRepository.findAllByInstitutionIdOrderByStartDateDesc(schoolId)).thenReturn(List.of(year));
        when(studentRepository.findByIdAndInstitutionId(linkedStudentId, schoolId)).thenReturn(Optional.of(student));
        when(enrollmentRepository.findAllByInstitutionIdAndStudentIdOrderByEnrollmentDateDesc(schoolId, linkedStudentId))
                .thenReturn(List.of(enrollment));
        when(invoiceRepository.findAllByInstitutionIdAndStudentIdOrderByCreatedAtDesc(schoolId, linkedStudentId))
                .thenReturn(List.of(inv));
        when(paymentRepository.findAllByInstitutionIdAndStudentIdOrderByPaymentDateDescCreatedAtDesc(schoolId, linkedStudentId))
                .thenReturn(List.of(pay));

        ParentPortalOverviewDto overview = service.getOverview(parentPrincipal);

        assertThat(overview.school().primaryColor()).isEqualTo("#114488");
        assertThat(overview.school().logoKey()).isEqualTo("institutions/" + schoolId + "/logo/crest.png");
        assertThat(overview.totalBalance()).isEqualByComparingTo("600000");
        assertThat(overview.children()).hasSize(1);
        assertThat(overview.children().get(0).student().profileImageKey()).isNotBlank();
        assertThat(overview.children().get(0).activeClassName()).isEqualTo("Senior One (East)");
        assertThat(overview.children().get(0).invoices().get(0).overdue()).isTrue();
        assertThat(overview.children().get(0).payments().get(0).receiptNumber()).isEqualTo("RCPT-2026-001");

        // Linked receipt download succeeds
        when(paymentRepository.findByIdAndInstitutionId(paymentId, schoolId)).thenReturn(Optional.of(pay));
        when(linkRepository.existsByInstitutionIdAndParentUserIdAndStudentIdAndStatus(
                schoolId, parentUserId, linkedStudentId, ParentStudentLink.Status.ACTIVE)).thenReturn(true);
        when(financeService.generatePaymentReceiptPdf(schoolId, paymentId)).thenReturn("%PDF-1.4".getBytes());

        ParentPortalService.GeneratedReceipt receipt = service.generateLinkedPaymentReceiptPdf(parentPrincipal, paymentId);
        assertThat(receipt.filename()).isEqualTo("fee-receipt-RCPT-2026-001.pdf");
        assertThat(receipt.content().length).isGreaterThan(0);
    }

    @Test
    void blocksParentFromAccessingUnlinkedStudentPhotoOrReceipt() {
        when(linkRepository.existsByInstitutionIdAndParentUserIdAndStudentIdAndStatus(
                schoolId, parentUserId, unlinkedStudentId, ParentStudentLink.Status.ACTIVE)).thenReturn(false);

        assertThatThrownBy(() -> service.loadLinkedStudentPhoto(parentPrincipal, unlinkedStudentId))
                .isInstanceOf(ForbiddenException.class);

        UUID otherPaymentId = UUID.randomUUID();
        StudentPayment otherPayment = new StudentPayment();
        ReflectionTestUtils.setField(otherPayment, "id", otherPaymentId);
        otherPayment.setInstitutionId(schoolId);
        otherPayment.setStudentId(unlinkedStudentId);
        when(paymentRepository.findByIdAndInstitutionId(otherPaymentId, schoolId)).thenReturn(Optional.of(otherPayment));

        assertThatThrownBy(() -> service.generateLinkedPaymentReceiptPdf(parentPrincipal, otherPaymentId))
                .isInstanceOf(ForbiddenException.class);
    }
}
