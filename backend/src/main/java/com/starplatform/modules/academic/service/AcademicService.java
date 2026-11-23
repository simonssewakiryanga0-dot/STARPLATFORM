package com.starplatform.modules.academic.service;

import com.starplatform.common.exception.BusinessValidationException;
import com.starplatform.common.exception.ConflictException;
import com.starplatform.common.exception.ResourceNotFoundException;
import com.starplatform.modules.academic.dto.AcademicDtos.AcademicPeriodDto;
import com.starplatform.modules.academic.dto.AcademicDtos.AcademicUnitDto;
import com.starplatform.modules.academic.dto.AcademicDtos.AcademicYearDto;
import com.starplatform.modules.academic.dto.AcademicDtos.AssignSubjectToUnitRequest;
import com.starplatform.modules.academic.dto.AcademicDtos.CreateAcademicPeriodRequest;
import com.starplatform.modules.academic.dto.AcademicDtos.CreateAcademicUnitRequest;
import com.starplatform.modules.academic.dto.AcademicDtos.CreateAcademicYearRequest;
import com.starplatform.modules.academic.dto.AcademicDtos.CreateSubjectRequest;
import com.starplatform.modules.academic.dto.AcademicDtos.SubjectDto;
import com.starplatform.modules.academic.dto.AcademicDtos.UnitSubjectDto;
import com.starplatform.modules.academic.dto.AcademicDtos.UpdateAcademicUnitRequest;
import com.starplatform.modules.academic.entity.AcademicPeriod;
import com.starplatform.modules.academic.entity.AcademicUnit;
import com.starplatform.modules.academic.entity.AcademicYear;
import com.starplatform.modules.academic.entity.Subject;
import com.starplatform.modules.academic.entity.UnitSubject;
import com.starplatform.modules.academic.repository.AcademicPeriodRepository;
import com.starplatform.modules.academic.repository.AcademicUnitRepository;
import com.starplatform.modules.academic.repository.AcademicYearRepository;
import com.starplatform.modules.academic.repository.SubjectRepository;
import com.starplatform.modules.academic.repository.UnitSubjectRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Manages institutional academic years, terms/semesters, hierarchical classes/programmes,
 * and subjects — strictly scoped to the verified institutionId.
 */
@Service
public class AcademicService {

    private static final BigDecimal HUNDRED = new BigDecimal("100.00");

    private final AcademicYearRepository yearRepository;
    private final AcademicPeriodRepository periodRepository;
    private final AcademicUnitRepository unitRepository;
    private final SubjectRepository subjectRepository;
    private final UnitSubjectRepository unitSubjectRepository;

    public AcademicService(
            AcademicYearRepository yearRepository,
            AcademicPeriodRepository periodRepository,
            AcademicUnitRepository unitRepository,
            SubjectRepository subjectRepository,
            UnitSubjectRepository unitSubjectRepository
    ) {
        this.yearRepository = yearRepository;
        this.periodRepository = periodRepository;
        this.unitRepository = unitRepository;
        this.subjectRepository = subjectRepository;
        this.unitSubjectRepository = unitSubjectRepository;
    }

    @Transactional(readOnly = true)
    public List<AcademicYearDto> listAcademicYears(UUID institutionId) {
        return yearRepository.findAllByInstitutionIdOrderByStartDateDesc(institutionId)
                .stream().map(AcademicYearDto::from).toList();
    }

    @Transactional
    public AcademicYearDto createAcademicYear(UUID institutionId, CreateAcademicYearRequest req) {
        if (!req.endDate().isAfter(req.startDate())) {
            throw new BusinessValidationException("INVALID_DATE_RANGE", "End date must be after start date");
        }
        if (yearRepository.existsByInstitutionIdAndYearNameIgnoreCase(institutionId, req.yearName().trim())) {
            throw new ConflictException("ACADEMIC_YEAR_EXISTS", "Academic year already exists: " + req.yearName());
        }

        AcademicYear year = new AcademicYear();
        year.setInstitutionId(institutionId);
        year.setYearName(req.yearName().trim());
        year.setStartDate(req.startDate());
        year.setEndDate(req.endDate());
        year.setStatus(req.status() != null ? req.status() : AcademicYear.Status.PLANNED);
        return AcademicYearDto.from(yearRepository.save(year));
    }

