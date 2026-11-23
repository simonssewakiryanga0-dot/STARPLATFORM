package com.starplatform.modules.teachers;

import com.starplatform.common.exception.ConflictException;
import com.starplatform.infrastructure.storage.LocalFileStorageService;
import com.starplatform.modules.academic.repository.AcademicUnitRepository;
import com.starplatform.modules.academic.repository.AcademicYearRepository;
import com.starplatform.modules.academic.repository.SubjectRepository;
import com.starplatform.modules.audit.service.AuditService;
import com.starplatform.modules.institutions.entity.Institution;
import com.starplatform.modules.institutions.repository.InstitutionRepository;
import com.starplatform.modules.teachers.dto.TeacherDtos.RegisterTeacherRequest;
import com.starplatform.modules.teachers.dto.TeacherDtos.TeacherDto;
import com.starplatform.modules.teachers.entity.Teacher;
import com.starplatform.modules.teachers.repository.TeacherRepository;
import com.starplatform.modules.teachers.repository.TeachingAssignmentRepository;
import com.starplatform.modules.teachers.service.TeacherService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TeacherServiceTest {

    @Mock private TeacherRepository teacherRepository;
    @Mock private TeachingAssignmentRepository assignmentRepository;
    @Mock private InstitutionRepository institutionRepository;
    @Mock private AcademicUnitRepository academicUnitRepository;
    @Mock private SubjectRepository subjectRepository;
    @Mock private AcademicYearRepository academicYearRepository;
    @Mock private LocalFileStorageService fileStorageService;
    @Mock private AuditService auditService;

    private TeacherService teacherService;

    @BeforeEach
    void setUp() {
        teacherService = new TeacherService(
                teacherRepository, assignmentRepository, institutionRepository,
                academicUnitRepository, subjectRepository, academicYearRepository,
                fileStorageService, auditService
        );
    }

    @Test
    void registerTeacherAutoGeneratesStaffNumber() {
        UUID instId = UUID.randomUUID();
        Institution school = new Institution();
        school.setInstitutionCode("TNT");

        when(institutionRepository.findById(instId)).thenReturn(Optional.of(school));
        when(teacherRepository.countByInstitutionId(instId)).thenReturn(0L);
        when(teacherRepository.existsByInstitutionIdAndStaffNumberIgnoreCase(eq(instId), anyString())).thenReturn(false);
        when(teacherRepository.save(any(Teacher.class))).thenAnswer(inv -> inv.getArgument(0));

        RegisterTeacherRequest req = new RegisterTeacherRequest(
                null, "Daniel", "Kato", "Male", null, "daniel.kato@tntschool.ac.ug",
                "+256700987654", "Mathematics", "B.Sc. Mathematics", 8,
                Teacher.EmploymentType.FULL_TIME, "Mathematics", "Kampala", "Kampala",
                "Ugandan", "Jane Kato", "+256700111222", "Senior teacher", null
        );

        TeacherDto result = teacherService.registerTeacher(instId, req, UUID.randomUUID());
        assertThat(result.staffNumber()).isEqualTo("TNT-TEA-001");
    }

    @Test
    void registerTeacherRejectsDuplicateStaffNumber() {
        UUID instId = UUID.randomUUID();
        when(teacherRepository.existsByInstitutionIdAndStaffNumberIgnoreCase(instId, "TNT-TEA-001")).thenReturn(true);

        RegisterTeacherRequest req = new RegisterTeacherRequest(
                "TNT-TEA-001", "Daniel", "Kato", null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null
        );

        assertThatThrownBy(() -> teacherService.registerTeacher(instId, req, UUID.randomUUID()))
                .isInstanceOf(ConflictException.class);
    }
}
