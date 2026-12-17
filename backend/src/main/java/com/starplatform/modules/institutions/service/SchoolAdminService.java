package com.starplatform.modules.institutions.service;

import com.starplatform.common.exception.BusinessValidationException;
import com.starplatform.common.exception.ForbiddenException;
import com.starplatform.common.exception.ResourceNotFoundException;
import com.starplatform.infrastructure.storage.LocalFileStorageService;
import com.starplatform.modules.academic.entity.AcademicUnit;
import com.starplatform.modules.academic.entity.Subject;
import com.starplatform.modules.academic.repository.AcademicUnitRepository;
import com.starplatform.modules.academic.repository.SubjectRepository;
import com.starplatform.modules.audit.entity.AuditLog;
import com.starplatform.modules.audit.service.AuditService;
import com.starplatform.modules.auth.dto.InstitutionSummaryDto;
import com.starplatform.modules.institutions.dto.SchoolAdminDtos.SchoolDashboardDto;
import com.starplatform.modules.institutions.dto.SchoolAdminDtos.UpdateSchoolBrandingRequest;
import com.starplatform.modules.institutions.dto.SchoolAdminDtos.UpsertSettingRequest;
import com.starplatform.modules.institutions.entity.Institution;
import com.starplatform.modules.institutions.entity.InstitutionPhoto;
import com.starplatform.modules.institutions.entity.InstitutionSetting;
import com.starplatform.modules.institutions.repository.InstitutionPhotoRepository;
import com.starplatform.modules.institutions.repository.InstitutionRepository;
import com.starplatform.modules.institutions.repository.InstitutionSettingRepository;
import com.starplatform.modules.students.dto.StudentDtos.StudentDto;
import com.starplatform.modules.students.entity.Student;
import com.starplatform.modules.students.repository.StudentRepository;
import com.starplatform.modules.superadmin.dto.SuperAdminDtos.InstitutionPhotoDto;
import com.starplatform.modules.teachers.entity.Teacher;
import com.starplatform.modules.teachers.repository.TeacherRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Own-school dashboard metrics and branding/settings management for School Administrators.
 */
@Service
public class SchoolAdminService {

    private static final int MAX_SCHOOL_PHOTOS = 5;
    private static final java.util.regex.Pattern HEX_COLOR_PATTERN =
            java.util.regex.Pattern.compile("^#[0-9A-Fa-f]{6}$");

    private final InstitutionRepository institutionRepository;
    private final InstitutionPhotoRepository photoRepository;
    private final InstitutionSettingRepository settingRepository;
    private final StudentRepository studentRepository;
    private final TeacherRepository teacherRepository;
    private final AcademicUnitRepository academicUnitRepository;
    private final SubjectRepository subjectRepository;
    private final LocalFileStorageService fileStorageService;
    private final AuditService auditService;

    public SchoolAdminService(
            InstitutionRepository institutionRepository,
            InstitutionPhotoRepository photoRepository,
            InstitutionSettingRepository settingRepository,
            StudentRepository studentRepository,
            TeacherRepository teacherRepository,
            AcademicUnitRepository academicUnitRepository,
            SubjectRepository subjectRepository,
            LocalFileStorageService fileStorageService,
            AuditService auditService
    ) {
        this.institutionRepository = institutionRepository;
        this.photoRepository = photoRepository;
        this.settingRepository = settingRepository;
        this.studentRepository = studentRepository;
        this.teacherRepository = teacherRepository;
        this.academicUnitRepository = academicUnitRepository;
        this.subjectRepository = subjectRepository;
        this.fileStorageService = fileStorageService;
        this.auditService = auditService;
    }

    @Transactional(readOnly = true)
    public SchoolDashboardDto getSchoolDashboard(UUID institutionId) {
        Institution school = institutionRepository.findById(institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("INSTITUTION_NOT_FOUND", "Institution not found"));

        List<InstitutionPhotoDto> photos = photoRepository
                .findAllByInstitutionIdOrderByDisplayOrderAscCreatedAtAsc(institutionId)
                .stream().map(InstitutionPhotoDto::from).toList();

        List<StudentDto> recentStudents = studentRepository
                .searchByInstitution(institutionId, null, null, PageRequest.of(0, 5))
                .getContent()
                .stream().map(StudentDto::from).toList();

        return new SchoolDashboardDto(
                InstitutionSummaryDto.from(school),
                photos,
                studentRepository.countByInstitutionId(institutionId),
                studentRepository.countByInstitutionIdAndStatus(institutionId, Student.Status.ACTIVE),
                teacherRepository.countByInstitutionId(institutionId),
                teacherRepository.countByInstitutionIdAndEmploymentStatus(institutionId, Teacher.EmploymentStatus.ACTIVE),
                academicUnitRepository.countByInstitutionIdAndStatus(institutionId, AcademicUnit.Status.ACTIVE),
                subjectRepository.countByInstitutionIdAndStatus(institutionId, Subject.Status.ACTIVE),
                recentStudents
        );
    }

