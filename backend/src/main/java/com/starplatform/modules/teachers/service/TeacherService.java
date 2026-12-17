package com.starplatform.modules.teachers.service;

import com.starplatform.common.exception.ConflictException;
import com.starplatform.common.exception.ResourceNotFoundException;
import com.starplatform.common.response.PageResponse;
import com.starplatform.infrastructure.storage.LocalFileStorageService;
import com.starplatform.modules.academic.repository.AcademicUnitRepository;
import com.starplatform.modules.academic.repository.AcademicYearRepository;
import com.starplatform.modules.academic.repository.SubjectRepository;
import com.starplatform.modules.audit.entity.AuditLog;
import com.starplatform.modules.audit.service.AuditService;
import com.starplatform.modules.institutions.entity.Institution;
import com.starplatform.modules.institutions.repository.InstitutionRepository;
import com.starplatform.modules.teachers.dto.TeacherDtos.CreateTeachingAssignmentRequest;
import com.starplatform.modules.teachers.dto.TeacherDtos.RegisterTeacherRequest;
import com.starplatform.modules.teachers.dto.TeacherDtos.TeacherDto;
import com.starplatform.modules.teachers.dto.TeacherDtos.TeachingAssignmentDto;
import com.starplatform.modules.teachers.dto.TeacherDtos.UpdateTeacherRequest;
import com.starplatform.modules.teachers.entity.Teacher;
import com.starplatform.modules.teachers.entity.TeachingAssignment;
import com.starplatform.modules.teachers.repository.TeacherRepository;
import com.starplatform.modules.teachers.repository.TeachingAssignmentRepository;
import org.springframework.core.io.Resource;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class TeacherService {

    private final TeacherRepository teacherRepository;
    private final TeachingAssignmentRepository assignmentRepository;
    private final InstitutionRepository institutionRepository;
    private final AcademicUnitRepository academicUnitRepository;
    private final SubjectRepository subjectRepository;
    private final AcademicYearRepository academicYearRepository;
    private final LocalFileStorageService fileStorageService;
    private final AuditService auditService;

    public TeacherService(
            TeacherRepository teacherRepository,
            TeachingAssignmentRepository assignmentRepository,
            InstitutionRepository institutionRepository,
            AcademicUnitRepository academicUnitRepository,
            SubjectRepository subjectRepository,
            AcademicYearRepository academicYearRepository,
            LocalFileStorageService fileStorageService,
            AuditService auditService
    ) {
        this.teacherRepository = teacherRepository;
        this.assignmentRepository = assignmentRepository;
        this.institutionRepository = institutionRepository;
        this.academicUnitRepository = academicUnitRepository;
        this.subjectRepository = subjectRepository;
        this.academicYearRepository = academicYearRepository;
        this.fileStorageService = fileStorageService;
        this.auditService = auditService;
    }

    @Transactional(readOnly = true)
    public PageResponse<TeacherDto> listTeachers(
            UUID institutionId, Teacher.EmploymentStatus status, String department, String search, Pageable pageable
    ) {
        Page<TeacherDto> page = teacherRepository
                .searchByInstitution(institutionId, status, trimOrNull(department), trimOrNull(search), pageable)
                .map(TeacherDto::from);
        return PageResponse.from(page);
    }

    @Transactional(readOnly = true)
    public TeacherDto getTeacher(UUID institutionId, UUID teacherId) {
        return TeacherDto.from(findTeacherOrThrow(institutionId, teacherId));
    }

    @Transactional
    public TeacherDto registerTeacher(UUID institutionId, RegisterTeacherRequest req, UUID actorUserId) {
        String staffNumber = StringUtils.hasText(req.staffNumber())
                ? req.staffNumber().trim().toUpperCase()
                : generateStaffNumber(institutionId);

        if (teacherRepository.existsByInstitutionIdAndStaffNumberIgnoreCase(institutionId, staffNumber)) {
            throw new ConflictException("DUPLICATE_STAFF_NUMBER", "Staff number already exists in this school: " + staffNumber);
        }

        Teacher teacher = new Teacher();
        teacher.setInstitutionId(institutionId);
        teacher.setStaffNumber(staffNumber);
        teacher.setFirstName(req.firstName().trim());
        teacher.setLastName(req.lastName().trim());
        teacher.setGender(trimOrNull(req.gender()));
        teacher.setDateOfBirth(req.dateOfBirth());
        teacher.setEmail(trimOrNull(req.email()));
        teacher.setPhoneNumber(trimOrNull(req.phoneNumber()));
        teacher.setDepartment(trimOrNull(req.department()));
        teacher.setQualification(trimOrNull(req.qualification()));
        teacher.setExperienceYears(req.experienceYears() != null ? req.experienceYears() : 0);
        teacher.setEmploymentType(req.employmentType() != null ? req.employmentType() : Teacher.EmploymentType.FULL_TIME);
        teacher.setSpecialization(trimOrNull(req.specialization()));
        teacher.setEmploymentStatus(Teacher.EmploymentStatus.ACTIVE);
        teacher.setAddress(trimOrNull(req.address()));
        teacher.setHomeTown(trimOrNull(req.homeTown()));
        teacher.setNationality(StringUtils.hasText(req.nationality()) ? req.nationality().trim() : "Ugandan");
        teacher.setNextOfKinName(trimOrNull(req.nextOfKinName()));
        teacher.setNextOfKinPhone(trimOrNull(req.nextOfKinPhone()));
        teacher.setBio(trimOrNull(req.bio()));
        teacher.setJoinedAt(req.joinedAt() != null ? req.joinedAt() : LocalDate.now());

        Teacher saved = teacherRepository.save(teacher);
        auditService.record(institutionId, actorUserId, "TEACHER_REGISTERED", "Teacher",
                saved.getId(), AuditLog.AuditLevel.SUCCESS, "Registered teacher " + saved.getStaffNumber(),
                null, Map.of("staffNumber", saved.getStaffNumber(), "name", saved.getFirstName() + " " + saved.getLastName()));
        return TeacherDto.from(saved);
    }

    @Transactional
    public TeacherDto updateTeacher(UUID institutionId, UUID teacherId, UpdateTeacherRequest req, UUID actorUserId) {
        Teacher teacher = findTeacherOrThrow(institutionId, teacherId);

        if (StringUtils.hasText(req.firstName())) teacher.setFirstName(req.firstName().trim());
        if (StringUtils.hasText(req.lastName())) teacher.setLastName(req.lastName().trim());
        if (req.email() != null) teacher.setEmail(trimOrNull(req.email()));
        if (req.phoneNumber() != null) teacher.setPhoneNumber(trimOrNull(req.phoneNumber()));
        if (req.department() != null) teacher.setDepartment(trimOrNull(req.department()));
        if (req.qualification() != null) teacher.setQualification(trimOrNull(req.qualification()));
        if (req.experienceYears() != null) teacher.setExperienceYears(req.experienceYears());
        if (req.employmentType() != null) teacher.setEmploymentType(req.employmentType());
        if (req.specialization() != null) teacher.setSpecialization(trimOrNull(req.specialization()));
        if (req.address() != null) teacher.setAddress(trimOrNull(req.address()));
        if (req.bio() != null) teacher.setBio(trimOrNull(req.bio()));

        Teacher saved = teacherRepository.save(teacher);
        auditService.record(institutionId, actorUserId, "TEACHER_UPDATED", "Teacher",
                saved.getId(), AuditLog.AuditLevel.INFO, "Updated teacher " + saved.getStaffNumber(), null, null);
        return TeacherDto.from(saved);
    }

    @Transactional
    public TeacherDto changeStatus(UUID institutionId, UUID teacherId, Teacher.EmploymentStatus status, UUID actorUserId) {
        Teacher teacher = findTeacherOrThrow(institutionId, teacherId);
        teacher.setEmploymentStatus(status);
        Teacher saved = teacherRepository.save(teacher);
        auditService.record(institutionId, actorUserId, "TEACHER_STATUS_CHANGED", "Teacher",
                saved.getId(), AuditLog.AuditLevel.INFO, "Teacher status changed to " + status, null, null);
        return TeacherDto.from(saved);
    }

    public static final long MAX_TEACHER_PHOTO_BYTES = 2L * 1024L * 1024L; // 2 MB

    public record PhotoResource(Resource resource, MediaType mediaType) {
    }

    @Transactional
    public TeacherDto uploadPhoto(UUID institutionId, UUID teacherId, MultipartFile file) {
        Teacher teacher = findTeacherOrThrow(institutionId, teacherId);
        String oldKey = teacher.getProfileImageKey();
        String newKey = fileStorageService.storeImage(
                "institutions/" + institutionId + "/teachers/" + teacherId,
                file,
                MAX_TEACHER_PHOTO_BYTES
        );
        teacher.setProfileImageKey(newKey);
        Teacher saved = teacherRepository.save(teacher);
        fileStorageService.deleteIfExists(oldKey);
        return TeacherDto.from(saved);
    }

    @Transactional
    public TeacherDto deletePhoto(UUID institutionId, UUID teacherId, UUID actorUserId) {
        Teacher teacher = findTeacherOrThrow(institutionId, teacherId);
        String oldKey = teacher.getProfileImageKey();
        if (!StringUtils.hasText(oldKey)) {
            throw new ResourceNotFoundException("TEACHER_PHOTO_NOT_FOUND", "Teacher has no uploaded photo");
        }
        teacher.setProfileImageKey(null);
        Teacher saved = teacherRepository.save(teacher);
        fileStorageService.deleteIfExists(oldKey);
        auditService.record(institutionId, actorUserId, "TEACHER_PHOTO_REMOVED", "Teacher",
                saved.getId(), AuditLog.AuditLevel.INFO, "Removed photo for teacher " + saved.getStaffNumber(), null, null);
        return TeacherDto.from(saved);
    }

    @Transactional(readOnly = true)
    public PhotoResource loadPhotoResource(UUID institutionId, UUID teacherId) {
        Teacher teacher = findTeacherOrThrow(institutionId, teacherId);
        if (!StringUtils.hasText(teacher.getProfileImageKey())) {
            throw new ResourceNotFoundException("TEACHER_PHOTO_NOT_FOUND", "Teacher photo has not been uploaded");
        }
        String key = teacher.getProfileImageKey();
        return new PhotoResource(
                fileStorageService.loadAsResource(key),
                fileStorageService.detectMediaType(key)
        );
    }

    @Transactional
    public TeachingAssignmentDto assignTeacher(UUID institutionId, CreateTeachingAssignmentRequest req, UUID actorUserId) {
        findTeacherOrThrow(institutionId, req.teacherId());
        academicUnitRepository.findByIdAndInstitutionId(req.academicUnitId(), institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("ACADEMIC_UNIT_NOT_FOUND", "Class/unit not found in this school"));
        subjectRepository.findByIdAndInstitutionId(req.subjectId(), institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("SUBJECT_NOT_FOUND", "Subject not found in this school"));
        academicYearRepository.findByIdAndInstitutionId(req.academicYearId(), institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("ACADEMIC_YEAR_NOT_FOUND", "Academic year not found in this school"));

        if (assignmentRepository.existsByInstitutionIdAndTeacherIdAndAcademicUnitIdAndSubjectIdAndAcademicYearIdAndStatus(
                institutionId, req.teacherId(), req.academicUnitId(), req.subjectId(), req.academicYearId(), TeachingAssignment.Status.ACTIVE)) {
            throw new ConflictException("DUPLICATE_TEACHING_ASSIGNMENT", "Teacher is already assigned to this class and subject");
        }

        TeachingAssignment ta = new TeachingAssignment();
        ta.setInstitutionId(institutionId);
        ta.setTeacherId(req.teacherId());
        ta.setAcademicUnitId(req.academicUnitId());
        ta.setSubjectId(req.subjectId());
        ta.setAcademicYearId(req.academicYearId());
        ta.setAcademicPeriodId(req.academicPeriodId());
        ta.setAssignedBy(actorUserId);
        ta.setStatus(TeachingAssignment.Status.ACTIVE);

        TeachingAssignment saved = assignmentRepository.save(ta);
        auditService.record(institutionId, actorUserId, "TEACHING_ASSIGNMENT_CREATED", "TeachingAssignment",
                saved.getId(), AuditLog.AuditLevel.SUCCESS, "Assigned teacher to class and subject", null, null);
        return TeachingAssignmentDto.from(saved);
    }

    @Transactional(readOnly = true)
    public List<TeachingAssignmentDto> listAssignments(UUID institutionId, UUID teacherId) {
        List<TeachingAssignment> list = teacherId != null
                ? assignmentRepository.findAllByInstitutionIdAndTeacherIdOrderByCreatedAtDesc(institutionId, teacherId)
                : assignmentRepository.findAllByInstitutionIdAndStatusOrderByCreatedAtDesc(institutionId, TeachingAssignment.Status.ACTIVE);
        return list.stream().map(TeachingAssignmentDto::from).toList();
    }

    @Transactional
    public void endAssignment(UUID institutionId, UUID assignmentId, UUID actorUserId) {
        TeachingAssignment ta = assignmentRepository.findByIdAndInstitutionId(assignmentId, institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("ASSIGNMENT_NOT_FOUND", "Teaching assignment not found"));
        ta.setStatus(TeachingAssignment.Status.COMPLETED);
        assignmentRepository.save(ta);
        auditService.record(institutionId, actorUserId, "TEACHING_ASSIGNMENT_ENDED", "TeachingAssignment",
                ta.getId(), AuditLog.AuditLevel.INFO, "Ended teaching assignment", null, null);
    }

    private String generateStaffNumber(UUID institutionId) {
        String prefix = institutionRepository.findById(institutionId)
                .map(Institution::getInstitutionCode)
                .orElse("TCH");
        long nextSeq = teacherRepository.countByInstitutionId(institutionId) + 1;
        String candidate = String.format("%s-TEA-%03d", prefix.toUpperCase(), nextSeq);
        while (teacherRepository.existsByInstitutionIdAndStaffNumberIgnoreCase(institutionId, candidate)) {
            nextSeq++;
            candidate = String.format("%s-TEA-%03d", prefix.toUpperCase(), nextSeq);
        }
        return candidate;
    }

    private Teacher findTeacherOrThrow(UUID institutionId, UUID teacherId) {
        return teacherRepository.findByIdAndInstitutionId(teacherId, institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("TEACHER_NOT_FOUND", "Teacher not found in this institution"));
    }

    private String trimOrNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }
}
