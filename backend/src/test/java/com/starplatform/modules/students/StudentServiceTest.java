package com.starplatform.modules.students;

import com.starplatform.common.exception.ConflictException;
import com.starplatform.infrastructure.storage.LocalFileStorageService;
import com.starplatform.modules.academic.entity.AcademicUnit;
import com.starplatform.modules.academic.entity.AcademicYear;
import com.starplatform.modules.academic.repository.AcademicUnitRepository;
import com.starplatform.modules.academic.repository.AcademicYearRepository;
import com.starplatform.modules.audit.service.AuditService;
import com.starplatform.modules.institutions.entity.Institution;
import com.starplatform.modules.institutions.repository.InstitutionRepository;
import com.starplatform.modules.students.dto.StudentDtos.CreateEnrollmentRequest;
import com.starplatform.modules.students.dto.StudentDtos.RegisterStudentRequest;
import com.starplatform.modules.students.dto.StudentDtos.StudentDto;
import com.starplatform.modules.students.entity.Enrollment;
import com.starplatform.modules.students.entity.Student;
import com.starplatform.modules.students.repository.EnrollmentRepository;
import com.starplatform.modules.students.repository.StudentRepository;
import com.starplatform.modules.students.service.StudentService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class StudentServiceTest {

    @Mock private StudentRepository studentRepository;
    @Mock private EnrollmentRepository enrollmentRepository;
    @Mock private InstitutionRepository institutionRepository;
    @Mock private AcademicYearRepository academicYearRepository;
    @Mock private AcademicUnitRepository academicUnitRepository;
    @Mock private LocalFileStorageService fileStorageService;
    @Mock private AuditService auditService;

    private StudentService studentService;

    @BeforeEach
    void setUp() {
        studentService = new StudentService(
                studentRepository, enrollmentRepository, institutionRepository,
                academicYearRepository, academicUnitRepository, fileStorageService, auditService
        );
    }

    @Test
    void registerStudentAutoGeneratesAdmissionNumberWithSchoolCode() {
        UUID instId = UUID.randomUUID();
        Institution school = new Institution();
        school.setInstitutionCode("TTJS");

        when(institutionRepository.findById(instId)).thenReturn(Optional.of(school));
        when(studentRepository.countByInstitutionId(instId)).thenReturn(0L);
        when(studentRepository.existsByInstitutionIdAndAdmissionNumberIgnoreCase(eq(instId), anyString())).thenReturn(false);
        when(studentRepository.save(any(Student.class))).thenAnswer(inv -> inv.getArgument(0));

        RegisterStudentRequest req = new RegisterStudentRequest(
                null, "Grace", null, "Nankinga", LocalDate.of(2015, 3, 12), "Female",
                "grace@ttjs.ac.ug", null, "Kampala", "Sarah Nankinga", "+256700123456", null,
                null, null, null, null, null
        );

        StudentDto result = studentService.registerStudent(instId, req, UUID.randomUUID());
        assertThat(result.admissionNumber()).startsWith("TTJS-").endsWith("-0001");
        assertThat(result.firstName()).isEqualTo("Grace");
    }

    @Test
    void registerStudentRejectsDuplicateAdmissionNumberInSameSchool() {
        UUID instId = UUID.randomUUID();
        when(studentRepository.existsByInstitutionIdAndAdmissionNumberIgnoreCase(instId, "STU-2026-001")).thenReturn(true);

        RegisterStudentRequest req = new RegisterStudentRequest(
                "STU-2026-001", "Grace", null, "Nankinga", null, null,
                null, null, null, null, null, null, null, null, null, null, null
        );

        assertThatThrownBy(() -> studentService.registerStudent(instId, req, UUID.randomUUID()))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void enrollStudentPreventsDuplicateActiveEnrollmentInSameAcademicYear() {
        UUID instId = UUID.randomUUID();
        UUID studentId = UUID.randomUUID();
        UUID yearId = UUID.randomUUID();
        UUID unitId = UUID.randomUUID();

        when(studentRepository.findByIdAndInstitutionId(studentId, instId)).thenReturn(Optional.of(new Student()));
        when(academicYearRepository.findByIdAndInstitutionId(yearId, instId)).thenReturn(Optional.of(new AcademicYear()));
        when(academicUnitRepository.findByIdAndInstitutionId(unitId, instId)).thenReturn(Optional.of(new AcademicUnit()));
        when(enrollmentRepository.existsByInstitutionIdAndStudentIdAndAcademicYearIdAndEnrollmentStatus(
                instId, studentId, yearId, Enrollment.Status.ACTIVE)).thenReturn(true);

        CreateEnrollmentRequest req = new CreateEnrollmentRequest(studentId, yearId, unitId, "01", LocalDate.now());
        assertThatThrownBy(() -> studentService.enrollStudent(instId, req, UUID.randomUUID()))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("active enrollment");
    }
}
