package com.starplatform.modules.students.service;

import com.starplatform.common.exception.ConflictException;
import com.starplatform.common.exception.ResourceNotFoundException;
import com.starplatform.common.response.PageResponse;
import com.starplatform.infrastructure.storage.LocalFileStorageService;
import com.starplatform.modules.academic.repository.AcademicUnitRepository;
import com.starplatform.modules.academic.repository.AcademicYearRepository;
import com.starplatform.modules.audit.entity.AuditLog;
import com.starplatform.modules.audit.service.AuditService;
import com.starplatform.modules.institutions.entity.Institution;
import com.starplatform.modules.institutions.repository.InstitutionRepository;
import com.starplatform.modules.students.dto.StudentDtos.CreateEnrollmentRequest;
import com.starplatform.modules.students.dto.StudentDtos.EnrollmentDto;
import com.starplatform.modules.students.dto.StudentDtos.RegisterStudentRequest;
import com.starplatform.modules.students.dto.StudentDtos.StudentDto;
import com.starplatform.modules.students.dto.StudentDtos.UpdateStudentRequest;
import com.starplatform.modules.students.entity.Enrollment;
import com.starplatform.modules.students.entity.Student;
import com.starplatform.modules.students.repository.EnrollmentRepository;
import com.starplatform.modules.students.repository.StudentRepository;
import org.springframework.core.io.Resource;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Institutional student registration, profile updates, photo uploads, and enrollment history.
 */
@Service
public class StudentService {

    public static final long MAX_STUDENT_PHOTO_BYTES = 2L * 1024L * 1024L; // 2 MB strict student photo limit

    private final StudentRepository studentRepository;
    private final EnrollmentRepository enrollmentRepository;
    private final InstitutionRepository institutionRepository;
    private final AcademicYearRepository academicYearRepository;
    private final AcademicUnitRepository academicUnitRepository;
    private final LocalFileStorageService fileStorageService;
    private final AuditService auditService;

    public StudentService(
            StudentRepository studentRepository,
            EnrollmentRepository enrollmentRepository,
            InstitutionRepository institutionRepository,
            AcademicYearRepository academicYearRepository,
            AcademicUnitRepository academicUnitRepository,
            LocalFileStorageService fileStorageService,
            AuditService auditService
    ) {
        this.studentRepository = studentRepository;
        this.enrollmentRepository = enrollmentRepository;
        this.institutionRepository = institutionRepository;
        this.academicYearRepository = academicYearRepository;
        this.academicUnitRepository = academicUnitRepository;
        this.fileStorageService = fileStorageService;
        this.auditService = auditService;
    }

    @Transactional(readOnly = true)
    public PageResponse<StudentDto> listStudents(UUID institutionId, Student.Status status, String search, Pageable pageable) {
        Page<StudentDto> page = studentRepository
                .searchByInstitution(institutionId, status, trimOrNull(search), pageable)
                .map(StudentDto::from);
        return PageResponse.from(page);
    }

    @Transactional(readOnly = true)
    public StudentDto getStudent(UUID institutionId, UUID studentId) {
        return StudentDto.from(findStudentOrThrow(institutionId, studentId));
    }

    @Transactional
    public StudentDto registerStudent(UUID institutionId, RegisterStudentRequest req, UUID actorUserId) {
        String admissionNumber = StringUtils.hasText(req.admissionNumber())
                ? req.admissionNumber().trim().toUpperCase()
                : generateAdmissionNumber(institutionId);

        if (studentRepository.existsByInstitutionIdAndAdmissionNumberIgnoreCase(institutionId, admissionNumber)) {
            throw new ConflictException("DUPLICATE_ADMISSION_NUMBER", "Admission number already exists in this school: " + admissionNumber);
        }

        Student student = new Student();
        student.setInstitutionId(institutionId);
        student.setAdmissionNumber(admissionNumber);
        student.setFirstName(req.firstName().trim());
        student.setMiddleName(trimOrNull(req.middleName()));
        student.setLastName(req.lastName().trim());
        student.setDateOfBirth(req.dateOfBirth());
        student.setGender(trimOrNull(req.gender()));
        student.setEmail(trimOrNull(req.email()));
        student.setPhoneNumber(trimOrNull(req.phoneNumber()));
        student.setAddress(trimOrNull(req.address()));
        student.setGuardianName(trimOrNull(req.guardianName()));
        student.setGuardianPhone(trimOrNull(req.guardianPhone()));
        student.setGuardianEmail(trimOrNull(req.guardianEmail()));
        student.setAdmissionDate(req.admissionDate() != null ? req.admissionDate() : LocalDate.now());
        student.setStatus(Student.Status.ACTIVE);
        student.setNotes(trimOrNull(req.notes()));

        Student saved = studentRepository.save(student);

        if (req.academicYearId() != null && req.academicUnitId() != null) {
            enrollStudentInternal(institutionId, saved.getId(), req.academicYearId(), req.academicUnitId(),
                    req.rollNumber(), saved.getAdmissionDate());
        }

        auditService.record(institutionId, actorUserId, "STUDENT_REGISTERED", "Student",
                saved.getId(), AuditLog.AuditLevel.SUCCESS, "Registered student " + saved.getAdmissionNumber(),
                null, Map.of("admissionNumber", saved.getAdmissionNumber(), "name", saved.getFirstName() + " " + saved.getLastName()));

        return StudentDto.from(saved);
    }

