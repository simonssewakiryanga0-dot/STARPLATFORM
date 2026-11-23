package com.starplatform.modules.superadmin;

import com.starplatform.common.exception.BusinessValidationException;
import com.starplatform.common.exception.ConflictException;
import com.starplatform.infrastructure.storage.LocalFileStorageService;
import com.starplatform.modules.audit.repository.AuditLogRepository;
import com.starplatform.modules.audit.service.AuditService;
import com.starplatform.modules.auth.repository.MembershipRoleRepository;
import com.starplatform.modules.auth.repository.RoleRepository;
import com.starplatform.modules.institutions.entity.Institution;
import com.starplatform.modules.institutions.repository.InstitutionMembershipRepository;
import com.starplatform.modules.institutions.repository.InstitutionPhotoRepository;
import com.starplatform.modules.institutions.repository.InstitutionRepository;
import com.starplatform.modules.subscriptions.repository.SubscriptionRepository;
import com.starplatform.modules.subscriptions.service.SubscriptionService;
import com.starplatform.modules.superadmin.dto.SuperAdminDtos.RegisterInstitutionRequest;
import com.starplatform.modules.superadmin.service.SuperAdminService;
import com.starplatform.modules.users.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SuperAdminServiceTest {

    @Mock private InstitutionRepository institutionRepository;
    @Mock private InstitutionPhotoRepository photoRepository;
    @Mock private InstitutionMembershipRepository membershipRepository;
    @Mock private UserRepository userRepository;
    @Mock private RoleRepository roleRepository;
    @Mock private MembershipRoleRepository membershipRoleRepository;
    @Mock private SubscriptionRepository subscriptionRepository;
    @Mock private SubscriptionService subscriptionService;
    @Mock private AuditLogRepository auditLogRepository;
    @Mock private AuditService auditService;
    @Mock private LocalFileStorageService fileStorageService;

    private SuperAdminService superAdminService;

    @BeforeEach
    void setUp() {
        superAdminService = new SuperAdminService(
                institutionRepository,
                photoRepository,
                membershipRepository,
                userRepository,
                roleRepository,
                membershipRoleRepository,
                subscriptionRepository,
                subscriptionService,
                auditLogRepository,
                auditService,
                fileStorageService,
                new BCryptPasswordEncoder(4)
        );
    }

    @Test
    void registerInstitutionRejectsDuplicateCode() {
        when(institutionRepository.existsByInstitutionCodeIgnoreCase("TTJS")).thenReturn(true);

        RegisterInstitutionRequest req = new RegisterInstitutionRequest(
                "TTJS", "T & T Junior School", Institution.InstitutionType.PRIMARY,
                null, null, null, "info@ttjuniorschool.ac.ug", null, null, null, "Kampala", "UG",
                null, null, null, null, null, null, null
        );

        assertThatThrownBy(() -> superAdminService.registerInstitution(req, UUID.randomUUID()))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("TTJS");
    }

    @Test
    void uploadPhotoEnforcesMaximumOfFivePhotosPerSchool() {
        UUID instId = UUID.randomUUID();
        when(institutionRepository.findById(instId)).thenReturn(Optional.of(new Institution()));
        when(photoRepository.countByInstitutionId(instId)).thenReturn(5L);

        MockMultipartFile photo = new MockMultipartFile("file", "campus.jpg", "image/jpeg", new byte[]{1, 2, 3});
        assertThatThrownBy(() -> superAdminService.uploadInstitutionPhoto(instId, photo, "Hall", UUID.randomUUID()))
                .isInstanceOf(BusinessValidationException.class)
                .hasMessageContaining("maximum of 5");
    }
}