    @Transactional(readOnly = true)
    public List<AcademicPeriodDto> listAcademicPeriods(UUID institutionId, UUID academicYearId) {
        List<AcademicPeriod> list = academicYearId != null
                ? periodRepository.findAllByInstitutionIdAndAcademicYearIdOrderByStartDateAsc(institutionId, academicYearId)
                : periodRepository.findAllByInstitutionIdOrderByStartDateAsc(institutionId);
        return list.stream().map(AcademicPeriodDto::from).toList();
    }

    @Transactional
    public AcademicPeriodDto createAcademicPeriod(UUID institutionId, CreateAcademicPeriodRequest req) {
        if (!req.endDate().isAfter(req.startDate())) {
            throw new BusinessValidationException("INVALID_DATE_RANGE", "Period end date must be after start date");
        }
        yearRepository.findByIdAndInstitutionId(req.academicYearId(), institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("ACADEMIC_YEAR_NOT_FOUND", "Academic year not found in this institution"));

        AcademicPeriod period = new AcademicPeriod();
        period.setInstitutionId(institutionId);
        period.setAcademicYearId(req.academicYearId());
        period.setPeriodName(req.periodName().trim());
        period.setPeriodType(req.periodType() != null ? req.periodType() : AcademicPeriod.PeriodType.TERM);
        period.setStartDate(req.startDate());
        period.setEndDate(req.endDate());
        period.setStatus(req.status() != null ? req.status() : AcademicPeriod.Status.PLANNED);
        return AcademicPeriodDto.from(periodRepository.save(period));
    }

    @Transactional(readOnly = true)
    public List<AcademicUnitDto> listAcademicUnits(UUID institutionId) {
        return unitRepository.findAllByInstitutionIdOrderByUnitNameAsc(institutionId)
                .stream().map(AcademicUnitDto::from).toList();
    }

    @Transactional(readOnly = true)
    public List<AcademicUnitDto> listChildUnits(UUID institutionId, UUID parentUnitId) {
        return unitRepository.findAllByInstitutionIdAndParentUnitIdOrderByUnitNameAsc(institutionId, parentUnitId)
                .stream().map(AcademicUnitDto::from).toList();
    }

    @Transactional
    public AcademicUnitDto createAcademicUnit(UUID institutionId, CreateAcademicUnitRequest req) {
        String code = req.unitCode().trim().toUpperCase();
        if (unitRepository.existsByInstitutionIdAndUnitCodeIgnoreCase(institutionId, code)) {
            throw new ConflictException("ACADEMIC_UNIT_CODE_EXISTS", "Class/unit code already exists: " + code);
        }
        if (req.parentUnitId() != null) {
            unitRepository.findByIdAndInstitutionId(req.parentUnitId(), institutionId)
                    .orElseThrow(() -> new ResourceNotFoundException("PARENT_UNIT_NOT_FOUND", "Parent academic unit not found in this institution"));
        }

        AcademicUnit unit = new AcademicUnit();
        unit.setInstitutionId(institutionId);
        unit.setParentUnitId(req.parentUnitId());
        unit.setUnitCode(code);
        unit.setUnitName(req.unitName().trim());
        unit.setUnitType(req.unitType());
        unit.setAcademicLevel(req.academicLevel());
        unit.setStreamName(req.streamName());
        unit.setCapacity(req.capacity());
        unit.setClassTeacherUserId(req.classTeacherUserId());
        unit.setDescription(req.description());
        unit.setStatus(AcademicUnit.Status.ACTIVE);
        return AcademicUnitDto.from(unitRepository.save(unit));
    }

    @Transactional
    public AcademicUnitDto updateAcademicUnit(UUID institutionId, UUID unitId, UpdateAcademicUnitRequest req) {
        AcademicUnit unit = unitRepository.findByIdAndInstitutionId(unitId, institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("ACADEMIC_UNIT_NOT_FOUND", "Academic unit not found"));

        if (StringUtils.hasText(req.unitName())) unit.setUnitName(req.unitName().trim());
        if (req.academicLevel() != null) unit.setAcademicLevel(req.academicLevel());
        if (req.streamName() != null) unit.setStreamName(req.streamName());
        if (req.capacity() != null) unit.setCapacity(req.capacity());
        if (req.classTeacherUserId() != null) unit.setClassTeacherUserId(req.classTeacherUserId());
        if (req.description() != null) unit.setDescription(req.description());
        if (req.status() != null) unit.setStatus(req.status());
        return AcademicUnitDto.from(unitRepository.save(unit));
    }

