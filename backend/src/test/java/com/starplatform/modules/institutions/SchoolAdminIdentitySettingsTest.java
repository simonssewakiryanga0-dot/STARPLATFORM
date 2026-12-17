package com.starplatform.modules.institutions;

import com.starplatform.common.exception.BusinessValidationException;
import com.starplatform.common.exception.ForbiddenException;
import com.starplatform.common.exception.ResourceNotFoundException;
import com.starplatform.infrastructure.storage.LocalFileStorageService;
import com.starplatform.modules.academic.repository.AcademicUnitRepository;
import com.starplatform.modules.academic.repository.SubjectRepository;
import com.starplatform.modules.audit.service.AuditService;
import com.starplatform.modules.auth.dto.InstitutionSummaryDto;
import com.starplatform.modules.institutions.dto.SchoolAdminDtos.UpdateSchoolBrandingRequest;
import com.starplatform.modules.institutions.entity.Institution;
import com.starplatform.modules.institutions.entity.InstitutionPhoto;
import com.starplatform.modules.institutions.repository.InstitutionPhotoRepository;
import com.starplatform.modules.institutions.repository.InstitutionRepository;
import com.starplatform.modules.institutions.repository.InstitutionSettingRepository;
import com.starplatform.modules.institutions.service.SchoolAdminService;
import com.starplatform.modules.students.repository.StudentRepository;
import com.starplatform.modules.superadmin.dto.SuperAdminDtos.InstitutionPhotoDto;
import com.starplatform.modules.teachers.repository.TeacherRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SchoolAdminIdentitySettingsTest {

    @Mock private InstitutionRepository institutionRepository;
    @Mock private InstitutionPhotoRepository photoRepository;
    @Mock private InstitutionSettingRepository settingRepository;
    @Mock private StudentRepository studentRepository;
    @Mock private TeacherRepository teacherRepository;
    @Mock private AcademicUnitRepository academicUnitRepository;
    @Mock private SubjectRepository subjectRepository;
    @Mock private LocalFileStorageService fileStorageService;
    @Mock private AuditService auditService;

    private SchoolAdminService service;
    private UUID schoolAId;
    private UUID schoolBId;
    private UUID adminUserId;
    private Institution schoolA;

    @BeforeEach
    void setUp() {
        service = new SchoolAdminService(
                institutionRepository,
                photoRepository,
                settingRepository,
                studentRepository,
                teacherRepository,
                academicUnitRepository,
                subjectRepository,
                fileStorageService,
                auditService
        );
        schoolAId = UUID.randomUUID();
        schoolBId = UUID.randomUUID();
        adminUserId = UUID.randomUUID();

        schoolA = new Institution();
        ReflectionTestUtils.setField(schoolA, "id", schoolAId);
        schoolA.setInstitutionCode("KSA");
        schoolA.setInstitutionName("Kampala Star Academy");
        schoolA.setInstitutionType(Institution.InstitutionType.SECONDARY);
        schoolA.setEmail("info@kampalastar.ug");
        schoolA.setCountryCode("UG");
    }

    @Test
    void updatesOwnSchoolProfileShortNameAndBrandingHexColors() {
        when(institutionRepository.findById(schoolAId)).thenReturn(Optional.of(schoolA));
        when(institutionRepository.save(any(Institution.class))).thenAnswer(inv -> inv.getArgument(0));

        UpdateSchoolBrandingRequest req = new UpdateSchoolBrandingRequest(
                schoolAId,
                "Kampala Star High School",
                "KSHS",
                "Excellence in Every Learner",
                "Premier secondary school",
                "office@kampalastar.ug",
                "+256700111222",
                "https://kampalastar.ug",
                "Plot 12 Kampala Road",
                "Kampala",
                "#1A2B3C",
                "#D50000",
                "#041D4D"
        );

        InstitutionSummaryDto updated = service.updateSchoolBranding(schoolAId, req, adminUserId);

        assertThat(updated.name()).isEqualTo("Kampala Star High School");
        assertThat(updated.shortName()).isEqualTo("KSHS");
        assertThat(updated.motto()).isEqualTo("Excellence in Every Learner");
        assertThat(updated.physicalAddress()).isEqualTo("Plot 12 Kampala Road");
        assertThat(updated.primaryColor()).isEqualTo("#1a2b3c");
        assertThat(updated.secondaryColor()).isEqualTo("#d50000");
        assertThat(updated.loginAccentColor()).isEqualTo("#041d4d");
    }

    @Test
    void rejectsCrossSchoolSettingsModificationWhenSchoolIdDiffersFromAdminSchool() {
        UpdateSchoolBrandingRequest crossSchoolReq = new UpdateSchoolBrandingRequest(
                schoolBId,
                "Hijacked School",
                "HIJ",
                null, null, null, null, null, null, null,
                "#0d47a1", "#d50000", "#041d4d"
        );

        assertThatThrownBy(() -> service.updateSchoolBranding(schoolAId, crossSchoolReq, adminUserId))
                .isInstanceOf(ForbiddenException.class)
                .hasMessageContaining("Cross-school");

        verify(institutionRepository, never()).save(any());
    }

    @Test
    void rejectsMalformedHexBrandingColor() {
        when(institutionRepository.findById(schoolAId)).thenReturn(Optional.of(schoolA));

        UpdateSchoolBrandingRequest invalidColorReq = new UpdateSchoolBrandingRequest(
                null, null, null, null, null, null, null, null, null, null,
                "not-a-hex", "#d50000", "#041d4d"
        );

        assertThatThrownBy(() -> service.updateSchoolBranding(schoolAId, invalidColorReq, adminUserId))
                .isInstanceOf(BusinessValidationException.class)
                .hasMessageContaining("primaryColor");
    }

    @Test
    void uploadsReplacesAndRemovesOwnSchoolLogoSafely() {
        when(institutionRepository.findById(schoolAId)).thenReturn(Optional.of(schoolA));
        when(institutionRepository.save(any(Institution.class))).thenAnswer(inv -> inv.getArgument(0));
        when(fileStorageService.storeImage(eq("institutions/" + schoolAId + "/logo"), any()))
                .thenReturn("institutions/" + schoolAId + "/logo/new-logo.png");

        MockMultipartFile file = new MockMultipartFile("file", "logo.png", "image/png", new byte[]{1, 2, 3});
        InstitutionSummaryDto uploaded = service.uploadOwnLogo(schoolAId, file, adminUserId);
        assertThat(uploaded.logoKey()).isEqualTo("institutions/" + schoolAId + "/logo/new-logo.png");

        InstitutionSummaryDto removed = service.deleteOwnLogo(schoolAId, adminUserId);
        assertThat(removed.logoKey()).isNull();
        verify(fileStorageService).deleteIfExists("institutions/" + schoolAId + "/logo/new-logo.png");
    }

    @Test
    void deletingLogoWhenNoneUploadedThrowsNotFound() {
        schoolA.setLogoKey(null);
        when(institutionRepository.findById(schoolAId)).thenReturn(Optional.of(schoolA));

        assertThatThrownBy(() -> service.deleteOwnLogo(schoolAId, adminUserId))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("logo");
    }

    @Test
    void uploadsAndDeletesGalleryPhotoAndEnforcesFivePhotoLimit() {
        when(institutionRepository.findById(schoolAId)).thenReturn(Optional.of(schoolA));
        when(photoRepository.countByInstitutionId(schoolAId)).thenReturn(0L);
        when(fileStorageService.storeImage(eq("institutions/" + schoolAId + "/photos"), any()))
                .thenReturn("institutions/" + schoolAId + "/photos/lab.jpg");
        when(photoRepository.save(any(InstitutionPhoto.class))).thenAnswer(inv -> {
            InstitutionPhoto p = inv.getArgument(0);
            ReflectionTestUtils.setField(p, "id", UUID.randomUUID());
            return p;
        });

        MockMultipartFile photoFile = new MockMultipartFile("file", "lab.jpg", "image/jpeg", new byte[]{4, 5, 6});
        InstitutionPhotoDto uploaded = service.uploadOwnPhoto(schoolAId, photoFile, "Science Lab", adminUserId);
        assertThat(uploaded.caption()).isEqualTo("Science Lab");
        assertThat(uploaded.displayOrder()).isEqualTo(1);

        // Enforce 5-photo limit
        when(photoRepository.countByInstitutionId(schoolAId)).thenReturn(5L);
        assertThatThrownBy(() -> service.uploadOwnPhoto(schoolAId, photoFile, "Extra", adminUserId))
                .isInstanceOf(BusinessValidationException.class)
                .hasMessageContaining("maximum of 5");

        // Delete photo scoped strictly to schoolAId
        InstitutionPhoto stored = new InstitutionPhoto();
        UUID photoId = UUID.randomUUID();
        ReflectionTestUtils.setField(stored, "id", photoId);
        stored.setPhotoKey("institutions/" + schoolAId + "/photos/lab.jpg");
        when(photoRepository.findByIdAndInstitutionId(photoId, schoolAId)).thenReturn(Optional.of(stored));

        service.deleteOwnPhoto(schoolAId, photoId, adminUserId);
        verify(photoRepository).delete(stored);
        verify(fileStorageService).deleteIfExists("institutions/" + schoolAId + "/photos/lab.jpg");
    }
}
