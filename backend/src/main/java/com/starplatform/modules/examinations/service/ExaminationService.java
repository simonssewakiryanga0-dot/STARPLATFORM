package com.starplatform.modules.examinations.service;

import com.starplatform.common.exception.BusinessValidationException;
import com.starplatform.common.exception.ConflictException;
import com.starplatform.common.exception.ResourceNotFoundException;
import com.starplatform.modules.academic.repository.AcademicPeriodRepository;
import com.starplatform.modules.academic.repository.AcademicYearRepository;
import com.starplatform.modules.academic.repository.SubjectRepository;
import com.starplatform.modules.audit.entity.AuditLog;
import com.starplatform.modules.audit.service.AuditService;
import com.starplatform.modules.examinations.dto.ExaminationDtos.CreateExaminationRequest;
import com.starplatform.modules.examinations.dto.ExaminationDtos.ExaminationDto;
import com.starplatform.modules.examinations.entity.Examination;
import com.starplatform.modules.examinations.repository.ExaminationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@Service
public class ExaminationService {

    private final ExaminationRepository examinationRepository;
    private final AcademicYearRepository academicYearRepository;
    private final AcademicPeriodRepository academicPeriodRepository;
    private final SubjectRepository subjectRepository;
    private final AuditService auditService;

    public ExaminationService(
            ExaminationRepository examinationRepository,
            AcademicYearRepository academicYearRepository,
            AcademicPeriodRepository academicPeriodRepository,
            SubjectRepository subjectRepository,
            AuditService auditService
    ) {
        this.examinationRepository = examinationRepository;
        this.academicYearRepository = academicYearRepository;
        this.academicPeriodRepository = academicPeriodRepository;
        this.subjectRepository = subjectRepository;
        this.auditService = auditService;
    }

    @Transactional(readOnly = true)
    public List<ExaminationDto> listExaminations(UUID institutionId) {
        return examinationRepository.findAllByInstitutionIdOrderByStartAtDescCreatedAtDesc(institutionId)
                .stream().map(ExaminationDto::from).toList();
    }

    @Transactional
    public ExaminationDto createExamination(UUID institutionId, CreateExaminationRequest req, UUID actorUserId) {
        academicYearRepository.findByIdAndInstitutionId(req.academicYearId(), institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("ACADEMIC_YEAR_NOT_FOUND", "Academic year not found"));
        academicPeriodRepository.findByIdAndInstitutionId(req.academicPeriodId(), institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("ACADEMIC_PERIOD_NOT_FOUND", "Academic period not found"));
        subjectRepository.findByIdAndInstitutionId(req.subjectId(), institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("SUBJECT_NOT_FOUND", "Subject not found"));

        BigDecimal totalMarks = req.totalMarks() != null ? req.totalMarks() : new BigDecimal("100.00");
        BigDecimal passMark = req.passMark() != null ? req.passMark() : new BigDecimal("50.00");
        if (passMark.compareTo(totalMarks) > 0) {
            throw new BusinessValidationException("INVALID_PASS_MARK", "Pass mark cannot exceed total marks");
        }

        if (req.startAt() != null && req.endAt() != null) {
            if (!req.endAt().isAfter(req.startAt())) {
                throw new BusinessValidationException("INVALID_EXAM_WINDOW", "Examination end time must be after start time");
            }
            if (req.academicUnitId() != null && examinationRepository.hasOverlappingExam(
                    institutionId, req.academicUnitId(), req.startAt(), req.endAt())) {
                throw new ConflictException("EXAM_SCHEDULE_CONFLICT", "Another examination is already scheduled for this class during that time window");
            }
        }

        Examination exam = new Examination();
        exam.setInstitutionId(institutionId);
        exam.setAcademicYearId(req.academicYearId());
        exam.setAcademicPeriodId(req.academicPeriodId());
        exam.setSubjectId(req.subjectId());
        exam.setAcademicUnitId(req.academicUnitId());
        exam.setExaminationName(req.examinationName().trim());
        exam.setExaminationType(StringUtils.hasText(req.examinationType()) ? req.examinationType().trim() : "TERM_EXAM");
        exam.setExaminationMode(req.examinationMode() != null ? req.examinationMode() : Examination.ExaminationMode.PHYSICAL);
        exam.setTotalMarks(totalMarks);
        exam.setPassMark(passMark);
        exam.setStartAt(req.startAt());
        exam.setEndAt(req.endAt());
        exam.setDurationMinutes(req.durationMinutes());
        exam.setVenue(req.venue());
        exam.setInstructions(req.instructions());
        exam.setStatus(req.startAt() != null ? Examination.Status.SCHEDULED : Examination.Status.DRAFT);
        exam.setCreatedBy(actorUserId);

        Examination saved = examinationRepository.save(exam);
        auditService.record(institutionId, actorUserId, "EXAMINATION_CREATED", "Examination",
                saved.getId(), AuditLog.AuditLevel.SUCCESS, "Created examination: " + saved.getExaminationName(), null, null);
        return ExaminationDto.from(saved);
    }

    @Transactional
    public ExaminationDto changeStatus(UUID institutionId, UUID examId, Examination.Status newStatus, UUID actorUserId) {
        Examination exam = examinationRepository.findByIdAndInstitutionId(examId, institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("EXAMINATION_NOT_FOUND", "Examination not found"));
        exam.setStatus(newStatus);
        Examination saved = examinationRepository.save(exam);
        auditService.record(institutionId, actorUserId, "EXAMINATION_STATUS_CHANGED", "Examination",
                saved.getId(), AuditLog.AuditLevel.INFO, "Examination status set to " + newStatus, null, null);
        return ExaminationDto.from(saved);
    }
}
