package com.starplatform.modules.portal;

import com.starplatform.common.exception.BusinessValidationException;
import com.starplatform.common.exception.ConflictException;
import com.starplatform.common.exception.ResourceNotFoundException;
import com.starplatform.modules.audit.service.AuditService;
import com.starplatform.modules.auth.entity.MembershipRole;
import com.starplatform.modules.auth.entity.Role;
import com.starplatform.modules.auth.entity.UserSession;
import com.starplatform.modules.auth.repository.MembershipRoleRepository;
import com.starplatform.modules.auth.repository.RoleRepository;
import com.starplatform.modules.auth.repository.UserSessionRepository;
import com.starplatform.modules.institutions.entity.Institution;
import com.starplatform.modules.institutions.entity.InstitutionMembership;
import com.starplatform.modules.institutions.repository.InstitutionMembershipRepository;
import com.starplatform.modules.institutions.repository.InstitutionRepository;
import com.starplatform.modules.portal.dto.PortalAccountDtos.PortalAccountCredentialsDto;
import com.starplatform.modules.portal.dto.PortalAccountDtos.PortalAccountStatusDto;
import com.starplatform.modules.portal.dto.PortalAccountDtos.ProvisionPortalAccountRequest;
import com.starplatform.modules.portal.dto.PortalAccountDtos.ResetPortalPasswordRequest;
import com.starplatform.modules.portal.dto.PortalAccountDtos.UpdatePortalAccountStatusRequest;
import com.starplatform.modules.portal.service.PortalAccountProvisioningService;
import com.starplatform.modules.students.entity.Student;
import com.starplatform.modules.students.repository.StudentRepository;
import com.starplatform.modules.teachers.entity.Teacher;
import com.starplatform.modules.teachers.repository.TeacherRepository;
import com.starplatform.modules.users.entity.User;
import com.starplatform.modules.users.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PortalAccountProvisioningServiceTest {

    @Mock private TeacherRepository teacherRepository;
    @Mock private StudentRepository studentRepository;
    @Mock private InstitutionRepository institutionRepository;
    @Mock private UserRepository userRepository;
    @Mock private InstitutionMembershipRepository membershipRepository;
    @Mock private RoleRepository roleRepository;
    @Mock private MembershipRoleRepository membershipRoleRepository;
    @Mock private UserSessionRepository userSessionRepository;
    @Mock private AuditService auditService;

    private PasswordEncoder passwordEncoder;
    private PortalAccountProvisioningService service;

    private UUID institutionId;
    private UUID actorUserId;

    @BeforeEach
    void setUp() {
        passwordEncoder = new BCryptPasswordEncoder(4);
        service = new PortalAccountProvisioningService(
                teacherRepository, studentRepository, institutionRepository,
                userRepository, membershipRepository, roleRepository,
                membershipRoleRepository, userSessionRepository, passwordEncoder, auditService
        );
        institutionId = UUID.randomUUID();
        actorUserId = UUID.randomUUID();
    }

    @Test
    void provisionTeacherAutoGeneratesStrongPasswordAndHashesIt() throws Exception {
        UUID teacherId = UUID.randomUUID();
        Teacher teacher = new Teacher();
        setId(teacher, teacherId);
        teacher.setInstitutionId(institutionId);
        teacher.setStaffNumber("KSA-TEA-002");
        teacher.setFirstName("Samuel");
        teacher.setLastName("Okello");
        teacher.setEmail("samuel.okello@kampalastar.ug");

        Institution school = new Institution();
        setId(school, institutionId);
        Role teacherRole = new Role();
        teacherRole.setRoleName("TEACHER");

        when(teacherRepository.findByIdAndInstitutionId(teacherId, institutionId)).thenReturn(Optional.of(teacher));
        when(userRepository.existsByEmailIgnoreCase("samuel.okello@kampalastar.ug")).thenReturn(false);
        when(userRepository.existsByUsernameIgnoreCase("KSA-TEA-002")).thenReturn(false);
        when(institutionRepository.findById(institutionId)).thenReturn(Optional.of(school));
        when(roleRepository.findByRoleName("TEACHER")).thenReturn(Optional.of(teacherRole));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            setId(u, UUID.randomUUID());
            return u;
        });
        when(membershipRepository.save(any(InstitutionMembership.class))).thenAnswer(inv -> {
            InstitutionMembership m = inv.getArgument(0);
            setId(m, UUID.randomUUID());
            return m;
        });
        when(membershipRoleRepository.save(any(MembershipRole.class))).thenAnswer(inv -> inv.getArgument(0));
        when(teacherRepository.save(any(Teacher.class))).thenAnswer(inv -> inv.getArgument(0));

        PortalAccountCredentialsDto creds = service.provisionTeacherPortalAccount(
                institutionId, teacherId, new ProvisionPortalAccountRequest(null, null, null, null), actorUserId
        );

        assertEquals("KSA-TEA-002", creds.username());
        assertEquals("samuel.okello@kampalastar.ug", creds.email());
        assertEquals("TEACHER", creds.roleName());
        assertTrue(creds.generatedPassword());
        assertNotNull(creds.temporaryPassword());
        assertEquals(12, creds.temporaryPassword().length());

        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(userCaptor.capture());
        assertTrue(passwordEncoder.matches(creds.temporaryPassword(), userCaptor.getValue().getPasswordHash()));
        assertEquals(userCaptor.getValue().getId(), teacher.getUserId());
    }

    @Test
    void provisionTeacherBlocksPrivilegeEscalationToSchoolAdminOrSuperAdmin() throws Exception {
        UUID teacherId = UUID.randomUUID();
        Teacher teacher = new Teacher();
        setId(teacher, teacherId);
        teacher.setInstitutionId(institutionId);
        teacher.setStaffNumber("KSA-TEA-002");
        teacher.setEmail("samuel@kampalastar.ug");

        when(teacherRepository.findByIdAndInstitutionId(teacherId, institutionId)).thenReturn(Optional.of(teacher));

        assertThrows(BusinessValidationException.class, () -> service.provisionTeacherPortalAccount(
                institutionId, teacherId,
                new ProvisionPortalAccountRequest(null, null, "StrongPass1", "SCHOOL_ADMIN"),
                actorUserId
        ));
        assertThrows(BusinessValidationException.class, () -> service.provisionTeacherPortalAccount(
                institutionId, teacherId,
                new ProvisionPortalAccountRequest(null, null, "StrongPass1", "SUPER_ADMIN"),
                actorUserId
        ));
    }

    @Test
    void provisionStudentForcesStudentRoleAndRejectsNonStudentRole() throws Exception {
        UUID studentId = UUID.randomUUID();
        Student student = new Student();
        setId(student, studentId);
        student.setInstitutionId(institutionId);
        student.setAdmissionNumber("KSA-2026-0005");
        student.setFirstName("Amina");
        student.setLastName("Namukasa");

        when(studentRepository.findByIdAndInstitutionId(studentId, institutionId)).thenReturn(Optional.of(student));

        assertThrows(BusinessValidationException.class, () -> service.provisionStudentPortalAccount(
                institutionId, studentId,
                new ProvisionPortalAccountRequest(null, "amina@kampalastar.ug", "StrongPass1", "TEACHER"),
                actorUserId
        ));
    }

    @Test
    void provisionRejectsAlreadyLinkedAccountWithConflict() throws Exception {
        UUID studentId = UUID.randomUUID();
        Student student = new Student();
        setId(student, studentId);
        student.setInstitutionId(institutionId);
        student.setUserId(UUID.randomUUID());

        when(studentRepository.findByIdAndInstitutionId(studentId, institutionId)).thenReturn(Optional.of(student));

        assertThrows(ConflictException.class, () -> service.provisionStudentPortalAccount(
                institutionId, studentId, new ProvisionPortalAccountRequest(null, "x@school.ug", null, null), actorUserId
        ));
    }

    @Test
    void provisionRejectsWeakCustomPassword() throws Exception {
        UUID teacherId = UUID.randomUUID();
        Teacher teacher = new Teacher();
        setId(teacher, teacherId);
        teacher.setInstitutionId(institutionId);
        teacher.setStaffNumber("KSA-TEA-003");
        teacher.setEmail("t3@school.ug");

        when(teacherRepository.findByIdAndInstitutionId(teacherId, institutionId)).thenReturn(Optional.of(teacher));

        assertThrows(BusinessValidationException.class, () -> service.provisionTeacherPortalAccount(
                institutionId, teacherId,
                new ProvisionPortalAccountRequest(null, null, "weak", null),
                actorUserId
        ));
    }

    @Test
    void provisionRejectsDuplicateEmailAndUsernameWithConflict() throws Exception {
        UUID teacherId = UUID.randomUUID();
        Teacher teacher = new Teacher();
        setId(teacher, teacherId);
        teacher.setInstitutionId(institutionId);
        teacher.setStaffNumber("KSA-TEA-002");
        teacher.setEmail("duplicate@school.ug");

        when(teacherRepository.findByIdAndInstitutionId(teacherId, institutionId)).thenReturn(Optional.of(teacher));
        when(userRepository.existsByEmailIgnoreCase("duplicate@school.ug")).thenReturn(true);

        assertThrows(ConflictException.class, () -> service.provisionTeacherPortalAccount(
                institutionId, teacherId, new ProvisionPortalAccountRequest(null, null, null, null), actorUserId
        ));
    }

    @Test
    void resetPasswordRevokesActiveSessionsAndUpdatesHash() throws Exception {
        UUID studentId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        Student student = new Student();
        setId(student, studentId);
        student.setInstitutionId(institutionId);
        student.setUserId(userId);

        User user = new User();
        setId(user, userId);
        user.setUsername("KSA-2026-0005");
        user.setEmail("amina@kampalastar.ug");
        user.setPasswordHash(passwordEncoder.encode("OldPass123!"));

        InstitutionMembership membership = new InstitutionMembership();
        setId(membership, UUID.randomUUID());
        membership.setUser(user);

        Role studentRole = new Role();
        studentRole.setRoleName("STUDENT");
        MembershipRole mr = new MembershipRole();
        mr.setRole(studentRole);

        UserSession activeSession = new UserSession();
        activeSession.setUser(user);

        when(studentRepository.findByIdAndInstitutionId(studentId, institutionId)).thenReturn(Optional.of(student));
        when(membershipRepository.findByUserIdAndInstitutionIdWithInstitution(userId, institutionId))
                .thenReturn(Optional.of(membership));
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(userSessionRepository.findAllByUserIdAndRevokedAtIsNullOrderByCreatedAtDesc(userId))
                .thenReturn(List.of(activeSession));
        when(membershipRoleRepository.findAllWithRoleAndPermissionsByMembershipId(membership.getId()))
                .thenReturn(List.of(mr));

        PortalAccountCredentialsDto creds = service.resetStudentPortalPassword(
                institutionId, studentId, new ResetPortalPasswordRequest("NewSecure2026"), actorUserId
        );

        assertEquals("NewSecure2026", creds.temporaryPassword());
        assertTrue(passwordEncoder.matches("NewSecure2026", user.getPasswordHash()));
        assertNotNull(activeSession.getRevokedAt());
    }

    @Test
    void suspendPortalAccountDisablesMembershipUserAndRevokesSessions() throws Exception {
        UUID teacherId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        Teacher teacher = new Teacher();
        setId(teacher, teacherId);
        teacher.setInstitutionId(institutionId);
        teacher.setUserId(userId);

        User user = new User();
        setId(user, userId);
        user.setUsername("KSA-TEA-001");
        user.setEmail("dkato@kampalastar.ug");
        user.setAccountStatus(User.AccountStatus.ACTIVE);

        InstitutionMembership membership = new InstitutionMembership();
        setId(membership, UUID.randomUUID());
        membership.setUser(user);
        membership.setMembershipStatus(InstitutionMembership.MembershipStatus.ACTIVE);

        UserSession activeSession = new UserSession();
        activeSession.setUser(user);

        when(teacherRepository.findByIdAndInstitutionId(teacherId, institutionId)).thenReturn(Optional.of(teacher));
        when(membershipRepository.findByUserIdAndInstitutionIdWithInstitution(userId, institutionId))
                .thenReturn(Optional.of(membership));
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(userSessionRepository.findAllByUserIdAndRevokedAtIsNullOrderByCreatedAtDesc(userId))
                .thenReturn(List.of(activeSession));
        when(membershipRoleRepository.findAllWithRoleAndPermissionsByMembershipId(membership.getId()))
                .thenReturn(List.of());

        PortalAccountStatusDto status = service.updateTeacherPortalAccountStatus(
                institutionId, teacherId, new UpdatePortalAccountStatusRequest("SUSPENDED"), actorUserId
        );

        assertEquals("SUSPENDED", status.accountStatus());
        assertEquals("SUSPENDED", status.membershipStatus());
        assertEquals(User.AccountStatus.SUSPENDED, user.getAccountStatus());
        assertEquals(InstitutionMembership.MembershipStatus.SUSPENDED, membership.getMembershipStatus());
        assertNotNull(activeSession.getRevokedAt());
    }

    @Test
    void crossSchoolTeacherLookupThrowsNotFound() {
        UUID otherTeacherId = UUID.randomUUID();
        when(teacherRepository.findByIdAndInstitutionId(otherTeacherId, institutionId)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class,
                () -> service.getTeacherPortalAccount(institutionId, otherTeacherId));
    }

    private static void setId(Object entity, UUID id) throws Exception {
        Class<?> cls = entity.getClass();
        while (cls != null) {
            try {
                Field f = cls.getDeclaredField("id");
                f.setAccessible(true);
                f.set(entity, id);
                return;
            } catch (NoSuchFieldException ignored) {
                cls = cls.getSuperclass();
            }
        }
        throw new NoSuchFieldException("id field not found on " + entity.getClass().getName());
    }
}
