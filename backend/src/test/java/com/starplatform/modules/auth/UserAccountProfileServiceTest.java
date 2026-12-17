package com.starplatform.modules.auth;

import com.starplatform.common.exception.BusinessValidationException;
import com.starplatform.common.exception.ConflictException;
import com.starplatform.common.exception.ResourceNotFoundException;
import com.starplatform.infrastructure.storage.LocalFileStorageService;
import com.starplatform.infrastructure.storage.StorageProperties;
import com.starplatform.modules.audit.service.AuditService;
import com.starplatform.modules.auth.dto.UserAccountProfileDtos.UpdateUserProfileRequest;
import com.starplatform.modules.auth.dto.UserAccountProfileDtos.UserProfileDto;
import com.starplatform.modules.auth.service.UserAccountProfileService;
import com.starplatform.modules.users.entity.User;
import com.starplatform.modules.users.repository.UserRepository;
import com.starplatform.security.StarPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserAccountProfileServiceTest {

    @TempDir
    Path tempDir;

    @Mock private UserRepository userRepository;
    @Mock private AuditService auditService;

    private LocalFileStorageService fileStorageService;
    private UserAccountProfileService service;
    private UUID adminUserId;
    private UUID schoolId;
    private StarPrincipal adminPrincipal;
    private User adminUser;

    private static final byte[] VALID_PNG_BYTES = new byte[]{
            (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
            0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52
    };

    @BeforeEach
    void setUp() {
        StorageProperties props = new StorageProperties();
        props.setLocalPath(tempDir.toString());
        props.setMaxImageBytes(5L * 1024L * 1024L);
        fileStorageService = new LocalFileStorageService(props);

        service = new UserAccountProfileService(userRepository, fileStorageService, auditService);
        adminUserId = UUID.randomUUID();
        schoolId = UUID.randomUUID();
        adminPrincipal = new StarPrincipal(
                adminUserId, "admin@kampalastar.ug", "School", "Admin",
                schoolId, false, List.of("SCHOOL_ADMIN"), List.of("institution.settings.edit"), UUID.randomUUID()
        );

        adminUser = new User();
        ReflectionTestUtils.setField(adminUser, "id", adminUserId);
        adminUser.setFirstName("School");
        adminUser.setLastName("Admin");
        adminUser.setEmail("admin@kampalastar.ug");
        adminUser.setPhoneNumber("+256700000001");
    }

    @Test
    void updatesFullNameUniqueEmailAndPhoneSuccessfully() {
        when(userRepository.findById(adminUserId)).thenReturn(Optional.of(adminUser));
        when(userRepository.existsByEmailIgnoreCaseAndIdNot("director@kampalastar.ug", adminUserId)).thenReturn(false);
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        UserProfileDto updated = service.updateOwnProfile(
                adminPrincipal,
                new UpdateUserProfileRequest("Sarah Namutebi", null, null, "Director@KampalaStar.ug", "+256772111222")
        );

        assertThat(updated.firstName()).isEqualTo("Sarah");
        assertThat(updated.lastName()).isEqualTo("Namutebi");
        assertThat(updated.fullName()).isEqualTo("Sarah Namutebi");
        assertThat(updated.email()).isEqualTo("director@kampalastar.ug");
        assertThat(updated.phoneNumber()).isEqualTo("+256772111222");
    }

    @Test
    void rejectsDuplicateEmailAlreadyUsedByAnotherAccount() {
        when(userRepository.findById(adminUserId)).thenReturn(Optional.of(adminUser));
        when(userRepository.existsByEmailIgnoreCaseAndIdNot("superadmin@starplatform.ug", adminUserId)).thenReturn(true);

        assertThatThrownBy(() -> service.updateOwnProfile(
                adminPrincipal,
                new UpdateUserProfileRequest("Sarah Namutebi", null, null, "superadmin@starplatform.ug", null)
        ))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("already registered");
    }

    @Test
    void uploadsReplacesAndRemovesOwnProfilePhotoSafely() {
        when(userRepository.findById(adminUserId)).thenReturn(Optional.of(adminUser));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        MockMultipartFile png = new MockMultipartFile("file", "avatar.png", "image/png", VALID_PNG_BYTES);
        UserProfileDto uploaded = service.uploadOwnProfilePhoto(adminPrincipal, png);

        assertThat(uploaded.profileImageKey()).contains("users/" + adminUserId + "/avatar");
        assertThat(service.loadOwnProfilePhoto(adminPrincipal).resource().exists()).isTrue();

        UserProfileDto removed = service.deleteOwnProfilePhoto(adminPrincipal);
        assertThat(removed.profileImageKey()).isNull();

        assertThatThrownBy(() -> service.deleteOwnProfilePhoto(adminPrincipal))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void rejectsProfilePictureLargerThan2Mb() {
        when(userRepository.findById(adminUserId)).thenReturn(Optional.of(adminUser));

        byte[] oversized = new byte[(int) (UserAccountProfileService.MAX_PROFILE_PHOTO_BYTES + 2048)];
        System.arraycopy(VALID_PNG_BYTES, 0, oversized, 0, VALID_PNG_BYTES.length);
        MockMultipartFile bigFile = new MockMultipartFile("file", "huge.png", "image/png", oversized);

        assertThatThrownBy(() -> service.uploadOwnProfilePhoto(adminPrincipal, bigFile))
                .isInstanceOf(BusinessValidationException.class)
                .hasMessageContaining("2 MB");
    }
}