    @Transactional(readOnly = true)
    public List<SubjectDto> listSubjects(UUID institutionId) {
        return subjectRepository.findAllByInstitutionIdOrderBySubjectNameAsc(institutionId)
                .stream().map(SubjectDto::from).toList();
    }

    @Transactional
    public SubjectDto createSubject(UUID institutionId, CreateSubjectRequest req) {
        String code = req.subjectCode().trim().toUpperCase();
        if (subjectRepository.existsByInstitutionIdAndSubjectCodeIgnoreCase(institutionId, code)) {
            throw new ConflictException("SUBJECT_CODE_EXISTS", "Subject code already exists: " + code);
        }

        BigDecimal maxMarks = req.maximumMarks() != null ? req.maximumMarks() : HUNDRED;
        BigDecimal passMark = req.passMark() != null ? req.passMark() : new BigDecimal("50.00");
        if (passMark.compareTo(maxMarks) > 0) {
            throw new BusinessValidationException("INVALID_PASS_MARK", "Pass mark cannot exceed maximum marks");
        }

        BigDecimal caWeight = req.caWeightPercentage() != null ? req.caWeightPercentage() : new BigDecimal("40.00");
        BigDecimal examWeight = req.examWeightPercentage() != null ? req.examWeightPercentage() : new BigDecimal("60.00");
        if (caWeight.add(examWeight).compareTo(HUNDRED) != 0) {
            throw new BusinessValidationException(
                    "INVALID_ASSESSMENT_WEIGHTS",
                    "Continuous Assessment and Examination weights must total exactly 100%"
            );
        }

        Subject subject = new Subject();
        subject.setInstitutionId(institutionId);
        subject.setSubjectCode(code);
        subject.setSubjectName(req.subjectName().trim());
        subject.setSubjectType(req.subjectType() != null ? req.subjectType() : Subject.SubjectType.SUBJECT);
        subject.setCategory(req.category() != null ? req.category() : Subject.Category.CORE);
        subject.setCreditUnits(req.creditUnits());
        subject.setWeeklyPeriods(req.weeklyPeriods());
        subject.setMaximumMarks(maxMarks);
        subject.setPassMark(passMark);
        subject.setCaWeightPercentage(caWeight);
        subject.setExamWeightPercentage(examWeight);
        subject.setDescription(req.description());
        subject.setStatus(Subject.Status.ACTIVE);
        return SubjectDto.from(subjectRepository.save(subject));
    }

    @Transactional
    public UnitSubjectDto assignSubjectToUnit(UUID institutionId, UUID academicUnitId, AssignSubjectToUnitRequest req) {
        unitRepository.findByIdAndInstitutionId(academicUnitId, institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("ACADEMIC_UNIT_NOT_FOUND", "Academic unit not found"));
        subjectRepository.findByIdAndInstitutionId(req.subjectId(), institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("SUBJECT_NOT_FOUND", "Subject not found"));
        yearRepository.findByIdAndInstitutionId(req.academicYearId(), institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("ACADEMIC_YEAR_NOT_FOUND", "Academic year not found"));

        if (unitSubjectRepository.existsByInstitutionIdAndAcademicUnitIdAndSubjectIdAndAcademicYearId(
                institutionId, academicUnitId, req.subjectId(), req.academicYearId())) {
            throw new ConflictException("UNIT_SUBJECT_EXISTS", "Subject is already assigned to this class for the academic year");
        }

        UnitSubject us = new UnitSubject();
        us.setInstitutionId(institutionId);
        us.setAcademicUnitId(academicUnitId);
        us.setSubjectId(req.subjectId());
        us.setAcademicYearId(req.academicYearId());
        us.setRequired(req.required());
        return UnitSubjectDto.from(unitSubjectRepository.save(us));
    }

    @Transactional(readOnly = true)
    public List<UnitSubjectDto> listUnitSubjects(UUID institutionId, UUID academicUnitId) {
        return unitSubjectRepository.findAllByInstitutionIdAndAcademicUnitId(institutionId, academicUnitId)
                .stream().map(UnitSubjectDto::from).toList();
    }
}