    @Transactional
    public InstitutionSummaryDto updateSchoolBranding(UUID institutionId, UpdateSchoolBrandingRequest req, UUID actorUserId) {
        if (req.schoolId() != null && !req.schoolId().equals(institutionId)) {
            throw new ForbiddenException("Cross-school settings modification is forbidden");
        }
        Institution school = institutionRepository.findById(institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("INSTITUTION_NOT_FOUND", "Institution not found"));

        if (req.institutionName() != null) {
            if (!StringUtils.hasText(req.institutionName())) {
                throw new BusinessValidationException("INVALID_SCHOOL_NAME", "School name cannot be blank");
            }
            school.setInstitutionName(req.institutionName().trim());
        }
        if (req.shortName() != null) school.setShortName(trimOrNull(req.shortName()));
        if (req.motto() != null) school.setMotto(trimOrNull(req.motto()));
        if (req.description() != null) school.setDescription(trimOrNull(req.description()));
        if (StringUtils.hasText(req.email())) school.setEmail(req.email().trim().toLowerCase());
        if (req.phoneNumber() != null) school.setPhoneNumber(trimOrNull(req.phoneNumber()));
        if (req.website() != null) school.setWebsite(trimOrNull(req.website()));
        if (req.physicalAddress() != null) school.setPhysicalAddress(trimOrNull(req.physicalAddress()));
        if (req.district() != null) school.setDistrict(trimOrNull(req.district()));
        if (req.primaryColor() != null) school.setPrimaryColor(normalizeHexColor(req.primaryColor(), "primaryColor"));
        if (req.secondaryColor() != null) school.setSecondaryColor(normalizeHexColor(req.secondaryColor(), "secondaryColor"));
        if (req.loginAccentColor() != null) school.setLoginAccentColor(normalizeHexColor(req.loginAccentColor(), "loginAccentColor"));

        Institution saved = institutionRepository.save(school);
        auditService.record(institutionId, actorUserId, "SCHOOL_BRANDING_UPDATED", "Institution",
                institutionId, AuditLog.AuditLevel.INFO, "Updated own school identity, profile, and branding settings", null, null);
        return InstitutionSummaryDto.from(saved);
    }

    @Transactional(readOnly = true)
    public Map<String, Map<String, Object>> getSettings(UUID institutionId) {
        Map<String, Map<String, Object>> map = new LinkedHashMap<>();
        for (InstitutionSetting setting : settingRepository.findAllByInstitutionId(institutionId)) {
            map.put(setting.getSettingKey(), setting.getSettingValue());
        }
        return map;
    }

    @Transactional
    public Map<String, Map<String, Object>> upsertSetting(UUID institutionId, UpsertSettingRequest req, UUID actorUserId) {
        String key = req.settingKey().trim().toLowerCase();
        InstitutionSetting setting = settingRepository.findByInstitutionIdAndSettingKey(institutionId, key)
                .orElseGet(() -> {
                    InstitutionSetting created = new InstitutionSetting();
                    created.setInstitutionId(institutionId);
                    created.setSettingKey(key);
                    return created;
                });
        setting.setSettingValue(req.settingValue());
        setting.setUpdatedBy(actorUserId);
        setting.setUpdatedAt(Instant.now());
        settingRepository.save(setting);
        return getSettings(institutionId);
    }

    @Transactional
    public InstitutionSummaryDto uploadOwnLogo(UUID institutionId, MultipartFile logoFile, UUID actorUserId) {
        Institution school = institutionRepository.findById(institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("INSTITUTION_NOT_FOUND", "Institution not found"));
        String oldLogoKey = school.getLogoKey();
        String newLogoKey = fileStorageService.storeImage("institutions/" + institutionId + "/logo", logoFile);

        school.setLogoKey(newLogoKey);
        Institution saved = institutionRepository.save(school);
        fileStorageService.deleteIfExists(oldLogoKey);

        auditService.record(institutionId, actorUserId, "INSTITUTION_LOGO_UPDATED", "Institution",
                institutionId, AuditLog.AuditLevel.INFO, "Updated official school logo", null,
                Map.of("logoKey", newLogoKey));
        return InstitutionSummaryDto.from(saved);
    }