    @Transactional
    public StudentDto updateStudent(UUID institutionId, UUID studentId, UpdateStudentRequest req, UUID actorUserId) {
        Student student = findStudentOrThrow(institutionId, studentId);

        if (StringUtils.hasText(req.firstName())) student.setFirstName(req.firstName().trim());
        if (req.middleName() != null) student.setMiddleName(trimOrNull(req.middleName()));
        if (StringUtils.hasText(req.lastName())) student.setLastName(req.lastName().trim());
        if (req.dateOfBirth() != null) student.setDateOfBirth(req.dateOfBirth());
        if (req.gender() != null) student.setGender(trimOrNull(req.gender()));
        if (req.email() != null) student.setEmail(trimOrNull(req.email()));
        if (req.phoneNumber() != null) student.setPhoneNumber(trimOrNull(req.phoneNumber()));
        if (req.address() != null) student.setAddress(trimOrNull(req.address()));
        if (req.guardianName() != null) student.setGuardianName(trimOrNull(req.guardianName()));
        if (req.guardianPhone() != null) student.setGuardianPhone(trimOrNull(req.guardianPhone()));
        if (req.guardianEmail() != null) student.setGuardianEmail(trimOrNull(req.guardianEmail()));
        if (req.notes() != null) student.setNotes(trimOrNull(req.notes()));

        Student saved = studentRepository.save(student);
        auditService.record(institutionId, actorUserId, "STUDENT_UPDATED", "Student",
                saved.getId(), AuditLog.AuditLevel.INFO, "Updated student " + saved.getAdmissionNumber(), null, null);
        return StudentDto.from(saved);
    }

    @Transactional
    public StudentDto changeStatus(UUID institutionId, UUID studentId, Student.Status newStatus, UUID actorUserId) {
        Student student = findStudentOrThrow(institutionId, studentId);
        Student.Status oldStatus = student.getStatus();
        student.setStatus(newStatus);
        Student saved = studentRepository.save(student);

        auditService.record(institutionId, actorUserId, "STUDENT_STATUS_CHANGED", "Student",
                saved.getId(), AuditLog.AuditLevel.INFO, "Student status changed to " + newStatus,
                Map.of("status", oldStatus.name()), Map.of("status", newStatus.name()));
        return StudentDto.from(saved);
    }

    @Transactional
    public StudentDto uploadPhoto(UUID institutionId, UUID studentId, MultipartFile file, UUID actorUserId) {
        Student student = findStudentOrThrow(institutionId, studentId);
        String oldKey = student.getProfileImageKey();
        String newKey = fileStorageService.storeImage(
                "institutions/" + institutionId + "/students/" + studentId,
                file,
                MAX_STUDENT_PHOTO_BYTES
        );
        student.setProfileImageKey(newKey);
        Student saved = studentRepository.save(student);
        fileStorageService.deleteIfExists(oldKey);
        auditService.record(institutionId, actorUserId, "STUDENT_PHOTO_UPDATED", "Student",
                saved.getId(), AuditLog.AuditLevel.INFO,
                "Updated profile photo for student " + saved.getAdmissionNumber(), null,
                Map.of("profileImageKey", newKey));
        return StudentDto.from(saved);
    }

    @Transactional
    public StudentDto deletePhoto(UUID institutionId, UUID studentId, UUID actorUserId) {
        Student student = findStudentOrThrow(institutionId, studentId);
        String oldKey = student.getProfileImageKey();
        if (!StringUtils.hasText(oldKey)) {
            throw new ResourceNotFoundException("STUDENT_PHOTO_NOT_FOUND", "Student photo has not been uploaded");
        }
        student.setProfileImageKey(null);
        Student saved = studentRepository.save(student);
        fileStorageService.deleteIfExists(oldKey);
        auditService.record(institutionId, actorUserId, "STUDENT_PHOTO_REMOVED", "Student",
                saved.getId(), AuditLog.AuditLevel.WARNING,
                "Removed profile photo for student " + saved.getAdmissionNumber(), null, null);
        return StudentDto.from(saved);
    }

