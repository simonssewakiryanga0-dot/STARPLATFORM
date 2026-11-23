package com.starplatform.modules.academic;

import com.starplatform.common.exception.BusinessValidationException;
import com.starplatform.common.exception.ConflictException;
import com.starplatform.common.exception.ResourceNotFoundException;
import com.starplatform.modules.academic.dto.AcademicDtos.CreateAcademicUnitRequest;
import com.starplatform.modules.academic.dto.AcademicDtos.CreateSubjectRequest;
import com.starplatform.modules.academic.entity.AcademicUnit;
import com.starplatform.modules.academic.entity.Subject;
import com.starplatform.modules.academic.repository.AcademicPeriodRepository;
import com.starplatform.modules.academic.repository.AcademicUnitRepository;
import com.starplatform.modules.academic.repository.AcademicYearRepository;
import com.starplatform.modules.academic.repository.SubjectRepository;
import com.starplatform.modules.academic.repository.UnitSubjectRepository;
import com.starplatform.modules.academic.service.AcademicService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AcademicServiceTest {

    @Mock private AcademicYearRepository yearRepository;
    @Mock private AcademicPeriodRepository periodRepository;
    @Mock private AcademicUnitRepository unitRepository;
    @Mock private SubjectRepository subjectRepository;
    @Mock private UnitSubjectRepository unitSubjectRepository;

    private AcademicService academicService;

    @BeforeEach
    void setUp() {
        academicService = new AcademicService(yearRepository, periodRepository, unitRepository, subjectRepository, unitSubjectRepository);
    }

    @Test
    void createSubjectRejectsWeightsThatDoNotSumTo100() {
        UUID instId = UUID.randomUUID();
        when(subjectRepository.existsByInstitutionIdAndSubjectCodeIgnoreCase(instId, "MAT-001")).thenReturn(false);

        CreateSubjectRequest req = new CreateSubjectRequest(
                "MAT-001", "Mathematics", Subject.SubjectType.SUBJECT, Subject.Category.CORE,
                null, 5, new BigDecimal("100"), new BigDecimal("50"),
                new BigDecimal("30"), new BigDecimal("50"), null
        );

        assertThatThrownBy(() -> academicService.createSubject(instId, req))
                .isInstanceOf(BusinessValidationException.class)
                .hasMessageContaining("100%");
    }

    @Test
    void createSubjectRejectsDuplicateCodeInSameSchool() {
        UUID instId = UUID.randomUUID();
        when(subjectRepository.existsByInstitutionIdAndSubjectCodeIgnoreCase(instId, "ENG-001")).thenReturn(true);

        CreateSubjectRequest req = new CreateSubjectRequest(
                "ENG-001", "English", Subject.SubjectType.SUBJECT, Subject.Category.CORE,
                null, 5, new BigDecimal("100"), new BigDecimal("50"),
                new BigDecimal("40"), new BigDecimal("60"), null
        );

        assertThatThrownBy(() -> academicService.createSubject(instId, req))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void createAcademicUnitRejectsParentOutsideInstitution() {
        UUID instId = UUID.randomUUID();
        UUID foreignParentId = UUID.randomUUID();
        when(unitRepository.existsByInstitutionIdAndUnitCodeIgnoreCase(instId, "P5-A")).thenReturn(false);
        when(unitRepository.findByIdAndInstitutionId(foreignParentId, instId)).thenReturn(Optional.empty());

        CreateAcademicUnitRequest req = new CreateAcademicUnitRequest(
                foreignParentId, "P5-A", "Primary Five A", AcademicUnit.UnitType.STREAM,
                "Primary", "A", 45, null, null
        );

        assertThatThrownBy(() -> academicService.createAcademicUnit(instId, req))
                .isInstanceOf(ResourceNotFoundException.class);
    }
}
