package com.starplatform.modules.auth;

import com.starplatform.common.exception.GlobalExceptionHandler;
import com.starplatform.common.web.RequestIdFilter;
import com.starplatform.config.CorsProperties;
import com.starplatform.config.SecurityConfig;
import com.starplatform.infrastructure.storage.LocalFileStorageService;
import com.starplatform.infrastructure.storage.StorageProperties;
import com.starplatform.modules.audit.service.AuditService;
import com.starplatform.modules.auth.controller.UserProfileController;
import com.starplatform.modules.auth.dto.UserAccountProfileDtos.UserProfileDto;
import com.starplatform.modules.auth.service.UserAccountProfileService;
import com.starplatform.modules.students.entity.Student;
import com.starplatform.modules.students.repository.StudentRepository;
import com.starplatform.modules.teachers.entity.Teacher;
import com.starplatform.modules.teachers.repository.TeacherRepository;
import com.starplatform.modules.users.entity.User;
import com.starplatform.modules.users.repository.UserRepository;
import com.starplatform.security.JwtAuthenticationFilter;
import com.starplatform.security.JwtProperties;
import com.starplatform.security.JwtService;
import com.starplatform.security.StarPrincipal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = UserProfileController.class)
@Import({
        SecurityConfig.class,
        CorsProperties.class,
        JwtProperties.class,
        JwtService.class,
        JwtAuthenticationFilter.class,
        RequestIdFilter.class,
        GlobalExceptionHandler.class
})
@ActiveProfiles("test")
class ProfilePhotoAndTeacherMediaTest {

    private static final byte[] VALID_PNG_BYTES = new byte[]{
            (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
            0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52
    };

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private UserAccountProfileService profileService;

    @Test
    void teacherStudentAndParentCanUploadAndRemoveOwnPhotoButCannotEditAdminProfileFields() throws Exception {
        UUID schoolId = UUID.randomUUID();
        for (String role : List.of("TEACHER", "STUDENT", "PARENT")) {
            UUID userId = UUID.randomUUID();
            StarPrincipal principal = new StarPrincipal(
                    userId, role.toLowerCase() + "@school.ug", "Test", role,
                    schoolId, false, List.of(role), List.of(), UUID.randomUUID()
            );
            String token = jwtService.generateAccessToken(principal);

            when(profileService.uploadOwnProfilePhoto(any(), any()))
                    .thenReturn(new UserProfileDto(userId, "Test", role, "Test " + role,
                            role.toLowerCase(), principal.email(), null, "users/" + userId + "/avatar/pic.png",
                            false, List.of(role), schoolId));
            when(profileService.deleteOwnProfilePhoto(any()))
                    .thenReturn(new UserProfileDto(userId, "Test", role, "Test " + role,
                            role.toLowerCase(), principal.email(), null, null,
                            false, List.of(role), schoolId));

            MockMultipartFile png = new MockMultipartFile("file", "me.png", "image/png", VALID_PNG_BYTES);

            mockMvc.perform(multipart("/api/v1/auth/me/photo")
                            .file(png)
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.success").value(true));

            mockMvc.perform(delete("/api/v1/auth/me/photo")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.success").value(true));

            // Admin-only profile field editing remains strictly restricted to SUPER_ADMIN / SCHOOL_ADMIN
            mockMvc.perform(patch("/api/v1/auth/me/profile")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"fullName\":\"Spoofed Name\"}"))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.errorCode").value("ACCESS_DENIED"));
        }
    }

    @Test
    void uploadingAndRemovingOwnPhotoSyncsLinkedTeacherAndStudentRecords(@TempDir Path tempDir) {
        StorageProperties props = new StorageProperties();
        props.setLocalPath(tempDir.toString());
        props.setMaxImageBytes(5L * 1024L * 1024L);
        LocalFileStorageService storage = new LocalFileStorageService(props);

        UserRepository userRepo = mock(UserRepository.class);
        AuditService audit = mock(AuditService.class);
        TeacherRepository teacherRepo = mock(TeacherRepository.class);
        StudentRepository studentRepo = mock(StudentRepository.class);

        UserAccountProfileService svc = new UserAccountProfileService(userRepo, storage, audit, teacherRepo, studentRepo);

        UUID schoolId = UUID.randomUUID();
        UUID teacherUserId = UUID.randomUUID();
        User teacherUser = new User();
        ReflectionTestUtils.setField(teacherUser, "id", teacherUserId);
        teacherUser.setFirstName("Peter");
        teacherUser.setLastName("Ssekitto");
        teacherUser.setEmail("peter@school.ug");

        Teacher linkedTeacher = new Teacher();
        ReflectionTestUtils.setField(linkedTeacher, "id", UUID.randomUUID());
        linkedTeacher.setInstitutionId(schoolId);
        linkedTeacher.setUserId(teacherUserId);

        when(userRepo.findById(teacherUserId)).thenReturn(Optional.of(teacherUser));
        when(userRepo.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
        when(studentRepo.findByUserIdAndInstitutionId(teacherUserId, schoolId)).thenReturn(Optional.empty());
        when(teacherRepo.findByUserIdAndInstitutionId(teacherUserId, schoolId)).thenReturn(Optional.of(linkedTeacher));
        when(teacherRepo.save(any(Teacher.class))).thenAnswer(inv -> inv.getArgument(0));

        StarPrincipal teacherPrincipal = new StarPrincipal(
                teacherUserId, "peter@school.ug", "Peter", "Ssekitto",
                schoolId, false, List.of("TEACHER"), List.of(), UUID.randomUUID()
        );

        MockMultipartFile png = new MockMultipartFile("file", "teacher.png", "image/png", VALID_PNG_BYTES);
        UserProfileDto uploaded = svc.uploadOwnProfilePhoto(teacherPrincipal, png);

        assertThat(uploaded.profileImageKey()).isNotBlank();
        assertThat(linkedTeacher.getProfileImageKey()).isEqualTo(uploaded.profileImageKey());

        svc.deleteOwnProfilePhoto(teacherPrincipal);
        assertThat(linkedTeacher.getProfileImageKey()).isNull();
    }
}