    public record PhotoResource(Resource resource, MediaType mediaType) {
    }

    @Transactional(readOnly = true)
    public PhotoResource loadPhotoResource(UUID institutionId, UUID studentId) {
        String storageKey = getPhotoStorageKey(institutionId, studentId);
        return new PhotoResource(
                fileStorageService.loadAsResource(storageKey),
                fileStorageService.detectMediaType(storageKey)
        );
    }

    @Transactional(readOnly = true)
    public String getPhotoStorageKey(UUID institutionId, UUID studentId) {
        Student student = findStudentOrThrow(institutionId, studentId);
        if (!StringUtils.hasText(student.getProfileImageKey())) {
            throw new ResourceNotFoundException("STUDENT_PHOTO_NOT_FOUND", "Student photo has not been uploaded");
        }
        return student.getProfileImageKey();
    }

    @Transactional
    public EnrollmentDto enrollStudent(UUID institutionId, CreateEnrollmentRequest req, UUID actorUserId) {
        findStudentOrThrow(institutionId, req.studentId());
        Enrollment saved = enrollStudentInternal(
                institutionId, req.studentId(), req.academicYearId(), req.academicUnitId(),
                req.rollNumber(), req.enrollmentDate() != null ? req.enrollmentDate() : LocalDate.now()
        );
        auditService.record(institutionId, actorUserId, "STUDENT_ENROLLED", "Enrollment",
                saved.getId(), AuditLog.AuditLevel.SUCCESS, "Enrolled student into class", null,
                Map.of("studentId", req.studentId().toString(), "academicUnitId", req.academicUnitId().toString()));
        return EnrollmentDto.from(saved);
    }

    @Transactional(readOnly = true)
    public List<EnrollmentDto> listStudentEnrollments(UUID institutionId, UUID studentId) {
        findStudentOrThrow(institutionId, studentId);
        return enrollmentRepository.findAllByInstitutionIdAndStudentIdOrderByEnrollmentDateDesc(institutionId, studentId)
                .stream().map(EnrollmentDto::from).toList();
    }

    private Enrollment enrollStudentInternal(
            UUID institutionId, UUID studentId, UUID academicYearId, UUID academicUnitId, String rollNumber, LocalDate date
    ) {
        academicYearRepository.findByIdAndInstitutionId(academicYearId, institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("ACADEMIC_YEAR_NOT_FOUND", "Academic year not found in this school"));
        academicUnitRepository.findByIdAndInstitutionId(academicUnitId, institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("ACADEMIC_UNIT_NOT_FOUND", "Class/unit not found in this school"));

        if (enrollmentRepository.existsByInstitutionIdAndStudentIdAndAcademicYearIdAndEnrollmentStatus(
                institutionId, studentId, academicYearId, Enrollment.Status.ACTIVE)) {
            throw new ConflictException("DUPLICATE_ACTIVE_ENROLLMENT", "Student already has an active enrollment for this academic year");
        }

        Enrollment enrollment = new Enrollment();
        enrollment.setInstitutionId(institutionId);
        enrollment.setStudentId(studentId);
        enrollment.setAcademicYearId(academicYearId);
        enrollment.setAcademicUnitId(academicUnitId);
        enrollment.setRollNumber(trimOrNull(rollNumber));
        enrollment.setEnrollmentDate(date);
        enrollment.setEnrollmentStatus(Enrollment.Status.ACTIVE);
        return enrollmentRepository.save(enrollment);
    }

    private String generateAdmissionNumber(UUID institutionId) {
        String prefix = institutionRepository.findById(institutionId)
                .map(Institution::getInstitutionCode)
                .orElse("STU");
        long nextSeq = studentRepository.countByInstitutionId(institutionId) + 1;
        int year = Year.now().getValue();
        String candidate = String.format("%s-%d-%04d", prefix.toUpperCase(), year, nextSeq);
        while (studentRepository.existsByInstitutionIdAndAdmissionNumberIgnoreCase(institutionId, candidate)) {
            nextSeq++;
            candidate = String.format("%s-%d-%04d", prefix.toUpperCase(), year, nextSeq);
        }
        return candidate;
    }

    private Student findStudentOrThrow(UUID institutionId, UUID studentId) {
        return studentRepository.findByIdAndInstitutionId(studentId, institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("STUDENT_NOT_FOUND", "Student not found in this institution"));
    }

    private String trimOrNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }
}
