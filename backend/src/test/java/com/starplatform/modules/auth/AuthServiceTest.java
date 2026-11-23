package com.starplatform.modules.auth;

import com.starplatform.common.exception.ForbiddenException;
import com.starplatform.common.exception.UnauthorizedException;
import com.starplatform.modules.auth.dto.AuthResponse;
import com.starplatform.modules.auth.dto.LoginRequest;
import com.starplatform.modules.auth.entity.MembershipRole;
import com.starplatform.modules.auth.entity.Role;
import com.starplatform.modules.auth.entity.UserSession;
import com.starplatform.modules.auth.repository.MembershipRoleRepository;
import com.starplatform.modules.auth.repository.PlatformUserRoleRepository;
import com.starplatform.modules.auth.repository.UserSessionRepository;
import com.starplatform.modules.auth.service.AuthService;
import com.starplatform.modules.institutions.entity.Institution;
import com.starplatform.modules.institutions.entity.InstitutionMembership;
import com.starplatform.modules.institutions.repository.InstitutionMembershipRepository;
import com.starplatform.modules.institutions.repository.InstitutionRepository;
import com.starplatform.modules.users.entity.User;
import com.starplatform.modules.users.repository.UserRepository;
import com.starplatform.security.JwtProperties;
import com.starplatform.security.JwtService;
import com.starplatform.security.RlsSessionManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock private UserRepository userRepository;
    @Mock private UserSessionRepository userSessionRepository;
    @Mock private InstitutionRepository institutionRepository;
    @Mock private InstitutionMembershipRepository membershipRepository;
    @Mock private PlatformUserRoleRepository platformUserRoleRepository;
    @Mock private MembershipRoleRepository membershipRoleRepository;
    @Mock private RlsSessionManager rlsSessionManager;

    private PasswordEncoder passwordEncoder;
    private JwtService jwtService;
    private AuthService authService;

    @BeforeEach
    void setUp() {
        passwordEncoder = new BCryptPasswordEncoder(4); // fast rounds for unit tests
        JwtProperties props = new JwtProperties();
        props.setSecret("UNIT_TEST_JWT_SECRET_KEY_AT_LEAST_32_BYTES_LONG_STAR_PLATFORM_2026");
        jwtService = new JwtService(props);

        authService = new AuthService(
                userRepository,
                userSessionRepository,
                institutionRepository,
                membershipRepository,
                platformUserRoleRepository,
                membershipRoleRepository,
                passwordEncoder,
                jwtService,
                rlsSessionManager
        );
    }

    @Test
    void loginByRegistrationCodeAutoDetectsSchoolAndStoresHashedRefreshToken() {
        UUID userId = UUID.randomUUID();
        UUID instId = UUID.randomUUID();
        UUID membershipId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();

        User student = new User();
        ReflectionTestUtils.setField(student, "id", userId);
        student.setFirstName("Grace");
        student.setLastName("Nankinga");
        student.setUsername("VU-SF-1024");
        student.setEmail("grace@victoria.ac.ug");
        student.setPasswordHash(passwordEncoder.encode("StrongPass#2026"));
        student.setAccountStatus(User.AccountStatus.ACTIVE);

        Institution school = new Institution();
        ReflectionTestUtils.setField(school, "id", instId);
        school.setInstitutionCode("VU");
        school.setInstitutionName("Victoria University");
        school.setInstitutionType(Institution.InstitutionType.UNIVERSITY);
        school.setEmail("info@vu.ac.ug");
        school.setStatus(Institution.InstitutionStatus.ACTIVE);

        InstitutionMembership membership = new InstitutionMembership();
        ReflectionTestUtils.setField(membership, "id", membershipId);
        membership.setUser(student);
        membership.setInstitution(school);
        membership.setMembershipStatus(InstitutionMembership.MembershipStatus.ACTIVE);

        Role studentRole = new Role();
        studentRole.setRoleName("STUDENT");
        studentRole.setRoleScope(Role.RoleScope.INSTITUTION);

        MembershipRole membershipRole = new MembershipRole();
        membershipRole.setMembership(membership);
        membershipRole.setRole(studentRole);

        when(userRepository.findByIdentifier("VU-SF-1024")).thenReturn(Optional.of(student));
        when(platformUserRoleRepository.findAllWithRoleAndPermissionsByUserId(userId)).thenReturn(List.of());
        when(membershipRepository.findByUserIdAndStatusWithInstitution(userId, InstitutionMembership.MembershipStatus.ACTIVE))
                .thenReturn(List.of(membership));
        when(membershipRoleRepository.findAllWithRoleAndPermissionsByMembershipId(membershipId))
                .thenReturn(List.of(membershipRole));
        when(userSessionRepository.save(any(UserSession.class))).thenAnswer(inv -> {
            UserSession saved = inv.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", sessionId);
            return saved;
        });

        LoginRequest request = new LoginRequest("VU-SF-1024", null, "StrongPass#2026", null, UserSession.ClientType.WEB, "Chrome");
        AuthResponse response = authService.login(request, "127.0.0.1");

        assertThat(response.accessToken()).isNotBlank();
        assertThat(response.refreshToken()).isNotBlank();
        assertThat(response.user().roles()).containsExactly("STUDENT");
        assertThat(response.user().institution().code()).isEqualTo("VU");

        // Verify stored session token is hashed, NEVER plain text
        ArgumentCaptor<UserSession> sessionCaptor = ArgumentCaptor.forClass(UserSession.class);
        verify(userSessionRepository).save(sessionCaptor.capture());
        assertThat(sessionCaptor.getValue().getSessionTokenHash())
                .isNotEqualTo(response.refreshToken())
                .hasSize(64); // SHA-256 hex length
    }

    @Test
    void loginRejectsWrongPassword() {
        User user = new User();
        user.setEmail("teacher@school.ug");
        user.setPasswordHash(passwordEncoder.encode("CorrectPass#2026"));
        user.setAccountStatus(User.AccountStatus.ACTIVE);

        when(userRepository.findByIdentifier("teacher@school.ug")).thenReturn(Optional.of(user));

        LoginRequest request = new LoginRequest("teacher@school.ug", null, "WrongPass#123", null, null, null);
        assertThatThrownBy(() -> authService.login(request, "127.0.0.1"))
                .isInstanceOf(UnauthorizedException.class);
    }

    @Test
    void loginRejectsSuspendedInstitution() {
        UUID userId = UUID.randomUUID();
        User user = new User();
        ReflectionTestUtils.setField(user, "id", userId);
        user.setEmail("admin@suspended.ug");
        user.setPasswordHash(passwordEncoder.encode("StrongPass#2026"));
        user.setAccountStatus(User.AccountStatus.ACTIVE);

        Institution suspended = new Institution();
        suspended.setInstitutionCode("SUSP");
        suspended.setInstitutionName("Suspended School");
        suspended.setInstitutionType(Institution.InstitutionType.SECONDARY);
        suspended.setStatus(Institution.InstitutionStatus.SUSPENDED);

        InstitutionMembership membership = new InstitutionMembership();
        membership.setUser(user);
        membership.setInstitution(suspended);
        membership.setMembershipStatus(InstitutionMembership.MembershipStatus.ACTIVE);

        when(userRepository.findByIdentifier("admin@suspended.ug")).thenReturn(Optional.of(user));
        when(platformUserRoleRepository.findAllWithRoleAndPermissionsByUserId(userId)).thenReturn(List.of());
        when(membershipRepository.findByUserIdAndStatusWithInstitution(userId, InstitutionMembership.MembershipStatus.ACTIVE))
                .thenReturn(List.of(membership));

        LoginRequest request = new LoginRequest("admin@suspended.ug", null, "StrongPass#2026", null, null, null);
        assertThatThrownBy(() -> authService.login(request, "127.0.0.1"))
                .isInstanceOf(ForbiddenException.class)
                .hasMessageContaining("suspended");
    }
}