    @Transactional
    public InstitutionSummaryDto deleteOwnLogo(UUID institutionId, UUID actorUserId) {
        Institution school = institutionRepository.findById(institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("INSTITUTION_NOT_FOUND", "Institution not found"));
        String oldLogoKey = school.getLogoKey();
        if (!StringUtils.hasText(oldLogoKey)) {
            throw new ResourceNotFoundException("LOGO_NOT_FOUND", "School logo has not been uploaded");
        }

        school.setLogoKey(null);
        Institution saved = institutionRepository.save(school);
        fileStorageService.deleteIfExists(oldLogoKey);

        auditService.record(institutionId, actorUserId, "INSTITUTION_LOGO_REMOVED", "Institution",
                institutionId, AuditLog.AuditLevel.WARNING, "Removed official school logo", null,
                Map.of("removedLogoKey", oldLogoKey));
        return InstitutionSummaryDto.from(saved);
    }

    @Transactional
    public InstitutionPhotoDto uploadOwnPhoto(UUID institutionId, MultipartFile photoFile, String caption, UUID actorUserId) {
        Institution school = institutionRepository.findById(institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("INSTITUTION_NOT_FOUND", "Institution not found"));
        long existingCount = photoRepository.countByInstitutionId(institutionId);
        if (existingCount >= MAX_SCHOOL_PHOTOS) {
            throw new BusinessValidationException(
                    "MAX_SCHOOL_PHOTOS_REACHED",
                    "An institution can upload a maximum of " + MAX_SCHOOL_PHOTOS + " gallery photos"
            );
        }

        String photoKey = fileStorageService.storeImage("institutions/" + institutionId + "/photos", photoFile);

        InstitutionPhoto photo = new InstitutionPhoto();
        photo.setInstitution(school);
        photo.setPhotoKey(photoKey);
        photo.setCaption(trimOrNull(caption));
        photo.setDisplayOrder((int) existingCount + 1);
        photo.setUploadedBy(actorUserId);

        InstitutionPhoto saved = photoRepository.save(photo);
        auditService.record(institutionId, actorUserId, "INSTITUTION_PHOTO_UPLOADED", "InstitutionPhoto",
                saved.getId(), AuditLog.AuditLevel.INFO, "Uploaded school gallery photograph", null,
                Map.of("photoKey", photoKey));
        return InstitutionPhotoDto.from(saved);
    }

    @Transactional
    public void deleteOwnPhoto(UUID institutionId, UUID photoId, UUID actorUserId) {
        InstitutionPhoto photo = photoRepository.findByIdAndInstitutionId(photoId, institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("PHOTO_NOT_FOUND", "School photograph not found"));
        String key = photo.getPhotoKey();
        photoRepository.delete(photo);
        fileStorageService.deleteIfExists(key);

        auditService.record(institutionId, actorUserId, "INSTITUTION_PHOTO_DELETED", "InstitutionPhoto",
                photoId, AuditLog.AuditLevel.WARNING, "Removed school gallery photograph", null, null);
    }

    @Transactional(readOnly = true)
    public String getLogoStorageKey(UUID institutionId) {
        Institution school = institutionRepository.findById(institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("INSTITUTION_NOT_FOUND", "Institution not found"));
        if (school.getLogoKey() == null || school.getLogoKey().isBlank()) {
            throw new ResourceNotFoundException("LOGO_NOT_FOUND", "School logo has not been uploaded");
        }
        return school.getLogoKey();
    }

    @Transactional(readOnly = true)
    public String getPhotoStorageKey(UUID institutionId, UUID photoId) {
        InstitutionPhoto photo = photoRepository.findByIdAndInstitutionId(photoId, institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("PHOTO_NOT_FOUND", "School photo not found"));
        return photo.getPhotoKey();
    }

    private String normalizeHexColor(String value, String fieldName) {
        String trimmed = value == null ? "" : value.trim();
        if (!HEX_COLOR_PATTERN.matcher(trimmed).matches()) {
            throw new BusinessValidationException(
                    "INVALID_BRAND_COLOR",
                    fieldName + " must be a valid 6-digit hex color (e.g. #0d47a1)"
            );
        }
        return trimmed.toLowerCase();
    }

    private String trimOrNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }
}
